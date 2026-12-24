package com.example.browser

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.Reader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

enum class DocumentKind(val badge: String, val label: String) {
    PDF("PDF", "PDF Document"),
    WORD("DOC", "Word Document"),
    EXCEL("XLS", "Excel Spreadsheet"),
    POWERPOINT("PPT", "PowerPoint Presentation"),
    UNKNOWN("FILE", "Document")
}

// WordBlock & rich formatting models are defined in DocxRichParser.kt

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
                        DocxRichParser.parseRtfDocument(displayName, stream.readBytes())
                    } else {
                        val raw = stream.readBytes()
                        when {
                            isZipHeader(raw) -> parseDocxStream(displayName, ByteArrayInputStream(raw))
                            isRtfHeader(raw) -> DocxRichParser.parseRtfDocument(displayName, raw)
                            else -> parseLegacyDocBytes(displayName, raw)
                        }
                    }
                }
            }
            DocumentKind.EXCEL -> {
                val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
                openInputStream(context, uri).use { stream ->
                    if (ext == "csv" || ext == "tsv" || mime?.contains("csv") == true || mime?.contains("tab-separated") == true) {
                        val text = decodeCsvOrTextBytes(stream.readBytes())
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
        val filePath = uri.takeIf { it.scheme == "file" }?.path?.takeIf { it.isNotBlank() }
        if (filePath != null) {
            return File(filePath).inputStream()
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
        val filePath = uri.takeIf { it.scheme == "file" }?.path?.takeIf { it.isNotBlank() }
        if (filePath != null) {
            val f = File(filePath)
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

    private fun isRtfHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 5) return false
        val prefix = String(bytes, 0, minOf(bytes.size, 16), Charsets.US_ASCII).trimStart()
        return prefix.startsWith("{\\rtf")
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
        return try {
            val factory = XmlPullParserFactory.newInstance().apply {
                isNamespaceAware = false
            }
            factory.newPullParser().apply {
                setInput(ByteArrayInputStream(bytes), "UTF-8")
            }
        } catch (_: RuntimeException) {
            DomEventPullParser(bytes)
        }
    }

    private class DomEventPullParser(bytes: ByteArray) : XmlPullParser {
        private data class XmlEvent(
            val type: Int,
            val name: String? = null,
            val text: String? = null,
            val attrs: Map<String, String> = emptyMap()
        )

        private val events: List<XmlEvent> = buildList {
            add(XmlEvent(XmlPullParser.START_DOCUMENT))
            val doc = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
            }.newDocumentBuilder().parse(ByteArrayInputStream(bytes))

            fun visit(node: Node) {
                when (node.nodeType) {
                    Node.ELEMENT_NODE -> {
                        val el = node as Element
                        val attrMap = LinkedHashMap<String, String>(el.attributes.length)
                        for (i in 0 until el.attributes.length) {
                            val a = el.attributes.item(i)
                            attrMap[a.nodeName] = a.nodeValue.orEmpty()
                        }
                        add(XmlEvent(XmlPullParser.START_TAG, name = el.tagName, attrs = attrMap))
                        val children = el.childNodes
                        for (i in 0 until children.length) {
                            visit(children.item(i))
                        }
                        add(XmlEvent(XmlPullParser.END_TAG, name = el.tagName))
                    }
                    Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                        val value = node.nodeValue.orEmpty()
                        if (value.isNotEmpty()) {
                            add(XmlEvent(XmlPullParser.TEXT, text = value))
                        }
                    }
                }
            }
            doc.documentElement?.let(::visit)
            add(XmlEvent(XmlPullParser.END_DOCUMENT))
        }

        private var cursor = 0

        override fun getEventType(): Int = events[cursor].type
        override fun next(): Int {
            if (cursor < events.lastIndex) cursor++
            return events[cursor].type
        }
        override fun getName(): String? = events[cursor].name
        override fun getText(): String? = events[cursor].text
        override fun getAttributeValue(namespace: String?, name: String?): String? =
            if (name == null) null else events[cursor].attrs[name]
        override fun getAttributeCount(): Int = events[cursor].attrs.size
        override fun getAttributeName(index: Int): String = events[cursor].attrs.keys.elementAt(index)
        override fun getAttributeValue(index: Int): String = events[cursor].attrs.values.elementAt(index)

        override fun setFeature(name: String?, state: Boolean) = Unit
        override fun getFeature(name: String?): Boolean = false
        override fun setProperty(name: String?, value: Any?) = Unit
        override fun getProperty(name: String?): Any? = null
        override fun setInput(reader: Reader?) = Unit
        override fun setInput(inputStream: InputStream?, inputEncoding: String?) = Unit
        override fun getInputEncoding(): String = "UTF-8"
        override fun defineEntityReplacementText(entityName: String?, replacementText: String?) = Unit
        override fun getNamespaceCount(depth: Int): Int = 0
        override fun getNamespacePrefix(pos: Int): String? = null
        override fun getNamespaceUri(pos: Int): String? = null
        override fun getNamespace(prefix: String?): String? = null
        override fun getDepth(): Int = 0
        override fun getPositionDescription(): String = ""
        override fun getLineNumber(): Int = 0
        override fun getColumnNumber(): Int = 0
        override fun isWhitespace(): Boolean = events[cursor].text?.isBlank() == true
        override fun getTextCharacters(holderForStartAndLength: IntArray?): CharArray =
            (events[cursor].text ?: "").toCharArray()
        override fun getNamespace(): String = ""
        override fun getPrefix(): String? = null
        override fun isEmptyElementTag(): Boolean = false
        override fun getAttributeNamespace(index: Int): String = ""
        override fun getAttributePrefix(index: Int): String? = null
        override fun getAttributeType(index: Int): String = "CDATA"
        override fun isAttributeDefault(index: Int): Boolean = false
        override fun nextToken(): Int = next()
        override fun require(type: Int, namespace: String?, name: String?) = Unit
        override fun nextText(): String = if (next() == XmlPullParser.TEXT) (getText() ?: "") else ""
        override fun nextTag(): Int = next()
    }

    // ==================== WORD (.docx / .doc) ====================

    fun parseDocxStream(title: String, input: InputStream): ParsedDocument.WordDocument {
        val entries = readZipEntries(input) { name ->
            name == "word/document.xml" ||
                name == "word/styles.xml" ||
                name == "word/numbering.xml" ||
                name == "word/_rels/document.xml.rels" ||
                name == "word/theme/theme1.xml" ||
                name.startsWith("word/media/")
        }
        return DocxRichParser.parseDocxEntries(title, entries)
    }

    private fun parseLegacyDocBytes(title: String, bytes: ByteArray): ParsedDocument.WordDocument {
        val extracted = extractReadableTextFromBinary(bytes)
        val blocks = extracted.map { line ->
            WordBlock.RichParagraph(runs = listOf(WordRun(text = line)))
        }
        return ParsedDocument.WordDocument(
            title = title,
            blocks = blocks,
            note = "Legacy .doc binary format — displaying extracted document text."
        )
    }

    // ==================== EXCEL (.xlsx / .csv / .xls) ====================

    private data class SharedStringEntry(
        val text: String,
        val hasPreConvertedRuns: Boolean
    )

    fun parseXlsxStream(title: String, input: InputStream): ParsedDocument.ExcelDocument {
        val entries = readZipEntries(input) { name ->
            name == "xl/workbook.xml" ||
                name == "xl/_rels/workbook.xml.rels" ||
                name == "xl/sharedStrings.xml" ||
                name == "xl/styles.xml" ||
                (name.startsWith("xl/worksheets/") && name.endsWith(".xml"))
        }

        val bijoyStyleIndices = entries["xl/styles.xml"]?.let(::parseXlsxStylesBijoyXfSet) ?: emptySet()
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
                    val rows = parseWorksheetXml(sheetBytes, sharedStrings, bijoyStyleIndices)
                    sheets.add(ExcelSheet(name = sheetName, rows = rows))
                }
            }
        }

        if (sheets.isEmpty()) {
            entries.keys
                .filter { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }
                .sorted()
                .forEachIndexed { idx, path ->
                    val rows = parseWorksheetXml(entries.getValue(path), sharedStrings, bijoyStyleIndices)
                    sheets.add(ExcelSheet(name = "Sheet ${idx + 1}", rows = rows))
                }
        }

        val note = if (sheets.isEmpty()) "No readable worksheets found in this Excel file." else null
        return ParsedDocument.ExcelDocument(title = title, sheets = sheets, note = note)
    }

    private fun parseXlsxStylesBijoyXfSet(bytes: ByteArray): Set<Int> {
        val fontIsBijoy = mutableListOf<Boolean>()
        val bijoyXfIndices = mutableSetOf<Int>()
        val parser = newXmlParser(bytes)

        var inFonts = false
        var inFont = false
        var currentFontBijoy = false
        var inCellXfs = false
        var xfIndex = 0

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "fonts" -> inFonts = true
                        "font" -> if (inFonts) {
                            inFont = true
                            currentFontBijoy = false
                        }
                        "name" -> if (inFont) {
                            val fontName = parser.getAttributeValue(null, "val")
                            if (BijoyUnicodeConverter.isBijoyFontName(fontName)) {
                                currentFontBijoy = true
                            }
                        }
                        "cellXfs" -> {
                            inCellXfs = true
                            xfIndex = 0
                        }
                        "xf" -> if (inCellXfs) {
                            val fontId = parser.getAttributeValue(null, "fontId")?.toIntOrNull()
                            if (fontId != null && fontId in fontIsBijoy.indices && fontIsBijoy[fontId]) {
                                bijoyXfIndices.add(xfIndex)
                            }
                            xfIndex++
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "font" -> if (inFont) {
                            fontIsBijoy.add(currentFontBijoy)
                            inFont = false
                        }
                        "fonts" -> inFonts = false
                        "cellXfs" -> inCellXfs = false
                    }
                }
            }
            event = parser.next()
        }
        return bijoyXfIndices
    }

    private fun parseSharedStrings(bytes: ByteArray): List<SharedStringEntry> {
        val list = mutableListOf<SharedStringEntry>()
        val parser = newXmlParser(bytes)
        var inSi = false
        var inRichRun = false
        var runIsBijoy = false
        var siHadBijoyRun = false
        var inText = false
        val siBuf = StringBuilder()
        val runBuf = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "si" -> {
                            inSi = true
                            inRichRun = false
                            runIsBijoy = false
                            siHadBijoyRun = false
                            siBuf.clear()
                            runBuf.clear()
                        }
                        "r" -> if (inSi) {
                            inRichRun = true
                            runIsBijoy = false
                            runBuf.clear()
                        }
                        "rFont" -> if (inSi && inRichRun) {
                            val fontName = parser.getAttributeValue(null, "val")
                            if (BijoyUnicodeConverter.isBijoyFontName(fontName)) {
                                runIsBijoy = true
                            }
                        }
                        "t" -> if (inSi) {
                            inText = true
                            if (!inRichRun) runBuf.clear()
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inText) runBuf.append(parser.text.orEmpty())
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "t" -> {
                            if (inText && !inRichRun) {
                                siBuf.append(runBuf.toString())
                                runBuf.clear()
                            }
                            inText = false
                        }
                        "r" -> {
                            if (inSi && inRichRun) {
                                val rawRun = runBuf.toString()
                                if (runIsBijoy) {
                                    siHadBijoyRun = true
                                    siBuf.append(BijoyUnicodeConverter.convertToUnicode(rawRun))
                                } else {
                                    siBuf.append(rawRun)
                                }
                                runBuf.clear()
                                inRichRun = false
                                runIsBijoy = false
                            }
                        }
                        "si" -> {
                            if (inSi) {
                                list.add(
                                    SharedStringEntry(
                                        text = siBuf.toString(),
                                        hasPreConvertedRuns = siHadBijoyRun
                                    )
                                )
                            }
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

    private fun parseWorksheetXml(
        bytes: ByteArray,
        sharedStrings: List<SharedStringEntry>,
        bijoyStyleIndices: Set<Int>
    ): List<List<String>> {
        val rawRows = mutableListOf<Map<Int, String>>()
        var maxCol = 0
        val parser = newXmlParser(bytes)

        var inRow = false
        var currentRow = mutableMapOf<Int, String>()
        var currentColIdx = 0
        var cellType = ""
        var cellStyleIsBijoy = false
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
                                val styleIdx = parser.getAttributeValue(null, "s")?.toIntOrNull()
                                cellStyleIsBijoy = styleIdx != null && styleIdx in bijoyStyleIndices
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
                                        if (idx != null && idx in sharedStrings.indices) {
                                            val entry = sharedStrings[idx]
                                            if (entry.hasPreConvertedRuns) {
                                                entry.text
                                            } else if (cellStyleIsBijoy || BijoyUnicodeConverter.looksLikeBijoyAnsi(entry.text)) {
                                                BijoyUnicodeConverter.convertToUnicode(entry.text)
                                            } else {
                                                entry.text
                                            }
                                        } else {
                                            raw
                                        }
                                    }
                                    "b" -> if (raw.trim() == "1") "TRUE" else "FALSE"
                                    "inlineStr", "str" -> {
                                        if (cellStyleIsBijoy || BijoyUnicodeConverter.looksLikeBijoyAnsi(raw)) {
                                            BijoyUnicodeConverter.convertToUnicode(raw)
                                        } else {
                                            raw
                                        }
                                    }
                                    else -> {
                                        if (cellStyleIsBijoy && raw.isNotBlank()) {
                                            BijoyUnicodeConverter.convertToUnicode(raw)
                                        } else {
                                            raw
                                        }
                                    }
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

    private fun decodeCsvOrTextBytes(bytes: ByteArray): String {
        val utf8 = String(bytes, Charsets.UTF_8)
        if (!utf8.contains('\uFFFD')) return utf8
        return buildString(bytes.size) {
            for (b in bytes) {
                append(BijoyUnicodeConverter.decodeCp1252Byte(b.toInt()))
            }
        }
    }

    fun parseCsvText(text: String, forcedSeparator: Char? = null): List<List<String>> {
        val clean = BijoyUnicodeConverter.repairCp1252ControlChars(text.removePrefix("\uFEFF"))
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

        fun normalizeCsvCell(rawCell: String): String {
            val trimmed = rawCell.trim()
            return if (BijoyUnicodeConverter.looksLikeBijoyAnsi(trimmed)) {
                BijoyUnicodeConverter.convertToUnicode(trimmed)
            } else {
                trimmed
            }
        }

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
                    row.add(normalizeCsvCell(field.toString()))
                    field.clear()
                }
                c == '\r' -> Unit
                c == '\n' -> {
                    row.add(normalizeCsvCell(field.toString()))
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
        row.add(normalizeCsvCell(field.toString()))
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
        var inRun = false
        var inRPr = false
        var inDefRPr = false
        var inText = false

        var paraDefaultBijoy = false
        var runFontIsBijoy: Boolean? = null

        val paraBuf = StringBuilder()
        val runBuf = StringBuilder()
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
                            paraDefaultBijoy = false
                            inRun = false
                            runFontIsBijoy = null
                            paraBuf.clear()
                            runBuf.clear()
                        }
                        "a:defRPr" -> if (inParagraph) inDefRPr = true
                        "a:r" -> if (inParagraph) {
                            inRun = true
                            runFontIsBijoy = null
                            runBuf.clear()
                        }
                        "a:rPr" -> if (inRun) inRPr = true
                        "a:latin", "a:cs", "a:ea" -> {
                            val typeface = parser.getAttributeValue(null, "typeface")
                            if (!typeface.isNullOrBlank()) {
                                val isBijoy = BijoyUnicodeConverter.isBijoyFontName(typeface)
                                if (inRPr) {
                                    if (runFontIsBijoy != true) runFontIsBijoy = isBijoy
                                } else if (inDefRPr) {
                                    if (isBijoy) paraDefaultBijoy = true
                                }
                            }
                        }
                        "a:t" -> if (inParagraph) {
                            inText = true
                            if (!inRun) runBuf.clear()
                        }
                        "a:br" -> if (inParagraph) paraBuf.append('\n')
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inText && inParagraph) {
                        runBuf.append(parser.text.orEmpty())
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "a:t" -> {
                            if (inText && !inRun) {
                                val raw = runBuf.toString()
                                val useBijoy = paraDefaultBijoy || BijoyUnicodeConverter.looksLikeBijoyAnsi(raw)
                                paraBuf.append(if (useBijoy) BijoyUnicodeConverter.convertToUnicode(raw) else raw)
                                runBuf.clear()
                            }
                            inText = false
                        }
                        "a:rPr" -> inRPr = false
                        "a:defRPr" -> inDefRPr = false
                        "a:r" -> {
                            if (inRun) {
                                val rawRun = runBuf.toString()
                                val useBijoy = runFontIsBijoy ?: (
                                    paraDefaultBijoy || BijoyUnicodeConverter.looksLikeBijoyAnsi(rawRun)
                                )
                                paraBuf.append(
                                    if (useBijoy) BijoyUnicodeConverter.convertToUnicode(rawRun) else rawRun
                                )
                                runBuf.clear()
                                inRun = false
                                runFontIsBijoy = null
                            }
                        }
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
        var inRun = false
        var inRPr = false
        var runFontIsBijoy: Boolean? = null
        var inText = false
        val buf = StringBuilder()
        val runBuf = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "a:p" -> {
                        inParagraph = true
                        inRun = false
                        runFontIsBijoy = null
                        buf.clear()
                        runBuf.clear()
                    }
                    "a:r" -> if (inParagraph) {
                        inRun = true
                        runFontIsBijoy = null
                        runBuf.clear()
                    }
                    "a:rPr" -> if (inRun) inRPr = true
                    "a:latin", "a:cs", "a:ea" -> if (inRPr) {
                        val typeface = parser.getAttributeValue(null, "typeface")
                        if (!typeface.isNullOrBlank() && BijoyUnicodeConverter.isBijoyFontName(typeface)) {
                            runFontIsBijoy = true
                        }
                    }
                    "a:t" -> if (inParagraph) {
                        inText = true
                        if (!inRun) runBuf.clear()
                    }
                }
                XmlPullParser.TEXT -> if (inText && inParagraph) runBuf.append(parser.text.orEmpty())
                XmlPullParser.END_TAG -> when (parser.name) {
                    "a:t" -> {
                        if (inText && !inRun) {
                            val raw = runBuf.toString()
                            buf.append(
                                if (BijoyUnicodeConverter.looksLikeBijoyAnsi(raw)) BijoyUnicodeConverter.convertToUnicode(raw)
                                else raw
                            )
                            runBuf.clear()
                        }
                        inText = false
                    }
                    "a:rPr" -> inRPr = false
                    "a:r" -> {
                        if (inRun) {
                            val rawRun = runBuf.toString()
                            val useBijoy = runFontIsBijoy ?: BijoyUnicodeConverter.looksLikeBijoyAnsi(rawRun)
                            buf.append(if (useBijoy) BijoyUnicodeConverter.convertToUnicode(rawRun) else rawRun)
                            runBuf.clear()
                            inRun = false
                            runFontIsBijoy = null
                        }
                    }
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
        val segments = mutableListOf<String>()
        val rawLatin = String(bytes, Charsets.ISO_8859_1).lowercase(Locale.US)
        val binaryMentionsBijoy = rawLatin.contains("sutonny") || rawLatin.contains("bijoy")

        // Pass 1: UTF-16LE runs (common in MS Word/PowerPoint/Excel binary streams)
        val utf16Buf = StringBuilder()
        if (bytes.size >= 4) {
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            while (bb.remaining() >= 2) {
                val ch = bb.short.toInt() and 0xFFFF
                val c = ch.toChar()
                if (ch in 32..126 ||
                    ch in 0x0980..0x09FF ||
                    ch in 0x00A0..0x024F ||
                    ch == 10 ||
                    ch == 13 ||
                    ch == 9 ||
                    BijoyUnicodeConverter.isCp1252ExtendedChar(c)
                ) {
                    utf16Buf.append(c)
                } else {
                    flushBinaryTextRun(utf16Buf, segments)
                }
            }
            flushBinaryTextRun(utf16Buf, segments)
        }

        // Pass 2: 8-bit CP1252 printable runs (including Bijoy extended bytes 0x80..0xFF) if UTF-16LE yielded very little
        if (segments.size < 4) {
            val cp1252Buf = StringBuilder()
            for (b in bytes) {
                val c = b.toInt() and 0xFF
                if (c in 32..126 || c == 10 || c == 13 || c == 9 || c >= 0x80) {
                    cp1252Buf.append(BijoyUnicodeConverter.decodeCp1252Byte(c))
                } else {
                    flushBinaryTextRun(cp1252Buf, segments)
                }
            }
            flushBinaryTextRun(cp1252Buf, segments)
        }

        return segments
            .filterNot { line ->
                line.startsWith("Root Entry", ignoreCase = true) ||
                    line.startsWith("Microsoft ", ignoreCase = true) ||
                    line.contains("SummaryInformation") ||
                    line.all { !it.isLetterOrDigit() }
            }
            .map { line ->
                if (BijoyUnicodeConverter.looksLikeBijoyAnsi(line) ||
                    (binaryMentionsBijoy && !BijoyUnicodeConverter.containsUnicodeBengali(line) &&
                        line.any { it.code > 127 })
                ) {
                    BijoyUnicodeConverter.convertToUnicode(line)
                } else {
                    line
                }
            }
            .take(500)
    }

    private fun flushBinaryTextRun(buf: StringBuilder, out: MutableList<String>) {
        if (buf.isEmpty()) return
        buf.toString()
            .split('\r', '\n')
            .map { it.trim() }
            .filter { it.length >= 3 && it.any { c -> c.isLetterOrDigit() } }
            .forEach { out.add(it) }
        buf.clear()
    }
}
