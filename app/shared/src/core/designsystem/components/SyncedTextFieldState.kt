package incident.client.core.designsystem.components

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collect

@Composable
fun rememberSyncedTextFieldState(value: String, onValueChange: (String) -> Unit): TextFieldState {
    val state = rememberTextFieldState(initialText = value)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    var lastReportedValue by remember { mutableStateOf(value) }

    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect {
            lastReportedValue = it
            currentOnValueChange(it)
        }
    }
    LaunchedEffect(value) {
        if (value != lastReportedValue && value != state.text.toString()) {
            state.setTextAndPlaceCursorAtEnd(value)
        }
    }

    return state
}