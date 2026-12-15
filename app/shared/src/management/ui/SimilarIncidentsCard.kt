package incident.client.management.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import incident.client.incidents.ui.IncidentDisplayHelper.formatCategoryText
import incident.client.incidents.ui.IncidentDisplayHelper.formatDateForDisplay
import incident.client.incidents.ui.IncidentDisplayHelper.formatStatusText
import incident.client.incidents.ui.IncidentDisplayHelper.getStatusColor
import incident.client.resources.*
import incident.core.ai.SimilarIncidentResponse
import org.jetbrains.compose.resources.stringResource

/**
 * Incidents about the same problem, as found by the AI assistant on the server. Shown on the
 * official's incident detail screen; hidden while nothing was asked ([SimilarIncidentsState.Idle]).
 */
@Composable
fun SimilarIncidentsCard(
    state: SimilarIncidentsState,
    onIncidentClick: (Long) -> Unit
) {
    if (state is SimilarIncidentsState.Idle) return

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(Res.string.similar_incidents_title),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF6B7280),
                letterSpacing = 0.8.sp
            )

            when (state) {
                SimilarIncidentsState.Loading -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(stringResource(Res.string.similar_incidents_searching), fontSize = 14.sp, color = Color(0xFF6B7280))
                }

                is SimilarIncidentsState.Failed ->
                    Text(state.message.asString(), fontSize = 14.sp, color = Color(0xFF6B7280))

                is SimilarIncidentsState.Loaded -> {
                    if (state.incidents.isEmpty()) {
                        Text(stringResource(Res.string.similar_incidents_none), fontSize = 14.sp, color = Color(0xFF6B7280))
                    } else {
                        state.incidents.forEach { similar ->
                            SimilarIncidentRow(similar, onClick = { onIncidentClick(similar.id) })
                        }
                    }
                    // the matches are a suggestion: the official decides
                    Text(
                        text = stringResource(Res.string.similar_incidents_ai_note),
                        fontSize = 12.sp,
                        color = Color(0xFF9CA3AF)
                    )
                }

                SimilarIncidentsState.Idle -> Unit
            }
        }
    }
}

@Composable
private fun SimilarIncidentRow(similar: SimilarIncidentResponse, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFFF9FAFB),
        border = BorderStroke(1.dp, Color(0xFFE5E7EB))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "#${similar.id} · ${formatCategoryText(similar.category)}",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF111827)
                )
                Text(
                    text = formatStatusText(similar.status),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = getStatusColor(similar.status)
                )
            }
            Text(
                text = similar.reason,
                fontSize = 14.sp,
                color = Color(0xFF374151),
                lineHeight = 20.sp
            )
            Text(
                text = "“${similar.description}”",
                fontSize = 13.sp,
                color = Color(0xFF6B7280),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(
                    Res.string.similar_incident_meta,
                    formatDistance(similar.distanceMeters),
                    formatDateForDisplay(similar.createdAt)
                ),
                fontSize = 12.sp,
                color = Color(0xFF9CA3AF)
            )
        }
    }
}

private fun formatDistance(meters: Int): String =
    if (meters < 1_000) "$meters m" else "${meters / 1_000},${(meters % 1_000) / 100} km"
