package dev.referralhunter.catcher

import android.content.Context
import android.text.Html
import android.util.Log
import android.util.Xml
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.format.DateTimeFormatter
import org.xmlpull.v1.XmlPullParser

/** Официальный блог сервиса. [only] - слово, без которого запись не о нашем сервисе. */
data class Blog(val name: String, val url: String, val only: String? = null)

/** Только эти адреса открывает приложение. Адреса конечные: по перенаправлениям на другие сайты оно не ходит. */
val BLOGS = listOf(
    Blog("OpenAI", "https://openai.com/news/rss.xml"),
    Blog("OpenAI", "https://developers.openai.com/rss.xml"),
    Blog("Claude", "https://claude.com/resources/articles/rss.xml"),
    Blog("Claude", "https://claude.com/changelog/rss.xml"),
    Blog("Gemini", "https://blog.google/products-and-platforms/products/gemini/rss/"),
    Blog("Google One", "https://blog.google/products-and-platforms/products/google-one/rss/"),
    Blog("Cursor", "https://cursor.com/changelog/rss.xml"),
    Blog("Lovable", "https://lovable.dev/blog/rss.xml"),
    Blog("Lovable", "https://docs.lovable.dev/changelog/rss.xml"),
    Blog("Replit", "https://replit.com/blog/feed.xml"),
    Blog("OpenRouter", "https://openrouter.ai/blog/feed.xml"),
    Blog("GitHub", "https://blog.github.com/changelog/feed/", only = "copilot"),
)

/** Ответ сайта. [tag] - метка версии: с ней сайт в следующий раз ответит "не изменилось" и не пришлёт всё заново. */
class Page(val body: ByteArray, val tag: String?)

/** Итог последней проверки: [failed] блогов из [total] не ответили. */
data class BlogCheck(val at: Long, val total: Int, val failed: Int)

private const val BLOG = "blog"
private const val DAY = 24 * 60 * 60_000L

/** Старые записи не берём: акция в них, скорее всего, закончилась. */
private const val MAX_AGE = 30 * DAY

/** О записях постарше не звоним: при первой проверке их сразу несколько. */
private const val LOUD_AGE = 3 * DAY

/** Запись блога хранится так же, как пойманное уведомление, поэтому лента и правила у них общие. */
fun blogCapture(name: String, link: String, postedAt: Long, text: String) =
    Capture(BLOG, link, null, postedAt, false, mapOf("android.title" to name, "android.text" to "$text\n$link"))

val Capture.isFromBlog: Boolean get() = packageName == BLOG

/** Адрес записи, если она из блога. */
fun blogPage(capture: Capture): String? = capture.key.takeIf { capture.isFromBlog }

/** Читает блоги и сохраняет записи, в которых есть раздача. [fetch] возвращает null, если блог не изменился. */
class Blogs(
    private val context: Context,
    private val blogs: List<Blog> = BLOGS,
    private val fetch: (url: String, tag: String?) -> Page? = ::download,
) {
    private val prefs = context.getSharedPreferences("blogs", Context.MODE_PRIVATE)

    fun check(now: Long = System.currentTimeMillis()): BlogCheck = synchronized(LOCK) {
        val failed = blogs.count { blog ->
            // Один сломанный блог не должен мешать остальным.
            runCatching { read(blog, now) }.onFailure { Log.w("Blogs", "Не прочитан ${blog.url}", it) }.isFailure
        }
        prefs.edit().putLong(AT, now).putInt(TOTAL, blogs.size).putInt(FAILED, failed).apply()
        BlogCheck(now, blogs.size, failed)
    }

    private fun read(blog: Blog, now: Long) {
        val page = fetch(blog.url, prefs.getString(blog.url, null)) ?: return
        for (post in parse(page.body)) {
            val age = now - post.at
            if (age > MAX_AGE || blog.only != null && !post.text.contains(blog.only, ignoreCase = true)) continue
            val capture = blogCapture(blog.name, post.link, minOf(post.at, now), post.text)
            val entry = Entry.from(0, capture)
            if (entry.verdict?.isAboutOffer != true || entry.verdict.priority == Priority.RISKY) continue
            // Помним и удалённые записи, иначе они вернулись бы при следующей проверке.
            val seen = prefs.getStringSet(SEEN, null).orEmpty()
            if (post.link in seen) continue
            CaptureStore.get(context).add(capture)
            prefs.edit().putStringSet(SEEN, seen + post.link).apply()
            if (age <= LOUD_AGE) LinkAlert.showIfNeeded(context, entry)
        }
        // Метку запоминаем последней: если разбор сорвётся, в следующий раз прочитаем заново.
        prefs.edit().putString(blog.url, page.tag).apply()
    }

    companion object {
        private val LOCK = Any()
        private const val AT = "checkedAt"
        private const val TOTAL = "total"
        private const val FAILED = "failed"
        private const val SEEN = "seen"

        fun lastCheck(context: Context): BlogCheck? {
            val prefs = context.getSharedPreferences("blogs", Context.MODE_PRIVATE)
            if (AT !in prefs) return null
            return BlogCheck(prefs.getLong(AT, 0), prefs.getInt(TOTAL, 0), prefs.getInt(FAILED, 0))
        }
    }
}

