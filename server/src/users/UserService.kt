package incident.server.users

import incident.server.auth.PasswordHasher

class UserService(
    private val userRepository: UserRepository<Long>
) {
    /**
     * Registers a new user; [user] carries the plaintext password as entered, which is hashed here.
     */
    suspend fun register(user: User): User =
        userRepository.save(user.copy(password = PasswordHasher.hash(user.password)))

    /**
     * One-time migration for a database from before passwords were hashed: replaces every
     * plaintext password by its hash. Returns the number of users that were updated.
     */
    suspend fun hashPlaintextPasswords(): Int {
        val plaintextUsers = userRepository.findAll().filterNot { PasswordHasher.isHash(it.password) }
        for (user in plaintextUsers) {
            val _ = userRepository.save(user.copy(password = PasswordHasher.hash(user.password)))
        }
        return plaintextUsers.size
    }

    suspend fun findAll(): List<User> =
        userRepository.findAll()

    suspend fun findById(id: Long): User? =
        userRepository.findById(id)

    suspend fun findByUsername(username: String): User? =
        userRepository.findByUsername(username)

    suspend fun save(user: User): User =
        userRepository.save(user)

    suspend fun delete(userId: Long): Boolean =
        userRepository.delete(userId)
}
