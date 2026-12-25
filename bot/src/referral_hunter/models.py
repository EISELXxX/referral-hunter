import re
from dataclasses import dataclass
from datetime import datetime
from enum import IntEnum

# Код приглашения прямо в пути: claude.ai/referral/A1b2C3.
_CODE_IN_PATH = re.compile(r"(?:referral|refer|invite|join|r|gift|redeem)/(?=[\w-]*[A-Z0-9])[\w-]{5,}$")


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
    url: str = ""  # где открыть сам пост


@dataclass(frozen=True)
class Link:
    url: str
    host: str
    path: str  # каким его увидит сайт: без "..", "//" и закодированных букв
    query: str = ""
    disguised: bool = False  # в адресе одно имя, а откроется другое
    complete: bool = True
    restored: bool = False  # была разорвана или записана в обход фильтров

    @property
    def address(self) -> str:
        """Одинаков для одной и той же ссылки, записанной по-разному."""
        return self.url.removeprefix("https://").removeprefix("www.")

    @property
    def key(self) -> str:
        """По нему узнаём, что об этой раздаче уже сообщали."""
        if _CODE_IN_PATH.search(self.path) and "code=" not in self.query:
            # После кода приглашения стоят только пометки, откуда пришёл человек.
            return "link:" + self.address.partition("?")[0]
        return "link:" + self.address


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
    code_links: tuple[str, ...] = ()  # готовые ссылки, собранные из кодов
