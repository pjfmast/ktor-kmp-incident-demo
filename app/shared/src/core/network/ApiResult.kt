package incident.client.core.network

sealed class ApiResult<out T> {
    data class Success<T>(val data: T) : ApiResult<T>()
    data class HttpError(val code: Int, val message: String) : ApiResult<Nothing>()
    data class NetworkError(val exception: Throwable) : ApiResult<Nothing>()
    data class Timeout(val exception: Throwable) : ApiResult<Nothing>()
    data class Unknown(val exception: Throwable) : ApiResult<Nothing>()
    object Unauthorized : ApiResult<Nothing>()
}

// Transforms the data of a Success; any other result is passed on unchanged
inline fun <T, R> ApiResult<T>.map(transform: (T) -> R): ApiResult<R> = when (this) {
    is ApiResult.Success -> ApiResult.Success(transform(data))
    is ApiResult.HttpError -> ApiResult.HttpError(code, message)
    is ApiResult.NetworkError -> ApiResult.NetworkError(exception)
    is ApiResult.Timeout -> ApiResult.Timeout(exception)
    is ApiResult.Unknown -> ApiResult.Unknown(exception)
    ApiResult.Unauthorized -> ApiResult.Unauthorized
}
