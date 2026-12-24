package dev.referralhunter.catcher

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import dev.referralhunter.catcher.ui.CatchActions
import dev.referralhunter.catcher.ui.CatchScreen
import dev.referralhunter.catcher.ui.CatchState
import dev.referralhunter.catcher.ui.CatcherTheme
import dev.referralhunter.catcher.ui.DetailActions
import dev.referralhunter.catcher.ui.EntryDetails
import dev.referralhunter.catcher.ui.SetupScreen
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Проверяет экраны и сохраняет их снимки в app/build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w384dp-h832dp-xhdpi")
class ScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val now = System.currentTimeMillis()

    private fun entry(id: Long, author: String, text: String, minutesAgo: Long, bell: Boolean = true, x: Boolean = false) =
        Entry.from(
            id,
            Capture(
                if (x) "com.twitter.android" else "com.instagram.barcelona", "k$id",
                if (bell) "newstab|favorite_user_post" else null, now - minutesAgo * 60_000, false,
                mapOf("android.title" to author, "android.bigText" to text),
            ),
        )

    private val entries = listOf(
        entry(1, "ai.deals", "Новые гостевые пропуска Claude, успевайте https://claude.ai/referral/Qm4xT9wLpA", 1),
        entry(2, "ai.deals", "Replied to jane.doe: will post the link once it is live", 3),
        entry(3, "ai.deals", "Liked your reply: thx so much", 8, bell = false),
        entry(4, "Cursor Deals", "Месяц Pro бесплатно для студентов, подробности тут: cursor.com/stud…", 1500, x = true),
        entry(5, "free.credits", "Собрал все актуальные кредиты на сегодня. OpenRouter даёт бонус новым аккаунтам, у Replit закончилась акция, Lovable обещают вернуть на следующей неделе. Подробный разбор с условиями и сроками выложу вечером, не пропустите", 1600),
    )
    private val state = CatchState(entries, loaded = true, connected = true, linkAlerts = true, seenUntil = now - 5 * 60_000)

    private fun show(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        rule.setContent { CatcherTheme(dark) { Surface(Modifier.fillMaxSize()) { content() } } }
        save(name)
    }

    private fun save(name: String) {
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        File("build/screens").apply { mkdirs() }.resolve("$name.png").outputStream()
            .use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun list() {
        var opened: Link? = null
        show("list-light") { CatchScreen(state, CatchActions(openLink = { _, link -> opened = link })) }
        rule.onNodeWithText("Открыть").performClick()
        assertEquals("https://claude.ai/referral/Qm4xT9wLpA", opened?.url)

        rule.onNodeWithText("К посту").performClick()
        assertEquals(false, opened?.complete)

        rule.onNodeWithText("Ответы 1").performClick()
        rule.onNodeWithText("will post the link once it is live").assertIsDisplayed()
        rule.onNodeWithText("Открыть").assertDoesNotExist()
        save("list-replies")
    }

    @Test
    fun search() {
        show("list") { CatchScreen(state, CatchActions()) }
        rule.onNodeWithContentDescription("Найти").performClick()
        rule.onNodeWithContentDescription("Поиск").performTextInput("replit")
        rule.onNodeWithText("free.credits").assertIsDisplayed()
        rule.onNodeWithText("ai.deals").assertDoesNotExist()
        save("search")
    }

    @Test
    fun listDark() = show("list-dark", dark = true) { CatchScreen(state.copy(batteryUnrestricted = false), CatchActions()) }

    @Test
    @Config(fontScale = 1.5f)
    fun listLargeFont() = show("list-large-font") { CatchScreen(state, CatchActions()) }

    @Test
    fun empty() = show("empty") { CatchScreen(CatchState(loaded = true, connected = true), CatchActions()) }

    @Test
    fun cutPost() {
        var wanted = false
        val post = "I was planning to write about cheap domains and a work mailbox today, ".repeat(4).take(277) + "x"
        val cut = state.copy(entries = listOf(entry(9, "Daily AI Deals", post, 2, x = true)), linkAlerts = false)
        show("cut-post") { CatchScreen(cut, CatchActions(setLinkAlerts = { wanted = it })) }
        rule.onNodeWithText("Текст пришёл не целиком").assertIsDisplayed()
        rule.onNodeWithText("Сообщать, когда поймана ссылка").performClick()
        assertEquals(true, wanted)
    }

    @Test
    fun setup() = show("setup") { SetupScreen({}, {}) }

    @Test
    fun details() = show("details") { EntryDetails(entries[0], "Открыть в Threads", DetailActions()) }

    @Test
    fun detailsTruncatedDark() = show("details-cut-dark", dark = true) { EntryDetails(entries[3], "Открыть X", DetailActions()) }
}
