package incident.core.incidents

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import kotlin.time.Duration

data class StatusCount(val status: Status, val count: Int)

data class CategoryCount(val category: Category, val count: Int)

data class PriorityCount(val priority: Priority, val count: Int)

data class DayCount(val date: LocalDate, val count: Int)

/**
 * Aggregated figures for the statistics screen (OFFICIAL / ADMIN).
 * Pure data computed from the incident list, so it is unit-testable; shared by the app (statistics
 * screen) and the server (input for the AI analysis).
 */
data class IncidentStatistics(
    /** Number of incidents in the input list. */
    val total: Int,
    /** Incidents whose status is not RESOLVED. */
    val open: Int,
    /** Open incidents whose `dueAt` lies before `now`. */
    val overdue: Int,
    /** Mean of (completedAt - createdAt) over resolved incidents; null when none qualify. */
    val averageResolutionTime: Duration?,
    /** Count per [Status], in enum order (zero counts included). */
    val byStatus: List<StatusCount>,
    /** Count per [Category], largest first (zero counts included). */
    val byCategory: List<CategoryCount>,
    /** Count per [Priority], in enum order (zero counts included). */
    val byPriority: List<PriorityCount>,
    /** Incidents created per day for the last [DAYS_IN_TREND] days, oldest first, ending today. */
    val perDay: List<DayCount>
) {
    companion object {
        /** Length of the "created per day" trend window, including today. */
        const val DAYS_IN_TREND = 14

        /**
         * Computes all statistics from [incidents] in one pass per figure.
         * Resolution times are only counted for RESOLVED incidents with a `completedAt`,
         * and negative durations (inconsistent data) are ignored.
         *
         * @param now current local date-time, used for "overdue" and for the per-day window.
         */
        fun from(incidents: List<IncidentResponse>, now: LocalDateTime): IncidentStatistics {
            val unresolved = incidents.filter { it.status != Status.RESOLVED }

            // Server sends local date-times; both ends use the same zone, so UTC is fine for a difference.
            val resolutionTimes = incidents.mapNotNull { incident ->
                val completedAt = incident.completedAt
                if (incident.status == Status.RESOLVED && completedAt != null) {
                    completedAt.toInstant(TimeZone.UTC) - incident.createdAt.toInstant(TimeZone.UTC)
                } else null
            }.filter { it.isPositive() || it == Duration.ZERO }

            val averageResolution = if (resolutionTimes.isEmpty()) null
            else resolutionTimes.reduce { acc, d -> acc + d } / resolutionTimes.size

            val today = now.date
            val countsByDate = incidents.groupingBy { it.createdAt.date }.eachCount()
            val perDay = (DAYS_IN_TREND - 1 downTo 0).map { daysAgo ->
                val date = today.minus(DatePeriod(days = daysAgo))
                DayCount(date, countsByDate[date] ?: 0)
            }

            return IncidentStatistics(
                total = incidents.size,
                open = unresolved.size,
                overdue = unresolved.count { it.dueAt < now },
                averageResolutionTime = averageResolution,
                // Natural order for status and priority; categories ranked largest first.
                byStatus = Status.entries.map { s -> StatusCount(s, incidents.count { it.status == s }) },
                byCategory = Category.entries
                    .map { c -> CategoryCount(c, incidents.count { it.category == c }) }
                    .sortedByDescending { it.count },
                byPriority = Priority.entries.map { p -> PriorityCount(p, incidents.count { it.priority == p }) },
                perDay = perDay
            )
        }
    }
}
