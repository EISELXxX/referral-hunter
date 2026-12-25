package dev.referralhunter.catcher

import android.app.NotificationManager
import android.app.job.JobScheduler
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.URI
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Записи в блогах здесь выдуманы. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BlogsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val now = Instant.parse("2026-12-25T12:00:00Z")
    private val lovable = Blog("Lovable", "https://lovable.dev/blog/rss.xml")
    private val replit = Blog("Replit", "https://replit.com/blog/feed.xml")
    private val shown get() = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications
    private val saved get() = CaptureStore.get(context).all().map { Entry.from(it.id, it.capture) }

    @Before
    fun allowAlerts() = LinkAlert.setWanted(context, true)

    @After
    fun forgetStore() {
        CaptureStore.instance?.close()
        CaptureStore.instance = null
    }

    private fun item(title: String, link: String, daysAgo: Long, text: String = "", tag: String = "description"): String {
        val date = DateTimeFormatter.RFC_1123_DATE_TIME.format(now.minus(daysAgo, ChronoUnit.DAYS).atOffset(ZoneOffset.UTC))
        return "<item><title><![CDATA[$title]]></title><link>$link</link><pubDate>$date</pubDate><$tag><![CDATA[$text]]></$tag></item>"
    }

    private fun feed(vararg items: String) =
        """<?xml version="1.0"?><rss xmlns:content="http://purl.org/rss/1.0/modules/content/"><channel><title>Blog</title>
        <link>https://lovable.dev</link>${items.joinToString("")}</channel></rss>""".toByteArray()

    private fun check(blogs: List<Blog>, at: Instant = now, fetch: (String, String?) -> Page?) =
        Blogs(context, blogs, fetch).check(at.toEpochMilli())

    private val offer = item("Lovable Pro is free for students this month", "https://lovable.dev/students", 1, "<p>Get <b>Pro</b> &amp; credits</p>")

    @Test
    fun `offer gets into the feed and news does not`() {
        val result = check(listOf(lovable)) { _, _ -> Page(feed(offer, item("New editor in Lovable", "https://lovable.dev/blog/editor", 1)), null) }
        assertEquals(BlogCheck(now.toEpochMilli(), total = 1, failed = 0), result)
        val entry = saved.single()
        assertEquals("Lovable", entry.author.name)
        assertEquals("Блог", entry.capture.appName)
        assertEquals(Kind.POST, entry.kind)
        assertEquals("Lovable Pro is free for students this month\nGet Pro & credits", entry.message)
        assertEquals(Priority.GOOD, entry.verdict?.priority)
        assertEquals("https://lovable.dev/students", entry.verdict?.bestLink?.url)
        assertEquals("https://lovable.dev/students", blogPage(entry.capture))
        assertEquals(1, shown.size)
    }

    @Test
    fun `text is taken from the full version when there is no summary`() {
        val changelog = item("Dec 17", "https://docs.lovable.dev/changelog#dec-17", 1, "<h3>Free month of Lovable Pro</h3>", "content:encoded")
        check(listOf(lovable)) { _, _ -> Page(feed(changelog), null) }
        assertEquals("Dec 17\nFree month of Lovable Pro", saved.single().message)
    }

    @Test
    fun `same offer comes once, even after it was deleted or edited`() {
        val blogs = listOf(lovable)
        check(blogs) { _, _ -> Page(feed(offer), null) }
        CaptureStore.get(context).clear()
        check(blogs) { _, _ -> Page(feed(offer.replace("credits", "more credits")), null) }
        assertTrue(saved.isEmpty())
    }

    @Test
    fun `old offer is silent and very old one is skipped`() {
        val items = arrayOf(
            item("Lovable Pro is free for a week", "https://lovable.dev/a", 10),
            item("Lovable Pro is free for a month", "https://lovable.dev/b", 45),
        )
        check(listOf(lovable)) { _, _ -> Page(feed(*items), null) }
        assertEquals(listOf("https://lovable.dev/a"), saved.map { it.capture.key })
        assertTrue(shown.isEmpty())
    }

    @Test
    fun `broken blog does not stop the others and is checked again`() {
        val result = check(listOf(replit, lovable, replit.copy(url = "https://replit.com/x"))) { url, _ ->
            when (url) {
                replit.url -> throw IOException("no connection")
                lovable.url -> Page(feed(offer), null)
                else -> Page("<html>not a feed".toByteArray(), "tag")
            }
        }
        assertEquals(2, result.failed)
        assertEquals(1, saved.size)
        // Метку сломанной страницы не запоминаем: иначе сервер ответит "не изменилось", и записи потеряются.
        check(listOf(replit.copy(url = "https://replit.com/x"))) { _, tag -> assertNull(tag); null }
    }

    @Test
    fun `unchanged blog is not downloaded twice`() {
        check(listOf(lovable)) { _, tag -> assertNull(tag); Page(feed(offer), "v1") }
        assertEquals(0, check(listOf(lovable)) { _, tag -> assertEquals("v1", tag); null }.failed)
        assertEquals(1, saved.size)
    }

    @Test
    fun `github blog is read only for copilot`() {
        val github = BLOGS.single { it.only != null }
        val page = feed(
            item("Free trial of GitHub Team", "https://blog.github.com/changelog/team", 1),
            item("Copilot Pro is free for teachers", "https://blog.github.com/changelog/copilot", 1),
        )
        check(listOf(github)) { _, _ -> Page(page, null) }
        assertEquals(listOf("https://blog.github.com/changelog/copilot"), saved.map { it.capture.key })
        assertEquals(Priority.GOOD, saved.single().verdict?.priority)
    }

    @Test
    fun `only secure addresses of known services are opened`() {
        for (blog in BLOGS) {
            assertTrue(blog.url, blog.url.startsWith("https://"))
            assertNotNull(blog.url, officialService(URI(blog.url).host, URI(blog.url).path))
        }
        // Интернет есть только здесь. Появится в другом файле - тест напомнит об обещании из README.
        val users = File("src/main/java").walk().filter { it.extension == "kt" }
            .filter { Regex("HttpURLConnection|Socket|WebView|DownloadManager|OkHttp|\\bURL\\(").containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertEquals(listOf("Blogs.kt"), users)
    }

    @Test
    fun `download sends nothing about the phone and does not follow to other sites`() {
        val seen = mutableListOf<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { call ->
            seen += "${call.requestMethod} ${call.requestHeaders.getFirst("User-Agent")} ${call.requestHeaders.getFirst("If-None-Match")}"
            when (call.requestURI.path) {
                "/ok" -> { call.responseHeaders.add("ETag", "v2"); call.sendResponseHeaders(200, 3); call.responseBody.use { it.write("abc".toByteArray()) } }
                "/same" -> call.sendResponseHeaders(304, -1)
                "/away" -> { call.responseHeaders.add("Location", "/ok"); call.sendResponseHeaders(302, -1) }
                else -> { call.sendResponseHeaders(200, 0); runCatching { call.responseBody.use { out -> repeat(200) { out.write(ByteArray(100_000)) } } } }
            }
            call.close()
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val page = download("$base/ok", null)!!
            assertEquals("abc" to "v2", String(page.body) to page.tag)
            assertNull(download("$base/same", "v2"))
            assertThrows(IOException::class.java) { download("$base/away", null) }
            assertThrows(IOException::class.java) { download("$base/huge", null) }
            assertEquals("GET $READER_NAME null", seen[0])
            assertEquals("GET $READER_NAME v2", seen[1])
            // Перехода на /ok после /away не было.
            assertEquals(4, seen.size)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `switch turns the schedule on and off`() {
        val jobs = context.getSystemService(JobScheduler::class.java)
        assertTrue(BlogJob.isWanted(context))
        BlogJob.schedule(context)
        val job = jobs.allPendingJobs.single()
        assertTrue(job.isPeriodic)
        assertEquals(3 * 60 * 60_000L, job.intervalMillis)
        BlogJob.setWanted(context, false)
        assertFalse(BlogJob.isWanted(context))
        BlogJob.schedule(context)
        assertTrue(jobs.allPendingJobs.isEmpty())
        BlogJob.setWanted(context, true)
        assertEquals(1, jobs.allPendingJobs.size)
    }
}
