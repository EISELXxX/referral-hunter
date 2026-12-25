package dev.referralhunter.catcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import dev.referralhunter.catcher.Entry
import dev.referralhunter.catcher.Find
import dev.referralhunter.catcher.Link
import dev.referralhunter.catcher.Trust
import dev.referralhunter.catcher.plural

/**
 * Слово на всю строку. Меняется не столько размер, сколько ширина букв: Claude набран широко,
 * GitHub Copilot узко. Мельче слово становится, только когда не помещается и самым узким,
 * а крупнее, до [GROWTH] раз, если не дотягивает до края самым широким.
 */
@Composable
fun WideWord(text: String, size: Dp, color: Color, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    // Слово и так занимает всю строку, поэтому крупный шрифт из настроек Android его не меняет.
    val fontSize = with(LocalDensity.current) { size.toSp() }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val room = constraints.maxWidth
        val style = remember(text, room, fontSize) { fit(measurer, text, fontSize, room) }
        Text(text, style = style, color = color, maxLines = 1, softWrap = false)
    }
}

private const val GROWTH = 1.2f

private fun fit(measurer: TextMeasurer, text: String, size: TextUnit, room: Int): TextStyle {
    fun style(width: Float, size: TextUnit) = poster(width).copy(fontSize = size, lineHeight = size * 1.12f)
    fun length(width: Float) = measurer.measure(text, style(width, size), softWrap = false, maxLines = 1).size.width

    val widest = length(WIDE)
    if (widest <= room) return style(WIDE, size * minOf(GROWTH, room.toFloat() / widest))
    val narrowest = length(NARROW)
    if (narrowest > room) return style(NARROW, size * (room.toFloat() / narrowest))
    var fits = NARROW
    var tooWide = WIDE
    repeat(5) {
        val middle = (fits + tooWide) / 2
        if (length(middle) <= room) fits = middle else tooWide = middle
    }
    return style(fits, size)
}

