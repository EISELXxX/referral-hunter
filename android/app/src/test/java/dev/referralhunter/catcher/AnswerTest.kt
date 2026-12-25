package dev.referralhunter.catcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Что ответить на текст, которым поделились из другого приложения. */
class AnswerTest {
    private fun titleOf(text: String) = answerTo(text).title

    @Test
    fun `giveaway gets its verdict`() {
        val answer = answerTo("Free Claude pass https://claude.ai/referral/A1b2")
        assertEquals("Приглашение", answer.title)
        assertEquals(listOf("официальный сайт Claude", "Claude доступен с 18 лет"), answer.reasons.take(2))
        assertEquals(listOf("claude.ai/referral/A1b2"), answer.links.map { it.address })
    }

    @Test
    fun `promo code is named and its text is not repeated`() {
        val answer = answerTo("Replit promo code: SHIP2026")
        assertEquals("Промокод", answer.title)
        assertEquals(emptyList<String>(), answer.reasons)
    }

    @Test
    fun `risky answer keeps only the warnings`() {
        val answer = answerTo("Free Claude https://claude.ai/referral/A1b2 or https://claude-free.example/x")
        assertEquals("Осторожно", answer.title)
        assertEquals(listOf("сайт claude-free.example похож на Claude, но не официальный"), answer.reasons)
    }

    @Test
    fun `bare fake link is dangerous without any words`() = assertEquals("Осторожно", titleOf("https://claude-free.example/x"))

    @Test
    fun `link without a giveaway still says whose site it is`() {
        val answer = answerTo("https://claude.ai/news")
        assertEquals("Раздачи не видно", answer.title)
        assertEquals(listOf("официальный сайт Claude"), answer.reasons)
        assertEquals(1, answer.links.size)
        assertEquals(listOf("сайт deals.example не в списке официальных"), answerTo("https://deals.example/x").reasons)
    }

    /** Threads и X отдают в «Поделиться» только адрес поста. Без интернета прочитать сам пост нельзя. */
    @Test
    fun `link to a post is not judged as a site`() {
        for (address in listOf("www.threads.com/@ai.deals/post/DAbC12?xmt=1", "x.com/deals/status/123?s=20", "t.me/deals/15")) {
            val answer = answerTo("https://$address")
            assertEquals(address, "Это ссылка на пост", answer.title)
            assertTrue(answer.links.isEmpty())
        }
        assertEquals("Приглашение", titleOf("Free Claude https://claude.ai/referral/A1b2 https://x.com/deals/status/123"))
        assertEquals("Проверь сам", titleOf("Giving away ChatGPT credits https://x.com/deals/status/123"))
    }

    @Test
    fun `text about nothing gets an honest answer`() {
        for (text in listOf("", "Good morning", "Free pizza today")) {
            assertEquals("Раздачи не видно", titleOf(text))
            assertEquals(listOf("в тексте не нашлось ни раздачи, ни ссылки"), answerTo(text).reasons)
        }
    }
}
