package incident.client.statistics.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import incident.client.core.designsystem.components.LoadingOverlay
import incident.client.core.designsystem.components.LocalToaster
import incident.client.core.designsystem.icons.WarningFilledIcon
import incident.client.core.designsystem.theme.ErrorColor
import incident.client.core.util.currentLanguage
import incident.client.incidents.ui.IncidentDisplayHelper
import incident.client.incidents.ui.IncidentDisplayHelper.formatCategoryText
import incident.client.incidents.ui.IncidentDisplayHelper.formatPriorityText
import incident.client.incidents.ui.IncidentDisplayHelper.formatStatusText
import incident.client.navigation.BottomNavBar
import incident.client.navigation.IncidentListKey
import incident.client.navigation.IncidentMapKey
import incident.client.navigation.MyIncidentListKey
import incident.client.navigation.StatisticsKey
import incident.client.navigation.UserManagementKey
import incident.client.resources.*
import incident.client.users.ui.color
import incident.core.incidents.IncidentStatistics
import incident.core.incidents.CategoryCount
import incident.core.incidents.DayCount
import incident.core.incidents.PriorityCount
import incident.core.incidents.StatusCount
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.time.Clock
import kotlin.time.Duration
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Single-hue series color for magnitude bars (one entity type per chart, so no legend needed). */
private val SeriesBlue = Color(0xFF257DE0)

/** Corner radius for the data end of bars and for the status split bar. */
private val BarCorner = 4.dp

/**
 * Statistics tab for OFFICIAL and ADMIN users: KPI tiles (total, open, overdue, average
 * resolution time) and charts by status, per day (last [IncidentStatistics.DAYS_IN_TREND] days),
 * by category and by priority.
 *
 * Figures are computed client-side with [IncidentStatistics] from all incidents held by
 * [StatisticsViewModel], which loads them all from the server each time the screen is shown. An unauthorized response redirects to the user's
 * own incident list; the bottom bar switches between the management tabs.
 */
@Composable
fun StatisticsScreen(
    onNavigateToIncidentList: () -> Unit,
    onNavigateToIncidentMap: () -> Unit,
    onNavigateToUserManagement: () -> Unit,
    onNavigateToMyIncidentList: () -> Unit,
    viewModel: StatisticsViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val language = currentLanguage()
    val toaster = LocalToaster.current

    LaunchedEffect(uiState.toastMessage) {
        uiState.toastMessage?.let { message ->
            toaster.show(message.resolve())
            viewModel.clearToastMessage()
        }
    }

    // Reload from the server each time the screen is shown, so the numbers are current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshIncidents()
    }

    LaunchedEffect(uiState.unauthorizedState) {
        if (uiState.unauthorizedState) {
            onNavigateToMyIncidentList()
        }
    }

    // Recomputed only when the incident list changes; "now" drives the overdue count and day window.
    val statistics = remember(uiState.allIncidents) {
        val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        IncidentStatistics.from(uiState.allIncidents, now)
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            BottomNavBar(
                currentKey = StatisticsKey,
                userRole = uiState.userRole,
                onNavigateTo = { route ->
                    when (route) {
                        IncidentListKey -> onNavigateToIncidentList()
                        IncidentMapKey -> onNavigateToIncidentMap()
                        UserManagementKey -> onNavigateToUserManagement()
                        MyIncidentListKey -> onNavigateToMyIncidentList()
                        else -> {}
                    }
                }
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            StatisticsContent(
                statistics = statistics,
                showEmptyState = !isLoading && uiState.allIncidents.isEmpty(),
                analysis = uiState.analysis,
                onAnalyse = { viewModel.analyse(language) }
            )
            LoadingOverlay(isLoading = isLoading)
        }
    }
}

/**
 * Scrollable body of the statistics screen. When [showEmptyState] is true (loading finished and
 * there are no incidents) only the title and a "no data" message are shown.
 */
@Composable
private fun StatisticsContent(
    statistics: IncidentStatistics,
    showEmptyState: Boolean,
    analysis: AnalysisState,
    onAnalyse: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = stringResource(Res.string.statistics),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        if (showEmptyState) {
            Text(
                text = stringResource(Res.string.stat_no_data),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@Column
        }

        KpiGrid(statistics)

        AnalysisCard(state = analysis, onAnalyse = onAnalyse)

        ChartCard(title = stringResource(Res.string.stat_by_status)) {
            StatusSplit(
                parts = statistics.byStatus.map { part ->
                    StatusPart(formatStatusText(part.status), part.count, IncidentDisplayHelper.getStatusColor(part.status))
                },
                total = statistics.total
            )
        }

        ChartCard(title = stringResource(Res.string.stat_per_day, IncidentStatistics.DAYS_IN_TREND)) {
            DailyColumnChart(days = statistics.perDay)
        }

        ChartCard(title = stringResource(Res.string.stat_by_category)) {
            HorizontalBarList(rows = statistics.byCategory.map { BarRow(formatCategoryText(it.category), it.count) })
        }

        ChartCard(title = stringResource(Res.string.stat_by_priority)) {
            HorizontalBarList(rows = statistics.byPriority.map { BarRow(formatPriorityText(it.priority), it.count) })
        }
    }
}

