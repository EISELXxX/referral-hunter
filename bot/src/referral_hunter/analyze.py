"""Главное решение: есть ли в посте раздача и насколько она важна."""

import re

from .codes import find_codes, link_with
from .links import find_links
from .models import CheckedLink, Finding, Link, Post, Priority, Trust
from .offers import has_offer, plain_words
from .safety import check
from .services import SERVICES, Service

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
    r"(?i)\b(expired|no longer (works?|free)|(not|isn['’]t|wasn['’]t) free|sold out|ended(?! up))\b"
    r"|закончил|истёк|истек|не работает"
)
_CONTEST = re.compile(
    r"(?i)\b(to win|win (a |an |\d+ |free )|winners?|raffle|sweepstakes|contest|submit your entry)\b"
    r"|розыгрыш|разыгрыва|конкурс|победител"
)
# claude.ai/gift без продолжения - это магазин, где подписку покупают в подарок.
_INVITE_PATH = re.compile(
    r"(?i)/(referral|refer|ref|r|invite|invitation|join|guest|pass|redeem)(/|$)|/gift/."
)
_INVITE_QUERY = re.compile(r"(?i)(^|&)(referral|invite|code|promo|coupon)[a-z_]*=[^&]")
_REF = re.compile(r"(?:^|&)(?i:ref(?:errer|_?code|_?id)?)=([^&]+)")


def analyze(post: Post, asked: bool = False) -> Finding | None:
    """Возвращает находку или None, если писать не о чем. asked - человек сам спросил об этом тексте."""
    words = plain_words(post.text)
    checked = [check(link) for link in find_links(post.text)]
    codes = find_codes(words, checked)
    offer = bool(codes) or has_offer(words)
    # "Bug fix released" - обычная новость, поэтому без раздачи не считается.
    bypass = offer and bool(_BYPASS.search(words))
    expired = bool(_EXPIRED.search(words))

    linked = {c.service for c in checked if c.service}
    services = [s for s in SERVICES if s.name in linked or s.mentioned_in(words)]
    links = tuple(c for c in checked if _matters(c, offer, asked, bool(services)))

    if not links and not (services and offer and not expired) and not post.truncated:
        return None

    priority, reasons = _judge(words, post.truncated, links, codes, bypass, expired)
    built: tuple[str, ...] = ()
    # Если сервисов несколько, непонятно, чей это код.
    if priority <= Priority.GOOD and len(services) == 1:
        built = tuple(filter(None, (link_with(services[0], code) for code in codes)))
    if built:
        reasons += ("ссылка собрана из кода, его могли уже использовать",)
    names = tuple(s.name for s in services)
    conditions = _conditions(services, links, bool(built))
    return Finding(post, priority, names, links, codes, reasons, conditions, built)


def _matters(checked: CheckedLink, offer: bool, asked: bool, about_service: bool) -> bool:
    """Без раздачи ссылка - это просто новость. О подделке предупреждаем, только если о ней спросили."""
    if checked.trust is Trust.UNKNOWN:
        return offer and about_service
    warn = asked and checked.trust is Trust.SUSPICIOUS
    return offer or warn or checked.link.disguised or _is_invite(checked.link)


def _is_invite(link: Link, offer: bool = False) -> bool:
    if _INVITE_PATH.search(link.path) or _INVITE_QUERY.search(link.query):
        return True
    # В ref пишут и код приглашения, и откуда пришёл человек: ref=newsletter.
    ref = _REF.search(link.query)
    return ref is not None and (offer or re.search(r"[A-Z0-9]", ref.group(1)) is not None)


def _conditions(services: list[Service], links: tuple[CheckedLink, ...], built: bool) -> tuple[str, ...]:
    invited = {c.service for c in links if c.trust is Trust.OFFICIAL and _is_invite(c.link)}
    return tuple(
        condition
        for s in services
        for condition in s.conditions + (s.invite_conditions if built or s.name in invited else ())
    )


def _judge(
    words: str,
    truncated: bool,
    links: tuple[CheckedLink, ...],
    codes: tuple[str, ...],
    bypass: bool,
    expired: bool,
) -> tuple[Priority, tuple[str, ...]]:
    reasons = list(dict.fromkeys(c.reason for c in links))
    if any(c.link.restored for c in links):
        reasons.append("ссылка была разорвана, адрес собран заново")
    if codes:
        reasons.append("есть промокод")
    if _CONTEST.search(words):
        reasons.append("это конкурс: приз получат не все")
    if truncated:
        reasons.append("текст пришёл не целиком, важное может быть в конце поста")

    # Сначала опасное: официальная ссылка рядом с обманом не делает пост безопасным.
    if bypass:
        return Priority.RISKY, (*reasons, "похоже на обход правил: аккаунт могут закрыть")
    if any(c.trust is Trust.SUSPICIOUS for c in links):
        return Priority.RISKY, tuple(reasons)
    if expired:
        return Priority.CHECK, (*reasons, "похоже, предложение закончилось")

    usable = [c.link for c in links if c.trust is Trust.OFFICIAL and c.link.complete]
    if any(_is_invite(link, offer=True) for link in usable):
        return Priority.HOT, tuple(reasons)
    # Промокод рядом с чужим сайтом может быть вовсе не от сервиса, о котором пишут.
    if usable or (codes and all(c.trust is Trust.OFFICIAL for c in links)):
        return Priority.GOOD, tuple(reasons)
    if any(not c.link.complete for c in links):
        reasons.append("ссылка обрезана, открой сам пост")
    elif not links:
        reasons.append("в тексте нет ссылки, открой сам пост")
    return Priority.CHECK, tuple(reasons)
