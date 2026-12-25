package dev.referralhunter.catcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.util.Log
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import kotlin.math.sqrt

/** Больше снимков за раз не читаем: каждый занимает телефон на несколько секунд. */
const val MAX_PICTURES = 10

/** Сколько точек оставляем от снимка. Длинный снимок с прокруткой иначе не поместился бы в память. */
private const val MAX_PIXELS = 16_000_000.0

/** На снимке поуже буквы слишком мелкие для распознавания. */
private const val SMALL_WIDTH = 700

/** Читает текст с одного снимка. */
fun interface TextReader : AutoCloseable {
    fun read(picture: Bitmap): String
    override fun close() = Unit
}

/** [unread] - сколько снимков прочитать не удалось. */
data class PictureText(val text: String, val unread: Int)

/** Читает снимки по порядку. Испорченный снимок не мешает остальным. [onStart] получает номер снимка. */
fun readPictures(context: Context, pictures: List<Uri>, reader: TextReader, onStart: (Int) -> Unit): PictureText {
    val texts = pictures.mapIndexedNotNull { index, uri ->
        onStart(index + 1)
        // Ловим и ошибки машинного кода, и нехватку памяти: снимок не повод закрыть приложение.
        runCatching { reader.read(prepare(load(context, uri))) }
            .onFailure { Log.w("Pictures", "Снимок ${index + 1} не прочитан", it) }
            .getOrNull()
    }
    val text = texts.map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n\n")
    return PictureText(latinCodes(text), pictures.size - texts.size)
}

private fun load(context: Context, uri: Uri): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        // Tesseract читает точки из обычной памяти, а не из памяти видеокарты.
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val (width, height) = info.size.width to info.size.height
        val scale = sqrt(MAX_PIXELS / (width.toDouble() * height))
        if (scale < 1) decoder.setTargetSize((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
    }

/** Тёмные буквы на светлом Tesseract читает лучше, а тёмная тема есть у многих. */
private fun prepare(picture: Bitmap): Bitmap {
    val zoom = if (picture.width < SMALL_WIDTH && picture.width.toLong() * picture.height * 4 <= MAX_PIXELS) 2 else 1
    val result = Bitmap.createBitmap(picture.width * zoom, picture.height * zoom, Bitmap.Config.ARGB_8888)
    val grey = ColorMatrix().apply { setSaturation(0f) }
    if (isDark(picture)) {
        val invert = floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f)
        grey.postConcat(ColorMatrix(invert))
    }
    val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(grey) }
    Canvas(result).drawBitmap(picture, null, Rect(0, 0, result.width, result.height), paint)
    picture.recycle()
    return result
}

private fun isDark(picture: Bitmap): Boolean {
    val steps = 40
    val light = (0 until steps * steps).map { point ->
        Color.luminance(picture.getPixel(point % steps * picture.width / steps, point / steps * picture.height / steps))
    }
    return light.average() < 0.2
}

private const val CYRILLIC = "АВЕКМНОРСТУХасеорух"
private const val LATIN = "ABEKMHOPCTYXaceopyx"
private val MIXED = Regex("(?<!$LETTER)[A-Za-z0-9_$CYRILLIC-]{6,24}(?!$LETTER)")

/** Русскую «К» не отличить от латинской K, и код с ней не сработает. В словах без цифр и латиницы ничего не меняем. */
fun latinCodes(text: String): String = MIXED.replace(text) { match ->
    val word = match.value
    if (word.none { it in '0'..'9' || it in 'A'..'Z' || it in 'a'..'z' }) word
    else word.map { letter -> CYRILLIC.indexOf(letter).let { if (it < 0) letter else LATIN[it] } }.joinToString("")
}

/** Распознаёт текст на самом телефоне: снимки никуда не отправляются. */
class Tesseract(context: Context) : TextReader {
    private val api = TessBaseAPI()

    init {
        val folder = File(context.filesDir, "ocr")
        LANGUAGES.forEach { unpack(context, folder, "tessdata/$it.traineddata") }
        check(api.init(folder.path, LANGUAGES.joinToString("+"), TessBaseAPI.OEM_LSTM_ONLY)) { "Tesseract не запустился" }
    }

    override fun read(picture: Bitmap): String {
        api.setImage(picture)
        return api.utF8Text.orEmpty().also { api.clear() }
    }

    override fun close() = api.recycle()

    /** Tesseract открывает только обычные файлы, поэтому данные языков один раз копируем из приложения. */
    private fun unpack(context: Context, folder: File, name: String) {
        val file = File(folder, name)
        if (file.exists()) return
        file.parentFile!!.mkdirs()
        // Недокопированный файл не должен получить настоящее имя.
        val part = File(folder, "$name.part")
        context.assets.open(name).use { from -> part.outputStream().use { from.copyTo(it) } }
        check(part.renameTo(file)) { "Не удалось сохранить $name" }
    }

    private companion object {
        val LANGUAGES = listOf("eng", "rus")
    }
}
