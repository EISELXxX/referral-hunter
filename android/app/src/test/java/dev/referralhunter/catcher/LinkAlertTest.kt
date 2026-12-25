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

    private fun alert(text: String): Notification? {
        LinkAlert.setWanted(context, true)
        LinkAlert.showIfNeeded(context, entry(text))
        return shown.singleOrNull()
    }

    private val Notification.title get() = extras.getString(Notification.EXTRA_TITLE)
    private val Notification.opens get() = shadowOf(contentIntent).savedIntent

    @Test
    fun `names the service, shows the address and opens the link`() {
        val alert = alert("Free pass https://claude.ai/r/1")!!
        assertEquals("Claude: приглашение", alert.title)
        assertEquals("claude.ai/r/1\nai.deals: Free pass", alert.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString())
        assertEquals("ai.deals: Free pass", alert.extras.getString(Notification.EXTRA_TEXT))
        assertEquals("https://claude.ai/r/1", alert.opens.dataString)
    }

    @Test
    fun `official page is called a deal`() {
        assertEquals("Perplexity: акция", alert("Perplexity Pro free for students https://perplexity.ai/students")!!.title)
    }

    @Test
    fun `promo code opens the app`() {
        val alert = alert("Replit promo code: SHIP2026")!!
        assertEquals("Replit: промокод", alert.title)
        assertEquals("SHIP2026\nai.deals: Replit promo code: SHIP2026", alert.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString())
        assertEquals(MainActivity::class.java.name, alert.opens.component?.className)
    }

    @Test
    fun `one ready code opens its link, several open the app`() {
        assertEquals("https://claude.ai/referral/JIG48GHE8", alert("Claude invite code: JIG48GHE8")!!.opens.dataString)
        context.getSystemService(NotificationManager::class.java).cancelAll()
        val several = alert("Claude invite codes: JIG48GHE8, K2M9QX41T")!!
        assertEquals("Claude: промокоды", several.title)
        assertEquals(MainActivity::class.java.name, several.opens.component?.className)
        assertTrue("K2M9QX41T" in several.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString())
    }

    /** Незнакомый сайт нельзя открывать сразу: сначала нужно прочитать, что с ним не так. */
    @Test
    fun `unknown site opens the app and not the link`() {
        val alert = alert("Free ChatGPT Plus trial https://bit.ly/3xYz")!!
        assertEquals("ChatGPT: проверь ссылку", alert.title)
        assertEquals(MainActivity::class.java.name, alert.opens.component?.className)
    }

    @Test
    fun `silent about fakes, tricks, news and what is over`() {
        for (text in listOf(
            "Free Claude https://claude-free.example/r/1",
            "Buggy site gives free ChatGPT https://chatgpt.com/invite/1",
            "Claude has a new release https://claude.ai/news",
            "Expired: free Claude pass https://claude.ai/r/1",
            "Giving away Claude passes, DM me",
        )) assertEquals(text, null, alert(text))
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
