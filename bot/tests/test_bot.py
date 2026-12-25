import contextlib
import json
import threading
import time
from datetime import UTC, datetime

import pytest

from fake_stream import FakeStream, event
from fake_telegram import TOKEN
from referral_hunter.analyze import analyze
from referral_hunter.bluesky import Bluesky
from referral_hunter.bot import Bot, connect, run
from referral_hunter.config import Config
from referral_hunter.models import Finding, Post
from referral_hunter.telegram import NetworkError, Telegram, TelegramError

OWNER, STRANGER = 10, 99
PASS = "https://claude.ai/referral/A1b2C3"


@pytest.fixture
def bot(api, store):
    return Bot(api, store, OWNER)


def export(*bodies: str) -> bytes:
    rows = [{"app": "Threads", "title": "ai.deals", "body": b, "fields": {}} for b in bodies]
    return "\n".join(json.dumps(r) for r in rows).encode()


def send_file(fake, data: bytes, name="notifications.jsonl"):
    fake.files["f1"] = data
    fake.message(OWNER, document={"file_id": "f1", "file_name": name, "file_size": len(data)})


# Клиент


def test_wrong_token_is_explained_and_never_shown(fake):
    with pytest.raises(TelegramError) as error:
        Telegram("999:secret", base=fake.url).call("getMe")
    assert error.value.code == 401
    assert "secret" not in str(error.value) + repr(error.value)


def test_no_internet_does_not_reveal_token():
    with pytest.raises(NetworkError) as error:
        Telegram("999:secret", base="http://127.0.0.1:1").call("getMe")
    assert "secret" not in str(error.value) + repr(error.value)


def test_waits_when_telegram_asks_to_slow_down(fake):
    waits = []
    fake.failures = [(429, {"ok": False, "error_code": 429, "parameters": {"retry_after": 7}})]
    Telegram(TOKEN, base=fake.url, sleep=waits.append).send(OWNER, "hi")
    assert waits == [7] and len(fake.sent) == 1


def test_long_message_fits_the_limit(fake, api):
    api.send(OWNER, "🔥" * 5000)
    assert len(fake.sent[0]["text"].encode("utf-16-le")) // 2 <= 4096


# Общение с владельцем


def test_strangers_are_ignored(fake, bot):
    fake.message(STRANGER, f"Free Claude {PASS}")
    fake.message(STRANGER, "/history")
    bot.step()
    assert fake.sent == []


def test_start_says_hello(fake, bot):
    fake.message(OWNER, "/start")
    bot.step()
    assert "Привет" in fake.sent[0]["text"] and fake.sent[0]["chat_id"] == OWNER


def test_checks_text_sent_by_owner(fake, bot):
    fake.message(OWNER, f"Free Claude pass {PASS}")
    fake.message(OWNER, "доброе утро")
    bot.step()
    first, second = fake.sent
    assert "🔥 Приглашение: Claude" in first["text"]
    assert first["reply_markup"]["inline_keyboard"][0][0]["url"] == PASS
    assert "не вижу" in second["text"]


def test_codes_come_as_ready_links(fake, bot):
    fake.message(OWNER, "Claude invite codes:\nJIG48GHE8\nanna.k: K2M9QX41T")
    bot.step()
    text = fake.sent[-1]["text"]
    assert "https://claude.ai/referral/JIG48GHE8\nhttps://claude.ai/referral/K2M9QX41T" in text


def test_checks_forwarded_post_with_caption(fake, bot):
    fake.message(
        OWNER, caption=f"Free Claude pass {PASS}", photo=[], forward_origin={"chat": {"title": "AI Deals"}}
    )
    bot.step()
    assert "AI Deals" in fake.sent[0]["text"]


def test_link_hidden_under_word_is_found(fake, bot):
    fake.message(
        OWNER,
        "Free Claude pass here",
        entities=[{"type": "text_link", "offset": 17, "length": 4, "url": PASS}],
    )
    bot.step()
    assert PASS in fake.sent[0]["text"]


def test_dangerous_link_cannot_be_tapped(fake, bot):
    fake.message(OWNER, "Free Claude Pro https://claude-free.example/pass")
    bot.step()
    message = fake.sent[0]
    assert "claude-free.example/pass" not in message["text"]
    assert "claude-free[.]example/pass" in message["text"]
    assert "reply_markup" not in message


def test_question_about_fake_link_gets_a_warning_even_without_an_offer(fake, bot):
    fake.message(OWNER, "https://claude-free.example/x")
    bot.step()
    assert "Осторожно" in fake.sent[0]["text"]


def test_file_from_phone_is_processed_once(fake, bot):
    data = export(f"Free Claude pass {PASS}", "hello", "Replit promo code: SHIP2026")
    send_file(fake, data)
    bot.step()
    assert ["🔥" in m["text"] for m in fake.sent] == [True, False, False]  # срочное первым, в конце итог
    assert "Новых находок: 2" in fake.sent[-1]["text"]

    send_file(fake, data)
    bot.step()
    assert "Новых находок нет" in fake.sent[-1]["text"]


def test_unimportant_findings_come_silently(fake, bot):
    send_file(fake, export(f"Free Claude pass {PASS}", "Free Claude pass, DM me"))
    bot.step()
    assert [m["disable_notification"] for m in fake.sent[:2]] == [False, True]


def test_finding_survives_failed_delivery(fake, bot):
    data = export(f"Free Claude pass {PASS}")
    fake.failures = [(500, {"ok": False, "error_code": 500, "description": "oops"})]
    send_file(fake, data)
    bot.step()
    send_file(fake, data)
    bot.step()
    assert sum(PASS in m["text"] for m in fake.sent) == 1


