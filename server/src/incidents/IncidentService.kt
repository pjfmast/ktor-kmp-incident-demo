package incident.server.incidents

import incident.server.core.Page
import incident.server.utils.currentInstant
import incident.server.vehicles.Vehicle
import incident.server.vehicles.VehicleRegistry
import incident.server.vehicles.VehicleRegistryUnavailableException
import incident.core.incidents.IncidentStreamEvent
import incident.core.incidents.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import kotlin.time.Duration
import kotlin.time.Instant
import java.io.File
import kotlin.io.path.Path
import kotlin.io.path.deleteIfExists

class IncidentService(
    private val incidentRepository: IncidentRepository<Long>,
    private val vehicleRegistry: VehicleRegistry,
) {
    private val log = LoggerFactory.getLogger(IncidentService::class.java)

    // TODO: [SSE Stap 4] In-memory event bus inrichten via MutableSharedFlow (buffer = 64, replay = 0)
    private val _events = MutableSharedFlow<IncidentStreamEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<IncidentStreamEvent> = _events.asSharedFlow()

    suspend fun notifyChange(event: IncidentStreamEvent) {
        _events.emit(event)
    }
    suspend fun findAll(): List<Incident> =
        incidentRepository.findAll()

    suspend fun findAllPaginated(page: Int, pageSize: Int): Page<Incident> {
        return incidentRepository.findAllPaginated(page, pageSize)
    }

    suspend fun findPaginated(page: Int, pageSize: Int, filter: IncidentFilter): Page<Incident> =
        incidentRepository.findPaginated(page, pageSize, filter)

    suspend fun findById(id: Long): Incident? =
        incidentRepository.findById(id)

    suspend fun findIncidentsReportedByUser(userId: Long): List<Incident> =
        incidentRepository.findIncidentsForUser(userId)

    suspend fun save(incident: Incident): Incident =
        incidentRepository.save(incident)

    /**
     * Saves a newly reported incident, together with the RDW registration of its license plate.
     * The vehicle is looked up here, not taken from the client, so the stored data is always the RDW's.
     */
    suspend fun create(incident: Incident): Incident =
        incidentRepository.save(incident.copy(vehicle = findVehicle(incident.licensePlate)))

    private suspend fun findVehicle(licensePlate: String?): Vehicle? {
        if (licensePlate == null) return null
        return try {
            vehicleRegistry.findByLicensePlate(licensePlate)
        } catch (e: VehicleRegistryUnavailableException) {
            // the report itself is more important than the vehicle details: save it without them
            log.warn("Incident saved without vehicle details: ${e.message}", e.cause)
            null
        }
    }

    suspend fun delete(incidentId: Long): Boolean {
        val foundIncident = incidentRepository.findById(incidentId) ?: return false
        if (!incidentRepository.delete(incidentId)) return false

        // also remove all images of this incident
        withContext(Dispatchers.IO) {
            for (imageFile in foundIncident.images) {
                val imageToDelete = Path(getImageUploadPath(imageFile))
                imageToDelete.deleteIfExists()
            }
        }
        return true
    }

    /**
     * A license plate is personal data (GDPR), so it is only kept as long as needed: [retention]
     * after an incident was resolved, its license plate and vehicle details are removed. The
     * incident itself is kept. Returns the number of incidents that were anonymized.
     */
    suspend fun removeExpiredLicensePlates(retention: Duration, now: Instant = currentInstant()): Int {
        val expired = incidentRepository.findAll().filter { incident ->
            val completedAt = incident.completedAt
            incident.licensePlate != null && incident.isResolved && completedAt != null && completedAt + retention < now
        }
        for (incident in expired) {
            val _ = incidentRepository.save(incident.copy(licensePlate = null, vehicle = null))
        }
        return expired.size
    }

    /**
     * Deletes the files in [imagesDir] that belong to no incident (any more), e.g. left behind by an
     * upload that failed halfway. Files younger than [minAge] are skipped: they may belong to an
     * upload that is still being processed. Returns the number of deleted files.
     */
    suspend fun removeOrphanImages(imagesDir: File, minAge: Duration, now: Instant = currentInstant()): Int {
        val referenced = incidentRepository.findAll().flatMapTo(mutableSetOf()) { it.images }
        return withContext(Dispatchers.IO) {
            imagesDir.listFiles().orEmpty()
                .filter { file ->
                    file.isFile && file.name !in referenced &&
                            Instant.fromEpochMilliseconds(file.lastModified()) + minAge < now
                }
                .count { it.delete() }
        }
    }

    suspend fun changeStatus(incident: Incident, status: Status): Incident {
        // updatedAt changes with every change: the apps use it to detect conflicting offline changes
        val now = currentInstant()
        val updatedIncident = if (status == Status.RESOLVED) {
            incident.copy(
                status = status,
                completedAt = now,
                updatedAt = now
            )
        } else {
            incident.copy(status = status, updatedAt = now)
        }

        return incidentRepository.save(updatedIncident)
    }

    suspend fun addImage(incidentId: Long, imageFileName: String): Incident {
        val incident = incidentRepository.findById(incidentId)
            ?: throw IllegalArgumentException("Incident not found: $incidentId")

        // Business logic here: updating the updatedAt timestamp
        val updatedIncident = incident.copy(
            images = incident.images + imageFileName,
            updatedAt = currentInstant()
        )

        // Use specialized repository method with prepared entity
        return incidentRepository.save(updatedIncident)
    }
}
