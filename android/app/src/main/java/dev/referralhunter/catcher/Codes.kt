package dev.referralhunter.catcher

/*
 * Достаёт из текста все коды: и подписанные ("промокод: SHIP26"), и списком, как их пишут в комментариях.
 * Те же правила у бота в codes.py.
 */

/** Сам код только заглавными, поэтому регистр важен, а русские слова перед ним пишут по-разному. */
private fun bothCases(word: String) = word.map { "[$it${it.uppercase()}]" }.joinToString("")

/** Без предела сотни пробелов подряд надолго подвесили бы приложение. */
private const val GAP = "$SPACE{0,3}"

/** После просто "code" нужно двоеточие, иначе "Claude Code GUIDE" станет промокодом. */
private val LABELLED = Regex(
    "(?:(?:(?i:promo ?code|coupon(?: code)?|use code)|(?:${bothCases("промокод")}|${bothCases("купон")})$LETTER*)" +
        "$GAP(?i:is(?!$LETTER))?$GAP[:\\-–—]?" +
        "|(?<!$LETTER)(?:(?i:code)|${bothCases("код")})$GAP:)" +
        "$GAP[\"'«`]?([A-Z0-9][A-Z0-9_-]{3,24})(?<!-)(?!$LETTER)",
)

/** О кодах вообще идёт речь. Без этого кодом стала бы любая RTX4090. */
private val CODE_TALK = anyCase(
    word("codes?|coupons?|referrals?|invites?|invitations?|pass(?:es)?|redeem|код(?:ы|а|ов|ом|ами|у)?") +
        "|промокод|купон|реферал|инвайт|приглаш|пропуск",
)

/** Случайный набор знаков: заглавные с цифрами (JIG48GHE8) или вперемешку со строчными (hGkLmNpQrT). */
private const val RANDOM =
    "(?:(?=[A-Za-z_-]*[0-9])(?=(?:[a-z0-9_-]*[A-Z]){2})[A-Za-z0-9][A-Za-z0-9_-]{5,23}" +
        "|(?=[A-Z]*[a-z]+[A-Z])(?=(?:[a-z]*[A-Z]){3})(?=(?:[A-Z]*[a-z]){2})[A-Za-z]{8,12})"

/** Код стоит в начале строки или после запятой. Перед ним бывают номер и имя того, кто его прислал. */
private val LISTED = Regex(
    "(?:^|[\\n,;|/]) ?(?:(?:[-•*–—>+]|[0-9]{1,3}[.)]) ?){0,2}(?:[^\\n:,;|/]{1,40}: ?)?[\"'«`(]?" +
        "($RANDOM)(?![\\p{L}\\p{N}_@./:-])",
)
private val USED = anyCase(
    "^[\"'»`)]? ?[^\\p{L}\\p{N}_\\n]{0,3}" +
        "(?:used|taken|gone|claimed|expired|dead|занят|использ|не работ|забрал|ист[её]к)",
)
private val NOT_CODE = anyCase(
    "(?:rtx|gtx|gpt|sha|iso|covid|max|(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*)[-_]?[0-9]+x?" +
        "|.*(?:$NAMES|qwen|llama|deepseek).*",
)

/** Коды в том порядке, в каком они стоят в тексте. Код, который уже есть в ссылке, не повторяем. */
fun findCodes(words: String, links: List<Link>): List<String> {
    val found = sortedMapOf<Int, String>()
    fun remember(match: MatchResult) = match.groups[1]!!.let { found.putIfAbsent(it.range.first, it.value) }
    nearService(LABELLED, words).forEach(::remember)
    if (found.isNotEmpty() || CODE_TALK.containsMatchIn(words) && hasOffer(words)) {
        listed(words).forEach(::remember)
    }
    return found.values.distinct().filterNot { code -> links.any { code in it.url } }
}

private fun listed(words: String): Sequence<MatchResult> = LISTED.findAll(words)
    .filterNot { NOT_CODE.matches(it.groupValues[1]) }
    .filterNot { USED.containsMatchIn(words.substring(it.range.last + 1).take(30)) }

/** Коды без слов о раздаче. Годится, только когда человек сам спросил об этом тексте. */
fun codesAlone(words: String, links: List<Link>): List<String> =
    listed(words).map { it.groupValues[1] }.distinct().filterNot { code -> links.any { code in it.url } }.toList()

/** Готовая ссылка с кодом, если у сервиса есть такой адрес и код на него похож. */
fun linkWith(service: Service, code: String): Link? {
    if (service.codeLink == null || service.codeShape == null || !Regex(service.codeShape).matches(code)) return null
    return findLinks(service.codeLink + code).singleOrNull()
}
