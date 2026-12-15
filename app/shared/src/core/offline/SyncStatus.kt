package incident.client.core.offline

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import incident.client.core.util.UiText
import incident.client.resources.*
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.stringResource

/**
 * A thin bar above the screens: offline (the app shows the local copy), and/or how many offline
 * changes still have to be sent. Not shown when online with nothing waiting.
 */
@Composable
fun SyncStatusBanner(offline: Boolean, pendingChanges: Int, modifier: Modifier = Modifier) {
    if (!offline && pendingChanges == 0) return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(if (offline) Color(0xFF374151) else Color(0xFF1D4ED8))
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (offline) {
            Text(stringResource(Res.string.offline_banner), color = Color.White, fontSize = 13.sp)
        }
        if (pendingChanges > 0) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!offline) CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 2.dp, color = Color.White)
                Text(
                    text = stringResource(if (offline) Res.string.pending_changes else Res.string.pending_changes_sending, pendingChanges),
                    color = Color.White,
                    fontSize = 13.sp
                )
            }
        }
    }
}

private val noticeJson = Json { ignoreUnknownKeys = true }

/** The offline changes that were not applied when synchronising (conflicts, refusals), until dismissed. */
@Composable
fun SyncNoticesDialog(notices: List<String>, onDismiss: () -> Unit) {
    if (notices.isEmpty()) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.sync_notices_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                notices.forEach { stored ->
                    val text = runCatching { noticeJson.decodeFromString(UiText.serializer(), stored) }.getOrNull()
                    if (text != null) Text("• " + text.asString(), fontSize = 14.sp)
                }
                Text(stringResource(Res.string.sync_notices_hint), fontSize = 13.sp, color = Color(0xFF6B7280))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.ok)) } }
    )
}

/** Asks whether to log out although offline changes were not sent yet (they would be removed). */
@Composable
fun LogoutWithPendingChangesDialog(pendingChanges: Int, onConfirm: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(Res.string.logout_pending_title)) },
        text = { Text(stringResource(Res.string.logout_pending_text, pendingChanges)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(Res.string.logout_pending_confirm), color = Color(0xFFDC2626)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(Res.string.cancel)) } }
    )
}
