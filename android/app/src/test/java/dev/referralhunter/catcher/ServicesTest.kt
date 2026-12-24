package dev.referralhunter.catcher

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServicesTest {
    @Test
    fun `official sites get a name`() {
        assertEquals("Claude", serviceName("claude.ai", "/referral/Qm4x"))
        assertEquals("Gemini", serviceName("aistudio.google.com", ""))
        assertEquals("Claude", serviceName("support.claude.com", "/ru"))
        assertEquals("GitHub Copilot", serviceName("github.com", "/features/copilot?ref=1"))
    }

    @Test
    fun `lookalikes and user pages stay nameless`() {
        assertNull(serviceName("claude-free.example", "/referral/1"))
        assertNull(serviceName("claude.ai.evil.example", "/referral/1"))
        assertNull(serviceName("notclaude.ai", ""))
        assertNull(serviceName("claude.ai", "/share/1"))
        assertNull(serviceName("claude.ai", "/share?id=1"))
        assertNull(serviceName("replit.com", "/@someone/free-claude"))
        assertNull(serviceName("github.com", "/someone/repo"))
    }

    @Test
    fun `link without a service says what it is`() {
        fun title(address: String) = findLinks("https://$address").single().title
        assertEquals("Claude", title("claude.ai/referral/1"))
        assertEquals("Незнакомый сайт", title("claude-free.example/referral/1"))
        assertEquals("Короткая ссылка", title("t.co/Ab12Cd3"))
        assertEquals("Страница пользователя", title("claude.ai/share/1"))
        assertEquals("claude-free.example", title("claude-free.example/ref…"))
    }

    @Test
    fun `short link sites are the same as in the bot`() {
        val bot = File("../../bot/src/referral_hunter/safety.py").readText().substringAfter("_SHORTENERS = {").substringBefore("}")
        assertEquals(Regex("\"([^\"]+)\"").findAll(bot).map { it.groupValues[1] }.toSortedSet(), SHORTENERS.toSortedSet())
    }

    /** Если бот узнает новый адрес, а приложение нет, они начнут судить о ссылках по-разному. */
    @Test
    fun `list is the same as in the bot`() {
        val bot = File("../../bot/src/referral_hunter/services.py").readText().substringAfter("SERVICES = (").substringBefore("\ndef ")
        val address = Regex(""""((?:[a-z0-9-]+\.)+[a-z]+(?:/[a-z@/]+)?)"""")
        val app = SERVICES.flatMap { it.sites + it.userPages }
        assertEquals(address.findAll(bot).map { it.groupValues[1] }.toSortedSet(), app.toSortedSet())
        SERVICES.forEach { assertEquals(it.name, true, "\"${it.name}\"" in bot) }
    }
}
