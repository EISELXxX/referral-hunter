package dev.referralhunter.catcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryTest {
    private val bell = "newstab|31166353182_text_post_app_favorite_user_post&66360c"

    private fun entry(text: String, tag: String? = bell, title: String = "ai.deals") = Entry.from(
        1,
        Capture(
            "com.instagram.barcelona", "k", tag, 1, false,
            mapOf("android.title" to title, "android.bigText" to text),
        ),
    )

    @Test
    fun `real reply is recognised and its prefix removed`() {
        val reply = entry("Replied to jane.doe: will post the link once it is live")
        assertEquals(Kind.REPLY, reply.kind)
        assertEquals("jane.doe", reply.replyTo)
        assertEquals("will post the link once it is live", reply.text)
        assertTrue(reply.links.isEmpty())
    }

    @Test
    fun `real like is recognised`() {
        assertEquals(Kind.LIKE, entry("Liked your reply: thx so much", tag = "newstab|like").kind)
    }

    @Test
    fun `bell notification is a post and unknown one is other`() {
        assertEquals(Kind.POST, entry("New giveaway").kind)
        assertNull(entry("New giveaway").replyTo)
        assertEquals(Kind.OTHER, entry("Started following you", tag = null).kind)
    }

    @Test
    fun `finds full and bare links without trailing punctuation`() {
        val links = findLinks("Берите (https://claude.ai/referral/AbC?x=1), и cursor.com/r/Z9!")
        assertEquals(
            listOf("https://claude.ai/referral/AbC?x=1", "https://cursor.com/r/Z9"),
            links.map { it.url },
        )
        assertEquals("claude.ai", links[0].host)
        assertEquals("/referral/AbC?x=1", links[0].path)
        assertTrue(links.all { it.complete })
    }

    @Test
    fun `usernames and emails are not links`() {
        assertTrue(findLinks("jane.doe, me@mail.com/x, version 2.0").isEmpty())
    }

    @Test
    fun `cut link is marked incomplete`() {
        assertFalse(findLinks("take https://claude.ai/refer…").single().complete)
        assertFalse(findLinks("take https://claude.ai/refer...").single().complete)
    }

    @Test
    fun `shows the real host of a deceptive link`() {
        assertEquals("evil.com", findLinks("https://claude.ai@evil.com/pass").single().host)
    }

    @Test
    fun `preview hides links but keeps the rest`() {
        assertEquals("Free pass, hurry", entry("Free pass, https://claude.ai/r/1 hurry").preview)
        assertEquals("", entry("https://claude.ai/r/1").preview)
        assertEquals("ask jane.doe", entry("ask jane.doe").preview)
    }

    @Test
    fun `same link is listed once`() {
        assertEquals(1, findLinks("https://x.ai/a https://x.ai/a").size)
    }

    @Test
    fun `filters and search work together`() {
        val all = listOf(
            entry("Free pass https://claude.ai/r/1"),
            entry("Replied to bob: soon"),
            entry("Liked your reply: thx", tag = null, title = "carol"),
        )
        assertEquals(3, all.count(Filter.ALL::accepts))
        assertEquals(1, all.count(Filter.LINKS::accepts))
        assertEquals(1, all.count(Filter.POSTS::accepts))
        assertEquals(1, all.count(Filter.REPLIES::accepts))
        assertEquals(1, all.search("AI.DEALS pass").size)
        assertEquals("carol", all.search("carol").single().author)
        assertEquals(3, all.search("  ").size)
    }
}
