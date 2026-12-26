package at.rueckgr.baumkataster.importer

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import tools.jackson.core.JsonToken
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.node.ObjectNode
import java.net.URI
import java.nio.file.Path
import java.time.Year

@Component
class ViennaTreeImporter(
    private val downloader: DataDownloader,
    @Value("\${import.vienna.page.size:30000}") private val pageSize: Int,
) : TreeImporter {
    override val sourceId = "WIEN"
    private val log = LoggerFactory.getLogger(javaClass)
    private val mapper = JsonMapper.shared()
    private val reader = mapper.reader().without(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
    private val range = Regex("""(\d+)\s*-\s*(\d+)\s*m""")
    private val above = Regex(""">\s*(\d+)\s*m""")

    override fun read(source: URI, consume: (ImportedTree) -> Unit): Snapshot {
        require(pageSize > 0)
        var received = 0
        var expected = -1
        var lastObjectId = -1L
        val currentYear = Year.now().value
        val separator = if (source.rawQuery == null) "?" else "&"
        do {
            val url = URI.create("$source${separator}maxFeatures=$pageSize&sortBy=OBJECTID&startIndex=$received")
            val total = downloader.download(url) { file ->
                parsePage(file) { feature ->
                    val properties = feature.path("properties")
                    val order = properties.path("OBJECTID").asString("").toLongOrNull()
                    require(order != null && order > lastObjectId) { "Invalid or repeated Vienna page at $received" }
                    lastObjectId = order
                    consume(normalize(feature, currentYear))
                    received++
                }
            }
            require(expected == -1 || total == expected) { "Vienna count changed from $expected to $total" }
            expected = total
            log.info("Vienna received {} of {}", received, total)
        } while (received < expected)
        return Snapshot(expected)
    }

    private fun parsePage(file: Path, consume: (JsonNode) -> Unit): Int {
        var count = 0
        var matched = -1
        var returned = -1
        var collection = false
        mapper.createParser(file).use { parser ->
            require(parser.nextToken() == JsonToken.START_OBJECT)
            while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
                val name = parser.currentName()
                val token = parser.nextToken()
                when (name) {
                    "type" -> collection = parser.string == "FeatureCollection"
                    "numberMatched" -> matched = parser.intValue
                    "numberReturned" -> returned = parser.intValue
                    "features" -> {
                        require(token == JsonToken.START_ARRAY)
                        while (parser.nextToken() != JsonToken.END_ARRAY) {
                            require(parser.currentToken() == JsonToken.START_OBJECT && count < pageSize)
                            consume(reader.readTree(parser))
                            count++
                        }
                    }
                    else -> parser.skipChildren()
                }
            }
            require(parser.currentToken() == JsonToken.END_OBJECT && parser.nextToken() == null)
        }
        require(collection && count > 0 && count == returned && matched >= count) {
            "Invalid Vienna page: $count features, numberReturned=$returned, numberMatched=$matched"
        }
        return matched
    }

    internal fun normalize(feature: JsonNode, currentYear: Int): ImportedTree {
        val fields = feature.path("properties") as? ObjectNode ?: error("Missing GeoJSON properties")
        fun text(key: String) = fields.path(key).asString("").trim().ifBlank { null }
        val id = text("BAUM_ID")?.toLongOrNull()
        require(id != null && id > 0) { "Invalid BAUM_ID" }
        require(fields.has("GATTUNG_ART") && fields.has("BAUMHOEHE_TXT") && fields.has("KRONENDURCHMESSER_TXT")) {
            "Unexpected Vienna schema for BAUM_ID $id"
        }
        val geometry = feature.path("geometry")
        val coords = geometry.path("coordinates")
        val lon = coords.path(0).asDouble(Double.NaN)
        val lat = coords.path(1).asDouble(Double.NaN)
        val location = if (geometry.path("type").asString("") == "Point" &&
            lon in 16.0..16.7 && lat in 48.0..48.4
        ) Location(lon, lat) else null

        val name = text("GATTUNG_ART")?.takeUnless { it == "unbekannt" || it == "nicht bekannt" }
        val split = name != null && " (" in name
        // OBJECTID is a WFS row number and can change on a complete municipal refresh.
        fields.remove("OBJECTID")
        return ImportedTree(
            externalId = id.toString(),
            location = location,
            scientificName = if (split) name.substringBefore(" (") else null,
            commonName = if (split) name.substringAfter(" (").removeSuffix(")") else name,
            plantingYear = text("PFLANZJAHR")?.toIntOrNull()?.takeIf { it in 1..currentYear },
            plantingYearText = text("PFLANZJAHR_TXT"),
            height = measurement(text("BAUMHOEHE_TXT")),
            crown = measurement(text("KRONENDURCHMESSER_TXT")),
            circumference = text("STAMMUMFANG")?.positiveDecimal(),
            treeNumber = text("BAUMNUMMER"),
            rawData = fields.toString(),
        )
    }

    private fun measurement(value: String?): SizeRange? {
        if (value == null || value == "nicht bekannt") return null
        range.matchEntire(value)?.destructured?.let { (min, max) ->
            require(min.toInt() <= max.toInt()) { "Invalid measurement range: $value" }
            return SizeRange(min.toInt(), max.toInt())
        }
        above.matchEntire(value)?.let { return SizeRange(it.groupValues[1].toInt()) }
        error("Unknown measurement class: $value")
    }
}
