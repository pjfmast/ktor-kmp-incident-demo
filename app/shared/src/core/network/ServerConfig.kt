package incident.client.core.network

/**
 * The one place that knows where the backend is; [serverUrl] comes from Res.string.server_url
 * (res/values/config.xml), see AppModule.
 */
class ServerConfig(serverUrl: String) {
    val serverUrl: String = serverUrl.trimEnd('/')

    val apiUrl: String get() = "$serverUrl/api"

    /**
     * The full URL of a photo of incident [incidentId]; [imagePath] is a file name as stored with
     * the incident (or already a full URL). The server only serves it with the access token of the
     * reporter or an official, see AuthImageInterceptor.
     */
    fun incidentImageUrl(incidentId: Long, imagePath: String?): String? {
        if (imagePath.isNullOrBlank()) return null
        return if (imagePath.startsWith("http")) imagePath else "$apiUrl/incidents/$incidentId/images/$imagePath"
    }

    companion object {
        /**
         * The local backend server running on localhost:8080.
         */
        const val LOCAL_SERVER_URL = "http://127.0.0.1:8080"

        /**
         * The hosted backend on Nodge. The free tier lets it sleep: the first request after a
         * quiet spell wakes it, which takes about half a minute.
         */
        const val HOSTED_SERVER_URL = "https://incident-app.hosting.nodge.ai"
    }
}
