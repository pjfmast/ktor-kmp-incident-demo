package incident.client.core.util

import androidx.compose.runtime.Composable
import incident.client.core.network.ApiResult
import incident.client.resources.*
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/**
 * A text for the user, as a reference to a string resource instead of a finished string. ViewModels
 * use it for their messages, so the screen shows them in the language of the device
 * (composeResources/values/ or values-nl/) and the ViewModels need no platform context.
 *
 * The resource is stored by its key (the `name` in strings.xml), so a UiText stays serializable and
 * can be kept in a SavedStateHandle.
 */
@Serializable
sealed interface UiText {

    @Serializable
    data class Resource(val key: String, val args: List<String> = emptyList()) : UiText

    // Several texts after each other, e.g. what failed followed by why
    @Serializable
    data class Combined(val parts: List<UiText>) : UiText

    /** The text in the current language, for code outside of Compose (e.g. a toast after a click). */
    suspend fun resolve(): String = when (this) {
        is Resource -> getString(stringResourceOf(key), *args.toTypedArray())
        is Combined -> parts.map { it.resolve() }.joinToString(" ")
    }

    @Composable
    fun asString(): String = when (this) {
        is Resource -> stringResource(stringResourceOf(key), *args.toTypedArray())
        is Combined -> parts.map { it.asString() }.joinToString(" ")
    }

    companion object {
        fun of(res: StringResource, vararg args: String): UiText = Resource(res.key, args.toList())

        /**
         * "<what failed> <why>", e.g. "The priority could not be changed. Cannot reach the server."
         */
        fun failure(whatFailed: StringResource, result: ApiResult<*>): UiText =
            Combined(listOf(of(whatFailed), result.failureReason()))

        fun failure(whatFailed: UiText, result: ApiResult<*>): UiText =
            Combined(listOf(whatFailed, result.failureReason()))
    }
}

/** Looks a string resource up by its key; every key comes from [UiText.of], so it always exists. */
@OptIn(ExperimentalResourceApi::class)
private fun stringResourceOf(key: String): StringResource =
    Res.allStringResources[key] ?: error("Unknown string resource '$key'")

// Why a request failed, as far as it matters to the user
enum class FailureKind {
    NETWORK, TIMEOUT, SESSION_EXPIRED, INVALID_REQUEST, FORBIDDEN, NOT_FOUND, TOO_MANY_REQUESTS, SERVER, UNKNOWN
}

fun ApiResult<*>.failureKind(): FailureKind = when (this) {
    is ApiResult.NetworkError -> FailureKind.NETWORK
    is ApiResult.Timeout -> FailureKind.TIMEOUT
    ApiResult.Unauthorized -> FailureKind.SESSION_EXPIRED
    is ApiResult.HttpError -> when (code) {
        400 -> FailureKind.INVALID_REQUEST
        403 -> FailureKind.FORBIDDEN
        404 -> FailureKind.NOT_FOUND
        429 -> FailureKind.TOO_MANY_REQUESTS
        else -> FailureKind.SERVER
    }
    is ApiResult.Unknown, is ApiResult.Success -> FailureKind.UNKNOWN
}

/**
 * Why a request failed, in words for the user. The technical details (exception messages) are not
 * shown; they are logged by performRequest.
 */
fun ApiResult<*>.failureReason(): UiText = UiText.of(
    when (failureKind()) {
        FailureKind.NETWORK -> Res.string.error_network
        FailureKind.TIMEOUT -> Res.string.error_timeout
        FailureKind.SESSION_EXPIRED -> Res.string.error_session_expired
        FailureKind.INVALID_REQUEST -> Res.string.error_invalid_request
        FailureKind.FORBIDDEN -> Res.string.error_forbidden
        FailureKind.NOT_FOUND -> Res.string.error_not_found
        FailureKind.TOO_MANY_REQUESTS -> Res.string.error_too_many_requests
        FailureKind.SERVER -> Res.string.error_server
        FailureKind.UNKNOWN -> Res.string.error_unknown
    }
)
