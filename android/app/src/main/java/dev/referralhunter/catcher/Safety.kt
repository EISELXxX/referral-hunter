package dev.referralhunter.catcher

enum class Trust { OFFICIAL, UNKNOWN, SUSPICIOUS }

/** [service] - чей это сайт или кому он подражает. [reason] объясняет решение человеку. */
data class Safety(val trust: Trust, val reason: String, val service: String? = null)

/** Слова в чужих адресах, которые выдают подражание. Список общий с ботом, он лежит в safety.py. */
val BRANDS = mapOf(
    "claude" to "Claude",
    "anthropic" to "Claude",
    "chatgpt" to "ChatGPT",
    "openai" to "ChatGPT",
    "gemini" to "Gemini",
    "grok" to "Grok",
    "perplexity" to "Perplexity",
    "cursor" to "Cursor",
    "windsurf" to "Windsurf",
    "lovable" to "Lovable",
    "replit" to "Replit",
    "openrouter" to "OpenRouter",
    "copilot" to "GitHub Copilot",
)

/** Короткий адрес скрывает, куда ведёт. Список тоже общий с ботом. */
val SHORTENERS = setOf(
    "bit.ly", "t.co", "tinyurl.com", "goo.gl", "is.gd", "cutt.ly", "rb.gy", "ow.ly", "clck.ru", "t.ly", "shorturl.at",
)

/** У Microsoft есть свой Copilot, поэтому на её сайтах это слово не подделка. */
private val NOT_FAKE = listOf("microsoft.com", "cloud.microsoft")

/** Цифры, похожие на буквы: ch4tgpt, c1aude. */
private val LOOKALIKE = "013457".zip("oleast").toMap()

/** Браузер считает адрес числовым по последней части: и 1.2.3.4, и 0x1.0x2.0x3.0x4. */
private val IP = Regex("""(?:^|\.)(?:[0-9]+|0x[0-9a-f]*)$""")
private val HOST = Regex("[a-z0-9._-]+")

/** Решает, можно ли верить адресу. Сам сайт не открывает. [disguised] - написано одно имя, а откроется другое. */
fun check(host: String, path: String, disguised: Boolean): Safety {
    fun suspicious(reason: String) = Safety(Trust.SUSPICIOUS, reason)
    if (disguised) return suspicious("ссылка притворяется другим сайтом, на деле ведёт на $host")
    if (IP.containsMatchIn(host)) return suspicious("вместо имени сайта указан IP-адрес")
    if ("xn--" in host || host.any { it.code > 127 }) return suspicious("в адресе буквы, похожие на латинские")
    if (!HOST.matches(host)) return suspicious("в имени сайта лишние знаки")

    // Раньше проверки домена: на claude.ai/public страницу может сделать кто угодно.
    userPageService(host, path)?.let {
        return Safety(Trust.UNKNOWN, "страницу на $host создал пользователь, а не $it", it)
    }
    officialService(host, path)?.let { return Safety(Trust.OFFICIAL, "официальный сайт $it", it) }

    if (host in SHORTENERS) return Safety(Trust.UNKNOWN, "короткая ссылка скрывает настоящий адрес")
    imitatedService(host)?.let {
        return Safety(Trust.SUSPICIOUS, "сайт $host похож на $it, но не официальный", it)
    }
    return Safety(Trust.UNKNOWN, "сайт $host не в списке официальных")
}

private fun imitatedService(host: String): String? {
    if (NOT_FAKE.any { host == it || host.endsWith(".$it") }) return null
    for (word in host.substringBeforeLast('.', "").split('.', '-').filter { it.isNotEmpty() }) {
        val plain = word.map { LOOKALIKE[it] ?: it }.joinToString("")
        for ((brand, service) in BRANDS) {
            if (brand in word || brand in plain) return service
            if (brand.length >= 6 && oneTypoApart(plain, brand)) return service
        }
    }
    return null
}

/** Одна лишняя, пропущенная или другая буква либо две соседние переставлены. */
private fun oneTypoApart(a: String, b: String): Boolean {
    if (a == b || a.length - b.length !in -1..1) return false
    val start = a.commonPrefixWith(b).length
    val x = a.substring(start)
    val y = b.substring(start)
    val swapped = x.length > 1 && y.length > 1 && x[0] == y[1] && x[1] == y[0] && x.drop(2) == y.drop(2)
    return swapped || x.drop(1) == y.drop(1) || x.drop(1) == y || x == y.drop(1)
}
