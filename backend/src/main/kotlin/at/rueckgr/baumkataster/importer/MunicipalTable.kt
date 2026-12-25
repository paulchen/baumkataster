package at.rueckgr.baumkataster.importer

import org.apache.commons.csv.CSVFormat
import org.apache.commons.csv.DuplicateHeaderMode
import java.nio.file.Files
import java.nio.file.Path

internal fun String.positiveDecimal() =
    trim().replace(',', '.').toBigDecimalOrNull()?.takeIf { it.signum() > 0 }

internal fun locationWithin(lon: Double, lat: Double, longitude: ClosedFloatingPointRange<Double>,
                            latitude: ClosedFloatingPointRange<Double>): Location? =
    if (lon in longitude && lat in latitude) Location(lon, lat) else null

internal typealias Row = Map<String, String>

internal fun Row.value(key: String) = getValue(key).trim().takeUnless { it.isEmpty() || it == "-" }

internal fun Row.coordinate(key: String): Double =
    value(key)?.replace(',', '.')?.toDoubleOrNull() ?: Double.NaN

internal fun Row.localId(area: String, number: String, allowMissingArea: Boolean = false): String {
    val site = value(area).orEmpty()
    require(site.isNotEmpty() || allowMissingArea) { "Missing $area" }
    val tag = requireNotNull(value(number)) { "Missing $number" }
    return "${site.length}:$site:$tag"
}

internal fun readCsv(path: Path, required: Set<String>, consume: (Row) -> Unit) {
    val format = CSVFormat.DEFAULT.builder()
        .setDelimiter(';')
        .setHeader()
        .setSkipHeaderRecord(true)
        .setDuplicateHeaderMode(DuplicateHeaderMode.DISALLOW)
        .get()
    Files.newBufferedReader(path).use { input ->
        input.mark(1)
        if (input.read() != 0xfeff) input.reset()
        format.parse(input).use { csv ->
            require(csv.headerNames.containsAll(required)) { "Missing columns: ${required - csv.headerNames.toSet()}" }
            csv.forEach { record ->
                require(record.isConsistent) { "Incomplete CSV record ${record.recordNumber}" }
                consume(record.toMap())
            }
        }
    }
}

// These two municipal exports lack a single durable ID. Only collisions require coordinates.
// Rank within the group so tiny coordinate corrections do not churn IDs on every export.
internal class NumberedTrees {
    private val groups = linkedMapOf<String, MutableList<ImportedTree>>()

    fun add(tree: ImportedTree) {
        groups.getOrPut(tree.externalId) { mutableListOf() }.add(tree)
    }

    fun emit(consume: (ImportedTree) -> Unit): Int {
        var count = 0
        for ((key, group) in groups) {
            if (group.size > 1) {
                val points = group.map { it.location }
                require(null !in points && points.toSet().size == group.size) { "Ambiguous tree number $key" }
                group.sortWith(compareByDescending<ImportedTree> { it.location?.longitude }
                    .thenByDescending { it.location?.latitude })
            }
            group.forEachIndexed { index, tree ->
                consume(if (index == 0) tree else tree.copy(externalId = "duplicate:$index:$key"))
                count++
            }
        }
        return count
    }
}
