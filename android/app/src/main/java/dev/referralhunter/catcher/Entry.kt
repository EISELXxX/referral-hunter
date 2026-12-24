package dev.referralhunter.catcher

import java.net.URI

enum class Kind { POST, REPLY, LIKE, OTHER }

/** Автор в конкретном приложении: одинаковые имена в Threads и X - разные люди. */
data class Author(val packageName: String, val name: String)

/** Ссылка из текста. [complete] = false, если текст оборвался прямо на ней. */
data class Link(val url: String, val host: String, val path: String, val complete: Boolean) {
    /** Название сервиса или null, если сайт незнакомый. */
    val service: String? = serviceName(host, path)
    val address: String get() = host + path

    /** Что написать на пластине. Незнакомый сайт по имени не называем: оно может подражать чужому. */
    val title: String
        get() = service ?: when {
            !complete -> host
            isUserPage(host, path) -> "Страница пользователя"
            host in SHORTENERS -> "Короткая ссылка"
            else -> "Незнакомый сайт"
        }
}

/** Запись, подготовленная для показа. */
data class Entry(
    val id: Long,
    val capture: Capture,
    val kind: Kind,
    val author: Author,
    /** Что сделал автор, словами X: "followed you". */
    val action: String?,
    val replyTo: String?,
    val text: String,
    val links: List<Link>,
) {
    /** Текст без ссылок в конце: они показаны отдельно. Обрезанная остаётся, целиком её нигде нет. */
    val message: String = withoutLastLinks(text, keepCut = true)

    /** Текст для ленты: адреса короче, пустых строк нет. */
    val preview: String = shorten(withoutLastLinks(text, keepCut = false))

    /** Оборвался сам текст. Про оборванную ссылку говорит [Link.complete]. */
    val textIsCut: Boolean get() = capture.looksTruncated && links.all { it.complete }

    companion object {
        // Метка уведомлений, которые включаются колокольчиком в профиле автора.
        private const val BELL_TAG = "favorite_user_post"
        private val REPLY = Regex("""^Replied to ([\w.]+):\s*""")
        private val LIKE = Regex("""^Liked your [\w ]+(:\s*|$)""")

        private const val X_POST_CHANNEL = "tweet_notifications"

        // В X действие стоит в заголовке после имени: "Daily liked your reply".
        private val X_ACTION =
            Regex("""^(.+?)\s+((?:liked|reposted|followed|replied|mentioned|quoted)\b.*\byour?\b.*)$""")

        fun from(id: Long, capture: Capture): Entry {
            val body = capture.body
            val reply = REPLY.find(body)
            val like = LIKE.find(body)
            val inTitle = if (capture.appName == "X") X_ACTION.find(capture.title) else null
            val action = inTitle?.groupValues?.get(2)
            val kind = when {
                reply != null -> Kind.REPLY
                like != null || action?.startsWith("liked") == true -> Kind.LIKE
                capture.tag?.contains(BELL_TAG) == true -> Kind.POST
                action != null -> Kind.OTHER
                capture.appName == "X" -> kindInX(capture)
                else -> Kind.OTHER
            }
            val text = (reply ?: like)?.let { body.substring(it.range.last + 1) } ?: body
            val name = inTitle?.groupValues?.get(1) ?: capture.title.ifBlank { capture.appName }
            // В лайке приходит наш собственный текст, ссылки из него не новость.
            val links = if (kind == Kind.LIKE) emptyList() else findLinks(text)
            return Entry(
                id, capture, kind, Author(capture.packageName, name), action,
                reply?.groupValues?.get(1), text, links,
            )
        }

        // Посты от колокольчика X присылает в отдельном канале. Нет канала - считаем постом.
        private fun kindInX(capture: Capture): Kind {
            if (capture.title.isBlank() || capture.body.isBlank()) return Kind.OTHER
            val channel = capture.fields["channelId"]
            return if (channel == null || X_POST_CHANNEL in channel) Kind.POST else Kind.OTHER
        }
    }
}

