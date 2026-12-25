package at.rueckgr.baumkataster.importer

import java.net.URI

interface TreeImporter {
    val sourceId: String

    /** Emit one record per source ID and return the expected total from the provider. */
    fun read(source: URI, consume: (ImportedTree) -> Unit): Int
}

data class SizeRange(val min: Int, val max: Int? = null)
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
    val circumference: Int?,
    val treeNumber: String?,
    val rawData: String,
)
