package dev.referralhunter.catcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.referralhunter.catcher.Entry
import dev.referralhunter.catcher.Filter
import dev.referralhunter.catcher.Kind
import dev.referralhunter.catcher.Link
import dev.referralhunter.catcher.search
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

data class CatchState(
    val entries: List<Entry> = emptyList(),
    val loaded: Boolean = false,
    val connected: Boolean = false,
    val batteryUnrestricted: Boolean = true,
    val linkAlerts: Boolean = false,
    /** Всё, что пришло позже, помечаем как новое. */
    val seenUntil: Long = Long.MAX_VALUE,
)

class CatchActions(
    val open: (Entry) -> Unit = {},
    val openLink: (Entry, Link) -> Unit = { _, _ -> },
    val export: () -> Unit = {},
    val clear: () -> Unit = {},
    val fixBattery: () -> Unit = {},
    val fixAccess: () -> Unit = {},
    val setLinkAlerts: (Boolean) -> Unit = {},
)

@Composable
fun CatchScreen(
    state: CatchState,
    actions: CatchActions,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val found = remember(state.entries, query) { state.entries.search(query) }
    val shown = remember(found, filter) { found.filter(filter::accepts) }

    fun stopSearch() {
        searching = false
        query = ""
    }
    BackHandler(enabled = searching) { stopSearch() }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { insets ->
        Column(Modifier.fillMaxSize().padding(top = insets.calculateTopPadding())) {
            if (searching) {
                SearchBar(query, onChange = { query = it }, onClose = ::stopSearch)
            } else {
                Header(state, onSearch = { searching = true }, actions)
            }
            Warnings(state, actions)
            if (state.entries.isNotEmpty() && !state.linkAlerts && !searching) AlertOffer(actions)
            if (state.entries.isNotEmpty()) Filters(filter, found) { filter = it }
            when {
                !state.loaded -> Unit
                state.entries.isEmpty() -> Message(
                    "Пока ничего не поймано",
                    "Включи колокольчик в профиле автора в Threads или X. " +
                        "Его следующий пост появится здесь сам.",
                )
                shown.isEmpty() -> Message(
                    "Ничего не нашлось",
                    if (query.isBlank()) "Таких записей ещё нет. Выбери другой фильтр." else "Измени запрос или выбери фильтр «Все».",
                )
                else -> EntryList(shown, state.seenUntil, insets.calculateBottomPadding(), actions)
            }
        }
    }
}

@Composable
private fun Header(state: CatchState, onSearch: () -> Unit, actions: CatchActions) {
    var menu by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val hasEntries = state.entries.isNotEmpty()

    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Улов", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
            Text(
                if (state.connected) "Ловим Threads и X" else "Подключаемся к уведомлениям",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (hasEntries) {
            IconButton(onClick = onSearch) { Icon(Icons.Default.Search, "Найти") }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Ещё") }
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    if (state.linkAlerts) {
                        DropdownMenuItem(
                            text = { Text("Не сообщать о ссылках") },
                            onClick = { menu = false; actions.setLinkAlerts(false) },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Сохранить в файл") },
                        onClick = { menu = false; actions.export() },
                    )
                    DropdownMenuItem(
                        text = { Text("Удалить все записи") },
                        onClick = { menu = false; confirmClear = true },
                    )
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Удалить все записи?") },
            text = { Text("Вернуть их будет нельзя. Если они нужны, сначала сохрани их в файл.") },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; actions.clear() }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Оставить") } },
        )
    }
}

@Composable
private fun SearchBar(query: String, onChange: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    "Автор или слово из текста",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .semantics { contentDescription = "Поиск" },
            )
        }
        IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Закрыть поиск") }
    }
}

/** Пропуска разбирают быстро, поэтому сигнал о ссылке - главная настройка приложения. */
@Composable
private fun AlertOffer(actions: CatchActions) {
    TextButton(
        onClick = { actions.setLinkAlerts(true) },
        contentPadding = PaddingValues(horizontal = 20.dp),
        modifier = Modifier.heightIn(min = 48.dp),
    ) { Text("Сообщать, когда поймана ссылка", style = MaterialTheme.typography.labelLarge) }
}

