package at.rueckgr.baumkataster.importer

import com.sun.net.httpserver.HttpServer
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.URI
import java.time.LocalDate

class MunicipalImportersTest {
    private val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { start() }
    private val base = URI("http://127.0.0.1:${http.address.port}")
    private val downloader = DataDownloader()

    @AfterEach
    fun close() = http.stop(0)

    private fun serve(path: String, body: (String) -> ByteArray): URI {
        http.createContext(path) { request ->
            val bytes = body(request.requestURI.query.orEmpty())
            request.sendResponseHeaders(200, bytes.size.toLong())
            request.responseBody.use { it.write(bytes) }
        }
        return base.resolve(path)
    }

    private fun grazPage(id: Int, more: Boolean) = """
        {"features":[{"attributes":{"OBJEKT_ID":$id,"BAUMART":"Acer",
          "DEUTSCHE_BEZEICHNUNG":"Ahorn","PFLANZJAHR":"2018","BAUMPATENSCHAFT":"private",
          "GESCHÄTZTE_BAUMHÖHE":6.5,"GESCHÄTZTER_KRONENDURCHMESSER":0.7,
          "GESCHÄTZTER_STAMMUMFANG":32.5},"geometry":{"x":15.42,"y":47.07}}],
          "exceededTransferLimit":$more}
    """.trimIndent()

    @Test
    fun `Graz follows actual returned page lengths and preserves estimated decimals`() {
        val url = serve("/query") { query ->
            when {
                "returnCountOnly=true" in query -> """{"count":2}"""
                "resultOffset=0" in query -> grazPage(71, true)
                "resultOffset=1" in query -> grazPage(88, false)
                else -> error("Unexpected query: $query")
            }.toByteArray()
        }
        val rows = mutableListOf<ImportedTree>()
        val snapshot = GrazTreeImporter(downloader).read(url, rows::add)
        assertThat(snapshot.expected).isEqualTo(2)
        assertThat(rows.map { it.externalId }).containsExactly("71", "88")
        val first = rows.first()
        assertThat(first.height).isEqualTo(SizeRange("6.5".toBigDecimal(), "6.5".toBigDecimal()))
        assertThat(first.crown?.min).isEqualByComparingTo("0.7")
        assertThat(first.circumference).isEqualByComparingTo("32.5")
        assertThat(first.plantingYear).isEqualTo(2018)
        assertThat(first.rawData).doesNotContain("private")
    }

    @Test
    fun `Graz rejects API errors duplicate IDs and premature last pages`() {
        val importer = GrazTreeImporter(downloader)
        val error = serve("/failed") { """{"error":{"code":500}}""".toByteArray() }
        assertThrows<IllegalStateException> { importer.read(error) {} }
        for (more in listOf(true, false)) {
            val url = serve("/page-$more") { query ->
                if ("returnCountOnly=true" in query) """{"count":2}""".toByteArray()
                else grazPage(42, more).toByteArray()
            }
            assertThrows<IllegalArgumentException> { importer.read(url) {} }
        }
    }

    private val linzHeader = "\uFEFFBaumNr;Flaeche;Gattung;Art;Sorte;NameDeutsch;Hoehe;Schirmdurchmesser;Stammumfang;lon;lat;DatumExport"
    private val linzRow = "011;556;Tilia;cordata; -;\"Winter;Linde\";5,5;-2;;14.28;48.31;20260701"

    private fun readLinz(path: String, vararg records: String): List<ImportedTree> {
        val url = serve(path) { (linzHeader + "\n" + records.joinToString("\n")).toByteArray() }
        val rows = mutableListOf<ImportedTree>()
        val summary = LinzTreeImporter(downloader).read(url, rows::add)
        assertThat(summary.expected).isEqualTo(records.size)
        assertThat(summary.sourceDate).isEqualTo(LocalDate.of(2026, 7, 1))
        return rows
    }

