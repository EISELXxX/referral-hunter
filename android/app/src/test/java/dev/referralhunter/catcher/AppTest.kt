package dev.referralhunter.catcher

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Запускает приложение целиком: экран, база и действия вместе. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w384dp-h832dp-xhdpi")
class AppTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun waitFor(text: String) = rule.waitUntil(5_000) {
        rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun `asks for access on first start`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.onNodeWithText("Разрешить читать уведомления").assertIsDisplayed()
        }
    }

    @Test
    fun `shows saved entry, deletes it and brings it back`() {
        shadowOf(context.getSystemService(NotificationManager::class.java))
            .setNotificationListenerAccessGranted(ComponentName(context, CatcherService::class.java), true)
        CaptureStore.get(context).add(
            Capture(
                "com.instagram.barcelona", "k", "favorite_user_post", System.currentTimeMillis(), false,
                mapOf("android.title" to "ai.deals", "android.text" to "Replied to bob: soon"),
            ),
        )
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("soon")
            rule.onNodeWithText("soon").performClick()
            waitFor("Удалить запись")
            rule.onNodeWithText("Открыть профиль автора").assertExists()
            rule.onNodeWithText("Удалить запись").performClick()
            waitFor("Пока ничего не поймано")
            waitFor("Вернуть")
            rule.onNodeWithText("Вернуть").performClick()
            waitFor("soon")
        }
    }
}
