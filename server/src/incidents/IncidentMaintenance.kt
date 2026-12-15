package incident.server.incidents

import io.ktor.server.application.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/**
 * Periodically removes the license plates of incidents that were resolved longer than [retention]
 * ago, see [IncidentService.removeExpiredLicensePlates]. Runs at start-up and then every [interval],
 * until the application stops.
 */
fun Application.scheduleLicensePlateRemoval(
    incidentService: IncidentService,
    retention: Duration,
    interval: Duration = 1.hours
) {
    launch {
        while (isActive) {
            val removed = incidentService.removeExpiredLicensePlates(retention)
            if (removed > 0) {
                log.info("Removed the license plates of $removed incidents resolved more than $retention ago")
            }
            delay(interval)
        }
    }
}

/**
 * Periodically deletes photos that belong to no incident, see [IncidentService.removeOrphanImages].
 */
fun Application.scheduleOrphanImageRemoval(
    incidentService: IncidentService,
    imagesDir: File = File(INCIDENT_IMAGES_DIR),
    minAge: Duration = 1.hours,
    interval: Duration = 6.hours
) {
    launch {
        while (isActive) {
            val removed = incidentService.removeOrphanImages(imagesDir, minAge)
            if (removed > 0) log.info("Deleted $removed photos that belonged to no incident")
            delay(interval)
        }
    }
}
