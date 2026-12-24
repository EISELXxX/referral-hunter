from dataclasses import dataclass
from datetime import datetime
from enum import IntEnum


class Priority(IntEnum):
    """Чем меньше число, тем раньше показываем."""

    HOT = 1  # приглашение на официальном сайте: обычно их мало, важна скорость
    GOOD = 2  # официальная акция или промокод
    CHECK = 3  # решить может только человек
    RISKY = 4  # похоже на обман или обход правил


class Trust(IntEnum):
    OFFICIAL = 1
    UNKNOWN = 2
    SUSPICIOUS = 3


@dataclass(frozen=True)
class Post:
    source: str
    author: str
    text: str
    truncated: bool = False
    posted_at: datetime | None = None


@dataclass(frozen=True)
class Link:
    url: str
    host: str
    path: str
    query: str = ""
    has_userinfo: bool = False
    complete: bool = True
    restored: bool = False  # была разорвана или записана в обход фильтров

    @property
    def key(self) -> str:
        """Одинаков для одной и той же ссылки, записанной по-разному."""
        query = f"?{self.query}" if self.query else ""
        return f"link:{self.host}{self.path}{query}"


@dataclass(frozen=True)
class CheckedLink:
    link: Link
    trust: Trust
    service: str | None
    reason: str


@dataclass(frozen=True)
class Finding:
    post: Post
    priority: Priority
    services: tuple[str, ...]
    links: tuple[CheckedLink, ...]
    codes: tuple[str, ...]
    reasons: tuple[str, ...]
    conditions: tuple[str, ...] = ()
