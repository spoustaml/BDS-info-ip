package com.example.data.excel

import org.apache.poi.hssf.usermodel.HSSFWorkbook
import org.apache.poi.ss.usermodel.Cell
import org.apache.poi.ss.usermodel.CellType
import org.apache.poi.ss.usermodel.DateUtil
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.math.BigDecimal
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.SAXParserFactory

/**
 * Supports Excel 97-2003 (.xls binary BIFF8 & SpreadsheetML XML), modern Excel (.xlsx),
 * and delimited text (.csv / .tsv).
 */
object SpreadsheetCodec {

    fun parseFile(inputStream: InputStream, fileName: String): Result<ParsedTable> {
        return runCatching {
            val bytes = inputStream.readBytes()
            if (bytes.isEmpty()) {
                throw IllegalArgumentException("Soubor je prázdný.")
            }

            val lower = fileName.lowercase()
            val isZip = bytes.size >= 4 &&
                bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()
            val isOle2 = bytes.size >= 8 &&
                bytes[0] == 0xD0.toByte() && bytes[1] == 0xCF.toByte() &&
                bytes[2] == 0x11.toByte() && bytes[3] == 0xE0.toByte()

            when {
                isZip -> parseXlsx(ByteArrayInputStream(bytes), fileName)
                isOle2 -> parseXlsBinary(ByteArrayInputStream(bytes), fileName)
                looksLikeSpreadsheetXml(bytes) -> parseSpreadsheetXml2003(bytes, fileName)
                lower.endsWith(".xlsx") -> parseXlsx(ByteArrayInputStream(bytes), fileName)
                lower.endsWith(".xls") -> parseCsv(ByteArrayInputStream(bytes), fileName)
                else -> parseCsv(ByteArrayInputStream(bytes), fileName)
            }
        }
    }

    private fun looksLikeSpreadsheetXml(bytes: ByteArray): Boolean {
        val head = String(bytes.copyOfRange(0, minOf(bytes.size, 512)), StandardCharsets.UTF_8)
            .lowercase()
        return head.contains("schemas-microsoft-com:office:spreadsheet") ||
            (head.contains("<?xml") && head.contains("<workbook"))
    }

    private fun parseXlsBinary(inputStream: InputStream, fileName: String): ParsedTable {
        val rawRows = HSSFWorkbook(inputStream).use { workbook ->
            if (workbook.numberOfSheets == 0) {
                throw IllegalArgumentException("Soubor .xls neobsahuje žádný list.")
            }
            val sheet = workbook.getSheetAt(0)
            val rows = mutableListOf<List<String>>()
            for (rowIdx in sheet.firstRowNum..sheet.lastRowNum) {
                val row = sheet.getRow(rowIdx) ?: continue
                val lastCell = row.lastCellNum.toInt().coerceAtLeast(0)
                if (lastCell == 0) continue
                val cells = List(lastCell) { colIdx ->
                    formatPoiCell(row.getCell(colIdx))
                }
                if (cells.any { it.isNotBlank() }) {
                    rows.add(cells)
                }
            }
            rows
        }

        return buildParsedTable(fileName, rawRows)
    }