// ---------------------------------------------------------------------------------------------
// KPI tiles
// ---------------------------------------------------------------------------------------------

/**
 * 2x2 grid of KPI tiles: total, open (unresolved), overdue (unresolved past due date, with a
 * warning icon when > 0) and average resolution time.
 */
@Composable
private fun KpiGrid(statistics: IncidentStatistics) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile(stringResource(Res.string.stat_total), statistics.total.toString(), Modifier.weight(1f))
            StatTile(stringResource(Res.string.stat_open), statistics.open.toString(), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile(
                label = stringResource(Res.string.stat_overdue),
                value = statistics.overdue.toString(),
                modifier = Modifier.weight(1f),
                showWarning = statistics.overdue > 0
            )
            StatTile(
                label = stringResource(Res.string.stat_avg_resolution),
                value = formatDuration(statistics.averageResolutionTime),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * Single KPI tile with a small label above a large value.
 *
 * @param showWarning Adds a warning icon before the label (used for a non-zero overdue count).
 */
@Composable
private fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    showWarning: Boolean = false
) {
    CardSurface(modifier = modifier) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showWarning) {
                    // Warning state is carried by icon + label, never by color alone.
                    Icon(
                        imageVector = WarningFilledIcon,
                        contentDescription = null,
                        tint = ErrorColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Chart building blocks
// ---------------------------------------------------------------------------------------------

/** Shared rounded, outlined surface used by KPI tiles and chart cards for a consistent look. */
@Composable
private fun CardSurface(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        content = content
    )
}

/** Full-width card with a title above an arbitrary chart [content]. */
@Composable
private fun ChartCard(title: String, content: @Composable () -> Unit) {
    CardSurface(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

/** One status segment for [StatusSplit]: translated label, incident count and status color. */
private data class StatusPart(val label: String, val count: Int, val color: Color)

/**
 * Part-to-whole: a thin segmented bar with the figures listed beside it.
 * Segments are separated by a 2dp surface gap; the legend rows carry name, count and share.
 * Statuses with a count of 0 are left out of the bar but still listed in the legend.
 */
@Composable
private fun StatusSplit(parts: List<StatusPart>, total: Int) {
    val visible = parts.filter { it.count > 0 }
    if (visible.isNotEmpty()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp)
                .clip(RoundedCornerShape(BarCorner)),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            visible.forEach { part ->
                Box(
                    modifier = Modifier
                        .weight(part.count.toFloat())
                        .fillMaxHeight()
                        .background(part.color)
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        parts.forEach { part ->
            val percent = if (total == 0) 0 else (part.count * 100f / total).roundToInt()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(part.color)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = part.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${part.count}  ($percent%)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Horizontal bars on one shared baseline, one hue, value printed at the end of each row.
 * Bars have a 4dp rounded data-end and a square end at the baseline.
 * Bar lengths are scaled relative to the largest value in [rows].
 */
private data class BarRow(val label: String, val count: Int)

@Composable
private fun HorizontalBarList(rows: List<BarRow>) {
    val max = rows.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { row ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.semantics(mergeDescendants = true) {}
            ) {
                Text(
                    text = row.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(116.dp)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(20.dp)
                ) {
                    if (row.count > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(row.count.toFloat() / max)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(topEnd = BarCorner, bottomEnd = BarCorner))
                                .background(SeriesBlue)
                        )
                    }
                }
                Text(
                    text = row.count.toString(),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(36.dp)
                )
            }
        }
    }
}

/**
 * Column chart for reports per day. Tap a column (the whole slot is the hit target) to read its value.
 * Tapping the selected column again clears the selection; other columns are dimmed while one is
 * selected. The canvas exposes all values as a content description for screen readers.
 */
@Composable
private fun DailyColumnChart(days: List<DayCount>) {
    var selectedIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    val max = days.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val selected = selectedIndex?.let { days.getOrNull(it) }

    val summary = days.joinToString { "${formatShortDate(it.date)}: ${it.count}" }

    Text(
        text = if (selected != null) {
            stringResource(Res.string.stat_per_day_selected, formatShortDate(selected.date), selected.count)
        } else {
            stringResource(Res.string.stat_per_day_hint)
        },
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = if (selected != null) FontWeight.SemiBold else FontWeight.Normal,
        color = if (selected != null) MaterialTheme.colorScheme.onSurface
        else MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(12.dp))

    // Measured width of the Y-axis label column (incl. its end padding), so the X-axis labels
    // below start exactly at the chart's left edge whatever the width of the max label.
    var yAxisWidthPx by remember { mutableIntStateOf(0) }
    val yAxisWidth = with(LocalDensity.current) { yAxisWidthPx.toDp() }

    Row {
        // Y-axis labels: max at the top, 0 at the baseline.
        Column(
            modifier = Modifier
                .onSizeChanged { yAxisWidthPx = it.width }
                .height(160.dp)
                .padding(end = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End
        ) {
            AxisLabel(max.toString())
            AxisLabel("0")
        }

        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(160.dp)
                .semantics { contentDescription = summary }
                .pointerInput(days.size) {
                    detectTapGestures { offset ->
                        val slot = size.width.toFloat() / days.size
                        val index = (offset.x / slot).toInt().coerceIn(0, days.lastIndex)
                        selectedIndex = if (selectedIndex == index) null else index
                    }
                }
        ) {
            val gap = 4.dp.toPx()
            val slot = size.width / days.size
            val barWidth = slot - gap
            val corner = CornerRadius(BarCorner.toPx())

            // Recessive grid: top line at max, baseline at 0.
            val stroke = 1.dp.toPx()
            drawLine(gridColor, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = stroke)
            drawLine(gridColor, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = stroke)

            days.forEachIndexed { index, day ->
                val count = day.count
                if (count == 0) return@forEachIndexed
                val barHeight = size.height * count / max
                val left = index * slot + gap / 2
                val top = size.height - barHeight
                val path = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = left,
                            top = top,
                            right = left + barWidth,
                            bottom = size.height,
                            topLeftCornerRadius = corner,
                            topRightCornerRadius = corner,
                            bottomRightCornerRadius = CornerRadius.Zero,
                            bottomLeftCornerRadius = CornerRadius.Zero
                        )
                    )
                }
                val dimmed = selectedIndex != null && selectedIndex != index
                drawPath(path, SeriesBlue.copy(alpha = if (dimmed) 0.35f else 1f))
            }
        }
    }

    // X-axis: first and last day only, to avoid crowding. Indented by the Y-axis column's width.
    Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Spacer(Modifier.width(yAxisWidth))
        days.firstOrNull()?.let { AxisLabel(formatShortDate(it.date)) }
        Spacer(Modifier.weight(1f))
        days.lastOrNull()?.let { AxisLabel(formatShortDate(it.date)) }
    }
}

