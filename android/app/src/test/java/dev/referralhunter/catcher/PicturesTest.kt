package dev.referralhunter.catcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Сам Tesseract собран для телефона и на ПК не запускается, поэтому здесь его заменяет подделка. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class PicturesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun picture(name: String, width: Int = 1080, height: Int = 200, color: Int = Color.WHITE): Uri {
        val file = File(context.cacheDir, "$name.png")
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(file)
    }

    @Test
    fun `pictures are read in order and a broken one does not stop the rest`() {
        val broken = Uri.fromFile(File(context.cacheDir, "broken.png").apply { writeText("not a picture") })
        val seen = mutableListOf<Int>()
        var number = 0
        val read = readPictures(context, listOf(picture("a"), broken, picture("b")), { "text ${++number}" }) { seen += it }
        assertEquals(PictureText("text 1\n\ntext 2", unread = 1), read)
        assertEquals(listOf(1, 2, 3), seen)
    }

    @Test
    fun `reader that fails does not crash the app`() {
        val read = readPictures(context, listOf(picture("a")), { throw UnsatisfiedLinkError("no library") }) {}
        assertEquals(PictureText("", unread = 1), read)
    }

    @Test
    fun `dark picture becomes light and a small one grows`() {
        val sizes = mutableListOf<Pair<Int, Int>>()
        readPictures(context, listOf(picture("dark", color = Color.rgb(16, 16, 16)), picture("small", width = 500)), {
            assertTrue(Color.red(it.getPixel(5, 5)) > 200)
            sizes += it.width to it.height
            ""
        }) {}
        assertEquals(listOf(1080 to 200, 1000 to 400), sizes)
    }

    @Test
    fun `huge picture fits the memory`() {
        readPictures(context, listOf(picture("long", height = 20_000)), {
            assertTrue("${it.width}x${it.height}", it.width * it.height <= 16_000_000)
            ""
        }) {}
    }

    @Test
    fun `russian letters inside a code become latin`() {
        assertEquals("K2M9QX41T", latinCodes("К2М9QХ41Т"))
        assertEquals("Вот код: PACE2026.", latinCodes("Вот код: РАСЕ2026."))
        for (text in listOf("Держите гостевые коды", "корова", "СССР", "iPhone и Android")) assertEquals(text, latinCodes(text))
    }

    @Test
    fun `answer about a picture asks to compare the code`() {
        val answer = answerTo("Claude invite codes:\nJIG48GHE8", fromPicture = true)
        assertEquals(PICTURE_NOTE, answer.reasons.first())
        assertEquals(listOf("JIG48GHE8"), answer.verdict?.codes)
        assertTrue(PICTURE_NOTE !in answerTo("Good morning", fromPicture = true).reasons)
        assertTrue(PICTURE_NOTE !in answerTo("Claude invite codes:\nJIG48GHE8").reasons)
    }

    /** На снимке комментариев самого поста нет, поэтому сервис там не назван. */
    @Test
    fun `codes without a service can still be copied`() {
        val answer = answerTo("anna.k\nJIG48GHE8\noleg\nK2M9QX41T", fromPicture = true)
        assertEquals("Промокоды", answer.title)
        assertEquals(listOf("JIG48GHE8", "K2M9QX41T"), answer.verdict?.codes)
        assertTrue(answer.verdict!!.codeLinks.isEmpty())
        assertTrue("непонятно, от какого сервиса" in answer.reasons)
        assertNull(answerTo("RTX4090\nGood morning").verdict)
    }
}
