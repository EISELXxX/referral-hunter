package dev.referralhunter.catcher

import java.text.Normalizer

/*
 * Есть ли в тексте раздача. Ищем фразы, а не отдельные слова: "free", "pass" и "credits" есть в каждом втором
 * посте об ИИ. Такие же фразы у бота в offers.py. Что они одинаковы, проверяют примеры из shared/cases.json.
 */

/** Дальше от названия сервиса фраза обычно уже о другом. */
private const val NEAR = 100

private val SERVICE = "(?:$NAMES)"
private const val PLAN = "(?:pro|plus|max|ultra|go|premium|advanced|core|business|team|code|studio|bot)"
private const val GOODS =
    "(?:credits|tokens|trials?|access|subscriptions?|memberships?|licen[sc]es?|pass(?:es)?|invites?)"
private const val TIME = "(?:days?|weeks?|months?|years?)"
private const val COUNT = "(?:[0-9]+|an?|one|two|three|four|six|twelve|first|full|whole|entire)"
private const val PEOPLE =
    "(?:students?|teachers?|educators?|schools?|researchers?|veterans?|startups?|nonprofits?|maintainers?)"
private const val DATE = "(?:the end|end of|next|tomorrow|tonight|midnight|[0-9]+" +
    "|(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec|mon|tue|wed|thu|fri|sat|sun)[a-z]*)"

/** Что бывает после раздачи. Без этого "free Claude guide" стал бы бесплатным Claude. */
private const val END = """(?=\n| ?(?:$|[^\p{L}\p{N}_ \n\$'’]|(?:for|until|till|through|during|this|today|now|right""" +
    """|with|via|if|while|on|in|at|when|as|to try|to use)(?!$LETTER)))"""

/** До [most] любых слов. В слове нет точки на конце, поэтому фраза не уйдёт в другое предложение. */
private fun any(most: Int) = """(?:(?:u\.s\.|[\p{L}\p{N}_\$'’+/–—-]+(?:\.$LETTER+)*) ){0,$most}"""

