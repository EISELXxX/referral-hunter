package dev.referralhunter.catcher

import dev.referralhunter.catcher.ui.about
import dev.referralhunter.catcher.ui.glued
import dev.referralhunter.catcher.ui.withDots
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
        assertEquals("claude.ai/referral/AbC?x=1", links[0].address)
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
    fun `preview hides links at the end and shortens them in the middle`() {
        assertEquals("Free pass, claude.ai hurry", entry("Free pass, https://claude.ai/r/1 hurry").preview)
        assertEquals("First claude.ai, then this", entry("First https://claude.ai/r/1, then this (https://cursor.com/r/2)").preview)
        assertEquals("Free pass", entry("Free pass https://claude.ai/r/1\nhttps://cursor.com/r/2").preview)
        assertEquals("", entry("https://claude.ai/r/1").preview)
        assertEquals("Two at once: claude.ai and cursor.com", entry("Two at once: https://claude.ai/r/1 and https://cursor.com/r/2").preview)
        assertEquals("Подробности на claude.ai", entry("Подробности на https://claude.ai/r/1").preview)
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
        assertEquals(1, all.count(Filter.FINDS::accepts))
        assertEquals(1, all.count(Filter.POSTS::accepts))
        assertEquals(1, all.count(Filter.REPLIES::accepts))
        assertEquals(1, all.search("AI.DEALS pass").size)
        assertEquals("carol", all.search("carol").single().author.name)
        assertEquals(3, all.search("  ").size)
    }

    @Test
    fun `empty lines are left out of the preview only`() {
        val post = entry("Hello everyone,\n\n\nnew  pass  today")
        assertEquals("Hello everyone,\nnew pass today", post.preview)
        assertEquals("Hello everyone,\n\n\nnew  pass  today", post.message)
    }

    @Test
    fun `cut text is told apart from a cut link`() {
        assertTrue(entry("Free Claude pass for ever…").textIsCut)
        assertFalse(entry("take https://claude.ai/refer…").textIsCut)
        assertFalse(entry("Free Claude pass").textIsCut)
        assertEquals("one two…", "one two... ".withDots())
        assertEquals("one two…", "one two…".withDots())
        assertEquals("one two…", "one two".withDots())
    }

    @Test
    fun `card keeps a cut link in the text and hides a whole one`() {
        assertEquals("Free pass", entry("Free pass https://claude.ai/r/1").message)
        assertEquals("Free pass https://claude.ai/re…", entry("Free pass https://claude.ai/re…").message)
        assertEquals("Free pass", entry("Free pass https://claude.ai/re…").preview)
    }

    @Test
    fun `site named in passing is a link only when something is given away`() {
        val talk = entry("I spend all day in claude.ai")
        assertTrue(talk.links.isEmpty())
        assertEquals("I spend all day in claude.ai", talk.preview)
        assertEquals("Lovable", entry("lovable.dev gives free credits this weekend").links.single().service)
    }

    @Test
    fun `finds are posts about a giveaway, not any link or cut text`() {
        fun isFind(text: String) = Filter.FINDS.accepts(entry(text))
        assertTrue(isFind("Free ChatGPT Plus trial https://bit.ly/3xYz"))
        assertTrue(isFind("Giving away 3 OpenRouter credits packs, DM me"))
        assertFalse(isFind("Claude has a new release https://claude.ai/news"))
        assertFalse(isFind("My weekend project works, and it is called…"))
    }

    /** Текст в лайке - наш собственный ответ, а не новый пост автора. */
    @Test
    fun `link inside a like is not a find`() {
        val like = entry("Liked your reply: look https://claude.ai/r/1", tag = null)
        assertTrue(like.links.isEmpty())
        assertNull(like.verdict)
        assertFalse(Filter.FINDS.accepts(like))
    }

    @Test
    fun `short words do not hang at the end of a line`() {
        assertEquals("Доступ к\u00A0уведомлениям, и\u00A0ещё нажми\u00A0⋮\u00A0там", "Доступ к уведомлениям, и ещё нажми ⋮ там".glued())
        assertEquals("«Без\u00A0ограничений»", "«Без ограничений»".glued())
    }

    @Test
    fun `says who is answered`() {
        assertEquals("В ответ jane.doe", about(entry("Replied to jane.doe: soon")))
        assertNull(about(entry("New post")))
    }
}
