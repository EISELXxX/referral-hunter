"""Достаёт ссылки из текста, в том числе разорванные и замаскированные."""

import re
from urllib.parse import parse_qs, unquote, urlsplit

from .models import Link
from .services import OFFICIAL_HOSTS

_BY_LENGTH = sorted(OFFICIAL_HOSTS, key=len, reverse=True)
_HOSTS = "|".join(re.escape(h) for h in _BY_LENGTH)
_SPACED_HOSTS = "|".join(r"\s*\.\s*".join(map(re.escape, h.split("."))) for h in _BY_LENGTH)
_SECTION = r"(?:referral|refer|ref|invite|join|promo|redeem|gift|guest|pass|r|i)"

# Адрес без https:// узнаём по пути, иначе ссылкой станет имя вроде jane.doe.
# Официальные домены узнаём и без пути.
LINK = re.compile(
    rf"""https?://[^\s<>"]+
    | (?<![\w@./-])(?:[a-z0-9-]+\.)+[a-z]{{2,}}/[^\s<>"]+
    | (?<![\w@./-])(?:{_HOSTS})(?![\w-]|\.\w)""",
    re.IGNORECASE | re.VERBOSE,
)
_TRAILING = ".,;:!?)]}»”\"'…*"
_TRACKING = re.compile(r"(?i)^(utm_.+|fbclid|gclid|igshid|igsh|xmt)$")
MAX_TEXT = 10_000  # посты короче, а очень длинный текст подвесил бы бота
# Соцсети делают ссылку из любого слова с точкой: https://CLAUDE.md, https://5.6.
_NOT_SITE = re.compile(r"(?i)(?:https?://)?[\w-]+\.md/?|[\w-]+\.md/.*|https?://[0-9]+(?:\.[0-9]+){1,2}/?")
_REDIRECTS = {"l.threads.com", "l.threads.net", "l.instagram.com", "l.facebook.com", "lm.facebook.com"}


def find_links(text: str) -> tuple[Link, ...]:
    text = tidy(text[:MAX_TEXT])
    originals = {link.address for link in _parse_all(text)}
    found: dict[str, Link] = {}
    for link in _parse_all(_restore(text), known=originals):
        found.setdefault(link.address, link)
    return tuple(found.values())


def tidy(text: str) -> str:
    """Оставляет только обычные пробелы и переносы строк, без повторов."""
    return re.sub(r" ?\n[ \n]*", "\n", re.sub(r"[^\S\n]+", " ", text))


def _restore(text: str) -> str:
    # Маскировка: hxxps://claude[.]ai, claude(dot)ai
    text = re.sub(r"(?i)\bhxxp", "http", text)
    text = re.sub(r"(?i)\s*[\[({]\s*(?:\.|dot|точка)\s*[\])}]\s*", ".", text)
    # Пробелы внутри адреса чиним только у официальных доменов: "claude . ai / referral / x"
    text = re.sub(rf"(?i)(?<![\w.-])(?:{_SPACED_HOSTS})(?=\s*/)", lambda m: "".join(m.group().split()), text)
    text = re.sub(rf"(?i)(?<![\w.-])({_HOSTS})\s*/\s*({_SECTION})\b(?!\.)", r"\1/\2", text)
    text = re.sub(rf"(?i)((?:{_HOSTS})/{_SECTION})(?:\s+/\s*|/\s+)(?=[\w-])", r"\1/ ", text)
    # Перенос посреди адреса
    return re.sub(r"(https?://\S*[/=]|(?<![\w@./-])[\w.-]+/\S*[/=])\s+(\S+)", _join_tail, text)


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
    for match in LINK.finditer(text):
        raw = match.group()
        link = _parse(raw.rstrip(_TRAILING), complete=not raw.endswith(("…", "...")))
        if link:
            restored = known is not None and link.address not in known
            links.append(Link(**{**link.__dict__, "restored": restored}))
    return links


def _parse(raw: str, complete: bool) -> Link | None:
    if _NOT_SITE.fullmatch(raw):
        return None
    url = raw if re.match(r"(?i)https?://", raw) else "https://" + raw
    try:
        # Обратную черту браузер читает как обычную: evil.com\.claude.ai - это evil.com.
        parts = urlsplit(url.replace("\\", "/"))
        # hostname - то, куда пойдёт браузер: у claude.ai@evil.com это evil.com
        full_host = parts.hostname or ""
        port = f":{parts.port}" if parts.port else ""
    except ValueError:
        return None
    if "." not in full_host:
        return None

    host = full_host.removeprefix("www.")
    if host in _REDIRECTS:
        target = parse_qs(parts.query).get("u")
        if target and re.match(r"(?i)https?://", target[0]):
            return _parse(target[0], complete)

    query = "&".join(p for p in parts.query.split("&") if p and not _TRACKING.match(p.partition("=")[0]))
    # Без "/" и "=" после решётки стоит место на странице, а с ними - сама страница или код.
    fragment = parts.fragment if re.search(r"^(?!:~:).*[/=]", parts.fragment) else ""
    return Link(
        url=f"https://{full_host}{port}{parts.path.rstrip('/')}"
        + (f"?{query}" if query else "")
        + (f"#{fragment}" if fragment else ""),
        host=host,
        path=_real_path(parts.path),
        query=query,
        disguised=re.match(r"(?i)https?://[^/?#]*[@\\]", url) is not None,
        complete=complete,
    )


def _real_path(path: str) -> str:
    """claude.ai/referral/../public и claude.ai/%70ublic - это claude.ai/public."""
    parts: list[str] = []
    for part in unquote(path).split("/"):
        if part == "..":
            del parts[-1:]
        elif part not in ("", "."):
            parts.append(part)
    return "".join(f"/{part}" for part in parts)
