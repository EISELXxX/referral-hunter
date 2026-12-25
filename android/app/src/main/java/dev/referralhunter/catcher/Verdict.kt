package dev.referralhunter.catcher

/** Решение о посте. Чем раньше в списке, тем важнее. */
enum class Priority(val title: String) {
    /** Приглашение на официальном сайте: обычно их мало, важна скорость. */
    HOT("Приглашение"),

    /** Официальная акция или промокод. */
    GOOD("Акция"),

    /** Решить может только человек. */
    CHECK("Проверь сам"),

    /** Похоже на обман или обход правил. */
    RISKY("Осторожно"),
}

data class Verdict(
    val priority: Priority,
    val services: List<String>,
    val links: List<Link>,
    val codes: List<String>,
    val reasons: List<String>,
    val conditions: List<String>,
    /** Готовые ссылки, собранные из кодов. */
    val codeLinks: Map<String, Link> = emptyMap(),
) {
    /** Есть о чём говорить. Иначе это просто обрезанный пост, в котором могло быть что угодно. */
    val isAboutOffer: Boolean get() = services.isNotEmpty() || links.isNotEmpty()

    /** Раздачей можно воспользоваться сразу. */
    val isReady: Boolean get() = priority == Priority.HOT || priority == Priority.GOOD

    val title: String get() = when {
        priority != Priority.GOOD || bestLink != null -> priority.title
        codes.size > 1 -> "Промокоды"
        else -> "Промокод"
    }

    /** Причины без того, что и так видно на экране. В опасном посте важны только предупреждения. */
    val explanation: List<String>
        get() {
            val seen = if (priority != Priority.RISKY) emptyList() else links.filter { it.service != null }.map { it.safety.reason }
            return reasons - seen.toSet() - HAS_CODE + if (priority == Priority.RISKY) emptyList() else conditions
        }

    /** Что испортит радость от находки. Остальное объяснение ждёт в карточке. */
    val note: String? get() = listOf(BYPASS_NOTE, EXPIRED_NOTE, CONTEST_NOTE).firstOrNull { it in reasons }

    fun isReady(link: Link): Boolean = isReady && link in links && link.service != null && link.complete

    /** Какую ссылку открыть первой: приглашение важнее обычной страницы. */
    val bestLink: Link?
        get() = links.filter(::isReady).let { ready -> ready.firstOrNull { isInvite(it, offer = true) } ?: ready.firstOrNull() }
}

private const val HAS_CODE = "есть промокод"
private const val BYPASS_NOTE = "похоже на обход правил: аккаунт могут закрыть"
private const val EXPIRED_NOTE = "похоже, предложение закончилось"
private const val CONTEST_NOTE = "это конкурс: приз получат не все"

/** Не акция, а использование ошибки или обмана: за это могут закрыть аккаунт. */
private val BYPASS = anyCase(
    word(
        "buggy|bug|glitch(?:ed)?|exploit|loophole|bypass|crack(?:ed)?|carding|bin method|temp ?mail" +
            "|fake (?:id|student|card)|shared account|баг(?:а|и|ом|у)?",
    ) + "|" + word("guide|how to|trick") + "[^\\n]{0,30}(?<!$LETTER)verif" +
        "|(?:пройти|обойти) [^\\n]{0,20}(?:верификац|проверк)" +
        "|(?<!$LETTER)обход|глюк|лазейк|взлом|поддельн|общий аккаунт",
)
private val EXPIRED = anyCase(
    word("expired|no longer (?:works?|free)|(?:not|isn['’]t|wasn['’]t) free|sold out|ended(?! up)") +
        "|закончил|истёк|истек|не работает",
)
private val CONTEST = anyCase(
    word("to win|winners?|raffle|sweepstakes|contest|submit your entry") +
        "|(?<!$LETTER)win (?:a|an|[0-9]+|free) (?=$LETTER)|розыгрыш|разыгрыва|конкурс|победител",
)

/** claude.ai/gift без продолжения - это магазин, где подписку покупают в подарок. */
private val INVITE_PATH = anyCase("/(?:referral|refer|ref|r|invite|invitation|join|guest|pass|redeem)(?:/|$)|/gift/.")
private val INVITE_QUERY = anyCase("(?:^|&)(?:referral|invite|code|promo|coupon)[a-z_]*=[^&]")
private val REF = anyCase("(?:^|&)ref(?:errer|_?code|_?id)?=([^&]+)")

