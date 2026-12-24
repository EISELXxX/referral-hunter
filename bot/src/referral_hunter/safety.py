"""Решает, можно ли верить адресу. Сами сайты не открывает."""

import ipaddress
import re

from .models import CheckedLink, Link, Trust
from .services import official_service, user_page_service

_BRANDS = {
    "claude": "Claude",
    "anthropic": "Claude",
    "chatgpt": "ChatGPT",
    "openai": "ChatGPT",
    "gemini": "Gemini",
    "grok": "Grok",
    "perplexity": "Perplexity",
    "cursor": "Cursor",
    "windsurf": "Windsurf",
    "lovable": "Lovable",
    "replit": "Replit",
    "openrouter": "OpenRouter",
    "copilot": "GitHub Copilot",
}
_SHORTENERS = {
    "bit.ly", "t.co", "tinyurl.com", "goo.gl", "is.gd", "cutt.ly", "rb.gy", "ow.ly", "clck.ru",
    "t.ly", "shorturl.at",
}  # fmt: skip
_LOOKALIKE = str.maketrans("013457", "oleast")


def check(link: Link) -> CheckedLink:
    def result(trust: Trust, reason: str, service: str | None = None) -> CheckedLink:
        return CheckedLink(link, trust, service, reason)

    if link.has_userinfo:
        return result(Trust.SUSPICIOUS, f"ссылка притворяется другим сайтом, на деле ведёт на {link.host}")
    if _is_ip(link.host):
        return result(Trust.SUSPICIOUS, "вместо имени сайта указан IP-адрес")
    if "xn--" in link.host or not link.host.isascii():
        return result(Trust.SUSPICIOUS, "в адресе буквы, похожие на латинские")

    # Раньше проверки домена: на claude.ai/public страницу может сделать кто угодно.
    if service := user_page_service(link.host, link.path):
        return result(
            Trust.UNKNOWN, f"страницу на {link.host} создал пользователь, а не {service.name}", service.name
        )
    if service := official_service(link.host, link.path):
        return result(Trust.OFFICIAL, f"официальный сайт {service.name}", service.name)

    if link.host in _SHORTENERS:
        return result(Trust.UNKNOWN, "короткая ссылка скрывает настоящий адрес")
    if brand := _imitated_brand(link.host):
        return result(Trust.SUSPICIOUS, f"{link.host} похож на {brand}, но это не официальный сайт", brand)
    return result(Trust.UNKNOWN, f"сайт {link.host} не в списке официальных")


def _is_ip(host: str) -> bool:
    try:
        ipaddress.ip_address(host)
    except ValueError:
        return False
    return True


def _imitated_brand(host: str) -> str | None:
    words = [w for w in re.split(r"[.-]", host.rpartition(".")[0]) if w]
    for word in words:
        plain = word.translate(_LOOKALIKE)
        for brand, service in _BRANDS.items():
            if brand in word or brand in plain:
                return service
            if len(brand) >= 6 and _one_typo_apart(plain, brand):
                return service
    return None


def _one_typo_apart(a: str, b: str) -> bool:
    """Одна лишняя, пропущенная или другая буква либо две соседние переставлены."""
    if abs(len(a) - len(b)) > 1 or a == b:
        return False
    start = 0
    while start < min(len(a), len(b)) and a[start] == b[start]:
        start += 1
    x, y = a[start:], b[start:]
    swapped = len(x) > 1 and len(y) > 1 and x[0] == y[1] and x[1] == y[0] and x[2:] == y[2:]
    return swapped or x[1:] == y[1:] or x[1:] == y or x == y[1:]
