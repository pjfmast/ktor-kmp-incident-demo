package incident.client.users.data

import incident.client.core.network.ApiResult
import incident.client.core.offline.Connectivity
import incident.client.core.offline.LocalIncidentStore
import incident.core.users.UpdateUserRequest
import incident.core.users.UserResponse

/**
 * [UserRepository] that remembers the logged-in user, so the app can show its own list offline.
 * Only [getCurrentUser] works offline; everything else (registering, profile changes, user
 * management) still needs the server.
 */
class CachingUserRepository(
    private val remote: UserRepository,
    private val store: LocalIncidentStore,
    private val connectivity: Connectivity
) : UserRepository by remote {

    override suspend fun getCurrentUser(): ApiResult<UserResponse> {
        val result = remote.getCurrentUser()
        if (connectivity.record(result)) return store.cachedUser()?.let { ApiResult.Success(it) } ?: result
        if (result is ApiResult.Success) store.saveUser(result.data)
        return result
    }

    override suspend fun updateCurrentUser(updateRequest: UpdateUserRequest): ApiResult<UserResponse> {
        val result = remote.updateCurrentUser(updateRequest)
        connectivity.record(result)
        if (result is ApiResult.Success) store.saveUser(result.data)
        return result
    }
}
