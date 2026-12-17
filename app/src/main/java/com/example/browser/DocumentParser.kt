package com.example.browser

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.zip.ZipInputStream

enum class DocumentKind(val badge: String, val label: String) {
    PDF("PDF", "PDF Document"),
    WORD("DOC", "Word Document"),
    EXCEL("XLS", "Excel Spreadsheet"),
    POWERPOINT("PPT", "PowerPoint Presentation"),
    UNKNOWN("FILE", "Document")
}

sealed interface WordBlock {
    data class Heading(val level: Int, val text: String) : WordBlock
    data class Paragraph(val text: String, val isBold: Boolean = false, val isItalic: Boolean = false) : WordBlock
    data class BulletItem(val text: String, val ordered: Boolean = false) : WordBlock
    data class Table(val rows: List<List<String>>) : WordBlock
}

data class ExcelSheet(
    val name: String,
    val rows: List<List<String>>
)

data class PptSlide(
    val number: Int,
    val title: String,
    val bullets: List<String>,
    val tables: List<List<List<String>>> = emptyList(),
    val notes: String = ""
)

sealed interface ParsedDocument {
    val title: String
    val kind: DocumentKind

    data class PdfDocument(
        override val title: String,
        val filePath: String,
        val pageCount: Int
    ) : ParsedDocument {
        override val kind: DocumentKind = DocumentKind.PDF
    }

    data class WordDocument(
        override val title: String,
        val blocks: List<WordBlock>,
        val note: String? = null
    ) : ParsedDocument {
        override val kind: DocumentKind = DocumentKind.WORD
    }

    data class ExcelDocument(
        override val title: String,
        val sheets: List<ExcelSheet>,
        val note: String? = null
    ) : ParsedDocument {
        override val kind: DocumentKind = DocumentKind.EXCEL
    }

    data class PowerPointDocument(
        override val title: String,
        val slides: List<PptSlide>,
        val note: String? = null
    ) : ParsedDocument {
        override val kind: DocumentKind = DocumentKind.POWERPOINT
    }
}

sealed interface DocumentReaderState {
    data object Idle : DocumentReaderState
    data class Loading(val title: String) : DocumentReaderState
    data class Ready(
        val document: ParsedDocument,
        val sourceUri: Uri,
        val mimeType: String
    ) : DocumentReaderState
    data class Error(
        val title: String,
        val message: String,
        val sourceUri: Uri?,
        val mimeType: String?
    ) : DocumentReaderState
}

object DocumentParser {

    private const val MAX_ZIP_ENTRY_BYTES = 12 * 1024 * 1024
    private const val MAX_ZIP_TOTAL_BYTES = 32 * 1024 * 1024

    fun detectDocumentKind(fileName: String?, mimeType: String?): DocumentKind {
        val ext = fileName
            ?.substringBefore('?')
            ?.substringBefore('#')
            ?.substringAfterLast('.', "")
            ?.lowercase(Locale.US)
            .orEmpty()
        val mime = mimeType?.lowercase(Locale.US).orEmpty()

        return when {
            ext == "pdf" || mime == "application/pdf" -> DocumentKind.PDF
            ext in setOf("doc", "docx", "docm", "rtf") ||
                mime.contains("wordprocessingml") ||
                mime == "application/msword" ||
                mime == "application/rtf" -> DocumentKind.WORD
            ext in setOf("xls", "xlsx", "xlsm", "csv", "tsv") ||
                mime.contains("spreadsheetml") ||
                mime == "application/vnd.ms-excel" ||
                mime == "text/csv" ||
                mime == "text/comma-separated-values" ||
                mime == "text/tab-separated-values" -> DocumentKind.EXCEL
            ext in setOf("ppt", "pptx", "pptm") ||
                mime.contains("presentationml") ||
                mime == "application/vnd.ms-powerpoint" -> DocumentKind.POWERPOINT
            else -> DocumentKind.UNKNOWN
        }
    }

