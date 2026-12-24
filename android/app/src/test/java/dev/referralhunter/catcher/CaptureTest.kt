package dev.referralhunter.catcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CaptureTest {

    private fun capture(
        fields: Map<String, String> = mapOf(
            "android.title" to "ai.deals",
            "android.text" to "Liked your reply: thx so much",
        ),
        postedAt: Long = 1_000,
        key: String = "key-1",
    ) = Capture("com.instagram.barcelona", key, null, postedAt, false, fields)

    @Test
    fun `reads title and text of a real Threads notification`() {
        val like = capture()
        assertEquals("Threads", like.appName)
        assertEquals("ai.deals", like.title)
        assertEquals("Liked your reply: thx so much", like.body)
    }

    @Test
    fun `prefers expanded text over short text`() {
        val post = capture(
            mapOf("android.text" to "Free Claude…", "android.bigText" to "Free Claude pass: link"),
        )
        assertEquals("Free Claude pass: link", post.body)
        assertFalse(post.looksTruncated)
    }

    @Test
    fun `marks text ending with ellipsis as truncated`() {
        assertTrue(capture(mapOf("android.text" to "Free Claude…")).looksTruncated)
        assertTrue(capture(mapOf("android.text" to "Free Claude... ")).looksTruncated)
        assertFalse(capture(mapOf("android.text" to "Free Claude")).looksTruncated)
    }

    @Test
    fun `survives notification without text`() {
        val empty = capture(emptyMap())
        assertEquals("", empty.title)
        assertEquals("", empty.body)
    }

    @Test
    fun `same notification has same fingerprint`() {
        assertEquals(capture().fingerprint, capture().fingerprint)
    }

    @Test
    fun `same text at another time is a different notification`() {
        assertNotEquals(capture(postedAt = 1).fingerprint, capture(postedAt = 2).fingerprint)
    }

    @Test
    fun `changed text is a different notification`() {
        val changed = capture(mapOf("android.title" to "ai.deals", "android.text" to "New"))
        assertNotEquals(capture().fingerprint, changed.fingerprint)
    }

    @Test
    fun `fields survive saving and loading`() {
        val fields = mapOf("android.text" to "Раздача 🔥 \"Claude\"\nhttps://claude.ai/x", "a" to "|")
        val restored = Capture.fieldsFromJson(Capture.fieldsToJson(fields).toString())
        assertEquals(fields, restored)
    }

    @Test
    fun `exported record stays on one line`() {
        val json = capture(mapOf("android.text" to "one\ntwo")).toJson().toString()
        assertFalse(json.contains('\n'))
        assertTrue(json.contains("one\\ntwo"))
    }
}
