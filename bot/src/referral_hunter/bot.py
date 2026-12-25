"""Личный бот в Telegram.

python -m referral_hunter.bot connect  - привязать бота к своему чату
python -m referral_hunter.bot run      - запустить
"""

import argparse
import secrets
import sys
import threading
import time
import traceback
from collections.abc import Callable
from pathlib import Path

from .analyze import analyze
from .bluesky import Bluesky
from .catcher import read_export
from .config import ENV_FILE, Config
from .models import Finding, Post, Priority
from .outbox import Outbox
from .store import Store
from .telegram import MAX_FILE, NetworkError, Telegram, TelegramError
from .watch import Source, Watcher

HELLO = """Привет! Я Referral Hunter.

Умею следить за новыми постами Bluesky: приглашения и акции присылаю сразу, сомнительное собираю в сводку.

Ещё мне можно прислать:
• текст поста или пересланное сообщение, я скажу, есть ли там раздача;
• файл notifications.jsonl из приложения Referral Catcher, я найду в нём новое.

/digest пришлёт сводку, /status покажет, слежу ли я сейчас, /history покажет последние находки."""

COMMANDS = [
    {"command": "digest", "description": "Сводка: что проверить самому"},
    {"command": "history", "description": "Последние находки"},
    {"command": "status", "description": "Слежу ли я за источниками"},
    {"command": "start", "description": "Что я умею"},
]
_NOT_WATCHING = "Сейчас я ни за чем не слежу. Чтобы включить Bluesky, поставь BLUESKY=1 в файле .env."
_MAX_AT_ONCE = 30


class Bot:
    def __init__(
        self, api: Telegram, store: Store, owner: int, watching: Callable[[], str] = lambda: _NOT_WATCHING
    ) -> None:
        self._api = api
        self._store = store
        self._owner = owner
        self._outbox = Outbox(api, store, owner)
        self._watching = watching
        self._offset = 0

    def run(self) -> None:
        self._api.call("setMyCommands", commands=COMMANDS)
        pause = 1
        while True:
            try:
                self.step(wait=50)
                pause = 1
            except (NetworkError, TelegramError) as error:
                # Сбой на стороне Telegram пройдёт сам, а неверный токен - нет.
                if isinstance(error, TelegramError) and error.code < 500 and error.code != 429:
                    raise
                print(f"{error}. Повторю через {pause} с.")
                time.sleep(pause)
                pause = min(pause * 2, 60)

    def step(self, wait: int = 0) -> None:
        """Один раз спрашивает новые сообщения и отвечает на них."""
        updates = self._api.call(
            "getUpdates", wait=wait, timeout=wait, offset=self._offset, allowed_updates=["message"]
        )
        for update in updates:
            # Сдвигаем сразу: сообщение, на котором бот споткнулся, не должно остановить остальные.
            self._offset = update["update_id"] + 1
            message = update.get("message") or {}
            if (message.get("chat") or {}).get("id") != self._owner:
                continue
            try:
                self._answer(message)
            except Exception:
                traceback.print_exc()
                self._apologize()

    def deliver(self, findings: list[Finding]) -> int:
        """Отправляет находки, самые ценные первыми."""
        count = 0
        for finding in sorted(findings, key=lambda f: f.priority):
            if count == _MAX_AT_ONCE and self._store.only_new(finding):
                self._outbox.say(f"Это первые {count}. Пришли файл ещё раз, и я покажу остальные.")
                break
            count += self._outbox.deliver(finding)
        return count

    def _answer(self, message: dict) -> None:
        text = message.get("text") or message.get("caption") or ""
        if text.startswith("/start"):
            self._outbox.say(HELLO)
        elif text.startswith("/history"):
            self._outbox.say(self._history())
        elif text.startswith("/status"):
            self._outbox.say(f"{self._watching()}\nЖдут сводки: {self._outbox.postponed}. Показать: /digest")
        elif text.startswith("/digest"):
            if self._outbox.postponed:
                self._outbox.send_postponed()
            else:
                self._outbox.say("В сводке пока пусто.")
        elif document := message.get("document"):
            self._read_file(document)
        elif text:
            post = Post("Telegram", _origin(message), _with_hidden_links(message, text))
            finding = analyze(post, asked=True)
            # Человек спросил сам, поэтому отвечаем, даже если такая ссылка уже была.
            if finding:
                self._outbox.send(finding)
            else:
                self._outbox.say("Раздачи здесь не вижу.")
        else:
            self._outbox.say("Я понимаю только текст и файл notifications.jsonl.")

    def _read_file(self, document: dict) -> None:
        if not document.get("file_name", "").endswith(".jsonl"):
            self._outbox.say("Нужен файл notifications.jsonl из приложения Referral Catcher.")
            return
        if document.get("file_size", 0) > MAX_FILE:
            self._outbox.say("Файл больше 20 МБ, Telegram его не отдаст. Очисти старые записи в приложении.")
            return
        data = self._api.download(document["file_id"])
        posts = list(read_export(data.decode("utf-8-sig", errors="replace").splitlines()))
        if not posts:
            self._outbox.say("В файле нет постов из Threads и X.")
            return
        count = self.deliver([f for post in posts if (f := analyze(post))])
        result = f"Новых находок: {count}." if count else "Новых находок нет."
        self._outbox.say(f"Проверил постов: {len(posts)}. {result}")

    def _history(self) -> str:
        rows = self._store.history(10)
        if not rows:
            return "Пока пусто."
        lines = []
        for row in rows:
            risky = row["priority"] == Priority.RISKY
            what = "опасная ссылка скрыта" if risky and row["target"] else row["target"] or row["text"][:80]
            lines.append(f"{row['found_at'][:10]} {row['services'] or row['author']}\n{what}")
        return "\n\n".join(lines)

    def _apologize(self) -> None:
        try:
            self._outbox.say("Не получилось обработать это сообщение. Попробуй прислать его ещё раз.")
        except (TelegramError, NetworkError):
            print("Не удалось сообщить об ошибке в Telegram.")