@pytest.mark.parametrize(("name", "data"), [("photo.zip", b"PK"), ("notifications.jsonl", b"\xff\xfe\x00")])
def test_wrong_file_gets_an_answer(fake, bot, name, data):
    send_file(fake, data, name)
    fake.message(OWNER, "/start")
    bot.step()
    assert len(fake.sent) == 2, "бот отвечает на плохой файл и продолжает работать"


def test_history(fake, bot):
    fake.message(OWNER, "/history")
    bot.step()
    assert "пока пусто" in fake.sent[0]["text"].lower()
    send_file(fake, export(f"Free Claude pass {PASS}"))
    fake.message(OWNER, "/history")
    bot.step()
    assert PASS in fake.sent[-1]["text"]


def doubtful() -> Finding:
    return analyze(Post("Bluesky", "", "Free month of Cursor", url="https://bsky.app/profile/a/post/1"))


def test_status_tells_what_is_watched_and_what_waits(fake, api, store):
    store.postpone(doubtful())
    bot = Bot(api, store, OWNER, watching=lambda: "Bluesky: слежу.")
    fake.message(OWNER, "/status")
    bot.step()
    assert fake.sent[0]["text"].startswith("Bluesky: слежу.\n")
    assert "Ждут сводки: 1" in fake.sent[0]["text"]


def test_status_says_when_nothing_is_watched(fake, bot):
    fake.message(OWNER, "/status")
    bot.step()
    assert "BLUESKY=1" in fake.sent[0]["text"]


def test_digest_comes_on_request(fake, bot, store):
    store.postpone(doubtful())
    fake.message(OWNER, "/digest")
    fake.message(OWNER, "/digest")
    bot.step()
    first, second = fake.sent
    assert "1. Cursor. Free month of Cursor" in first["text"]
    assert first["reply_markup"]["inline_keyboard"][0][0]["url"] == "https://bsky.app/profile/a/post/1"
    assert "пока пусто" in second["text"].lower()


def test_answers_and_watches_at_the_same_time(fake, api, tmp_path):
    def wait(sign: str) -> None:
        end = time.monotonic() + 5
        while not any(sign in message["text"] for message in fake.sent):
            assert time.monotonic() < end, f"не дождались: {sign}"
            time.sleep(0.01)

    def work() -> None:
        with contextlib.suppress(TelegramError):
            run(api, tmp_path / "found.db", OWNER, Bluesky([stream.url]))

    stream = FakeStream([event(f"Free Claude pass {PASS}", datetime.now(UTC))], hold=5)
    worker = threading.Thread(target=work)
    worker.start()
    wait(PASS)
    fake.message(OWNER, "/status")
    wait("Bluesky: слежу. Проверено постов: 1")
    fake.message(OWNER, "/history")
    wait("Claude\nhttps://claude.ai")
    fake.revoked = True
    worker.join(5)
    stream.close()
    assert not worker.is_alive()


def test_message_is_not_handled_twice(fake, bot):
    fake.message(OWNER, "/start")
    bot.step()
    bot.step()
    assert len(fake.sent) == 1


@pytest.mark.parametrize("error", [TelegramError(502, "Bad Gateway"), NetworkError("нет связи")])
def test_keeps_running_after_temporary_failure(bot, monkeypatch, error):
    results = iter([error, error, None, KeyboardInterrupt()])

    def step(wait=0):
        if result := next(results):
            raise result

    pauses = []
    monkeypatch.setattr(bot, "step", step)
    monkeypatch.setattr("referral_hunter.bot.time.sleep", pauses.append)
    with pytest.raises(KeyboardInterrupt):
        bot.run()
    assert pauses == [1, 2]


def test_stops_when_token_is_revoked(bot, monkeypatch):
    def step(wait=0):
        raise TelegramError(401, "Unauthorized")

    monkeypatch.setattr(bot, "step", step)
    with pytest.raises(TelegramError):
        bot.run()


# Привязка


def test_only_owner_with_code_gets_connected(tmp_path, fake, api):
    path = tmp_path / ".env"
    path.write_text(f"# мой бот\nTELEGRAM_TOKEN={TOKEN}\nTELEGRAM_CHAT_ID=\n", encoding="utf-8")
    fake.message(STRANGER, "/start")
    fake.message(STRANGER, "/start wrong")
    fake.message(OWNER, "/start c0de")
    shown = []
    connect(api, Config.load(path, environ={}), code="c0de", show=shown.append)
    assert Config.load(path, environ={}).chat_id == OWNER
    assert path.read_text(encoding="utf-8").startswith("# мой бот\n")
    assert "https://t.me/hunter_test_bot?start=c0de" in "\n".join(shown)
    assert [m["chat_id"] for m in fake.sent] == [OWNER]


def test_config_reads_file_and_environment(tmp_path):
    path = tmp_path / ".env"
    assert Config.load(path, environ={}).token == ""
    path.write_text('TELEGRAM_TOKEN = "1:abc"\n', encoding="utf-8-sig")
    config = Config.load(path, environ={})
    assert config.token == "1:abc" and config.chat_id is None
    assert Config.load(path, environ={"TELEGRAM_TOKEN": "2:x"}).token == "2:x"
    assert "abc" not in repr(config)


@pytest.mark.parametrize(("line", "watch"), [("", True), ("BLUESKY=1", True), ("BLUESKY = 0", False)])
def test_watching_can_be_turned_off(tmp_path, line, watch):
    path = tmp_path / ".env"
    path.write_text(line, encoding="utf-8")
    assert Config.load(path, environ={}).bluesky is watch
    assert Config.load(path, environ={"BLUESKY": "0"}).bluesky is False
