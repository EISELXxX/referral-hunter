"""Главное решение: есть ли в посте раздача и насколько она важна."""

import re

from .links import find_links
from .models import CheckedLink, Finding, Post, Priority, Trust
from .safety import check
from .services import SERVICES

_OFFER = re.compile(
    r"""(?ix)
    \b(free|giveaway|giving\ away|promo(\ ?code)?|coupon|referral|invites?|guest\ pass(es)?|pass(es)?
      |credits?|trial|redeem|discount|unlimited|\d+%\ off)\b
    | бесплатн | раздач | разда[юёе] | промокод | реферал | приглашени | пропуск | купон | кредит
    | скидк | в\ подарок | пробн
    """
)
# Не акция, а использование ошибки или обмана: за это могут закрыть аккаунт.
_BYPASS = re.compile(
    r"""(?ix)
    \b(buggy|bug|glitch(ed)?|exploit|loophole|bypass|crack(ed)?|carding|bin\ method|temp\ ?mail
      |fake\ (id|student|card)|shared\ account)\b
    | \b(guide|how\ to|trick)\b.{0,30}\bverif | (пройти|обойти)\ .{0,20}(верификац|проверк)
    | \bобход | \bбаг(а|и|ом|у)?\b | глюк | лазейк | взлом | поддельн | общий\ аккаунт
    """
)
_EXPIRED = re.compile(
    r"(?i)\b(expired|no longer (works?|free)|not free|sold out|ended)\b|закончил|истёк|истек|не работает"
)
_CONTEST = re.compile(
    r"(?i)\b(to win|win (a |an |\d+ |free )|winners?|raffle|sweepstakes|contest|submit your entry)\b"
    r"|розыгрыш|разыгрыва|конкурс|победител"
)
_INVITE_PATH = re.compile(r"(?i)/(referral|refer|ref|r|invite|invitation|join|guest|pass|redeem|gift)(/|$)")
_INVITE_QUERY = re.compile(r"(?i)(^|&)(ref|referral|referrer|invite|code|promo|coupon)[a-z_]*=[^&]")
# После просто "code" нужно двоеточие, иначе "Claude Code GUIDE" станет промокодом.
_CODE = re.compile(
    r"(?:(?i:promo ?code|coupon(?: code)?|use code|промокод\w*|купон\w*)\s*(?i:is\b)?\s*[:\-–—]?"
    r"|(?i:\bcode|\bкод)\s*:)"
    r"\s*[\"'«`]?([A-Z0-9][A-Z0-9_-]{3,24})\b"
)


def analyze(post: Post) -> Finding | None:
    """Возвращает находку или None, если писать не о чем."""
    text = post.text
    offer = bool(_OFFER.search(text))
    # "Bug fix released" - обычная новость, поэтому без слов о раздаче не считается.
    bypass = offer and bool(_BYPASS.search(text))
    expired = bool(_EXPIRED.search(text))
    codes = tuple(dict.fromkeys(_CODE.findall(text)))
    checked = [check(link) for link in find_links(text)]

    linked = {c.service for c in checked if c.service}
    services = tuple(s.name for s in SERVICES if s.name in linked or s.mentioned_in(text))
    links = tuple(c for c in checked if _matters(c, offer, bool(services)))

    about_offer = bool(services) and (offer or bool(codes)) and not expired
    if not links and not about_offer and not post.truncated:
        return None

    priority, reasons = _judge(post, links, codes, bypass, expired)
    conditions = tuple(s.condition for s in SERVICES if s.name in services and s.condition)
    return Finding(post, priority, services, links, codes, reasons, conditions)


def _matters(checked: CheckedLink, offer: bool, about_service: bool) -> bool:
    if checked.trust is Trust.OFFICIAL:
        return offer or _is_invite(checked) or not checked.link.complete
    if checked.trust is Trust.SUSPICIOUS:
        return offer or about_service
    return offer and about_service


def _is_invite(checked: CheckedLink) -> bool:
    link = checked.link
    return bool(_INVITE_PATH.search(link.path) or _INVITE_QUERY.search(link.query))


def _judge(
    post: Post, links: tuple[CheckedLink, ...], codes: tuple[str, ...], bypass: bool, expired: bool
) -> tuple[Priority, tuple[str, ...]]:
    reasons = [c.reason for c in links]
    if any(c.link.restored for c in links):
        reasons.append("ссылка была разорвана, адрес собран заново")
    if codes:
        reasons.append("есть промокод")
    if _CONTEST.search(post.text):
        reasons.append("это конкурс: приз получат не все")
    if post.truncated:
        reasons.append("текст пришёл не целиком, важное может быть в конце поста")

    # Сначала опасное: официальная ссылка рядом с обманом не делает пост безопасным.
    if bypass:
        return Priority.RISKY, (*reasons, "похоже на обход правил: аккаунт могут закрыть")
    if any(c.trust is Trust.SUSPICIOUS for c in links):
        return Priority.RISKY, tuple(reasons)
    if expired:
        return Priority.CHECK, (*reasons, "похоже, предложение закончилось")

    usable = [c for c in links if c.trust is Trust.OFFICIAL and c.link.complete]
    if any(_is_invite(c) for c in usable):
        return Priority.HOT, tuple(reasons)
    if usable or codes:
        return Priority.GOOD, tuple(reasons)
    if any(not c.link.complete for c in links):
        reasons.append("ссылка обрезана, открой сам пост")
    elif not links:
        reasons.append("в тексте нет ссылки, открой сам пост")
    return Priority.CHECK, tuple(reasons)
