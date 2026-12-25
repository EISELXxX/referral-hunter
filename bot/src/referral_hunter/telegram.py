"""Маленький клиент Telegram Bot API без сторонних библиотек."""

import json
import time
from collections.abc import Callable, Sequence
from http.client import HTTPException
from itertools import batched
from urllib.error import HTTPError
from urllib.request import Request, urlopen

MAX_FILE = 20 * 1024 * 1024  # больше Telegram ботам не отдаёт
_MAX_TEXT = 4096
_ATTEMPTS = 3


class TelegramError(Exception):
    """Telegram ответил отказом."""

    def __init__(self, code: int, description: str) -> None:
        super().__init__(f"Telegram ответил {code}: {description}")
        self.code = code


class NetworkError(Exception):
    """До Telegram не удалось достучаться."""


class Telegram:
    # Токен - часть адреса, поэтому адрес и исходные ошибки наружу не выпускаем.
    def __init__(
        self, token: str, base: str = "https://api.telegram.org", sleep: Callable[[float], None] = time.sleep
    ) -> None:
        self._api = f"{base}/bot{token}"
        self._files = f"{base}/file/bot{token}"
        self._sleep = sleep

    def call(self, method: str, wait: float = 0, **params):
        """[wait] - сколько секунд Telegram может держать запрос открытым."""
        request = Request(
            f"{self._api}/{method}", json.dumps(params).encode(), {"Content-Type": "application/json"}
        )
        for attempt in range(1, _ATTEMPTS + 1):
            try:
                return json.loads(self._open(request, wait + 20))["result"]
            except HTTPError as error:
                code, description, pause = _explain(error)
            if code != 429 or attempt == _ATTEMPTS:
                break
            self._sleep(pause)
        raise TelegramError(code, description)

    def send(
        self,
        chat_id: int,
        text: str,
        silent: bool = False,
        buttons: Sequence[tuple[str, str]] = (),
        in_row: int = 1,
    ) -> None:
        params = {
            "chat_id": chat_id,
            "text": _shorten(text),
            "disable_notification": silent,
            # Иначе Telegram сам откроет ссылку, чтобы показать картинку.
            "link_preview_options": {"is_disabled": True},
        }
        if buttons:
            keys = [{"text": label, "url": url} for label, url in buttons]
            keyboard = [list(row) for row in batched(keys, in_row)]
            try:
                self.call("sendMessage", **params, reply_markup={"inline_keyboard": keyboard})
                return
            except TelegramError as error:
                if error.code != 400:
                    raise
                # Адрес не подошёл для кнопки. В тексте он есть, поэтому отправляем без неё.
        self.call("sendMessage", **params)

    def download(self, file_id: str) -> bytes:
        path = self.call("getFile", file_id=file_id)["file_path"]
        try:
            return self._open(Request(f"{self._files}/{path}"), 60)
        except HTTPError as error:
            code = error.code
        raise TelegramError(code, "файл не скачался")

    def _open(self, request: Request, timeout: float) -> bytes:
        try:
            with urlopen(request, timeout=timeout) as response:
                return response.read()
        except HTTPError:
            raise
        except (OSError, HTTPException):
            pass
        raise NetworkError("нет связи с Telegram")


def _explain(error: HTTPError) -> tuple[int, str, float]:
    try:
        body = json.loads(error.read())
    except (ValueError, OSError):
        body = {}
    pause = (body.get("parameters") or {}).get("retry_after", 1)
    return error.code, body.get("description", "без объяснения"), pause


def _shorten(text: str) -> str:
    # Telegram считает длину в UTF-16: эмодзи занимает два места.
    raw = text.encode("utf-16-le")
    if len(raw) // 2 <= _MAX_TEXT:
        return text
    return raw[: (_MAX_TEXT - 1) * 2].decode("utf-16-le", errors="ignore") + "…"
