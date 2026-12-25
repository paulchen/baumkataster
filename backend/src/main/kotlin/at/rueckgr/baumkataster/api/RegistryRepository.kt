package at.rueckgr.baumkataster.api

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.LocalDate

@Repository
class RegistryRepository(private val db: JdbcTemplate) {
    // The importer commits each city's timestamp and trees together, including CLI imports.
    fun snapshot(): List<Pair<String, Instant?>> = db.query(
        "SELECT id, last_successful_import_at FROM data_source WHERE enabled ORDER BY id",
        { row, _ -> row.getString("id") to row.getTimestamp("last_successful_import_at")?.toInstant() },
    )

    // The caller rejects overflow. Only a complete result needs to be in ID order.
    fun markers(box: BoundingBox, limit: Int): List<TreeMarker> = db.query(
        """
        SELECT * FROM (
            SELECT t.id, t.source_id, ST_X(t.location) AS longitude, ST_Y(t.location) AS latitude,
                   t.height_min_m, t.height_max_m, t.common_name
            FROM tree t JOIN data_source d ON d.id = t.source_id
            WHERE d.enabled AND ST_Intersects(t.location, ST_MakeEnvelope(?, ?, ?, ?, 4326))
            LIMIT ?
        ) candidates ORDER BY id
        """,
        { row, _ ->
            TreeMarker(
                id = row.getLong("id"),
                municipalityId = row.getString("source_id"),
                longitude = row.getDouble("longitude"),
                latitude = row.getDouble("latitude"),
                heightMinM = row.getBigDecimal("height_min_m"),
                heightMaxM = row.getBigDecimal("height_max_m"),
                commonName = row.getString("common_name"),
            )
        },
        box.west, box.south, box.east, box.north, limit,
    )

    fun tree(id: Long): TreeDetails? = db.query(
        """
        SELECT t.id, t.source_id, ST_X(t.location) AS longitude, ST_Y(t.location) AS latitude,
               t.scientific_name, t.common_name, t.tree_number, t.planting_year, t.planting_year_text,
               t.height_min_m, t.height_max_m, t.crown_diameter_min_m, t.crown_diameter_max_m,
               t.trunk_circumference_cm, d.measurements_estimated, t.updated_at
        FROM tree t JOIN data_source d ON d.id = t.source_id
        WHERE d.enabled AND t.id = ?
        """,
        { row, _ ->
            TreeDetails(
                id = row.getLong("id"),
                municipalityId = row.getString("source_id"),
                longitude = row.getDouble("longitude"),
                latitude = row.getDouble("latitude"),
                scientificName = row.getString("scientific_name"),
                commonName = row.getString("common_name"),
                treeNumber = row.getString("tree_number"),
                plantingYear = row.getObject("planting_year", Int::class.javaObjectType),
                plantingYearText = row.getString("planting_year_text"),
                heightMinM = row.getBigDecimal("height_min_m"),
                heightMaxM = row.getBigDecimal("height_max_m"),
                crownDiameterMinM = row.getBigDecimal("crown_diameter_min_m"),
                crownDiameterMaxM = row.getBigDecimal("crown_diameter_max_m"),
                trunkCircumferenceCm = row.getBigDecimal("trunk_circumference_cm"),
                measurementsEstimated = row.getBoolean("measurements_estimated"),
                updatedAt = row.getTimestamp("updated_at").toInstant(),
            )
        },
        id,
    ).singleOrNull()

    private val municipalityQuery = """
        SELECT id, name, ST_XMin(extent) AS west, ST_YMin(extent) AS south,
               ST_XMax(extent) AS east, ST_YMax(extent) AS north,
               source_date, last_successful_import_at, measurements_estimated, attribution, license
        FROM data_source WHERE enabled
    """.trimIndent()

    private val municipalityMapper = RowMapper { row, _ ->
        val west = row.getObject("west", Double::class.javaObjectType)
        Municipality(
            id = row.getString("id"),
            name = row.getString("name"),
            extent = if (west == null) null else BoundingBox(
                west, row.getDouble("south"), row.getDouble("east"), row.getDouble("north"),
            ),
            sourceDate = row.getObject("source_date", LocalDate::class.java),
            lastSuccessfulImportAt = row.getTimestamp("last_successful_import_at")?.toInstant(),
            measurementsEstimated = row.getBoolean("measurements_estimated"),
            attribution = row.getString("attribution"),
            license = row.getString("license"),
        )
    }

    fun municipalities(): List<Municipality> = db.query("$municipalityQuery ORDER BY id", municipalityMapper)

    fun municipality(id: String): Municipality? =
        db.query("$municipalityQuery AND id = ?", municipalityMapper, id).singleOrNull()
}
