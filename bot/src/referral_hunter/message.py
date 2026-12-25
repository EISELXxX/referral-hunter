"""Превращает находку в текст сообщения."""

import re
from collections.abc import Mapping, Sequence

from .links import LINK
from .models import Finding, Priority, Trust

_TITLES = {
    Priority.HOT: "🔥 Приглашение",
    Priority.GOOD: "🎁 Акция",
    Priority.CHECK: "👀 Проверь сам",
    Priority.RISKY: "⚠️ Осторожно",
}
_MAX_TEXT = 300
_MAX_BRIEF = 200


def render(finding: Finding) -> str:
    post = finding.post
    title = _TITLES[finding.priority]
    if finding.services:
        title += ": " + ", ".join(finding.services)
    text = _cut(post.text.strip(), _MAX_TEXT)

    lines = [title, f"{post.author} в {post.source}" if post.author else post.source, ""]
    lines += [c.link.url for c in finding.links if c.link.complete]
    for code in finding.codes:
        ready = next((url for url in finding.code_links if url.endswith(code)), None)
        lines.append(ready or f"Промокод: {code}")
    lines += ["", text, ""]
    lines += [f"• {note}" for note in (*finding.reasons, *finding.conditions)]
    message = "\n".join(lines).replace("\n\n\n", "\n\n")
    # Опасный адрес должен быть виден, но не должен открываться случайным нажатием.
    for host in {c.link.host for c in finding.links if c.trust is Trust.SUSPICIOUS}:
        message = re.sub(re.escape(host), lambda m: m.group().replace(".", "[.]"), message, flags=re.I)
    return message


def buttons(finding: Finding) -> list[tuple[str, str]]:
    """Кнопки только для официальных ссылок и самого поста. Остальные ссылки нужно сначала прочитать."""
    if finding.priority is Priority.RISKY:
        return []
    safe = [c.link for c in finding.links if c.trust is Trust.OFFICIAL and c.link.complete]
    links = [(f"Открыть {link.host}", link.url) for link in safe[:5]]
    return links + [("Открыть пост", finding.post.url)] if finding.post.url else links


def brief(finding: Finding) -> str:
    """Находка одной строкой. Адресов здесь нет: их покажет сам пост."""
    text = " ".join(LINK.sub(" ", finding.post.text).split())
    return ". ".join(filter(None, [", ".join(finding.services), _cut(text, _MAX_BRIEF)]))


def digest(rows: Sequence[Mapping[str, str]]) -> str:
    lines = [f"{number}. {row['line']}" for number, row in enumerate(rows, 1)]
    return "\n\n".join(["👀 Проверь сам. Пост откроет кнопка с его номером.", *lines])


def _cut(text: str, limit: int) -> str:
    return text if len(text) <= limit else text[:limit].rstrip() + "…"
