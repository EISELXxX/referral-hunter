"""Какие сервисы ищем и какие адреса считаем официальными.

Новый сервис добавляется сюда, остальной код менять не нужно.
"""

import re
from dataclasses import dataclass


@dataclass(frozen=True)
class Service:
    name: str
    sites: tuple[str, ...]  # "домен" или "домен/раздел", если официальна только часть сайта
    mention: str  # как сервис называют в тексте
    user_pages: tuple[str, ...] = ()  # здесь страницы создают сами пользователи
    condition: str = ""  # только проверенное по условиям сервиса

    def mentioned_in(self, text: str) -> bool:
        return re.search(self.mention, text) is not None


SERVICES = (
    Service(
        "Claude",
        ("claude.ai", "claude.com", "anthropic.com"),
        r"(?i)\b(claude|anthropic)\b|клод",
        ("claude.ai/public", "claude.ai/share", "claude.site"),
        "Claude доступен с 18 лет",
    ),
    Service(
        "ChatGPT",
        ("chatgpt.com", "openai.com"),
        r"(?i)\b(chat ?gpt|openai|codex)\b",
        ("chatgpt.com/share", "chatgpt.com/g", "chatgpt.site"),
    ),
    Service(
        "Gemini",
        (
            "gemini.google.com",
            "gemini.google",
            "one.google.com",
            "aistudio.google.com",
            "ai.google.dev",
        ),
        r"(?i)\b(gemini|google ai (pro|ultra|studio))\b",
        ("gemini.google.com/share",),
    ),
    Service("Grok", ("x.ai", "grok.com"), r"(?i)\b(super)?grok\b", ("grok.com/share",)),
    Service("Perplexity", ("perplexity.ai",), r"(?i)\bperplexity\b", ("perplexity.ai/search",)),
    # Cursor и Windsurf - обычные слова, поэтому важна большая буква или уточнение.
    Service("Cursor", ("cursor.com", "cursor.sh"), r"\bCursor\b|(?i:\bcursor (pro|ai|ide|credits)\b)"),
    Service("Windsurf", ("windsurf.com", "codeium.com"), r"\bWindsurf\b|(?i:\bwindsurf (pro|ai)\b)"),
    Service("Lovable", ("lovable.dev",), r"\bLovable\b|(?i:\blovable\.dev\b)", ("lovable.app",)),
    Service("Replit", ("replit.com",), r"(?i)\breplit\b", ("replit.com/@", "replit.app", "replit.dev")),
    Service("Adaption", ("adaptionlabs.ai",), r"(?i)\badaption labs\b"),
    Service("OpenRouter", ("openrouter.ai",), r"(?i)\bopen ?router\b"),
    Service(
        "GitHub Copilot",
        ("github.com/features/copilot", "github.com/education", "education.github.com"),
        r"(?i)\bcopilot\b",
    ),
)


def _covers(site: str, host: str, path: str) -> bool:
    domain, _, section = site.partition("/")
    if host != domain and not host.endswith("." + domain):
        return False
    if not section:
        return True
    wanted = "/" + section
    # "@" - начало имени пользователя, после него граница раздела не нужна.
    return path == wanted or path.startswith(wanted + ("" if section.endswith("@") else "/"))


def official_service(host: str, path: str) -> Service | None:
    return next((s for s in SERVICES if any(_covers(x, host, path) for x in s.sites)), None)


def user_page_service(host: str, path: str) -> Service | None:
    return next((s for s in SERVICES if any(_covers(x, host, path) for x in s.user_pages)), None)


OFFICIAL_HOSTS = tuple(x for s in SERVICES for x in s.sites if "/" not in x)
