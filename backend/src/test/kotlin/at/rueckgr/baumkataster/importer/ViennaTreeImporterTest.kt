package at.rueckgr.baumkataster.importer

import com.sun.net.httpserver.HttpServer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import tools.jackson.databind.json.JsonMapper
import java.net.InetSocketAddress
import java.net.URI
import java.util.zip.GZIPOutputStream

class ViennaTreeImporterTest {
    private val importer = ViennaTreeImporter(DataDownloader(), 1)
    private val mapper = JsonMapper.shared()

    private fun feature(id: Int) = """
        {"type":"Feature","geometry":{"type":"Point","coordinates":[16.37,48.20]},
         "properties":{"OBJECTID":$id,"BAUM_ID":${id + 50},"GATTUNG_ART":"Acer (Ahorn)",
          "PFLANZJAHR":0,"PFLANZJAHR_TXT":"nicht definiert","BAUMHOEHE":3,"BAUMHOEHE_TXT":"11-15 m",
          "KRONENDURCHMESSER_TXT":">21 m","STAMMUMFANG":0,"BAUMNUMMER":"7/B","BEZIRK":1}}
    """.trimIndent()

    private fun page(id: Int, total: Int) = """
        {"type":"FeatureCollection","features":[${feature(id)}],"numberReturned":1,"numberMatched":$total}
    """.trimIndent()

    @Test
    fun `normalize measurements and preserve unknown values without confusing class codes with metres`() {
        val tree = importer.normalize(mapper.readTree(feature(1)), 2026)
        assertThat(tree.height).isEqualTo(SizeRange(11, 15))
        assertThat(tree.crown).isEqualTo(SizeRange(21))
        assertThat(tree.location).isEqualTo(Location(16.37, 48.20))
        assertThat(tree.commonName).isEqualTo("Ahorn")
        assertThat(tree.scientificName).isEqualTo("Acer")
        assertThat(tree.plantingYear).isNull()
        assertThat(tree.circumference).isNull()
        assertThat(tree.rawData).contains("BEZIRK").doesNotContain("OBJECTID")
        val unclosed = feature(2).replace("Acer (Ahorn)", "Acer (Ahorn")
        assertThat(importer.normalize(mapper.readTree(unclosed), 2026).commonName).isEqualTo("Ahorn")
        val missing = feature(2).replace("11-15 m", "nicht bekannt").replace("16.37,48.20", "48.20,16.37")
        val invalid = importer.normalize(mapper.readTree(missing), 2026)
        assertThat(invalid.height).isNull()
        assertThat(invalid.location).isNull()
        assertThrows<IllegalArgumentException> {
            importer.normalize(mapper.readTree(missing.replace("BAUM_ID", "WRONG")), 2026)
        }
    }

    private fun readPages(vararg responses: String): List<String> {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/trees") { exchange ->
            val query = exchange.requestURI.query
            val offset = query.substringAfter("startIndex=").toInt()
            if ("sortBy=OBJECTID" !in query || offset !in responses.indices) {
                exchange.sendResponseHeaders(400, -1)
                exchange.close()
            } else {
                exchange.responseHeaders.add("Content-Encoding", "gzip")
                exchange.sendResponseHeaders(200, 0)
                GZIPOutputStream(exchange.responseBody).use { it.write(responses[offset].toByteArray()) }
            }
        }
        server.start()
        try {
            val ids = mutableListOf<String>()
            importer.read(URI("http://127.0.0.1:${server.address.port}/trees")) { ids.add(it.externalId) }
            return ids
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `read ordered pages over HTTP`() {
        assertThat(readPages(page(1, 2), page(2, 2))).containsExactly("51", "52")
    }

    @Test
    fun `refuse incomplete or unstable snapshots`() {
        assertThrows<IllegalArgumentException> { readPages(page(1, 2), page(1, 2)) }
        assertThrows<IllegalArgumentException> { readPages(page(1, 2), page(2, 3)) }
        assertThrows<IllegalArgumentException> { readPages(page(1, 1).replace("Returned\":1", "Returned\":2")) }
        assertThrows<tools.jackson.core.JacksonException> { readPages(page(1, 1).dropLast(2)) }
    }
}