    fun resolveDisplayName(context: Context, uri: Uri, fallback: String = "Document"): String {
        if (uri.scheme == "file") {
            val name = uri.lastPathSegment?.substringAfterLast('/')
            if (!name.isNullOrBlank()) return name
        }
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val valStr = cursor.getString(idx)
                        if (!valStr.isNullOrBlank()) return valStr
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: fallback
    }

    fun parseUri(
        context: Context,
        uri: Uri,
        mimeTypeHint: String? = null,
        nameHint: String? = null
    ): Result<ParsedDocument> = runCatching {
        val displayName = nameHint?.takeIf { it.isNotBlank() } ?: resolveDisplayName(context, uri)
        val mime = mimeTypeHint?.takeIf { it.isNotBlank() } ?: context.contentResolver.getType(uri)
        val kind = detectDocumentKind(displayName, mime)
        require(kind != DocumentKind.UNKNOWN) {
            "Unsupported document format ($displayName). Supported: PDF, Word, Excel, PowerPoint, CSV."
        }

        val cacheDir = File(context.cacheDir, "doc_reader").apply { mkdirs() }
        // Clean older cached previews (> 20MB or > 8 files)
        cacheDir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(8)?.forEach {
            runCatching { it.delete() }
        }

        when (kind) {
            DocumentKind.PDF -> {
                val localFile = copyUriToCacheFile(context, uri, cacheDir, displayName)
                val pfd = ParcelFileDescriptor.open(localFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val pageCount = pfd.use { descriptor ->
                    PdfRenderer(descriptor).use { renderer -> renderer.pageCount }
                }
                require(pageCount > 0) { "This PDF has no readable pages." }
                ParsedDocument.PdfDocument(
                    title = displayName,
                    filePath = localFile.absolutePath,
                    pageCount = pageCount
                )
            }
            DocumentKind.WORD -> {
                val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
                openInputStream(context, uri).use { stream ->
                    if (ext == "docx" || ext == "docm" || mime?.contains("wordprocessingml") == true) {
                        parseDocxStream(displayName, stream)
                    } else if (ext == "rtf" || mime == "application/rtf") {
                        val raw = stream.readBytes()
                        val clean = stripRtf(String(raw, Charsets.UTF_8))
                        val blocks = clean.lines()
                            .map { it.trim() }
                            .filter { it.isNotBlank() }
                            .map { WordBlock.Paragraph(it) }
                        ParsedDocument.WordDocument(title = displayName, blocks = blocks)
                    } else {
                        val raw = stream.readBytes()
                        if (isZipHeader(raw)) {
                            parseDocxStream(displayName, ByteArrayInputStream(raw))
                        } else {
                            parseLegacyDocBytes(displayName, raw)
                        }
                    }
                }
            }
            DocumentKind.EXCEL -> {
                val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
                openInputStream(context, uri).use { stream ->
                    if (ext == "csv" || ext == "tsv" || mime?.contains("csv") == true || mime?.contains("tab-separated") == true) {
                        val text = String(stream.readBytes(), Charsets.UTF_8)
                        val sep = if (ext == "tsv" || mime?.contains("tab-separated") == true) '\t' else null
                        val rows = parseCsvText(text, forcedSeparator = sep)
                        ParsedDocument.ExcelDocument(
                            title = displayName,
                            sheets = listOf(ExcelSheet(name = "Sheet 1", rows = rows))
                        )
                    } else if (ext == "xlsx" || ext == "xlsm" || mime?.contains("spreadsheetml") == true) {
                        parseXlsxStream(displayName, stream)
                    } else {
                        val raw = stream.readBytes()
                        if (isZipHeader(raw)) {
                            parseXlsxStream(displayName, ByteArrayInputStream(raw))
                        } else {
                            parseLegacyXlsBytes(displayName, raw)
                        }
                    }
                }
            }
            DocumentKind.POWERPOINT -> {
                val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
                openInputStream(context, uri).use { stream ->
                    if (ext == "pptx" || ext == "pptm" || mime?.contains("presentationml") == true) {
                        parsePptxStream(displayName, stream)
                    } else {
                        val raw = stream.readBytes()
                        if (isZipHeader(raw)) {
                            parsePptxStream(displayName, ByteArrayInputStream(raw))
                        } else {
                            parseLegacyPptBytes(displayName, raw)
                        }
                    }
                }
            }
            DocumentKind.UNKNOWN -> error("Unsupported document")
        }
    }

    private fun openInputStream(context: Context, uri: Uri): InputStream {
        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            return File(uri.path!!).inputStream()
        }
        return context.contentResolver.openInputStream(uri)
            ?: error("Unable to open document stream")
    }

