package dev.referralhunter.catcher

import android.Manifest
import android.app.ActivityOptions
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import dev.referralhunter.catcher.ui.CatchActions
import dev.referralhunter.catcher.ui.CatchScreen
import dev.referralhunter.catcher.ui.CatchState
import dev.referralhunter.catcher.ui.CatcherTheme
import dev.referralhunter.catcher.ui.DetailActions
import dev.referralhunter.catcher.ui.EntryDetails
import dev.referralhunter.catcher.ui.SetupScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val store by lazy { CaptureStore.get(this) }
    private val listener by lazy { ComponentName(this, CatcherService::class.java) }
    private val prefs by lazy { getSharedPreferences("ui", MODE_PRIVATE) }
    private val snackbar = SnackbarHostState()

    private var hasAccess by mutableStateOf(true)
    private var state by mutableStateOf(CatchState())
    private var selected by mutableStateOf<Entry?>(null)
    private var loading: Job? = null

    private val exportFile = registerForActivityResult(CreateDocument("application/octet-stream")) { target ->
        if (target != null) export(target)
    }

    private val askToNotify = registerForActivityResult(RequestPermission()) { granted ->
        if (granted) refresh() else say("Без разрешения сигнал не придёт. Включи уведомления в настройках приложения.")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { CatcherTheme { Content() } }
    }

    override fun onStart() {
        super.onStart()
        state = state.copy(seenUntil = prefs.getLong(SEEN_UNTIL, Long.MAX_VALUE))
    }

    override fun onResume() {
        super.onResume()
        CatcherService.onChange = ::refresh
        refresh()
        if (hasAccess && !CatcherService.isConnected) {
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

    @OptIn(ExperimentalMaterial3Api::class)
    @androidx.compose.runtime.Composable
    private fun Content() {
        if (!hasAccess) {
            SetupScreen(onGrant = ::openAccessSettings, onAppSettings = ::openAppSettings)
            return
        }
        CatchScreen(
            state,
            CatchActions(
                open = { selected = it },
                openLink = ::openLink,
                export = { exportFile.launch("notifications.jsonl") },
                clear = { change { store.clear() } },
                fixBattery = ::openAppSettings,
                fixAccess = ::openAccessSettings,
                setLinkAlerts = ::setLinkAlerts,
            ),
            snackbar,
        )
        selected?.let { entry ->
            ModalBottomSheet(
                onDismissRequest = { selected = null },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            ) {
                EntryDetails(
                    entry,
                    sourceLabel = sourceLabel(entry),
                    DetailActions(
                        openLink = { openLink(entry, it) },
                        openSource = { openSource(entry) },
                        copyLinks = {
                            copy(entry.links.filter { it.complete }.joinToString("\n") { it.url })
                        },
                        copyText = { copy(entry.text) },
                        delete = { delete(entry) },
                    ),
                )
            }
        }
    }

    private fun setLinkAlerts(on: Boolean) {
        LinkAlert.setWanted(this, on)
        refresh()
        if (!on || LinkAlert.isOn(this)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            askToNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openAppSettings()
        }
    }

    private fun refresh() {
        hasAccess = getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(listener)
        state = state.copy(
            connected = CatcherService.isConnected,
            linkAlerts = LinkAlert.isOn(this),
            batteryUnrestricted = getSystemService(PowerManager::class.java)
                .isIgnoringBatteryOptimizations(packageName),
        )
        loading?.cancel()
        loading = lifecycleScope.launch {
            val entries = withContext(Dispatchers.IO) {
                store.all().filterNot { it.capture.isBlank }.map { Entry.from(it.id, it.capture) }
            }
            state = state.copy(entries = entries, loaded = true)
        }
    }

    private fun change(action: () -> Unit) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { action() }
            refresh()
        }
    }

    private fun delete(entry: Entry) {
        selected = null
        change { store.delete(entry.id) }
        lifecycleScope.launch {
            val result = snackbar.showSnackbar("Запись удалена", actionLabel = "Вернуть")
            if (result == SnackbarResult.ActionPerformed) change { store.add(entry.capture) }
        }
    }

    // Переходы наружу

    private fun openLink(entry: Entry, link: Link) {
        if (link.complete) launch(Intent(Intent.ACTION_VIEW, Uri.parse(link.url))) else openSource(entry)
    }

    private fun sourceLabel(entry: Entry): String = when {
        CatcherService.openIntentFor(entry.capture) != null -> "Открыть в ${entry.capture.appName}"
        profileOf(entry) != null -> "Открыть профиль автора"
        searchInX(entry) != null -> "Найти пост в X"
        else -> "Открыть ${entry.capture.appName}"
    }

    private fun openSource(entry: Entry) {
        val original = CatcherService.openIntentFor(entry.capture)
        if (original != null && send(original)) return
        val intent = (profileOf(entry) ?: searchInX(entry))?.let { Intent(Intent.ACTION_VIEW, it) }
            ?: packageManager.getLaunchIntentForPackage(entry.capture.packageName)
        if (intent != null) launch(intent) else say("${entry.capture.appName} не установлен")
    }

    /** В Threads заголовок уведомления - это имя пользователя. В X там может быть любое имя. */
    private fun profileOf(entry: Entry): Uri? {
        val name = entry.capture.title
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
        runCatching { startActivity(intent) }.onFailure { say("Нет приложения, которое может это открыть") }
    }

    private fun openAccessSettings() = launch(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))

    private fun openAppSettings() = launch(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
    )

    private fun copy(text: String) {
        getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), text))
        selected = null
        // Android 13+ сам показывает, что текст скопирован.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) say("Скопировано")
    }

    private fun export(target: Uri) {
        lifecycleScope.launch {
            val message = withContext(Dispatchers.IO) {
                runCatching {
                    val captures = store.all()
                    val output = checkNotNull(contentResolver.openOutputStream(target, "wt"))
                    output.bufferedWriter().use { writer ->
                        captures.forEach { writer.appendLine(it.capture.toJson().toString()) }
                    }
                    "Сохранено записей: ${captures.size}"
                }.getOrElse { "Файл не сохранён. Выбери другую папку и попробуй ещё раз." }
            }
            snackbar.showSnackbar(message)
        }
    }

    private fun say(message: String) {
        lifecycleScope.launch { snackbar.showSnackbar(message) }
    }

    private companion object {
        const val SEEN_UNTIL = "seenUntil"
        val USERNAME = Regex("[A-Za-z0-9._]{1,30}")
    }
}
