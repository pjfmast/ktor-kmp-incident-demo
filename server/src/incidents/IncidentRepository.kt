package incident.server.incidents

import incident.server.core.CrudRepository
import incident.server.core.Page

interface IncidentRepository<ID>: CrudRepository<Incident, ID> {
    suspend fun findIncidentsForUser(userID: ID): List<Incident>
    suspend fun findIncidentsInBoundingBox(latMin: Double, latMax: Double, lngMin: Double, lngMax: Double): List<Incident>

    /**
     * One page (starting at 1) of the incidents that match [filter], newest first, and the total
     * number of matching incidents.
     */
    suspend fun findPaginated(page: Int, pageSize: Int, filter: IncidentFilter): Page<Incident>
}
