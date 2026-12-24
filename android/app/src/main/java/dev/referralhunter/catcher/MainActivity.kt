package dev.referralhunter.catcher

import android.Manifest
import android.app.ActivityOptions
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dev.referralhunter.catcher.ui.CatcherTheme
import dev.referralhunter.catcher.ui.FeedActions
import dev.referralhunter.catcher.ui.FeedScreen
import dev.referralhunter.catcher.ui.FeedState
import dev.referralhunter.catcher.ui.Notice
import dev.referralhunter.catcher.ui.Pictures
import dev.referralhunter.catcher.ui.PostActions
import dev.referralhunter.catcher.ui.PostSheet
import dev.referralhunter.catcher.ui.SettingsActions
import dev.referralhunter.catcher.ui.SettingsSheet
import dev.referralhunter.catcher.ui.SetupScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val store by lazy { CaptureStore.get(this) }
    private val listener by lazy { ComponentName(this, CatcherService::class.java) }
    private val prefs by lazy { getSharedPreferences("ui", MODE_PRIVATE) }
    private val snackbar = SnackbarHostState()

    private var state by mutableStateOf(FeedState())
    private var selected by mutableStateOf<Entry?>(null)
    private var settingsOpen by mutableStateOf(false)
    private var loading: Job? = null

    private val feedActions = FeedActions(
        open = { selected = it },
        openLink = ::openLink,
        openSource = ::openSource,
        openApp = ::openApp,
        openSettings = { settingsOpen = true },
        accept = ::accept,
        dismiss = ::markAnswered,
    )

    private val exportFile = registerForActivityResult(CreateDocument("application/octet-stream")) { target ->
        if (target != null) export(target)
    }

    private val askToNotify = registerForActivityResult(RequestPermission()) { granted ->
        if (granted) refresh() else sayNotificationsBlocked()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { CatcherTheme { Content() } }
        lifecycleScope.launch {
            // Пока экран открыт, возраст ссылок обновляется сам.
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    state = state.copy(now = System.currentTimeMillis())
                    delay(30_000)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        state = state.copy(seenUntil = prefs.getLong(SEEN_UNTIL, Long.MAX_VALUE))
    }

    override fun onResume() {
        super.onResume()
        CatcherService.onChange = ::refresh
        refresh()
        if (state.hasAccess && !CatcherService.isConnected) {
            NotificationListenerService.requestRebind(listener)
        }
    }

    override fun onPause() {
        CatcherService.onChange = null
        super.onPause()
    }

    override fun onStop() {
        prefs.edit().putLong(SEEN_UNTIL, System.currentTimeMillis()).apply()
        super.onStop()
    }

    @Composable
    private fun Content() {
        // Если посты уже есть, их видно и без доступа, а о доступе напомнит подсказка.
        if (state.loaded && !state.hasAccess && state.entries.isEmpty()) {
            SetupScreen(onGrant = ::openAccessSettings, onAppInfo = ::openAppInfo)
            return
        }
        FeedScreen(state, feedActions, snackbar)
        selected?.let { entry ->
            Sheet(onClosed = { selected = null }) { close ->
                PostSheet(
                    entry, state.pictures, state.now, sourceLabel(entry),
                    PostActions(
                        openLink = { openLink(entry, it) },
                        copyLink = { copy(it.url, close) },
                        openSource = { openSource(entry) },
                        copyText = { copy(entry.text, close) },
                        delete = { close(); delete(entry) },
                    ),
                )
            }
        }
        if (settingsOpen) {
            Sheet(onClosed = { settingsOpen = false }) { close ->
                SettingsSheet(
                    state,
                    version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty(),
                    SettingsActions(
                        setLinkAlerts = ::setLinkAlerts,
                        openAccess = ::openAccessSettings,
                        openAppInfo = ::openAppInfo,
                        export = { close(); exportFile.launch("notifications.jsonl") },
                        clear = { close(); change { store.clear() } },
                    ),
                )
            }
        }
    }

    /** Нижняя панель. [content] получает функцию, которая плавно её закрывает. */
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun Sheet(onClosed: () -> Unit, content: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val scope = rememberCoroutineScope()
        ModalBottomSheet(onDismissRequest = onClosed, sheetState = sheet) {
            content { scope.launch { sheet.hide() }.invokeOnCompletion { onClosed() } }
        }
    }

    // Данные

    private fun refresh() {
        state = state.copy(
            hasAccess = getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(listener),
            connected = CatcherService.isConnected,
            linkAlerts = LinkAlert.isOn(this),
            runsInBackground = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName),
            answered = Notice.entries.filter { prefs.getBoolean(it.name, false) }.toSet(),
        )
        loading?.cancel()
        loading = lifecycleScope.launch {
            val (entries, pictures) = withContext(Dispatchers.IO) { loadEntries() to loadPictures() }
            state = state.copy(entries = entries, pictures = pictures, loaded = true, now = System.currentTimeMillis())
        }
    }

    private fun loadEntries(): List<Entry> =
        store.all().filterNot { it.capture.isBlank }.map { Entry.from(it.id, it.capture) }

    private fun loadPictures() = Pictures(
        authors = store.pictures().mapNotNull { (author, image) ->
            BitmapFactory.decodeByteArray(image, 0, image.size)?.let { author to it.asImageBitmap() }
        }.toMap(),
        apps = WATCHED_APPS.keys.mapNotNull { name ->
            runCatching { name to packageManager.getApplicationIcon(name).toSquare(APP_ICON_SIZE).asImageBitmap() }.getOrNull()
        }.toMap(),
    )

    private fun change(action: () -> Unit) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { action() }
            refresh()
        }
    }

    private fun delete(entry: Entry) {
        change { store.delete(entry.id) }
        say("Удалено", "Отменить") { change { store.add(entry.capture) } }
    }

    private fun export(target: Uri) {
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val captures = store.all()
                    val output = checkNotNull(contentResolver.openOutputStream(target, "wt"))
                    output.bufferedWriter().use { writer ->
                        captures.forEach { writer.appendLine(it.capture.toJson().toString()) }
                    }
                    captures.size
                }.getOrNull()
            }
            say(
                if (saved == null) "Не удалось сохранить файл"
                else plural(saved, "Сохранён $saved пост", "Сохранено $saved поста", "Сохранено $saved постов"),
            )
        }
    }

    // Подсказки и настройки

    private fun accept(notice: Notice) = when (notice) {
        Notice.NO_ACCESS, Notice.DISCONNECTED -> openAccessSettings()
        Notice.ALERTS -> setLinkAlerts(true)
        Notice.BACKGROUND -> openAppInfo()
    }

    private fun markAnswered(notice: Notice) {
        prefs.edit().putBoolean(notice.name, true).apply()
        refresh()
    }

    private fun setLinkAlerts(on: Boolean) {
        LinkAlert.setWanted(this, on)
        markAnswered(Notice.ALERTS)
        if (!on || LinkAlert.isOn(this)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            askToNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            sayNotificationsBlocked()
        }
    }

    private fun sayNotificationsBlocked() {
        settingsOpen = false
        say("Уведомления запрещены в настройках Android", "Настройки") {
            launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }
    }

    private fun openAccessSettings() {
        // Сразу страница этого приложения. Если её нет, общий список.
        val page = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, listener.flattenToString())
        runCatching { startActivity(page) }
            .onFailure { launch(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
    }

    private fun openAppInfo() = launch(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
    )

    // Переходы наружу

    private fun openLink(entry: Entry, link: Link) {
        if (link.complete) launch(Intent(Intent.ACTION_VIEW, Uri.parse(link.url))) else openSource(entry)
    }

    private fun sourceLabel(entry: Entry): String = when {
        CatcherService.openIntentFor(entry.capture) != null -> "Открыть в ${entry.capture.appName}"
        profileOf(entry) != null -> "Открыть профиль"
        searchInX(entry) != null -> "Найти в X"
        else -> "Открыть ${entry.capture.appName}"
    }

    private fun openSource(entry: Entry) {
        val original = CatcherService.openIntentFor(entry.capture)
        if (original != null && send(original)) return
        val page = profileOf(entry) ?: searchInX(entry)
        if (page != null) launch(Intent(Intent.ACTION_VIEW, page)) else openApp(entry.capture.packageName)
    }

    private fun openApp(packageName: String) {
        val intent = packageManager.getLaunchIntentForPackage(packageName)
        if (intent != null) launch(intent) else say("${WATCHED_APPS[packageName]} не установлен")
    }

    /** В Threads заголовок уведомления - это имя пользователя. В X там может быть любое имя. */
    private fun profileOf(entry: Entry): Uri? {
        val name = entry.author.name
        if (entry.capture.appName != "Threads" || !name.matches(USERNAME)) return null
        return Uri.parse("https://www.threads.com/@$name")
    }

    private fun searchInX(entry: Entry): Uri? {
        if (entry.capture.appName != "X" || entry.kind != Kind.POST) return null
        val phrase = searchPhrase(entry.text) ?: return null
        return Uri.parse("https://x.com/search").buildUpon()
            .appendQueryParameter("q", "\"$phrase\"")
            .appendQueryParameter("f", "live")
            .build()
    }

    private fun send(intent: PendingIntent): Boolean = runCatching {
        // С Android 14 нужно явно разрешить чужому переходу открыть экран.
        val options = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                ).toBundle()
        } else {
            null
        }
        intent.send(this, 0, null, null, null, null, options)
    }.isSuccess

    private fun launch(intent: Intent) {
        runCatching { startActivity(intent) }.onFailure { say("Не найдено приложение, чтобы открыть ссылку") }
    }

    /** Android 13 и новее сам показывает, что текст скопирован. */
    private fun copy(text: String, close: () -> Unit) {
        getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), text))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
        close()
        say("Скопировано")
    }

    private fun say(message: String, action: String? = null, onAction: () -> Unit = {}) {
        lifecycleScope.launch {
            // Новое сообщение важнее старого, очередь не копим.
            snackbar.currentSnackbarData?.dismiss()
            val duration = if (action == null) SnackbarDuration.Short else SnackbarDuration.Long
            if (snackbar.showSnackbar(message, action, duration = duration) == SnackbarResult.ActionPerformed) onAction()
        }
    }

    private companion object {
        const val SEEN_UNTIL = "seenUntil"
        const val APP_ICON_SIZE = 144
        val USERNAME = Regex("[A-Za-z0-9._]{1,30}")
    }
}
