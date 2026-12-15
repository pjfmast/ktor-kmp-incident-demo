package incident.server.auth

import incident.core.auth.LoginRequest
import incident.core.auth.RefreshTokenRequest
import io.ktor.http.*
import io.ktor.server.plugins.ratelimit.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

fun Route.authRoute(jwtService: JwtService) {
    rateLimit(RateLimitName("login")) {
        post("/login") {
            // note: call.receive<> consumes the request body so cannot be called twice.
            val loginRequest = call.receive<LoginRequest>()

            jwtService.login(loginRequest)?.let {
                call.respond(it)
            } ?: call.respond(HttpStatusCode.Unauthorized)
        }

        // A new access token (and refresh token) for a refresh token, so the user stays logged in
        post("/refresh") {
            val request = call.receive<RefreshTokenRequest>()

            jwtService.refresh(request.refreshToken)?.let {
                call.respond(it)
            } ?: call.respond(HttpStatusCode.Unauthorized)
        }
    }
}
