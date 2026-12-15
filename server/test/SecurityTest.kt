package incident.server

import incident.server.auth.JwtConfig
import incident.server.auth.PasswordHasher
import incident.server.users.FakeUserRepository
import incident.server.users.User
import incident.server.users.UserService
import incident.core.auth.LoginRequest
import incident.core.users.CreateUserRequest
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class SecurityTest {
    @Test
    fun `password hash - verifies only the right password and is salted`() {
        val hash = PasswordHasher.hash("geheim")

        assertNotEquals("geheim", hash)
        assertTrue(PasswordHasher.isHash(hash))
        assertTrue(PasswordHasher.verify("geheim", hash))
        assertFalse(PasswordHasher.verify("Geheim", hash))
        // a random salt per password: equal passwords do not give equal hashes
        assertNotEquals(hash, PasswordHasher.hash("geheim"))
    }

    @Test
    fun `password hash - a plaintext value is not a hash and never verifies`() {
        assertFalse(PasswordHasher.isHash("pwd"))
        assertFalse(PasswordHasher.verify("pwd", "pwd"))
    }

    @Test
    fun `register - only the hash is stored and the user can log in`() = testApplication {
        val userRepository = runBlocking { FakeUserRepository.withDemoData() }
        application {
            module(testDependencies(userRepository = userRepository))
        }
        val client = createJsonClient()

        client.post("/api/users/register") {
            contentType(ContentType.Application.Json)
            setBody(CreateUserRequest(username = "Nieuw", password = "s3cret!", email = "nieuw@example.com"))
        }.apply { assertEquals(HttpStatusCode.Created, status) }

        val stored = assertNotNull(userRepository.findByUsername("Nieuw")).password
        assertTrue(PasswordHasher.isHash(stored))

        client.post("/api/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(LoginRequest("Nieuw", "s3cret!"))
        }.apply { assertEquals(HttpStatusCode.OK, status) }
    }

    @Test
    fun `demo users are stored with hashed passwords`() = runBlocking {
        val userRepository = FakeUserRepository.withDemoData()

        assertTrue(userRepository.findAll().all { PasswordHasher.isHash(it.password) })
    }

    @Test
    fun `plaintext passwords of an old database are hashed once`() = runBlocking {
        val userRepository = FakeUserRepository()
        val _ = userRepository.save(User(username = "Oud", password = "pwd", email = "oud@example.com"))
        val userService = UserService(userRepository)

        assertEquals(1, userService.hashPlaintextPasswords())
        assertEquals(0, userService.hashPlaintextPasswords())
        assertTrue(PasswordHasher.verify("pwd", userRepository.findByUsername("Oud")!!.password))
    }

    @Test
    fun `JWT secret - default secret is only accepted in development`() {
        val config = JwtConfig(secret = JwtConfig.DEVELOPMENT_SECRET, issuer = "i", audience = "a", realm = "r")

        config.validate(development = true)
        assertFailsWith<IllegalArgumentException> { config.validate(development = false) }
        assertFailsWith<IllegalArgumentException> { config.copy(secret = "too short").validate(development = false) }
        config.copy(secret = "x".repeat(JwtConfig.MIN_SECRET_LENGTH)).validate(development = false)
    }
}
