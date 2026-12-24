package dev.referralhunter.catcher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.referralhunter.catcher.Entry
import dev.referralhunter.catcher.Link

class DetailActions(
    val openLink: (Link) -> Unit = {},
    val openSource: () -> Unit = {},
    val copyLinks: () -> Unit = {},
    val copyText: () -> Unit = {},
    val delete: () -> Unit = {},
)

/** Содержимое нижней панели. [sourceLabel] говорит, что именно откроется. */
@Composable
fun EntryDetails(entry: Entry, sourceLabel: String, actions: DetailActions) {
    val colors = MaterialTheme.colorScheme
    var showRaw by remember(entry.id) { mutableStateOf(false) }

    val canCopyLinks = entry.links.any { it.complete }

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
    ) {
        Text(entry.author, style = MaterialTheme.typography.headlineSmall)
        Text(
            "${describe(entry)}. ${dateAndTime(entry.capture.postedAt)}",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        SelectionContainer(Modifier.padding(top = 16.dp)) {
            Text(entry.text.ifBlank { "В уведомлении не было текста." }, style = MaterialTheme.typography.bodyLarge)
        }
        if (entry.capture.looksTruncated) {
            Text(
                "Похоже, ${entry.capture.appName} прислал не весь текст. Ссылка может быть в конце поста.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        entry.links.forEach { link ->
            Ticket(link, onClick = { actions.openLink(link) }, Modifier.padding(top = 12.dp))
        }
        Button(
            onClick = actions.openSource,
            shape = RoundedCornerShape(14.dp),
            // Если есть рабочий талон, главное действие - он, а кнопка спокойнее.
            colors = if (canCopyLinks) quietButton() else ButtonDefaults.buttonColors(),
            modifier = Modifier.fillMaxWidth().padding(top = 20.dp).heightIn(min = 52.dp),
        ) { Text(sourceLabel, style = MaterialTheme.typography.labelLarge) }

        FlowRow(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (canCopyLinks) CopyButton("Копировать ссылку", actions.copyLinks, Modifier.weight(1f))
            if (entry.text.isNotBlank()) CopyButton("Копировать текст", actions.copyText, Modifier.weight(1f))
        }
        HorizontalDivider(Modifier.padding(top = 16.dp, bottom = 4.dp), color = colors.outlineVariant)
        SheetAction(if (showRaw) "Скрыть данные уведомления" else "Показать данные уведомления") { showRaw = !showRaw }
        SheetAction("Удалить запись", actions.delete)
        if (showRaw) {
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

@Composable
private fun quietButton() = ButtonDefaults.buttonColors(
    containerColor = MaterialTheme.colorScheme.surfaceVariant,
    contentColor = MaterialTheme.colorScheme.onSurface,
)

@Composable
private fun CopyButton(label: String, onClick: () -> Unit, modifier: Modifier) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = quietButton(),
        contentPadding = PaddingValues(horizontal = 8.dp),
        modifier = modifier.heightIn(min = 52.dp),
    ) { Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
}

@Composable
private fun SheetAction(label: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(0.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
