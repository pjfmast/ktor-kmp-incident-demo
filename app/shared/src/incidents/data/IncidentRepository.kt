package incident.client.incidents.data

import incident.client.core.network.ApiResult
import incident.client.core.platform.PhotoData
import incident.core.core.*
import incident.core.incidents.*

// An interface, so ViewModels can be tested with a fake instead of the server
@MustUseReturnValues
interface IncidentRepository {
    suspend fun getMyIncidents(): ApiResult<List<IncidentResponse>>
    suspend fun getAllIncidents(): ApiResult<List<IncidentResponse>>
    suspend fun getPaginatedIncidents(
        page: Int = 1,
        pageSize: Int = 10,
        query: IncidentQuery = IncidentQuery()
    ): ApiResult<PaginatedItemResponse<IncidentResponse>>
    suspend fun getIncidentById(incidentId: Long): ApiResult<IncidentResponse>
    // works without an account too
    suspend fun createIncident(createIncidentRequest: CreateIncidentRequest): ApiResult<IncidentResponse>
    // without the logged-in user's token: for a report that was made anonymously (offline)
    suspend fun createIncidentAnonymously(createIncidentRequest: CreateIncidentRequest): ApiResult<IncidentResponse> =
        createIncident(createIncidentRequest)
    suspend fun updateIncident(incidentId: Long, updateRequest: UpdateIncidentRequest): ApiResult<IncidentResponse>
    suspend fun deleteIncident(incidentId: Long): ApiResult<Unit>
    suspend fun changeIncidentPriority(incidentId: Long, priority: Priority): ApiResult<IncidentResponse>
    suspend fun changeIncidentStatus(incidentId: Long, status: Status): ApiResult<IncidentResponse>
    // works without an account too, shortly after an anonymous report
    suspend fun uploadImageToIncident(
        incidentId: Long,
        photo: PhotoData,
        description: String = ""
    ): ApiResult<ImageUploadResponse>
    suspend fun uploadMultipleImagesToIncident(
        incidentId: Long,
        photos: List<PhotoData>,
        description: String = ""
    ): ApiResult<List<ImageUploadResponse>>
}

class DefaultIncidentRepository(private val incidentApi: IncidentApi) : IncidentRepository {

    override suspend fun getMyIncidents(): ApiResult<List<IncidentResponse>> =
        incidentApi.getMyIncidents()

    override suspend fun getAllIncidents(): ApiResult<List<IncidentResponse>> =
        incidentApi.getAllIncidents()

    override suspend fun getPaginatedIncidents(
        page: Int,
        pageSize: Int,
        query: IncidentQuery
    ): ApiResult<PaginatedItemResponse<IncidentResponse>> =
        incidentApi.getPaginatedIncidents(page, pageSize, query)

    override suspend fun getIncidentById(incidentId: Long): ApiResult<IncidentResponse> =
        incidentApi.getIncidentById(incidentId)

    override suspend fun createIncident(createIncidentRequest: CreateIncidentRequest): ApiResult<IncidentResponse> =
        incidentApi.createIncident(createIncidentRequest)

    override suspend fun createIncidentAnonymously(createIncidentRequest: CreateIncidentRequest): ApiResult<IncidentResponse> =
        incidentApi.createIncident(createIncidentRequest, anonymous = true)

    override suspend fun updateIncident(incidentId: Long, updateRequest: UpdateIncidentRequest): ApiResult<IncidentResponse> =
        incidentApi.updateIncident(incidentId, updateRequest)

    override suspend fun deleteIncident(incidentId: Long): ApiResult<Unit> =
        incidentApi.deleteIncident(incidentId)

    override suspend fun changeIncidentPriority(incidentId: Long, priority: Priority): ApiResult<IncidentResponse> =
        incidentApi.changeIncidentPriority(incidentId, priority)

    override suspend fun changeIncidentStatus(incidentId: Long, status: Status): ApiResult<IncidentResponse> =
        incidentApi.changeIncidentStatus(incidentId, status)

    override suspend fun uploadImageToIncident(
        incidentId: Long,
        photo: PhotoData,
        description: String
    ): ApiResult<ImageUploadResponse> =
        incidentApi.uploadImageToIncident(incidentId, photo, description)

    override suspend fun uploadMultipleImagesToIncident(
        incidentId: Long,
        photos: List<PhotoData>,
        description: String
    ): ApiResult<List<ImageUploadResponse>> =
        incidentApi.uploadMultipleImagesToIncident(incidentId, photos, description)
}
