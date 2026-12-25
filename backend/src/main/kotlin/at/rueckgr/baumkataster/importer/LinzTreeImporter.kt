package at.rueckgr.baumkataster.importer

import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Component
class LinzTreeImporter(private val downloader: DataDownloader) : TreeImporter {
    override val sourceId = "LINZ"
    private val required = setOf(
        "Flaeche", "Gattung", "Art", "Sorte", "NameDeutsch", "Hoehe", "Schirmdurchmesser",
        "Stammumfang", "lon", "lat", "BaumNr", "DatumExport",
    )

    override fun read(source: URI, consume: (ImportedTree) -> Unit): Snapshot = downloader.download(source) { file ->
        val trees = NumberedTrees()
        var exportDate: LocalDate? = null
        readCsv(file, required) { row ->
            val date = LocalDate.parse(row.getValue("DatumExport"), DateTimeFormatter.BASIC_ISO_DATE)
            require(exportDate == null || date == exportDate) { "Mixed Linz export dates" }
            exportDate = date
            val name = listOfNotNull(row.value("Gattung"), row.value("Art"), row.value("Sorte"))
                .joinToString(" ").ifBlank { null }
            trees.add(
                ImportedTree(
                    externalId = row.localId("Flaeche", "BaumNr", allowMissingArea = true),
                    location = locationWithin(row.coordinate("lon"), row.coordinate("lat"), 14.15..14.5, 48.15..48.45),
                    scientificName = name,
                    commonName = row.value("NameDeutsch"),
                    plantingYear = null,
                    plantingYearText = null,
                    height = row.value("Hoehe")?.positiveDecimal()?.asMeasurement(),
                    crown = row.value("Schirmdurchmesser")?.positiveDecimal()?.asMeasurement(),
                    circumference = row.value("Stammumfang")?.positiveDecimal(),
                    treeNumber = row.value("BaumNr"),
                    rawData = JsonMapper.shared().writeValueAsString(row - "DatumExport"),
                ),
            )
        }
        Snapshot(trees.emit(consume), exportDate)
    }
}
