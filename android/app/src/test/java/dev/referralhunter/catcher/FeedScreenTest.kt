package dev.referralhunter.catcher

import androidx.compose.foundation.background
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import dev.referralhunter.catcher.ui.FeedActions
import dev.referralhunter.catcher.ui.FeedScreen
import dev.referralhunter.catcher.ui.FeedState
import dev.referralhunter.catcher.ui.LightColors
import dev.referralhunter.catcher.ui.Notice
import dev.referralhunter.catcher.ui.Orange
import dev.referralhunter.catcher.ui.Pictures
import dev.referralhunter.catcher.ui.glued
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

class FeedScreenTest : ScreenTest() {
    @Test
    fun `fresh link stands above the feed and opens`() {
        var opened: Link? = null
        showFeed("fresh", actions = FeedActions(openLink = { _, link -> opened = link }))
        rule.onNodeWithText("2 минуты назад").assertIsDisplayed()
        rule.onNodeWithText("Claude").assertIsDisplayed()
        rule.onNodeWithText("Лента").assertDoesNotExist()
        rule.onNodeWithText("Открыть ссылку").performClick()
        assertEquals("https://claude.ai/referral/Qm4xT9wLpA", opened?.url)

        scrollTo("Ссылка обрезана")
        rule.onNodeWithText("Лента").assertIsDisplayed()
        save("fresh-scrolled")
    }

    @Test
    fun `new link appears on top without scrolling`() {
        var current by mutableStateOf(state.copy(entries = entries.drop(1)))
        show("arrival") { FeedScreen(current, FeedActions()) }
        rule.onNodeWithText("Лента").assertIsDisplayed()
        current = state
        rule.waitForIdle()
        rule.onNodeWithText("Claude").assertIsDisplayed()
        rule.onNodeWithText("2 минуты назад").assertIsDisplayed()
        save("arrival")
    }

