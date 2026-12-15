package incident.client.core.designsystem.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay

/**
 * Multiplatform replacement for Android's `Toast`: a short message shown at the bottom of the
 * window. Screens get it with `LocalToaster.current` and call [show].
 */
class Toaster {
    internal val messages = Channel<String>(Channel.UNLIMITED)

    /** Queues [message]; messages are shown one after another. */
    fun show(message: String) {
        messages.trySend(message)
    }
}

/** The app-wide [Toaster], provided by [ToastHost]. */
val LocalToaster = staticCompositionLocalOf { Toaster() }

/** Provides [LocalToaster] to [content] and draws the queued messages on top of it. */
@Composable
fun ToastHost(content: @Composable () -> Unit) {
    val toaster = remember { Toaster() }
    var current by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toaster) {
        for (message in toaster.messages) {
            current = message
            delay(3_500)
            current = null
            delay(250) // let the fade-out finish before the next message
        }
    }

    CompositionLocalProvider(LocalToaster provides toaster) {
        Box {
            content()
            ToastBubble(message = current)
        }
    }
}

@Composable
private fun BoxScope.ToastBubble(message: String?) {
    // Keep the last text during the fade-out.
    var lastMessage by remember { mutableStateOf("") }
    if (message != null) lastMessage = message

    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(start = 24.dp, end = 24.dp, bottom = 96.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color(0xE6323232),
            shadowElevation = 6.dp,
            modifier = Modifier.widthIn(max = 480.dp)
        ) {
            Text(
                text = lastMessage,
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
            )
        }
    }
}
