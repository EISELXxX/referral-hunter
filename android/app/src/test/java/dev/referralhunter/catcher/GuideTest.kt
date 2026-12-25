package dev.referralhunter.catcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Инструкция из поста по шагам. */
class GuideTest {
    @Test
    fun `numbered lines become steps`() {
        val guide = guideIn("ChatGPT Plus на месяц бесплатно:\n\n1. Открой chatgpt.com/students\n2) Войди в аккаунт\nпочта нужна учебная\n3. Нажми Claim\n\nРаботает до 31 января")!!
        assertEquals("ChatGPT Plus на месяц бесплатно:", guide.before)
        assertEquals(listOf("Открой chatgpt.com/students", "Войди в аккаунт\nпочта нужна учебная", "Нажми Claim"), guide.steps)
        assertEquals("Работает до 31 января", guide.after)
    }

    @Test
    fun `other ways to number`() {
        assertEquals(listOf("Open", "Claim"), guideIn("Step 1: Open\nStep 2: Claim")?.steps)
        assertEquals(listOf("Открой", "Забери"), guideIn("Шаг 1. Открой\n\nШаг 2. Забери")?.steps)
        assertEquals(listOf("Open", "Claim"), guideIn("1️⃣ Open\n2️⃣ Claim")?.steps)
    }

    @Test
    fun `not every number is a step`() {
        for (text in listOf("", "1. Только один", "2. Начали не с первого\n3. Дальше", "1.5 млн токенов\n2.5 млн токенов", "12:45\n1:30", "1 месяц\n2 месяца")) {
            assertNull(text, guideIn(text))
        }
        // Это список кодов, он показан отдельно.
        assertNull(guideIn("1. JIG48GHE8\n2. K2M9QX41T", codes = listOf("JIG48GHE8", "K2M9QX41T")))
    }
}
