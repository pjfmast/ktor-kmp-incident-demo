package incident.client.core.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Updates a screen-specific loading flag for the duration of [block]. Use a flag dedicated to the
 * operation so overlapping requests cannot clear each other's loading state.
 */
suspend fun <S, T> MutableStateFlow<S>.whileLoading(
    setLoading: S.(Boolean) -> S,
    block: suspend () -> T
): T {
    update { it.setLoading(true) }
    try {
        return block()
    } finally {
        update { it.setLoading(false) }
    }
}