package incident.client.auth.data

import incident.client.core.network.ApiResult
import incident.client.core.network.SessionManager
import incident.client.core.offline.LocalIncidentStore
import incident.client.core.network.map

@MustUseReturnValues
interface AuthRepository {
    suspend fun login(username: String, password: String): ApiResult<Unit>
    suspend fun getSavedToken(): String?
    // [keepLocalData]: the session ended (not an explicit logout), so the offline copy and unsent changes stay for when the user logs in again
    suspend fun logout(keepLocalData: Boolean = false)
}

class DefaultAuthRepository(
    private val authApi: AuthApi,
    private val session: SessionManager,
    private val localStore: LocalIncidentStore
) : AuthRepository {
    override suspend fun login(username: String, password: String): ApiResult<Unit> {
        val result = authApi.login(username, password)
        if (result is ApiResult.Success) {
            session.tokenStore.saveTokens(result.data.token, result.data.refreshToken)
            // another user on this device: remove the previous user's local data first
            localStore.onLogin(username)
        }
        return result.map { }
    }

    override suspend fun getSavedToken(): String? = session.accessToken()

    override suspend fun logout(keepLocalData: Boolean) {
        session.logout()
        // the local copy (and unsent offline changes) belongs to the user who logs out
        if (!keepLocalData) localStore.clearAll()
    }
}
