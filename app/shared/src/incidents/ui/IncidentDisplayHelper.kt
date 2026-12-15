package incident.client.incidents.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import incident.client.resources.*
import incident.core.incidents.Category
import incident.core.incidents.Priority
import incident.core.incidents.Status
import incident.core.users.Role
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

object IncidentDisplayHelper {
    fun getStatusColor(status: Status): Color {
        return when (status) {
            Status.REPORTED -> Color(0xFFFFC107)
            Status.ASSIGNED -> Color(0xFFFF6B35)
            Status.RESOLVED -> Color(0xFF4CAF50)
        }
    }

    // Server timestamps are UTC
    fun formatDateForDisplay(dateTime: LocalDateTime): String {
        val local = dateTime.toInstant(TimeZone.UTC).toLocalDateTime(TimeZone.currentSystemDefault())
        val day = local.date.day.toString().padStart(2, '0')
        val month = local.date.month.number.toString().padStart(2, '0')
        return "$day-$month-${local.date.year}"
    }

    fun formatDateForDisplay(dateString: String): String {
        return try {
            val normalized = if (!dateString.endsWith("Z")) "${dateString}Z" else dateString
            val instant = Instant.parse(normalized)
            val localDateTime = instant.toLocalDateTime(TimeZone.currentSystemDefault())

            val day = localDateTime.date.day.toString().padStart(2, '0')
            val month = localDateTime.date.month.number.toString().padStart(2, '0')
            val year = localDateTime.date.year

            "$day-$month-$year"
        } catch (e: Exception) {
            dateString
        }
    }


    // Display names in the language of the device (values/ and values-nl/ strings)
    @Composable
    fun formatCategoryText(category: Category): String = stringResource(categoryNameRes(category))

    @Composable
    fun formatStatusText(status: Status): String = stringResource(statusNameRes(status))

    @Composable
    fun formatPriorityText(priority: Priority): String = stringResource(priorityNameRes(priority))

    @Composable
    fun formatRoleText(role: Role): String = stringResource(roleNameRes(role))

    // The string resource of a category, status, priority or role name; null for other enums
    fun nameRes(value: Enum<*>): StringResource? = when (value) {
        is Category -> categoryNameRes(value)
        is Status -> statusNameRes(value)
        is Priority -> priorityNameRes(value)
        is Role -> roleNameRes(value)
        else -> null
    }

    
    fun roleNameRes(role: Role): StringResource = when (role) {
        Role.USER -> Res.string.role_user
        Role.OFFICIAL -> Res.string.role_official
        Role.ADMIN -> Res.string.role_admin
    }

    
    fun statusNameRes(status: Status): StringResource = when (status) {
        Status.REPORTED -> Res.string.status_reported
        Status.ASSIGNED -> Res.string.status_assigned
        Status.RESOLVED -> Res.string.status_resolved
    }

    
    fun priorityNameRes(priority: Priority): StringResource = when (priority) {
        Priority.LOW -> Res.string.priority_low
        Priority.NORMAL -> Res.string.priority_normal
        Priority.HIGH -> Res.string.priority_high
        Priority.CRITICAL -> Res.string.priority_critical
    }

    
    fun categoryNameRes(category: Category): StringResource = when (category) {
        Category.CRIME -> Res.string.category_crime
        Category.ENVIRONMENT -> Res.string.category_environment
        Category.COMMUNAL -> Res.string.category_communal
        Category.TRAFFIC -> Res.string.category_traffic
        Category.CAR_NUISANCE -> Res.string.category_car_nuisance
        Category.OTHER -> Res.string.category_other
    }
}

/**
 * The translated names of every category, status, priority and role, for code outside of Compose
 * that needs them synchronously, e.g. searching in a ViewModel ("verkeer" finds TRAFFIC).
 * Compose resources are read asynchronously, so [load] resolves them once at startup (see App).
 */
class DisplayNames {
    private var names: Map<Enum<*>, String> = emptyMap()

    suspend fun load() {
        val values: List<Enum<*>> = Category.entries + Status.entries + Priority.entries + Role.entries
        names = values.associateWith { value -> IncidentDisplayHelper.nameRes(value)?.let { getString(it) } ?: value.name }
    }

    /** The translated name of [value]; its enum name until [load] has finished. */
    operator fun invoke(value: Enum<*>): String = names[value] ?: value.name
}
