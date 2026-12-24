package dev.referralhunter.catcher.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.referralhunter.catcher.Entry
import dev.referralhunter.catcher.Link

class PostActions(
    val openLink: (Link) -> Unit = {},
    val copyLink: (Link) -> Unit = {},
    val openSource: () -> Unit = {},
    val copyText: () -> Unit = {},
    val delete: () -> Unit = {},
)

/** Карточка поста. [sourceLabel] говорит, что именно откроется: сам пост, профиль или поиск. */
@Composable
fun PostSheet(entry: Entry, pictures: Pictures, now: Long, sourceLabel: String, actions: PostActions) {
    val colors = MaterialTheme.colorScheme
    val hasLink = entry.links.any { it.complete }
    var showJson by remember(entry.id) { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        Row(
            Modifier.padding(horizontal = Edge),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(entry, pictures, 48.dp, behind = colors.surfaceContainerLow)
            Column(Modifier.weight(1f)) {
                Text(entry.author.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                Text(
                    "${entry.capture.appName}, ${dateAndTime(entry.capture.postedAt, now)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        Column(Modifier.padding(horizontal = Edge).padding(top = 14.dp, bottom = 12.dp)) {
            about(entry)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
            if (entry.message.isNotBlank()) {
                SelectionContainer {
                    Text(if (entry.textIsCut) entry.message.withDots() else entry.message, style = MaterialTheme.typography.bodyLarge)
                }
            }
            entry.links.forEach { link ->
                val space = Modifier.padding(top = 16.dp)
                if (link.complete) {
                    LinkCard(link, now - entry.capture.postedAt, { actions.openLink(link) }, { actions.copyLink(link) }, space)
                } else {
                    LinkPlate(link, now - entry.capture.postedAt, { actions.openLink(link) }, space)
                }
            }
            if (!hasLink) {
                Button(
                    onClick = actions.openSource,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().padding(top = 20.dp).heightIn(min = 54.dp),
                ) { Text(sourceLabel, style = MaterialTheme.typography.labelLarge) }
            }
        }
        Row(Modifier.padding(horizontal = 8.dp)) {
            if (hasLink) Action(Icons.Open, sourceLabel, Modifier.weight(1f), actions.openSource)
            if (entry.text.isNotBlank()) Action(Icons.Copy, "Скопировать текст", Modifier.weight(1f), actions.copyText)
            Action(Icons.Delete, "Удалить", Modifier.weight(1f), actions.delete)
        }
        Column(Modifier.padding(horizontal = Edge)) {
            PlainButton(if (showJson) "Скрыть JSON" else "Показать JSON", colors.onSurfaceVariant) { showJson = !showJson }
            if (showJson) {
                SelectionContainer {
                    Text(
                        remember(entry) { entry.capture.toJson().toString(2).replace("\\/", "/") },
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun Action(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 76.dp)
            .padding(horizontal = 6.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null)
        Text(label.glued(), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    }
}
