package at.rueckgr.baumkataster.importer

import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate

/** Scoped to one Postgres session and one municipality. */
internal class TreeStaging(private val db: JdbcTemplate, private val source: String) {
    private val batch = mutableListOf<ImportedTree>()
    private val columns = listOf(
        "scientific_name", "common_name", "planting_year", "planting_year_text",
        "height_min_m", "height_max_m", "crown_diameter_min_m", "crown_diameter_max_m",
        "trunk_circumference_cm", "tree_number", "location", "raw_data",
    )
    private val values = columns.joinToString { "s.$it" }
    private val changed = columns.joinToString(" OR ") { "t.$it IS DISTINCT FROM s.$it" }
    private val absent = "NOT EXISTS (SELECT FROM staged_tree s WHERE s.external_id=t.external_id)"

    init {
        db.execute("CREATE TEMP TABLE staged_tree AS SELECT external_id, ${columns.joinToString()} FROM tree WITH NO DATA")
        db.execute("ALTER TABLE staged_tree ADD PRIMARY KEY (external_id)")
    }

    fun add(tree: ImportedTree) {
        batch.add(tree)
        if (batch.size == 500) flush()
    }

    fun finish() {
        flush()
        db.execute("ANALYZE staged_tree")
    }

    private fun flush() {
        if (batch.isEmpty()) return
        db.batchUpdate(
            """INSERT INTO staged_tree (external_id, ${columns.joinToString()})
               VALUES (?,?,?,?,?,?,?,?,?,?,?,ST_SetSRID(ST_Point(?::float8,?::float8),4326),?::jsonb)""",
            batch.map { tree ->
                with(tree) {
                    arrayOf<Any?>(
                        externalId, scientificName, commonName, plantingYear, plantingYearText,
                        height?.min, height?.max, crown?.min, crown?.max, circumference, treeNumber,
                        location?.longitude, location?.latitude, rawData,
                    )
                }
            },
        )
        batch.clear()
    }

    fun existingCount(): Long = db.queryForObject(
        "SELECT count(*) FROM tree WHERE source_id=?", Long::class.java, source,
    ) ?: 0L

    fun compare(received: Int, rejected: Int): ImportResult = db.queryForObject(
        """SELECT count(*) FILTER (WHERE t.id IS NULL AND s.location IS NOT NULL) AS inserted,
                  count(*) FILTER (WHERE t.id IS NOT NULL AND s.location IS NOT NULL AND ($changed)) AS updated,
                  count(*) FILTER (WHERE s.external_id IS NULL) AS removed
           FROM (SELECT * FROM tree WHERE source_id=?) t FULL JOIN staged_tree s USING (external_id)""",
        { row, _ -> ImportResult(received, rejected, row.getInt(1), row.getInt(2), row.getInt(3)) }, source,
    )

    fun applyChanges(sourceDate: LocalDate?) {
        db.update(
            """UPDATE tree t SET (${columns.joinToString()}) = ($values), updated_at=now()
               FROM staged_tree s WHERE t.source_id=? AND t.external_id=s.external_id
               AND s.location IS NOT NULL AND ($changed)""", source,
        )
        db.update(
            """INSERT INTO tree (source_id, external_id, ${columns.joinToString()})
               SELECT ?, s.external_id, $values FROM staged_tree s
               WHERE s.location IS NOT NULL AND NOT EXISTS
                   (SELECT FROM tree t WHERE t.source_id=? AND t.external_id=s.external_id)""", source, source,
        )
        db.update("DELETE FROM tree t WHERE t.source_id=? AND $absent", source)
        db.update(
            """UPDATE data_source SET source_date=?, last_successful_import_at=clock_timestamp(),
               extent=(SELECT ST_MakeEnvelope(ST_XMin(box), ST_YMin(box), ST_XMax(box), ST_YMax(box), 4326)
                       FROM (SELECT ST_Extent(location) AS box FROM tree WHERE source_id=?) bounds)
               WHERE id=?""", sourceDate, source, source,
        )
    }
}