/**
 * Решает, есть ли в тексте раздача и насколько она важна. null - говорить не о чем. [asked] - человек сам спросил
 * об этом тексте. Те же правила у бота в analyze.py.
 */
fun judge(whole: String, truncated: Boolean, found: List<Link> = findLinks(whole), asked: Boolean = false): Verdict? {
    val words = plainWords(whole)
    val codes = findCodes(words, found)
    val offer = codes.isNotEmpty() || hasOffer(words)
    val expired = EXPIRED.containsMatchIn(words)

    val linked = found.mapNotNull { it.safety.service }
    val services = SERVICES.filter { it.name in linked || it.isMentionedIn(words) }
    val links = found.filter { matters(it, offer, asked, aboutService = services.isNotEmpty()) }
    if (links.isEmpty() && !(services.isNotEmpty() && offer && !expired) && !truncated) return null

    val reasons = links.map { it.safety.reason }.distinct().toMutableList()
    if (links.any { it.restored }) reasons += "ссылка была разорвана, адрес собран заново"
    if (codes.isNotEmpty()) reasons += HAS_CODE
    if (CONTEST.containsMatchIn(words)) reasons += CONTEST_NOTE
    if (truncated) reasons += "текст пришёл не целиком, важное может быть в конце поста"

    val usable = links.filter { it.safety.trust == Trust.OFFICIAL && it.complete }
    val priority = when {
        // Сначала опасное: официальная ссылка рядом с обманом не делает пост безопасным.
        // "Bug fix released" - обычная новость, поэтому без раздачи не считается.
        offer && BYPASS.containsMatchIn(words) -> {
            reasons += BYPASS_NOTE
            Priority.RISKY
        }
        links.any { it.safety.trust == Trust.SUSPICIOUS } -> Priority.RISKY
        expired -> {
            reasons += EXPIRED_NOTE
            Priority.CHECK
        }
        usable.any { isInvite(it, offer = true) } -> Priority.HOT
        // Промокод рядом с чужим сайтом может быть вовсе не от сервиса, о котором пишут.
        usable.isNotEmpty() || codes.isNotEmpty() && links.all { it.safety.trust == Trust.OFFICIAL } -> Priority.GOOD
        else -> {
            if (links.any { !it.complete }) reasons += "ссылка обрезана, открой сам пост"
            if (links.isEmpty()) reasons += "в тексте нет ссылки, открой сам пост"
            Priority.CHECK
        }
    }
    // Если сервисов несколько, непонятно, чей это код.
    val service = services.singleOrNull()?.takeIf { priority <= Priority.GOOD }
    val codeLinks = codes.mapNotNull { code -> service?.let { linkWith(it, code) }?.let { code to it } }.toMap()
    if (codeLinks.isNotEmpty()) reasons += "ссылка собрана из кода, его могли уже использовать"
    return Verdict(
        priority, services.map { it.name }, links, codes, reasons,
        conditions(services, links + codeLinks.values), codeLinks,
    )
}

/** Без раздачи ссылка - это просто новость. О подделке предупреждаем, только если о ней спросили. */
private fun matters(link: Link, offer: Boolean, asked: Boolean, aboutService: Boolean): Boolean {
    if (link.safety.trust == Trust.UNKNOWN) return offer && aboutService
    val warn = asked && link.safety.trust == Trust.SUSPICIOUS
    return offer || warn || link.disguised || isInvite(link)
}

private fun isInvite(link: Link, offer: Boolean = false): Boolean {
    if (INVITE_PATH.containsMatchIn(link.path) || INVITE_QUERY.containsMatchIn(link.query)) return true
    // В ref пишут и код приглашения, и откуда пришёл человек: ref=newsletter.
    val ref = REF.find(link.query)?.groupValues?.get(1) ?: return false
    return offer || ref.any { it in '0'..'9' || it in 'A'..'Z' }
}

private fun conditions(services: List<Service>, links: List<Link>): List<String> {
    val invited = links.filter { isInvite(it) }.mapNotNull { it.service }
    return services.flatMap { it.conditions + if (it.name in invited) it.inviteConditions else emptyList() }
}
