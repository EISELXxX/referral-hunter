package dev.referralhunter.catcher

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LinkAlertTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val shown get() = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications

    private fun entry(text: String) = Entry.from(
        1,
        Capture(
            "com.instagram.barcelona", "k", "favorite_user_post", 1, false,
            mapOf("android.title" to "ai.deals", "android.text" to text),
        ),
    )

    @Test
    fun `shows real domain and opens the link`() {
        LinkAlert.setWanted(context, true)
        LinkAlert.showIfNeeded(context, entry("Free pass https://claude.ai/r/1"))
        val alert = shown.single()
        assertEquals("Ссылка на claude.ai", alert.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("ai.deals: Free pass", alert.extras.getString(Notification.EXTRA_TEXT))
        assertEquals("https://claude.ai/r/1", shadowOf(alert.contentIntent).savedIntent.dataString)
    }

    @Test
    fun `same link gives one alert`() {
        LinkAlert.setWanted(context, true)
        repeat(2) { LinkAlert.showIfNeeded(context, entry("https://claude.ai/r/1")) }
        assertEquals(1, shown.size)
    }

    @Test
    fun `silent when turned off or there is no whole link`() {
        LinkAlert.showIfNeeded(context, entry("https://claude.ai/r/1"))
        LinkAlert.setWanted(context, true)
        LinkAlert.showIfNeeded(context, entry("soon"))
        LinkAlert.showIfNeeded(context, entry("https://claude.ai/re…"))
        assertTrue(shown.isEmpty())
    }
}
