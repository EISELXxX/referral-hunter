package dev.referralhunter.catcher.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import dev.referralhunter.catcher.Entry
import dev.referralhunter.catcher.Filter
import dev.referralhunter.catcher.Find
import dev.referralhunter.catcher.Link
import dev.referralhunter.catcher.BlogCheck
import dev.referralhunter.catcher.WATCHED_APPS
import dev.referralhunter.catcher.ageText
import dev.referralhunter.catcher.freshFind
import dev.referralhunter.catcher.search
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class FeedState(
    val entries: List<Entry> = emptyList(),
    val pictures: Pictures = Pictures(),
    val loaded: Boolean = false,
    /** Доступ к уведомлениям включён в настройках Android. */
    val hasAccess: Boolean = true,
    /** Android передаёт уведомления приложению прямо сейчас. */
    val connected: Boolean = true,
    val runsInBackground: Boolean = true,
    val linkAlerts: Boolean = false,
    /** Читать ли блоги сервисов. */
    val blogs: Boolean = true,
    val blogCheck: BlogCheck? = null,
    /** Вопросы, на которые уже ответили. */
    val answered: Set<Notice> = emptySet(),
    /** Всё, что пришло позже, помечаем точкой. */
    val seenUntil: Long = Long.MAX_VALUE,
    val now: Long = System.currentTimeMillis(),
)

/** Подсказка над лентой. Если поводов несколько, показываем один: тот, что стоит выше. */
enum class Notice(val text: String, val action: String, val dismiss: String? = null) {
    NO_ACCESS("Новые посты не приходят: доступ к уведомлениям выключен.", "Включить"),
    DISCONNECTED("Новые посты не приходят. Выключи доступ к уведомлениям и включи его снова.", "Открыть настройки"),
    ALERTS("Уведомлять о раздачах?", "Включить", dismiss = "Не надо"),
    BACKGROUND(
        "Android может остановить приложение в фоне. Чтобы этого не было, открой раздел «Батарея» и выбери «Без ограничений».",
        "Открыть настройки",
        dismiss = "Скрыть",
    ),
}

class FeedActions(
    val open: (Entry) -> Unit = {},
    val openLink: (Entry, Link) -> Unit = { _, _ -> },
    val copyCode: (String) -> Unit = {},
    val openSource: (Entry) -> Unit = {},
    val openApp: (packageName: String) -> Unit = {},
    val openSettings: () -> Unit = {},
    val accept: (Notice) -> Unit = {},
    val dismiss: (Notice) -> Unit = {},
)

@Composable
fun FeedScreen(
    state: FeedState,
    actions: FeedActions,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    val colors = MaterialTheme.colorScheme
    // Пустой экран на долю секунды лучше, чем "Постов пока нет" перед готовой лентой.
    if (!state.loaded) {
        Box(Modifier.fillMaxSize().background(colors.background))
        return
    }
    val list = rememberLazyListState()
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var query by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = query != null) { query = null }

    val fresh = remember(state.entries, state.now) { freshFind(state.entries, state.now) }
    val age = fresh?.let { state.now - it.entry.capture.postedAt } ?: 0
    val steel = colors.surfaceVariant
    val hot = plateColor(age)
    // Новая находка разогревается от стали до своего цвета.
    val heat = remember(fresh?.entry?.id) { Animatable(0f) }
    LaunchedEffect(heat) { heat.animateTo(1f, tween(900)) }
    val plate = { lerp(steel, hot, heat.value) }

    // Пока находка на экране, шапка - её продолжение. Потом шапка становится обычной.
    val atTop by remember { derivedStateOf { list.firstVisibleItemIndex == 0 } }
    val onPlate = fresh != null && query == null && atTop
    // После поиска шапка появляется сразу в нужном цвете, поэтому анимация начинается заново.
    val cover by key(query == null) { animateFloatAsState(if (onPlate) 1f else 0f, tween(200), label = "cover") }
    val ink by key(query == null) {
        animateColorAsState(if (onPlate) inkOn(hot) else colors.onBackground, tween(200), label = "ink")
    }
    StatusBarIcons(dark = (if (onPlate) inkOn(hot) else colors.onBackground).luminance() < 0.5f)

    Scaffold(
        modifier = Modifier
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        containerColor = colors.background,
        topBar = {
            val text = query
            if (text != null) {
                SearchBar(text, onChange = { query = it }, onClose = { query = null })
            } else {
                TopBar(
                    age = if (fresh != null) ageText(age) else "",
                    showAge = onPlate,
                    color = { lerp(colors.background, plate(), cover) },
                    ink = ink,
                    onSearch = { query = "" }.takeIf { state.entries.isNotEmpty() },
                    onSettings = actions.openSettings,
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) { Snackbar(it, shape = RoundedCornerShape(16.dp)) } },
    ) { insets ->
        val body = Modifier.fillMaxSize().padding(top = insets.calculateTopPadding())
        val bottom = PaddingValues(bottom = insets.calculateBottomPadding() + 24.dp)
        val text = query
        if (text != null) {
            SearchResults(text, state, actions, bottom, body)
        } else {
            Feed(state, actions, fresh, filter, { filter = it }, list, bottom, body) { find ->
                FreshFind(
                    find, plate, inkOn(hot), hot, state.pictures,
                    onOpen = { actions.openLink(find.entry, it) },
                    onCopyCode = actions.copyCode,
                    onDetails = { actions.open(find.entry) },
                )
            }
        }
    }
}

