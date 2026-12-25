package dev.referralhunter.catcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.referralhunter.catcher.ui.CheckActions
import dev.referralhunter.catcher.ui.CheckSheet
import dev.referralhunter.catcher.ui.Edge
import dev.referralhunter.catcher.ui.LightColors
import dev.referralhunter.catcher.ui.PostActions
import dev.referralhunter.catcher.ui.PostSheet
import dev.referralhunter.catcher.ui.ReadingSheet
import dev.referralhunter.catcher.ui.SettingsActions
import dev.referralhunter.catcher.ui.SettingsSheet
import dev.referralhunter.catcher.ui.SetupScreen
import dev.referralhunter.catcher.ui.WideWord
import dev.referralhunter.catcher.ui.glued
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** Карточка поста, настройки, первый запуск, шрифт и иконка. */
class OtherScreensTest : ScreenTest() {
    @Test
    fun post() {
        var copied: Link? = null
        showSheet("post") { PostSheet(invite, pictures, now, "Открыть в Threads", PostActions(copyLink = { copied = it })) }
        rule.onNodeWithText("Threads, сегодня в 21:41").assertIsDisplayed()
        rule.onNodeWithText("Приглашение").assertIsDisplayed()
        rule.onNodeWithText("Официальный сайт Claude").assertIsDisplayed()
        rule.onNodeWithText("Claude доступен с 18 лет".glued()).assertIsDisplayed()
        rule.onNodeWithContentDescription("Скопировать ссылку").performClick()
        assertEquals("https://claude.ai/referral/Qm4xT9wLpA", copied?.url)
    }

    @Test
    fun postWithCode() {
        var copied = ""
        val post = entry(9, "ai.deals", "Replit promo code: SHIP2026", 5)
        showSheet("post-code") { PostSheet(post, pictures, now, "Открыть в Threads", PostActions(copyCode = { copied = it })) }
        rule.onNodeWithText("Скопировать промокод").performClick()
        assertEquals("SHIP2026", copied)
        rule.onNodeWithText("Есть промокод").assertDoesNotExist()
    }

    private val manyCodes = "Держите гостевые коды Claude\nJIG48GHE8\nanna.k: K2M9QX41T\nИ ещё: R8WZ3NLD5"

    @Test
    fun postWithManyCodes() {
        var opened = ""
        var copied = ""
        val post = entry(9, "ai.deals", manyCodes, 5)
        val actions = PostActions(openLink = { opened = it.url }, copyCode = { copied = it })
        showSheet("post-codes") { PostSheet(post, pictures, now, "Открыть в Threads", actions) }
        rule.onNodeWithText("Промокоды").assertIsDisplayed()
        rule.onNodeWithText("K2M9QX41T").performClick()
        assertEquals("https://claude.ai/referral/K2M9QX41T", opened)
        rule.onNodeWithContentDescription("Скопировать R8WZ3NLD5").performClick()
        assertEquals("R8WZ3NLD5", copied)
    }

    @Test
    fun postWithOneReadyCode() {
        var opened = ""
        val post = entry(9, "ai.deals", "Claude invite code: JIG48GHE8", 5)
        showSheet("post-code-link") { PostSheet(post, pictures, now, "Открыть в Threads", PostActions(openLink = { opened = it.url })) }
        rule.onNodeWithText("Открыть ссылку").performClick()
        assertEquals("https://claude.ai/referral/JIG48GHE8", opened)
    }

    private val guideText = "ChatGPT Plus на месяц бесплатно для студентов:\n1. Открой https://chatgpt.com/students\n" +
        "2. Войди и подтверди, что учишься\n3. Нажми Claim\n\nДействует до 31 января"

    @Test
    fun postWithSteps() {
        var opened = ""
        val post = entry(9, "ai.deals", guideText, 5)
        showSheet("post-steps") { PostSheet(post, pictures, now, "Открыть в Threads", PostActions(openLink = { opened = it.url })) }
        rule.onNodeWithText("По шагам").assertIsDisplayed()
        rule.onNodeWithText("Войди и подтверди, что учишься").assertIsDisplayed()
        rule.onNodeWithText("Открыть chatgpt.com").performClick()
        assertEquals("https://chatgpt.com/students", opened)
    }

    @Test
    fun checkStepsDark() {
        answer("check-steps", guideText, dark = true)
        rule.onNodeWithText("Действует до 31 января", substring = true).assertIsDisplayed()
        rule.onAllNodesWithText("Нажми Claim", substring = true).assertCountEquals(1)
    }

    @Test
    fun checkManyCodes() = answer("check-codes", manyCodes)

    @Test
    fun checkPictures() = showSheet("check-pictures") {
        CheckSheet(manyCodes, CheckActions(), fromPicture = true, notes = listOf("не прочиталось снимков: 1"))
    }

    @Test
    fun checkCodesAlone() = showSheet("check-codes-alone") { CheckSheet("anna.k\nJIG48GHE8\noleg\nK2M9QX41T", CheckActions(), fromPicture = true) }

    @Test
    fun checkReading() = showSheet("check-reading") { ReadingSheet(2, 3) }

    /** Обход правил удобными шагами не показываем. */
    @Test
    fun `steps of a trick stay plain text`() {
        val post = entry(9, "ai.deals", "Free ChatGPT Plus glitch:\n1. Open the site\n2. Use a fake student id", 5)
        showSheet("post-trick") { PostSheet(post, pictures, now, "Открыть в Threads", PostActions()) }
        rule.onNodeWithText("По шагам").assertDoesNotExist()
    }

    /** Обрезанный пост без слов о раздаче - просто пост, решать в нём нечего. */
    @Test
    fun `plain cut post has no verdict`() {
        showSheet("post-cut") { PostSheet(cutPost, pictures, now, "Найти в X", PostActions()) }
        rule.onNodeWithText("Проверь сам").assertDoesNotExist()
    }

