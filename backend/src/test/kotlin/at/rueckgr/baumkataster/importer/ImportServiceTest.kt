package at.rueckgr.baumkataster.importer

import at.rueckgr.baumkataster.PostgisTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.net.URI

class ImportServiceTest : PostgisTest() {
    private val feed = object : TreeImporter {
        override val sourceId = "WIEN"
        override fun read(source: URI, consume: (ImportedTree) -> Unit): Int {
            rows.forEach(consume)
            return rows.size
        }
    }

    private var rows = (1..10).map {
        ImportedTree("$it", Location(16.37, 48.21), "Acer", null, 1985, null, null, null, null, null, "{}")
    }
    private val service by lazy { ImportService(jdbc.dataSource!!, listOf(feed), 0.1, 0.1) }

    @BeforeEach
    fun setup() {
        jdbc.execute("TRUNCATE tree, import_run")
        jdbc.update("UPDATE data_source SET last_successful_import_at=NULL, extent=NULL")
    }

    private fun snapshot() = jdbc.queryForList(
        "SELECT id, external_id, planting_year, updated_at FROM tree ORDER BY id",
    )

    @Test
    fun `dry run previews changes and repeat import preserves IDs and timestamps`() {
        assertThat(service.run("ALL", true)["WIEN"]).isEqualTo(ImportResult(10, 0, 10, 0, 0))
        assertThat(snapshot()).isEmpty()
        assertThat(jdbc.queryForList("SELECT id FROM data_source WHERE last_successful_import_at IS NOT NULL")).isEmpty()
        service.importAll()
        val before = snapshot()
        assertThat(service.run("WIEN")["WIEN"]?.unchanged).isEqualTo(10)
        assertThat(snapshot()).isEqualTo(before)
        rows = rows.take(8) + rows[8].copy(plantingYear = 2020) + rows[9].copy(externalId = "11")
        val expected = ImportResult(10, 0, 1, 1, 1)
        assertThat(service.run("WIEN", true)["WIEN"]).isEqualTo(expected)
        assertThat(snapshot()).isEqualTo(before)
        assertThat(service.run("WIEN")["WIEN"]).isEqualTo(expected)
        assertThat(snapshot()[8]["id"]).isEqualTo(before[8]["id"])
        assertThat(snapshot()[8]["planting_year"]).isEqualTo(2020)
        assertThat(snapshot().last()["external_id"]).isEqualTo("11")
        assertThat(jdbc.queryForObject("SELECT count(*) FROM import_run WHERE dry_run", Int::class.java)).isEqualTo(2)
    }

    @Test
    fun `invalid points retain their previous value and other sources are untouched`() {
        jdbc.update("INSERT INTO tree(source_id,external_id,location) VALUES ('GRAZ','1','SRID=4326;POINT(15 47)')")
        service.importAll()
        val before = snapshot()
        rows = rows.dropLast(1) + rows.last().copy(location = null)
        assertThat(service.run("WIEN")["WIEN"]).isEqualTo(ImportResult(10, 1, 0, 0, 0))
        assertThat(snapshot()).isEqualTo(before)
        assertThat(before).hasSize(11)
    }

    @Test
    fun `empty duplicate invalid and suspiciously small imports fail without changing trees`() {
        service.importAll()
        val before = snapshot()
        val invalid = rows.map { it.copy(location = null) }
        for (bad in listOf(emptyList(), rows + rows.first(), rows.take(8), invalid.take(2) + rows.drop(2))) {
            rows = bad
            assertThrows<IllegalStateException> { service.importAll() }
            assertThat(snapshot()).isEqualTo(before)
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM import_run WHERE status='failed'", Int::class.java))
            .isEqualTo(4)
    }

    @Test
    fun `a failed update rolls back the entire synchronization`() {
        service.importAll()
        val before = snapshot()
        rows = rows.drop(2) + rows.first().copy(plantingYear = 2020) + rows[1].copy(externalId = "99", plantingYear = -1)
        assertThrows<IllegalStateException> { service.importAll() }
        assertThat(snapshot()).isEqualTo(before)
    }

    @Test
    fun `recover interrupted runs only after the previous session releases its lock`() {
        jdbc.update("INSERT INTO import_run(source_id,status) VALUES ('WIEN','running')")
        jdbc.dataSource!!.connection.use { connection ->
            connection.createStatement().use { statement ->
                statement.execute("SELECT pg_advisory_lock(6312, hashtext('WIEN'))")
                try {
                    assertThrows<IllegalStateException> { service.importAll() }
                } finally {
                    statement.execute("SELECT pg_advisory_unlock(6312, hashtext('WIEN'))")
                }
            }
        }
        service.importAll()
        assertThat(jdbc.queryForList("SELECT status FROM import_run ORDER BY id", String::class.java))
            .containsExactly("failed", "succeeded")
    }
}
