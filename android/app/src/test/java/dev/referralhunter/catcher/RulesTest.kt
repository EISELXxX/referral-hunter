package dev.referralhunter.catcher

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Те же примеры, по которым проверяется бот. Разошлись решения - тест не пройдёт. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RulesTest {
    private val shared = JSONObject(File("../../shared/cases.json").readText())

    /** Настоящие посты лежат только на ПК автора: они написаны другими людьми. */
    private val private = File("../../bot/tests/private/real_posts.jsonl")
        .takeIf { it.exists() }?.readLines().orEmpty().filter { it.isNotBlank() }.map { JSONObject(it) }

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
    private fun JSONArray.strings() = (0 until length()).map { getString(it) }

    @Test
    fun `decides the same as the bot`() {
        val cases = shared.getJSONArray("posts").objects() + private
        assertTrue(cases.size > 40)
        for (case in cases) {
            val name = case.getString("name")
            val verdict = judge(case.getString("text"), case.optBoolean("truncated"))
            if (case.isNull("priority")) {
                assertNull(name, verdict)
                continue
            }
            assertNotNull(name, verdict)
            val answer = mapOf(
                "services" to verdict!!.services,
                "links" to verdict.links.map { it.url },
                "codes" to verdict.codes,
                "code_links" to verdict.codes.mapNotNull { verdict.codeLinks[it]?.url },
                "reasons" to verdict.reasons,
                "conditions" to verdict.conditions,
            ).filterKeys(case::has)
            assertEquals(name, case.getString("priority"), verdict.priority.name)
            assertEquals(name, answer.mapValues { (field, _) -> case.getJSONArray(field).strings() }, answer)
        }
    }

    @Test
    fun `finds offers and keeps silent about ordinary posts`() {
        fun found(list: String) = shared.getJSONArray(list).strings().filter { judge(it, truncated = false) != null }
        assertEquals(shared.getJSONArray("offers").strings(), found("offers"))
        assertEquals(emptyList<String>(), found("not_offers"))
    }

    @Test
    fun `finds the same links as the bot`() {
        for (case in shared.getJSONArray("links").objects()) {
            val text = case.getString("text")
            assertEquals(text, case.getJSONArray("urls").strings(), findLinks(text).map { it.url })
        }
    }

    @Test
    fun `restored and cut links are marked`() {
        assertTrue(findLinks("https://claude.ai/referral/\nQm4xT9wLpA").single().restored)
        assertFalse(findLinks("https://claude.ai/referral/Qm4xT9wLpA").single().restored)
        assertFalse(findLinks("https://claude.ai/refer…").single().complete)
        assertFalse(findLinks("https://claude.ai/refer...").single().complete)
    }

    @Test
    fun `huge text does not freeze the app`() {
        for (junk in listOf(" ", "a.", "/ ", "claude . ", "https://claude.ai/", "\n", "-", "free guide ", "промокод ")) {
            val started = System.nanoTime()
            // Поделиться можно текстом любой длины, поэтому и предел проверяем вместе с правилами.
            judge("промокод" + junk.repeat(20_000), truncated = false)
            val ms = (System.nanoTime() - started) / 1_000_000
            assertTrue("$junk: $ms мс", ms < 1_500)
        }
    }
}
