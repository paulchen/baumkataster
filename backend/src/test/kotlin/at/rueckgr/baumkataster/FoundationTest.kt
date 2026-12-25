package at.rueckgr.baumkataster

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.annotation.Transactional
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class FoundationTest {
    companion object {
        @Container
        @JvmStatic
        val database = PostgreSQLContainer(
            DockerImageName.parse("postgis/postgis:17-3.6").asCompatibleSubstituteFor("postgres"),
        )

        @DynamicPropertySource
        @JvmStatic
        fun databaseProperties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url", database::getJdbcUrl)
            registry.add("spring.datasource.username", database::getUsername)
            registry.add("spring.datasource.password", database::getPassword)
        }
    }

    @Autowired
    lateinit var jdbc: JdbcTemplate

    @Test
    fun `Flyway installs registry and municipalities in PostGIS`() {
        assertThat(jdbc.queryForObject("SELECT postgis_version()", String::class.java)).startsWith("3.")
        assertThat(jdbc.queryForList(
            "SELECT version FROM flyway_schema_history WHERE success AND type = 'SQL'",
            String::class.java,
        )).contains("1", "2")
        assertThat(jdbc.queryForList("SELECT id FROM data_source", String::class.java))
            .containsExactlyInAnyOrder("WIEN", "GRAZ", "LINZ", "INNSBRUCK")
    }

    @Test
    @Transactional
    fun `bounding box returns only trees inside it in longitude latitude order`() {
        jdbc.update(
            """
            INSERT INTO tree (source_id, external_id, location) VALUES
                ('WIEN', '42', ST_SetSRID(ST_Point(16.37, 48.21), 4326)),
                ('GRAZ', '42', ST_SetSRID(ST_Point(15.44, 47.07), 4326))
            """.trimIndent(),
        )
        val points = jdbc.queryForList(
            """
            SELECT ST_AsText(location) FROM tree
            WHERE location && ST_MakeEnvelope(16.36, 48.20, 16.38, 48.22, 4326)
            """.trimIndent(),
            String::class.java,
        )
        assertThat(points).containsExactly("POINT(16.37 48.21)")
    }

    @Test
    @Transactional
    fun `coordinates outside geographic bounds are rejected`() {
        assertThrows<DataIntegrityViolationException> {
            jdbc.update(
                "INSERT INTO tree (source_id, external_id, location) VALUES ('WIEN', 'bad', 'SRID=4326;POINT(16 99)')",
            )
        }
    }

    @Test
    fun `Actuator reports a healthy application over HTTP`(@LocalServerPort port: Int) {
        val request = HttpRequest.newBuilder(URI("http://127.0.0.1:$port/actuator/health")).build()
        HttpClient.newHttpClient().use { client ->
            val response = client.send(request, HttpResponse.BodyHandlers.ofString())
            assertThat(response.statusCode()).isEqualTo(200)
            assertThat(JsonMapper.shared().readTree(response.body()).path("status").asString()).isEqualTo("UP")
        }
    }
}
