package dev.referralhunter.catcher.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import dev.referralhunter.catcher.Guide
import dev.referralhunter.catcher.Link
import dev.referralhunter.catcher.Priority
import dev.referralhunter.catcher.Verdict
import dev.referralhunter.catcher.findLinks
import dev.referralhunter.catcher.guideIn

class PostActions(
    val openLink: (Link) -> Unit = {},
    val copyLink: (Link) -> Unit = {},
    val copyCode: (String) -> Unit = {},
    val openSource: () -> Unit = {},
    val copyText: () -> Unit = {},
    val delete: () -> Unit = {},
)

/** Карточка поста. [sourceLabel] говорит, что именно откроется: сам пост, профиль или поиск. */
@Composable
fun PostSheet(entry: Entry, pictures: Pictures, now: Long, sourceLabel: String, actions: PostActions) {
    val colors = MaterialTheme.colorScheme
    val hasFind = entry.links.any { it.complete } || entry.verdict?.codes?.isNotEmpty() == true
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
            val guide = remember(entry.id) { guideFor(entry.text, entry.verdict) }
            val message = guide?.before ?: if (entry.textIsCut) entry.message.withDots() else entry.message
            if (message.isNotBlank()) {
                SelectionContainer {
                    Text(message, style = MaterialTheme.typography.bodyLarge)
                }
            }
            val space = Modifier.padding(top = 16.dp)
            val verdict = entry.verdict?.takeIf { it.isAboutOffer }
            verdict?.let { VerdictText(it.title, it.explanation, space) }
            Finds(entry.links, verdict, now - entry.capture.postedAt, actions.openLink, actions.copyLink, actions.copyCode, space)
            guide?.let {
                Steps(it, actions.openLink, Modifier.padding(top = 24.dp))
                val after = if (entry.textIsCut) it.after.withDots() else it.after
                if (after.isNotBlank()) SelectionContainer { Text(after, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 12.dp)) }
            }
            if (!hasFind) {
                Button(
                    onClick = actions.openSource,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().padding(top = 20.dp).heightIn(min = 54.dp),
                ) { Text(sourceLabel, style = MaterialTheme.typography.labelLarge) }
            }
        }
        Row(Modifier.padding(horizontal = 8.dp)) {
            if (hasFind) Action(Icons.Open, sourceLabel, Modifier.weight(1f), actions.openSource)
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

/** Промокоды и ссылки большими пластинами. */
@Composable
fun Finds(
    links: List<Link>,
    verdict: Verdict?,
    age: Long,
    openLink: (Link) -> Unit,
    copyLink: (Link) -> Unit,
    copyCode: (String) -> Unit,
    modifier: Modifier,
) {
    val codes = verdict?.codes.orEmpty()
    codes.forEachIndexed { index, code ->
        val (link, ready) = verdict?.codeLinks?.get(code) to (verdict?.isReady == true)
        if (codes.size == 1) {
            CodeCard(code, link, ready, age, openLink, { copyCode(code) }, modifier)
        } else {
            val space = if (index == 0) modifier else Modifier.padding(top = 8.dp)
            CodePlate(code, link, ready, age, openLink, { copyCode(code) }, space, copyToo = true)
        }
    }
    links.forEach { link ->
        val ready = verdict?.isReady(link) == true
        if (link.complete) {
            LinkCard(link, ready, age, { openLink(link) }, { copyLink(link) }, modifier)
        } else {
            LinkPlate(link, ready, direct = false, age, { openLink(link) }, modifier)
        }
    }
}

/** Инструкция из поста. В обходе правил шагов не выделяем: он остаётся просто текстом. */
fun guideFor(text: String, verdict: Verdict?): Guide? =
    if (verdict == null || !verdict.isAboutOffer || verdict.priority == Priority.RISKY) null else guideIn(text, verdict.codes)

/** Шаги по порядку. У шага с официальной ссылкой есть своя кнопка. */
@Composable
fun Steps(guide: Guide, openLink: (Link) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("По шагам", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        guide.steps.forEachIndexed { index, step ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${index + 1}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.widthIn(min = 20.dp))
                Column(Modifier.weight(1f)) {
                    SelectionContainer { Text(step, style = MaterialTheme.typography.bodyLarge) }
                    findLinks(step).filter { it.service != null && it.complete }.forEach { link ->
                        PlainButton("Открыть ${link.host}") { openLink(link) }
                    }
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
