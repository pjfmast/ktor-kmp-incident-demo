package incident.server.incidents

import incident.server.core.BaseInMemoryRepository
import incident.server.core.Page
import incident.server.users.UserRepository

/**
 * In-memory [IncidentRepository], meant for demos and tests only.
 *
 * This is a class (not an object): every application and every test creates its own instance, so
 * there is no global mutable state leaking between tests. Demo data is not created in an `init`
 * block but by the suspending [seedDemoData] extension, which works for any implementation.
 */
class FakeIncidentRepository : BaseInMemoryRepository<Incident>(), IncidentRepository<Long> {
    override val items = mutableListOf<Incident>()
    override var currentId: Long = Incident.NEW_INCIDENT_ID

    override fun copyWithNewId(entity: Incident, id: Long): Incident = entity.copy(id = id)
    override fun getId(entity: Incident): Long = entity.id

    // newest first, like ExposedIncidentRepository
    override fun sortedItems(): List<Incident> = items.sortedByDescending { it.id }

    // IncidentRepository-specific functionality:
    override suspend fun findIncidentsForUser(userID: Long): List<Incident> =
        sortedItems().filter { it.reportedBy == userID }

    override suspend fun findPaginated(page: Int, pageSize: Int, filter: IncidentFilter): Page<Incident> {
        require(page > 0) { "Page number must be positive" }
        require(pageSize > 0) { "Page size must be positive" }
        val matching = sortedItems().filter(filter::matches)
        return Page(matching.drop((page - 1) * pageSize).take(pageSize), matching.size.toLong())
    }

    override suspend fun findIncidentsInBoundingBox(
        latMin: Double,
        latMax: Double,
        lngMin: Double,
        lngMax: Double
    ): List<Incident> = items.filter { it.isCoordinateInArea(latMin, latMax, lngMin, lngMax) }

    companion object {
        suspend fun withDemoData(userRepository: UserRepository<Long>): FakeIncidentRepository =
            FakeIncidentRepository().also { it.seedDemoData(userRepository) }
    }
}
