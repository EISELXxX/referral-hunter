"""Достаёт из текста все коды: и подписанные ("промокод: SHIP26"), и списком, как их пишут в комментариях.

Те же правила у приложения в Codes.kt. Что они одинаковы, проверяют примеры из shared/cases.json.
"""

import re

from .models import CheckedLink
from .offers import has_offer, near_service
from .services import NAMES, Service

# После просто "code" нужно двоеточие, иначе "Claude Code GUIDE" станет промокодом.
# Пробелов не больше трёх: без предела сотни пробелов подряд надолго подвесили бы бота.
_LABELLED = re.compile(
    r"(?:(?i:promo ?code|coupon(?: code)?|use code|промокод\w*|купон\w*)\s{0,3}(?i:is\b)?\s{0,3}[:\-–—]?"
    r"|(?i:\bcode|\bкод)\s{0,3}:)"
    r"\s{0,3}[\"'«`]?([A-Z0-9][A-Z0-9_-]{3,24})\b(?<!-)"
)
# О кодах вообще идёт речь. Без этого кодом стала бы любая RTX4090.
_CODE_TALK = re.compile(
    r"(?i)(?<!\w)(?:codes?|coupons?|referrals?|invites?|invitations?|pass(?:es)?|redeem)(?!\w)"
    r"|(?<!\w)код(?:ы|а|ов|ом|ами|у)?(?!\w)|промокод|купон|реферал|инвайт|приглаш|пропуск"
)
# Случайный набор знаков: заглавные с цифрами (JIG48GHE8) или вперемешку со строчными (hGkLmNpQrT).
_RANDOM = (
    r"(?:(?=[A-Za-z_-]*[0-9])(?=(?:[a-z0-9_-]*[A-Z]){2})[A-Za-z0-9][A-Za-z0-9_-]{5,23}"
    r"|(?=[A-Z]*[a-z]+[A-Z])(?=(?:[a-z]*[A-Z]){3})(?=(?:[A-Z]*[a-z]){2})[A-Za-z]{8,12})"
)
# Код стоит в начале строки или после запятой. Перед ним бывают номер и имя того, кто его прислал.
_LISTED = re.compile(
    r"(?m)(?:^|[,;|/]) ?(?:(?:[-•*–—>+]|[0-9]{1,3}[.)]) ?){0,2}(?:[^\n:,;|/]{1,40}: ?)?[\"'«`(]?"
    rf"({_RANDOM})(?![\w@./:-])"
    r"(?![\"'»`)]? ?[^\w\n]{0,3}"
    r"(?i:used|taken|gone|claimed|expired|dead|занят|использ|не работ|забрал|ист[её]к))"
)
_NOT_CODE = re.compile(
    rf"(?i)(?:rtx|gtx|gpt|sha|iso|covid|max|(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*)[-_]?[0-9]+x?"
    rf"|.*(?:{NAMES}|qwen|llama|deepseek).*"
)


def find_codes(words: str, links: list[CheckedLink]) -> tuple[str, ...]:
    """Коды в том порядке, в каком они стоят в тексте. Код, который уже есть в ссылке, не повторяем."""
    found = {m.start(1): m.group(1) for m in near_service(_LABELLED, words)}
    if found or (_CODE_TALK.search(words) and has_offer(words)):
        for match in _LISTED.finditer(words):
            if not _NOT_CODE.fullmatch(match.group(1)):
                found.setdefault(match.start(1), match.group(1))
    codes = dict.fromkeys(found[place] for place in sorted(found))
    return tuple(code for code in codes if not any(code in c.link.url for c in links))


def link_with(service: Service, code: str) -> str | None:
    """Готовая ссылка с кодом, если у сервиса есть такой адрес и код на него похож."""
    if service.code_link and re.fullmatch(service.code_shape, code):
        return service.code_link + code
    return None