    @Test
    fun `new link does not move the feed being read`() {
        var current by mutableStateOf(state.copy(entries = entries.drop(1)))
        show("arrival-scrolled") { FeedScreen(current, FeedActions()) }
        scrollTo("Ссылка обрезана")
        current = state
        rule.waitForIdle()
        rule.onNodeWithText("Ссылка обрезана").assertIsDisplayed()
        rule.onNodeWithText("Лента").assertIsDisplayed()
        save("arrival-scrolled")
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun freshNarrow() = showFeed("fresh-narrow")

    @Test
    @Config(qualifiers = "w832dp-h384dp-land-xhdpi")
    fun freshLandscape() = showFeed("fresh-landscape")

    @Test
    fun freshDark() {
        val perplexity = entry(1, "ai.deals", "Год Perplexity Pro, первые 50 человек https://perplexity.ai/join/p/Hn72kQ", 5)
        showFeed("fresh-dark", state.copy(entries = listOf(perplexity) + entries.drop(1)), dark = true)
        rule.onNodeWithText("Perplexity").assertIsDisplayed()
    }

    @Test
    fun `calm feed and its tabs`() {
        showFeed("calm", state.copy(entries = entries.drop(1)))
        rule.onNodeWithText("Лента").assertIsDisplayed()
        rule.onNodeWithText("Раздачи 3").assertIsDisplayed()
        rule.onNodeWithText("Ответы").performClick()
        rule.onNodeWithText("will post the link once it is live").assertIsDisplayed()
        rule.onNodeWithText("Cursor Deals").assertDoesNotExist()
    }

    /** Так лента выглядит сразу после обновления: аватарок старых авторов ещё нет. */
    @Test
    fun withoutAvatars() = showFeed("no-avatars", state.copy(entries = entries.drop(1), pictures = Pictures(apps = pictures.apps)))

    @Test
    fun calmDark() = showFeed("calm-dark", state.copy(entries = entries.drop(1)), dark = true)

    /** Чем старше ссылка, тем бледнее пластина. */
    private val cooling = state.copy(
        entries = listOf(60L to "claude.ai/r/1", 200L to "chatgpt.com/invite/2", 400L to "gemini.google.com/pass/3", 700L to "x.ai/grok/4", 1290L to "replit.com/refer/5")
            .mapIndexed { index, (minutes, address) -> entry(index + 20L, "ai.deals", "https://$address", minutes) },
    )

    @Test
    fun cooling() = showFeed("cooling", cooling)

    @Test
    fun coolingDark() = showFeed("cooling-dark", cooling, dark = true)

    @Test
    fun `empty tab says what is missing`() {
        showFeed("no-finds", state.copy(entries = entries.take(4)))
        rule.onNodeWithText("Раздачи 1").performClick()
        rule.onNodeWithText("Других раздач нет").assertIsDisplayed()
        save("no-finds")
    }

    @Test
    fun search() {
        showFeed("search")
        rule.onNodeWithContentDescription("Поиск").performClick()
        rule.onNodeWithContentDescription("Поиск").performTextInput("openrouter")
        rule.onNodeWithText("free.credits").assertIsDisplayed()
        rule.onNodeWithText("Cursor Deals").assertDoesNotExist()
        save("search")
        rule.onNodeWithContentDescription("Очистить").performClick()
        rule.onNodeWithContentDescription("Поиск").performTextInput("такого нет")
        rule.onNodeWithText("Ничего не найдено").assertIsDisplayed()
        rule.onNodeWithContentDescription("Закрыть поиск").performClick()
        rule.onNodeWithText("2 минуты назад").assertIsDisplayed()
    }

    @Test
    @Config(fontScale = 1.5f)
    fun freshLargeFont() = showFeed("fresh-large-font")

    @Test
    @Config(fontScale = 1.5f)
    fun calmLargeFont() = showFeed("calm-large-font", state.copy(entries = entries.drop(1)))

    @Test
    fun empty() {
        var opened = ""
        showFeed("empty", FeedState(pictures = pictures, loaded = true, now = now), actions = FeedActions(openApp = { opened = it }))
        rule.onNodeWithText("Открыть Threads").performClick()
        assertEquals(THREADS, opened)
    }

    @Test
    fun `one question at a time`() {
        val answers = mutableListOf<String>()
        val actions = FeedActions(accept = { answers += "да $it" }, dismiss = { answers += "нет $it" })
        showFeed("question", state.copy(entries = entries.drop(1), linkAlerts = false, runsInBackground = false), actions = actions)
        rule.onNodeWithText("Android может остановить", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Включить").performClick()
        rule.onNodeWithText("Не надо").performClick()
        assertEquals(listOf("да ALERTS", "нет ALERTS"), answers)
    }

    @Test
    fun background() = showFeed("background", state.copy(entries = entries.drop(1), runsInBackground = false), dark = true)

    @Test
    fun `answered question does not come back`() {
        showFeed("answered", state.copy(linkAlerts = false, answered = setOf(Notice.ALERTS)))
        rule.onNodeWithText(Notice.ALERTS.text.glued()).assertDoesNotExist()
    }

    @Test
    fun `cut post leads to the source`() {
        var source: Entry? = null
        showFeed("cut-post", state.copy(entries = listOf(cutPost)), actions = FeedActions(openSource = { source = it }))
        rule.onNodeWithText("Читать дальше в X").performClick()
        assertEquals(cutPost, source)
    }

    private val fake = entry(9, "Daily AI Deals", "Бесплатный Claude на год https://claude-free-pass.promo-gifts.example/referral/Qm4xT9", 2, X)

    /** Оранжевый зовёт нажать, поэтому подделке он достаться не должен. */
    @Test
    fun `fresh link to an unknown site stays grey`() {
        val real = entry(10, "ai.deals", "https://claude.ai/r/1 https://cursor.com/r/2", 2)
        showFeed("unknown-and-known", state.copy(entries = listOf(real, fake)))
        scrollTo("Не Claude")
        assertEquals(LightColors.surfaceVariant, plateBehind("Не Claude"))
        assertEquals(Orange, plateBehind("2 минуты назад"))
    }

    @Test
    fun `fake site keeps its real name and stays in the feed`() {
        val several = entry(
            10, "ai.deals",
            "Раздачи: https://claude.ai/r/1 https://cursor.com/r/2 https://lovable.dev/r/3 https://replit.com/r/4 https://x.ai/r/5", 300,
        )
        showFeed("unknown-site", state.copy(entries = listOf(fake, several)))
        rule.onNodeWithText("Лента").assertIsDisplayed()
        rule.onNodeWithText("Не Claude").assertIsDisplayed()
        rule.onAllNodesWithText("claude-free-pass.promo-gifts.example", substring = true, useUnmergedTree = true).assertCountEquals(1)
        rule.onNodeWithText("Ещё 2 ссылки").assertExists()
    }

    @Test
    fun severalFreshLinks() {
        val post = "Две раздачи сразу: https://claude.ai/referral/A1b2C3 и https://cursor.com/invite?code=Z9y8X7"
        showFeed("several-fresh", state.copy(entries = listOf(entry(9, "Daily AI Deals", post, 70, X)) + entries.drop(1)), dark = true)
        rule.onNodeWithText("Ещё 1 ссылка").assertIsDisplayed()
    }

    /** Официальную ссылку открываем сразу, остальные сначала показываем в карточке вместе с объяснением. */
    @Test
    fun `only an official link opens from the feed`() {
        val log = mutableListOf<String>()
        val actions = FeedActions(open = { log += "карточка ${it.id}" }, openLink = { _, link -> log += link.host })
        val posts = listOf(
            entry(20, "ai.deals", "Free Perplexity Pro https://perplexity.ai/students", 300),
            entry(21, "ai.deals", "Free ChatGPT Plus trial https://bit.ly/3xYz", 301),
            entry(22, "ai.deals", "Free Claude pass https://claude-free.example/pass", 302),
            entry(23, "ai.deals", "Buggy site, unlimited Grok https://grok.com/plans", 303),
        )
        showFeed("trust", state.copy(entries = posts), actions = actions)
        for (title in listOf("Perplexity", "Короткая ссылка", "Не Claude", "Grok")) rule.onNodeWithText(title).performClick()
        assertEquals(listOf("perplexity.ai", "карточка 21", "карточка 22", "карточка 23"), log)
    }

    @Test
    fun `post says what is wrong with the offer`() {
        val posts = listOf(
            entry(20, "ai.deals", "Buggy site gives unlimited ChatGPT Business links", 300),
            entry(21, "ai.deals", "Expired: free Claude pass https://claude.ai/referral/Qm4x", 301),
            entry(22, "ai.deals", "Win free Perplexity Pro! Submit your entry https://perplexity.ai/contest", 302),
            entry(23, "ai.deals", "Claude has a new release https://claude.ai/news", 303),
        )
        showFeed("notes", state.copy(entries = posts))
        rule.onNodeWithText("Похоже на обход правил: аккаунт могут закрыть").assertIsDisplayed()
        rule.onNodeWithText("Похоже, предложение закончилось").assertIsDisplayed()
        rule.onNodeWithText("Это конкурс: приз получат не все").assertIsDisplayed()
    }

    @Test
    fun `old offer and news are not coloured`() {
        val posts = listOf(
            entry(21, "ai.deals", "Expired: free Claude pass https://claude.ai/referral/Qm4x", 5),
            entry(23, "ai.deals", "Grok has a new release https://x.ai/news", 6),
        )
        showFeed("grey-official", state.copy(entries = posts))
        assertEquals(LightColors.surfaceVariant, plateBehind("Claude"))
        assertEquals(LightColors.surfaceVariant, plateBehind("Grok"))
    }

    @Test
    fun `promo code is copied from the top and from the feed`() {
        val copied = mutableListOf<String>()
        val posts = listOf(
            entry(20, "ai.deals", "Replit promo code: SHIP2026", 5),
            entry(21, "free.credits", "Perplexity Pro free: use code SPRING-26 on https://perplexity.ai/join", 50),
        )
        showFeed("codes", state.copy(entries = posts), actions = FeedActions(copyCode = { copied += it }))
        rule.onNodeWithText("Скопировать промокод").performClick()
        rule.onNodeWithText("SPRING-26").performClick()
        assertEquals(listOf("SHIP2026", "SPRING-26"), copied)
    }

    @Test
    fun manyCodes() {
        var opened = ""
        val text = "Держите гостевые коды Claude\nJIG48GHE8\nK2M9QX41T\nR8WZ3NLD5\nT5VB7MKQ2"
        val posts = listOf(entry(20, "ai.deals", text, 5), entry(21, "free.credits", text.replace('2', '3'), 50))
        showFeed("many-codes", state.copy(entries = posts), actions = FeedActions(openLink = { _, link -> opened = link.url }))
        rule.onNodeWithText("Промокод JIG48GHE8, ещё 3").assertIsDisplayed()
        rule.onNodeWithText("Ещё 1 промокод").assertExists()
        rule.onNodeWithText("Открыть ссылку").performClick()
        assertEquals("https://claude.ai/referral/JIG48GHE8", opened)
        rule.onNodeWithText("K3M9QX41T").performClick()
        assertEquals("https://claude.ai/referral/K3M9QX41T", opened)
    }

    @Test
    fun codeAndLink() {
        val post = entry(21, "free.credits", "Perplexity Pro free for a month, use code SPRING-26 https://perplexity.ai/join", 5)
        showFeed("code-and-link", state.copy(entries = listOf(post) + entries.drop(1)))
        rule.onNodeWithText("Промокод SPRING-26").assertIsDisplayed()
    }
}
