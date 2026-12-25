"""Все новые посты Bluesky. Поток открытый и официальный, аккаунт не нужен.

Как он устроен: https://bsky.network/docs/jetstream/
"""

import json
import re
from collections.abc import Callable, Iterator, Sequence
from datetime import UTC, datetime, timedelta
from itertools import cycle

from .models import Post
from .websocket import read_messages

SERVERS = ("wss://jetstream.us-east.bsky.network", "wss://jetstream.us-west.bsky.network")
_PATH = "/xrpc/network.bsky.jetstream.subscribeEvents?collections=app.bsky.feed.post&kinds=commit"
# Дальше не возвращаемся: час потока это сотни мегабайт, а приглашения разбирают за минуты.
_LOOK_BACK = timedelta(hours=1)
# Треть "новых" постов на деле архивы, которые переносят из других соцсетей.
_FRESH = timedelta(days=1)
_ADDRESS = re.compile(r"(?i)(?:https?://)?[\w-]+(?:\.[\w-]+)+(?:[/:?#…]|\.\.\.|$)")
_SAFE_ID = re.compile(r"did:[a-z]+:[\w.:%-]+/[\w.~:-]+")


class Bluesky:
    name = "Bluesky"

    def __init__(
        self, servers: Sequence[str] = SERVERS, now: Callable[[], datetime] = lambda: datetime.now(UTC)
    ) -> None:
        self._servers = cycle(servers)
        self._now = now
        self._seen = datetime.min.replace(tzinfo=UTC)

    def posts(self) -> Iterator[Post]:
        """Читает поток до обрыва связи. Следующий вызов продолжит с того же места на другом сервере.

        Место сдвигается, только когда за постом пришли снова, то есть он уже обработан.
        """
        since = max(self._seen, self._now() - _LOOK_BACK)
        address = f"{next(self._servers)}{_PATH}&cursor={int(since.timestamp() * 1_000_000)}"
        for message in read_messages(address):
            event = json.loads(message).get("payload", {})
            if post := _to_post(event):
                yield post
            if "time" in event:
                self._seen = datetime.fromisoformat(event["time"])


def _to_post(event: dict) -> Post | None:
    if event.get("operation") != "create":
        return None
    try:
        record, address = event["record"], f"{event['did']}/{event['rkey']}"
        age = datetime.fromisoformat(event["time"]) - datetime.fromisoformat(record["createdAt"])
        if age > _FRESH or not _SAFE_ID.fullmatch(address):
            return None
        url = "https://bsky.app/profile/" + address.replace("/", "/post/")
        return Post("Bluesky", "", _whole_text(record), url=url)
    except (AttributeError, KeyError, TypeError, ValueError):
        return None  # записи создают чужие программы, в них бывает что угодно


def _whole_text(record: dict) -> str:
    """На экране ссылки сокращены, целые лежат отдельно. Возвращает их на место."""
    raw = record["text"].encode()
    text, end = b"", 0
    for start, stop, url in sorted(_links(record)):
        if not end <= start < stop <= len(raw):
            continue
        shown = raw[start:stop].decode(errors="replace")
        text += raw[end:start] + (url if _ADDRESS.match(shown) else f"{shown} {url}").encode()
        end = stop
    whole = (text + raw[end:]).decode(errors="replace")

    embed = record.get("embed") or {}
    card = embed.get("external") or (embed.get("media") or {}).get("external") or {}
    link = card.get("uri", "")
    return whole if link in whole else f"{whole}\n{link}"


def _links(record: dict) -> Iterator[tuple[int, int, str]]:
    for facet in record.get("facets") or []:
        for feature in facet["features"]:
            if feature["$type"] == "app.bsky.richtext.facet#link":
                yield facet["index"]["byteStart"], facet["index"]["byteEnd"], feature["uri"]