// Разбор RSS

private class BlogPost(val link: String, val at: Long, val text: String)

/** Длиннее бывают только списки изменений за неделю. */
private const val MAX_POST = 4_000

private fun parse(feed: ByteArray): List<BlogPost> {
    val xml = Xml.newPullParser()
    xml.setInput(ByteArrayInputStream(feed), null)
    var items = 0
    val posts = buildList {
        while (xml.next() != XmlPullParser.END_DOCUMENT) {
            if (xml.eventType != XmlPullParser.START_TAG || xml.name != "item") continue
            items++
            postFrom(fieldsOfItem(xml))?.let(::add)
        }
    }
    if (items == 0) throw IOException("Это не лента RSS")
    return posts
}

private fun fieldsOfItem(xml: XmlPullParser): Map<String, String> = buildMap {
    val item = xml.depth
    while (xml.next() != XmlPullParser.END_TAG || xml.depth > item) {
        if (xml.eventType != XmlPullParser.START_TAG) continue
        val (name, depth) = xml.name.substringAfter(':') to xml.depth
        val text = StringBuilder()
        while (xml.next() != XmlPullParser.END_TAG || xml.depth > depth) {
            if (xml.eventType == XmlPullParser.TEXT) text.append(xml.text)
        }
        putIfAbsent(name, text.toString().trim())
    }
}

private fun postFrom(fields: Map<String, String>): BlogPost? {
    val link = fields["link"]?.takeIf { it.startsWith("https://") } ?: return null
    val at = runCatching { Instant.from(DateTimeFormatter.RFC_1123_DATE_TIME.parse(fields["pubDate"])) }.getOrNull() ?: return null
    // Иногда краткого описания нет, есть только полный текст.
    val about = plain(fields["description"].orEmpty()).ifEmpty { plain(fields["encoded"].orEmpty()) }
    val text = listOf(plain(fields["title"].orEmpty()), about).filter { it.isNotEmpty() }.joinToString("\n")
    return BlogPost(link, at.toEpochMilli(), text.take(MAX_POST))
}

/** U+FFFC остаётся на месте картинок. */
private fun plain(html: String): String =
    Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT).toString().replace("\uFFFC", "").trim()

// Интернет

/** Обычно в этой строке стоит модель телефона. Блогам её знать незачем. */
const val READER_NAME = "Mozilla/5.0 (compatible; RSS reader)"
private const val TIMEOUT = 20_000
private const val MAX_BYTES = 5_000_000

/** Скачивает страницу. null - она не изменилась с версии [tag]. */
fun download(url: String, tag: String?): Page? {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = TIMEOUT
        connection.readTimeout = TIMEOUT
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("User-Agent", READER_NAME)
        if (tag != null) connection.setRequestProperty("If-None-Match", tag)
        return when (val code = connection.responseCode) {
            HttpURLConnection.HTTP_NOT_MODIFIED -> null
            HttpURLConnection.HTTP_OK -> Page(connection.inputStream.use(::readAll), connection.getHeaderField("ETag"))
            else -> throw IOException("Ответ $code")
        }
    } finally {
        connection.disconnect()
    }
}

private fun readAll(input: java.io.InputStream): ByteArray {
    val all = ByteArrayOutputStream()
    val part = ByteArray(16_384)
    while (true) {
        val count = input.read(part)
        if (count < 0) return all.toByteArray()
        all.write(part, 0, count)
        if (all.size() > MAX_BYTES) throw IOException("Слишком большая страница")
    }
}
