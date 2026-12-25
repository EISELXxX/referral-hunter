"""Какие сервисы ищем и какие адреса считаем официальными.

Новый сервис добавляется сюда, остальной код менять не нужно.
"""

import re
from dataclasses import dataclass


@dataclass(frozen=True)
class Service:
    name: str
    sites: tuple[str, ...]  # "домен" или "домен/раздел", если официальна только часть сайта
    words: str  # как сервис называют в тексте
    exact: str = ""  # для названия, которое бывает обычным словом: Cursor с большой буквы
    user_pages: tuple[str, ...] = ()  # здесь страницы создают сами пользователи
    conditions: tuple[str, ...] = ()  # только проверенное по условиям сервиса
    invite_conditions: tuple[str, ...] = ()  # то же, но о приглашениях
    code_link: str = ""  # адрес, к которому дописывают код. Только виденный в настоящих приглашениях
    code_shape: str = ""  # какой код к нему подходит

    def mentioned_in(self, text: str) -> bool:
        return re.search(self.exact or rf"(?i)\b(?:{self.words})\b", text) is not None


SERVICES = (
    Service(
        "Claude",
        ("claude.ai", "claude.com", "claude.dev", "anthropic.com"),
        "claude|anthropic|клод[а-яё]*",
        user_pages=("claude.ai/public", "claude.ai/share", "claude.ai/artifact", "claude.site"),
        # https://www.anthropic.com/legal/consumer-terms
        conditions=("Claude доступен с 18 лет",),
        # https://www.anthropic.com/legal/guest-pass-terms
        invite_conditions=(
            "пропуск сработает, только если подписки Claude у тебя ещё не было",
            "нужна карта: через 7 дней подписка станет платной, если её не отменить",
        ),
        code_link="https://claude.ai/referral/",
        code_shape="[A-Za-z0-9_-]{8,12}",
    ),
    Service(
        "ChatGPT",
        ("chatgpt.com", "openai.com"),
        "chat ?gpt|openai(?!-compatible)|codex",
        user_pages=(
            "chatgpt.com/share",
            "chatgpt.com/s",
            "chatgpt.com/g",
            "chatgpt.com/b",
            "chatgpt.site",
            "community.openai.com",
        ),
    ),
    Service(
        "Gemini",
        (
            "gemini.google.com",
            "gemini.google",
            "one.google.com",
            "aistudio.google.com",
            "ai.google.dev",
            "blog.google",
        ),
        "gemini|google ai(?! overview| mode| search)",
        user_pages=("gemini.google.com/share", "share.gemini.google", "aistudio.google.com/apps"),
        # https://one.google.com/about/google-ai-plans/
        conditions=("Gemini в подписке Google доступен с 18 лет",),
    ),
    Service(
        "Grok",
        ("x.ai", "grok.com", "grok.bot"),
        "(?:super)?grok",
        user_pages=("grok.com/share", "apps.grok.bot"),
        code_link="https://grok.com/refer/bot?code=",
        code_shape="[A-Z0-9]{12}",
    ),
    Service(
        "Perplexity",
        ("perplexity.ai",),
        "perplexity",
        user_pages=("perplexity.ai/search",),
        # https://www.perplexity.ai/hub/legal/terms-of-service, действует с 1 января 2027 года
        conditions=("с 2027 года Perplexity доступен с 18 лет",),
    ),
    # Cursor, Windsurf и Lovable - обычные слова, поэтому важна большая буква или уточнение.
    Service(
        "Cursor",
        ("cursor.com", "cursor.sh"),
        "cursor",
        exact=r"\b(?:Cursor|CURSOR|(?i:cursor (?:pro|ai|ide|credits)))\b",
        # https://cursor.com/terms-of-service
        conditions=("Cursor доступен с 18 лет",),
    ),
    Service(
        "Windsurf",
        ("windsurf.com", "codeium.com"),
        "windsurf",
        exact=r"\b(?:Windsurf|WINDSURF|(?i:windsurf (?:pro|ai)))\b",
    ),
    Service(
        "Lovable", ("lovable.dev",), "lovable", exact=r"\b(?:Lovable|LOVABLE)\b", user_pages=("lovable.app",)
    ),
    Service("Replit", ("replit.com",), "replit", user_pages=("replit.com/@", "replit.app", "replit.dev")),
    # https://adaptionlabs.ai/terms-of-service
    Service("Adaption", ("adaptionlabs.ai",), "adaption labs", conditions=("Adaption доступен с 18 лет",)),
    # https://openrouter.ai/terms
    Service("OpenRouter", ("openrouter.ai",), "open ?router", conditions=("OpenRouter доступен с 18 лет",)),
    Service(
        "GitHub Copilot",
        (
            "github.com/features/copilot",
            "github.com/education",
            "education.github.com",
            "blog.github.com/changelog",
        ),
        "copilot",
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

# Любое название сервиса, а во втором списке ещё и адрес: по ним видно, о чём фраза рядом.
NAMES = "|".join(s.words for s in SERVICES)
NAMES_AND_SITES = "|".join([NAMES, *(re.escape(x) for s in SERVICES for x in s.sites)])