/** Свежая находка над лентой. Цвет [plate] меняется при рисовании, чтобы не собирать экран заново. */
@Composable
fun FreshFind(
    find: Find,
    plate: () -> Color,
    ink: Color,
    behindBadge: Color,
    pictures: Pictures,
    onOpen: (Link) -> Unit,
    onCopyCode: (String) -> Unit,
    onDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val entry = find.entry
    Column(
        modifier
            .fillMaxWidth()
            .drawBehind { drawRect(plate()) }
            .clickable(onClick = onDetails)
            .padding(start = Edge, end = Edge, bottom = Edge),
    ) {
        WideWord(find.title, 66.dp, ink, Modifier.semantics { heading() })
        find.link?.let {
            Text(it.address, style = MaterialTheme.typography.bodyLarge, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        find.codes.firstOrNull()?.let {
            val more = if (find.codes.size > 1) ", ещё ${find.codes.size - 1}" else ""
            Text("Промокод $it$more", style = MaterialTheme.typography.titleMedium, color = ink)
        }
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Avatar(entry, pictures, 42.dp, behind = behindBadge)
            Column(Modifier.weight(1f)) {
                Text(entry.author.name, style = MaterialTheme.typography.titleMedium, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (entry.preview.isNotEmpty()) {
                    Text(entry.preview, style = MaterialTheme.typography.bodyLarge, color = ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                Note(entry, ink)
                MoreLinks(entry.links.size - if (find.link == null) 0 else 1, ink)
            }
        }
        val wide = Modifier.padding(top = 20.dp).widthIn(max = 480.dp).fillMaxWidth()
        val (link, code) = find.link to find.codes.firstOrNull()
        if (link != null) {
            PlateButton("Открыть ссылку", ink, wide) { onOpen(link) }
        } else if (code != null) {
            PlateButton("Скопировать промокод", ink, wide) { onCopyCode(code) }
        }
    }
}

/** Главная кнопка на цветной пластине. */
@Composable
private fun PlateButton(label: String, ink: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    Button(
        onClick = { haptics.performHapticFeedback(HapticFeedbackType.Confirm); onClick() },
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = ink, contentColor = inkOn(ink)),
        modifier = modifier.heightIn(min = 54.dp),
    ) { Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center) }
}

/** Что не так с раздачей. Видно сразу, не открывая карточку. */
@Composable
fun Note(entry: Entry, ink: Color = MaterialTheme.colorScheme.onSurface) {
    val note = entry.verdict?.note ?: return
    Text(note.sentence(), style = MaterialTheme.typography.titleSmall, color = ink, modifier = Modifier.padding(top = 4.dp))
}

/** Почему приложение так решило. */
@Composable
fun VerdictText(title: String, reasons: List<String>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        reasons.forEach { Text(it.sentence().glued(), style = MaterialTheme.typography.bodyLarge) }
    }
}

/** Оранжевый зовёт нажать, поэтому греется только то, чем можно воспользоваться сразу. Остальное всегда серое. */
@Composable
@ReadOnlyComposable
private fun plateColor(ready: Boolean, age: Long): Color =
    if (ready) plateColor(age) else MaterialTheme.colorScheme.surfaceVariant

/** Ссылка в карточке: та же пластина, только меньше. Подделку одним нажатием не открыть. */
@Composable
fun LinkCard(link: Link, ready: Boolean, age: Long, onOpen: () -> Unit, onCopy: () -> Unit, modifier: Modifier = Modifier) {
    val plate = plateColor(ready, age)
    val ink = inkOn(plate)
    val fake = link.safety.trust == Trust.SUSPICIOUS
    // У кнопки без рамки свой отступ снизу уже есть.
    Card(plate, modifier, bottom = if (fake) 6.dp else 18.dp) {
        WideWord(link.title, 44.dp, ink)
        Text(link.address, style = MaterialTheme.typography.bodyMedium, color = ink)
        if (fake) {
            PlainButton("Скопировать ссылку", ink, onCopy)
        } else {
            OpenAndCopy(ink, "Скопировать ссылку", onOpen, onCopy)
        }
    }
}

/** Промокод в карточке. */
@Composable
fun CodeCard(
    code: String, link: Link?, ready: Boolean, age: Long, onOpen: (Link) -> Unit, onCopy: () -> Unit, modifier: Modifier = Modifier,
) {
    val plate = plateColor(ready, age)
    val ink = inkOn(plate)
    Card(plate, modifier) {
        WideWord(code, 44.dp, ink)
        if (link == null) {
            PlateButton("Скопировать промокод", ink, Modifier.padding(top = 16.dp).fillMaxWidth(), onCopy)
        } else {
            Text(link.address, style = MaterialTheme.typography.bodyMedium, color = ink)
            OpenAndCopy(ink, "Скопировать промокод", { onOpen(link) }, onCopy)
        }
    }
}

@Composable
private fun OpenAndCopy(ink: Color, copyLabel: String, onOpen: () -> Unit, onCopy: () -> Unit) = Row(
    Modifier.padding(top = 16.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    PlateButton("Открыть ссылку", ink, Modifier.weight(1f), onOpen)
    IconButton(onCopy) { Icon(Icons.Copy, copyLabel, tint = ink) }
}

@Composable
private fun Card(plate: Color, modifier: Modifier, bottom: Dp = 18.dp, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier
        .fillMaxWidth()
        .background(plate, RoundedCornerShape(24.dp))
        .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = bottom),
    content = content,
)

/**
 * Ссылка внутри ленты. [direct] - нажатие сразу открывает её, иначе сначала карточку с объяснением.
 * У обрезанной адреса нет, поэтому она ведёт к посту.
 */
@Composable
fun LinkPlate(link: Link, ready: Boolean, direct: Boolean, age: Long, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val plate = if (link.complete) plateColor(ready, age) else colors.background
    val ink = if (link.complete) inkOn(plate) else colors.onBackground
    val hint = when {
        !link.complete -> "Открыть пост"
        direct -> "Открыть ссылку"
        else -> "Подробнее"
    }
    Plate(link.title, plate, ink, outlined = !link.complete, if (direct || !link.complete) Icons.Open else Icons.Next, hint, onClick, modifier) {
        val small = MaterialTheme.typography.bodySmall
        when {
            !link.complete -> Text("Ссылка обрезана", style = small, color = colors.onSurfaceVariant)
            link.service != null -> Text(link.address, style = small, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Настоящий сайт стоит в конце имени, поэтому у длинного обрезаем начало.
            else -> Text(link.host, style = small, color = ink, maxLines = 1, overflow = TextOverflow.StartEllipsis)
        }
    }
}

/** Промокод одной строкой: нажатие открывает готовую ссылку, а если её нет, копирует код. [copyToo] - ещё и кнопка рядом. */
@Composable
fun CodePlate(
    code: String, link: Link?, ready: Boolean, age: Long, onOpen: (Link) -> Unit, onCopy: () -> Unit,
    modifier: Modifier = Modifier, copyToo: Boolean = false,
) {
    val plate = plateColor(ready, age)
    val ink = inkOn(plate)
    val copy: (@Composable () -> Unit)? =
        if (copyToo && link != null) ({ IconButton(onCopy) { Icon(Icons.Copy, "Скопировать $code", tint = ink) } }) else null
    Plate(
        code, plate, ink, outlined = false,
        if (link == null) Icons.Copy else Icons.Open,
        if (link == null) "Скопировать промокод" else "Открыть ссылку",
        onClick = { if (link == null) onCopy() else onOpen(link) },
        modifier, copy,
    ) {
        Text(link?.address ?: "Промокод", style = MaterialTheme.typography.bodySmall, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Plate(
    title: String,
    plate: Color,
    ink: Color,
    outlined: Boolean,
    icon: ImageVector,
    hint: String,
    onClick: () -> Unit,
    modifier: Modifier,
    extra: (@Composable () -> Unit)? = null,
    details: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(plate)
            .then(if (outlined) Modifier.border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, shape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 16.dp, end = 14.dp, top = 10.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = ink, maxLines = 1, overflow = TextOverflow.StartEllipsis)
            details()
        }
        extra?.invoke()
        Icon(icon, hint, tint = ink)
    }
}

/** Сколько ссылок поста не поместилось. Все они есть в карточке. */
@Composable
fun MoreLinks(count: Int, ink: Color = MaterialTheme.colorScheme.onSurface) =
    More(count, plural(count, "ссылка", "ссылки", "ссылок"), ink)

@Composable
fun MoreCodes(count: Int) = More(count, plural(count, "промокод", "промокода", "промокодов"), MaterialTheme.colorScheme.onSurface)

@Composable
private fun More(count: Int, what: String, ink: Color) {
    if (count <= 0) return
    Text(
        "Ещё $count $what",
        style = MaterialTheme.typography.titleSmall,
        color = ink,
        modifier = Modifier.padding(top = 8.dp),
    )
}