    private fun formatPoiCell(cell: Cell?): String {
        if (cell == null) return ""
        val effectiveType = if (cell.cellTypeEnum == CellType.FORMULA) {
            cell.cachedFormulaResultTypeEnum
        } else {
            cell.cellTypeEnum
        }

        return when (effectiveType) {
            CellType.STRING -> cell.stringCellValue?.trim() ?: ""
            CellType.BOOLEAN -> if (cell.booleanCellValue) "ANO" else "NE"
            CellType.NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) {
                    val fmt = SimpleDateFormat("dd.MM.yyyy", Locale.forLanguageTag("cs-CZ"))
                    fmt.format(cell.dateCellValue)
                } else {
                    BigDecimal.valueOf(cell.numericCellValue)
                        .stripTrailingZeros()
                        .toPlainString()
                }
            }
            CellType.BLANK, CellType._NONE -> ""
            CellType.ERROR -> ""
            else -> cell.toString().trim()
        }
    }

    private fun parseSpreadsheetXml2003(bytes: ByteArray, fileName: String): ParsedTable {
        val rawRows = mutableListOf<List<String>>()
        newSaxParser().parse(ByteArrayInputStream(bytes), object : DefaultHandler() {
            private var inTable = false
            private var inRow = false
            private var inData = false
            private var currentRow = mutableListOf<String>()
            private var nextColIndex = 0
            private val cellText = StringBuilder()

            override fun startElement(
                uri: String?,
                localName: String?,
                qName: String,
                attributes: Attributes
            ) {
                when (localTag(localName, qName)) {
                    "Table" -> if (!inTable && rawRows.isEmpty()) inTable = true
                    "Row" -> if (inTable) {
                        inRow = true
                        currentRow = mutableListOf()
                        nextColIndex = 0
                    }
                    "Cell" -> if (inRow) {
                        val idxAttr = attributes.getValue("ss:Index") ?: attributes.getValue("Index")
                        if (!idxAttr.isNullOrBlank()) {
                            idxAttr.toIntOrNull()?.let { nextColIndex = (it - 1).coerceAtLeast(0) }
                        }
                        cellText.clear()
                    }
                    "Data" -> if (inRow) inData = true
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inRow && inData) {
                    cellText.appendRange(ch, start, start + length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String) {
                when (localTag(localName, qName)) {
                    "Data" -> inData = false
                    "Cell" -> if (inRow) {
                        while (currentRow.size <= nextColIndex) currentRow.add("")
                        currentRow[nextColIndex] = cellText.toString().trim()
                        nextColIndex++
                    }
                    "Row" -> if (inRow) {
                        if (currentRow.any { it.isNotBlank() }) rawRows.add(currentRow)
                        inRow = false
                    }
                    "Table" -> inTable = false
                }
            }
        })

        return buildParsedTable(fileName, rawRows)
    }

    private fun parseXlsx(inputStream: InputStream, fileName: String): ParsedTable {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(inputStream).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    entries[entry.name] = zip.readBytes()
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        if (entries.isEmpty()) {
            throw IllegalArgumentException("Soubor .xlsx je prázdný nebo poškozený.")
        }

        val sharedStrings = entries["xl/sharedStrings.xml"]
            ?.let { parseSharedStrings(it) }
            ?: emptyList()

        val firstSheetPath = resolveFirstWorksheetPath(entries)
        val sheetBytes = entries[firstSheetPath]
            ?: entries.entries.firstOrNull {
                it.key.startsWith("xl/worksheets/sheet") && it.key.endsWith(".xml")
            }?.value
            ?: throw IllegalArgumentException("V souboru .xlsx nebyl nalezen žádný list s daty.")

        val rawRows = parseWorksheetXml(sheetBytes, sharedStrings)
            .filter { row -> row.any { it.isNotBlank() } }

        return buildParsedTable(fileName, rawRows)
    }

    private fun buildParsedTable(fileName: String, rawRows: List<List<String>>): ParsedTable {
        if (rawRows.isEmpty()) {
            throw IllegalArgumentException("Tabulka v Excelu neobsahuje žádné řádky.")
        }

        val maxCols = rawRows.maxOf { it.size }.coerceAtLeast(1)
        val headers = rawRows.first().let { firstRow ->
            List(maxCols) { idx ->
                val raw = firstRow.getOrElse(idx) { "" }.trim()
                if (raw.isNotEmpty()) raw else "Sloupec ${idx + 1}"
            }
        }

        val dataRows = rawRows.drop(1).map { row ->
            List(maxCols) { idx -> row.getOrElse(idx) { "" }.trim() }
        }

        return ParsedTable(fileName = fileName, headers = headers, rows = dataRows)
    }

    private fun resolveFirstWorksheetPath(entries: Map<String, ByteArray>): String {
        val workbookBytes = entries["xl/workbook.xml"] ?: return "xl/worksheets/sheet1.xml"
        val relsBytes = entries["xl/_rels/workbook.xml.rels"] ?: return "xl/worksheets/sheet1.xml"

        val relMap = mutableMapOf<String, String>()
        runCatching {
            newSaxParser().parse(ByteArrayInputStream(relsBytes), object : DefaultHandler() {
                override fun startElement(
                    uri: String?,
                    localName: String?,
                    qName: String,
                    attributes: Attributes
                ) {
                    if (localTag(localName, qName) == "Relationship") {
                        val id = attributes.getValue("Id")
                        val target = attributes.getValue("Target")
                        if (!id.isNullOrBlank() && !target.isNullOrBlank()) {
                            val normalized = when {
                                target.startsWith("/") -> target.removePrefix("/")
                                target.startsWith("xl/") -> target
                                else -> "xl/$target"
                            }
                            relMap[id] = normalized
                        }
                    }
                }
            })
        }

        var resolvedPath: String? = null
        runCatching {
            newSaxParser().parse(ByteArrayInputStream(workbookBytes), object : DefaultHandler() {
                override fun startElement(
                    uri: String?,
                    localName: String?,
                    qName: String,
                    attributes: Attributes
                ) {
                    if (resolvedPath == null && localTag(localName, qName) == "sheet") {
                        for (i in 0 until attributes.length) {
                            val attrName = attributes.getQName(i)
                            if (attrName == "id" || attrName.endsWith(":id")) {
                                val rId = attributes.getValue(i)
                                val target = relMap[rId]
                                if (!target.isNullOrBlank()) {
                                    resolvedPath = target
                                    break
                                }
                            }
                        }
                    }
                }
            })
        }

        return resolvedPath ?: "xl/worksheets/sheet1.xml"
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val list = mutableListOf<String>()
        newSaxParser().parse(ByteArrayInputStream(bytes), object : DefaultHandler() {
            private var inSi = false
            private var inT = false
            private val currentText = StringBuilder()

            override fun startElement(
                uri: String?,
                localName: String?,
                qName: String,
                attributes: Attributes
            ) {
                when (localTag(localName, qName)) {
                    "si" -> {
                        inSi = true
                        currentText.clear()
                    }
                    "t" -> if (inSi) inT = true
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inSi && inT) {
                    currentText.appendRange(ch, start, start + length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String) {
                when (localTag(localName, qName)) {
                    "t" -> inT = false
                    "si" -> {
                        list.add(currentText.toString())
                        inSi = false
                    }
                }
            }
        })
        return list
    }

    private fun parseWorksheetXml(bytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        newSaxParser().parse(ByteArrayInputStream(bytes), object : DefaultHandler() {
            private var inRow = false
            private var currentRow = mutableListOf<String>()
            private var currentCellColIndex = 0
            private var currentCellType = ""
            private var inValueTag = false
            private var inInlineTextTag = false
            private val cellText = StringBuilder()

            override fun startElement(
                uri: String?,
                localName: String?,
                qName: String,
                attributes: Attributes
            ) {
                when (localTag(localName, qName)) {
                    "row" -> {
                        inRow = true
                        currentRow = mutableListOf()
                    }
                    "c" -> if (inRow) {
                        val cellRef = attributes.getValue("r")
                        currentCellColIndex = if (!cellRef.isNullOrBlank()) {
                            columnRefToIndex(cellRef)
                        } else {
                            currentRow.size
                        }
                        currentCellType = attributes.getValue("t") ?: ""
                        cellText.clear()
                    }
                    "v" -> if (inRow) inValueTag = true
                    "t" -> if (inRow && currentCellType == "inlineStr") inInlineTextTag = true
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inRow && (inValueTag || inInlineTextTag)) {
                    cellText.appendRange(ch, start, start + length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String) {
                when (localTag(localName, qName)) {
                    "v" -> inValueTag = false
                    "t" -> inInlineTextTag = false
                    "c" -> if (inRow) {
                        val rawValue = cellText.toString()
                        val decoded = when (currentCellType) {
                            "s" -> {
                                val idx = rawValue.trim().toIntOrNull()
                                if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else rawValue
                            }
                            "b" -> if (rawValue.trim() == "1") "ANO" else "NE"
                            "inlineStr", "str", "e" -> rawValue
                            else -> formatNumericCell(rawValue)
                        }
                        while (currentRow.size <= currentCellColIndex) {
                            currentRow.add("")
                        }
                        currentRow[currentCellColIndex] = decoded
                    }
                    "row" -> if (inRow) {
                        rows.add(currentRow)
                        inRow = false
                    }
                }
            }
        })
        return rows
    }

    private fun newSaxParser() = SAXParserFactory.newInstance().apply {
        isNamespaceAware = true
    }.newSAXParser()

    private fun localTag(localName: String?, qName: String): String {
        val raw = if (!localName.isNullOrBlank()) localName else qName
        return raw.substringAfter(':')
    }

    private fun columnRefToIndex(ref: String): Int {
        var col = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') {
                col = col * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                col = col * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return (col - 1).coerceAtLeast(0)
    }

    private fun formatNumericCell(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return runCatching {
            BigDecimal(trimmed).stripTrailingZeros().toPlainString()
        }.getOrDefault(trimmed)
    }

    private fun parseCsv(inputStream: InputStream, fileName: String): ParsedTable {
        val text = BufferedReader(InputStreamReader(inputStream, StandardCharsets.UTF_8)).use { reader ->
            reader.readText()
        }.removePrefix("\uFEFF")

        val lines = splitCsvRecords(text)
        if (lines.isEmpty()) {
            throw IllegalArgumentException("Soubor CSV je prázdný.")
        }

        val firstLine = lines.first()
        val delimiter = detectDelimiter(firstLine)
        val rawRows = lines.map { parseCsvLine(it, delimiter) }
            .filter { row -> row.any { it.isNotBlank() } }

        return buildParsedTable(fileName, rawRows)
    }

    private fun detectDelimiter(sample: String): Char {
        val candidates = listOf(';', ',', '\t')
        return candidates.maxByOrNull { delim ->
            var count = 0
            var inQuotes = false
            for (ch in sample) {
                if (ch == '"') inQuotes = !inQuotes
                else if (!inQuotes && ch == delim) count++
            }
            count
        } ?: ';'
    }

    private fun splitCsvRecords(content: String): List<String> {
        val records = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < content.length) {
            val ch = content[i]
            if (ch == '"') {
                inQuotes = !inQuotes
                current.append(ch)
            } else if ((ch == '\n' || ch == '\r') && !inQuotes) {
                if (ch == '\r' && i + 1 < content.length && content[i + 1] == '\n') {
                    i++
                }
                if (current.isNotEmpty()) {
                    records.add(current.toString())
                    current.clear()
                }
            } else {
                current.append(ch)
            }
            i++
        }
        if (current.isNotEmpty()) {
            records.add(current.toString())
        }
        return records
    }

    private fun parseCsvLine(line: String, delimiter: Char): List<String> {
        val fields = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (ch == '"') {
                if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                    current.append('"')
                    i++
                } else {
                    inQuotes = !inQuotes
                }
            } else if (ch == delimiter && !inQuotes) {
                fields.add(current.toString())
                current.clear()
            } else {
                current.append(ch)
            }
            i++
        }
        fields.add(current.toString())
        return fields
    }

    fun writeCsv(outputStream: OutputStream, headers: List<String>, rows: List<List<String>>) {
        outputStream.use { out ->
            out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
            val sb = StringBuilder()
            sb.appendLine(headers.joinToString(";") { escapeCsv(it) })
            rows.forEach { row ->
                val padded = List(headers.size) { idx -> row.getOrElse(idx) { "" } }
                sb.appendLine(padded.joinToString(";") { escapeCsv(it) })
            }
            out.write(sb.toString().toByteArray(StandardCharsets.UTF_8))
        }
    }

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.contains(';') || value.contains(',') ||
            value.contains('"') || value.contains('\n') || value.contains('\r')
        return if (needsQuotes) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    fun writeXlsx(
        outputStream: OutputStream,
        sheetName: String,
        headers: List<String>,
        rows: List<List<String>>
    ) {
        val safeSheetName = sanitizeXml(sheetName).take(31).ifBlank { "Data" }
        ZipOutputStream(outputStream).use { zip ->
            fun addEntry(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(StandardCharsets.UTF_8))
                zip.closeEntry()
            }

            addEntry(
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
</Types>"""
            )

            addEntry(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""
            )

            addEntry(
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""
            )

            addEntry(
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="$safeSheetName" sheetId="1" r:id="rId1"/>
  </sheets>
</workbook>"""
            )

            addEntry(
                "xl/styles.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="2">
    <font><sz val="11"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
  </fonts>
  <fills count="3">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF0C3D6E"/></patternFill></fill>
  </fills>
  <borders count="1">
    <border><left/><right/><top/><bottom/><diagonal/></border>
  </borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="2">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/>
  </cellXfs>
</styleSheet>"""
            )

            val sheetXml = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")

                fun appendRow(rowIndex1Based: Int, values: List<String>, isHeader: Boolean) {
                    append("""<row r="$rowIndex1Based">""")
                    values.forEachIndexed { colIndex, value ->
                        val ref = "${indexToColRef(colIndex)}$rowIndex1Based"
                        val styleAttr = if (isHeader) """ s="1"""" else ""
                        val escaped = sanitizeXml(value)
                        append("""<c r="$ref" t="inlineStr"$styleAttr><is><t xml:space="preserve">$escaped</t></is></c>""")
                    }
                    append("</row>")
                }

                appendRow(1, headers, isHeader = true)
                rows.forEachIndexed { index, row ->
                    val padded = List(headers.size) { colIdx -> row.getOrElse(colIdx) { "" } }
                    appendRow(index + 2, padded, isHeader = false)
                }
                append("</sheetData></worksheet>")
            }
            addEntry("xl/worksheets/sheet1.xml", sheetXml)
        }
    }

    private fun indexToColRef(index: Int): String {
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.append(('A' + rem))
            n = (n - 1) / 26
        }
        return sb.reverse().toString()
    }

    private fun sanitizeXml(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> {
                    val code = ch.code
                    if (code == 0x9 || code == 0xA || code == 0xD || code >= 0x20) {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }
}
