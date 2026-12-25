import random
from datetime import UTC, datetime, timedelta
from itertools import islice
from urllib.parse import parse_qs, urlsplit

import pytest

from fake_stream import FakeStream, event
from referral_hunter.bluesky import Bluesky
from referral_hunter.models import Post
from referral_hunter.websocket import WebSocketError

NOW = datetime(2026, 12, 25, 12, 0, tzinfo=UTC)
PASS = "https://claude.ai/referral/Qm4xT9wLpA"


@pytest.fixture
def serve():
    servers = []

    def start(*sessions) -> FakeStream:
        servers.append(FakeStream(*sessions))
        return servers[-1]

    yield start
    for server in servers:
        server.close()


def read(server: FakeStream) -> list[Post]:
    """Читает поток до обрыва связи."""
    posts = []
    with pytest.raises(WebSocketError):
        for post in Bluesky([server.url], now=lambda: NOW).posts():
            posts.append(post)
    return posts


def link(text: str, word: str, url: str) -> dict:
    """Так Bluesky размечает ссылку: место считает в байтах, а не в буквах."""
    start = len(text[: text.index(word)].encode())
    return {
        "index": {"byteStart": start, "byteEnd": start + len(word.encode())},
        "features": [{"$type": "app.bsky.richtext.facet#link", "uri": url}],
    }


def card(url: str) -> dict:
    return {"$type": "app.bsky.embed.external", "external": {"uri": url, "title": "Claude"}}


def cursor(path: str) -> datetime:
    return datetime.fromtimestamp(int(parse_qs(urlsplit(path).query)["cursor"][0]) / 1_000_000, UTC)


def test_post_has_text_and_address(serve):
    server = serve([event("Free Cursor Pro", NOW, rkey="3xyz", createdAt=NOW.isoformat())])
    assert read(server) == [
        Post("Bluesky", "", "Free Cursor Pro", url="https://bsky.app/profile/did:plc:abc123/post/3xyz")
    ]


def test_shortened_link_is_replaced_with_the_whole_one(serve):
    text = "🔥 Бесплатно claude.ai/referral/Qm4... и ещё https://cursor.com/stu… сегодня"
    facets = [
        link(text, "https://cursor.com/stu…", "https://cursor.com/students"),
        link(text, "claude.ai/referral/Qm4...", PASS),
    ]
    assert read(serve([event(text, NOW, facets=facets)]))[0].text == (
        f"🔥 Бесплатно {PASS} и ещё https://cursor.com/students сегодня"
    )


def test_link_under_a_word_is_shown_next_to_it(serve):
    facets = [link("Пропуск тут, жми", "тут", PASS)]
    assert read(serve([event("Пропуск тут, жми", NOW, facets=facets)]))[0].text == f"Пропуск тут {PASS}, жми"


def test_real_address_is_shown_instead_of_the_fake_one(serve):
    text, fake = "Free Claude claude.ai/referral/Qm4xT9", "https://claude-free.example/x"
    facets = [link(text, "claude.ai/referral/Qm4xT9", fake)]
    assert read(serve([event(text, NOW, facets=facets)]))[0].text == f"Free Claude {fake}"


def test_mark_that_cuts_a_letter_in_half_does_not_lose_the_link(serve):
    """Частая ошибка чужих программ: место посчитано в буквах, а не в байтах."""
    facets = [link("Пропуск тут", "тут", PASS)]
    facets[0]["index"] = {"byteStart": 5, "byteEnd": 8}
    assert PASS in read(serve([event("Пропуск тут", NOW, facets=facets)]))[0].text


def test_link_from_the_card_is_added_once(serve):
    media = {"$type": "app.bsky.embed.recordWithMedia", "media": card(PASS)}
    server = serve(
        [
            event("Free Claude", NOW, embed=card(PASS)),
            event("Free Claude", NOW, embed=media),
            event(f"Free {PASS}", NOW, embed=card(PASS)),
        ]
    )
    assert [post.text for post in read(server)] == [
        f"Free Claude\n{PASS}",
        f"Free Claude\n{PASS}",
        f"Free {PASS}",
    ]


def test_hashtags_and_mentions_stay_as_they_are(serve):
    tag = {"index": {"byteStart": 5, "byteEnd": 12}, "features": [{"$type": "x#tag", "tag": "Claude"}]}
    assert read(serve([event("Free #Claude", NOW, facets=[tag])]))[0].text == "Free #Claude"


def test_old_posts_moved_from_other_places_are_skipped(serve):
    """Архивы переносят тысячами: приходит как новый пост, а написан три года назад."""
    server = serve(
        [
            event("old", NOW, createdAt="2023-11-01T10:00:00.000Z"),
            event("yesterday", NOW, createdAt=(NOW - timedelta(hours=20)).isoformat()),
        ]
    )
    assert [post.text for post in read(server)] == ["yesterday"]


def test_deleted_and_edited_posts_are_skipped(serve):
    server = serve([event("", NOW, operation="delete"), event("a", NOW, operation="update"), event("b", NOW)])
    assert [post.text for post in read(server)] == ["b"]


def test_strange_records_do_not_stop_the_stream(serve):
    """Записи создают чужие программы, поэтому на любом месте может оказаться что угодно."""
    junk = [None, 5, -1, 10**9, "x", [], {}, [None], [{}], {"index": {}}, {"external": 1}, {"media": []}]
    chance = random.Random(1)
    good = {"facets": [link("Free tut", "tut", PASS)], "embed": card(PASS), "createdAt": NOW.isoformat()}
    events = []
    for _ in range(300):
        record = {name: chance.choice([value, value, chance.choice(junk)]) for name, value in good.items()}
        index = {"byteStart": chance.choice(junk), "byteEnd": chance.choice(junk)}
        if chance.random() < 0.5:
            record["facets"] = [{**good["facets"][0], "index": index}, good["facets"][0]]
        events.append(event(chance.choice(["Free tut", "Free tut", chance.choice(junk)]), NOW, **record))
    events += [event("a", NOW, rkey="../../evil"), event("last", NOW)]
    posts = read(serve(events))
    assert posts[-1].text == "last"
    assert not any("evil" in post.url for post in posts)


def test_starts_an_hour_back_and_continues_from_the_break(serve):
    later = NOW - timedelta(minutes=7)
    east, west = serve([event("one", later)]), serve([event("two", NOW)])
    source = Bluesky([east.url, west.url], now=lambda: NOW)
    for _ in range(2):
        with pytest.raises(WebSocketError):
            list(source.posts())
    assert cursor(east.paths[0]) == NOW - timedelta(hours=1)
    assert cursor(west.paths[0]) == later  # другой сервер, но с того же места


def test_post_that_was_not_processed_comes_again(serve):
    first, second = NOW - timedelta(minutes=9), NOW - timedelta(minutes=8)
    server = serve([event("one", first), event("two", second)], [])
    source = Bluesky([server.url], now=lambda: NOW)
    posts = source.posts()
    assert [post.text for post in islice(posts, 2)] == ["one", "two"]
    posts.close()  # на втором посте что-то сломалось
    with pytest.raises(WebSocketError):
        list(source.posts())
    assert cursor(server.paths[1]) == first


def test_computer_that_slept_does_not_download_the_whole_night(serve):
    clock = [NOW]
    server = serve([event("one", NOW)], [])
    source = Bluesky([server.url], now=lambda: clock[0])
    for _ in range(2):
        with pytest.raises(WebSocketError):
            list(source.posts())
        clock[0] = NOW + timedelta(hours=10)
    assert cursor(server.paths[1]) == NOW + timedelta(hours=9)
