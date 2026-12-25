package dev.referralhunter.catcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.referralhunter.catcher.Entry
import dev.referralhunter.catcher.Kind
import dev.referralhunter.catcher.Priority
import java.time.LocalDate

private val AvatarSize = 42.dp
private val AvatarGap = 14.dp
private const val LINKS_IN_ROW = 3

/** Посты по дням, новые сверху. У сегодняшних заголовка нет: это и так понятно. */
fun LazyListScope.posts(days: Map<LocalDate, List<Entry>>, state: FeedState, actions: FeedActions) {
    val today = dayOf(state.now)
    days.forEach { (day, entries) ->
        if (day != today) {
            item(key = "day-$day", contentType = "day") {
                Text(
                    dayTitle(day, today),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier
                        .animateItem()
                        .padding(start = Edge, end = Edge, top = 20.dp, bottom = 4.dp)
                        .semantics { heading() },
                )
            }
        }
        items(entries, key = { it.id }, contentType = { if (it.kind == Kind.LIKE) "like" else "post" }) { entry ->
            Box(Modifier.animateItem()) {
                if (entry.kind == Kind.LIKE) LikeRow(entry, actions) else PostRow(entry, state, actions)
            }
        }
    }
}

@Composable
private fun PostRow(entry: Entry, state: FeedState, actions: FeedActions) {
    val colors = MaterialTheme.colorScheme
    val age = state.now - entry.capture.postedAt
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { actions.open(entry) }
            .padding(horizontal = Edge, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(AvatarGap),
    ) {
        Avatar(entry, state.pictures, AvatarSize, behind = colors.background)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.author.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                Time(entry)
                if (entry.capture.postedAt > state.seenUntil) NewDot(Modifier.padding(start = 7.dp))
            }
            about(entry)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
            if (entry.preview.isNotEmpty()) {
                Text(
                    if (entry.textIsCut) entry.preview.withDots() else entry.preview,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (entry.textIsCut) {
                Text(
                    "Читать дальше в ${entry.capture.appName}",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier
                        .clickable(role = Role.Button) { actions.openSource(entry) }
                        .padding(vertical = 8.dp),
                )
            }
            Note(entry)
            val space = Modifier.padding(top = 8.dp)
            val verdict = entry.verdict
            val codes = verdict?.codes.orEmpty()
            codes.take(LINKS_IN_ROW).forEach { code ->
                CodePlate(
                    code, verdict?.codeLinks?.get(code), verdict?.isReady == true, age,
                    onOpen = { actions.openLink(entry, it) }, onCopy = { actions.copyCode(code) }, space,
                )
            }
            MoreCodes(codes.size - LINKS_IN_ROW)
            entry.links.take(LINKS_IN_ROW).forEach { link ->
                val direct = link.service != null && verdict?.priority != Priority.RISKY
                LinkPlate(
                    link, ready = verdict?.isReady(link) == true, direct, age,
                    onClick = { if (direct || !link.complete) actions.openLink(entry, link) else actions.open(entry) },
                    modifier = space,
                )
            }
            MoreLinks(entry.links.size - LINKS_IN_ROW)
        }
    }
}

/** Лайк не новость, поэтому занимает одну строку. */
@Composable
private fun LikeRow(entry: Entry, actions: FeedActions) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { actions.open(entry) }
            .heightIn(min = 48.dp)
            .padding(horizontal = Edge, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(AvatarGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(AvatarSize), contentAlignment = Alignment.Center) {
            Icon(Icons.Heart, "Лайк", Modifier.size(18.dp), tint = colors.onSurfaceVariant)
        }
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = colors.onSurface, fontWeight = FontWeight.Medium)) { append(entry.author.name) }
                if (entry.preview.isNotEmpty()) append("  ${entry.preview}")
            },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Time(entry)
    }
}

@Composable
private fun Time(entry: Entry) = Text(
    timeOf(entry.capture.postedAt),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** Та же точка, что на иконке приложения. */
@Composable
private fun NewDot(modifier: Modifier = Modifier) = Box(
    modifier.size(8.dp).background(Orange, CircleShape).semantics { contentDescription = "Новое" },
)
