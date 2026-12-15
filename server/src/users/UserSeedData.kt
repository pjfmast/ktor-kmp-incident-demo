package incident.server.users

import incident.server.auth.PasswordHasher
import incident.core.users.Role

/**
 * Demo users, expressed as plain domain objects: they carry [User.NEW_USER_ID],
 * so every repository implementation is free to generate its own ids.
 *
 * The passwords are the plaintext demo credentials; they are only stored hashed, see
 * [demoUsersWithHashedPasswords].
 */
val demoUsers: List<User> = listOf(
    User(
        username = "admin",
        password = "password",
        email = "admin@avans.nl",
        role = Role.ADMIN
    ),
    User(
        username = "Henk",
        password = "pwd",
        email = "henk@heusdenhout.nl",
        role = Role.USER
    ),
    User(
        username = "Anne",
        password = "pwd",
        email = "anne@brabantpark.nl",
        role = Role.USER
    ),
    User(
        username = "Kees",
        password = "pwd",
        email = "kees@boeimeer.nl",
        role = Role.USER
    ),
    User(
        username = "Sophie",
        password = "pwd",
        email = "sophie@gemeentebreda.nl",
        role = Role.OFFICIAL
    ),
    User(
        username = "Ron",
        password = "pwd",
        email = "ron@gemeentebreda.nl",
        role = Role.OFFICIAL
    ),
    User(
        username = "Bram",
        password = "pwd",
        email = "bram@ginneken.nl",
        role = Role.USER
    ),
    User(
        username = "Fatima",
        password = "pwd",
        email = "fatima@princenhage.nl",
        role = Role.USER
    ),
    User(
        username = "Lotte",
        password = "pwd",
        email = "lotte@wierickerschans.nl",
        role = Role.USER
    )
)

/**
 * [demoUsers] as they are stored: with hashed passwords. Hashing is deliberately slow, so this is
 * computed once per JVM instead of for every (test) application that seeds the demo users.
 */
val demoUsersWithHashedPasswords: List<User> by lazy {
    demoUsers.map { it.copy(password = PasswordHasher.hash(it.password)) }
}

/**
 * Seeds demo data through the [UserRepository] interface, so the very same function works for the
 * in-memory fake and for a persistent (Exposed) implementation. The [users] are stored as given,
 * so their passwords must already be hashed.
 *
 * Schema creation, transaction handling and id generation are deliberately left to the
 * implementation. Seeding is idempotent: an already populated repository is left untouched.
 */
suspend fun UserRepository<Long>.seedDemoData(users: List<User> = demoUsersWithHashedPasswords): List<User> {
    if (findAll().isNotEmpty()) return emptyList()
    return saveAll(users)
}
