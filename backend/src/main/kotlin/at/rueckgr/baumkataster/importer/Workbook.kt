package at.rueckgr.baumkataster.importer

import org.apache.poi.openxml4j.opc.OPCPackage
import org.apache.poi.openxml4j.opc.PackageAccess
import org.apache.poi.ss.usermodel.Comment
import org.apache.poi.ss.util.CellReference
import org.apache.poi.util.XMLHelper
import org.apache.poi.xssf.eventusermodel.XSSFReader
import org.apache.poi.xssf.eventusermodel.XSSFSheetXMLHandler
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.nio.file.Path

/** Stream the sole worksheet with raw numeric cells so dates and coordinates are locale independent. */
internal fun readWorkbook(file: Path, required: Set<String>, consume: (Row, Boolean) -> Unit) {
    OPCPackage.open(file.toFile(), PackageAccess.READ).use { pkg ->
        val reader = XSSFReader(pkg)
        val workbook = reader.workbookData.use { XMLHelper.newDocumentBuilder().parse(it) }
        val properties = workbook.getElementsByTagNameNS("*", "workbookPr").item(0) as? Element
        val date1904 = properties?.getAttribute("date1904") in setOf("1", "true")
        val rows = object : XSSFSheetXMLHandler.SheetContentsHandler {
            private var headers: Map<Int, String>? = null
            private val cells = mutableMapOf<Int, String>()

            override fun startRow(rowNum: Int) = cells.clear()

            override fun cell(reference: String, value: String?, comment: Comment?) {
                cells[CellReference(reference).col.toInt()] = value.orEmpty().trim()
            }

            override fun endRow(rowNum: Int) {
                if (cells.values.all(String::isBlank)) return
                val names = headers
                if (names == null) {
                    require(cells.values.containsAll(required) && cells.values.distinct().size == cells.size) {
                        "Missing or duplicate Innsbruck columns"
                    }
                    headers = cells.toMap()
                } else {
                    // Empty cells can be absent from XLSX entirely. Never shift later columns left.
                    consume(names.entries.associate { (index, key) -> key to cells[index].orEmpty() }, date1904)
                }
            }
        }
        val parser = XMLHelper.newXMLReader()
        parser.contentHandler = XSSFSheetXMLHandler(null, reader.sharedStringsTable, rows, false)
        val sheets = reader.sheetsData
        sheets.next().use { parser.parse(InputSource(it)) }
        require(!sheets.hasNext()) { "Unexpected additional Innsbruck worksheet" }
    }
}