/** Показывает только то, что мешает ловить уведомления. */
@Composable
private fun Warnings(state: CatchState, actions: CatchActions) {
    // Служба подключается не мгновенно, поэтому не пугаем раньше времени.
    var stuck by remember { mutableStateOf(false) }
    LaunchedEffect(state.connected) {
        stuck = false
        if (!state.connected) {
            delay(4_000)
            stuck = true
        }
    }
    if (stuck) {
        Warning("Android отключил сбор уведомлений. Выключи и снова включи доступ.", "Открыть доступ", actions.fixAccess)
    } else if (!state.batteryUnrestricted) {
        Warning("Телефон может усыпить приложение, и часть постов пропадёт.", "Снять ограничение", actions.fixBattery)
    }
}

@Composable
private fun Warning(text: String, action: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 4.dp),
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp))
        TextButton(onClick, contentPadding = PaddingValues(0.dp)) {
            Text(action, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun Filters(current: Filter, entries: List<Entry>, onSelect: (Filter) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Filter.entries.forEach { filter ->
            val active = filter == current
            val colors = MaterialTheme.colorScheme
            Box(
                Modifier
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Tab) { onSelect(filter) }
                    .semantics { selected = active },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "${filter.label} ${entries.count(filter::accepts)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (active) colors.background else colors.onSurfaceVariant,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (active) colors.onBackground else colors.background)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }
        }
    }
}

@Composable
private fun EntryList(
    entries: List<Entry>,
    seenUntil: Long,
    bottomInset: androidx.compose.ui.unit.Dp,
    actions: CatchActions,
) {
    val days = remember(entries) { entries.groupBy { dayOf(it.capture.postedAt) } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 24.dp)) {
        days.forEach { (day, items) ->
            item(key = "day-$day") {
                Text(
                    dayTitle(day),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 4.dp)
                        .semantics { heading() },
                )
            }
            items(items, key = { it.id }) { entry ->
                EntryRow(entry, isNew = entry.capture.postedAt > seenUntil, actions)
                HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun EntryRow(entry: Entry, isNew: Boolean, actions: CatchActions) {
    val colors = MaterialTheme.colorScheme
    val quiet = entry.kind == Kind.LIKE
    Column(
        Modifier
            .fillMaxWidth()
            .clickable { actions.open(entry) }
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.author,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isNew) {
                    Box(
                        Modifier
                            .padding(start = 8.dp)
                            .size(8.dp)
                            .background(colors.primary, CircleShape)
                            .semantics { contentDescription = "Новое" },
                    )
                }
            }
            Text(
                timeOf(entry.capture.postedAt),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
        Text(describe(entry), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        if (entry.preview.isNotEmpty()) {
            Text(
                entry.preview,
                style = MaterialTheme.typography.bodyLarge,
                color = if (quiet) colors.onSurfaceVariant else colors.onSurface,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (entry.capture.looksTruncated && entry.links.isEmpty()) {
            Text(
                "Текст пришёл не целиком",
                style = MaterialTheme.typography.bodySmall,
                color = colors.primary,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        entry.links.take(3).forEach { link ->
            Ticket(link, onClick = { actions.openLink(entry, link) }, Modifier.padding(top = 10.dp))
        }
        if (entry.links.size > 3) {
            Text(
                "И ещё ссылок: ${entry.links.size - 3}",
                style = MaterialTheme.typography.labelLarge,
                color = colors.primary,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

@Composable
private fun Message(title: String, text: String) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 40.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.size(8.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val Russian = Locale.forLanguageTag("ru")
private val Time = DateTimeFormatter.ofPattern("HH:mm", Russian)
private val Day = DateTimeFormatter.ofPattern("d MMMM", Russian)
private val DayWithYear = DateTimeFormatter.ofPattern("d MMMM yyyy", Russian)

private fun at(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
private fun dayOf(millis: Long): LocalDate = at(millis).toLocalDate()
fun timeOf(millis: Long): String = at(millis).format(Time)

fun dayTitle(day: LocalDate, today: LocalDate = LocalDate.now()): String = when {
    day == today -> "Сегодня"
    day == today.minusDays(1) -> "Вчера"
    day.year == today.year -> day.format(Day)
    else -> day.format(DayWithYear)
}

fun describe(entry: Entry): String {
    val app = entry.capture.appName
    return when (entry.kind) {
        Kind.POST -> "Пост в $app"
        Kind.REPLY -> "Ответ для ${entry.replyTo} в $app"
        Kind.LIKE -> "Лайк в $app"
        Kind.OTHER -> "Уведомление $app"
    }
}

fun dateAndTime(millis: Long): String = "${dayTitle(dayOf(millis))}, ${timeOf(millis)}"
