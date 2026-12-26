package at.rueckgr.baumkataster.importer

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.health.contributor.Health
import org.springframework.boot.health.contributor.HealthIndicator
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Production schedule: allow 24 hours after the fourth at 10:09 in Vienna. */
internal fun requiredImportSince(now: Instant): Instant {
    val scheduled = now.atZone(ZoneId.of("Europe/Vienna")).withDayOfMonth(4)
        .truncatedTo(ChronoUnit.DAYS).plusHours(10).plusMinutes(9)
    return (if (now < scheduled.plusDays(1).toInstant()) scheduled.minusMonths(1) else scheduled).toInstant()
}

@Component
@ConditionalOnProperty(name = ["import.health.enabled"], havingValue = "true")
class ImportHealthIndicator(private val jdbc: JdbcTemplate) : HealthIndicator {
    override fun health(): Health {
        // A refresh may run while the previous successful snapshot is still served.
        val ready = jdbc.queryForObject(
            """
            SELECT count(*) = 4 FROM data_source d
            WHERE d.id IN ('WIEN', 'GRAZ', 'LINZ', 'INNSBRUCK') AND d.enabled
              AND d.extent IS NOT NULL AND d.last_successful_import_at BETWEEN ? AND now()
              AND EXISTS (SELECT FROM tree WHERE source_id = d.id)
              AND (SELECT status FROM import_run
                   WHERE source_id = d.id AND NOT dry_run AND status <> 'running'
                   ORDER BY id DESC LIMIT 1) = 'succeeded'
              AND NOT EXISTS (SELECT FROM import_run WHERE source_id = d.id AND NOT dry_run
                              AND status = 'running' AND started_at < now() - interval '24 hours')
            """.trimIndent(),
            Boolean::class.java, java.sql.Timestamp.from(requiredImportSince(Instant.now())),
        )
        return if (ready == true) Health.up().build() else Health.down().build()
    }
}
