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
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.referralhunter.catcher.ui.Edge
import dev.referralhunter.catcher.ui.LightColors
import dev.referralhunter.catcher.ui.PostActions
import dev.referralhunter.catcher.ui.PostSheet
import dev.referralhunter.catcher.ui.SettingsActions
import dev.referralhunter.catcher.ui.SettingsSheet
import dev.referralhunter.catcher.ui.SetupScreen
import dev.referralhunter.catcher.ui.WideWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
        rule.onNodeWithContentDescription("Скопировать ссылку").performClick()
        assertEquals("https://claude.ai/referral/Qm4xT9wLpA", copied?.url)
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
        rule.onAllNodesWithText("Открыть ссылку").onFirst().assertExists()
        assertEquals(LightColors.surfaceVariant, plateBehind("Незнакомый сайт"))
        assertNotEquals(LightColors.surfaceVariant, plateBehind("GitHub Copilot"))
    }

    @Test
    fun settings() {
        showSheet("settings") { SettingsSheet(state, "0.5.0", SettingsActions()) }
        rule.onNodeWithText("Уведомлять о новых ссылках").assertIsOn()
        rule.onNodeWithText("Удалить все посты").performClick()
        rule.onNodeWithText("Восстановить их не получится.").assertIsDisplayed()
    }

    @Test
    fun settingsDark() = showSheet("settings-dark", dark = true) {
        SettingsSheet(state.copy(linkAlerts = false, hasAccess = false, runsInBackground = false), "0.5.0", SettingsActions())
    }

    @Test
    fun setup() = show("setup", after = 2_000) { SetupScreen({}, {}) }

    @Test
    fun setupDark() = show("setup-dark", dark = true, after = 2_000) { SetupScreen({}, {}) }

    @Test
    fun `no name is wider than its line`() {
        val names = SERVICES.map { it.name } + "Страница пользователя"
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
