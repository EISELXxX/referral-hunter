package dev.referralhunter.catcher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import dev.referralhunter.catcher.ui.CatcherTheme
import dev.referralhunter.catcher.ui.CheckActions
import dev.referralhunter.catcher.ui.CheckSheet
import dev.referralhunter.catcher.ui.ReadingSheet
import dev.referralhunter.catcher.ui.Sheet
import dev.referralhunter.catcher.ui.UnreadSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Проверяет текст или снимки экрана из другого приложения: «Поделиться» или меню выделенного текста.
 * Открывается поверх него.
 */
class CheckActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val pictures = pictures()
        val text = listOf(Intent.EXTRA_TEXT, Intent.EXTRA_PROCESS_TEXT)
            .firstNotNullOfOrNull { intent.getCharSequenceExtra(it) }?.toString().orEmpty()
        val actions = CheckActions(
            openLink = { if (!openInBrowser(it.url)) say(NO_BROWSER) },
            copy = { if (!copyText(it)) say(COPIED) },
        )
        setContent {
            CatcherTheme {
                Sheet(onClosed = ::finish) {
                    if (pictures.isEmpty()) CheckSheet(text, actions) else CheckPictures(pictures, actions)
                }
            }
        }
    }

    private fun pictures(): List<Uri> = when {
        intent.type?.startsWith("image/") != true -> emptyList()
        intent.action == Intent.ACTION_SEND_MULTIPLE ->
            IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        else -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
    }

    @Composable
    private fun CheckPictures(all: List<Uri>, actions: CheckActions) {
        val pictures = all.take(MAX_PICTURES)
        var number by remember { mutableIntStateOf(1) }
        var read by remember { mutableStateOf<PictureText?>(null) }
        LaunchedEffect(Unit) {
            read = withContext(Dispatchers.IO) {
                runCatching { openReader(applicationContext).use { reader -> readPictures(applicationContext, pictures, reader) { number = it } } }
                    .getOrElse { PictureText("", unread = pictures.size) }
            }
        }
        val result = read
        when {
            result == null -> ReadingSheet(number, pictures.size)
            result.unread == pictures.size -> UnreadSheet(pictures.size)
            else -> CheckSheet(
                result.text, actions, fromPicture = true,
                notes = listOfNotNull(
                    "не прочиталось снимков: ${result.unread}".takeIf { result.unread > 0 },
                    "прочитаны только первые $MAX_PICTURES снимков".takeIf { all.size > MAX_PICTURES },
                ),
            )
        }
    }

    private fun say(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    companion object {
        /** Тесты подставляют свой: настоящий работает только на телефоне. */
        var openReader: (Context) -> TextReader = ::Tesseract
    }
}