@Composable
private fun Feed(
    state: FeedState,
    actions: FeedActions,
    fresh: Find?,
    filter: Filter,
    onFilter: (Filter) -> Unit,
    list: LazyListState,
    padding: PaddingValues,
    modifier: Modifier,
    freshFind: @Composable (Find) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val freshId = fresh?.entry?.id
    val days = remember(state.entries, freshId, filter) {
        state.entries.filter { it.id != freshId && filter.accepts(it) }.byDay()
    }
    val finds = remember(state.entries) { state.entries.count(Filter.FINDS::accepts) }
    val notice = currentNotice(state)

    // Находка встаёт над лентой. Если лента не прокручена, сразу показываем её.
    LaunchedEffect(freshId) {
        if (freshId != null && list.firstVisibleItemIndex <= 1 && list.firstVisibleItemScrollOffset == 0) {
            list.animateScrollToItem(0)
        }
    }
    LazyColumn(modifier, list, contentPadding = padding) {
        if (fresh != null) item(key = "fresh") { freshFind(fresh) }
        if (state.entries.isNotEmpty()) {
            stickyHeader(key = "tabs") {
                Tabs(filter, finds) { chosen ->
                    onFilter(chosen)
                    // Вкладки остаются под пальцем, а новая лента начинается сначала.
                    val tabs = if (fresh != null) 1 else 0
                    if (list.firstVisibleItemIndex > tabs) scope.launch { list.scrollToItem(tabs) }
                }
            }
        }
        if (notice != null) item(key = "notice") { NoticePlate(notice, actions, Modifier.animateItem()) }
        when {
            state.entries.isEmpty() -> item(key = "start") { Start(state, actions) }
            days.isEmpty() -> item(key = "nothing") {
                Nothing(emptyText(filter, others = fresh != null && filter.accepts(fresh.entry)))
            }
            else -> posts(days, state, actions)
        }
    }
}

private fun List<Entry>.byDay(): Map<LocalDate, List<Entry>> = groupBy { dayOf(it.capture.postedAt) }

/** [others] - одна подходящая запись уже стоит над лентой. */
private fun emptyText(filter: Filter, others: Boolean): String {
    val what = when (filter) {
        Filter.FINDS -> "раздач"
        Filter.REPLIES -> "ответов"
        else -> "постов"
    }
    return if (others) "Других $what нет" else "${what.replaceFirstChar { it.uppercase() }} пока нет"
}

@Composable
private fun SearchResults(query: String, state: FeedState, actions: FeedActions, padding: PaddingValues, modifier: Modifier) {
    val list = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    // Начали листать - клавиатура больше не нужна.
    LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) keyboard?.hide() }
    val days = remember(state.entries, query) { state.entries.search(query).byDay() }
    LazyColumn(modifier.imePadding(), list, contentPadding = padding) {
        if (days.isEmpty()) item { Nothing("Ничего не найдено") } else posts(days, state, actions)
    }
}

/** Пока под шапкой свежая находка, вместо названия экрана стоит её возраст. */
@Composable
private fun TopBar(
    age: String,
    showAge: Boolean,
    color: () -> Color,
    ink: Color,
    onSearch: (() -> Unit)?,
    onSettings: () -> Unit,
) {
    CompositionLocalProvider(LocalContentColor provides ink) {
        Row(
            Modifier
                .fillMaxWidth()
                .drawBehind { drawRect(color()) }
                .statusBarsPadding()
                .heightIn(min = 60.dp)
                .padding(start = Edge, end = Edge - 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Crossfade(showAge, Modifier.weight(1f), tween(200), label = "title") { hot ->
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                    if (hot) {
                        Text(age, style = MaterialTheme.typography.titleMedium, fontSize = 17.sp)
                    } else {
                        Text("Лента", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                    }
                }
            }
            if (onSearch != null) IconButton(onClick = onSearch) { Icon(Icons.Search, "Поиск") }
            IconButton(onClick = onSettings) { Icon(Icons.Settings, "Настройки") }
        }
    }
}

@Composable
private fun SearchBar(query: String, onChange: (String) -> Unit, onClose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.background)
            .statusBarsPadding()
            .heightIn(min = 60.dp)
            .padding(horizontal = Edge - 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) { Icon(Icons.Back, "Закрыть поиск") }
        BasicTextField(
            query,
            onChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, color = colors.onBackground),
            cursorBrush = SolidColor(colors.onBackground),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .padding(start = 4.dp)
                .focusRequester(focus)
                .semantics { contentDescription = "Поиск" },
            decorationBox = { field ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            "Поиск",
                            style = MaterialTheme.typography.bodyLarge,
                            fontSize = 18.sp,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.clearAndSetSemantics {},
                        )
                    }
                    field()
                }
            },
        )
        if (query.isNotEmpty()) IconButton(onClick = { onChange("") }) { Icon(Icons.Close, "Очистить") }
    }
}

