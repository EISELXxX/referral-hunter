"""Достаёт ссылки из текста, в том числе разорванные и замаскированные."""

import re
from urllib.parse import parse_qs, parse_qsl, urlencode, urlsplit

from .models import Link
from .services import OFFICIAL_HOSTS

_HOSTS = "|".join(re.escape(h) for h in sorted(OFFICIAL_HOSTS, key=len, reverse=True))
_SECTION = r"(?:referral|refer|ref|invite|join|promo|redeem|gift|guest|pass|r|i)"

# Адрес без https:// узнаём по пути, иначе ссылкой станет имя вроде jane.doe.
# Официальные домены узнаём и без пути.
_LINK = re.compile(
    rf"""https?://[^\s<>"]+
    | (?<![\w@./-])(?:[a-z0-9-]+\.)+[a-z]{{2,}}/[^\s<>"]+
    | (?<![\w@./-])(?:{_HOSTS})(?![\w-]|\.\w)""",
    re.IGNORECASE | re.VERBOSE,
)
_TRAILING = ".,;:!?)]}»”\"'…*"
_TRACKING = re.compile(r"(?i)^(utm_.+|fbclid|gclid|igshid|igsh|xmt)$")
_MAX_TEXT = 10_000
_REDIRECTS = {"l.threads.com", "l.threads.net", "l.instagram.com", "l.facebook.com", "lm.facebook.com"}


def find_links(text: str) -> tuple[Link, ...]:
    # Посты короче. Предел защищает от текста, который подвесил бы бота.
    text = re.sub(r"[^\S\n]+", " ", re.sub(r"\s*\n\s*", "\n", text[:_MAX_TEXT]))
    originals = {link.key for link in _parse_all(text)}
    found: dict[str, Link] = {}
    for link in _parse_all(_restore(text), known=originals):
        found.setdefault(link.key, link)
    return tuple(found.values())


def _restore(text: str) -> str:
    # Маскировка: hxxps://claude[.]ai, claude(dot)ai
    text = re.sub(r"(?i)\bhxxp", "http", text)
    text = re.sub(r"(?i)\s*[\[({]\s*(?:\.|dot|точка)\s*[\])}]\s*", ".", text)
    # Пробелы внутри адреса чиним только у официальных доменов: "claude . ai / referral / x"
    for host in OFFICIAL_HOSTS:
        spaced = r"\s*\.\s*".join(re.escape(part) for part in host.split("."))
        text = re.sub(rf"(?i)(?<![\w.-]){spaced}(?=\s*/)", host, text)
    text = re.sub(rf"(?i)(?<![\w.-])({_HOSTS})\s*/\s*({_SECTION})\b(?!\.)", r"\1/\2", text)
    text = re.sub(rf"(?i)((?:{_HOSTS})/{_SECTION})(?:\s+/\s*|/\s+)(?=[\w-])", r"\1/ ", text)
    # Перенос посреди адреса
    return re.sub(r"(https?://\S*[/=]|(?<![\w@.])[\w.-]+/\S*[/=])\s+(\S+)", _join_tail, text)


def _join_tail(match: re.Match[str]) -> str:
    head, tail = match.groups()
    return head + tail if _looks_like_code(tail.rstrip(_TRAILING)) else match.group(0)


def _looks_like_code(word: str) -> bool:
    """Код похож на Qm4xT9wLpA: латиница вперемешку с цифрами. Обычное слово не подойдёт."""
    if not re.fullmatch(r"[A-Za-z0-9_-]{5,}", word):
        return False
    return bool(re.search(r"\d", word) and re.search(r"[A-Za-z]", word))


def _parse_all(text: str, known: set[str] | None = None) -> list[Link]:
    links = []
    for match in _LINK.finditer(text):
        raw = match.group()
        link = _parse(raw.rstrip(_TRAILING), complete=not raw.endswith(("…", "...")))
        if link:
            restored = known is not None and link.key not in known
            links.append(Link(**{**link.__dict__, "restored": restored}))
    return links


def _parse(raw: str, complete: bool) -> Link | None:
    url = raw if re.match(r"(?i)https?://", raw) else "https://" + raw
    try:
        parts = urlsplit(url)
        # hostname - то, куда пойдёт браузер: у claude.ai@evil.com это evil.com
        host = (parts.hostname or "").removeprefix("www.")
        port = f":{parts.port}" if parts.port else ""
    except ValueError:
        return None
    if "." not in host:
        return None

    if host in _REDIRECTS:
        target = parse_qs(parts.query).get("u")
        if target and re.match(r"(?i)https?://", target[0]):
            return _parse(target[0], complete)

    params = [(k, v) for k, v in parse_qsl(parts.query, keep_blank_values=True) if not _TRACKING.match(k)]
    query = urlencode(params)
    path = parts.path.rstrip("/")
    return Link(
        url=f"https://{host}{port}{path}" + (f"?{query}" if query else ""),
        host=host,
        path=path,
        query=query,
        has_userinfo="@" in parts.netloc,
        complete=complete,
    )
