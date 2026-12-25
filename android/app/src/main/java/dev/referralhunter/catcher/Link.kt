package dev.referralhunter.catcher

/** Ссылка из текста, приведённая к одному виду. Адрес в ней тот, который откроет браузер. */
data class Link(
    val url: String,
    val host: String,
    /** Каким путь увидит сайт: без "..", "//" и закодированных букв. */
    val path: String,
    val query: String = "",
    /** В адресе одно имя, а откроется другое: claude.ai@evil.com. */
    val disguised: Boolean = false,
    /** false, если текст оборвался прямо на ссылке. */
    val complete: Boolean = true,
    /** Была разорвана или записана в обход фильтров. */
    val restored: Boolean = false,
    /** Сайт просто упомянут в тексте: "claude.ai" без https:// и без пути. */
    val bare: Boolean = false,
) {
    val safety: Safety = check(host, path, disguised)

    /** Одинаков для одной и той же ссылки, записанной по-разному. */
    val address: String get() = url.removePrefix("https://").removePrefix("www.")

    /** Название сервиса, только если сайт официальный. */
    val service: String? get() = safety.service.takeIf { safety.trust == Trust.OFFICIAL }

    /** Что написать на пластине. Чужой сайт названием сервиса не называем. */
    val title: String
        get() = service ?: when {
            !complete -> host
            safety.trust == Trust.SUSPICIOUS -> safety.service?.let { "Не $it" } ?: "Подозрительный адрес"
            safety.service != null -> "Страница пользователя"
            host in SHORTENERS -> "Короткая ссылка"
            else -> "Незнакомый сайт"
        }
}

private val HOSTS = OFFICIAL_HOSTS.sortedByDescending { it.length }.joinToString("|") { it.replace(".", "\\.") }
private val SPACED_HOSTS = OFFICIAL_HOSTS.sortedByDescending { it.length }.joinToString("|") { it.replace(".", "[ \\n]*\\.[ \\n]*") }
private const val SECTION = "(?:referral|refer|ref|invite|join|promo|redeem|gift|guest|pass|r|i)"
private const val IN_LINK = """[^\s\p{Z}<>"]"""
private const val BEFORE_LINK = """(?<![\p{L}\p{N}_@./-])"""

/**
 * Без https:// адрес узнаём по пути, иначе ссылкой станет имя вроде jane.doe.
 * Официальные домены узнаём и без пути.
 */
val LINK = anyCase(
    "https?://$IN_LINK+" +
        // "++" не возвращается назад: иначе на тексте "a.a.a.…" кончилась бы память.
        """|$BEFORE_LINK(?:[a-z0-9-]++\.)++[a-z]{2,}/$IN_LINK+""" +
        """|$BEFORE_LINK(?:$HOSTS)(?![\p{L}\p{N}_-]|\.$LETTER)""",
)

/** Знаки, которые прилипают к ссылке, но к адресу не относятся. */
const val AFTER_LINK = ".,;:!?)]}»”\"'…*"

/** Посты короче. Предел защищает от текста, на котором приложение зависло бы. */
const val MAX_TEXT = 10_000

/** Достаёт из текста все ссылки, в том числе разорванные и замаскированные. */
fun findLinks(text: String): List<Link> {
    val plain = tidy(text.take(MAX_TEXT))
    val originals = parseAll(plain).map { it.address }.toSet()
    return parseAll(restore(plain)).distinctBy { it.address }.map { it.copy(restored = it.address !in originals) }
}

/** Оставляет только обычные пробелы и переносы строк, без повторов. */
fun tidy(text: String): String = text.replace(SPACES, " ").replace(LINE_BREAK, "\n")

private val SPACES = Regex("""[\p{Z}\t\r\f\x0B\x1C-\x1F\x85]+""")
private val LINE_BREAK = Regex(" ?\\n[ \\n]*")

// Дальше в тексте остались только обычный пробел и перенос строки.
private val HIDDEN_SCHEME = anyCase("(?<!$LETTER)hxxp")
private val HIDDEN_DOT = anyCase("""[ \n]*[\[(\{][ \n]*(?:\.|dot|точка)[ \n]*[\])\}][ \n]*""")
private val SPACED_HOST = anyCase("""(?<![\p{L}\p{N}_.-])(?:$SPACED_HOSTS)(?=[ \n]*/)""")
private val SPACED_SECTION = anyCase("""(?<![\p{L}\p{N}_.-])($HOSTS)[ \n]*/[ \n]*($SECTION)(?!$LETTER|\.)""")
private val SPACED_CODE = anyCase("""((?:$HOSTS)/$SECTION)(?:[ \n]+/[ \n]*|/[ \n]+)(?=[\p{L}\p{N}_-])""")
private val TORN = Regex("""(https?://[^ \n]*[/=]|$BEFORE_LINK[\p{L}\p{N}_.-]+/[^ \n]*[/=])[ \n]+([^ \n]+)""")

