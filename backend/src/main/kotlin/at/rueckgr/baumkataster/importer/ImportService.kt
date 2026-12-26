package at.rueckgr.baumkataster.importer

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DataSourceTransactionManager
import org.springframework.jdbc.datasource.SingleConnectionDataSource
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.net.URI
import javax.sql.DataSource

data class ImportResult(
    val received: Int,
    val rejected: Int,
    val inserted: Int,
    val updated: Int,
    val removed: Int,
) {
    val unchanged get() = received - rejected - inserted - updated
}

@Service
class ImportService(
    private val dataSource: DataSource,
    importers: List<TreeImporter>,
    @Value("\${import.max.removal.fraction:0.10}") private val maxRemoval: Double,
    @Value("\${import.max.rejection.fraction:0.01}") private val maxRejection: Double,
) : ImportJob {
    private enum class Mode { INITIAL, REFRESH, DRY_RUN }

    private val log = LoggerFactory.getLogger(javaClass)
    private val sources = importers.associateBy { it.sourceId }

    init {
        require(maxRemoval in 0.0..1.0 && maxRejection in 0.0..1.0)
    }

    override fun importAll() {
        run("ALL")
    }

    fun importMissing() {
        run("ALL", Mode.INITIAL)
    }

    fun run(target: String, dryRun: Boolean = false): Map<String, ImportResult> =
        run(target, if (dryRun) Mode.DRY_RUN else Mode.REFRESH)

    private fun run(target: String, mode: Mode): Map<String, ImportResult> {
        val ids = JdbcTemplate(dataSource).queryForList(
            "SELECT id FROM data_source WHERE enabled ORDER BY id", String::class.java,
        ).filterNotNull().filter { target == "ALL" || it == target }
        require(ids.isNotEmpty() || mode == Mode.INITIAL) { "No enabled data source matching $target" }
        val completed = mutableMapOf<String, ImportResult>()
        val failures = mutableListOf<String>()
        for (id in ids) {
            try {
                val result = importOne(sources.getValue(id), mode) ?: continue
                completed[id] = result
                log.info("{} mode={} {} unchanged={}", id, mode, result, result.unchanged)
            } catch (e: Exception) {
                log.error("Import failed for {}", id, e)
                failures.add("$id: ${e.message}")
            }
        }
        check(failures.isEmpty()) { failures.joinToString("; ") }
        return completed
    }

    // One session owns the lock and temporary table, with no transaction open during HTTP requests.
    private fun importOne(importer: TreeImporter, mode: Mode): ImportResult? =
        dataSource.connection.use { connection ->
            val session = SingleConnectionDataSource(connection, true)
            val db = JdbcTemplate(session)
            val source = importer.sourceId
            val acquired = db.queryForObject(
                "SELECT pg_try_advisory_lock(6312, hashtext(?))", Boolean::class.java, source,
            ) == true
            if (!acquired && mode == Mode.INITIAL) {
                log.info("Skipping initial import for {} because an import is already running", source)
                return@use null
            }
            check(acquired) { "Import already running for $source" }
            try {
                // Check under the lock so two servers starting together cannot both seed this city.
                if (mode == Mode.INITIAL && !needsInitialImport(db, source)) return@use null
                val transaction = TransactionTemplate(DataSourceTransactionManager(session))
                execute(db, transaction, importer, mode == Mode.DRY_RUN)
            } finally {
                try {
                    db.execute("DROP TABLE IF EXISTS pg_temp.staged_tree")
                } finally {
                    db.queryForObject("SELECT pg_advisory_unlock(6312, hashtext(?))", Boolean::class.java, source)
                }
            }
        }

    private fun needsInitialImport(db: JdbcTemplate, source: String): Boolean =
        db.queryForObject(
            """SELECT EXISTS (
                   SELECT FROM data_source d
                   WHERE d.id=? AND d.enabled AND d.last_successful_import_at IS NULL
                   AND NOT EXISTS (SELECT FROM tree t WHERE t.source_id=d.id)
               )""", Boolean::class.java, source,
        ) == true

    private fun execute(
        db: JdbcTemplate,
        transaction: TransactionTemplate,
        importer: TreeImporter,
        dryRun: Boolean,
    ): ImportResult {
        val source = importer.sourceId
        // The acquired session lock proves that any prior running record was abandoned.
        db.update(
            """UPDATE import_run SET status='failed', finished_at=now(), error_details='Interrupted'
               WHERE source_id=? AND status='running'""", source,
        )
        val runId = db.queryForObject(
            "INSERT INTO import_run(source_id, status, dry_run) VALUES (?, 'running', ?) RETURNING id",
            Long::class.java, source, dryRun,
        )
        var received = 0
        var rejected = 0
        try {
            val url = db.queryForObject("SELECT source_url FROM data_source WHERE id=?", String::class.java, source)
            val staging = TreeStaging(db, source)
            val snapshot = importer.read(URI.create(requireNotNull(url))) { tree ->
                received++
                if (tree.location == null) rejected++
                staging.add(tree)
            }
            staging.finish()
            val expected = snapshot.expected
            val minimum = db.queryForObject("SELECT minimum_records FROM data_source WHERE id=?", Int::class.java, source)
            check(received >= requireNotNull(minimum)) { "Only $received records from $source, expected at least $minimum" }
            check(received > rejected && received == expected) { "Received $received of $expected, rejected $rejected" }
            check(rejected <= received * maxRejection) { "Too many invalid records: $rejected of $received" }
            return transaction.execute {
                val counts = staging.compare(received, rejected)
                val previous = staging.existingCount()
                check(counts.removed <= previous * maxRemoval) {
                    "Refusing to remove ${counts.removed} of $previous trees"
                }
                if (!dryRun) staging.applyChanges(snapshot.sourceDate)
                db.update(
                    """UPDATE import_run SET status='succeeded', finished_at=clock_timestamp(),
                       received_count=?, rejected_count=?, inserted_count=?, updated_count=?, removed_count=?
                       WHERE id=?""",
                    received, rejected, counts.inserted, counts.updated, counts.removed, runId,
                )
                counts
            }
        } catch (e: Exception) {
            db.update(
                """UPDATE import_run SET status='failed', finished_at=now(), received_count=?,
                   rejected_count=?, error_details=? WHERE id=?""",
                received, rejected, (e.message ?: e.javaClass.simpleName).take(1000), runId,
            )
            throw e
        }
    }
}
