package dev.referralhunter.catcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import dev.referralhunter.catcher.Entry
import dev.referralhunter.catcher.Link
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

/** Свежая ссылка над лентой. Цвет [plate] меняется при рисовании, чтобы не собирать экран заново. */
@Composable
fun FreshLink(
    entry: Entry,
    link: Link,
    plate: () -> Color,
    ink: Color,
    behindBadge: Color,
    pictures: Pictures,
    onOpen: () -> Unit,
    onDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .drawBehind { drawRect(plate()) }
            .clickable(onClick = onDetails)
            .padding(start = Edge, end = Edge, bottom = Edge),
    ) {
        WideWord(link.title, 66.dp, ink, Modifier.semantics { heading() })
        Text(
            link.address,
            style = MaterialTheme.typography.bodyLarge,
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Avatar(entry, pictures, 42.dp, behind = behindBadge)
            Column(Modifier.weight(1f)) {
                Text(entry.author.name, style = MaterialTheme.typography.titleMedium, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (entry.preview.isNotEmpty()) {
                    Text(entry.preview, style = MaterialTheme.typography.bodyLarge, color = ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                MoreLinks(entry.links.size - 1, ink)
            }
        }
        OpenLinkButton(ink, Modifier.padding(top = 20.dp).widthIn(max = 480.dp).fillMaxWidth(), onOpen)
    }
}

/** Главная кнопка на цветной пластине. */
@Composable
private fun OpenLinkButton(ink: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    Button(
        onClick = { haptics.performHapticFeedback(HapticFeedbackType.Confirm); onClick() },
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = ink, contentColor = inkOn(ink)),
        modifier = modifier.heightIn(min = 54.dp),
    ) { Text("Открыть ссылку", style = MaterialTheme.typography.labelLarge) }
}

/** Оранжевый зовёт нажать, поэтому греются только ссылки знакомых сервисов. Остальные всегда серые. */
@Composable
@ReadOnlyComposable
private fun plateColor(link: Link, age: Long): Color =
    if (link.service != null) plateColor(age) else MaterialTheme.colorScheme.surfaceVariant

/** Ссылка в карточке поста: та же пластина, только меньше. */
@Composable
fun LinkCard(link: Link, age: Long, onOpen: () -> Unit, onCopy: () -> Unit, modifier: Modifier = Modifier) {
    val plate = plateColor(link, age)
    val ink = inkOn(plate)
    Column(
        modifier
            .fillMaxWidth()
            .background(plate, RoundedCornerShape(24.dp))
            .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 18.dp),
    ) {
        WideWord(link.title, 44.dp, ink)
        Text(link.address, style = MaterialTheme.typography.bodyMedium, color = ink)
        Row(
            Modifier.padding(top = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OpenLinkButton(ink, Modifier.weight(1f), onOpen)
            IconButton(onCopy) { Icon(Icons.Copy, "Скопировать ссылку", tint = ink) }
        }
    }
}

/** Ссылка внутри ленты. У обрезанной адреса нет, поэтому она ведёт к посту. */
@Composable
fun LinkPlate(link: Link, age: Long, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    val plate = if (link.complete) plateColor(link, age) else colors.background
    val ink = if (link.complete) inkOn(plate) else colors.onBackground
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(plate)
            .then(if (link.complete) Modifier else Modifier.border(1.5.dp, colors.outlineVariant, shape))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 16.dp, end = 14.dp, top = 10.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(link.title, style = MaterialTheme.typography.titleLarge, color = ink, maxLines = 1, overflow = TextOverflow.StartEllipsis)
            val small = MaterialTheme.typography.bodySmall
            when {
                !link.complete -> Text("Ссылка обрезана", style = small, color = colors.onSurfaceVariant)
                link.service != null -> Text(link.address, style = small, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                // Настоящий сайт стоит в конце имени, поэтому у длинного обрезаем начало.
                else -> Text(link.host, style = small, color = ink, maxLines = 1, overflow = TextOverflow.StartEllipsis)
            }
        }
        Icon(Icons.Open, if (link.complete) "Открыть ссылку" else "Открыть пост", tint = ink)
    }
}

/** Сколько ссылок поста не поместилось. Все они есть в карточке. */
@Composable
fun MoreLinks(count: Int, ink: Color = MaterialTheme.colorScheme.onSurface) {
    if (count <= 0) return
    Text(
        "Ещё $count ${plural(count, "ссылка", "ссылки", "ссылок")}",
        style = MaterialTheme.typography.titleSmall,
        color = ink,
        modifier = Modifier.padding(top = 8.dp),
    )
}
