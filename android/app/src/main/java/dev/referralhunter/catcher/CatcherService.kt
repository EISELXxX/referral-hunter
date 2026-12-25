package dev.referralhunter.catcher

import android.app.PendingIntent
import android.content.ComponentName
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

/** Android вызывает эту службу при каждом уведомлении. */
class CatcherService : NotificationListenerService() {

    override fun onListenerConnected() {
        isConnected = true
        // Служба запускается и после перезагрузки телефона, а расписание её не переживает.
        BlogJob.schedule(this)
        // Подбираем то, что пришло, пока служба не работала. Повторы отсеет база.
        runCatching { activeNotifications.orEmpty().forEach(::save) }
            .onFailure { Log.w(TAG, "Не удалось прочитать текущие уведомления", it) }
        onChange?.invoke()
    }

    override fun onListenerDisconnected() {
        isConnected = false
        onChange?.invoke()
        requestRebind(ComponentName(this, CatcherService::class.java))
    }

    override fun onDestroy() {
        isConnected = false
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!save(sbn)) return
        onChange?.invoke()
        runCatching { LinkAlert.showIfNeeded(this, Entry.from(0, sbn.toCapture())) }
            .onFailure { Log.w(TAG, "Не удалось сообщить о ссылке", it) }
    }

    private fun save(sbn: StatusBarNotification): Boolean {
        if (sbn.packageName !in WATCHED_APPS) return false
        sbn.notification.contentIntent?.let { remember(sbn.key, sbn.postTime, it) }
        // Сбой на одном уведомлении не должен останавливать службу.
        // Текст в журнал не пишем: он личный.
        return runCatching {
            val capture = sbn.toCapture()
            if (capture.isBlank) return false
            val store = CaptureStore.get(this)
            // Аватарку сохраняем и для уже известной записи: раньше приложение их не собирало.
            sbn.readPicture(this)?.let { store.savePicture(Entry.from(0, capture).author, it) }
            store.add(capture)
        }
            .onFailure { Log.e(TAG, "Не удалось сохранить уведомление", it) }
            .getOrDefault(false)
    }

    companion object {
        private const val TAG = "ReferralCatcher"

        /** Служба и экран работают в одном главном потоке. */
        var isConnected = false
            private set
        var onChange: (() -> Unit)? = null

        /**
         * Переходы к исходным постам. Android не даёт сохранить их на диск,
         * поэтому они живут, пока работает приложение.
         */
        private const val MAX_INTENTS = 200
        private val openIntents = LinkedHashMap<Pair<String, Long>, PendingIntent>()

        private fun remember(key: String, postedAt: Long, intent: PendingIntent) {
            openIntents[key to postedAt] = intent
            if (openIntents.size > MAX_INTENTS) openIntents.remove(openIntents.keys.first())
        }

        fun openIntentFor(capture: Capture): PendingIntent? =
            openIntents[capture.key to capture.postedAt]
    }
}
