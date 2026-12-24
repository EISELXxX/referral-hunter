package dev.referralhunter.catcher.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.referralhunter.catcher.Link

/** Первый запуск: без доступа к уведомлениям приложение бесполезно, поэтому просим только его. */
@Composable
fun SetupScreen(onGrant: () -> Unit, onAppSettings: () -> Unit) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Scaffold { insets ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(insets)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 32.dp),
        ) {
            Text("Лови ссылки из Threads и X", style = MaterialTheme.typography.headlineLarge)
            Text(
                "Когда придёт уведомление со ссылкой, здесь появится такой талон:",
                style = MaterialTheme.typography.bodyLarge,
                color = quiet,
                modifier = Modifier.padding(top = 12.dp, bottom = 16.dp),
            )
            Ticket(Link("", "claude.ai", "/referral/пример", true), onClick = null)
            Text(
                "Приложение сохраняет уведомления только от Threads и X. " +
                    "Доступа в интернет у него нет, записи остаются в телефоне.",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(top = 24.dp),
            )
            Button(
                onClick = onGrant,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 28.dp).heightIn(min = 56.dp),
            ) { Text("Разрешить читать уведомления", style = MaterialTheme.typography.labelLarge) }
            Text(
                "Android не даёт включить доступ? Открой настройки приложения, нажми три точки " +
                    "вверху и выбери «Разрешить ограниченные настройки».",
                style = MaterialTheme.typography.bodyMedium,
                color = quiet,
                modifier = Modifier.padding(top = 24.dp),
            )
            TextButton(
                onClick = onAppSettings,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            ) { Text("Открыть настройки приложения", style = MaterialTheme.typography.labelLarge) }
        }
    }
}