private val ENGLISH = listOf(
    "giveaways?|giving away|promo ?codes?|coupons?|redeem|(?:guest|free) pass(?:es)?",
    "(?:referral|invite|invitation|discount|guest|gift|bonus) (?:codes?|links?|spots?)",
    "free (?:${any(1)}$SERVICE )?(?:$PLAN )?${any(1)}$GOODS", // free Claude Code credits
    "free (?:$COUNT |$SERVICE )?$TIME", // free week of Claude
    "free ${any(1)}$SERVICE(?: $PLAN)*$END", // free ChatGPT Plus
    "$SERVICE(?: $PLAN)* ${any(4)}for free$END", // Claude Max for free
    "$SERVICE(?: $PLAN)* (?:(?:is|are|now|completely|100%) ){0,3}free$END" +
        "(?!,? (?:pro|plus|max|go|team|and|or)(?!$LETTER))", // Cursor Pro is free, но не "ChatGPT Free, Pro"
    "free for (?:$COUNT |the (?:first|next) )+$TIME", // free for the first 3 months
    "$COUNT[ -]$TIME ${any(5)}free", // 3 months of ChatGPT Plus for free
    "free for ${any(4)}$PEOPLE|$PEOPLE ${any(6)}free", // students get Gemini free
    "free[^.!?\\n]{0,60}? (?:(?:until|till|through) $DATE|this (?:week|weekend|month)|today only)",
    "free for ${any(5)}(?:until|through) $DATE", // free for U.S. teachers through June
    "(?:get|claim|grab|win|receive|enjoy|gift(?:ing)?|offer(?:s|ing)?|giv(?:e|es|ing)|here['’]?s|with) " +
        "${any(3)}$COUNT $TIME of ${any(2)}$SERVICE", // get 2 weeks of Grok
    "(?:[0-9]+|one|two|three)[ -](?:day|week|month|year)s? (?:free )?trial", // 7-day trial
    "at no (?:extra |additional )?(?:cost|charge)|free of charge|complimentary",
    """100% off|for \$0(?![.,]?[0-9])""", // но не "for $0.18"
    "(?:$SERVICE|$PLAN|$GOODS|$TIME),? ${any(2)}on (?:us|me|the house)", // Gemini, on us
    "(?:bonus|extra|promotional) ${any(2)}credits",
    "(?:get|claim|grab|receive|earn|gives?|giving|offers?|offering) ${any(4)}credits",
    """\$ ?[0-9][0-9,.]*[km]? (?:in |of |worth of )?(?:free |api |bonus )*credits""", // $25 in credits
    "[0-9]+ ?% (?:off|discount)|half (?:price|off)|limited[- ]time",
    "(?:holiday|christmas|new year|student|special|launch|welcome) ${any(2)}" +
        "(?:offers?|deals?|promos?|promotions?|discounts?)",
    "(?:have|has|got|share|sharing|give|gives|giving|send|sending|spare|extra|unused|last|(?<!\\.)[0-9]+) " +
        "${any(4)}(?:passes|invites|invitations)", // I have 3 Claude passes
    "(?:an?|one|extra|spare|my|last|this|[0-9]+) ${any(2)}$SERVICE ${any(2)}(?:pass|invite)",
    "unlimited ${any(2)}$SERVICE",
)
private val RUSSIAN = listOf(
    "промокод|купон|раздач|разда[юёе]|реферал|в подарок|дарю|инвайт|халяв|скидк",
    "пробн[а-яё]+ (?:период|доступ|месяц|недел|верси|подписк)",
    "(?:получ[а-яё]+|да[её]т|дают|дарят|начисл[а-яё]+) ${any(3)}(?:кредит|бонус)|за 0 ?(?:р|₽|[$])",
    "(?:гостев|пригласительн|бонусн|подарочн)[а-яё]+ код",
    "(?:гостев[а-яё]+|[0-9]+|есть|отда[а-яё]+|лишн[а-яё]+) (?:[а-яё]+ )?(?:пропуск|приглашени)",
    "бесплатн[а-яё]* (?!тариф|верси|план|аккаунт|гайд|курс|урок|шаблон|промпт)" +
        "${any(3)}(?:$SERVICE|доступ|подписк|месяц|недел|год|дн[яе]|кредит|токен|pro|plus|max)",
    "(?:$SERVICE|доступ|подписк|месяц|недел|год|дн[яе]|кредит)[а-яё]* ${any(4)}бесплатн(?:о|ы[мй]|ая?)" +
        "(?!$LETTER)(?! (?:тариф|верси|план|аккаунт|гайд|курс))",
)
private val OFFER = anyCase(
    "(?<!$LETTER)(?:(?:${ENGLISH.joinToString("|")})(?!$LETTER)|${RUSSIAN.joinToString("|")})",
)
private val NAME = anyCase(NAMES_AND_SITES)

/** Текст без адресов: в них тоже бывают "free" и "referral". От адреса остаётся название сервиса. */
fun plainWords(text: String): String {
    val withoutLinks = LINK.replace(text.take(MAX_TEXT)) { "\n${NAME.find(it.value)?.value.orEmpty().lowercase()}\n" }
    // NFKC превращает 𝗙𝗥𝗘𝗘 в обычное FREE: в соцсетях так выделяют текст.
    return tidy(Normalizer.normalize(withoutLinks, Normalizer.Form.NFKC))
}

fun hasOffer(words: String): Boolean = nearService(OFFER, words).any()

/** Совпадения, рядом с которыми назван сервис. */
fun nearService(pattern: Regex, words: String): Sequence<MatchResult> {
    val names = NAME.findAll(words).map { it.range }.toList()
    return pattern.findAll(words).filter { match ->
        names.any { maxOf(it.first, match.range.first) - minOf(it.last, match.range.last) - 1 <= NEAR }
    }
}
