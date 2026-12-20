package com.example.browser

import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.Reader
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.roundToInt

enum class WordTextAlign {
    START, CENTER, END, JUSTIFY
}

enum class WordVerticalAlign {
    BASELINE, SUPERSCRIPT, SUBSCRIPT
}

data class WordRun(
    val text: String,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val isStrikethrough: Boolean = false,
    val fontSizeSp: Float? = null,
    val colorArgb: Long? = null,
    val highlightArgb: Long? = null,
    val verticalAlign: WordVerticalAlign = WordVerticalAlign.BASELINE,
    val isMonospace: Boolean = false,
    val isSerif: Boolean = false,
    val linkUrl: String? = null
)

data class WordParagraphFormat(
    val align: WordTextAlign = WordTextAlign.START,
    val leftIndentDp: Float = 0f,
    val firstLineIndentDp: Float = 0f,
    val spaceBeforeDp: Float = 0f,
    val spaceAfterDp: Float = 6f,
    val lineSpacingMultiplier: Float = 1.32f,
    val shadingArgb: Long? = null,
    val hasLeftBorder: Boolean = false,
    val leftBorderColorArgb: Long? = null,
    val hasBottomBorder: Boolean = false
)

data class WordTableCell(
    val paragraphs: List<WordBlock.RichParagraph>,
    val colSpan: Int = 1,
    val vMergeContinue: Boolean = false,
    val widthWeight: Float? = null,
    val shadingArgb: Long? = null,
    val verticalCenter: Boolean = false,
    val hasBorders: Boolean = true
) {
    val plainText: String
        get() = paragraphs.joinToString("\n") { it.plainText }.trim()
}

data class WordTableRow(
    val cells: List<WordTableCell>,
    val isHeader: Boolean = false
)

sealed interface WordBlock {
    data class RichParagraph(
        val runs: List<WordRun>,
        val headingLevel: Int = 0,
        val listMarker: String? = null,
        val listLevel: Int = 0,
        val format: WordParagraphFormat = WordParagraphFormat()
    ) : WordBlock {
        val plainText: String
            get() = buildString {
                if (!listMarker.isNullOrBlank()) {
                    append(listMarker)
                    append(' ')
                }
                runs.forEach { append(it.text) }
            }
    }

    data class Table(
        val rows: List<WordTableRow>,
        val columnWidths: List<Float> = emptyList(),
        val hasBorders: Boolean = true
    ) : WordBlock

    data class ImageBlock(
        val bytes: ByteArray,
        val widthDp: Float?,
        val heightDp: Float?,
        val align: WordTextAlign = WordTextAlign.CENTER,
        val altText: String = ""
    ) : WordBlock {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is ImageBlock) return false
            return bytes.contentEquals(other.bytes) &&
                widthDp == other.widthDp &&
                heightDp == other.heightDp &&
                align == other.align &&
                altText == other.altText
        }

        override fun hashCode(): Int {
            var result = bytes.contentHashCode()
            result = 31 * result + (widthDp?.hashCode() ?: 0)
            result = 31 * result + (heightDp?.hashCode() ?: 0)
            result = 31 * result + align.hashCode()
            result = 31 * result + altText.hashCode()
            return result
        }
    }

    data class PageBreak(val pageNumber: Int) : WordBlock
}

internal object DocxRichParser {

    private data class RunStyleProps(
        var bold: Boolean? = null,
        var italic: Boolean? = null,
        var underline: Boolean? = null,
        var strike: Boolean? = null,
        var caps: Boolean? = null,
        var fontSizeSp: Float? = null,
        var colorArgb: Long? = null,
        var highlightArgb: Long? = null,
        var verticalAlign: WordVerticalAlign? = null,
        var isMonospace: Boolean? = null,
        var isSerif: Boolean? = null,
        var isBijoyFont: Boolean? = null
    ) {
        fun copy(): RunStyleProps = RunStyleProps(
            bold, italic, underline, strike, caps, fontSizeSp,
            colorArgb, highlightArgb, verticalAlign, isMonospace, isSerif, isBijoyFont
        )

        fun overlayFrom(child: RunStyleProps) {
            child.bold?.let { bold = it }
            child.italic?.let { italic = it }
            child.underline?.let { underline = it }
            child.strike?.let { strike = it }
            child.caps?.let { caps = it }
            child.fontSizeSp?.let { fontSizeSp = it }
            child.colorArgb?.let { colorArgb = it }
            child.highlightArgb?.let { highlightArgb = it }
            child.verticalAlign?.let { verticalAlign = it }
            child.isMonospace?.let { isMonospace = it }
            child.isSerif?.let { isSerif = it }
            child.isBijoyFont?.let { isBijoyFont = it }
        }
    }

    private data class ParaStyleProps(
        var align: WordTextAlign? = null,
        var leftIndentDp: Float? = null,
        var firstLineIndentDp: Float? = null,
        var spaceBeforeDp: Float? = null,
        var spaceAfterDp: Float? = null,
        var lineSpacingMult: Float? = null,
        var shadingArgb: Long? = null,
        var hasLeftBorder: Boolean? = null,
        var leftBorderColorArgb: Long? = null,
        var hasBottomBorder: Boolean? = null,
        var numId: String? = null,
        var ilvl: Int? = null,
        var outlineLvl: Int? = null,
        var pageBreakBefore: Boolean? = null
    ) {
        fun copy(): ParaStyleProps = ParaStyleProps(
            align, leftIndentDp, firstLineIndentDp, spaceBeforeDp, spaceAfterDp,
            lineSpacingMult, shadingArgb, hasLeftBorder, leftBorderColorArgb,
            hasBottomBorder, numId, ilvl, outlineLvl, pageBreakBefore
        )

        fun overlayFrom(child: ParaStyleProps) {
            child.align?.let { align = it }
            child.leftIndentDp?.let { leftIndentDp = it }
            child.firstLineIndentDp?.let { firstLineIndentDp = it }
            child.spaceBeforeDp?.let { spaceBeforeDp = it }
            child.spaceAfterDp?.let { spaceAfterDp = it }
            child.lineSpacingMult?.let { lineSpacingMult = it }
            child.shadingArgb?.let { shadingArgb = it }
            child.hasLeftBorder?.let { hasLeftBorder = it }
            child.leftBorderColorArgb?.let { leftBorderColorArgb = it }
            child.hasBottomBorder?.let { hasBottomBorder = it }
            child.numId?.let { numId = it }
            child.ilvl?.let { ilvl = it }
            child.outlineLvl?.let { outlineLvl = it }
            child.pageBreakBefore?.let { pageBreakBefore = it }
        }
    }

    private data class WordStyleDef(
        val id: String,
        val type: String,
        val name: String,
        val basedOn: String?,
        val paraProps: ParaStyleProps,
        val runProps: RunStyleProps
    )

    private data class NumberLevelDef(
        val level: Int,
        val numFmt: String,
        val lvlText: String,
        val start: Int,
        val leftIndentDp: Float?
    )

    private data class RelTarget(
        val target: String,
        val type: String,
        val external: Boolean
    )

    private data class StylesBundle(
        val defaultPara: ParaStyleProps,
        val defaultRun: RunStyleProps,
        val styles: Map<String, WordStyleDef>
    )