    @Test
    fun cutPostDark() = showSheet("post-cut-dark", dark = true) { PostSheet(cutPost, pictures, now, "Найти в X", PostActions()) }

    @Test
    fun postWithSeveralLinks() {
        val post = entry(
            9, "Daily AI Deals",
            "Проверяйте сами: https://claude-free-pass.promo-gifts.example/referral/Qm4xT9 и https://github.com/features/copilot, ещё lovable.dev/spr…", 200, X,
        )
        showSheet("post-links") { PostSheet(post, pictures, now, "Найти в X", PostActions()) }
        rule.onNodeWithText("Осторожно").assertIsDisplayed()
        // Подделку одним нажатием не открыть, кнопка есть только у официальной ссылки.
        rule.onAllNodesWithText("Открыть ссылку").assertCountEquals(1)
        rule.onNodeWithText("Скопировать ссылку").assertExists()
        assertEquals(LightColors.surfaceVariant, plateBehind("Не Claude"))
        // Официальная ссылка рядом с подделкой тоже не зовёт нажать.
        assertEquals(LightColors.surfaceVariant, plateBehind("GitHub Copilot"))
    }

    private fun answer(name: String, text: String, dark: Boolean = false) = showSheet(name, dark) { CheckSheet(text, CheckActions()) }

    @Test
    fun checkInvite() = answer("check-invite", "Раздаю пропуска, успевайте: claude.ai/referral/Qm4xT9wLpA")

    @Test
    fun checkFakeDark() = answer("check-fake", "Free Claude Pro for a year https://claude-free.example/pass", dark = true)

    @Test
    fun checkPostLink() = answer("check-post", "https://www.threads.com/@ai.deals/post/DAbC12?xmt=AQF0")

    @Test
    fun checkNothing() = answer("check-nothing", "Good morning everyone. ".repeat(20))

    @Test
    @Config(fontScale = 1.5f)
    fun checkCodeLargeFont() = answer("check-code", "Perplexity Pro free for a month, use code SPRING-26 https://perplexity.ai/join")

    @Test
    fun settings() {
        showSheet("settings") { SettingsSheet(state.copy(blogCheck = BlogCheck(now - 31 * 60_000, 12, 0)), "0.9.0", SettingsActions()) }
        rule.onNodeWithText("Уведомлять о раздачах").assertIsOn()
        rule.onNodeWithText("Проверены сегодня в 21:12").assertIsDisplayed()
        rule.onNodeWithText("Удалить все посты").performClick()
        rule.onNodeWithText("Восстановить их не получится.").assertIsDisplayed()
    }

    @Test
    fun settingsDark() = showSheet("settings-dark", dark = true) {
        SettingsSheet(state.copy(blogs = false, linkAlerts = false, hasAccess = false, runsInBackground = false), "0.6.0", SettingsActions())
    }

    @Test
    fun settingsBlogsFailed() {
        showSheet("settings-blogs") { SettingsSheet(state.copy(blogCheck = BlogCheck(now, 12, 2)), "0.9.0", SettingsActions()) }
        rule.onNodeWithText("Не ответили 2 из 12, сегодня в 21:43").assertIsDisplayed()
    }

    @Test
    fun postFromBlog() {
        val capture = blogCapture("Lovable", "https://lovable.dev/students", now - 5 * 60_000, "Lovable Pro is free for students this month\nGet Pro and credits")
        showSheet("post-blog") { PostSheet(Entry.from(9, capture), pictures, now, "Открыть запись", PostActions()) }
        rule.onNodeWithText("Блог, сегодня в 21:38").assertIsDisplayed()
    }

    @Test
    fun setup() = show("setup", after = 2_000) { SetupScreen({}, {}) }

    @Test
    fun setupDark() = show("setup-dark", dark = true, after = 2_000) { SetupScreen({}, {}) }

    @Test
    fun `no name is wider than its line`() {
        val names = SERVICES.map { it.name } + "Страница пользователя" + "Подозрительный адрес" + "Не GitHub Copilot"
        lateinit var measurer: TextMeasurer
        show("names") {
            measurer = rememberTextMeasurer()
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.padding(horizontal = Edge, vertical = 8.dp)) {
                    names.forEach { WideWord(it, 40.dp, MaterialTheme.colorScheme.onSurface, Modifier.background(MaterialTheme.colorScheme.surfaceVariant)) }
                }
            }
        }
        val line = with(rule.density) { (384.dp - Edge * 2).roundToPx() }
        names.forEach { name ->
            val layout = mutableListOf<TextLayoutResult>()
            rule.onNodeWithText(name).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
            val word = measurer.measure(name, layout.single().layoutInput.style, softWrap = false, maxLines = 1).size.width
            assertTrue("$name: $word из $line", word <= line)
        }
    }

    @Test
    fun icon() {
        val context = rule.activity
        val sheet = Bitmap.createBitmap(1240, 460, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(143, 163, 196)) }
        val canvas = Canvas(sheet)
        fun Drawable.at(x: Int, y: Int, size: Int) = apply { setBounds(x, y, x + size, y + size) }.draw(canvas)
        val launcher = context.getDrawable(R.mipmap.ic_launcher)!!
        launcher.at(14, 14, 432)
        launcher.at(470, 40, 150)
        launcher.at(470, 240, 96)
        launcher.at(590, 240, 56)
        context.getDrawable(R.drawable.ic_notification)!!.apply {
            at(720, 40, 240)
            at(990, 40, 48)
            at(990, 110, 36)
        }
        context.getDrawable(R.drawable.ic_monochrome)!!.at(1040, 40, 190)
        sheet.saveAs("icon")
    }
}