enum class Filter(val label: String) {
    ALL("Все"), LINKS("Ссылки"), POSTS("Посты"), REPLIES("Ответы");

    fun accepts(entry: Entry): Boolean = when (this) {
        ALL -> true
        LINKS -> entry.links.isNotEmpty()
        POSTS -> entry.kind == Kind.POST
        REPLIES -> entry.kind == Kind.REPLY
    }
}

/**
 * Фраза, по которой пост можно найти поиском: X не передаёт в уведомлении его адрес.
 * Берём самый длинный кусок без эмодзи, ссылок и переносов строк.
 */
fun searchPhrase(text: String): String? = LINK.replace(text, "\n")
    .split(Regex("""[^\p{L}\p{N}\p{P} ]+|["“”]"""))
    .map { it.trim() }
    .maxByOrNull { it.length }
    ?.split(' ')?.filter { it.isNotEmpty() }?.take(10)?.joinToString(" ")
    ?.takeIf { it.length >= 10 }

fun List<Entry>.search(query: String): List<Entry> {
    val words = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return filter { entry ->
        val source = "${entry.author.name} ${entry.capture.body} ${entry.capture.appName}"
        words.all { source.contains(it, ignoreCase = true) }
    }
}

// Без https:// берём только адреса с путём, иначе имя вроде jane.doe станет ссылкой.
private val LINK = Regex(
    """https?://[^\s<>"]+|(?<![\w@./-])(?:[a-z0-9-]+\.)+[a-z]{2,}/[^\s<>"]+""",
    RegexOption.IGNORE_CASE,
)

/** Знаки, которые прилипают к ссылке, но к адресу не относятся. */
private const val AFTER_LINK = ".,;:!?)]»”'…"

fun findLinks(text: String): List<Link> = LINK.findAll(text).mapNotNull { match ->
    val raw = match.value
    val cut = raw.endsWith("…") || raw.endsWith("...")
    val clean = raw.trimEnd { it in AFTER_LINK }
    val url = if (clean.startsWith("http", ignoreCase = true) && "://" in clean) clean else "https://$clean"
    // Адрес показываем так, как его поймёт браузер: claude.ai@evil.com - это evil.com.
    val uri = runCatching { URI(url) }.getOrNull()
    val host = uri?.host?.lowercase()?.removePrefix("www.") ?: return@mapNotNull null
    val path = listOfNotNull(uri.rawPath, uri.rawQuery?.let { "?$it" }).joinToString("").removeSuffix("/")
    Link(url, host, path, !cut)
}.distinctBy { it.url }.toList()

/** После этих слов ссылка нужна, без неё фраза оборвётся: "подробности на". */
private val NEEDS_LINK =
    Regex("""(?:^|\s)(?:и|или|ещё|на|в|по|через|and|or|also|on|at|via|to|from)$""", RegexOption.IGNORE_CASE)

private fun withoutLastLinks(text: String, keepCut: Boolean): String {
    var rest = text.trimEnd()
    while (true) {
        val last = LINK.findAll(rest).lastOrNull() ?: return rest
        val link = findLinks(last.value).singleOrNull() ?: return rest
        if (last.range.last != rest.lastIndex || (keepCut && !link.complete)) return rest
        val before = rest.substring(0, last.range.first).trimEnd { it.isWhitespace() || it in "([«“" }
        if (NEEDS_LINK.containsMatchIn(before)) return rest
        rest = before
    }
}

/** От ссылки внутри фразы остаётся только сайт. */
private fun shorten(text: String): String = LINK.replace(text) { match ->
    val link = findLinks(match.value).firstOrNull()
    if (link == null) match.value else link.host + match.value.takeLastWhile { it in AFTER_LINK }
}.replace(Regex("""[ \t]*\n\s*"""), "\n").replace(Regex("""[ \t]{2,}"""), " ").trim()