    private class NumberingTracker(
        private val abstractLevels: Map<String, Map<Int, NumberLevelDef>>,
        private val numToAbstract: Map<String, String>,
        private val startOverrides: Map<Pair<String, Int>, Int>
    ) {
        private val counters = mutableMapOf<Pair<String, Int>, Int>()

        fun nextMarker(numId: String, level: Int): Pair<String, Float?> {
            val absId = numToAbstract[numId]
            val lvlDef = absId?.let { abstractLevels[it]?.get(level) }
            val numFmt = lvlDef?.numFmt ?: "bullet"
            val indentDp = lvlDef?.leftIndentDp

            if (numFmt == "none") return "" to indentDp
            if (numFmt == "bullet") {
                val cleanBullet = mapBulletSymbol(lvlDef?.lvlText, level)
                return cleanBullet to indentDp
            }

            // Reset deeper levels for this numId
            val keysToReset = counters.keys.filter { it.first == numId && it.second > level }
            keysToReset.forEach { counters.remove(it) }

            val key = numId to level
            val startAt = startOverrides[key] ?: lvlDef?.start ?: 1
            val current = (counters[key]?.plus(1)) ?: startAt
            counters[key] = current

            val formattedCurrent = formatNumberValue(current, numFmt)
            val marker = lvlDef?.lvlText?.takeIf { it.isNotBlank() }?.let { template ->
                var out = template
                for (lvl in 0..level) {
                    val placeholder = "%${lvl + 1}"
                    if (out.contains(placeholder)) {
                        val valNum = if (lvl == level) current else (counters[numId to lvl] ?: 1)
                        val fmt = abstractLevels[absId]?.get(lvl)?.numFmt ?: numFmt
                        out = out.replace(placeholder, formatNumberValue(valNum, fmt))
                    }
                }
                out
            } ?: "$formattedCurrent."
            return marker to indentDp
        }

        private fun mapBulletSymbol(raw: String?, level: Int): String {
            val fallback = when (level % 3) {
                0 -> "•"
                1 -> "◦"
                else -> "▪"
            }
            if (raw.isNullOrBlank()) return fallback
            val ch = raw.trim().firstOrNull() ?: return fallback
            return when (ch.code) {
                0xF0B7, 0xF0A7, 0x2022 -> "•"
                0x006F, 0x25CB, 0x25E6 -> "◦"
                0xF0A8, 0x25AA, 0x25A0 -> "▪"
                0xF0D8, 0x27A2 -> "➢"
                0xF0FC, 0x2713, 0x2714 -> "✓"
                else -> if (ch.code in 0xE000..0xF8FF) fallback else raw.trim()
            }
        }

        private fun formatNumberValue(n: Int, fmt: String): String {
            return when (fmt) {
                "lowerLetter" -> toAlpha(n, uppercase = false)
                "upperLetter" -> toAlpha(n, uppercase = true)
                "lowerRoman" -> toRoman(n).lowercase(Locale.US)
                "upperRoman" -> toRoman(n)
                "decimalZero" -> if (n < 10) "0$n" else n.toString()
                else -> n.toString()
            }
        }

        private fun toAlpha(num: Int, uppercase: Boolean): String {
            if (num <= 0) return num.toString()
            var n = num
            val sb = StringBuilder()
            while (n > 0) {
                n--
                val base = if (uppercase) 'A' else 'a'
                sb.append((base.code + (n % 26)).toChar())
                n /= 26
            }
            return sb.reverse().toString()
        }

        private fun toRoman(num: Int): String {
            if (num <= 0 || num >= 4000) return num.toString()
            val values = intArrayOf(1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1)
            val romans = arrayOf("M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I")
            var rem = num
            val sb = StringBuilder()
            for (i in values.indices) {
                while (rem >= values[i]) {
                    rem -= values[i]
                    sb.append(romans[i])
                }
            }
            return sb.toString()
        }
    }

    fun parseDocxEntries(title: String, entries: Map<String, ByteArray>): ParsedDocument.WordDocument {
        val docBytes = entries["word/document.xml"]
            ?: error("word/document.xml not found in Word file")

        val themeColors = entries["word/theme/theme1.xml"]?.let(::parseThemeColors).orEmpty()
        val stylesBundle = entries["word/styles.xml"]?.let { parseStylesXml(it, themeColors) }
            ?: StylesBundle(ParaStyleProps(), RunStyleProps(fontSizeSp = 11f), emptyMap())
        val numberingTracker = entries["word/numbering.xml"]?.let(::parseNumberingXml)
        val rels = entries["word/_rels/document.xml.rels"]?.let(::parseRelsXml).orEmpty()

        val blocks = parseDocumentBody(
            docBytes = docBytes,
            entries = entries,
            themeColors = themeColors,
            stylesBundle = stylesBundle,
            numberingTracker = numberingTracker,
            rels = rels
        )

        val note = if (blocks.isEmpty()) "No readable content found in this Word document." else null
        return ParsedDocument.WordDocument(title = title, blocks = blocks, note = note)
    }

    private fun newParser(bytes: ByteArray): XmlPullParser {
        return try {
            XmlPullParserFactory.newInstance().apply {
                isNamespaceAware = false
            }.newPullParser().apply {
                setInput(ByteArrayInputStream(bytes), "UTF-8")
            }
        } catch (_: Throwable) {
            DomXmlPullParser(bytes)
        }
    }

    private class DomXmlPullParser(bytes: ByteArray) : XmlPullParser {
        private sealed interface Event {
            data object StartDocument : Event
            data class StartTag(val tagName: String, val attrs: List<Pair<String, String>>) : Event
            data class Text(val content: String) : Event
            data class EndTag(val tagName: String) : Event
            data object EndDocument : Event
        }

        private val events: List<Event>
        private var cursor = 0

        init {
            val dbf = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            val doc = dbf.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
            val out = ArrayList<Event>(128)
            out.add(Event.StartDocument)
            doc.documentElement?.let { emitElement(it, out) }
            out.add(Event.EndDocument)
            events = out
        }

        private fun emitElement(el: Element, out: MutableList<Event>) {
            val attrMap = el.attributes
            val attrs = ArrayList<Pair<String, String>>(attrMap.length)
            for (i in 0 until attrMap.length) {
                val item = attrMap.item(i)
                attrs.add(item.nodeName to item.nodeValue.orEmpty())
            }
            out.add(Event.StartTag(el.nodeName, attrs))
            var child: Node? = el.firstChild
            while (child != null) {
                when (child.nodeType) {
                    Node.ELEMENT_NODE -> emitElement(child as Element, out)
                    Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                        val txt = child.nodeValue.orEmpty()
                        if (txt.isNotEmpty()) out.add(Event.Text(txt))
                    }
                }
                child = child.nextSibling
            }
            out.add(Event.EndTag(el.nodeName))
        }

        override fun getEventType(): Int = when (events[cursor]) {
            Event.StartDocument -> XmlPullParser.START_DOCUMENT
            is Event.StartTag -> XmlPullParser.START_TAG
            is Event.Text -> XmlPullParser.TEXT
            is Event.EndTag -> XmlPullParser.END_TAG
            Event.EndDocument -> XmlPullParser.END_DOCUMENT
        }

        override fun next(): Int {
            if (cursor < events.lastIndex) cursor++
            return eventType
        }

        override fun nextToken(): Int = next()

        override fun getName(): String? = when (val ev = events[cursor]) {
            is Event.StartTag -> ev.tagName
            is Event.EndTag -> ev.tagName
            else -> null
        }

        override fun getText(): String? = (events[cursor] as? Event.Text)?.content

        override fun getAttributeCount(): Int =
            (events[cursor] as? Event.StartTag)?.attrs?.size ?: -1

        override fun getAttributeName(index: Int): String =
            (events[cursor] as? Event.StartTag)?.attrs?.getOrNull(index)?.first.orEmpty()

        override fun getAttributeValue(index: Int): String =
            (events[cursor] as? Event.StartTag)?.attrs?.getOrNull(index)?.second.orEmpty()

        override fun getAttributeValue(namespace: String?, name: String?): String? {
            val tag = events[cursor] as? Event.StartTag ?: return null
            if (name == null) return null
            return tag.attrs.firstOrNull { it.first == name }?.second
        }