def _origin(message: dict) -> str:
    origin = message.get("forward_origin") or {}
    chat = origin.get("chat") or origin.get("sender_chat") or {}
    user = origin.get("sender_user") or {}
    return chat.get("title") or origin.get("sender_user_name") or user.get("first_name") or "твоё сообщение"


def _with_hidden_links(message: dict, text: str) -> str:
    """В Telegram ссылку можно спрятать под словом, в самом тексте её тогда нет."""
    entities = message.get("entities") or message.get("caption_entities") or []
    hidden = [e["url"] for e in entities if e.get("type") == "text_link" and e.get("url")]
    return "\n".join([text, *hidden])


def connect(api: Telegram, config: Config, code: str, show: Callable[[str], None] = print) -> Config:
    """Узнаёт чат владельца. Код нужен, чтобы бота не занял посторонний."""
    name = api.call("getMe")["username"]
    show(f"Токен подошёл, это бот @{name}.")
    show(f"Открой ссылку и нажми «Начать»:\n\n  https://t.me/{name}?start={code}\n\nЖду…")
    offset = 0
    while True:
        for update in api.call("getUpdates", wait=50, timeout=50, offset=offset, allowed_updates=["message"]):
            offset = update["update_id"] + 1
            message = update.get("message") or {}
            chat = message.get("chat") or {}
            if chat.get("type") == "private" and message.get("text") == f"/start {code}":
                config = config.save_chat_id(chat["id"])
                api.call("getUpdates", offset=offset)  # отмечаем сообщение прочитанным
                api.send(chat["id"], HELLO)
                show("Готово: бот привязан к твоему чату.")
                return config


def run(api: Telegram, db: Path, owner: int, source: Source | None) -> None:
    """Отвечает владельцу и одновременно следит за источником."""
    options = {}
    if source:
        watcher = Watcher(source)
        options["watching"] = watcher.status
        threading.Thread(target=_watch, args=(watcher, api, db, owner), daemon=True).start()
    with Store(db) as store:
        Bot(api, store, owner, **options).run()


def _watch(watcher: Watcher, api: Telegram, db: Path, owner: int) -> None:
    # Соединением с базой нельзя делиться между потоками, поэтому здесь оно своё.
    with Store(db) as store:
        watcher.run(Outbox(api, store, owner))


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(prog="referral_hunter.bot", description="Личный бот в Telegram.")
    parser.add_argument(
        "command", choices=["connect", "run"], help="connect - привязать чат, run - запустить"
    )
    parser.add_argument("--db", type=Path, default=ENV_FILE.with_name("found.db"), help="где помнить находки")
    args = parser.parse_args(argv)

    config = Config.load()
    if not config.token:
        sys.exit(f"Нет токена. Вставь его в файл {config.path} после TELEGRAM_TOKEN=")
    api = Telegram(config.token)
    try:
        if args.command == "connect":
            connect(api, config, code=secrets.token_hex(8))
        elif config.chat_id is None:
            sys.exit("Бот ещё не привязан к чату. Сначала запусти команду connect.")
        else:
            if config.bluesky:
                print("Слежу за Bluesky. Это около 200 МБ интернета в час, отключить можно в .env: BLUESKY=0")
            print("Бот работает. Чтобы остановить, нажми Ctrl+C.")
            run(api, args.db, config.chat_id, Bluesky() if config.bluesky else None)
    except KeyboardInterrupt:
        print("Остановлено.")
    except NetworkError:
        sys.exit("Нет связи с Telegram. Проверь интернет или VPN.")
    except TelegramError as error:
        hints = {
            401: "Telegram не принял токен. Скопируй его из @BotFather целиком.",
            404: "Telegram не принял токен. Скопируй его из @BotFather целиком.",
            409: "Бот уже запущен в другом окне. Закрой его и попробуй снова.",
        }
        sys.exit(hints.get(error.code, str(error)))


if __name__ == "__main__":
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
        sys.stderr.reconfigure(encoding="utf-8")
    main()
