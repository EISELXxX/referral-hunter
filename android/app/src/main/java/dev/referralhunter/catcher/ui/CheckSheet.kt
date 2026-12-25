package dev.referralhunter.catcher.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.referralhunter.catcher.Link
import dev.referralhunter.catcher.answerTo

class CheckActions(val openLink: (Link) -> Unit = {}, val copy: (String) -> Unit = {})

/** Ответ на текст из другого приложения: сначала решение, потом ссылки, в конце сам текст. */
@Composable
fun CheckSheet(text: String, actions: CheckActions, fromPicture: Boolean = false, notes: List<String> = emptyList()) {
    val answer = remember(text) { answerTo(text, fromPicture) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Edge).padding(bottom = 28.dp)) {
        VerdictText(answer.title, answer.reasons + notes)
        Finds(
            answer.links, answer.verdict, age = 0, actions.openLink,
            copyLink = { actions.copy(it.url) }, copyCode = actions.copy, Modifier.padding(top = 16.dp),
        )
        val guide = remember(text) { guideFor(text, answer.verdict) }
        guide?.let { Steps(it, actions.openLink, Modifier.padding(top = 24.dp)) }
        // Шаги уже показаны, остаётся текст вокруг них: там бывает срок.
        val rest = guide?.let { "${it.before}\n${it.after}" } ?: text
        if (rest.isNotBlank()) {
            Text(
                rest.trim(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

/** Снимки читаются несколько секунд. */
@Composable
fun ReadingSheet(number: Int, count: Int) = Column(Modifier.fillMaxWidth().padding(horizontal = Edge).padding(bottom = 28.dp)) {
    VerdictText("Читаю снимки", listOf("$number из $count"))
    LinearProgressIndicator(
        color = MaterialTheme.colorScheme.onSurface,
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
    )
}

@Composable
fun UnreadSheet(count: Int) = Column(Modifier.fillMaxWidth().padding(horizontal = Edge).padding(bottom = 28.dp)) {
    VerdictText(
        if (count == 1) "Снимок не прочитался" else "Снимки не прочитались",
        listOf("скопируй текст комментариев и проверь его"),
    )
}
