"""Превращает находку в текст сообщения."""

import re

from .models import Finding, Priority, Trust

_TITLES = {
    Priority.HOT: "🔥 Приглашение",
    Priority.GOOD: "🎁 Акция",
    Priority.CHECK: "👀 Проверь сам",
    Priority.RISKY: "⚠️ Осторожно",
}
_MAX_TEXT = 300


def render(finding: Finding) -> str:
    post = finding.post
    title = _TITLES[finding.priority]
    if finding.services:
        title += ": " + ", ".join(finding.services)
    text = post.text.strip()
    if len(text) > _MAX_TEXT:
        text = text[:_MAX_TEXT].rstrip() + "…"

    lines = [title, f"{post.author} в {post.source}", ""]
    lines += [c.link.url for c in finding.links if c.link.complete]
    lines += [f"Промокод: {code}" for code in finding.codes]
    lines += ["", text, ""]
    lines += [f"• {note}" for note in (*finding.reasons, *finding.conditions)]
    message = "\n".join(lines).replace("\n\n\n", "\n\n")
    # Опасный адрес должен быть виден, но не должен открываться случайным нажатием.
    for host in {c.link.host for c in finding.links if c.trust is Trust.SUSPICIOUS}:
        message = re.sub(re.escape(host), lambda m: m.group().replace(".", "[.]"), message, flags=re.I)
    return message


def buttons(finding: Finding) -> list[tuple[str, str]]:
    """Кнопки только для официальных ссылок. Остальные нужно сначала прочитать."""
    if finding.priority is Priority.RISKY:
        return []
    safe = [c.link for c in finding.links if c.trust is Trust.OFFICIAL and c.link.complete]
    return [(f"Открыть {link.host}", link.url) for link in safe[:5]]
