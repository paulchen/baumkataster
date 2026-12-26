package at.rueckgr.baumkataster.importer

import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.node.ObjectNode
import java.net.URI
import java.time.Year

@Component
class GrazTreeImporter(private val downloader: DataDownloader) : TreeImporter {
    override val sourceId = "GRAZ"
    private val mapper = JsonMapper.shared()

    private fun query(source: URI, parameters: String): JsonNode =
        downloader.download(URI.create("$source?where=1%3D1&$parameters")) { file ->
            val response = mapper.readTree(file)
            check(!response.has("error")) { "Graz ArcGIS error: ${response.path("error")}" }
            response
        }

    override fun read(source: URI, consume: (ImportedTree) -> Unit): Snapshot {
        val expected = query(source, "returnCountOnly=true&f=json").path("count").asInt(-1)
        require(expected > 0) { "Invalid Graz count: $expected" }
        var offset = 0
        var lastId = -1L
        val currentYear = Year.now().value
        while (offset < expected) {
            val page = query(
                source,
                "outFields=*&orderByFields=OBJEKT_ID&outSR=4326&resultRecordCount=1000&f=json&resultOffset=$offset",
            )
            val features = page.path("features")
            require(features.isArray && features.size() in 1..1000) { "Missing Graz page at $offset" }
            for (feature in features) {
                val fields = feature.path("attributes") as? ObjectNode ?: error("Missing Graz attributes")
                val id = fields.path("OBJEKT_ID").asLong(-1)
                require(id > lastId) { "Repeated or unordered Graz ID at $offset" }
                lastId = id
                consume(normalize(id, fields, feature.path("geometry"), currentYear))
            }
            offset += features.size()
            require(offset <= expected && page.path("exceededTransferLimit").asBoolean(false) == (offset < expected)) {
                "Graz transfer limit disagrees with count ($offset of $expected)"
            }
        }
        return Snapshot(expected)
    }

    private fun normalize(id: Long, fields: ObjectNode, point: JsonNode, currentYear: Int): ImportedTree {
        fun text(key: String): String? {
            require(fields.has(key)) { "Missing Graz field $key" }
            return fields.path(key).asString("").trim().ifBlank { null }
        }
        val planting = text("PFLANZJAHR")
        // Patron names are unrelated to the public tree details.
        fields.remove("BAUMPATENSCHAFT")
        return ImportedTree(
            externalId = id.toString(),
            location = locationWithin(point.path("x").asDouble(Double.NaN), point.path("y").asDouble(Double.NaN),
                15.3..15.6, 46.95..47.2),
            scientificName = text("BAUMART"),
            commonName = text("DEUTSCHE_BEZEICHNUNG"),
            plantingYear = planting?.toIntOrNull()?.takeIf { it in 1..currentYear },
            plantingYearText = planting,
            height = text("GESCHÄTZTE_BAUMHÖHE")?.positiveDecimal()?.asMeasurement(),
            crown = text("GESCHÄTZTER_KRONENDURCHMESSER")?.positiveDecimal()?.asMeasurement(),
            circumference = text("GESCHÄTZTER_STAMMUMFANG")?.positiveDecimal(),
            treeNumber = null,
            rawData = fields.toString(),
        )
    }
}
