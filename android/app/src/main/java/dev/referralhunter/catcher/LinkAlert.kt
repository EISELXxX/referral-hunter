package dev.referralhunter.catcher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri

/** Уведомление о раздаче. Нажатие сразу открывает официальную ссылку, а всё остальное - приложение. */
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
        val verdict = entry.verdict ?: return
        val find = findIn(entry)
        val title: String
        val target: String
        val open: Intent
        if (find != null) {
            title = "${find.title}: ${verdict.title.lowercase()}"
            // Из нескольких кодов сработать может любой, поэтому показываем все.
            val several = verdict.bestLink == null && find.codes.size > 1
            target = find.link?.address?.takeUnless { several } ?: find.codes.take(5).joinToString().ifEmpty { return }
            open = find.link?.takeUnless { several }?.let { Intent(Intent.ACTION_VIEW, Uri.parse(it.url)) } ?: openApp(context)
        } else {
            // Незнакомый сайт сразу не открываем: в приложении сначала видно, что с ним не так.
            val link = verdict.links.firstOrNull { it.complete } ?: return
            if (verdict.priority != Priority.CHECK || verdict.note != null) return
            title = "${verdict.services.firstOrNull() ?: link.host}: проверь ссылку"
            target = link.address
            open = openApp(context)
        }
        if (isOn(context)) show(context, title, target, open, entry)
    }

    /** Как с главного экрана: уже открытое приложение не запустится второй раз. */
    private fun openApp(context: Context) =
        Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

    private fun show(context: Context, title: String, target: String, open: Intent, entry: Entry) {
        manager(context).createNotificationChannel(
            NotificationChannel(CHANNEL, "Раздачи", NotificationManager.IMPORTANCE_HIGH),
        )
        // Одинаковая находка заменяет старое уведомление, а не добавляет новое.
        val id = target.hashCode()
        val tap = PendingIntent.getActivity(
            context, id, open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val post = listOf(entry.author.name, entry.preview).filter { it.isNotBlank() }.joinToString(": ")
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(context.getColor(R.color.orange))
            .setContentTitle(title)
            .setContentText(post)
            // Адрес целиком: видно, куда ведёт ссылка, ещё до нажатия.
            .setStyle(Notification.BigTextStyle().bigText("$target\n$post"))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        manager(context).notify(id, notification)
    }
}
