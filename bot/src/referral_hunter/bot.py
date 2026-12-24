"""Личный бот в Telegram.

python -m referral_hunter.bot connect  - привязать бота к своему чату
python -m referral_hunter.bot run      - запустить
"""

import argparse
import secrets
import sys
import time
import traceback
from collections.abc import Callable
from pathlib import Path

from .analyze import analyze
from .catcher import read_export
from .config import ENV_FILE, Config
from .message import buttons, render
from .models import Finding, Post, Priority
from .store import Store
from .telegram import MAX_FILE, NetworkError, Telegram, TelegramError

HELLO = """Привет! Я Referral Hunter.

Пришли мне:
• текст поста или пересланное сообщение, я скажу, есть ли там раздача;
• файл notifications.jsonl из приложения Referral Catcher, я найду в нём новое.

/history покажет последние находки."""

COMMANDS = [
    {"command": "history", "description": "Последние находки"},
    {"command": "start", "description": "Что я умею"},
]
_LOUD = (Priority.HOT, Priority.GOOD)
_MAX_AT_ONCE = 30


class Bot:
    def __init__(self, api: Telegram, store: Store, owner: int) -> None:
        self._api = api
        self._store = store
        self._owner = owner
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
        """Отправляет находки, самые ценные первыми. Запоминает только отправленное."""
        count = 0
        for finding in sorted(findings, key=lambda f: f.priority):
            # Проверяем прямо перед отправкой: повтор мог быть в этом же списке.
            if new := self._store.only_new(finding):
                if count == _MAX_AT_ONCE:
                    self._say(f"Это первые {count}. Пришли файл ещё раз, и я покажу остальные.")
                    break
                self._send(new)
                self._store.save(new)
                count += 1
        return count

    def _answer(self, message: dict) -> None:
        text = message.get("text") or message.get("caption") or ""
        if text.startswith("/start"):
            self._say(HELLO)
        elif text.startswith("/history"):
            self._say(self._history())
        elif document := message.get("document"):
            self._read_file(document)
        elif text:
            finding = analyze(Post("Telegram", _origin(message), _with_hidden_links(message, text)))
            # Человек спросил сам, поэтому отвечаем, даже если такая ссылка уже была.
            if finding:
                self._send(finding)
            else:
                self._say("Раздачи здесь не вижу.")
        else:
            self._say("Я понимаю только текст и файл notifications.jsonl.")

    def _read_file(self, document: dict) -> None:
        if not document.get("file_name", "").endswith(".jsonl"):
            self._say("Нужен файл notifications.jsonl из приложения Referral Catcher.")
            return
        if document.get("file_size", 0) > MAX_FILE:
            self._say("Файл больше 20 МБ, Telegram его не отдаст. Очисти старые записи в приложении.")
            return
        data = self._api.download(document["file_id"])
        posts = list(read_export(data.decode("utf-8-sig", errors="replace").splitlines()))
        if not posts:
            self._say("В файле нет постов из Threads и X.")
            return
        count = self.deliver([f for post in posts if (f := analyze(post))])
        result = f"Новых находок: {count}." if count else "Новых находок нет."
        self._say(f"Проверил постов: {len(posts)}. {result}")

    def _history(self) -> str:
        rows = self._store.history(10)
        if not rows:
            return "Пока пусто. Находки появятся после первого файла из приложения."
        lines = []
        for row in rows:
            risky = row["priority"] == Priority.RISKY
            what = "опасная ссылка скрыта" if risky and row["target"] else row["target"] or row["text"][:80]
            lines.append(f"{row['found_at'][:10]} {row['services'] or row['author']}\n{what}")
        return "\n\n".join(lines)

    def _send(self, finding: Finding) -> None:
        silent = finding.priority not in _LOUD
        self._api.send(self._owner, render(finding), silent=silent, buttons=buttons(finding))

    def _say(self, text: str) -> None:
        self._api.send(self._owner, text)

    def _apologize(self) -> None:
        try:
            self._say("Не получилось обработать это сообщение. Попробуй прислать его ещё раз.")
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
            with Store(args.db) as store:
                print("Бот работает. Чтобы остановить, нажми Ctrl+C.")
                Bot(api, store, config.chat_id).run()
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
