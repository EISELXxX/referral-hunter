from datetime import UTC, datetime

import pytest

from fake_stream import FakeStream, event
from referral_hunter.bluesky import Bluesky
from referral_hunter.models import Post
from referral_hunter.outbox import Outbox
from referral_hunter.watch import Watcher
from referral_hunter.websocket import WebSocketError

OWNER = 10
PASS = "https://claude.ai/referral/A1b2C3"


class Source:
    """Каждый вызов отдаёт следующий набор постов. Наборы кончились - кончился и тест."""

    name = "Bluesky"

    def __init__(self, *sessions):
        self._sessions = list(sessions)

    def posts(self):
        if not self._sessions:
            raise KeyboardInterrupt
        for item in self._sessions.pop(0):
            if isinstance(item, Exception):
                raise item
            if callable(item):
                item()
            else:
                yield item


@pytest.fixture
def outbox(api, store):
    return Outbox(api, store, OWNER)


def post(text: str, number: int = 1) -> Post:
    return Post("Bluesky", "", text, url=f"https://bsky.app/profile/did:plc:a/post/{number}")


def doubtful(number: int) -> Post:
    return post(f"Free month of Cursor Pro, offer {number} https://deals{number}.example/x", number)


def watch(outbox, *sessions):
    pauses, watcher = [], Watcher(Source(*sessions))
    with pytest.raises(KeyboardInterrupt):
        watcher.run(outbox, sleep=pauses.append)
    return watcher, pauses


def test_invitation_comes_at_once_and_only_once(fake, outbox):
    watch(outbox, [post("Good morning"), post(f"Free Claude pass {PASS}"), post(f"take it {PASS}?s=x", 2)])
    (message,) = fake.sent
    assert message["chat_id"] == OWNER and not message["disable_notification"]
    assert PASS in message["text"] and "\nBluesky\n" in message["text"]
    assert [row[0] for row in message["reply_markup"]["inline_keyboard"]] == [
        {"text": "Открыть claude.ai", "url": PASS},
        {"text": "Открыть пост", "url": "https://bsky.app/profile/did:plc:a/post/1"},
    ]


def test_doubtful_posts_come_together_and_silently(fake, outbox):
    watch(outbox, [doubtful(n) for n in range(1, 10)])
    assert fake.sent == []
    watch(outbox, [doubtful(9), doubtful(10), doubtful(11)])
    (message,) = fake.sent
    assert message["disable_notification"]
    assert "10. Cursor. Free month of Cursor Pro, offer 10" in message["text"]
    assert "deals" not in message["text"], "адреса покажет сам пост"
    keys = [key for row in message["reply_markup"]["inline_keyboard"] for key in row]
    assert [key["text"] for key in keys] == [str(n) for n in range(1, 11)]
    assert keys[9]["url"].endswith("/10")
    assert outbox.postponed == 1


def test_fakes_from_strangers_are_not_worth_a_message(fake, outbox):
    watch(outbox, [post("Free Claude Pro https://claude-free.example/pass")])
    assert fake.sent == [] and outbox.postponed == 0


def test_flood_of_invitations_does_not_ring_all_night(fake, outbox):
    """Поток открыт всем, поэтому кто угодно может прислать тысячу выдуманных приглашений."""
    watch(outbox, [post(f"Free Claude https://claude.ai/referral/Abc{n}", n) for n in range(100, 115)])
    assert len(fake.sent) == 10 and outbox.postponed == 5


def test_waits_longer_and_longer_while_the_source_is_down(outbox):
    down = [WebSocketError("нет связи")]
    _, pauses = watch(outbox, *[down] * 8, [post("hi"), *down], down)
    assert pauses == [1, 2, 4, 8, 16, 32, 60, 60, 1, 2]


def test_finding_is_not_lost_while_telegram_is_down(fake, outbox):
    fake.failures = [(502, {"ok": False, "error_code": 502, "description": "Bad Gateway"})]
    _, pauses = watch(outbox, [post(f"Free Claude pass {PASS}")])
    assert len(fake.sent) == 1 and pauses[0] == 1


def test_message_that_telegram_refuses_does_not_stop_the_rest(fake, outbox):
    refusal = (400, {"ok": False, "error_code": 400, "description": "Bad Request"})
    fake.failures = [refusal, refusal]
    watch(outbox, [post(f"Free Claude pass {PASS}"), post(f"Free Claude pass {PASS}9", 2)])
    assert [f"{PASS}9" in m["text"] for m in fake.sent] == [True]


def test_one_strange_post_does_not_stop_the_rest(fake, outbox, monkeypatch, capsys):
    from referral_hunter import watch as module

    analyze = module.analyze

    def fragile(post):
        if post.text == "strange Claude":
            raise RecursionError("слишком сложно")
        return analyze(post)

    monkeypatch.setattr(module, "analyze", fragile)
    watch(outbox, [post("strange Claude"), post(f"Free Claude pass {PASS}")])
    assert len(fake.sent) == 1
    assert "слишком сложно" in capsys.readouterr().err


def test_tells_whether_it_works(outbox):
    def look(*_):
        seen.append(watcher.status())

    seen = []
    watcher = Watcher(Source([look, post("one"), post("two"), look, WebSocketError("обрыв")]))
    with pytest.raises(KeyboardInterrupt):
        watcher.run(outbox, sleep=look)
    assert seen == [
        "Bluesky: подключаюсь.",
        "Bluesky: слежу. Проверено постов: 2, последний только что.",
        "Bluesky: связи нет, пробую снова. Последний пост был только что.",
    ]


def test_does_not_invent_a_post_when_there_was_no_connection(outbox):
    watcher, _ = watch(outbox, [WebSocketError("нет связи")])
    assert watcher.status() == "Bluesky: связи нет, пробую снова. Ни одного поста пока не пришло."


def test_whole_way_from_stream_to_message(fake, outbox):
    server = FakeStream([event("hi", datetime.now(UTC)), event(f"Free Claude {PASS}", datetime.now(UTC))])

    def stop(_):
        raise KeyboardInterrupt

    with pytest.raises(KeyboardInterrupt):
        Watcher(Bluesky([server.url])).run(outbox, sleep=stop)
    server.close()
    assert [PASS in m["text"] for m in fake.sent] == [True]
