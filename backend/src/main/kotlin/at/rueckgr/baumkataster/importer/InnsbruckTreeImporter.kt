package at.rueckgr.baumkataster.importer

import org.apache.poi.ss.usermodel.DateUtil
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.nio.file.Files
import java.time.LocalDate
import java.time.Year
import java.time.format.DateTimeFormatter

@Component
class InnsbruckTreeImporter(private val downloader: DataDownloader) : TreeImporter {
    override val sourceId = "INNSBRUCK"
    private val mapper = JsonMapper.shared()
    private val required = setOf("Anlage", "Baumnummer", "Gattung_Dt", "Gattung_Lat", "Pflanzdatum", "Lon", "Lat")

    override fun read(source: URI, consume: (ImportedTree) -> Unit): Snapshot {
        val distribution = downloader.download(source) { metadata ->
            mapper.readTree(metadata).path("result").path("distributions")
                .filter { it.path("format").path("id").asString("") in setOf("CSV", "XLSX") }
                .maxByOrNull { it.path("modified").asString("") } ?: error("No Innsbruck CSV or XLSX distribution")
        }
        val url = URI.create(distribution.path("access_url").path(0).asString(""))
        require(url.scheme == source.scheme && url.authority == source.authority && url.path.startsWith("/api/hub/store/data/")) {
            "Unexpected Innsbruck distribution URL"
        }
        val modified = distribution.path("modified").asString("").takeIf { it.isNotBlank() }
            ?.let { LocalDate.parse(it.take(10)) }

        return downloader.download(url) { file ->
            val trees = NumberedTrees()
            val currentYear = Year.now().value
            // The catalogue labels the current XLSX workbook as CSV.
            val zip = Files.newInputStream(file).use { it.read() == 0x50 && it.read() == 0x4b }
            if (zip) {
                readWorkbook(file, required) { row, date1904 -> trees.add(normalize(row, currentYear, date1904)) }
            } else {
                readCsv(file, required) { row -> trees.add(normalize(row, currentYear, false)) }
            }
            Snapshot(trees.emit(consume), modified)
        }
    }

    private fun normalize(input: Row, currentYear: Int, date1904: Boolean): ImportedTree {
        val row = input.mapValues { repairEncoding(it.value) }
        val date = row.value("Pflanzdatum")?.let { plantingDate(it, date1904) }
        return ImportedTree(
            externalId = row.localId("Anlage", "Baumnummer"),
            location = locationWithin(row.coordinate("Lon"), row.coordinate("Lat"), 11.25..11.55, 47.15..47.36),
            scientificName = row.value("Gattung_Lat"),
            commonName = row.value("Gattung_Dt"),
            plantingYear = date?.take(4)?.toIntOrNull()?.takeIf { it in 1..currentYear },
            plantingYearText = date,
            height = null,
            crown = null,
            circumference = null,
            treeNumber = row.value("Baumnummer"),
            rawData = mapper.writeValueAsString(input - "OBJECTID"),
        )
    }

    private fun plantingDate(value: String, date1904: Boolean): String? {
        if (value.matches(Regex("""\d{4}"""))) return value
        val serial = value.replace(',', '.').toDoubleOrNull()
        if (serial != null) {
            if (serial !in 1.0..2958465.0) return null
            return DateUtil.getLocalDateTime(serial, date1904).toLocalDate().toString()
        }
        val text = value.substringBefore(' ').substringBefore('T')
        val format = if ('.' in text) DateTimeFormatter.ofPattern("d.M.uuuu") else DateTimeFormatter.ISO_LOCAL_DATE
        return runCatching { LocalDate.parse(text, format).toString() }.getOrNull()
    }

    private val windows = charset("windows-1252")

    internal fun repairEncoding(text: String): String {
        if ('Ã' !in text && 'Â' !in text) return text
        val encoded = text.toByteArray(windows)
        if (String(encoded, windows) != text) return text
        val decoded = String(encoded, Charsets.UTF_8)
        return if ('\uFFFD' in decoded) text else decoded
    }
}
