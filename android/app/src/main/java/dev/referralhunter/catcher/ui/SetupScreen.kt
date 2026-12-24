package dev.referralhunter.catcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.referralhunter.catcher.R
import kotlinx.coroutines.delay

/** Первый запуск. Без доступа к уведомлениям приложению нечего показывать, поэтому просим только его. */
@Composable
fun SetupScreen(onGrant: () -> Unit, onAppInfo: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    StatusBarIcons(dark = colors.background.luminance() > 0.5f)
    Surface(Modifier.fillMaxSize(), color = colors.background) { SetupSteps(onGrant, onAppInfo) }
}

@Composable
private fun SetupSteps(onGrant: () -> Unit, onAppInfo: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Edge, vertical = 32.dp),
    ) {
        Text("Нужен доступ к уведомлениям".glued(), style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
        Text(
            "Приложение читает уведомления Threads и X, остальные пропускает. Выхода в интернет у него нет, всё остаётся на телефоне.".glued(),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(top = 14.dp),
        )
        SwitchToFind(Modifier.padding(top = 28.dp))
        Button(
            onClick = onGrant,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().padding(top = 28.dp).heightIn(min = 54.dp),
        ) { Text("Открыть настройки", style = MaterialTheme.typography.labelLarge) }

        Text("Переключатель не нажимается?", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 40.dp))
        Text(
            "Открой сведения о приложении, нажми ⋮ в правом верхнем углу и разреши ограниченные настройки.".glued(),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        PlainButton("Сведения о приложении", onClick = onAppInfo)
    }
}

/** Строка, которую нужно найти в настройках Android, и что с ней сделать. */
@Composable
private fun SwitchToFind(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    var on by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(900)
        on = true
    }
    Row(
        modifier
            .fillMaxWidth()
            .background(colors.surfaceVariant, RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp, vertical = 18.dp)
            .clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppMark(44.dp)
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Switch(on, onCheckedChange = null)
    }
}