        override fun setFeature(name: String?, state: Boolean) {}
        override fun getFeature(name: String?): Boolean = false
        override fun setProperty(name: String?, value: Any?) {}
        override fun getProperty(name: String?): Any? = null
        override fun setInput(reader: Reader?) {}
        override fun setInput(inputStream: InputStream?, inputEncoding: String?) {}
        override fun getInputEncoding(): String? = "UTF-8"
        override fun defineEntityReplacementText(entityName: String?, replacementText: String?) {}
        override fun getNamespaceCount(depth: Int): Int = 0
        override fun getNamespacePrefix(pos: Int): String? = null
        override fun getNamespaceUri(pos: Int): String? = null
        override fun getNamespace(prefix: String?): String? = null
        override fun getDepth(): Int = 0
        override fun getPositionDescription(): String = ""
        override fun getLineNumber(): Int = 0
        override fun getColumnNumber(): Int = 0
        override fun isWhitespace(): Boolean = text?.isBlank() == true
        override fun getTextCharacters(holderForStartAndLength: IntArray?): CharArray? = null
        override fun getNamespace(): String = ""
        override fun getPrefix(): String? = null
        override fun isEmptyElementTag(): Boolean = false
        override fun getAttributeNamespace(index: Int): String = ""
        override fun getAttributePrefix(index: Int): String? = null
        override fun getAttributeType(index: Int): String = "CDATA"
        override fun isAttributeDefault(index: Int): Boolean = false
        override fun require(type: Int, namespace: String?, name: String?) {}
        override fun nextText(): String = ""
        override fun nextTag(): Int = next()
    }

    private fun XmlPullParser.localTag(): String = name?.substringAfter(':').orEmpty()

    private fun XmlPullParser.attr(localName: String): String? {
        getAttributeValue(null, "w:$localName")?.let { return it }
        getAttributeValue(null, "r:$localName")?.let { return it }
        getAttributeValue(null, localName)?.let { return it }
        for (i in 0 until attributeCount) {
            if (getAttributeName(i).substringAfter(':') == localName) {
                return getAttributeValue(i)
            }
        }
        return null
    }

    private fun parseThemeColors(bytes: ByteArray): Map<String, Long> {
        val colors = mutableMapOf<String, Long>()
        val parser = newParser(bytes)
        var currentSlot: String? = null
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.localTag()
                    when (tag) {
                        "dk1", "lt1", "dk2", "lt2",
                        "accent1", "accent2", "accent3", "accent4", "accent5", "accent6",
                        "hlink", "folHlink" -> currentSlot = tag
                        "srgbClr" -> {
                            val slot = currentSlot
                            val hex = parser.attr("val")
                            if (slot != null && hex != null) {
                                parseHexColor(hex)?.let { colors[slot] = it }
                            }
                        }
                        "sysClr" -> {
                            val slot = currentSlot
                            val hex = parser.attr("lastClr") ?: parser.attr("val")
                            if (slot != null && hex != null) {
                                parseHexColor(hex)?.let { colors[slot] = it }
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.localTag() == currentSlot) currentSlot = null
                }
            }
            event = parser.next()
        }
        colors["dark1"] = colors["dk1"] ?: 0xFF111827
        colors["light1"] = colors["lt1"] ?: 0xFFFFFFFF
        colors["dark2"] = colors["dk2"] ?: 0xFF1F2937
        colors["light2"] = colors["lt2"] ?: 0xFFF3F4F6
        colors["text1"] = colors["dk1"] ?: 0xFF111827
        colors["background1"] = colors["lt1"] ?: 0xFFFFFFFF
        colors["hyperlink"] = colors["hlink"] ?: 0xFF1A56DB
        return colors
    }

    private fun parseRelsXml(bytes: ByteArray): Map<String, RelTarget> {
        val map = mutableMapOf<String, RelTarget>()
        val parser = newParser(bytes)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.localTag() == "Relationship") {
                val id = parser.attr("Id").orEmpty()
                val target = parser.attr("Target").orEmpty()
                val type = parser.attr("Type").orEmpty()
                val mode = parser.attr("TargetMode").orEmpty()
                if (id.isNotBlank() && target.isNotBlank()) {
                    map[id] = RelTarget(
                        target = target,
                        type = type,
                        external = mode.equals("External", ignoreCase = true)
                    )
                }
            }
            event = parser.next()
        }
        return map
    }

    private fun parseStylesXml(bytes: ByteArray, themeColors: Map<String, Long>): StylesBundle {
        val defaultPara = ParaStyleProps()
        val defaultRun = RunStyleProps(fontSizeSp = 11f)
        val rawStyles = linkedMapOf<String, WordStyleDef>()

        val parser = newParser(bytes)
        var inDocDefaults = false
        var inRPrDefault = false
        var inPPrDefault = false
        var currentStyleId: String? = null
        var currentStyleType = ""
        var currentStyleName = ""
        var currentBasedOn: String? = null
        var curPara = ParaStyleProps()
        var curRun = RunStyleProps()
        var inPPr = false
        var inRPr = false
        var inPBdr = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.localTag()
                    when (tag) {
                        "docDefaults" -> inDocDefaults = true
                        "rPrDefault" -> if (inDocDefaults) inRPrDefault = true
                        "pPrDefault" -> if (inDocDefaults) inPPrDefault = true
                        "style" -> {
                            currentStyleId = parser.attr("styleId")
                            currentStyleType = parser.attr("type").orEmpty()
                            currentStyleName = ""
                            currentBasedOn = null
                            curPara = ParaStyleProps()
                            curRun = RunStyleProps()
                        }
                        "name" -> if (currentStyleId != null) {
                            currentStyleName = parser.attr("val").orEmpty()
                        }
                        "basedOn" -> if (currentStyleId != null) {
                            currentBasedOn = parser.attr("val")
                        }
                        "pPr" -> {
                            inPPr = true
                            inPBdr = false
                        }
                        "rPr" -> inRPr = true
                        "pBdr" -> if (inPPr) inPBdr = true
                        else -> {
                            val targetPara = when {
                                inPPrDefault && inPPr -> defaultPara
                                currentStyleId != null && inPPr -> curPara
                                else -> null
                            }
                            val targetRun = when {
                                inRPrDefault && inRPr -> defaultRun
                                currentStyleId != null && inRPr -> curRun
                                else -> null
                            }
                            if (targetPara != null) {
                                applyParaPropertyTag(parser, tag, targetPara, inPBdr, themeColors)
                            }
                            if (targetRun != null) {
                                applyRunPropertyTag(parser, tag, targetRun, themeColors)
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.localTag()) {
                        "docDefaults" -> inDocDefaults = false
                        "rPrDefault" -> inRPrDefault = false
                        "pPrDefault" -> inPPrDefault = false
                        "pBdr" -> inPBdr = false
                        "pPr" -> {
                            inPPr = false
                            inPBdr = false
                        }
                        "rPr" -> inRPr = false
                        "style" -> {
                            val id = currentStyleId
                            if (!id.isNullOrBlank()) {
                                rawStyles[id] = WordStyleDef(
                                    id = id,
                                    type = currentStyleType,
                                    name = currentStyleName,
                                    basedOn = currentBasedOn,
                                    paraProps = curPara,
                                    runProps = curRun
                                )
                            }
                            currentStyleId = null
                        }
                    }
                }
            }
            event = parser.next()
        }

        // Resolve basedOn inheritance chains
        val resolved = linkedMapOf<String, WordStyleDef>()
        fun resolveStyle(id: String, visiting: MutableSet<String>): WordStyleDef? {
            resolved[id]?.let { return it }
            val raw = rawStyles[id] ?: return null
            if (!visiting.add(id)) return raw
            val mergedPara = defaultPara.copy()
            val mergedRun = defaultRun.copy()
            raw.basedOn?.let { baseId ->
                resolveStyle(baseId, visiting)?.let { base ->
                    mergedPara.overlayFrom(base.paraProps)
                    mergedRun.overlayFrom(base.runProps)
                }
            }
            mergedPara.overlayFrom(raw.paraProps)
            mergedRun.overlayFrom(raw.runProps)
            visiting.remove(id)
            val result = raw.copy(paraProps = mergedPara, runProps = mergedRun)
            resolved[id] = result
            return result
        }
        rawStyles.keys.forEach { resolveStyle(it, mutableSetOf()) }

        return StylesBundle(defaultPara, defaultRun, resolved)
    }

    private fun parseNumberingXml(bytes: ByteArray): NumberingTracker {
        val abstractLevels = mutableMapOf<String, MutableMap<Int, NumberLevelDef>>()
        val numToAbstract = mutableMapOf<String, String>()
        val startOverrides = mutableMapOf<Pair<String, Int>, Int>()

        val parser = newParser(bytes)
        var curAbsId: String? = null
        var curLvl: Int? = null
        var curFmt = "bullet"
        var curText = ""
        var curStart = 1
        var curIndent: Float? = null
        var curNumId: String? = null
        var curOverrideLvl: Int? = null

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.localTag()) {
                        "abstractNum" -> curAbsId = parser.attr("abstractNumId")
                        "lvl" -> {
                            if (curAbsId != null) {
                                curLvl = parser.attr("ilvl")?.toIntOrNull() ?: 0
                                curFmt = "bullet"
                                curText = ""
                                curStart = 1
                                curIndent = null
                            }
                        }
                        "start" -> parser.attr("val")?.toIntOrNull()?.let { curStart = it }
                        "numFmt" -> parser.attr("val")?.let { curFmt = it }
                        "lvlText" -> parser.attr("val")?.let { curText = it }
                        "ind" -> {
                            val leftTwips = (parser.attr("left") ?: parser.attr("start"))?.toFloatOrNull()
                            if (leftTwips != null) {
                                curIndent = (leftTwips / 20f).coerceIn(0f, 180f)
                            }
                        }
                        "num" -> curNumId = parser.attr("numId")
                        "abstractNumId" -> {
                            val nid = curNumId
                            val absVal = parser.attr("val")
                            if (nid != null && absVal != null) {
                                numToAbstract[nid] = absVal
                            }
                        }
                        "lvlOverride" -> if (curNumId != null) {
                            curOverrideLvl = parser.attr("ilvl")?.toIntOrNull()
                        }
                        "startOverride" -> {
                            val nid = curNumId
                            val lvl = curOverrideLvl
                            val startVal = parser.attr("val")?.toIntOrNull()
                            if (nid != null && lvl != null && startVal != null) {
                                startOverrides[nid to lvl] = startVal
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.localTag()) {
                        "lvl" -> {
                            val absId = curAbsId
                            val lvl = curLvl
                            if (absId != null && lvl != null) {
                                val map = abstractLevels.getOrPut(absId) { mutableMapOf() }
                                map[lvl] = NumberLevelDef(lvl, curFmt, curText, curStart, curIndent)
                            }
                            curLvl = null
                        }
                        "abstractNum" -> curAbsId = null
                        "lvlOverride" -> curOverrideLvl = null
                        "num" -> curNumId = null
                    }
                }
            }
            event = parser.next()
        }
        return NumberingTracker(abstractLevels, numToAbstract, startOverrides)
    }

    private fun parseDocumentBody(
        docBytes: ByteArray,
        entries: Map<String, ByteArray>,
        themeColors: Map<String, Long>,
        stylesBundle: StylesBundle,
        numberingTracker: NumberingTracker?,
        rels: Map<String, RelTarget>
    ): List<WordBlock> {
        val blocks = mutableListOf<WordBlock>()
        val parser = newParser(docBytes)

        var pageCounter = 1
        var consecutiveBlankParas = 0

        // Table state
        var inTable = false
        var tableColWeights = mutableListOf<Float>()
        var tableHasBorders = true
        var tableRows = mutableListOf<WordTableRow>()
        var inTblPr = false
        var inTblBorders = false

        var inRow = false
        var rowIsHeader = false
        var rowCells = mutableListOf<WordTableCell>()
        var inTrPr = false

        var inCell = false
        var cellParagraphs = mutableListOf<WordBlock.RichParagraph>()
        var cellColSpan = 1
        var cellVMergeContinue = false
        var cellWidthTwips: Float? = null
        var cellShadingArgb: Long? = null
        var cellVerticalCenter = false
        var cellHasBorders = true
        var inTcPr = false
        var inTcBorders = false

        // Paragraph state
        var inParagraph = false
        var inPPr = false
        var inPBdr = false
        var paraStyleId = ""
        var paraProps = ParaStyleProps()
        var paraDefaultRunProps = RunStyleProps()
        val runs = mutableListOf<WordRun>()

        // Hyperlink state
        var activeLinkUrl: String? = null

        // Run state
        var inRun = false
        var inRPr = false
        var runStyleId = ""
        var runProps = RunStyleProps()
        val runTextBuf = StringBuilder()
        var inText = false

        // Drawing / Image state
        var inDrawing = false
        var drawingExtentW: Float? = null
        var drawingExtentH: Float? = null
        var drawingAlt = ""
        var pendingImage: WordBlock.ImageBlock? = null

        fun resolveCurrentParaState(): Triple<ParaStyleProps, RunStyleProps, Int> {
            val styleDef = stylesBundle.styles[paraStyleId]
            val mergedPara = stylesBundle.defaultPara.copy()
            styleDef?.let { mergedPara.overlayFrom(it.paraProps) }
            mergedPara.overlayFrom(paraProps)

            val mergedRun = stylesBundle.defaultRun.copy()
            styleDef?.let { mergedRun.overlayFrom(it.runProps) }
            mergedRun.overlayFrom(paraDefaultRunProps)

            val styleName = styleDef?.name.orEmpty()
            val headingLevel = detectHeadingLevel(
                styleId = paraStyleId,
                styleName = styleName,
                outlineLvl = mergedPara.outlineLvl
            )
            return Triple(mergedPara, mergedRun, headingLevel)
        }

        fun flushRun() {
            if (runTextBuf.isEmpty()) return
            val (_, paraRunDefaults, headingLevel) = resolveCurrentParaState()
            val effective = paraRunDefaults.copy()
            if (runStyleId.isNotBlank()) {
                stylesBundle.styles[runStyleId]?.let { effective.overlayFrom(it.runProps) }
            }
            effective.overlayFrom(runProps)

            var rawText = runTextBuf.toString()
            val shouldConvertBijoy = effective.isBijoyFont == true ||
                (effective.isBijoyFont == null && BijoyUnicodeConverter.looksLikeBijoyAnsi(rawText))
            if (shouldConvertBijoy) {
                rawText = BijoyUnicodeConverter.convertToUnicode(rawText)
            } else if (effective.caps == true) {
                rawText = rawText.uppercase(Locale.getDefault())
            }

            val isLink = !activeLinkUrl.isNullOrBlank()
            val finalColor = effective.colorArgb ?: if (isLink) 0xFF1A56DB else null
            val finalUnderline = effective.underline ?: isLink
            val finalSize = effective.fontSizeSp ?: when (headingLevel) {
                1 -> 20f
                2 -> 16f
                3 -> 14f
                4 -> 12.5f
                else -> null
            }
            val finalBold = effective.bold ?: (headingLevel in 1..3)

            runs.add(
                WordRun(
                    text = rawText,
                    isBold = finalBold,
                    isItalic = effective.italic == true,
                    isUnderline = finalUnderline,
                    isStrikethrough = effective.strike == true,
                    fontSizeSp = finalSize,
                    colorArgb = finalColor,
                    highlightArgb = effective.highlightArgb,
                    verticalAlign = effective.verticalAlign ?: WordVerticalAlign.BASELINE,
                    isMonospace = effective.isMonospace == true,
                    isSerif = effective.isSerif == true,
                    linkUrl = activeLinkUrl
                )
            )
            runTextBuf.clear()
        }

        fun emitImageIfAny(imageBytes: ByteArray, widthDp: Float?, heightDp: Float?, alt: String, align: WordTextAlign) {
            if (inTable && inCell) return // keep table cells clean and concise
            blocks.add(
                WordBlock.ImageBlock(
                    bytes = imageBytes,
                    widthDp = widthDp,
                    heightDp = heightDp,
                    align = align,
                    altText = alt
                )
            )
            consecutiveBlankParas = 0
        }

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.localTag()
                    when (tag) {
                        "tbl" -> if (!inTable) {
                            inTable = true
                            tableColWeights = mutableListOf()
                            tableHasBorders = true
                            tableRows = mutableListOf()
                        }
                        "tblPr" -> if (inTable && !inRow) inTblPr = true
                        "tblBorders" -> if (inTblPr) {
                            inTblBorders = true
                        }
                        "gridCol" -> if (inTable && !inRow) {
                            val w = parser.attr("w")?.toFloatOrNull()
                            if (w != null && w > 0f) tableColWeights.add(w)
                        }
                        "tr" -> if (inTable && !inRow) {
                            inRow = true
                            rowIsHeader = false
                            rowCells = mutableListOf()
                        }
                        "trPr" -> if (inRow && !inCell) inTrPr = true
                        "tblHeader" -> if (inTrPr) rowIsHeader = true
                        "tc" -> if (inRow && !inCell) {
                            inCell = true
                            cellParagraphs = mutableListOf()
                            cellColSpan = 1
                            cellVMergeContinue = false
                            cellWidthTwips = null
                            cellShadingArgb = null
                            cellVerticalCenter = false
                            cellHasBorders = tableHasBorders
                        }
                        "tcPr" -> if (inCell && !inParagraph) inTcPr = true
                        "tcBorders" -> if (inTcPr) inTcBorders = true
                        "gridSpan" -> if (inTcPr) {
                            cellColSpan = (parser.attr("val")?.toIntOrNull() ?: 1).coerceAtLeast(1)
                        }
                        "vMerge" -> if (inTcPr) {
                            val v = parser.attr("val")
                            if (v == null || v == "continue") {
                                cellVMergeContinue = true
                            }
                        }
                        "tcW" -> if (inTcPr) {
                            val type = parser.attr("type").orEmpty()
                            val w = parser.attr("w")?.toFloatOrNull()
                            if (w != null && w > 0f && type != "auto") {
                                cellWidthTwips = w
                            }
                        }
                        "vAlign" -> if (inTcPr) {
                            cellVerticalCenter = parser.attr("val").equals("center", ignoreCase = true)
                        }
                        "p" -> {
                            inParagraph = true
                            inPPr = false
                            inPBdr = false
                            paraStyleId = ""
                            paraProps = ParaStyleProps()
                            paraDefaultRunProps = RunStyleProps()
                            runs.clear()
                            pendingImage = null
                        }
                        "pPr" -> if (inParagraph && !inRun) {
                            inPPr = true
                            inPBdr = false
                        }
                        "pBdr" -> if (inPPr) inPBdr = true
                        "pStyle" -> if (inPPr) {
                            paraStyleId = parser.attr("val").orEmpty()
                        }
                        "hyperlink" -> if (inParagraph) {
                            val rId = parser.attr("id")
                            val anchor = parser.attr("anchor")
                            val rel = rId?.let { rels[it] }
                            activeLinkUrl = when {
                                rel != null && rel.target.isNotBlank() -> rel.target
                                !anchor.isNullOrBlank() -> "#$anchor"
                                else -> null
                            }
                        }
                        "r" -> if (inParagraph) {
                            inRun = true
                            inRPr = false
                            runStyleId = ""
                            runProps = RunStyleProps()
                            runTextBuf.clear()
                        }
                        "rPr" -> when {
                            inRun -> inRPr = true
                            inPPr -> inRPr = true
                        }
                        "rStyle" -> if (inRPr && inRun) {
                            runStyleId = parser.attr("val").orEmpty()
                        }
                        "drawing", "pict" -> if (inRun) {
                            inDrawing = true
                            drawingExtentW = null
                            drawingExtentH = null
                            drawingAlt = ""
                        }
                        "extent" -> if (inDrawing) {
                            val cx = parser.attr("cx")?.toFloatOrNull()
                            val cy = parser.attr("cy")?.toFloatOrNull()
                            if (cx != null && cx > 0f) drawingExtentW = (cx / 9525f).coerceIn(24f, 640f)
                            if (cy != null && cy > 0f) drawingExtentH = (cy / 9525f).coerceIn(24f, 840f)
                        }
                        "docPr" -> if (inDrawing) {
                            drawingAlt = parser.attr("descr").orEmpty().ifBlank { parser.attr("name").orEmpty() }
                        }
                        "blip", "imagedata" -> if (inDrawing) {
                            val rId = parser.attr("embed") ?: parser.attr("id")
                            val relTarget = rId?.let { rels[it] }
                            if (relTarget != null && !relTarget.external) {
                                val normalizedPath = resolveWordRelPath(relTarget.target)
                                val imgBytes = entries[normalizedPath]
                                if (imgBytes != null && imgBytes.isNotEmpty()) {
                                    pendingImage = WordBlock.ImageBlock(
                                        bytes = imgBytes,
                                        widthDp = drawingExtentW,
                                        heightDp = drawingExtentH,
                                        align = WordTextAlign.CENTER,
                                        altText = drawingAlt
                                    )
                                }
                            }
                        }
                        "t" -> if (inRun && !inDrawing) {
                            inText = true
                        }
                        "tab" -> if (inRun && !inDrawing) {
                            runTextBuf.append("    ")
                        }
                        "noBreakHyphen" -> if (inRun && !inDrawing) {
                            runTextBuf.append('-')
                        }
                        "br", "cr" -> if (inParagraph && !inDrawing) {
                            val brType = parser.attr("type")
                            if (brType.equals("page", ignoreCase = true) && !inTable) {
                                flushRun()
                                pageCounter++
                                blocks.add(WordBlock.PageBreak(pageCounter))
                            } else if (inRun) {
                                runTextBuf.append('\n')
                            }
                        }
                        "sym" -> if (inRun && !inDrawing) {
                            val charHex = parser.attr("char")
                            val code = charHex?.toIntOrNull(16)
                            if (code != null) {
                                runTextBuf.append(mapSymbolChar(code))
                            }
                        }
                        else -> {
                            when {
                                inTblBorders && tag in setOf("top", "bottom", "left", "right", "insideH", "insideV") -> {
                                    val bVal = parser.attr("val")
                                    if (bVal.equals("none", ignoreCase = true) || bVal.equals("nil", ignoreCase = true)) {
                                        if (tag == "insideH" || tag == "insideV" || tag == "left" || tag == "right") {
                                            tableHasBorders = false
                                        }
                                    }
                                }
                                inTcBorders && tag in setOf("top", "bottom", "left", "right") -> {
                                    val bVal = parser.attr("val")
                                    if (bVal.equals("none", ignoreCase = true) || bVal.equals("nil", ignoreCase = true)) {
                                        cellHasBorders = false
                                    }
                                }
                                inTcPr && tag == "shd" -> {
                                    val fill = parser.attr("fill")
                                    if (!fill.isNullOrBlank() && !fill.equals("auto", ignoreCase = true)) {
                                        cellShadingArgb = parseHexColor(fill)
                                    }
                                }
                                inRun && inRPr -> {
                                    applyRunPropertyTag(parser, tag, runProps, themeColors)
                                }
                                inPPr && inRPr -> {
                                    applyRunPropertyTag(parser, tag, paraDefaultRunProps, themeColors)
                                }
                                inPPr -> {
                                    applyParaPropertyTag(parser, tag, paraProps, inPBdr, themeColors)
                                }
                            }
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inText && inRun) {
                        runTextBuf.append(parser.text.orEmpty())
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.localTag()
                    when (tag) {
                        "t" -> inText = false
                        "drawing", "pict" -> inDrawing = false
                        "rPr" -> inRPr = false
                        "r" -> {
                            flushRun()
                            inRun = false
                            inRPr = false
                        }
                        "hyperlink" -> activeLinkUrl = null
                        "pBdr" -> inPBdr = false
                        "pPr" -> {
                            inPPr = false
                            inPBdr = false
                        }
                        "p" -> {
                            val (mergedPara, _, headingLevel) = resolveCurrentParaState()
                            if (mergedPara.pageBreakBefore == true && !inTable && blocks.isNotEmpty()) {
                                pageCounter++
                                blocks.add(WordBlock.PageBreak(pageCounter))
                            }

                            val mergedRuns = coalesceRuns(runs)
                            val nonEmptyText = mergedRuns.any { it.text.isNotBlank() }

                            val numId = mergedPara.numId
                            val ilvl = (mergedPara.ilvl ?: 0).coerceIn(0, 8)
                            val listRes = if (!numId.isNullOrBlank() && numId != "0" && nonEmptyText) {
                                numberingTracker?.nextMarker(numId, ilvl)
                                    ?: (if (ilvl % 2 == 0) "•" else "◦") to null
                            } else null

                            val leftIndent = (mergedPara.leftIndentDp ?: listRes?.second ?: 0f) +
                                (if (listRes != null && mergedPara.leftIndentDp == null) ilvl * 16f else 0f)

                            val paraFormat = WordParagraphFormat(
                                align = mergedPara.align ?: WordTextAlign.START,
                                leftIndentDp = leftIndent.coerceIn(0f, 160f),
                                firstLineIndentDp = (mergedPara.firstLineIndentDp ?: 0f).coerceIn(-40f, 120f),
                                spaceBeforeDp = (mergedPara.spaceBeforeDp ?: if (headingLevel > 0) 8f else 0f).coerceIn(0f, 40f),
                                spaceAfterDp = (mergedPara.spaceAfterDp ?: if (inTable) 2f else 5f).coerceIn(0f, 36f),
                                lineSpacingMultiplier = (mergedPara.lineSpacingMult ?: 1.32f).coerceIn(1.05f, 2.2f),
                                shadingArgb = mergedPara.shadingArgb,
                                hasLeftBorder = mergedPara.hasLeftBorder == true,
                                leftBorderColorArgb = mergedPara.leftBorderColorArgb,
                                hasBottomBorder = mergedPara.hasBottomBorder == true
                            )

                            if (inTable && inCell) {
                                if (nonEmptyText || cellParagraphs.isEmpty()) {
                                    cellParagraphs.add(
                                        WordBlock.RichParagraph(
                                            runs = if (nonEmptyText) mergedRuns else emptyList(),
                                            headingLevel = headingLevel,
                                            listMarker = listRes?.first?.takeIf { it.isNotBlank() },
                                            listLevel = ilvl,
                                            format = paraFormat
                                        )
                                    )
                                }
                            } else {
                                pendingImage?.let { img ->
                                    emitImageIfAny(
                                        imageBytes = img.bytes,
                                        widthDp = img.widthDp,
                                        heightDp = img.heightDp,
                                        alt = img.altText,
                                        align = paraFormat.align
                                    )
                                }
                                if (nonEmptyText) {
                                    consecutiveBlankParas = 0
                                    blocks.add(
                                        WordBlock.RichParagraph(
                                            runs = mergedRuns,
                                            headingLevel = headingLevel,
                                            listMarker = listRes?.first?.takeIf { it.isNotBlank() },
                                            listLevel = ilvl,
                                            format = paraFormat
                                        )
                                    )
                                } else if (pendingImage == null && blocks.isNotEmpty() && consecutiveBlankParas < 2) {
                                    consecutiveBlankParas++
                                    blocks.add(
                                        WordBlock.RichParagraph(
                                            runs = emptyList(),
                                            format = paraFormat.copy(spaceAfterDp = paraFormat.spaceAfterDp.coerceAtLeast(8f))
                                        )
                                    )
                                }
                            }
                            pendingImage = null
                            inParagraph = false
                        }
                        "tcBorders" -> inTcBorders = false
                        "tcPr" -> {
                            inTcPr = false
                            inTcBorders = false
                        }
                        "tc" -> if (inRow && inCell) {
                            rowCells.add(
                                WordTableCell(
                                    paragraphs = cellParagraphs.toList(),
                                    colSpan = cellColSpan,
                                    vMergeContinue = cellVMergeContinue,
                                    widthWeight = cellWidthTwips,
                                    shadingArgb = cellShadingArgb,
                                    verticalCenter = cellVerticalCenter,
                                    hasBorders = cellHasBorders
                                )
                            )
                            inCell = false
                        }
                        "trPr" -> inTrPr = false
                        "tr" -> if (inTable && inRow) {
                            if (rowCells.isNotEmpty()) {
                                tableRows.add(WordTableRow(cells = rowCells.toList(), isHeader = rowIsHeader))
                            }
                            inRow = false
                        }
                        "tblBorders" -> inTblBorders = false
                        "tblPr" -> {
                            inTblPr = false
                            inTblBorders = false
                        }
                        "tbl" -> if (inTable) {
                            if (tableRows.isNotEmpty()) {
                                val normalizedCols = normalizeColumnWidths(tableColWeights, tableRows)
                                blocks.add(
                                    WordBlock.Table(
                                        rows = tableRows.toList(),
                                        columnWidths = normalizedCols,
                                        hasBorders = tableHasBorders
                                    )
                                )
                                consecutiveBlankParas = 0
                            }
                            inTable = false
                        }
                    }
                }
            }
            event = parser.next()
        }

        // Trim trailing blank spacer paragraphs
        while (blocks.lastOrNull()?.let { it is WordBlock.RichParagraph && it.runs.isEmpty() } == true) {
            blocks.removeAt(blocks.lastIndex)
        }
        return blocks
    }

    private fun applyParaPropertyTag(
        parser: XmlPullParser,
        tag: String,
        target: ParaStyleProps,
        inPBdr: Boolean,
        themeColors: Map<String, Long>
    ) {
        when (tag) {
            "jc" -> {
                target.align = when (parser.attr("val")?.lowercase(Locale.US)) {
                    "center" -> WordTextAlign.CENTER
                    "right", "end" -> WordTextAlign.END
                    "both", "distribute" -> WordTextAlign.JUSTIFY
                    else -> WordTextAlign.START
                }
            }
            "ind" -> {
                val left = (parser.attr("left") ?: parser.attr("start"))?.toFloatOrNull()
                val hanging = parser.attr("hanging")?.toFloatOrNull()
                val firstLine = parser.attr("firstLine")?.toFloatOrNull()
                if (left != null) target.leftIndentDp = left / 20f
                if (firstLine != null) target.firstLineIndentDp = firstLine / 20f
                else if (hanging != null) target.firstLineIndentDp = -(hanging / 20f)
            }
            "spacing" -> {
                val before = parser.attr("before")?.toFloatOrNull()
                val after = parser.attr("after")?.toFloatOrNull()
                val line = parser.attr("line")?.toFloatOrNull()
                val lineRule = parser.attr("lineRule").orEmpty()
                if (before != null) target.spaceBeforeDp = before / 20f
                if (after != null) target.spaceAfterDp = after / 20f
                if (line != null && (lineRule.isEmpty() || lineRule == "auto")) {
                    target.lineSpacingMult = (line / 240f) * 1.24f
                }
            }
            "shd" -> {
                val fill = parser.attr("fill")
                val themeFill = parser.attr("themeFill")
                target.shadingArgb = when {
                    !fill.isNullOrBlank() && !fill.equals("auto", ignoreCase = true) -> parseHexColor(fill)
                    !themeFill.isNullOrBlank() -> themeColors[themeFill]
                    else -> target.shadingArgb
                }
            }
            "left", "start" -> if (inPBdr) {
                val bVal = parser.attr("val")
                if (!bVal.equals("none", ignoreCase = true) && !bVal.equals("nil", ignoreCase = true)) {
                    target.hasLeftBorder = true
                    parser.attr("color")?.let { target.leftBorderColorArgb = parseHexColor(it) }
                }
            }
            "bottom" -> if (inPBdr) {
                val bVal = parser.attr("val")
                if (!bVal.equals("none", ignoreCase = true) && !bVal.equals("nil", ignoreCase = true)) {
                    target.hasBottomBorder = true
                }
            }
            "numId" -> parser.attr("val")?.let { target.numId = it }
            "ilvl" -> parser.attr("val")?.toIntOrNull()?.let { target.ilvl = it }
            "outlineLvl" -> parser.attr("val")?.toIntOrNull()?.let { target.outlineLvl = it }
            "pageBreakBefore" -> {
                val v = parser.attr("val")
                target.pageBreakBefore = v != "0" && v != "false"
            }
        }
    }

    private fun applyRunPropertyTag(
        parser: XmlPullParser,
        tag: String,
        target: RunStyleProps,
        themeColors: Map<String, Long>
    ) {
        when (tag) {
            "b" -> {
                val v = parser.attr("val")
                target.bold = v != "0" && !v.equals("false", ignoreCase = true)
            }
            "i" -> {
                val v = parser.attr("val")
                target.italic = v != "0" && !v.equals("false", ignoreCase = true)
            }
            "u" -> {
                val v = parser.attr("val")
                target.underline = v == null || (!v.equals("none", ignoreCase = true) && v != "0" && !v.equals("false", ignoreCase = true))
            }
            "strike", "dstrike" -> {
                val v = parser.attr("val")
                target.strike = v != "0" && !v.equals("false", ignoreCase = true)
            }
            "caps" -> {
                val v = parser.attr("val")
                target.caps = v != "0" && !v.equals("false", ignoreCase = true)
            }
            "sz" -> {
                val halfPts = parser.attr("val")?.toFloatOrNull()
                if (halfPts != null && halfPts > 0f) {
                    target.fontSizeSp = (halfPts / 2f).coerceIn(7f, 48f)
                }
            }
            "color" -> {
                val hex = parser.attr("val")
                val theme = parser.attr("themeColor")
                when {
                    !hex.isNullOrBlank() && !hex.equals("auto", ignoreCase = true) -> {
                        parseHexColor(hex)?.let { target.colorArgb = it }
                    }
                    !theme.isNullOrBlank() -> {
                        themeColors[theme]?.let { target.colorArgb = it }
                    }
                }
            }
            "highlight" -> {
                val name = parser.attr("val")?.lowercase(Locale.US)
                parseHighlightColor(name)?.let { target.highlightArgb = it }
            }
            "shd" -> {
                val fill = parser.attr("fill")
                if (!fill.isNullOrBlank() && !fill.equals("auto", ignoreCase = true)) {
                    parseHexColor(fill)?.let { target.highlightArgb = it }
                }
            }
            "vertAlign" -> {
                target.verticalAlign = when (parser.attr("val")?.lowercase(Locale.US)) {
                    "superscript" -> WordVerticalAlign.SUPERSCRIPT
                    "subscript" -> WordVerticalAlign.SUBSCRIPT
                    else -> WordVerticalAlign.BASELINE
                }
            }
            "rFonts" -> {
                val fontRaw = (parser.attr("ascii")
                    ?: parser.attr("hAnsi")
                    ?: parser.attr("cs")
                    ?: parser.attr("eastAsia")).orEmpty()
                val font = fontRaw.lowercase(Locale.US)
                if (font.isNotBlank()) {
                    val bijoy = BijoyUnicodeConverter.isBijoyFontName(fontRaw)
                    target.isBijoyFont = bijoy
                    target.isMonospace = !bijoy && (font.contains("mono") || font.contains("courier") || font.contains("consolas"))
                    target.isSerif = !bijoy && !(target.isMonospace ?: false) && (font.contains("times") || font.contains("georgia") || font.contains("garamond") || font.contains("cambria") || font.contains("serif"))
                }
            }
        }
    }

    private fun detectHeadingLevel(styleId: String, styleName: String, outlineLvl: Int?): Int {
        val combined = "$styleId $styleName".lowercase(Locale.US)
        return when {
            combined.contains("title") && !combined.contains("subtitle") -> 1
            combined.contains("subtitle") -> 2
            combined.contains("heading1") || combined.contains("heading 1") || styleId == "1" -> 1
            combined.contains("heading2") || combined.contains("heading 2") || styleId == "2" -> 2
            combined.contains("heading3") || combined.contains("heading 3") || styleId == "3" -> 3
            combined.contains("heading4") || combined.contains("heading 4") || styleId == "4" -> 4
            combined.contains("heading") -> 3
            outlineLvl != null && outlineLvl in 0..3 -> outlineLvl + 1
            else -> 0
        }
    }

    private fun coalesceRuns(runs: List<WordRun>): List<WordRun> {
        if (runs.size <= 1) return runs.toList()
        val out = mutableListOf<WordRun>()
        for (run in runs) {
            if (run.text.isEmpty()) continue
            val prev = out.lastOrNull()
            if (prev != null &&
                prev.isBold == run.isBold &&
                prev.isItalic == run.isItalic &&
                prev.isUnderline == run.isUnderline &&
                prev.isStrikethrough == run.isStrikethrough &&
                prev.fontSizeSp == run.fontSizeSp &&
                prev.colorArgb == run.colorArgb &&
                prev.highlightArgb == run.highlightArgb &&
                prev.verticalAlign == run.verticalAlign &&
                prev.isMonospace == run.isMonospace &&
                prev.isSerif == run.isSerif &&
                prev.linkUrl == run.linkUrl
            ) {
                out[out.lastIndex] = prev.copy(text = prev.text + run.text)
            } else {
                out.add(run)
            }
        }
        return out
    }

    private fun normalizeColumnWidths(
        gridWeights: List<Float>,
        rows: List<WordTableRow>
    ): List<Float> {
        val maxCols = maxOf(
            gridWeights.size,
            rows.maxOfOrNull { row -> row.cells.sumOf { it.colSpan } } ?: 1
        ).coerceAtLeast(1)

        val raw = FloatArray(maxCols) { idx ->
            gridWeights.getOrNull(idx)?.takeIf { it > 0f } ?: 1f
        }
        if (gridWeights.isEmpty()) {
            val firstFullRow = rows.firstOrNull { row ->
                row.cells.sumOf { it.colSpan } == maxCols && row.cells.all { it.colSpan == 1 && (it.widthWeight ?: 0f) > 0f }
            }
            if (firstFullRow != null) {
                firstFullRow.cells.forEachIndexed { idx, cell ->
                    raw[idx] = cell.widthWeight ?: 1f
                }
            }
        }
        val sum = raw.sum().coerceAtLeast(1f)
        return raw.map { (it / sum).coerceAtLeast(0.06f) }
    }

    private fun resolveWordRelPath(target: String): String {
        val clean = target.replace('\\', '/').removePrefix("/")
        return when {
            clean.startsWith("word/") -> clean
            clean.startsWith("../") -> clean.removePrefix("../")
            else -> "word/$clean"
        }
    }

    private fun mapSymbolChar(code: Int): Char {
        return when (code) {
            0xF0B7 -> '•'
            0xF0A7 -> '▪'
            0xF0D8 -> '➢'
            0xF0FC -> '✓'
            0xF0E0 -> '→'
            0xF0DF -> '←'
            else -> if (code in 32..0xFFFD) code.toChar() else '•'
        }
    }

    internal fun parseHexColor(hex: String?): Long? {
        if (hex.isNullOrBlank()) return null
        val clean = hex.trim().removePrefix("#")
        if (clean.length == 6) {
            val rgb = clean.toLongOrNull(16) ?: return null
            return 0xFF000000L or rgb
        }
        if (clean.length == 8) {
            return clean.toLongOrNull(16)
        }
        return null
    }

    private fun parseHighlightColor(name: String?): Long? {
        return when (name) {
            "yellow" -> 0xFFFEF08A
            "green" -> 0xFFBBF7D0
            "cyan" -> 0xFFA5F3FC
            "magenta" -> 0xFFF5D0FE
            "blue" -> 0xFFBFDBFE
            "red" -> 0xFFFECACA
            "darkblue" -> 0xFF1E3A8A
            "darkcyan" -> 0xFF155E75
            "darkgreen" -> 0xFF14532D
            "darkmagenta" -> 0xFF701A75
            "darkred" -> 0xFF7F1D1D
            "darkyellow" -> 0xFFCA8A04
            "darkgray", "darkgrey" -> 0xFF6B7280
            "lightgray", "lightgrey" -> 0xFFE5E7EB
            "black" -> 0xFF111827
            else -> null
        }
    }

    /**
     * Parses RTF documents while preserving Unicode characters (including Bengali \uN? escapes),
     * bold/italic/underline runs, and paragraph alignment.
     */
    fun parseRtfDocument(title: String, rtfBytes: ByteArray): ParsedDocument.WordDocument {
        val rtf = String(rtfBytes, Charsets.ISO_8859_1)
        val blocks = mutableListOf<WordBlock>()

        data class RtfState(
            var bold: Boolean = false,
            var italic: Boolean = false,
            var underline: Boolean = false,
            var strike: Boolean = false,
            var align: WordTextAlign = WordTextAlign.START,
            var fontSizeSp: Float? = null,
            var fontIndex: Int? = null,
            var inFontTable: Boolean = false,
            var skipGroup: Boolean = false,
            var ucSkip: Int = 1
        ) {
            fun clone() = copy()
        }

        val bijoyFontIds = hashSetOf<Int>()
        val fontNameBuf = StringBuilder()
        var currentTableFontId: Int? = null

        val stack = ArrayDeque<RtfState>()
        var state = RtfState()
        var currentRuns = mutableListOf<WordRun>()
        val textBuf = StringBuilder()

        fun registerPendingTableFont() {
            val fid = currentTableFontId
            val name = fontNameBuf.toString().trim().trimEnd(';').trim()
            if (fid != null && name.isNotEmpty() && BijoyUnicodeConverter.isBijoyFontName(name)) {
                bijoyFontIds.add(fid)
            }
            fontNameBuf.clear()
        }

        fun flushRtfRun() {
            if (textBuf.isEmpty()) return
            val raw = textBuf.toString()
            val isBijoy = (state.fontIndex != null && state.fontIndex in bijoyFontIds) ||
                BijoyUnicodeConverter.looksLikeBijoyAnsi(raw)
            val text = if (isBijoy) BijoyUnicodeConverter.convertToUnicode(raw) else raw
            currentRuns.add(
                WordRun(
                    text = text,
                    isBold = state.bold,
                    isItalic = state.italic,
                    isUnderline = state.underline,
                    isStrikethrough = state.strike,
                    fontSizeSp = state.fontSizeSp
                )
            )
            textBuf.clear()
        }

        fun flushRtfParagraph() {
            flushRtfRun()
            val merged = coalesceRuns(currentRuns)
            if (merged.any { it.text.isNotBlank() }) {
                blocks.add(
                    WordBlock.RichParagraph(
                        runs = merged,
                        format = WordParagraphFormat(align = state.align)
                    )
                )
            }
            currentRuns = mutableListOf()
        }

        val skippableDestinations = setOf(
            "colortbl", "stylesheet", "info", "pict", "object",
            "header", "footer", "headerl", "headerr", "headerf", "footerl", "footerr", "footerf",
            "themedata", "colorschememapping", "latentstyles", "datastore", "xmlnstbl", "panose", "falt"
        )

        var i = 0
        var skipFallbackChars = 0
        while (i < rtf.length) {
            val ch = rtf[i]
            when (ch) {
                '{' -> {
                    flushRtfRun()
                    stack.addLast(state.clone())
                    i++
                }
                '}' -> {
                    if (state.inFontTable) {
                        registerPendingTableFont()
                        currentTableFontId = null
                    } else {
                        flushRtfRun()
                    }
                    if (stack.isNotEmpty()) {
                        state = stack.removeLast()
                    }
                    i++
                }
                '\\' -> {
                    if (i + 1 >= rtf.length) break
                    val next = rtf[i + 1]
                    when {
                        next == '\\' || next == '{' || next == '}' -> {
                            if (state.inFontTable && !state.skipGroup) {
                                fontNameBuf.append(next)
                            } else if (!state.skipGroup) {
                                if (skipFallbackChars > 0) skipFallbackChars-- else textBuf.append(next)
                            }
                            i += 2
                        }
                        next == '~' -> {
                            if (!state.skipGroup && !state.inFontTable) textBuf.append('\u00A0')
                            i += 2
                        }
                        next == '-' || next == '_' -> {
                            if (!state.skipGroup && !state.inFontTable && next == '_') textBuf.append('-')
                            i += 2
                        }
                        next == '*' -> {
                            state.skipGroup = true
                            i += 2
                        }
                        next == '\'' && i + 3 < rtf.length -> {
                            val hex = rtf.substring(i + 2, i + 4).toIntOrNull(16)
                            if (!state.skipGroup && !state.inFontTable && hex != null) {
                                if (skipFallbackChars > 0) {
                                    skipFallbackChars--
                                } else {
                                    textBuf.append(BijoyUnicodeConverter.decodeCp1252Byte(hex))
                                }
                            }
                            i += 4
                        }
                        next.isLetter() -> {
                            var j = i + 1
                            while (j < rtf.length && rtf[j].isLetter()) j++
                            val word = rtf.substring(i + 1, j)
                            var param: Int? = null
                            if (j < rtf.length && (rtf[j] == '-' || rtf[j].isDigit())) {
                                val pStart = j
                                if (rtf[j] == '-') j++
                                while (j < rtf.length && rtf[j].isDigit()) j++
                                param = rtf.substring(pStart, j).toIntOrNull()
                            }
                            if (j < rtf.length && rtf[j] == ' ') j++

                            if (word == "fonttbl") {
                                state.inFontTable = true
                                fontNameBuf.clear()
                                currentTableFontId = null
                            } else if (word in skippableDestinations) {
                                state.skipGroup = true
                            } else if (state.inFontTable && !state.skipGroup) {
                                if (word == "f" && param != null) {
                                    registerPendingTableFont()
                                    currentTableFontId = param
                                }
                            } else if (!state.skipGroup) {
                                when (word) {
                                    "par", "line" -> flushRtfParagraph()
                                    "tab" -> textBuf.append("    ")
                                    "f" -> if (param != null) {
                                        flushRtfRun()
                                        state.fontIndex = param
                                    }
                                    "b" -> {
                                        flushRtfRun()
                                        state.bold = param != 0
                                    }
                                    "i" -> {
                                        flushRtfRun()
                                        state.italic = param != 0
                                    }
                                    "ul" -> {
                                        flushRtfRun()
                                        state.underline = param != 0
                                    }
                                    "ulnone" -> {
                                        flushRtfRun()
                                        state.underline = false
                                    }
                                    "strike" -> {
                                        flushRtfRun()
                                        state.strike = param != 0
                                    }
                                    "fs" -> if (param != null && param > 0) {
                                        flushRtfRun()
                                        state.fontSizeSp = (param / 2f).coerceIn(8f, 44f)
                                    }
                                    "qc" -> state.align = WordTextAlign.CENTER
                                    "qr" -> state.align = WordTextAlign.END
                                    "qj" -> state.align = WordTextAlign.JUSTIFY
                                    "ql" -> state.align = WordTextAlign.START
                                    "pard" -> {
                                        flushRtfRun()
                                        state.align = WordTextAlign.START
                                        state.bold = false
                                        state.italic = false
                                        state.underline = false
                                        state.strike = false
                                    }
                                    "uc" -> if (param != null) state.ucSkip = param.coerceIn(0, 6)
                                    "u" -> if (param != null) {
                                        val code = if (param < 0) param + 65536 else param
                                        textBuf.append(code.toChar())
                                        skipFallbackChars = state.ucSkip
                                    }
                                }
                            }
                            i = j
                        }
                        else -> i += 2
                    }
                }
                '\r', '\n' -> i++
                else -> {
                    if (state.inFontTable && !state.skipGroup) {
                        if (ch == ';') {
                            registerPendingTableFont()
                            currentTableFontId = null
                        } else {
                            fontNameBuf.append(ch)
                        }
                    } else if (!state.skipGroup) {
                        if (skipFallbackChars > 0) skipFallbackChars-- else textBuf.append(ch)
                    }
                    i++
                }
            }
        }
        flushRtfParagraph()

        val note = if (blocks.isEmpty()) "No readable content found in this RTF document." else null
        return ParsedDocument.WordDocument(title = title, blocks = blocks, note = note)
    }
}
