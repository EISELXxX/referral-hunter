package dev.referralhunter.catcher

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.referralhunter.catcher.ui.CatcherTheme
import dev.referralhunter.catcher.ui.FeedActions
import dev.referralhunter.catcher.ui.FeedScreen
import dev.referralhunter.catcher.ui.FeedState
import dev.referralhunter.catcher.ui.Pictures
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

const val THREADS = "com.instagram.barcelona"
const val X = "com.twitter.android"

/** Общее для проверок экранов: сохраняет снимки в app/build/screens. Авторы и посты выдуманы. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w384dp-h832dp-xhdpi")
abstract class ScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    protected val now = LocalDateTime.of(2026, 12, 24, 21, 43).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    protected fun entry(id: Long, author: String, text: String, minutesAgo: Long, app: String = THREADS, bell: Boolean = true) =
        Entry.from(
            id,
            Capture(
                app, "k$id", if (bell) "newstab|favorite_user_post" else null, now - minutesAgo * 60_000, false,
                mapOf("android.title" to author, "android.bigText" to text),
            ),
        )

    protected val invite = entry(1, "ai.deals", "Новые гостевые пропуска Claude, успевайте https://claude.ai/referral/Qm4xT9wLpA", 2)
    protected val cutPost = entry(
        3, "Daily AI Deals",
        "My weekend project works 🎉\n\nIt checks eleven AI tools every morning and tells me when a plan gets cheaper.\n\n" +
            "Two of them changed their student discount this month and nobody wrote about it 😅 " +
            "Tomorrow I will show how to build the same thing in an evening, and which free",
        31, X,
    )
    protected val entries = listOf(
        invite,
        entry(2, "ai.deals", "Replied to jane.doe: will post the link once it is live", 3),
        cutPost,
        entry(4, "ai.deals", "Liked your reply: thx so much", 46, bell = false),
        entry(5, "Cursor Deals", "Месяц Pro бесплатно для студентов https://cursor.com/students", 1500, X),
        entry(6, "free.credits", "Собрал все актуальные кредиты на сегодня. OpenRouter даёт бонус новым аккаунтам", 1602),
        entry(7, "free.credits", "Кредиты Lovable бесплатно, условия тут: lovable.dev/spring-cred…", 3000),
    )

    /** Картинки для снимков: четыре нарисованные аватарки и два значка приложений. */
    protected val pictures = BitmapFactory.decodeStream(javaClass.getResourceAsStream("/samples.png")).let { all ->
        fun part(index: Int) = Bitmap.createBitmap(all, index * 160, 0, 160, 160).asImageBitmap()
        Pictures(
            authors = mapOf(
                Author(THREADS, "ai.deals") to part(0), Author(X, "Daily AI Deals") to part(1),
                Author(X, "Cursor Deals") to part(2), Author(THREADS, "free.credits") to part(3),
            ),
            apps = mapOf(THREADS to part(4), X to part(5)),
        )
    }

    protected val state = FeedState(entries, pictures, loaded = true, linkAlerts = true, seenUntil = now - 5 * 60_000, now = now)

    /** [after] - сколько подождать перед снимком, если на экране что-то движется. */
    protected fun show(name: String, dark: Boolean = false, after: Long = 0, content: @Composable () -> Unit) {
        rule.setContent { CatcherTheme(dark) { content() } }
        // Строка состояния и полоска жестов, как на настоящем телефоне.
        val bars = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 72, 0, 0))
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 32))
            .build()
        rule.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(rule.activity.window.decorView, bars) }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(after)
        save(name)
    }

    protected fun showFeed(name: String, state: FeedState = this.state, dark: Boolean = false, actions: FeedActions = FeedActions()) =
        show(name, dark) { FeedScreen(state, actions) }

    protected fun showSheet(name: String, dark: Boolean = false, content: @Composable () -> Unit) = show(name, dark) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(top = 48.dp)) { content() }
        }
    }

    private fun draw(): Bitmap {
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        return bitmap
    }

    protected fun save(name: String) {
        draw().saveAs(name)
    }

    /** Цвет пластины под текстом: точка чуть левее первой буквы. */
    protected fun plateBehind(text: String): Color {
        val place = rule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
        return Color(draw().getPixel(place.left.toInt() - 8, place.center.y.toInt()))
    }

    protected fun Bitmap.saveAs(name: String) = File("build/screens").apply { mkdirs() }.resolve("$name.png")
        .outputStream().use { compress(Bitmap.CompressFormat.PNG, 100, it) }

    protected fun scrollTo(text: String) {
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text, substring = true))
        rule.waitForIdle()
    }
}
