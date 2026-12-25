package at.rueckgr.baumkataster.importer

import java.math.BigDecimal
import java.net.URI
import java.time.LocalDate

interface TreeImporter {
    val sourceId: String

    /** Emit one row per source ID. File feeds have no independent provider count. */
    fun read(source: URI, consume: (ImportedTree) -> Unit): Snapshot
}

data class Snapshot(val expected: Int, val sourceDate: LocalDate? = null)

data class SizeRange(val min: BigDecimal, val max: BigDecimal? = null) {
    constructor(min: Int, max: Int? = null) : this(min.toBigDecimal(), max?.toBigDecimal())
}

fun BigDecimal.asMeasurement() = SizeRange(this, this)

data class Location(val longitude: Double, val latitude: Double)

data class ImportedTree(
    val externalId: String,
    // Preserve the ID of an invalid point so synchronization cannot delete the old tree.
    val location: Location?,
    val scientificName: String?,
    val commonName: String?,
    val plantingYear: Int?,
    val plantingYearText: String?,
    val height: SizeRange?,
    val crown: SizeRange?,
    val circumference: BigDecimal?,
    val treeNumber: String?,
    val rawData: String,
)
