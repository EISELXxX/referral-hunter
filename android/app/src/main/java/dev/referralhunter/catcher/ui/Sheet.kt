package dev.referralhunter.catcher.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch

/** Нижняя панель. [content] получает функцию, которая плавно её закрывает. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onClosed: () -> Unit, content: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onClosed, sheetState = sheet) {
        content { scope.launch { sheet.hide() }.invokeOnCompletion { onClosed() } }
    }
}
