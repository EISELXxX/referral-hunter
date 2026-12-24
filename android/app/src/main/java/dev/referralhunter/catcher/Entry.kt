package dev.referralhunter.catcher

import java.net.URI

enum class Kind { POST, REPLY, LIKE, OTHER }

/** Ссылка из текста. [complete] = false, если текст оборвался прямо на ней. */
data class Link(val url: String, val host: String, val path: String, val complete: Boolean)

/** Запись, подготовленная для показа. */
data class Entry(
    val id: Long,
    val capture: Capture,
    val kind: Kind,
    val replyTo: String?,
    val text: String,
    val links: List<Link>,
) {
    /** Текст для списка: ссылки из него убраны, потому что они показаны талонами. */
    val preview: String = LINK.replace(text) { if (findLinks(it.value).isEmpty()) it.value else "" }
        .replace(Regex("[ \\t]{2,}"), " ").trim()

    val author: String get() = capture.title.ifBlank { capture.appName }

    companion object {
        // Метка уведомлений, которые включаются колокольчиком в профиле автора.
        private const val BELL_TAG = "favorite_user_post"
        private val REPLY = Regex("""^Replied to ([\w.]+):\s*""")
        private val LIKE = Regex("""^Liked your """)

        private const val X_POST_CHANNEL = "tweet_notifications"

        // В X действие стоит в заголовке: "Daily liked your reply".
        private val X_LIKE = Regex("""\bliked\b.*\byour?\b""")
        private val X_REACTION = Regex("""\b(reposted|followed|replied|mentioned|quoted)\b.*\byour?\b""")

        fun from(id: Long, capture: Capture): Entry {
            val body = capture.body
            val reply = REPLY.find(body)
            val kind = when {
                reply != null -> Kind.REPLY
                LIKE.containsMatchIn(body) -> Kind.LIKE
                capture.tag?.contains(BELL_TAG) == true -> Kind.POST
                capture.appName == "X" -> kindInX(capture)
                else -> Kind.OTHER
            }
            val text = if (reply != null) body.substring(reply.range.last + 1) else body
            return Entry(id, capture, kind, reply?.groupValues?.get(1), text, findLinks(text))
        }

        // Посты от колокольчика X присылает в отдельном канале. Нет канала - судим по заголовку.
        private fun kindInX(capture: Capture): Kind = when {
            X_LIKE.containsMatchIn(capture.title) -> Kind.LIKE
            X_REACTION.containsMatchIn(capture.title) -> Kind.OTHER
            capture.title.isBlank() || capture.body.isBlank() -> Kind.OTHER
            else -> {
                val channel = capture.fields["channelId"]
                if (channel == null || X_POST_CHANNEL in channel) Kind.POST else Kind.OTHER
            }
        }
    }
}

enum class Filter(val label: String) {
    ALL("Все"), LINKS("Со ссылкой"), POSTS("Посты"), REPLIES("Ответы");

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
        val source = "${entry.author} ${entry.capture.body} ${entry.capture.appName}"
        words.all { source.contains(it, ignoreCase = true) }
    }
}

// Без https:// берём только адреса с путём, иначе имя вроде jane.doe станет ссылкой.
private val LINK = Regex(
    """https?://[^\s<>"]+|(?<![\w@./-])(?:[a-z0-9-]+\.)+[a-z]{2,}/[^\s<>"]+""",
    RegexOption.IGNORE_CASE,
)

fun findLinks(text: String): List<Link> = LINK.findAll(text).mapNotNull { match ->
    val raw = match.value
    val cut = raw.endsWith("…") || raw.endsWith("...")
    val clean = raw.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '»', '”', '\'', '…')
    val url = if (clean.startsWith("http", ignoreCase = true) && "://" in clean) clean else "https://$clean"
    // Адрес показываем так, как его поймёт браузер: claude.ai@evil.com - это evil.com.
    val uri = runCatching { URI(url) }.getOrNull()
    val host = uri?.host?.lowercase()?.removePrefix("www.") ?: return@mapNotNull null
    val path = listOfNotNull(uri.rawPath, uri.rawQuery?.let { "?$it" }).joinToString("").removeSuffix("/")
    Link(url, host, path, !cut)
}.distinctBy { it.url }.toList()