    @Test
    fun `Linz resolves repeated numbers independently of row order or small corrections`() {
        val other = linzRow.replace("14.28", "14.27")
        val first = readLinz("/a", linzRow, other)
        val second = readLinz("/b", other.replace("14.27", "14.270001"), linzRow)
        assertThat(first.map { it.externalId }).doesNotHaveDuplicates().isEqualTo(second.map { it.externalId })
        assertThat(first.first()).isEqualTo(second.first())
        val tree = first.first()
        assertThat(tree.treeNumber).isEqualTo("011")
        assertThat(tree.scientificName).isEqualTo("Tilia cordata")
        assertThat(tree.commonName).isEqualTo("Winter;Linde")
        assertThat(tree.height?.min).isEqualByComparingTo("5.5")
        assertThat(tree.crown).isNull()
        assertThat(tree.circumference).isNull()
        assertThat(tree.rawData).doesNotContain("DatumExport")
        val missing = readLinz("/missing", linzRow.replace("011;556;", "999FL;;")).single()
        assertThat(missing.treeNumber).isEqualTo("999FL")
    }

    @Test
    fun `Linz rejects ambiguous keys partial rows and mixed exports`() {
        assertThrows<IllegalArgumentException> { readLinz("/duplicate", linzRow, linzRow) }
        assertThrows<IllegalArgumentException> { readLinz("/partial", linzRow.substringBeforeLast(';')) }
        assertThrows<IllegalArgumentException> { readLinz("/mixed", linzRow, linzRow.replace("20260701", "20260630")) }
    }

    private val header = "Anlage;Baumnummer;Gattung_Dt;Gattung_Lat;Pflanzdatum;Lon;Lat;OBJECTID"

    private fun readInnsbruck(data: ByteArray): List<ImportedTree> {
        val resource = serve("/api/hub/store/data/new-id") { data }
        val url = serve("/catalogue") {
            """{"result":{"distributions":[{"format":{"id":"CSV"},"access_url":["$resource"],
                "modified":"2026-01-14T00:00:00"}]}}""".toByteArray()
        }
        val rows = mutableListOf<ImportedTree>()
        val snapshot = InnsbruckTreeImporter(downloader).read(url, rows::add)
        assertThat(snapshot.sourceDate).isEqualTo(LocalDate.of(2026, 1, 14))
        return rows
    }

    @Test
    fun `Innsbruck discovers XLSX despite CSV label and reads sparse date cells`() {
        val output = ByteArrayOutputStream()
        XSSFWorkbook().use { book ->
            val sheet = book.createSheet()
            val titles = sheet.createRow(0)
            header.split(';').forEachIndexed { index, value -> titles.createCell(index).setCellValue(value) }
            for (i in 1..2) {
                val row = sheet.createRow(i)
                row.createCell(0).setCellValue("StraÃŸe")
                row.createCell(1).setCellValue(19.0)
                row.createCell(2).setCellValue("SÃ¤ulenfÃ¶rmige Zierkirsche")
                row.createCell(3).setCellValue("Prunus")
                if (i == 2) row.createCell(4).setCellValue(45217.0)
                row.createCell(5).setCellValue(11.4 + i * 0.01)
                row.createCell(6).setCellValue(47.26)
                row.createCell(7).setCellValue(i.toDouble())
            }
            book.write(output)
        }
        val rows = readInnsbruck(output.toByteArray())
        assertThat(rows.map { it.externalId }).doesNotHaveDuplicates().allMatch { "Straße" in it }
        assertThat(rows.map { it.plantingYear }).containsExactlyInAnyOrder(null, 2023)
        assertThat(rows.first().commonName).isEqualTo("Säulenförmige Zierkirsche")
        assertThat(rows.last().location?.latitude).isEqualTo(47.26)
        assertThat(rows.first().rawData).doesNotContain("OBJECTID")
    }

    @Test
    fun `Innsbruck also accepts a genuine CSV without damaging German characters`() {
        val row = readInnsbruck(("$header\nHötting;15;Weißbirke;Betula;1.4.2000;11,40;47,25;101").toByteArray()).single()
        assertThat(row.commonName).isEqualTo("Weißbirke")
        assertThat(row.location).isEqualTo(Location(11.4, 47.25))
        assertThat(row.plantingYear).isEqualTo(2000)
        assertThat(row.height).isNull()
    }

    @Test
    fun `Innsbruck refuses unexpected download hosts`() {
        val url = serve("/catalogue") {
            """{"result":{"distributions":[{"format":{"id":"CSV"},
                "access_url":["https://invalid.example/api/hub/store/data/1"]}]}}""".toByteArray()
        }
        assertThrows<IllegalArgumentException> { InnsbruckTreeImporter(downloader).read(url) {} }
    }
}
