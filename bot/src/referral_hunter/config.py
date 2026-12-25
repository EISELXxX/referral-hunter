"""Настройки и секреты. Хранятся в bot/.env, который не попадает в Git."""

import os
import re
from collections.abc import Mapping
from dataclasses import dataclass, field, replace
from pathlib import Path
from typing import Self

ENV_FILE = Path(__file__).resolve().parents[2] / ".env"


@dataclass(frozen=True)
class Config:
    path: Path
    token: str = field(repr=False)  # чтобы токен не попал в журнал или текст ошибки
    chat_id: int | None
    bluesky: bool = True  # следить за новыми постами Bluesky

    @classmethod
    def load(cls, path: Path = ENV_FILE, environ: Mapping[str, str] = os.environ) -> Self:
        """Переменные окружения важнее файла: на сервере файла не будет."""
        text = path.read_text(encoding="utf-8-sig") if path.exists() else ""
        values = {
            key: value.strip("\"'")
            for key, value in re.findall(r"(?m)^[ \t]*(\w+)[ \t]*=[ \t]*(.*?)[ \t]*$", text)
        }
        values |= {k: v for k, v in environ.items() if k.startswith("TELEGRAM_") or k == "BLUESKY"}
        chat = values.get("TELEGRAM_CHAT_ID", "")
        return cls(
            path,
            token=values.get("TELEGRAM_TOKEN", ""),
            chat_id=int(chat) if chat.lstrip("-").isdigit() else None,
            bluesky=values.get("BLUESKY") != "0",
        )

    def save_chat_id(self, chat_id: int) -> Self:
        text = self.path.read_text(encoding="utf-8-sig") if self.path.exists() else ""
        line = f"TELEGRAM_CHAT_ID={chat_id}"
        text, changed = re.subn(r"(?m)^[ \t]*TELEGRAM_CHAT_ID[ \t]*=.*$", line, text, count=1)
        if not changed:
            text = f"{text.rstrip()}\n{line}\n".lstrip()
        self.path.write_text(text, encoding="utf-8")
        return replace(self, chat_id=chat_id)
