"""Есть ли в тексте раздача.

Ищем фразы, а не отдельные слова: "free", "pass" и "credits" есть в каждом втором посте об ИИ.
Такие же фразы у приложения в Offers.kt. Что они одинаковы, проверяют примеры из shared/cases.json.
"""

import re
import unicodedata
from collections.abc import Iterator

from .links import LINK, MAX_TEXT, tidy
from .services import NAMES, NAMES_AND_SITES

_NEAR = 100  # дальше от названия сервиса фраза обычно уже о другом

_SERVICE = f"(?:{NAMES})"
_PLAN = "(?:pro|plus|max|ultra|go|premium|advanced|core|business|team|code|studio|bot)"
_GOODS = "(?:credits|tokens|trials?|access|subscriptions?|memberships?|licen[sc]es?|pass(?:es)?|invites?)"
_TIME = "(?:days?|weeks?|months?|years?)"
_COUNT = "(?:[0-9]+|an?|one|two|three|four|six|twelve|first|full|whole|entire)"
_PEOPLE = (
    "(?:students?|teachers?|educators?|schools?|researchers?|veterans?|startups?|nonprofits?|maintainers?)"
)
_DATE = (
    "(?:the end|end of|next|tomorrow|tonight|midnight|[0-9]+"
    "|(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec|mon|tue|wed|thu|fri|sat|sun)[a-z]*)"
)
# Что бывает после раздачи. Без этого "free Claude guide" стал бы бесплатным Claude.
_END = (
    r"(?=\n| ?(?:$|[^\w \n$'’]|(?:for|until|till|through|during|this|today|now|right|with|via|if|while"
    r"|on|in|at|when|as|to try|to use)(?!\w)))"
)


def _any(most: int) -> str:
    """До most любых слов. В слове нет точки на конце, поэтому фраза не уйдёт в другое предложение."""
    return rf"(?:(?:u\.s\.|[\w$'’+/–—-]+(?:\.\w+)*) ){{0,{most}}}"


