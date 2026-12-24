import json

import pytest

from fake_telegram import TOKEN, FakeTelegram
from referral_hunter.bot import Bot, connect
from referral_hunter.config import Config
from referral_hunter.store import Store
from referral_hunter.telegram import NetworkError, Telegram, TelegramError

OWNER, STRANGER = 10, 99
PASS = "https://claude.ai/referral/A1b2C3"


@pytest.fixture
def fake():
    server = FakeTelegram()
    yield server
    server.close()


@pytest.fixture
def api(fake):
    return Telegram(TOKEN, base=fake.url, sleep=lambda _: None)


@pytest.fixture
def store(tmp_path):
    with Store(tmp_path / "found.db") as store:
        yield store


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
