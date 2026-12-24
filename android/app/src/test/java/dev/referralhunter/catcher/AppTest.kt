package dev.referralhunter.catcher

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import dev.referralhunter.catcher.ui.Notice
import dev.referralhunter.catcher.ui.glued
import java.io.File
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** Запускает приложение целиком: экран, база и действия вместе. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w384dp-h832dp-xhdpi")
class AppTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val notifications = context.getSystemService(NotificationManager::class.java)

    private fun grantAccess() = shadowOf(notifications)
        .setNotificationListenerAccessGranted(ComponentName(context, CatcherService::class.java), true)

    private fun savePost(text: String) = CaptureStore.get(context).add(
        Capture(
            "com.instagram.barcelona", "k", "favorite_user_post", System.currentTimeMillis(), false,
            mapOf("android.title" to "ai.deals", "android.text" to text),
        ),
    )

    private fun waitFor(text: String) = rule.waitUntil(5_000) {
        rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    /** Нижняя панель живёт в отдельном окне, поэтому на обычный снимок экрана не попадает. */
    private fun saveSheet(name: String) {
        rule.waitForIdle()
        val view = ShadowDialog.getLatestDialog().window!!.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/screens").apply { mkdirs() }.resolve("$name.png").outputStream()
            .use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @After
    fun forgetStore() {
        CaptureStore.instance?.close()
        CaptureStore.instance = null
    }

    @Test
    fun `asks for access on first start`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("Нужен доступ к уведомлениям".glued())
            rule.onNodeWithText("Открыть настройки").assertIsDisplayed()
        }
    }

    @Test
    fun `saved posts stay visible without access`() {
        savePost("Replied to bob: soon")
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("soon")
            rule.onNodeWithText(Notice.NO_ACCESS.text.glued()).assertIsDisplayed()
        }
    }

    @Test
    fun `shows saved post, deletes it and brings it back`() {
        grantAccess()
        savePost("Replied to bob: soon")
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("soon")
            rule.onNodeWithText("soon").performClick()
            waitFor("Удалить")
            rule.onNodeWithText("Открыть профиль").assertExists()
            saveSheet("sheet-post")
            rule.onNodeWithText("Удалить").performClick()
            waitFor("Постов пока нет")
            waitFor("Отменить")
            rule.onNodeWithText("Отменить").performClick()
            waitFor("soon")
        }
    }

    @Test
    fun `settings turn alerts on and clear the feed`() {
        grantAccess()
        shadowOf(notifications).setNotificationsEnabled(true)
        savePost("New post")
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor(Notice.ALERTS.text.glued())
            rule.onNodeWithText("Не надо").performClick()
            rule.onNodeWithContentDescription("Настройки").performClick()
            waitFor("Уведомлять о новых ссылках")
            rule.onNodeWithText("Уведомлять о новых ссылках").assertIsOff().performClick()
            rule.onNodeWithText("Уведомлять о новых ссылках").assertIsOn()
            saveSheet("sheet-settings")

            rule.onNodeWithText("Удалить все посты").performClick()
            waitFor("Удалить все посты?")
            rule.onNodeWithText("Удалить").performClick()
            waitFor("Постов пока нет")
        }
    }
}
