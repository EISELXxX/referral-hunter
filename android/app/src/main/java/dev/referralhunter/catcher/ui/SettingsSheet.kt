package dev.referralhunter.catcher.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.referralhunter.catcher.BlogCheck

class SettingsActions(
    val setLinkAlerts: (Boolean) -> Unit = {},
    val setBlogs: (Boolean) -> Unit = {},
    val openAccess: () -> Unit = {},
    val openAppInfo: () -> Unit = {},
    val export: () -> Unit = {},
    val clear: () -> Unit = {},
)

@Composable
fun SettingsSheet(state: FeedState, version: String, actions: SettingsActions) {
    val colors = MaterialTheme.colorScheme
    var confirmClear by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        Text(
            "Настройки",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(horizontal = Edge).padding(bottom = 8.dp).semantics { heading() },
        )
        Toggle("Уведомлять о раздачах", null, state.linkAlerts, actions.setLinkAlerts)
        Toggle("Читать блоги сервисов", if (state.blogs) aboutCheck(state.blogCheck, state.now) else null, state.blogs, actions.setBlogs)
        Setting("Доступ к уведомлениям", if (state.hasAccess) "Включён" else "Выключен", actions.openAccess)
        Setting(
            "Работа в фоне",
            if (state.runsInBackground) "Без ограничений" else "Android может остановить приложение",
            actions.openAppInfo,
        )
        if (state.entries.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(horizontal = Edge, vertical = 8.dp), color = colors.outlineVariant)
            Setting("Сохранить все посты в файл", onClick = actions.export)
            Setting("Удалить все посты", onClick = { confirmClear = true })
        }
        Text(
            "Версия $version",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Edge).padding(top = 12.dp),
        )
    }
    if (confirmClear) {
        ConfirmClear(
            onConfirm = { confirmClear = false; actions.clear() },
            onDismiss = { confirmClear = false },
        )
    }
}

private fun aboutCheck(check: BlogCheck?, now: Long): String = when {
    check == null -> "Ещё не проверялись"
    check.failed == 0 -> "Проверены ${dateAndTime(check.at, now)}"
    else -> "Не ответили ${check.failed} из ${check.total}, ${dateAndTime(check.at, now)}"
}

@Composable
private fun Toggle(label: String, value: String?, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier
        .fillMaxWidth()
        .toggleable(on, role = Role.Switch, onValueChange = onChange)
        .heightIn(min = 60.dp)
        .padding(horizontal = Edge, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) { LabelAndValue(label, value) }
    Switch(on, onCheckedChange = null)
}

@Composable
private fun LabelAndValue(label: String, value: String?) {
    Text(label, style = MaterialTheme.typography.bodyLarge)
    if (value != null) {
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Setting(label: String, value: String? = null, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = if (value == null) 52.dp else 60.dp)
            .padding(horizontal = Edge, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        LabelAndValue(label, value)
    }
}

@Composable
private fun ConfirmClear(onConfirm: () -> Unit, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Удалить все посты?", style = MaterialTheme.typography.headlineSmall) },
    text = { Text("Восстановить их не получится.", style = MaterialTheme.typography.bodyLarge) },
    confirmButton = { TextButton(onClick = onConfirm) { Text("Удалить", style = MaterialTheme.typography.labelLarge) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена", style = MaterialTheme.typography.labelLarge) } },
)
