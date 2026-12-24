"""Читает файл, который сохраняет Android-приложение Referral Catcher."""

import json
import re
from collections.abc import Iterable, Iterator
from datetime import UTC, datetime

from .models import Post

_REPLY_PREFIX = re.compile(r"^Replied to [\w.]+:\s*")


def read_export(lines: Iterable[str]) -> Iterator[Post]:
    for line in lines:
        try:
            record = json.loads(line)
        except ValueError:
            continue  # пустая или повреждённая строка не должна мешать остальным
        if isinstance(record, dict) and (post := to_post(record)):
            yield post


def to_post(record: dict) -> Post | None:
    body = record.get("body") or ""
    if not body or body.startswith("Liked your "):
        return None
    channel = (record.get("fields") or {}).get("channelId", "")
    if record.get("app") == "X" and channel and "tweet_notifications" not in channel:
        return None  # реакции и рекомендации, а не посты выбранных авторов
    posted_at = record.get("postedAt")
    return Post(
        source=record.get("app", ""),
        author=record.get("title", ""),
        text=_REPLY_PREFIX.sub("", body),
        truncated=bool(record.get("looksTruncated")),
        posted_at=datetime.fromtimestamp(posted_at / 1000, UTC) if posted_at else None,
    )
