package incident.client.users.data

import incident.client.core.network.ApiResult
import incident.core.incidents.*
import incident.core.users.*

// An interface, so ViewModels can be tested with a fake instead of the server
@MustUseReturnValues
interface UserRepository {
    // no account needed
    suspend fun register(username: String, password: String, email: String, avatar: String?): ApiResult<Unit>
    suspend fun getCurrentUser(): ApiResult<UserResponse>
    suspend fun updateCurrentUser(updateRequest: UpdateUserRequest): ApiResult<UserResponse>

    // ADMIN functions
    suspend fun getAllUsers(): ApiResult<List<UserResponse>>
    suspend fun getUserById(id: Long): ApiResult<UserResponse>
    suspend fun updateUserRole(id: Long, role: Role): ApiResult<UserResponse>
    suspend fun deleteUser(id: Long): ApiResult<Unit>
    suspend fun getUserIncidents(id: Long): ApiResult<List<IncidentResponse>>
}

class DefaultUserRepository(private val userApi: UserApi) : UserRepository {

    override suspend fun register(username: String, password: String, email: String, avatar: String?): ApiResult<Unit> =
        userApi.register(username, password, email, avatar)

    override suspend fun getCurrentUser(): ApiResult<UserResponse> =
        userApi.getCurrentUser()

    override suspend fun updateCurrentUser(updateRequest: UpdateUserRequest): ApiResult<UserResponse> =
        userApi.updateCurrentUser(updateRequest)

    override suspend fun getAllUsers(): ApiResult<List<UserResponse>> =
        userApi.getAllUsers()

    override suspend fun getUserById(id: Long): ApiResult<UserResponse> =
        userApi.getUserById(id)

    override suspend fun updateUserRole(id: Long, role: Role): ApiResult<UserResponse> =
        userApi.updateUserRole(id, role)

    override suspend fun deleteUser(id: Long): ApiResult<Unit> =
        userApi.deleteUser(id)

    override suspend fun getUserIncidents(id: Long): ApiResult<List<IncidentResponse>> =
        userApi.getUserIncidents(id)
}
