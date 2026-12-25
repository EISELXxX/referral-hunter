package dev.referralhunter.catcher

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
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
import org.junit.Assert.assertEquals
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
            waitFor("Уведомлять о раздачах")
            rule.onNodeWithText("Уведомлять о раздачах").assertIsOff().performClick()
            rule.onNodeWithText("Уведомлять о раздачах").assertIsOn()
            saveSheet("sheet-settings")

            rule.onNodeWithText("Удалить все посты").performClick()
            waitFor("Удалить все посты?")
            rule.onNodeWithText("Удалить").performClick()
            waitFor("Постов пока нет")
        }
    }

    private fun check(intent: Intent) = ActivityScenario.launch<CheckActivity>(intent.setClass(context, CheckActivity::class.java).setType("text/plain"))

    @Test
    fun `text shared from another app gets a verdict`() {
        check(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "Free Claude pass https://claude.ai/referral/A1b2")).use {
            waitFor("Приглашение")
            rule.onNodeWithText("Claude").assertIsDisplayed()
            rule.onNodeWithText("Открыть ссылку").performClick()
            assertEquals("https://claude.ai/referral/A1b2", shadowOf(context as Application).nextStartedActivity.dataString)
        }
    }

    @Test
    fun `selected text gets a verdict too`() {
        check(Intent(Intent.ACTION_PROCESS_TEXT).putExtra(Intent.EXTRA_PROCESS_TEXT, "Free Claude https://claude-free.example/x")).use {
            waitFor("Осторожно")
            rule.onNodeWithText("Не Claude").assertIsDisplayed()
            rule.onNodeWithText("Открыть ссылку").assertDoesNotExist()
        }
    }

    @Test
    fun `sharing without a text does not break anything`() {
        check(Intent(Intent.ACTION_SEND)).use { waitFor("Раздачи не видно") }
    }

    private fun share(action: String, reader: TextReader, vararg names: String): Intent {
        CheckActivity.openReader = { reader }
        val pictures = names.map { name ->
            val file = File(context.cacheDir, name)
            Bitmap.createBitmap(1080, 100, Bitmap.Config.ARGB_8888).run { file.outputStream().use { compress(Bitmap.CompressFormat.PNG, 100, it) } }
            Uri.fromFile(file)
        }
        val intent = Intent(action).setClass(context, CheckActivity::class.java).setType("image/png")
        return if (pictures.size == 1) intent.putExtra(Intent.EXTRA_STREAM, pictures[0]) else intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(pictures))
    }

    @Test
    fun `codes are collected from several screenshots`() {
        val texts = ArrayDeque(listOf("Держите гостевые коды Claude", "anna.k\nJIG48GHE8", "oleg\nK2M9QX41T"))
        ActivityScenario.launch<CheckActivity>(share(Intent.ACTION_SEND_MULTIPLE, { texts.removeFirst() }, "1.png", "2.png", "3.png")).use {
            waitFor("Промокоды")
            rule.onNodeWithText("JIG48GHE8").assertExists()
            rule.onNodeWithText("K2M9QX41T").performClick()
            assertEquals("https://claude.ai/referral/K2M9QX41T", shadowOf(context as Application).nextStartedActivity.dataString)
        }
    }

    @Test
    fun `screenshot that cannot be read is explained`() {
        ActivityScenario.launch<CheckActivity>(share(Intent.ACTION_SEND, { error("no text") }, "1.png")).use { waitFor("Снимок не прочитался") }
    }

    @Test
    fun `other apps can share screenshots`() {
        for (action in listOf(Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE)) {
            val found = context.packageManager.queryIntentActivities(Intent(action).setType("image/jpeg").setPackage(context.packageName), 0)
            assertEquals(action, listOf(CheckActivity::class.java.name), found.map { it.activityInfo.name })
        }
    }

    @Test
    fun `other apps see the check in their menus`() {
        for (action in listOf(Intent.ACTION_SEND, Intent.ACTION_PROCESS_TEXT)) {
            val found = context.packageManager.queryIntentActivities(Intent(action).setType("text/plain").setPackage(context.packageName), 0)
            assertEquals(action, listOf(CheckActivity::class.java.name), found.map { it.activityInfo.name })
            assertEquals("Проверить раздачу", found.single().loadLabel(context.packageManager))
        }
    }

    /** Обещание из README: интернет нужен только блогам, больше разрешений нет. Куда приложение ходит, проверяет BlogsTest. */
    @Test
    fun `asks for nothing more than it needs`() {
        val permissions = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertEquals(
            setOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.INTERNET, Manifest.permission.ACCESS_NETWORK_STATE),
            permissions.filterNot { it.startsWith(context.packageName) }.toSet(),
        )
    }
}
