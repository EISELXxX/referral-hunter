package dev.referralhunter.catcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Устройство уведомлений X снято с телефона, тексты и имена выдуманы. */
class XPostTest {
    private val longPost = "Morning all,\nThis may sound silly—I have a whole pile of AI offers saved, I just can't decide " +
        "which one goes first😆\n\nI was planning to write about getting a cheap domain and a mailbox for " +
        "work, but everyone here has covered that topic this week🫠\n\nTo be fair, the last time I"

    private fun x(text: String, title: String = "Daily AI Deals", channel: String? = null) = Entry.from(
        1,
        Capture(
            "com.twitter.android", "k", null, 1, false,
            mapOf("android.title" to title, "android.text" to text, "channelId" to channel.orEmpty())
                .filterValues { it.isNotEmpty() },
        ),
    )

    @Test
    fun `text cut by X without ellipsis is noticed`() {
        assertTrue(x(longPost).capture.looksTruncated)
    }

    @Test
    fun `short and finished posts are not marked as cut`() {
        assertFalse(x("Free Cursor Pro for a month").capture.looksTruncated)
        assertFalse(x("word ".repeat(54) + "done.").capture.looksTruncated)
    }

    @Test
    fun `post from X is a post`() {
        assertEquals(Kind.POST, x(longPost).kind)
    }

    @Test
    fun `channel separates posts from everything else`() {
        assertEquals(Kind.POST, x(longPost, channel = "123-tweet_notifications_silent_v2").kind)
        assertEquals(Kind.OTHER, x("Check this out", channel = "123-recommendations").kind)
    }

    @Test
    fun `search phrase has no emoji, links or line breaks`() {
        assertEquals("I was planning to write about getting a cheap domain", searchPhrase(longPost))
        assertEquals("Free Cursor Pro for everyone", searchPhrase("🔥 Free Cursor Pro for everyone https://cursor.com/r/1"))
        assertEquals(null, searchPhrase("🔥 wow"))
    }

    @Test
    fun `author name does not include the action`() {
        val like = x("thx so much", title = "Daily liked your reply")
        assertEquals("Daily", like.author.name)
        assertEquals("liked your reply", like.action)
        assertEquals("Daily AI Deals", x(longPost).author.name)
    }

    @Test
    fun `reactions in X are not posts`() {
        assertEquals(Kind.LIKE, x("thx so much", title = "Daily liked your reply").kind)
        assertEquals(Kind.OTHER, x("", title = "Daily followed you").kind)
        assertEquals(Kind.OTHER, x("nice one", title = "Daily reposted your post").kind)
    }

    @Test
    fun `title made of spaces does not freeze the app`() {
        val started = System.nanoTime()
        x("Free Claude", title = "Daily" + " ".repeat(20_000) + "Deals")
        val ms = (System.nanoTime() - started) / 1_000_000
        assertTrue("$ms мс", ms < 1_000)
    }
}
