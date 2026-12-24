"""Помнит, о чём уже сообщали. Работает и после перезапуска."""

import hashlib
import re
import sqlite3
from dataclasses import replace
from datetime import UTC, datetime
from pathlib import Path
from typing import Self

from .models import Finding

_SCHEMA = """
CREATE TABLE IF NOT EXISTS found (
    id INTEGER PRIMARY KEY,
    key TEXT NOT NULL UNIQUE,
    found_at TEXT NOT NULL,
    priority INTEGER NOT NULL,
    services TEXT NOT NULL,
    source TEXT NOT NULL,
    author TEXT NOT NULL,
    target TEXT NOT NULL,
    text TEXT NOT NULL
)
"""


class Store:
    def __init__(self, path: str | Path) -> None:
        self._db = sqlite3.connect(path)
        self._db.row_factory = sqlite3.Row
        self._db.execute(_SCHEMA)

    def __enter__(self) -> Self:
        return self

    def __exit__(self, *_: object) -> None:
        self._db.close()

    def only_new(self, finding: Finding) -> Finding | None:
        """Оставляет ссылки и коды, о которых ещё не сообщали.

        Ничего не записывает. Вызывай save после отправки: если она сорвётся,
        находка не потеряется.
        """
        links = tuple(c for c in finding.links if not self._seen(c.link.key))
        codes = tuple(code for code in finding.codes if not self._seen(_code_key(finding, code)))
        if finding.links or finding.codes:
            return replace(finding, links=links, codes=codes) if links or codes else None
        return None if self._seen(_text_key(finding)) else finding

    def save(self, finding: Finding) -> None:
        targets = {c.link.key: c.link.url for c in finding.links}
        targets |= {_code_key(finding, code): code for code in finding.codes}
        if not targets:
            targets = {_text_key(finding): ""}
        now = datetime.now(UTC).isoformat()
        post = finding.post
        with self._db:
            self._db.executemany(
                "INSERT OR IGNORE INTO found "
                "(key, found_at, priority, services, source, author, target, text) "
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                [
                    (
                        key,
                        now,
                        finding.priority,
                        ", ".join(finding.services),
                        post.source,
                        post.author,
                        target,
                        post.text,
                    )
                    for key, target in targets.items()
                ],
            )

    def history(self, limit: int = 50) -> list[sqlite3.Row]:
        return self._db.execute("SELECT * FROM found ORDER BY id DESC LIMIT ?", (limit,)).fetchall()

    def _seen(self, key: str) -> bool:
        return self._db.execute("SELECT 1 FROM found WHERE key = ?", (key,)).fetchone() is not None


def _code_key(finding: Finding, code: str) -> str:
    # Один и тот же код может действовать в разных сервисах.
    return f"code:{','.join(finding.services)}:{code}"


def _text_key(finding: Finding) -> str:
    words = " ".join(re.findall(r"\w+", finding.post.text.lower()))
    return "text:" + hashlib.sha256(f"{finding.post.author}\n{words}".encode()).hexdigest()