_ENGLISH = [
    "giveaways?|giving away|promo ?codes?|coupons?|redeem|(?:guest|free) pass(?:es)?",
    "(?:referral|invite|invitation|discount|guest|gift|bonus) (?:codes?|links?|spots?)",
    f"free (?:{_any(1)}{_SERVICE} )?(?:{_PLAN} )?{_any(1)}{_GOODS}",  # free Claude Code credits
    f"free (?:{_COUNT} |{_SERVICE} )?{_TIME}",  # free week of Claude
    f"free {_any(1)}{_SERVICE}(?: {_PLAN})*{_END}",  # free ChatGPT Plus
    f"{_SERVICE}(?: {_PLAN})* {_any(4)}for free{_END}",  # Claude Max for free
    f"{_SERVICE}(?: {_PLAN})* (?:(?:is|are|now|completely|100%) ){{0,3}}free{_END}"
    f"(?!,? (?:pro|plus|max|go|team|and|or)(?!\\w))",  # Cursor Pro is free, но не "ChatGPT Free, Pro"
    f"free for (?:{_COUNT} |the (?:first|next) )+{_TIME}",  # free for the first 3 months
    f"{_COUNT}[ -]{_TIME} {_any(5)}free",  # 3 months of ChatGPT Plus for free
    f"free for {_any(4)}{_PEOPLE}|{_PEOPLE} {_any(6)}free",  # students get Gemini free
    f"free[^.!?\\n]{{0,60}}? (?:(?:until|till|through) {_DATE}|this (?:week|weekend|month)|today only)",
    f"free for {_any(5)}(?:until|through) {_DATE}",  # free for U.S. teachers through June
    f"(?:get|claim|grab|win|receive|enjoy|gift(?:ing)?|offer(?:s|ing)?|giv(?:e|es|ing)|here['’]?s|with) "
    f"{_any(3)}{_COUNT} {_TIME} of {_any(2)}{_SERVICE}",  # get 2 weeks of Grok
    "(?:[0-9]+|one|two|three)[ -](?:day|week|month|year)s? (?:free )?trial",  # 7-day trial
    r"at no (?:extra |additional )?(?:cost|charge)|free of charge|complimentary",
    r"100% off|for \$0(?![.,]?[0-9])",  # но не "for $0.18"
    f"(?:{_SERVICE}|{_PLAN}|{_GOODS}|{_TIME}),? {_any(2)}on (?:us|me|the house)",  # Gemini, on us
    f"(?:bonus|extra|promotional) {_any(2)}credits",
    f"(?:get|claim|grab|receive|earn|gives?|giving|offers?|offering) {_any(4)}credits",
    r"\$ ?[0-9][0-9,.]*[km]? (?:in |of |worth of )?(?:free |api |bonus )*credits",  # $25 in credits
    r"[0-9]+ ?% (?:off|discount)|half (?:price|off)|limited[- ]time",
    f"(?:holiday|christmas|new year|student|special|launch|welcome) {_any(2)}"
    "(?:offers?|deals?|promos?|promotions?|discounts?)",
    f"(?:have|has|got|share|sharing|give|gives|giving|send|sending|spare|extra|unused|last|(?<!\\.)[0-9]+) "
    f"{_any(4)}(?:passes|invites|invitations)",  # I have 3 Claude passes
    f"(?:an?|one|extra|spare|my|last|this|[0-9]+) {_any(2)}{_SERVICE} {_any(2)}(?:pass|invite)",
    f"unlimited {_any(2)}{_SERVICE}",
]
_RUSSIAN = [
    "промокод|купон|раздач|разда[юёе]|реферал|в подарок|дарю|инвайт|халяв|скидк",
    "пробн[а-яё]+ (?:период|доступ|месяц|недел|верси|подписк)",
    f"(?:получ[а-яё]+|да[её]т|дают|дарят|начисл[а-яё]+) {_any(3)}(?:кредит|бонус)|за 0 ?(?:р|₽|[$])",
    "(?:гостев|пригласительн|бонусн|подарочн)[а-яё]+ код",
    "(?:гостев[а-яё]+|[0-9]+|есть|отда[а-яё]+|лишн[а-яё]+) (?:[а-яё]+ )?(?:пропуск|приглашени)",
    "бесплатн[а-яё]* (?!тариф|верси|план|аккаунт|гайд|курс|урок|шаблон|промпт)"
    f"{_any(3)}(?:{_SERVICE}|доступ|подписк|месяц|недел|год|дн[яе]|кредит|токен|pro|plus|max)",
    f"(?:{_SERVICE}|доступ|подписк|месяц|недел|год|дн[яе]|кредит)[а-яё]* {_any(4)}бесплатн(?:о|ы[мй]|ая?)"
    r"(?!\w)(?! (?:тариф|верси|план|аккаунт|гайд|курс))",
]
_OFFER = re.compile(rf"(?i)(?<!\w)(?:(?:{'|'.join(_ENGLISH)})(?!\w)|{'|'.join(_RUSSIAN)})")
_NAME = re.compile(f"(?i){NAMES_AND_SITES}")


def plain_words(text: str) -> str:
    """Текст без адресов: в них тоже бывают "free" и "referral". От адреса остаётся название сервиса."""

    def name(link: re.Match[str]) -> str:
        found = _NAME.search(link.group())
        return f"\n{found.group().lower() if found else ''}\n"

    # NFKC превращает 𝗙𝗥𝗘𝗘 в обычное FREE: в соцсетях так выделяют текст.
    return tidy(unicodedata.normalize("NFKC", LINK.sub(name, text[:MAX_TEXT])))


def names_service(text: str) -> bool:
    """Быстрая проверка для общего потока: там сервис назван в одном посте из сотен."""
    return _NAME.search(unicodedata.normalize("NFKC", text)) is not None


def has_offer(words: str) -> bool:
    return next(near_service(_OFFER, words), None) is not None


def near_service(pattern: re.Pattern[str], words: str) -> Iterator[re.Match[str]]:
    """Совпадения, рядом с которыми назван сервис."""
    names = [m.span() for m in _NAME.finditer(words)]
    for match in pattern.finditer(words):
        if any(max(start, match.start()) - min(end, match.end()) <= _NEAR for start, end in names):
            yield match