/** Small muted text used for chart axis labels. */
@Composable
private fun AxisLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

// ---------------------------------------------------------------------------------------------
// Formatting
// ---------------------------------------------------------------------------------------------

/** Formats a date as `dd-MM` (e.g. `04-12`) for compact chart labels. */
private fun formatShortDate(date: LocalDate): String =
    "${date.day.toString().padStart(2, '0')}-${date.month.number.toString().padStart(2, '0')}"

/**
 * Formats the average resolution time as a localized, human-readable string: "under a minute",
 * whole minutes below an hour, fractional hours below 48 hours, otherwise fractional days.
 * Returns a dash when there are no resolved incidents ([duration] is null).
 */
/**
 * Formats a non-negative [value] with one decimal, using a decimal comma for Dutch and a point
 * otherwise (Compose resources only substitute `%1$s`/`%1$d`, so this replaces the former `%.1f`).
 */
@Composable
private fun formatOneDecimal(value: Double): String {
    val tenths = (value * 10).roundToLong()
    val separator = if (currentLanguage() == "nl") "," else "."
    return "${tenths / 10}$separator${abs(tenths % 10)}"
}

@Composable
private fun formatDuration(duration: Duration?): String {
    if (duration == null) return "–"
    val minutes = duration.inWholeMinutes
    return when {
        minutes < 1 -> stringResource(Res.string.stat_duration_under_minute)
        minutes < 60 -> stringResource(Res.string.stat_duration_minutes, minutes.toInt())
        minutes < 48 * 60 -> stringResource(Res.string.stat_duration_hours, formatOneDecimal(minutes / 60.0))
        else -> stringResource(Res.string.stat_duration_days, formatOneDecimal(minutes / (60.0 * 24)))
    }
}


/**
 * The analysis of the figures by the AI assistant (Claude, via the server). Only made when the
 * official asks for it, because the figures are sent to an external service.
 */
@Composable
private fun AnalysisCard(state: AnalysisState, onAnalyse: () -> Unit) {
    ChartCard(title = stringResource(Res.string.analysis_title)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (state) {
                AnalysisState.Idle -> {
                    Text(
                        text = stringResource(Res.string.analysis_intro),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = onAnalyse) { Text(stringResource(Res.string.analysis_button)) }
                }

                AnalysisState.Loading -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        text = stringResource(Res.string.analysis_loading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                is AnalysisState.Done -> {
                    Text(
                        text = state.response.analysis,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val time = state.response.generatedAt.let {
                        "${it.hour.toString().padStart(2, '0')}:${it.minute.toString().padStart(2, '0')}"
                    }
                    Text(
                        text = stringResource(Res.string.analysis_ai_note, time),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = onAnalyse) { Text(stringResource(Res.string.analysis_again)) }
                }

                is AnalysisState.Failed -> {
                    Text(
                        text = state.message.asString(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = onAnalyse) { Text(stringResource(Res.string.analysis_again)) }
                }
            }
        }
    }
}
