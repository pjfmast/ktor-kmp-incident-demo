package incident.client.incidents.data

import incident.client.core.platform.KeyValueStore
import incident.core.incidents.IncidentResponse
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/** Incidents kept as JSON in the platform's key-value storage (DataStore `incident_data` on Android). */
class IncidentDataStore(private val store: KeyValueStore) {

    companion object {
        private const val SELECTED_INCIDENT_KEY = "selected_incident"
        private const val RECENT_INCIDENTS_KEY = "recent_incidents"
    }

    // Save selected incident
    suspend fun saveSelectedIncident(incident: IncidentResponse) {
        store.put(SELECTED_INCIDENT_KEY, Json.encodeToString(incident))
    }

    // Get selected incident flow
    val selectedIncident: Flow<IncidentResponse?> = store.observe(SELECTED_INCIDENT_KEY)
        .map { incidentJson ->
            incidentJson?.let {
                try {
                    Json.decodeFromString<IncidentResponse>(it)
                } catch (e: Exception) {
                    null
                }
            }
        }

    // Clear selected incident
    suspend fun clearSelectedIncident() {
        store.remove(SELECTED_INCIDENT_KEY)
    }

    // Save multiple recent incidents for future use
    suspend fun saveRecentIncidents(incidents: List<IncidentResponse>) {
        store.put(RECENT_INCIDENTS_KEY, Json.encodeToString(incidents))
    }

    // Get recent incidents
    val recentIncidents: Flow<List<IncidentResponse>> = store.observe(RECENT_INCIDENTS_KEY)
        .map { incidentsJson ->
            incidentsJson?.let {
                try {
                    Json.decodeFromString<List<IncidentResponse>>(it)
                } catch (e: Exception) {
                    emptyList()
                }
            } ?: emptyList()
        }
}