private fun restore(text: String): String = text
    // Маскировка: hxxps://claude[.]ai, claude(dot)ai
    .replace(HIDDEN_SCHEME, "http")
    .replace(HIDDEN_DOT, ".")
    // Пробелы внутри адреса чиним только у официальных доменов: "claude . ai / referral / x"
    .replace(SPACED_HOST) { it.value.filterNot { char -> char == ' ' || char == '\n' } }
    .replace(SPACED_SECTION) { "${it.groupValues[1]}/${it.groupValues[2]}" }
    .replace(SPACED_CODE) { "${it.groupValues[1]}/ " }
    // Перенос посреди адреса
    .replace(TORN) {
        val (head, tail) = it.destructured
        if (looksLikeCode(tail.trimEnd { char -> char in AFTER_LINK })) head + tail else it.value
    }

/** Код похож на Qm4xT9wLpA: латиница вперемешку с цифрами. Обычное слово не подойдёт. */
private fun looksLikeCode(word: String): Boolean =
    Regex("[A-Za-z0-9_-]{5,}").matches(word) && word.any { it in '0'..'9' } && word.any { it in 'a'..'z' || it in 'A'..'Z' }

private fun parseAll(text: String): List<Link> = LINK.findAll(text).mapNotNull { match ->
    val raw = match.value
    parse(raw.trimEnd { it in AFTER_LINK }, complete = !raw.endsWith("…") && !raw.endsWith("..."))
}.toList()

private val SCHEME = anyCase("https?://")
private val ADDRESS = anyCase("""https?://([^/?#]*)([^?#]*)(?:\?([^#]*))?(?:#([\s\S]*))?""")
private val HOST_AND_PORT = Regex("""(\[[^\[\]]*\]|[^:\[\]]*)(?::([0-9]*))?""")
private val DISGUISED = anyCase("""https?://[^/?#]*[@\\]""")
private val TRACKING = anyCase("utm_.+|fbclid|gclid|igshid|igsh|xmt")
private val REDIRECTS = setOf("l.threads.com", "l.threads.net", "l.instagram.com", "l.facebook.com", "lm.facebook.com")

/** Соцсети делают ссылку из любого слова с точкой: https://CLAUDE.md, https://5.6. */
private val NOT_SITE =
    anyCase("""(?:https?://)?[\p{L}\p{N}_-]+\.md/?|[\p{L}\p{N}_-]+\.md/.*|https?://[0-9]+(?:\.[0-9]+){1,2}/?""")

private fun parse(raw: String, complete: Boolean): Link? {
    if (NOT_SITE.matches(raw)) return null
    val hasScheme = SCHEME.matchesAt(raw, 0)
    val full = if (hasScheme) raw else "https://$raw"
    // Обратную черту браузер читает как обычную: evil.com\.claude.ai - это evil.com.
    val (site, path, query, mark) = ADDRESS.matchEntire(full.replace('\\', '/'))?.destructured ?: return null
    // Настоящее имя стоит после последней "@": у claude.ai@evil.com это evil.com.
    val (name, port) = HOST_AND_PORT.matchEntire(site.substringAfterLast('@').lowercase())?.destructured ?: return null
    val fullHost = name.removeSurrounding("[", "]")
    if ('.' !in fullHost || port.isNotEmpty() && port.toIntOrNull() !in 0..65_535) return null

    val host = fullHost.removePrefix("www.")
    val params = query.split('&').filter { it.isNotEmpty() }
    if (host in REDIRECTS) {
        val target = params.firstOrNull { it.startsWith("u=") }?.let { decode(it.drop(2)) }
        if (target != null && SCHEME.matchesAt(target, 0)) return parse(target, complete)
    }
    val kept = params.filterNot { TRACKING.matches(it.substringBefore('=')) }.joinToString("&")
    val url = buildString {
        append("https://").append(fullHost)
        if (port.isNotEmpty()) append(':').append(port)
        append(path.trimEnd('/'))
        if (kept.isNotEmpty()) append('?').append(kept)
        // Без "/" и "=" после решётки стоит место на странице, а с ними - сама страница или код.
        if (mark.any { it in "/=" } && !mark.startsWith(":~:")) append('#').append(mark)
    }
    return Link(
        url, host, realPath(path), kept,
        disguised = DISGUISED.matchesAt(full, 0),
        complete = complete,
        bare = !hasScheme && path.isEmpty(),
    )
}

/** claude.ai/referral/../public и claude.ai/%70ublic - это claude.ai/public. */
private fun realPath(path: String): String {
    val parts = mutableListOf<String>()
    for (part in decode(path).split('/')) when (part) {
        "", "." -> Unit
        ".." -> parts.removeLastOrNull()
        else -> parts += part
    }
    return parts.joinToString("") { "/$it" }
}

private val CODED = anyCase("(?:%[0-9a-f]{2})+")

private fun decode(text: String): String = text.replace(CODED) { match ->
    match.value.split('%').drop(1).map { it.toInt(16).toByte() }.toByteArray().decodeToString()
}
