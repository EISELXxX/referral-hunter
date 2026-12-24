package dev.referralhunter.catcher

import android.app.Notification
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class StoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val author = Author("com.twitter.android", "Daily AI Deals")

    @After
    fun forgetStore() {
        CaptureStore.instance?.close()
        CaptureStore.instance = null
    }

    /** Так база выглядит на телефоне с версией 0.4.0 и старше. */
    @Test
    fun `update keeps the records`() {
        val file = context.getDatabasePath("captures.db").apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(
                "CREATE TABLE captures (id INTEGER PRIMARY KEY AUTOINCREMENT, fingerprint TEXT NOT NULL UNIQUE, " +
                    "package TEXT NOT NULL, notification_key TEXT NOT NULL, tag TEXT, posted_at INTEGER NOT NULL, " +
                    "is_group_summary INTEGER NOT NULL, fields TEXT NOT NULL)",
            )
            db.execSQL(
                "INSERT INTO captures VALUES (7, 'f', 'com.twitter.android', 'k', NULL, 5, 0, '{\"android.text\":\"old post\"}')",
            )
            db.version = 1
        }
        CaptureStore(context).use { store ->
            assertEquals("old post", store.all().single().capture.body)
            store.savePicture(author, byteArrayOf(1))
            assertEquals(setOf(author), store.pictures().keys)
        }
    }

    @Test
    fun `keeps the newest picture of an author and clears everything`() {
        CaptureStore(context).use { store ->
            store.savePicture(author, byteArrayOf(1))
            store.savePicture(author, byteArrayOf(2))
            assertArrayEquals(byteArrayOf(2), store.pictures().values.single())
            store.clear()
            assertTrue(store.pictures().isEmpty())
        }
    }

    @Test
    fun `picture is taken from a notification, also from a known one`() {
        val service = Robolectric.setupService(CatcherService::class.java)
        service.onNotificationPosted(notification("Daily liked your reply", picture = null))
        assertTrue(CaptureStore.get(context).pictures().isEmpty())

        // То же уведомление, но теперь с картинкой: запись не повторяется, аватарка появляется.
        val wide = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        service.onNotificationPosted(notification("Daily liked your reply", wide))
        val store = CaptureStore.get(context)
        assertEquals(1, store.all().size)
        val (who, image) = store.pictures().entries.single()
        assertEquals(Author("com.twitter.android", "Daily"), who)

        val picture = BitmapFactory.decodeByteArray(image, 0, image.size)
        assertEquals(picture.width, picture.height)
        val corner = picture.getPixel(1, 1)
        assertTrue("Картинка должна занимать весь квадрат", Color.red(corner) > 200 && Color.alpha(corner) == 255)
    }

    private fun notification(title: String, picture: Bitmap?): StatusBarNotification {
        val notification = Notification.Builder(context, "c").setContentTitle(title).setContentText("thx").setLargeIcon(picture).build()
        @Suppress("DEPRECATION")
        return StatusBarNotification("com.twitter.android", "com.twitter.android", 1, null, 0, 0, 0, notification, Process.myUserHandle(), 1_000)
    }
}
