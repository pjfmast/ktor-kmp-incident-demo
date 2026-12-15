package incident.server

import org.junit.Assume.assumeTrue
import java.sql.DriverManager

/**
 * A PostgreSQL database for the tests that check the PostgreSQL migrations and queries. These tests
 * only run when POSTGRES_TEST_URL is set (e.g. jdbc:postgresql://localhost:54329/incidents_test,
 * with POSTGRES_TEST_USER and POSTGRES_TEST_PASSWORD); otherwise they are skipped.
 */
object PostgresTestDatabase {
    private val url: String? = System.getenv("POSTGRES_TEST_URL")
    val user: String = System.getenv("POSTGRES_TEST_USER") ?: "postgres"
    val password: String = System.getenv("POSTGRES_TEST_PASSWORD") ?: ""

    /**
     * The url of an empty database (all tables of a previous run are dropped), or skips the test.
     */
    fun fresh(): String {
        assumeTrue("POSTGRES_TEST_URL is not set", url != null)
        DriverManager.getConnection(url, user, password).use { connection ->
            connection.createStatement().use { it.execute("DROP SCHEMA public CASCADE; CREATE SCHEMA public") }
        }
        return url!!
    }
}