@Composable
private fun Tabs(selected: Filter, finds: Int, onSelect: (Filter) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(colors.background)) {
        Row(
            Modifier.selectableGroup().horizontalScroll(rememberScrollState()).padding(horizontal = Edge - TabPadding),
        ) {
            Filter.entries.forEach { tab ->
                val on = tab == selected
                val line by animateFloatAsState(if (on) 1f else 0f, tween(180), label = "line")
                Box(
                    Modifier
                        .selectable(on, role = Role.Tab) { onSelect(tab) }
                        .padding(horizontal = TabPadding)
                        .drawBehind {
                            val height = 3.dp.toPx()
                            val width = size.width * line
                            drawRect(colors.onBackground, Offset((size.width - width) / 2, size.height - height), Size(width, height))
                        }
                        .heightIn(min = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (tab == Filter.FINDS && finds > 0) "${tab.label} $finds" else tab.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (on) colors.onBackground else colors.onSurfaceVariant,
                    )
                }
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
    }
}

private val TabPadding = 12.dp

@Composable
private fun currentNotice(state: FeedState): Notice? {
    // Android подключает приложение не сразу, поэтому не пугаем раньше времени.
    var stuck by remember { mutableStateOf(false) }
    LaunchedEffect(state.connected) {
        stuck = false
        if (!state.connected) {
            delay(4_000)
            stuck = true
        }
    }
    return when {
        !state.hasAccess -> Notice.NO_ACCESS
        stuck -> Notice.DISCONNECTED
        !state.linkAlerts && state.entries.isNotEmpty() && Notice.ALERTS !in state.answered -> Notice.ALERTS
        !state.runsInBackground && Notice.BACKGROUND !in state.answered -> Notice.BACKGROUND
        else -> null
    }
}

@Composable
private fun NoticePlate(notice: Notice, actions: FeedActions, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier
            .fillMaxWidth()
            .padding(start = Edge, end = Edge, top = 16.dp, bottom = 4.dp)
            .background(colors.surfaceVariant, RoundedCornerShape(16.dp))
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
    ) {
        Text(notice.text.glued(), style = MaterialTheme.typography.bodyLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            PlainButton(notice.action, onClick = { actions.accept(notice) })
            notice.dismiss?.let { PlainButton(it, colors.onSurfaceVariant) { actions.dismiss(notice) } }
        }
    }
}

/** Кнопка без рамки. Её текст стоит ровно под остальным текстом. */
@Composable
fun PlainButton(label: String, color: Color = MaterialTheme.colorScheme.onSurface, onClick: () -> Unit) {
    TextButton(
        onClick,
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = color),
    ) { Text(label, style = MaterialTheme.typography.titleSmall) }
}

@Composable
private fun Start(state: FeedState, actions: FeedActions) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(horizontal = Edge, vertical = 20.dp)) {
        Text("Постов пока нет", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Включи колокольчик в профиле автора, и его новые посты появятся здесь.".glued(),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp, bottom = 20.dp),
        )
        WATCHED_APPS.forEach { (packageName, name) ->
            val icon = state.pictures.apps[packageName] ?: return@forEach
            Button(
                onClick = { actions.openApp(packageName) },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(colors.surfaceVariant, colors.onSurface),
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).heightIn(min = 54.dp),
            ) {
                Image(icon, null, Modifier.size(26.dp))
                Text("Открыть $name", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 10.dp))
            }
        }
    }
}

@Composable
private fun Nothing(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(horizontal = Edge, vertical = 24.dp),
)

/** Время и заряд в строке состояния должны читаться и на белом, и на оранжевом. */
@Composable
fun StatusBarIcons(dark: Boolean) {
    val view = LocalView.current
    val window = LocalActivity.current?.window ?: return
    SideEffect { WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = dark }
}