    private fun copyUriToCacheFile(
        context: Context,
        uri: Uri,
        cacheDir: File,
        displayName: String
    ): File {
        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            val f = File(uri.path!!)
            if (f.exists() && f.canRead()) return f
        }
        val safe = BrowserDownloadHelper.sanitizeFileName(displayName, "document.pdf")
        val target = File(cacheDir, "${System.currentTimeMillis()}_$safe")
        openInputStream(context, uri).use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        return target
    }

    private fun isZipHeader(bytes: ByteArray): Boolean {
        return bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            (bytes[2] == 0x03.toByte() || bytes[2] == 0x05.toByte())
    }

    private fun readZipEntries(input: InputStream, pathPrefixFilter: (String) -> Boolean): Map<String, ByteArray> {
        val entries = linkedMapOf<String, ByteArray>()
        var totalBytes = 0L
        ZipInputStream(input).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val name = entry.name.replace('\\', '/')
                if (!entry.isDirectory && pathPrefixFilter(name)) {
                    val data = zis.readBoundedBytes(MAX_ZIP_ENTRY_BYTES)
                    totalBytes += data.size
                    if (totalBytes <= MAX_ZIP_TOTAL_BYTES) {
                        entries[name] = data
                    }
                }
                zis.closeEntry()
            }
        }
        return entries
    }

    private fun InputStream.readBoundedBytes(maxBytes: Int): ByteArray {
        val buffer = ByteArray(8192)
        val out = java.io.ByteArrayOutputStream()
        var total = 0
        while (total < maxBytes) {
            val read = read(buffer, 0, minOf(buffer.size, maxBytes - total))
            if (read <= 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    private fun newXmlParser(bytes: ByteArray): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
        }
        return factory.newPullParser().apply {
            setInput(ByteArrayInputStream(bytes), "UTF-8")
        }
    }

    // ==================== WORD (.docx / .doc) ====================

    fun parseDocxStream(title: String, input: InputStream): ParsedDocument.WordDocument {
        val entries = readZipEntries(input) { name ->
            name == "word/document.xml"
        }
        val docBytes = entries["word/document.xml"]
            ?: error("word/document.xml not found in Word file")

        val blocks = mutableListOf<WordBlock>()
        val parser = newXmlParser(docBytes)

        var inParagraph = false
        var inTable = false
        var inTableCell = false
        var inRunProps = false
        var inText = false

        val paraBuffer = StringBuilder()
        var paraStyle = ""
        var paraIsBullet = false
        var paraBold = false
        var paraItalic = false

        var currentTableRows = mutableListOf<List<String>>()
        var currentRowCells = mutableListOf<String>()
        val cellBuffer = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name
                    when (tag) {
                        "w:tbl" -> {
                            inTable = true
                            currentTableRows = mutableListOf()
                        }
                        "w:tr" -> {
                            if (inTable) currentRowCells = mutableListOf()
                        }
                        "w:tc" -> {
                            if (inTable) {
                                inTableCell = true
                                cellBuffer.clear()
                            }
                        }
                        "w:p" -> {
                            inParagraph = true
                            paraBuffer.clear()
                            paraStyle = ""
                            paraIsBullet = false
                            paraBold = false
                            paraItalic = false
                        }
                        "w:pStyle" -> {
                            if (inParagraph) {
                                paraStyle = parser.getAttributeValue(null, "w:val")
                                    ?: parser.getAttributeValue(null, "val").orEmpty()
                            }
                        }
                        "w:numPr" -> {
                            if (inParagraph) paraIsBullet = true
                        }
                        "w:rPr" -> inRunProps = true
                        "w:b" -> if (inRunProps) {
                            val v = parser.getAttributeValue(null, "w:val")
                            if (v != "0" && v != "false") paraBold = true
                        }
                        "w:i" -> if (inRunProps) {
                            val v = parser.getAttributeValue(null, "w:val")
                            if (v != "0" && v != "false") paraItalic = true
                        }
                        "w:t", "w:delText" -> inText = true
                        "w:tab" -> {
                            if (inTableCell) cellBuffer.append("  ")
                            else if (inParagraph) paraBuffer.append("    ")
                        }
                        "w:br", "w:cr" -> {
                            if (inTableCell) cellBuffer.append('\n')
                            else if (inParagraph) paraBuffer.append('\n')
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inText) {
                        val txt = parser.text.orEmpty()
                        if (inTableCell) {
                            cellBuffer.append(txt)
                        } else if (inParagraph) {
                            paraBuffer.append(txt)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name
                    when (tag) {
                        "w:t", "w:delText" -> inText = false
                        "w:rPr" -> inRunProps = false
                        "w:p" -> {
                            if (inTableCell) {
                                val line = paraBuffer.toString().trim()
                                if (line.isNotEmpty()) {
                                    if (cellBuffer.isNotEmpty()) cellBuffer.append('\n')
                                    cellBuffer.append(line)
                                }
                            } else if (inParagraph) {
                                val text = paraBuffer.toString().trim()
                                if (text.isNotEmpty()) {
                                    val headingLevel = when {
                                        paraStyle.equals("Title", ignoreCase = true) -> 1
                                        paraStyle.contains("Heading1", ignoreCase = true) || paraStyle == "1" -> 1
                                        paraStyle.contains("Heading2", ignoreCase = true) || paraStyle == "2" -> 2
                                        paraStyle.contains("Heading", ignoreCase = true) -> 3
                                        else -> 0
                                    }
                                    when {
                                        headingLevel > 0 -> blocks.add(WordBlock.Heading(headingLevel, text))
                                        paraIsBullet -> blocks.add(WordBlock.BulletItem(text))
                                        else -> blocks.add(
                                            WordBlock.Paragraph(
                                                text = text,
                                                isBold = paraBold,
                                                isItalic = paraItalic
                                            )
                                        )
                                    }
                                }
                            }
                            inParagraph = false
                        }
                        "w:tc" -> {
                            if (inTable && inTableCell) {
                                currentRowCells.add(cellBuffer.toString().trim())
                                inTableCell = false
                            }
                        }
                        "w:tr" -> {
                            if (inTable && currentRowCells.isNotEmpty()) {
                                currentTableRows.add(currentRowCells.toList())
                            }
                        }
                        "w:tbl" -> {
                            if (inTable && currentTableRows.isNotEmpty()) {
                                blocks.add(WordBlock.Table(currentTableRows.toList()))
                            }
                            inTable = false
                        }
                    }
                }
            }
            event = parser.next()
        }

        val note = if (blocks.isEmpty()) "No readable text found in this Word document." else null
        return ParsedDocument.WordDocument(title = title, blocks = blocks, note = note)
    }

    private fun parseLegacyDocBytes(title: String, bytes: ByteArray): ParsedDocument.WordDocument {
        val extracted = extractReadableTextFromBinary(bytes)
        val blocks = extracted.map { WordBlock.Paragraph(it) }
        return ParsedDocument.WordDocument(
            title = title,
            blocks = blocks,
            note = "Legacy .doc binary format — displaying extracted document text."
        )
    }

    private fun stripRtf(rtf: String): String {
        return rtf
            .replace(Regex("""\{\\[^{}]*\}"""), " ")
            .replace(Regex("""\\par[d]?\b"""), "\n")
            .replace(Regex("""\\line\b"""), "\n")
            .replace(Regex("""\\tab\b"""), "    ")
            .replace(Regex("""\\[a-zA-Z]+-?\d*\s?"""), "")
            .replace("{", "")
            .replace("}", "")
            .trim()
    }

    // ==================== EXCEL (.xlsx / .csv / .xls) ====================

    fun parseXlsxStream(title: String, input: InputStream): ParsedDocument.ExcelDocument {
        val entries = readZipEntries(input) { name ->
            name == "xl/workbook.xml" ||
                name == "xl/_rels/workbook.xml.rels" ||
                name == "xl/sharedStrings.xml" ||
                (name.startsWith("xl/worksheets/") && name.endsWith(".xml"))
        }

        val sharedStrings = entries["xl/sharedStrings.xml"]?.let(::parseSharedStrings) ?: emptyList()
        val relTargets = entries["xl/_rels/workbook.xml.rels"]?.let(::parseRelationships) ?: emptyMap()
        val sheetMeta = entries["xl/workbook.xml"]?.let(::parseWorkbookSheets) ?: emptyList()

        val sheets = mutableListOf<ExcelSheet>()
        if (sheetMeta.isNotEmpty()) {
            sheetMeta.forEach { (sheetName, rId) ->
                val relPath = relTargets[rId]?.let { target ->
                    val clean = target.removePrefix("/")
                    if (clean.startsWith("xl/")) clean else "xl/$clean"
                }
                val sheetBytes = relPath?.let { entries[it] }
                if (sheetBytes != null) {
                    val rows = parseWorksheetXml(sheetBytes, sharedStrings)
                    sheets.add(ExcelSheet(name = sheetName, rows = rows))
                }
            }
        }

        if (sheets.isEmpty()) {
            entries.keys
                .filter { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }
                .sorted()
                .forEachIndexed { idx, path ->
                    val rows = parseWorksheetXml(entries.getValue(path), sharedStrings)
                    sheets.add(ExcelSheet(name = "Sheet ${idx + 1}", rows = rows))
                }
        }

        val note = if (sheets.isEmpty()) "No readable worksheets found in this Excel file." else null
        return ParsedDocument.ExcelDocument(title = title, sheets = sheets, note = note)
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val list = mutableListOf<String>()
        val parser = newXmlParser(bytes)
        var inSi = false
        var inText = false
        val sb = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "si" -> {
                            inSi = true
                            sb.clear()
                        }
                        "t" -> if (inSi) inText = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inText) sb.append(parser.text.orEmpty())
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "t" -> inText = false
                        "si" -> {
                            if (inSi) list.add(sb.toString())
                            inSi = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseRelationships(bytes: ByteArray): Map<String, String> {
        val map = mutableMapOf<String, String>()
        val parser = newXmlParser(bytes)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "Relationship") {
                val id = parser.getAttributeValue(null, "Id").orEmpty()
                val target = parser.getAttributeValue(null, "Target").orEmpty()
                if (id.isNotBlank() && target.isNotBlank()) {
                    map[id] = target
                }
            }
            event = parser.next()
        }
        return map
    }

    private fun parseWorkbookSheets(bytes: ByteArray): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        val parser = newXmlParser(bytes)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "sheet") {
                val name = parser.getAttributeValue(null, "name") ?: "Sheet ${result.size + 1}"
                val rId = parser.getAttributeValue(null, "r:id")
                    ?: parser.getAttributeValue(null, "id")
                    ?: ""
                result.add(name to rId)
            }
            event = parser.next()
        }
        return result
    }

    private fun parseWorksheetXml(bytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rawRows = mutableListOf<Map<Int, String>>()
        var maxCol = 0
        val parser = newXmlParser(bytes)

        var inRow = false
        var currentRow = mutableMapOf<Int, String>()
        var currentColIdx = 0
        var cellType = ""
        var inVal = false
        var inInlineText = false
        val valBuf = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "row" -> {
                            inRow = true
                            currentRow = mutableMapOf()
                        }
                        "c" -> {
                            if (inRow) {
                                val ref = parser.getAttributeValue(null, "r").orEmpty()
                                currentColIdx = columnRefToIndex(ref) ?: currentRow.size
                                cellType = parser.getAttributeValue(null, "t").orEmpty()
                                valBuf.clear()
                            }
                        }
                        "v" -> inVal = true
                        "t" -> inInlineText = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inVal || inInlineText) {
                        valBuf.append(parser.text.orEmpty())
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "v" -> inVal = false
                        "t" -> inInlineText = false
                        "c" -> {
                            if (inRow) {
                                val raw = valBuf.toString()
                                val resolved = when (cellType) {
                                    "s" -> {
                                        val idx = raw.trim().toIntOrNull()
                                        if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else raw
                                    }
                                    "b" -> if (raw.trim() == "1") "TRUE" else "FALSE"
                                    else -> raw
                                }
                                if (resolved.isNotEmpty()) {
                                    currentRow[currentColIdx] = resolved
                                    if (currentColIdx + 1 > maxCol) maxCol = currentColIdx + 1
                                }
                            }
                        }
                        "row" -> {
                            if (inRow && currentRow.isNotEmpty() && rawRows.size < 2000) {
                                rawRows.add(currentRow)
                            }
                            inRow = false
                        }
                    }
                }
            }
            event = parser.next()
        }

        val cappedCols = maxCol.coerceAtMost(80)
        return rawRows.map { rowMap ->
            List(cappedCols) { col -> rowMap[col].orEmpty() }
        }
    }

    internal fun columnRefToIndex(cellRef: String): Int? {
        if (cellRef.isBlank()) return null
        var acc = 0
        var hasLetters = false
        for (ch in cellRef) {
            if (ch in 'A'..'Z') {
                hasLetters = true
                acc = acc * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                hasLetters = true
                acc = acc * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return if (hasLetters && acc > 0) acc - 1 else null
    }

    fun parseCsvText(text: String, forcedSeparator: Char? = null): List<List<String>> {
        val clean = text.removePrefix("\uFEFF")
        if (clean.isBlank()) return emptyList()

        val firstLine = clean.lineSequence().firstOrNull().orEmpty()
        val sep = forcedSeparator ?: when {
            firstLine.count { it == '\t' } > firstLine.count { it == ',' } -> '\t'
            firstLine.count { it == ';' } > firstLine.count { it == ',' } -> ';'
            else -> ','
        }

        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < clean.length) {
            val c = clean[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < clean.length && clean[i + 1] == '"') {
                            field.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        field.append(c)
                    }
                }
                c == '"' -> inQuotes = true
                c == sep -> {
                    row.add(field.toString().trim())
                    field.clear()
                }
                c == '\r' -> Unit
                c == '\n' -> {
                    row.add(field.toString().trim())
                    field.clear()
                    if (row.any { it.isNotEmpty() }) {
                        rows.add(row)
                    }
                    row = mutableListOf()
                }
                else -> field.append(c)
            }
            i++
        }
        row.add(field.toString().trim())
        if (row.any { it.isNotEmpty() }) {
            rows.add(row)
        }
        val maxCols = (rows.maxOfOrNull { it.size } ?: 0).coerceAtMost(80)
        return rows.take(2000).map { r -> List(maxCols) { idx -> r.getOrElse(idx) { "" } } }
    }

    private fun parseLegacyXlsBytes(title: String, bytes: ByteArray): ParsedDocument.ExcelDocument {
        val lines = extractReadableTextFromBinary(bytes)
        val rows = lines.map { line ->
            if (line.contains('\t')) line.split('\t') else listOf(line)
        }
        val maxCols = (rows.maxOfOrNull { it.size } ?: 1).coerceAtLeast(1)
        val normalized = rows.map { r -> List(maxCols) { idx -> r.getOrElse(idx) { "" } } }
        return ParsedDocument.ExcelDocument(
            title = title,
            sheets = listOf(ExcelSheet(name = "Extracted Data", rows = normalized)),
            note = "Legacy .xls binary format — displaying extracted cell strings."
        )
    }

    // ==================== POWERPOINT (.pptx / .ppt) ====================

    fun parsePptxStream(title: String, input: InputStream): ParsedDocument.PowerPointDocument {
        val entries = readZipEntries(input) { name ->
            (name.startsWith("ppt/slides/slide") && name.endsWith(".xml")) ||
                (name.startsWith("ppt/notesSlides/notesSlide") && name.endsWith(".xml")) ||
                name == "ppt/presentation.xml" ||
                name == "ppt/_rels/presentation.xml.rels"
        }

        val slidePaths = entries.keys
            .filter { Regex("""^ppt/slides/slide\d+\.xml$""").matches(it) }
            .sortedBy { path ->
                Regex("""slide(\d+)\.xml$""").find(path)?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE
            }

        val slides = slidePaths.mapIndexed { idx, path ->
            val slideNum = Regex("""slide(\d+)\.xml$""").find(path)?.groupValues?.get(1)?.toIntOrNull()
                ?: (idx + 1)
            val notesPath = "ppt/notesSlides/notesSlide$slideNum.xml"
            val notesText = entries[notesPath]?.let(::extractPowerPointNotes).orEmpty()
            parseSingleSlideXml(
                slideNumber = idx + 1,
                bytes = entries.getValue(path),
                notes = notesText
            )
        }

        val note = if (slides.isEmpty()) "No slides found in this PowerPoint file." else null
        return ParsedDocument.PowerPointDocument(title = title, slides = slides, note = note)
    }

    private fun parseSingleSlideXml(
        slideNumber: Int,
        bytes: ByteArray,
        notes: String
    ): PptSlide {
        val parser = newXmlParser(bytes)
        var detectedTitle = ""
        val paragraphs = mutableListOf<String>()
        val tables = mutableListOf<List<List<String>>>()

        var inShape = false
        var shapeIsTitle = false
        var inTable = false
        var inCell = false
        var inParagraph = false
        var inText = false

        val paraBuf = StringBuilder()
        var currentRows = mutableListOf<List<String>>()
        var currentCells = mutableListOf<String>()
        val cellBuf = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "p:sp" -> {
                            inShape = true
                            shapeIsTitle = false
                        }
                        "p:ph" -> {
                            if (inShape) {
                                val type = parser.getAttributeValue(null, "type").orEmpty()
                                if (type == "title" || type == "ctrTitle") {
                                    shapeIsTitle = true
                                }
                            }
                        }
                        "a:tbl" -> {
                            inTable = true
                            currentRows = mutableListOf()
                        }
                        "a:tr" -> if (inTable) currentCells = mutableListOf()
                        "a:tc" -> if (inTable) {
                            inCell = true
                            cellBuf.clear()
                        }
                        "a:p" -> {
                            inParagraph = true
                            paraBuf.clear()
                        }
                        "a:t" -> inText = true
                        "a:br" -> if (inParagraph) paraBuf.append('\n')
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inText && inParagraph) {
                        paraBuf.append(parser.text.orEmpty())
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "a:t" -> inText = false
                        "a:p" -> {
                            val txt = paraBuf.toString().trim()
                            if (txt.isNotEmpty()) {
                                if (inCell) {
                                    if (cellBuf.isNotEmpty()) cellBuf.append('\n')
                                    cellBuf.append(txt)
                                } else if (shapeIsTitle && detectedTitle.isBlank()) {
                                    detectedTitle = txt
                                } else {
                                    paragraphs.add(txt)
                                }
                            }
                            inParagraph = false
                        }
                        "a:tc" -> {
                            if (inTable && inCell) {
                                currentCells.add(cellBuf.toString().trim())
                                inCell = false
                            }
                        }
                        "a:tr" -> {
                            if (inTable && currentCells.isNotEmpty()) {
                                currentRows.add(currentCells.toList())
                            }
                        }
                        "a:tbl" -> {
                            if (inTable && currentRows.isNotEmpty()) {
                                tables.add(currentRows.toList())
                            }
                            inTable = false
                        }
                        "p:sp" -> {
                            inShape = false
                            shapeIsTitle = false
                        }
                    }
                }
            }
            event = parser.next()
        }

        val finalTitle = if (detectedTitle.isNotBlank()) {
            detectedTitle
        } else {
            paragraphs.removeFirstOrNull() ?: "Slide $slideNumber"
        }

        return PptSlide(
            number = slideNumber,
            title = finalTitle,
            bullets = paragraphs,
            tables = tables,
            notes = notes
        )
    }

    private fun extractPowerPointNotes(bytes: ByteArray): String {
        val parser = newXmlParser(bytes)
        val lines = mutableListOf<String>()
        var inParagraph = false
        var inText = false
        val buf = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "a:p" -> {
                        inParagraph = true
                        buf.clear()
                    }
                    "a:t" -> inText = true
                }
                XmlPullParser.TEXT -> if (inText && inParagraph) buf.append(parser.text.orEmpty())
                XmlPullParser.END_TAG -> when (parser.name) {
                    "a:t" -> inText = false
                    "a:p" -> {
                        val txt = buf.toString().trim()
                        if (txt.isNotEmpty() && txt.toIntOrNull() == null) {
                            lines.add(txt)
                        }
                        inParagraph = false
                    }
                }
            }
            event = parser.next()
        }
        return lines.joinToString("\n")
    }

    private fun parseLegacyPptBytes(title: String, bytes: ByteArray): ParsedDocument.PowerPointDocument {
        val chunks = extractReadableTextFromBinary(bytes)
        val slides = chunks.chunked(6).mapIndexed { index, group ->
            PptSlide(
                number = index + 1,
                title = group.firstOrNull() ?: "Slide ${index + 1}",
                bullets = group.drop(1)
            )
        }
        return ParsedDocument.PowerPointDocument(
            title = title,
            slides = slides,
            note = "Legacy .ppt binary format — displaying extracted slide text."
        )
    }

    // ==================== LEGACY BINARY TEXT HELPER ====================

    private fun extractReadableTextFromBinary(bytes: ByteArray): List<String> {
        val segments = linkedSetOf<String>()

        // Pass 1: UTF-16LE runs (common in MS Word/PowerPoint/Excel binary streams)
        val utf16Buf = StringBuilder()
        if (bytes.size >= 4) {
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            while (bb.remaining() >= 2) {
                val ch = bb.short.toInt() and 0xFFFF
                if (ch in 32..126 || ch in 0x0980..0x09FF || ch in 0x00A0..0x024F || ch == 10 || ch == 13) {
                    utf16Buf.append(ch.toChar())
                } else {
                    flushBinaryTextRun(utf16Buf, segments)
                }
            }
            flushBinaryTextRun(utf16Buf, segments)
        }

        // Pass 2: ASCII printable runs if UTF-16LE yielded very little
        if (segments.size < 4) {
            val asciiBuf = StringBuilder()
            for (b in bytes) {
                val c = b.toInt() and 0xFF
                if (c in 32..126 || c == 10 || c == 13 || c == 9) {
                    asciiBuf.append(c.toChar())
                } else {
                    flushBinaryTextRun(asciiBuf, segments)
                }
            }
            flushBinaryTextRun(asciiBuf, segments)
        }

        return segments
            .filterNot { line ->
                line.startsWith("Root Entry", ignoreCase = true) ||
                    line.startsWith("Microsoft ", ignoreCase = true) ||
                    line.contains("SummaryInformation") ||
                    line.all { !it.isLetterOrDigit() }
            }
            .take(500)
    }

    private fun flushBinaryTextRun(buf: StringBuilder, out: MutableSet<String>) {
        if (buf.isEmpty()) return
        buf.toString()
            .split('\r', '\n')
            .map { it.trim() }
            .filter { it.length >= 4 && it.any { c -> c.isLetterOrDigit() } }
            .forEach { out.add(it) }
        buf.clear()
    }
}
