package dev.referralhunter.catcher

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.service.notification.StatusBarNotification
import java.io.ByteArrayOutputStream

/** Переводит уведомление Android в [Capture]. */
fun StatusBarNotification.toCapture(): Capture = Capture(
    packageName = packageName,
    key = key,
    tag = tag,
    postedAt = postTime,
    isGroupSummary = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
    fields = readTextFields(notification),
)

/** Аватарка автора: Threads и X кладут её в уведомление большой картинкой. */
fun StatusBarNotification.readPicture(context: Context): ByteArray? = runCatching {
    notification.getLargeIcon()?.loadDrawable(context)?.toSquare(PICTURE_SIZE)?.let { picture ->
        ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.WEBP_LOSSY, 90, it) }.toByteArray()
    }
}.getOrNull()

private const val PICTURE_SIZE = 144

/** Вписывает картинку в квадрат, лишнее обрезает по краям. */
fun Drawable.toSquare(size: Int): Bitmap {
    val width = intrinsicWidth.takeIf { it > 0 } ?: size
    val height = intrinsicHeight.takeIf { it > 0 } ?: size
    val scale = size / minOf(width, height).toFloat()
    val left = ((size - width * scale) / 2).toInt()
    val top = ((size - height * scale) / 2).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    setBounds(left, top, size - left, size - top)
    draw(Canvas(bitmap))
    return bitmap
}

private fun readTextFields(notification: Notification): Map<String, String> {
    val result = sortedMapOf<String, String>()
    val extras = notification.extras ?: Bundle.EMPTY

    for (name in extras.keySet()) {
        // Чужое поле может не прочитаться. Из-за него нельзя терять остальные.
        val text = runCatching {
            @Suppress("DEPRECATION")
            asText(extras.get(name))
        }.getOrNull()
        if (!text.isNullOrBlank()) result[name] = text
    }

    runCatching {
        Notification.MessagingStyle.Message
            .getMessagesFromBundleArray(
                @Suppress("DEPRECATION") extras.getParcelableArray(Notification.EXTRA_MESSAGES),
            )
            .mapNotNull { it.text?.toString() }
            .joinToString("\n")
    }.getOrNull()?.takeIf { it.isNotBlank() }?.let { result[Capture.MESSAGES_FIELD] = it }

    notification.tickerText?.toString()?.takeIf { it.isNotBlank() }?.let { result["ticker"] = it }
    notification.channelId?.let { result["channelId"] = it }
    notification.shortcutId?.let { result["shortcutId"] = it }
    return result
}

private fun asText(value: Any?): String? = when (value) {
    is CharSequence -> value.toString()
    is Array<*> -> value.filterIsInstance<CharSequence>().joinToString("\n")
    else -> null
}
