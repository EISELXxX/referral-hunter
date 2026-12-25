package dev.referralhunter.catcher

import androidx.compose.ui.graphics.luminance
import dev.referralhunter.catcher.ui.inkOn
import dev.referralhunter.catcher.ui.plateColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FreshnessTest {
    private val minute = 60_000L
    private val now = 1_000 * 24 * 60 * minute

    private fun post(text: String, minutesAgo: Long) = Entry.from(
        minutesAgo,
        Capture("com.instagram.barcelona", "k", null, now - minutesAgo * minute, false, mapOf("android.title" to "a", "android.text" to text)),
    )

    @Test
    fun `cools down from one to zero in a day`() {
        assertEquals(1f, freshness(0), 0f)
        assertEquals(1f, freshness(15 * minute), 0f)
        assertEquals(0f, freshness(24 * 60 * minute), 0f)
        val steps = (1..48).map { freshness(it * 30 * minute) }
        assertTrue(steps.zipWithNext().all { (newer, older) -> newer > older || older == 0f })
    }

    @Test
    fun `text is readable on a plate of any age`() {
        for (dark in listOf(false, true)) {
            for (minutes in 0..1_500) {
                val plate = plateColor(minutes * minute, dark)
                val (light, deep) = listOf(plate, inkOn(plate)).map { it.luminance() + 0.05f }.sortedDescending()
                assertTrue("$minutes мин, тёмная тема: $dark", light / deep >= 4.5f)
            }
        }
    }

    @Test
    fun `clock moved back does not break anything`() {
        assertEquals(1f, freshness(-5 * minute), 0f)
        assertEquals("Только что", ageText(-5 * minute))
    }

    @Test
    fun `age is written in correct Russian`() {
        val expected = mapOf(
            0 to "Только что", 1 to "1 минуту назад", 2 to "2 минуты назад", 5 to "5 минут назад",
            11 to "11 минут назад", 21 to "21 минуту назад", 59 to "59 минут назад",
            60 to "Час назад", 119 to "Час назад", 120 to "2 часа назад",
        )
        expected.forEach { (minutes, text) -> assertEquals(text, ageText(minutes * minute)) }
    }

    @Test
    fun `newest find goes on top`() {
        val old = post("https://claude.ai/r/1", 40)
        val newer = post("https://cursor.com/r/2", 5)
        assertEquals("Cursor", freshFind(listOf(newer, old), now)?.title)
    }

    @Test
    fun `invite is more important than another official page`() {
        val find = freshFind(listOf(post("Free Claude: rules https://claude.com/edu pass https://claude.ai/referral/1", 5)), now)
        assertEquals("https://claude.ai/referral/1", find?.link?.url)
    }

    @Test
    fun `promo code goes on top without a link`() {
        val find = freshFind(listOf(post("Replit promo code: SHIP2026", 5)), now)
        assertEquals("Replit", find?.title)
        assertEquals("SHIP2026", find?.codes?.single())
        assertNull(find?.link)
    }

    @Test
    fun `everything one cannot use right away does not go on top`() {
        val entries = listOf(
            post("https://claude-free.example/r/1", 1),
            post("https://claude.ai/refer…", 2),
            post("no link", 3),
            post("Claude has a new release https://claude.ai/news", 4),
            post("Expired: free Claude pass https://claude.ai/r/1", 5),
            post("Buggy site, free Claude https://claude.ai/r/1", 6),
            post("Free Claude https://claude.ai/r/1 or https://claude-free.example/r/1", 7),
            post("https://claude.ai/r/1", 181),
        )
        assertNull(freshFind(entries, now))
    }
}
