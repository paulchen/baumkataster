package at.rueckgr.baumkataster.importer

import at.rueckgr.baumkataster.PostgisTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.test.context.TestPropertySource
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Instant

@TestPropertySource(properties = ["import.health.enabled=true"])
class ImportHealthTest : PostgisTest() {
    @Test
    fun `health follows real imports without failing during normal refresh`(@LocalServerPort port: Int) {
        val request = HttpRequest.newBuilder(URI("http://127.0.0.1:$port/actuator/health")).build()
        HttpClient.newHttpClient().use { client ->
            fun status() = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode()
            assertThat(status()).isEqualTo(503)
            jdbc.update("UPDATE data_source SET extent=ST_MakeEnvelope(15,47,17,49,4326), last_successful_import_at=now()")
            jdbc.update("INSERT INTO tree(source_id, external_id, location) SELECT id, '1', ST_Point(16,48,4326) FROM data_source")
            jdbc.update("INSERT INTO import_run(source_id, status, finished_at) SELECT id, 'succeeded', now() FROM data_source")
            assertThat(status()).isEqualTo(200)
            jdbc.update("INSERT INTO import_run(source_id, status, dry_run, finished_at) VALUES ('WIEN','failed',true,now())")
            jdbc.update("INSERT INTO import_run(source_id, status) VALUES ('WIEN','running')")
            assertThat(status()).isEqualTo(200)
            jdbc.update("UPDATE import_run SET started_at=now()-interval '25 hours' WHERE status='running'")
            assertThat(status()).isEqualTo(503)
            jdbc.update("UPDATE import_run SET status='failed', finished_at=now() WHERE status='running'")
            assertThat(status()).isEqualTo(503)
            jdbc.update("INSERT INTO import_run(source_id, status, finished_at) VALUES ('WIEN','succeeded',now())")
            assertThat(status()).isEqualTo(200)
            jdbc.update("UPDATE data_source SET last_successful_import_at=now()-interval '40 days' WHERE id='LINZ'")
            assertThat(status()).isEqualTo(503)
        }
    }

    @Test
    fun `deadline follows Vienna time across month and year boundaries`() {
        assertThat(requiredImportSince(Instant.parse("2027-01-05T09:08:59Z")))
            .isEqualTo(Instant.parse("2026-12-04T09:09:00Z"))
        assertThat(requiredImportSince(Instant.parse("2027-04-05T08:09:00Z")))
            .isEqualTo(Instant.parse("2027-04-04T08:09:00Z"))
    }
}
