package dev.referralhunter.catcher

import android.app.Notification
import android.os.Bundle
import android.service.notification.StatusBarNotification

/** Переводит уведомление Android в [Capture]. */
fun StatusBarNotification.toCapture(): Capture = Capture(
    packageName = packageName,
    key = key,
    tag = tag,
    postedAt = postTime,
    isGroupSummary = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
    fields = readTextFields(notification),
)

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
