package dev.referralhunter.catcher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri

/** Уведомление о новой ссылке. Нажатие сразу открывает её. */
object LinkAlert {
    private const val CHANNEL = "links"
    private const val WANTED = "linkAlerts"

    private fun prefs(context: Context) = context.getSharedPreferences("alerts", Context.MODE_PRIVATE)
    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

    fun setWanted(context: Context, on: Boolean) = prefs(context).edit().putBoolean(WANTED, on).apply()

    /** Включено в приложении и разрешено в Android. */
    fun isOn(context: Context): Boolean =
        prefs(context).getBoolean(WANTED, false) && manager(context).areNotificationsEnabled()

    fun showIfNeeded(context: Context, entry: Entry) {
        val link = entry.links.firstOrNull { it.complete && it.service != null }
            ?: entry.links.firstOrNull { it.complete }
            ?: return
        if (!isOn(context)) return

        manager(context).createNotificationChannel(
            NotificationChannel(CHANNEL, "Новые ссылки", NotificationManager.IMPORTANCE_HIGH),
        )
        val open = PendingIntent.getActivity(
            context,
            link.url.hashCode(),
            Intent(Intent.ACTION_VIEW, Uri.parse(link.url)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val post = listOf(entry.author.name, entry.preview).filter { it.isNotBlank() }.joinToString(": ")
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(context.getColor(R.color.orange))
            .setContentTitle("${link.service ?: link.host}: новая ссылка")
            .setContentText(post)
            // Адрес целиком: видно, куда ведёт ссылка, ещё до нажатия.
            .setStyle(Notification.BigTextStyle().bigText("${link.address}\n$post"))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        // Одинаковая ссылка заменяет старое уведомление, а не добавляет новое.
        manager(context).notify(link.url.hashCode(), notification)
    }
}
