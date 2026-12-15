package incident.client.core.util

import incident.client.core.platform.platformLog

/** Minimal multiplatform logger with the same call shape as `android.util.Log`. */
object Log {
    fun e(tag: String, message: String, throwable: Throwable? = null) = platformLog("E", tag, message, throwable)
    fun w(tag: String, message: String, throwable: Throwable? = null) = platformLog("W", tag, message, throwable)
    fun i(tag: String, message: String, throwable: Throwable? = null) = platformLog("I", tag, message, throwable)
}
