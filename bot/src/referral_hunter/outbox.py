"""Доставка находок владельцу: важное сразу, сомнительное одной тихой сводкой."""

from .message import buttons, digest, render
from .models import Finding, Priority
from .store import Store
from .telegram import Telegram

_LOUD = (Priority.HOT, Priority.GOOD)
_TOGETHER = 10


class Outbox:
    def __init__(self, api: Telegram, store: Store, owner: int) -> None:
        self._api = api
        self._store = store
        self._owner = owner

    @property
    def postponed(self) -> int:
        """Сколько находок ждут сводки."""
        return self._store.count_postponed()

    def say(self, text: str) -> None:
        self._api.send(self._owner, text)

    def send(self, finding: Finding) -> None:
        silent = finding.priority not in _LOUD
        self._api.send(self._owner, render(finding), silent=silent, buttons=buttons(finding))

    def deliver(self, finding: Finding) -> bool:
        """Отправляет то, о чём ещё не сообщали. Запоминает только отправленное."""
        new = self._store.only_new(finding)
        if new:
            self.send(new)
            self._store.save(new)
        return new is not None

    def postpone(self, finding: Finding) -> None:
        if new := self._store.only_new(finding):
            self._store.postpone(new)
        if self.postponed >= _TOGETHER:
            self.send_postponed()

    def send_postponed(self) -> None:
        rows = self._store.postponed(_TOGETHER)
        if rows:
            keys = [(str(number), row["url"]) for number, row in enumerate(rows, 1)]
            self._api.send(self._owner, digest(rows), silent=True, buttons=keys, in_row=5)
            self._store.drop_postponed(rows[-1]["id"])
