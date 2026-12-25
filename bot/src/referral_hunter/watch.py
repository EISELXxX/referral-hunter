"""Следит за источником и сообщает о находках. Сбой источника не мешает остальному боту."""

import time
import traceback
from collections import deque
from collections.abc import Callable, Iterator
from contextlib import closing
from typing import Protocol

from .analyze import analyze
from .models import Post, Priority
from .offers import names_service
from .outbox import Outbox
from .telegram import NetworkError, TelegramError
from .websocket import WebSocketError

_MAX_PAUSE = 60
# Писать в открытый источник может кто угодно. Без предела чужой спам звенел бы всю ночь.
_LOUD_PER_HOUR = 10


class Source(Protocol):
    name: str

    def posts(self) -> Iterator[Post]:
        """Отдаёт посты, пока есть связь. Следующий вызов продолжает с того же места."""


class Watcher:
    def __init__(self, source: Source) -> None:
        self._source = source
        self._checked = 0
        self._last: float | None = None  # когда пришёл последний пост
        self._works = True
        self._rang: deque[float] = deque(maxlen=_LOUD_PER_HOUR)

    def run(self, outbox: Outbox, sleep: Callable[[float], None] = time.sleep) -> None:
        pause = 1
        while True:
            try:
                with closing(self._source.posts()) as posts:
                    for post in posts:
                        self._checked += 1
                        self._last = time.monotonic()
                        self._works = True
                        self._handle(post, outbox, sleep)
                        pause = 1
            except WebSocketError as error:
                print(f"{self._source.name}: {error}. Повторю через {pause} с.")
            except Exception:
                traceback.print_exc()
            self._works = False
            sleep(pause)
            pause = min(pause * 2, _MAX_PAUSE)

    def status(self) -> str:
        name = self._source.name
        if self._last is None:
            wait = (
                "подключаюсь." if self._works else "связи нет, пробую снова. Ни одного поста пока не пришло."
            )
            return f"{name}: {wait}"
        ago = _ago(time.monotonic() - self._last)
        if self._works:
            return f"{name}: слежу. Проверено постов: {self._checked}, последний {ago}."
        return f"{name}: связи нет, пробую снова. Последний пост был {ago}."

    def _handle(self, post: Post, outbox: Outbox, sleep: Callable[[float], None]) -> None:
        try:
            finding = analyze(post) if names_service(post.text) else None
        except Exception:
            traceback.print_exc()  # один странный пост не должен остановить остальные
            return
        # О подделке предупреждаем того, кто мог её увидеть. Чужой пост из общего потока владелец не видел.
        if finding is None or finding.priority is Priority.RISKY:
            return
        now = time.monotonic()
        quiet = len(self._rang) == _LOUD_PER_HOUR and now - self._rang[0] < 3600
        if finding.priority is Priority.CHECK or quiet:
            _insist(lambda: outbox.postpone(finding), sleep)
        elif _insist(lambda: outbox.deliver(finding), sleep):
            self._rang.append(now)


def _insist(send: Callable[[], bool | None], sleep: Callable[[float], None]) -> bool | None:
    """Повторяет отправку, пока Telegram недоступен. Источник тем временем подождёт."""
    pause = 1
    while True:
        try:
            return send()
        except (NetworkError, TelegramError) as error:
            print(f"{error}. Находка не отправлена.")
            if isinstance(error, TelegramError) and error.code == 400:
                return False  # повтор не поможет: Telegram не нравится само сообщение
            sleep(pause)
            pause = min(pause * 2, _MAX_PAUSE)


def _ago(seconds: float) -> str:
    minutes = int(seconds // 60)
    if minutes < 1:
        return "только что"
    return f"{minutes} мин назад" if minutes < 60 else f"{minutes // 60} ч назад"
