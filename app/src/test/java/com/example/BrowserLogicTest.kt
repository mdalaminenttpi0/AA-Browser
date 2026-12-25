package com.example

import com.example.adblock.AdBlockEngine
import com.example.browser.ResourceCategory
import com.example.browser.SuggestionSource
import com.example.browser.classifyResourceUrl
import com.example.browser.computeOmniboxSuggestions
import com.example.data.local.BookmarkEntity
import com.example.data.local.CustomAdRuleEntity
import com.example.data.local.ExtensionEntity
import com.example.data.local.HistoryEntity
import com.example.data.prefs.AnimationStyle
import com.example.data.prefs.BrowserIconEffect
import com.example.data.prefs.BrowserSettings
import com.example.data.prefs.CornerStyle
import com.example.data.prefs.TextStyleOption
import com.example.data.prefs.ThemeAccent
import com.example.data.prefs.WallpaperStyle
import com.example.data.prefs.clampSurfaceOpacity
import com.example.data.prefs.clampUiTextScale
import com.example.data.prefs.clampWallpaperBlur
import com.example.data.prefs.clampWallpaperDim
import com.example.data.prefs.clampWebTextZoom
import com.example.extensions.ChromeExtensionEngine
import com.example.extensions.ChromeExtensionManager
import com.example.extensions.DnrActionType
import com.example.extensions.DnrRuleSpec
import com.example.extensions.ExtensionRuntimeBus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files

class BrowserLogicTest {

    private val adBlockEngine = AdBlockEngine()

    @Test
    fun adBlock_blocksBuiltInDomainsAndSubdomains() {
        val reason = adBlockEngine.shouldBlock(
            requestUrl = "https://stats.g.doubleclick.net/collect?v=1",
            pageHost = "news.ycombinator.com",
            adBlockEnabled = true,
            allowlistedHosts = emptySet()
        )
        assertNotNull(reason)
    }

    @Test
    fun adBlock_respectsSiteAllowlist() {
        val reason = adBlockEngine.shouldBlock(
            requestUrl = "https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js",
            pageHost = "example.com",
            adBlockEnabled = true,
            allowlistedHosts = setOf("example.com")
        )
        assertNull(reason)
    }

    @Test
    fun adBlock_customWhitelistOverridesCustomBlock() {
        val rules = listOf(
            CustomAdRuleEntity(pattern = "tracker.example.org", isWhitelist = false),
            CustomAdRuleEntity(pattern = "safe.tracker.example.org", isWhitelist = true)
        )
        val blocked = adBlockEngine.shouldBlock(
            requestUrl = "https://tracker.example.org/script.js",
            pageHost = "blog.org",
            adBlockEnabled = true,
            allowlistedHosts = emptySet(),
            customRules = rules
        )
        val allowed = adBlockEngine.shouldBlock(
            requestUrl = "https://safe.tracker.example.org/script.js",
            pageHost = "blog.org",
            adBlockEnabled = true,
            allowlistedHosts = emptySet(),
            customRules = rules
        )
        assertNotNull(blocked)
        assertNull(allowed)
    }

    @Test
    fun adBlock_extensionDnrPatternsBlockMatchingThirdPartyRequests() {
        val reason = adBlockEngine.shouldBlock(
            requestUrl = "https://ads.thirdparty.net/banner.js",
            pageHost = "example.com",
            adBlockEnabled = false,
            allowlistedHosts = emptySet(),
            extraBlockedPatterns = listOf("ads.thirdparty.net")
        )
        assertNotNull(reason)
        assertTrue(reason!!.contains("Extension filter"))
    }

    @Test
    fun adBlock_allowsFirstPartyNormalPathsButBlocksAdPaths() {
        val normal = adBlockEngine.shouldBlock(
            requestUrl = "https://example.com/articles/hello",
            pageHost = "example.com",
            adBlockEnabled = true,
            allowlistedHosts = emptySet()
        )
        val adPath = adBlockEngine.shouldBlock(
            requestUrl = "https://example.com/pagead/banner.js",
            pageHost = "example.com",
            adBlockEnabled = true,
            allowlistedHosts = emptySet()
        )
        assertNull(normal)
        assertNotNull(adPath)
    }

    @Test
    fun extensionPatternMatching_handlesAllUrlsSubdomainsAndRootUrlsWithoutTrailingSlash() {
        assertTrue(ChromeExtensionEngine.matchChromePattern("https://example.com", "<all_urls>"))
        assertTrue(ChromeExtensionEngine.matchChromePattern("https://example.com", "https://example.com/*"))
        assertTrue(ChromeExtensionEngine.matchChromePattern("https://m.youtube.com/watch?v=123", "https://*.youtube.com/*"))
        assertTrue(ChromeExtensionEngine.matchChromePattern("https://youtube.com/", "https://*.youtube.com/*"))
        assertFalse(ChromeExtensionEngine.matchChromePattern("aa://home", "<all_urls>"))
        assertFalse(ChromeExtensionEngine.matchChromePattern("https://evil.com/page", "https://*.youtube.com/*"))
    }

    @Test
    fun extensionExtractId_handlesStoreUrlsAndRawIds() {
        val url = "https://chromewebstore.google.com/detail/dark-reader/eimadpbcbfnmbkopoojfekhnkhdbieeh"
        assertEquals("eimadpbcbfnmbkopoojfekhnkhdbieeh", ChromeExtensionManager.extractChromeExtensionId(url))
        assertEquals(
            "ddkjiahejlhfcafbddmgiahcphecmpfh",
            ChromeExtensionManager.extractChromeExtensionId("https://chromewebstore.google.com/detail/ublock-origin-lite/ddkjiahejlhfcafbddmgiahcphecmpfh?hl=en")
        )
        assertEquals("eimadpbcbfnmbkopoojfekhnkhdbieeh", ChromeExtensionManager.extractChromeExtensionId("EIMADPBCBFNMBKOPOOJFEKHNKHDBIEEH"))
        assertNull(ChromeExtensionManager.extractChromeExtensionId("https://example.com/not-an-extension"))
        assertTrue(ChromeExtensionManager.isChromeWebStoreUrl(url))
        assertFalse(ChromeExtensionManager.isChromeWebStoreUrl("https://github.com"))

        val candidates = ChromeExtensionManager.buildChromeWebStoreCandidateUrls("eimadpbcbfnmbkopoojfekhnkhdbieeh")
        assertTrue(candidates.size >= 3)
        assertTrue(candidates.all { it.startsWith("https://clients2.google.com/service/update2/crx") })
        assertTrue(candidates.none { it.contains("prodversion=158.") })

        val xml = """<gupdate><app appid="eimadpbcbfnmbkopoojfekhnkhdbieeh"><updatecheck codebase="https://clients2.googleusercontent.com/crx/blobs/abc123&amp;v=1" status="ok"/></app></gupdate>"""
        assertEquals(
            "https://clients2.googleusercontent.com/crx/blobs/abc123&v=1",
            ChromeExtensionManager.extractCodebaseFromUpdateXml(xml)
        )
    }

    @Test
    fun extensionCrxOffsetDetection_handlesRawZipCrx2AndCrx3() {
        val tempDir = Files.createTempDirectory("aa_ext_test").toFile()
        try {
            val zipFile = File(tempDir, "raw.zip")
            zipFile.writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00, 0x00))
            assertEquals(0L, ChromeExtensionManager.detectZipOffset(zipFile))

            val crx3 = File(tempDir, "ext.crx")
            val headerSize = 16
            val buf3 = ByteBuffer.allocate(12 + headerSize + 4).order(ByteOrder.LITTLE_ENDIAN)
            buf3.put("Cr24".toByteArray())
            buf3.putInt(3)
            buf3.putInt(headerSize)
            buf3.position(12 + headerSize)
            buf3.put(byteArrayOf(0x50, 0x4B, 0x03, 0x04))
            crx3.writeBytes(buf3.array())
            assertEquals((12 + headerSize).toLong(), ChromeExtensionManager.detectZipOffset(crx3))

            val crx2 = File(tempDir, "ext2.crx")
            val pubLen = 8
            val sigLen = 4
            val buf2 = ByteBuffer.allocate(16 + pubLen + sigLen + 4).order(ByteOrder.LITTLE_ENDIAN)
            buf2.put("Cr24".toByteArray())
            buf2.putInt(2)
            buf2.putInt(pubLen)
            buf2.putInt(sigLen)
            buf2.position(16 + pubLen + sigLen)
            buf2.put(byteArrayOf(0x50, 0x4B, 0x03, 0x04))
            crx2.writeBytes(buf2.array())
            assertEquals((16 + pubLen + sigLen).toLong(), ChromeExtensionManager.detectZipOffset(crx2))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun extensionSafeFileAndLocalization_preventTraversalAndResolveMessages() {
        val tempDir = Files.createTempDirectory("aa_safe_file").toFile()
        try {
            val inner = File(tempDir, "popup.html").apply { writeText("<html/>") }
            assertNotNull(ChromeExtensionEngine.resolveSafeFile(tempDir, "./popup.html"))
            assertEquals(inner.canonicalPath, ChromeExtensionEngine.resolveSafeFile(tempDir, "/popup.html")?.canonicalPath)
            assertNull(ChromeExtensionEngine.resolveSafeFile(tempDir, "../secret.txt"))

            val resolved = ChromeExtensionManager.resolveMessage(
                "__MSG_appName__ - __MSG_unknown__",
                mapOf("appname" to "Dark Reader")
            )
            assertEquals("Dark Reader - __MSG_unknown__", resolved)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun resourceClassification_detectsMediaImagesScriptsAndStyles() {
        assertEquals(ResourceCategory.MEDIA, classifyResourceUrl("https://cdn.example.com/video.mp4?token=123"))
        assertEquals(ResourceCategory.MEDIA, classifyResourceUrl("https://cdn.example.com/stream.m3u8"))
        assertEquals(ResourceCategory.IMAGE, classifyResourceUrl("https://cdn.example.com/photo.webp"))
        assertEquals(ResourceCategory.SCRIPT, classifyResourceUrl("https://cdn.example.com/app.mjs"))
        assertEquals(ResourceCategory.STYLE, classifyResourceUrl("https://cdn.example.com/theme.css"))
        assertEquals(ResourceCategory.DOCUMENT, classifyResourceUrl("https://cdn.example.com/archive.zip"))
    }

    @Test
    fun themeSettings_clampBoundsAndProvideSensibleDefaults() {
        val defaults = BrowserSettings()
        assertEquals(ThemeAccent.COBALT, defaults.themeAccent)
        assertEquals(WallpaperStyle.DEFAULT_HERO, defaults.wallpaperStyle)
        assertEquals(AnimationStyle.SPRING, defaults.animationStyle)
        assertEquals(TextStyleOption.MODERN_SANS, defaults.textStyleOption)
        assertEquals(CornerStyle.BALANCED, defaults.cornerStyle)
        assertEquals(1.0f, defaults.uiTextScale, 0.001f)
        assertEquals(100, defaults.webTextZoom)
        assertFalse(defaults.bottomAddressBar)
        assertTrue(defaults.singleLineToolbar)
        assertTrue(defaults.showNavBack)
        assertTrue(defaults.showNavForward)
        assertFalse(defaults.showNavHome)
        assertTrue(defaults.showNavDownload)
        assertFalse(defaults.desktopModeDefault)
        assertFalse(com.example.browser.BrowserTab().isDesktopMode)
        assertEquals(BrowserIconEffect.NORMAL, defaults.iconEffect)
        assertTrue(
            BrowserIconEffect.entries.containsAll(
                listOf(
                    BrowserIconEffect.NORMAL,
                    BrowserIconEffect.FIRE,
                    BrowserIconEffect.RAIN,
                    BrowserIconEffect.SNOW,
                    BrowserIconEffect.LIGHTNING,
                    BrowserIconEffect.SPARKLE
                )
            )
        )

        assertEquals(0.85f, clampUiTextScale(0.2f), 0.001f)
        assertEquals(1.35f, clampUiTextScale(2.5f), 0.001f)
        assertEquals(75, clampWebTextZoom(20))
        assertEquals(175, clampWebTextZoom(300))
        assertEquals(0.0f, clampWallpaperDim(-0.4f), 0.001f)
        assertEquals(0.75f, clampWallpaperDim(0.95f), 0.001f)
        assertEquals(0f, clampWallpaperBlur(-5f), 0.001f)
        assertEquals(24f, clampWallpaperBlur(64f), 0.001f)
        assertEquals(0.70f, clampSurfaceOpacity(0.1f), 0.001f)
        assertEquals(1.0f, clampSurfaceOpacity(1.4f), 0.001f)
    }

    @Test
    fun omniboxSuggestions_prioritizesBookmarksAndDeduplicatesUrls() {
        val bookmarks = listOf(
            BookmarkEntity(id = 1, title = "Kotlin Docs", url = "https://kotlinlang.org"),
            BookmarkEntity(id = 2, title = "GitHub", url = "https://github.com")
        )
        val history = listOf(
            HistoryEntity(id = 1, title = "Kotlin Language", url = "https://kotlinlang.org"),
            HistoryEntity(id = 2, title = "Kotlin Multiplatform", url = "https://kotlin.jetbrains.org")
        )
        val matches = computeOmniboxSuggestions("kotlin", bookmarks, history)
        assertEquals(2, matches.size)
        assertEquals(SuggestionSource.BOOKMARK, matches[0].source)
        assertEquals("https://kotlinlang.org", matches[0].url)
        assertEquals(SuggestionSource.HISTORY, matches[1].source)
        assertEquals("https://kotlin.jetbrains.org", matches[1].url)
    }

    @Test
    fun speedDial_defaultsAndHelpers_resolveCleanly() {
        assertTrue(com.example.browser.DEFAULT_SPEED_DIAL_FOLDERS.isNotEmpty())
        assertTrue(com.example.browser.DEFAULT_SPEED_DIALS.isNotEmpty())
        val custom = com.example.data.local.ShortcutEntity(
            id = 10L,
            title = "Example Site",
            url = "https://example.org",
            colorArgb = 0xFF4285F4
        )
        assertEquals("E", com.example.ui.components.resolveDialMonogram(custom.title, custom.url))
        assertEquals(
            androidx.compose.ui.graphics.Color(0xFF4285F4),
            com.example.ui.components.resolveDialColor(custom)
        )
        assertNull(com.example.ui.components.resolveDialGlyph("https://example.org"))
        assertNotNull(com.example.ui.components.resolveDialGlyph("https://www.youtube.com/watch?v=123"))
        assertTrue(com.example.browser.DEFAULT_SPEED_DIALS.none { it.url.contains("://m.") || it.url.contains(".m.") })
    }

    @Test
    fun desktopMode_rewritesMobileSubdomainsToDesktopOnlyWhenEnabled() {
        assertEquals(
            "https://www.youtube.com/watch?v=abc",
            com.example.browser.rewriteUrlForDesktopMode("https://m.youtube.com/watch?v=abc", desktopMode = true)
        )
        assertEquals(
            "https://en.wikipedia.org/wiki/Android",
            com.example.browser.rewriteUrlForDesktopMode("https://en.m.wikipedia.org/wiki/Android", desktopMode = true)
        )
        assertEquals(
            "https://www.facebook.com/login",
            com.example.browser.rewriteUrlForDesktopMode("https://m.facebook.com/login", desktopMode = true)
        )
        assertEquals(
            "https://x.com/home",
            com.example.browser.rewriteUrlForDesktopMode("https://mobile.x.com/home", desktopMode = true)
        )
        assertEquals(
            "https://m.youtube.com/watch?v=abc",
            com.example.browser.rewriteUrlForDesktopMode("https://m.youtube.com/watch?v=abc", desktopMode = false)
        )
        assertEquals(
            "https://mail.google.com/mail/u/0/",
            com.example.browser.rewriteUrlForDesktopMode("https://mail.google.com/mail/mu/mp/123/#tl/priority", desktopMode = true)
        )
        assertEquals(
            "https://mail.google.com/mail/mu/mp/123/",
            com.example.browser.rewriteUrlForDesktopMode("https://mail.google.com/mail/mu/mp/123/", desktopMode = false)
        )
    }

    @Test
    fun downloadHelper_sanitizesNamesResolvesCollisionsAndParsesContentRange() {
        assertEquals("report_v1_.pdf", com.example.browser.BrowserDownloadHelper.sanitizeFileName("../path/report:v1?.pdf"))
        assertEquals("fallback.bin", com.example.browser.BrowserDownloadHelper.sanitizeFileName("...", fallback = "fallback.bin"))

        val tempDir = Files.createTempDirectory("aa_dl_test").toFile()
        try {
            File(tempDir, "archive.zip").writeText("one")
            val next = com.example.browser.BrowserDownloadHelper.uniqueFileForName(tempDir, "archive.zip")
            assertEquals("archive (1).zip", next.name)
        } finally {
            tempDir.deleteRecursively()
        }

        assertEquals(2048L, com.example.browser.BrowserDownloadHelper.parseTotalFromContentRange("bytes 512-2047/2048"))
        assertEquals(512L, com.example.browser.BrowserDownloadHelper.parseStartFromContentRange("bytes 512-2047/2048"))
        assertNull(com.example.browser.BrowserDownloadHelper.parseStartFromContentRange("bytes */2048"))
        assertNull(com.example.browser.BrowserDownloadHelper.parseTotalFromContentRange("bytes 0-511/*"))
        assertNull(com.example.browser.BrowserDownloadHelper.parseTotalFromContentRange(null))
    }

    @Test
    fun documentParser_detectsKindsParsesCsvAndColumnRefs() {
        assertEquals(
            com.example.browser.DocumentKind.PDF,
            com.example.browser.DocumentParser.detectDocumentKind("notes.pdf", null)
        )
        assertEquals(
            com.example.browser.DocumentKind.WORD,
            com.example.browser.DocumentParser.detectDocumentKind("resume.docx", null)
        )
        assertEquals(
            com.example.browser.DocumentKind.EXCEL,
            com.example.browser.DocumentParser.detectDocumentKind("budget.xlsx", null)
        )
        assertEquals(
            com.example.browser.DocumentKind.POWERPOINT,
            com.example.browser.DocumentParser.detectDocumentKind("slides.pptx", null)
        )
        assertEquals(0, com.example.browser.DocumentParser.columnRefToIndex("A1"))
        assertEquals(2, com.example.browser.DocumentParser.columnRefToIndex("C14"))
        assertEquals(26, com.example.browser.DocumentParser.columnRefToIndex("AA2"))

        val csvRows = com.example.browser.DocumentParser.parseCsvText(
            "Name,Role,Score\n\"Alice, B.\",Lead,98\nBob,Dev,92"
        )
        assertEquals(3, csvRows.size)
        assertEquals(listOf("Alice, B.", "Lead", "98"), csvRows[1])
    }

    @Test
    fun tabStrip_computeVisibleTabStrip_boundsOverflowAndKeepsActiveTabVisible() {
        val tabs = (1..15).map { idx ->
            com.example.browser.BrowserTab(id = "t$idx", url = "https://site$idx.example", title = "Site $idx")
        }
        val fitAll = com.example.browser.computeVisibleTabStrip(tabs.take(6), activeTabId = "t3", maxVisibleTabs = 10)
        assertEquals(6, fitAll.visibleTabs.size)
        assertEquals(0, fitAll.overflowCount)

        val clampedStart = com.example.browser.computeVisibleTabStrip(tabs, activeTabId = "t1", maxVisibleTabs = 8)
        assertEquals(8, clampedStart.visibleTabs.size)
        assertEquals(7, clampedStart.overflowCount)
        assertTrue(clampedStart.visibleTabs.any { it.id == "t1" })

        val centeredMid = com.example.browser.computeVisibleTabStrip(tabs, activeTabId = "t9", maxVisibleTabs = 8)
        assertEquals(8, centeredMid.visibleTabs.size)
        assertEquals(7, centeredMid.overflowCount)
        assertTrue(centeredMid.visibleTabs.any { it.id == "t9" })

        val clampedEnd = com.example.browser.computeVisibleTabStrip(tabs, activeTabId = "t15", maxVisibleTabs = 8)
        assertEquals(8, clampedEnd.visibleTabs.size)
        assertEquals(7, clampedEnd.overflowCount)
        assertTrue(clampedEnd.visibleTabs.any { it.id == "t15" })
    }

    @Test
    fun transparentIntro_computeAdaptiveVideoNdcScale_adaptsAcrossAspectRatios() {
        val portraitFill = com.example.ui.components.computeAdaptiveVideoNdcScale(
            viewWidth = 1080,
            viewHeight = 2000,
            videoWidth = 1080,
            videoHeight = 1920
        )
        assertEquals(1.0416666f, portraitFill.scaleX, 0.001f)
        assertEquals(1.0f, portraitFill.scaleY, 0.001f)

        val tallPhoneFullScreen = com.example.ui.components.computeAdaptiveVideoNdcScale(
            viewWidth = 1080,
            viewHeight = 2400,
            videoWidth = 1080,
            videoHeight = 1920
        )
        assertEquals(1.25f, tallPhoneFullScreen.scaleX, 0.001f)
        assertEquals(1.0f, tallPhoneFullScreen.scaleY, 0.001f)

        val landscapeFit = com.example.ui.components.computeAdaptiveVideoNdcScale(
            viewWidth = 2400,
            viewHeight = 1080,
            videoWidth = 1080,
            videoHeight = 1920
        )
        assertEquals(0.253125f, landscapeFit.scaleX, 0.001f)
        assertEquals(1.0f, landscapeFit.scaleY, 0.001f)
    }

    @Test
    fun transparentIntro_keyOutIntroRgbPixel_removesDarkBackgroundAndPreservesForeground() {
        val bgPixel = com.example.ui.components.keyOutIntroRgbPixel(12, 10, 14)
        assertEquals(0, bgPixel ushr 24)

        val fgPixel = com.example.ui.components.keyOutIntroRgbPixel(245, 200, 150)
        assertEquals(255, fgPixel ushr 24)
        assertEquals(245, (fgPixel ushr 16) and 0xFF)
    }

    @Test
    fun transparentIntro_yuvToOpaqueArgbPixel_preservesOpaqueDarkAndBrightPixels() {
        val darkPixel = com.example.ui.components.yuvToOpaqueArgbPixel(16, 128, 128)
        assertEquals(255, darkPixel ushr 24)
        assertEquals(0, (darkPixel ushr 16) and 0xFF)
        assertEquals(0, (darkPixel ushr 8) and 0xFF)
        assertEquals(0, darkPixel and 0xFF)

        val warmPixel = com.example.ui.components.yuvToOpaqueArgbPixel(200, 110, 145)
        assertEquals(255, warmPixel ushr 24)
        val r = (warmPixel ushr 16) and 0xFF
        val g = (warmPixel ushr 8) and 0xFF
        val b = warmPixel and 0xFF
        assertTrue(r > g && g > b)
    }

    @Test
    fun docxRichParser_preservesRunsAlignmentNumberingAndTables() {
        val stylesXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:style w:type="paragraph" w:styleId="Title">
                <w:name w:val="Title"/>
                <w:pPr><w:jc w:val="center"/></w:pPr>
                <w:rPr><w:b/><w:sz w:val="40"/><w:color w:val="1D4ED8"/></w:rPr>
              </w:style>
            </w:styles>
        """.trimIndent().toByteArray()

        val numberingXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <w:numbering xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:abstractNum w:abstractNumId="10">
                <w:lvl w:ilvl="0">
                  <w:start w:val="1"/>
                  <w:numFmt w:val="decimal"/>
                  <w:lvlText w:val="%1."/>
                </w:lvl>
              </w:abstractNum>
              <w:num w:numId="5">
                <w:abstractNumId w:val="10"/>
              </w:num>
            </w:numbering>
        """.trimIndent().toByteArray()

        val docXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                <w:p>
                  <w:pPr><w:pStyle w:val="Title"/></w:pPr>
                  <w:r><w:t>Project Proposal</w:t></w:r>
                </w:p>
                <w:p>
                  <w:pPr><w:jc w:val="both"/></w:pPr>
                  <w:r><w:t>Normal </w:t></w:r>
                  <w:r><w:rPr><w:b/><w:color w:val="DC2626"/></w:rPr><w:t>BoldRed</w:t></w:r>
                  <w:r><w:rPr><w:i/><w:u w:val="single"/></w:rPr><w:t> ItalicUnder</w:t></w:r>
                </w:p>
                <w:p>
                  <w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="5"/></w:numPr></w:pPr>
                  <w:r><w:t>First item</w:t></w:r>
                </w:p>
                <w:p>
                  <w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="5"/></w:numPr></w:pPr>
                  <w:r><w:t>Second item</w:t></w:r>
                </w:p>
                <w:tbl>
                  <w:tblGrid>
                    <w:gridCol w:w="2000"/>
                    <w:gridCol w:w="6000"/>
                  </w:tblGrid>
                  <w:tr>
                    <w:trPr><w:tblHeader/></w:trPr>
                    <w:tc>
                      <w:tcPr><w:gridSpan w:val="2"/><w:shd w:fill="E2E8F0"/></w:tcPr>
                      <w:p><w:r><w:t>Summary</w:t></w:r></w:p>
                    </w:tc>
                  </w:tr>
                  <w:tr>
                    <w:tc><w:p><w:r><w:t>Key</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:pPr><w:jc w:val="right"/></w:pPr><w:r><w:b/><w:t>Value</w:t></w:r></w:p></w:tc>
                  </w:tr>
                </w:tbl>
              </w:body>
            </w:document>
        """.trimIndent().toByteArray()

        val baos = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(baos).use { zos ->
            listOf(
                "word/styles.xml" to stylesXml,
                "word/numbering.xml" to numberingXml,
                "word/document.xml" to docXml
            ).forEach { (name, data) ->
                zos.putNextEntry(java.util.zip.ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }

        val doc = com.example.browser.DocumentParser.parseDocxStream(
            "proposal.docx",
            java.io.ByteArrayInputStream(baos.toByteArray())
        )
        assertEquals(5, doc.blocks.size)

        val titleBlock = doc.blocks[0] as com.example.browser.WordBlock.RichParagraph
        assertEquals(1, titleBlock.headingLevel)
        assertEquals(com.example.browser.WordTextAlign.CENTER, titleBlock.format.align)
        assertTrue(titleBlock.runs.single().isBold)
        assertEquals(20f, titleBlock.runs.single().fontSizeSp!!, 0.01f)
        assertEquals(0xFF1D4ED8L, titleBlock.runs.single().colorArgb)

        val mixedPara = doc.blocks[1] as com.example.browser.WordBlock.RichParagraph
        assertEquals(com.example.browser.WordTextAlign.JUSTIFY, mixedPara.format.align)
        assertEquals(3, mixedPara.runs.size)
        assertFalse(mixedPara.runs[0].isBold)
        assertTrue(mixedPara.runs[1].isBold)
        assertEquals(0xFFDC2626L, mixedPara.runs[1].colorArgb)
        assertTrue(mixedPara.runs[2].isItalic)
        assertTrue(mixedPara.runs[2].isUnderline)

        val item1 = doc.blocks[2] as com.example.browser.WordBlock.RichParagraph
        val item2 = doc.blocks[3] as com.example.browser.WordBlock.RichParagraph
        assertEquals("1.", item1.listMarker)
        assertEquals("2.", item2.listMarker)

        val table = doc.blocks[4] as com.example.browser.WordBlock.Table
        assertEquals(2, table.columnWidths.size)
        assertEquals(0.25f, table.columnWidths[0], 0.01f)
        assertEquals(0.75f, table.columnWidths[1], 0.01f)
        assertTrue(table.rows[0].isHeader)
        assertEquals(2, table.rows[0].cells[0].colSpan)
        assertEquals(0xFFE2E8F0L, table.rows[0].cells[0].shadingArgb)
        assertEquals(
            com.example.browser.WordTextAlign.END,
            table.rows[1].cells[1].paragraphs.single().format.align
        )
    }

    @Test
    fun rtfParser_preservesFormattingAndUnicode() {
        val rtf = """{\rtf1\ansi\uc1 \qc\b Title \b0\i\u2476?a\par}""".toByteArray()
        val parsed = com.example.browser.DocxRichParser.parseRtfDocument("note.rtf", rtf)
        val para = parsed.blocks.single() as com.example.browser.WordBlock.RichParagraph
        assertEquals(com.example.browser.WordTextAlign.CENTER, para.format.align)
        assertEquals(2, para.runs.size)
        assertTrue(para.runs[0].isBold)
        assertEquals("Title ", para.runs[0].text)
        assertTrue(para.runs[1].isItalic)
        assertEquals("\u09ACa", para.runs[1].text)
    }

    @Test
    fun appIconManager_mapsAllEffectsToUniqueAliasesAndMipmaps() {
        val aliases = BrowserIconEffect.entries.map { com.example.browser.AppIconManager.aliasClassNameFor(it) }
        val mipmaps = BrowserIconEffect.entries.map { com.example.browser.AppIconManager.mipmapResFor(it) }
        assertEquals(BrowserIconEffect.entries.size, aliases.distinct().size)
        assertEquals(BrowserIconEffect.entries.size, mipmaps.distinct().size)
        assertEquals("com.example.AppIconNormal", com.example.browser.AppIconManager.aliasClassNameFor(BrowserIconEffect.NORMAL))
        assertEquals("com.example.AppIconFire", com.example.browser.AppIconManager.aliasClassNameFor(BrowserIconEffect.FIRE))
        assertEquals("com.example.AppIconRain", com.example.browser.AppIconManager.aliasClassNameFor(BrowserIconEffect.RAIN))
    }

    @Test
    fun htmlPreviewUtils_detectsHtmlNormalizesFragmentsAndSanitizesBaseUrl() {
        assertTrue(com.example.browser.HtmlPreviewUtils.isHtmlDocument("index.html", null))
        assertTrue(com.example.browser.HtmlPreviewUtils.isHtmlDocument("page.HTM?download=1", null))
        assertTrue(com.example.browser.HtmlPreviewUtils.isHtmlDocument("doc.bin", "text/html; charset=utf-8"))
        assertTrue(com.example.browser.HtmlPreviewUtils.isHtmlDocument(null, "application/xhtml+xml"))
        assertFalse(com.example.browser.HtmlPreviewUtils.isHtmlDocument("notes.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))

        val fragment = "<h1>Bangla টেস্ট</h1>"
        val wrapped = com.example.browser.HtmlPreviewUtils.normalizeForPreview(fragment)
        assertTrue(wrapped.contains("<!DOCTYPE html>"))
        assertTrue(wrapped.contains("charset=\"UTF-8\""))
        assertTrue(wrapped.contains(fragment))

        val fullDoc = "<!DOCTYPE html><html><body><p>Ready</p></body></html>"
        assertEquals(fullDoc, com.example.browser.HtmlPreviewUtils.normalizeForPreview(fullDoc))

        assertEquals(
            "https://example.com/page",
            com.example.browser.HtmlPreviewUtils.sanitizePreviewBaseUrl("https://example.com/page")
        )
        assertEquals(
            com.example.browser.HtmlPreviewUtils.DEFAULT_BASE_URL,
            com.example.browser.HtmlPreviewUtils.sanitizePreviewBaseUrl("file:///etc/passwd")
        )
    }

    @Test
    fun normalizeCapturedResourceUrl_stripsVolatileYoutubeSegmentParamsOnly() {
        val rawSegment = "https://rr3---sn-ab5l6nzy.googlevideo.com/videoplayback?expire=176000&itag=140&range=0-131071&rn=5&rbuf=1200&ump=1&srfvp=1&alr=yes&mime=audio%2Fmp4"
        val normalized = com.example.browser.normalizeCapturedResourceUrl(rawSegment)
        assertFalse(normalized.contains("range="))
        assertFalse(normalized.contains("rn="))
        assertFalse(normalized.contains("rbuf="))
        assertFalse(normalized.contains("ump="))
        assertFalse(normalized.contains("srfvp="))
        assertFalse(normalized.contains("alr="))
        assertTrue(normalized.contains("expire=176000"))
        assertTrue(normalized.contains("itag=140"))

        val nonStream = "https://example.com/watch?range=1-5&rn=2"
        assertEquals(nonStream, com.example.browser.normalizeCapturedResourceUrl(nonStream))
    }

    @Test
    fun adBlockEngine_exemptsGooglevideoStreamsAndSetsCorsHeadersOnBlockedResponses() {
        val engine = AdBlockEngine()
        assertNull(
            engine.shouldBlock(
                requestUrl = "https://rr2---sn-4g5ednsy.googlevideo.com/videoplayback?itag=248&adservice=0",
                pageHost = "www.youtube.com",
                adBlockEnabled = true,
                allowlistedHosts = emptySet()
            )
        )

        val jsonSpec = engine.buildEmptyResponseSpec(
            requestUrl = "https://www.youtube.com/pagead/interaction/?v=1",
            originHeader = "https://www.youtube.com"
        )
        assertEquals("application/json", jsonSpec.mimeType)
        assertEquals("{}", String(jsonSpec.bytes))
        assertEquals("https://www.youtube.com", jsonSpec.headers["Access-Control-Allow-Origin"])
        assertEquals("true", jsonSpec.headers["Access-Control-Allow-Credentials"])

        val jsSpec = engine.buildEmptyResponseSpec("https://doubleclick.net/instream/ad_status.js")
        assertEquals("application/javascript", jsSpec.mimeType)
        assertEquals("*", jsSpec.headers["Access-Control-Allow-Origin"])
    }

    @Test
    fun userAgentsAndCloudflareCompat_stripWebViewMarkersAndExemptChallenges() {
        val defaultWebViewUa =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/AP1A.240305.019; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/133.0.6943.50 Mobile Safari/537.36"
        val uas = com.example.browser.buildBrowserUserAgents(defaultWebViewUa)
        assertEquals("133.0.6943.50", uas.chromeVersion)
        assertEquals("133", uas.chromeMajorVersion)
        assertEquals(
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.6943.50 Safari/537.36",
            uas.desktopUserAgent
        )
        assertFalse(uas.mobileUserAgent.contains("; wv"))
        assertFalse(uas.mobileUserAgent.contains("Version/4.0"))
        assertTrue(uas.mobileUserAgent.contains("Chrome/133.0.6943.50"))

        val futureWebViewUa =
            "Mozilla/5.0 (Linux; Android 16; Pixel 10; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/160.0.7500.12 Mobile Safari/537.36"
        val futureUas = com.example.browser.buildBrowserUserAgents(futureWebViewUa)
        assertEquals("160.0.7500.12", futureUas.chromeVersion)
        assertEquals("160", futureUas.chromeMajorVersion)

        assertTrue(com.example.browser.isCloudflareVerificationUrl("https://challenges.cloudflare.com/turnstile/v0/api.js"))
        assertTrue(com.example.browser.isCloudflareVerificationUrl("https://example.org/cdn-cgi/challenge-platform/h/b/orchestrate/chl_page/v1"))
        assertTrue(com.example.browser.isCloudflareVerificationUrl("https://example.org/cdn-cgi/l/chk_captcha"))
        assertTrue(com.example.browser.isCloudflareVerificationUrl("https://mlwbd.study/?__cf_chl_rt_tk=abc123"))
        assertFalse(com.example.browser.isCloudflareVerificationUrl("https://trickbd.com/cdn-cgi/scripts/5c5dd728/cloudflare-static/email-decode.min.js"))
        assertFalse(com.example.browser.isCloudflareVerificationUrl("https://example.org/cdn-cgi/rum"))
        assertFalse(com.example.browser.isCloudflareVerificationUrl("https://example.org/article"))

        val engine = AdBlockEngine()
        assertNull(
            engine.shouldBlock(
                requestUrl = "https://challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/scripts/jsd/main.js",
                pageHost = "example.org",
                adBlockEnabled = true,
                allowlistedHosts = emptySet(),
                extraBlockedPatterns = listOf("cloudflare")
            )
        )
        assertNull(
            engine.shouldBlock(
                requestUrl = "https://example.org/cdn-cgi/challenge-platform/pixel.gif",
                pageHost = "example.org",
                adBlockEnabled = true,
                allowlistedHosts = emptySet()
            )
        )
    }

    @Test
    fun documentSearchHelper_findsMatchesAcrossWordExcelAndPowerPoint() {
        val helper = com.example.browser.DocumentSearchHelper
        assertEquals("A", helper.indexToExcelColName(0))
        assertEquals("Z", helper.indexToExcelColName(25))
        assertEquals("AA", helper.indexToExcelColName(26))

        val wordBlocks = listOf(
            com.example.browser.WordBlock.RichParagraph(
                runs = listOf(com.example.browser.WordRun("Quarterly Budget Report and Budget Summary"))
            ),
            com.example.browser.WordBlock.Table(
                rows = listOf(
                    com.example.browser.WordTableRow(
                        cells = listOf(
                            com.example.browser.WordTableCell(
                                paragraphs = listOf(
                                    com.example.browser.WordBlock.RichParagraph(
                                        runs = listOf(com.example.browser.WordRun("Annual Budget"))
                                    )
                                )
                            )
                        )
                    )
                )
            )
        )
        val wordHits = helper.findWordMatches(wordBlocks, "budget")
        assertEquals(2, wordHits.size)
        assertEquals(0, wordHits[0].blockIndex)
        assertEquals(2, wordHits[0].matchCount)
        assertEquals(1, wordHits[1].blockIndex)
        assertEquals(1, wordHits[1].matchCount)

        val sheets = listOf(
            com.example.browser.ExcelSheet(
                name = "Q1",
                rows = listOf(listOf("Item", "Amount"), listOf("Server", "1200"))
            ),
            com.example.browser.ExcelSheet(
                name = "Q2",
                rows = listOf(listOf("Category", "Server Backup", "Cost"))
            )
        )
        val excelHits = helper.findExcelMatches(sheets, "server")
        assertEquals(2, excelHits.size)
        assertEquals("A2", excelHits[0].cellRef)
        assertEquals(0, excelHits[0].sheetIndex)
        assertEquals("B1", excelHits[1].cellRef)
        assertEquals(1, excelHits[1].sheetIndex)

        val slides = listOf(
            com.example.browser.PptSlide(number = 1, title = "Intro", bullets = listOf("Overview")),
            com.example.browser.PptSlide(
                number = 2,
                title = "Revenue Growth",
                bullets = listOf("Revenue up 20%"),
                notes = "Highlight revenue target"
            )
        )
        val pptHits = helper.findPowerPointMatches(slides, "revenue")
        assertEquals(1, pptHits.size)
        assertEquals(1, pptHits[0].slideIndex)
        assertEquals(2, pptHits[0].slideNumber)
        assertEquals(3, pptHits[0].matchCount)
    }

    @Test
    fun hiddenLinkGuard_allowsVisibleMatchingLinksAndBlocksHiddenHijacks() {
        val guard = com.example.browser.HiddenLinkGuard
        val now = 1_000_000L

        // 1. Matching visible <a href> click should navigate without prompt
        val visibleTap = com.example.browser.TapTargetSnapshot(
            mainUrl = "https://www.example.com/movies/123/",
            isTrap = false,
            capturedAtMs = now - 150L
        )
        val allowVisible = guard.evaluateHiddenNavigation(
            targetUrl = "https://example.com/movies/123",
            currentPageUrl = "https://example.com/",
            isForMainFrame = true,
            isRedirect = false,
            hasGesture = true,
            isBypassedDirectLoad = false,
            tapSnapshot = visibleTap,
            nowMs = now
        )
        assertFalse(allowVisible.intercept)

        // 2. Link hijack: user tapped mainUrl, but a different hiddenUrl tries to navigate
        val hijackedLink = guard.evaluateHiddenNavigation(
            targetUrl = "https://promo-tracker.biz/popunder?id=9",
            currentPageUrl = "https://example.com/",
            isForMainFrame = true,
            isRedirect = false,
            hasGesture = true,
            isBypassedDirectLoad = false,
            tapSnapshot = visibleTap,
            nowMs = now
        )
        assertTrue(hijackedLink.intercept)
        assertEquals("https://promo-tracker.biz/popunder?id=9", hijackedLink.hiddenUrl)
        assertEquals("https://www.example.com/movies/123/", hijackedLink.mainUrl)

        // 3. Invisible / fullscreen overlay trap click should intercept with null mainUrl
        val trapTap = com.example.browser.TapTargetSnapshot(
            mainUrl = null,
            isTrap = true,
            capturedAtMs = now - 80L
        )
        val trapResult = guard.evaluateHiddenNavigation(
            targetUrl = "https://ad-redirect.net/offer",
            currentPageUrl = "https://example.com/watch",
            isForMainFrame = true,
            isRedirect = false,
            hasGesture = true,
            isBypassedDirectLoad = false,
            tapSnapshot = trapTap,
            nowMs = now
        )
        assertTrue(trapResult.intercept)
        assertNull(trapResult.mainUrl)

        // 4. Tapping empty page / non-link area triggering external domain should intercept,
        // while same-site route navigation remains allowed
        val nonLinkTap = com.example.browser.TapTargetSnapshot(
            mainUrl = null,
            isTrap = false,
            capturedAtMs = now - 120L
        )
        val externalFromPageTap = guard.evaluateHiddenNavigation(
            targetUrl = "https://unrelated-ads.org/click",
            currentPageUrl = "https://sub.example.co.uk/home",
            isForMainFrame = true,
            isRedirect = false,
            hasGesture = true,
            isBypassedDirectLoad = false,
            tapSnapshot = nonLinkTap,
            nowMs = now
        )
        assertTrue(externalFromPageTap.intercept)
        assertNull(externalFromPageTap.mainUrl)

        val sameSiteFromCardTap = guard.evaluateHiddenNavigation(
            targetUrl = "https://shop.example.co.uk/item/5",
            currentPageUrl = "https://www.example.co.uk/home",
            isForMainFrame = true,
            isRedirect = false,
            hasGesture = true,
            isBypassedDirectLoad = false,
            tapSnapshot = nonLinkTap,
            nowMs = now
        )
        assertFalse(sameSiteFromCardTap.intercept)

        // 5. Redirects, direct bypassed loads, and Cloudflare challenge pages are exempted
        val cloudflareExempt = guard.evaluateHiddenNavigation(
            targetUrl = "https://challenges.cloudflare.com/turnstile/v0/api.js",
            currentPageUrl = "https://example.com/",
            isForMainFrame = true,
            isRedirect = false,
            hasGesture = true,
            isBypassedDirectLoad = false,
            tapSnapshot = nonLinkTap,
            nowMs = now
        )
        assertFalse(cloudflareExempt.intercept)

        val bypassedMainLoad = guard.evaluateHiddenNavigation(
            targetUrl = "https://promo-tracker.biz/popunder",
            currentPageUrl = "https://example.com/",
            isForMainFrame = true,
            isRedirect = false,
            hasGesture = false,
            isBypassedDirectLoad = true,
            tapSnapshot = visibleTap,
            nowMs = now
        )
        assertFalse(bypassedMainLoad.intercept)
    }

    @Test
    fun dohHttpTransport_parsesIpv4FirstResolvesContentTypeAndRoutesSelectively() {
        val sampleDohJson = """
            {
              "Status": 0,
              "Answer": [
                {"name": "mlwbd.study", "type": 28, "TTL": 300, "data": "2606:4700:3030::6815:1001"},
                {"name": "mlwbd.study", "type": 5, "TTL": 300, "data": "alias.example.net"},
                {"name": "mlwbd.study", "type": 1, "TTL": 300, "data": "104.21.16.1"},
                {"name": "mlwbd.study", "type": 1, "TTL": 300, "data": "0.0.0.0"},
                {"name": "mlwbd.study", "type": 1, "TTL": 300, "data": "172.67.204.2"}
              ]
            }
        """.trimIndent()
        val parsed = com.example.browser.DohHttpTransport.parseDohJsonAddresses(sampleDohJson)
        assertEquals(
            listOf("104.21.16.1", "172.67.204.2", "2606:4700:3030::6815:1001"),
            parsed
        )
        assertEquals(emptyList<String>(), com.example.browser.DohHttpTransport.parseDohJsonAddresses("{}"))

        assertEquals(
            "text/html" to "utf-8",
            com.example.browser.DohHttpTransport.parseContentTypeAndCharset(null)
        )
        assertEquals(
            "application/javascript" to "iso-8859-1",
            com.example.browser.DohHttpTransport.parseContentTypeAndCharset("Application/JavaScript; Charset=\"ISO-8859-1\"")
        )

        val noFallbacks = emptySet<String>()
        assertTrue(
            com.example.browser.DohHttpTransport.shouldUseDohForRequest(
                dnsProvider = com.example.data.prefs.DnsProvider.CLOUDFLARE,
                host = "mlwbd.study",
                method = "GET",
                hasRangeHeader = false,
                fallbackHosts = noFallbacks
            )
        )
        assertFalse(
            com.example.browser.DohHttpTransport.shouldUseDohForRequest(
                dnsProvider = com.example.data.prefs.DnsProvider.CLOUDFLARE,
                host = "mlwbd.study",
                method = "POST",
                hasRangeHeader = false,
                fallbackHosts = noFallbacks
            )
        )
        assertFalse(
            com.example.browser.DohHttpTransport.shouldUseDohForRequest(
                dnsProvider = com.example.data.prefs.DnsProvider.CLOUDFLARE,
                host = "cdn.example.com",
                method = "GET",
                hasRangeHeader = true,
                fallbackHosts = setOf("cdn.example.com")
            )
        )
        assertFalse(
            com.example.browser.DohHttpTransport.shouldUseDohForRequest(
                dnsProvider = com.example.data.prefs.DnsProvider.CLOUDFLARE,
                host = "challenges.cloudflare.com",
                method = "GET",
                hasRangeHeader = false,
                fallbackHosts = noFallbacks
            )
        )
        assertTrue(
            com.example.browser.DohHttpTransport.shouldUseDohForRequest(
                dnsProvider = com.example.data.prefs.DnsProvider.SYSTEM,
                host = "mlwbd.study",
                method = "GET",
                hasRangeHeader = false,
                fallbackHosts = setOf("mlwbd.study")
            )
        )
        assertFalse(
            com.example.browser.DohHttpTransport.shouldUseDohForRequest(
                dnsProvider = com.example.data.prefs.DnsProvider.SYSTEM,
                host = "mlwbd.study",
                method = "GET",
                hasRangeHeader = false,
                fallbackHosts = noFallbacks
            )
        )
    }

    @Test
    fun launchIntro_usesThreeSecondDurationAndScalesLongerVideo() {
        assertEquals(3_000L, com.example.ui.components.LAUNCH_INTRO_DURATION_MS)
        val scaleFor5s = com.example.ui.components.computeIntroTimeScale(
            trackDurationUs = 5_000_000L,
            targetDurationMs = com.example.ui.components.LAUNCH_INTRO_DURATION_MS
        )
        assertEquals(0.6, scaleFor5s, 0.001)
        val scaleFor2s = com.example.ui.components.computeIntroTimeScale(
            trackDurationUs = 2_000_000L,
            targetDurationMs = com.example.ui.components.LAUNCH_INTRO_DURATION_MS
        )
        assertEquals(1.0, scaleFor2s, 0.001)
        assertTrue(com.example.ui.components.isPreferredSoftwareCodecName("c2.android.avc.decoder"))
        assertTrue(com.example.ui.components.isPreferredSoftwareCodecName("OMX.google.h264.decoder"))
        assertFalse(com.example.ui.components.isPreferredSoftwareCodecName("c2.goldfish.h264.decoder"))
    }

    @Test
    fun tabAndShortcutReordering_moveItemAndMoveTabMoveElementsCleanly() {
        val moved = com.example.browser.moveItemInList(listOf("A", "B", "C", "D"), 0, 2)
        assertEquals(listOf("B", "C", "A", "D"), moved)

        val tabs = listOf(
            com.example.browser.BrowserTab(id = "t1", url = "https://one.test"),
            com.example.browser.BrowserTab(id = "t2", url = "https://two.test"),
            com.example.browser.BrowserTab(id = "t3", url = "https://three.test")
        )
        val reordered = com.example.browser.moveTabInList(tabs, tabId = "t3", targetIndex = 0)
        assertEquals(listOf("t3", "t1", "t2"), reordered.map { it.id })

        val unchanged = com.example.browser.moveTabInList(tabs, tabId = "missing", targetIndex = 1)
        assertEquals(listOf("t1", "t2", "t3"), unchanged.map { it.id })
    }

    @Test
    fun dohTunnelProxy_parsesConnectAndRewritesHttpProxyRequests() {
        val httpsTarget = com.example.browser.DohTunnelProxy.parseConnectTarget("CONNECT mlwbd.study:443 HTTP/1.1")
        assertNotNull(httpsTarget)
        assertEquals("mlwbd.study", httpsTarget!!.host)
        assertEquals(443, httpsTarget.port)

        val ipv6Target = com.example.browser.DohTunnelProxy.parseConnectTarget("CONNECT [2606:4700::1]:8443 HTTP/1.1")
        assertNotNull(ipv6Target)
        assertEquals("2606:4700::1", ipv6Target!!.host)
        assertEquals(8443, ipv6Target.port)

        assertNull(com.example.browser.DohTunnelProxy.parseConnectTarget("GET / HTTP/1.1"))

        val rewritten = com.example.browser.DohTunnelProxy.rewriteAbsoluteHttpRequestLine(
            "GET http://example.org:8080/movies/view?id=9 HTTP/1.1"
        )
        assertNotNull(rewritten)
        assertEquals("example.org", rewritten!!.host)
        assertEquals(8080, rewritten.port)
        assertEquals("GET /movies/view?id=9 HTTP/1.1", rewritten.rewrittenRequestLine)

        val forwarded = com.example.browser.DohTunnelProxy.buildPlainHttpForwardRequest(
            rewrittenRequestLine = rewritten.rewrittenRequestLine,
            headerLines = listOf(
                "Host: example.org:8080",
                "Proxy-Connection: keep-alive",
                "Connection: keep-alive",
                "User-Agent: TestAgent"
            )
        )
        assertTrue(forwarded.startsWith("GET /movies/view?id=9 HTTP/1.1\r\n"))
        assertFalse(forwarded.contains("Proxy-Connection:", ignoreCase = true))
        assertFalse(forwarded.contains("keep-alive", ignoreCase = true))
        assertTrue(forwarded.contains("Connection: close\r\n"))
        assertTrue(forwarded.contains("User-Agent: TestAgent\r\n"))

        assertEquals(com.example.data.prefs.DnsProvider.SYSTEM, BrowserSettings().dnsProvider)
    }

    @Test
    fun documentZoomHelper_supportsOver500PercentClampingPinchFocalPointAndOverflowPan() {
        val helper = com.example.browser.DocumentZoomHelper
        assertTrue(com.example.browser.MAX_DOCUMENT_ZOOM >= 5.0f)
        assertEquals(6.0f, com.example.browser.MAX_DOCUMENT_ZOOM, 0.001f)
        assertTrue(com.example.browser.DOCUMENT_ZOOM_PRESETS.any { it >= 5.0f })

        assertEquals(0.75f, helper.clampDocumentZoom(0.1f), 0.001f)
        assertEquals(6.0f, helper.clampDocumentZoom(8.5f), 0.001f)
        assertEquals(1.0f, helper.clampDocumentZoom(Float.NaN), 0.001f)

        // Button stepping reaches 500% and 600%
        var scale = 1.0f
        repeat(15) { scale = helper.stepDocumentZoom(scale, zoomIn = true) }
        assertEquals(6.0f, scale, 0.001f)
        assertEquals(5.5f, helper.stepDocumentZoom(6.0f, zoomIn = false), 0.001f)

        // Double-tap toggles 100% <-> 250%
        assertEquals(2.5f, helper.computeDoubleTapTargetZoom(1.0f), 0.001f)
        assertEquals(1.0f, helper.computeDoubleTapTargetZoom(5.0f), 0.001f)

        // Pinching around top-left quadrant keeps focal point anchored while clamping within bounds
        val zoomed = helper.applyPinchZoomUpdate(
            current = com.example.browser.ZoomTransformState(scale = 1.0f, offsetX = 0f, offsetY = 0f),
            zoomChange = 5.5f,
            panChangeX = 0f,
            panChangeY = 0f,
            centroidX = 250f,
            centroidY = 500f,
            viewportWidth = 1000f,
            viewportHeight = 2000f
        )
        assertEquals(5.5f, zoomed.scale, 0.001f)
        assertEquals(1125f, zoomed.offsetX, 0.5f)
        assertEquals(2250f, zoomed.offsetY, 0.5f)

        // Overflow pan forwards excess drag once edge of viewport is reached
        val maxPanX = helper.computeMaxPan(scale = 5.0f, viewportSize = 1000f)
        assertEquals(2000f, maxPanX, 0.001f)
        val overflow = helper.applyPanWithOverflow(
            current = com.example.browser.ZoomTransformState(scale = 5.0f, offsetX = -1980f, offsetY = 0f),
            deltaX = -70f,
            deltaY = 25f,
            viewportWidth = 1000f,
            viewportHeight = 2000f
        )
        assertEquals(-2000f, overflow.state.offsetX, 0.001f)
        assertEquals(25f, overflow.state.offsetY, 0.001f)
        assertEquals(-50f, overflow.overflowX, 0.001f)
        assertEquals(0f, overflow.overflowY, 0.001f)
    }

    @Test
    fun bijoyConverter_detectsFontsAndConvertsBijoyAnsiToNormalizedUnicode() {
        val conv = com.example.browser.BijoyUnicodeConverter

        assertTrue(conv.isBijoyFontName("SutonnyMJ"))
        assertTrue(conv.isBijoyFontName("SutonnyOMJ"))
        assertTrue(conv.isBijoyFontName("TonnyBanglaMJ"))
        assertTrue(conv.isBijoyFontName("Bijoy Classic"))
        assertFalse(conv.isBijoyFontName("Noto Sans Bengali"))
        assertFalse(conv.isBijoyFontName("Nikosh"))
        assertFalse(conv.isBijoyFontName("SolaimanLipi"))
        assertFalse(conv.isBijoyFontName("Arial"))

        assertEquals("আমার সোনার বাংলা", conv.convertToUnicode("Avgvi \u2020mvbvi evsjv"))
        assertEquals("বাংলাদেশ", conv.convertToUnicode("evsjv\u2021`k"))
        assertEquals("প্রতিষ্ঠান", conv.convertToUnicode("c\u00D6wZ\u00F4vb"))
        assertEquals("সম্পত্তি", conv.convertToUnicode("m\u00A4\u00FAw\u00CB"))
        assertEquals("শিক্ষা", conv.convertToUnicode("wk\u00FFv"))
        assertEquals("কর্মকর্তা", conv.convertToUnicode("Kg\u00A9KZ\u00A9v"))
        assertEquals("স্কুল", conv.convertToUnicode("\u00AF\u2039zj"))
        assertEquals("নির্ধারিত", conv.convertToUnicode("wba\u00A9vwiZ"))
        assertEquals("০১২৩৪৫৬৭৮৯", conv.convertToUnicode("0123456789"))

        // C1 control character repair (e.g., raw ISO-8859-1 byte 0x86 = †)
        assertEquals("দেশ", conv.convertToUnicode("\u0086`k"))

        // Normal English prose must not falsely trigger looksLikeBijoyAnsi
        assertFalse(conv.looksLikeBijoyAnsi("Hello World! Quarterly report 2026."))
        assertTrue(conv.looksLikeBijoyAnsi("Avgvi \u2020mvbvi evsjv"))
    }

    @Test
    fun bijoyDocumentParsers_convertDocxRtfXlsxAndPptxWithBijoyFonts() {
        // 1. DOCX mixing SutonnyMJ and Calibri runs
        val docXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                <w:p>
                  <w:r>
                    <w:rPr><w:rFonts w:ascii="SutonnyMJ" w:hAnsi="SutonnyMJ"/></w:rPr>
                    <w:t>Avgvi †mvbvi evsjv</w:t>
                  </w:r>
                  <w:r>
                    <w:rPr><w:rFonts w:ascii="Calibri"/></w:rPr>
                    <w:t> - English</w:t>
                  </w:r>
                </w:p>
              </w:body>
            </w:document>
        """.trimIndent().toByteArray()
        val docxBytes = java.io.ByteArrayOutputStream().apply {
            java.util.zip.ZipOutputStream(this).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("word/document.xml"))
                zos.write(docXml)
                zos.closeEntry()
            }
        }.toByteArray()
        val wordDoc = com.example.browser.DocumentParser.parseDocxStream(
            "bijoy.docx",
            java.io.ByteArrayInputStream(docxBytes)
        )
        val para = wordDoc.blocks.single() as com.example.browser.WordBlock.RichParagraph
        assertEquals("আমার সোনার বাংলা - English", para.plainText)
        assertEquals(
            1,
            com.example.browser.DocumentSearchHelper.findWordMatches(wordDoc.blocks, "সোনার").size
        )

        // 2. RTF with SutonnyMJ font table + CP1252 \'86 escape
        val rtfBytes = """{\rtf1\ansi{\fonttbl{\f0 SutonnyMJ;}{\f1 Arial;}}\f0 evsjv\'87`k \f1 OK\par}""".toByteArray()
        val rtfDoc = com.example.browser.DocxRichParser.parseRtfDocument("bijoy.rtf", rtfBytes)
        val rtfPara = rtfDoc.blocks.single() as com.example.browser.WordBlock.RichParagraph
        assertEquals("বাংলাদেশ OK", rtfPara.plainText)

        // 3. XLSX with SutonnyMJ style in xl/styles.xml
        val stylesXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <fonts count="2">
                <font><name val="Calibri"/></font>
                <font><name val="SutonnyMJ"/></font>
              </fonts>
              <cellXfs count="2">
                <xf fontId="0"/>
                <xf fontId="1"/>
              </cellXfs>
            </styleSheet>
        """.trimIndent().toByteArray()
        val sharedStringsXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <si><t>wkÿv</t></si>
              <si><t>Total</t></si>
            </sst>
        """.trimIndent().toByteArray()
        val sheetXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>
                <row r="1">
                  <c r="A1" t="s" s="1"><v>0</v></c>
                  <c r="B1" t="s" s="0"><v>1</v></c>
                </row>
              </sheetData>
            </worksheet>
        """.trimIndent().toByteArray()
        val xlsxBytes = java.io.ByteArrayOutputStream().apply {
            java.util.zip.ZipOutputStream(this).use { zos ->
                listOf(
                    "xl/styles.xml" to stylesXml,
                    "xl/sharedStrings.xml" to sharedStringsXml,
                    "xl/worksheets/sheet1.xml" to sheetXml
                ).forEach { (name, data) ->
                    zos.putNextEntry(java.util.zip.ZipEntry(name))
                    zos.write(data)
                    zos.closeEntry()
                }
            }
        }.toByteArray()
        val excelDoc = com.example.browser.DocumentParser.parseXlsxStream(
            "bijoy.xlsx",
            java.io.ByteArrayInputStream(xlsxBytes)
        )
        assertEquals(listOf("শিক্ষা", "Total"), excelDoc.sheets.single().rows.single())

        // 4. PPTX with SutonnyMJ run font
        val slideXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
              <p:cSld><p:spTree><p:sp>
                <p:nvSpPr><p:cNvPr id="2" name="Title"/><p:cNvSpPr/><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr>
                <p:txBody>
                  <a:p><a:r><a:rPr><a:latin typeface="SutonnyMJ"/></a:rPr><a:t>evsjv‡`k</a:t></a:r></a:p>
                  <a:p><a:r><a:rPr><a:latin typeface="SutonnyMJ"/></a:rPr><a:t>Kg©KZ©v</a:t></a:r></a:p>
                </p:txBody>
              </p:sp></p:spTree></p:cSld>
            </p:sld>
        """.trimIndent().toByteArray()
        val pptxBytes = java.io.ByteArrayOutputStream().apply {
            java.util.zip.ZipOutputStream(this).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("ppt/slides/slide1.xml"))
                zos.write(slideXml)
                zos.closeEntry()
            }
        }.toByteArray()
        val pptDoc = com.example.browser.DocumentParser.parsePptxStream(
            "bijoy.pptx",
            java.io.ByteArrayInputStream(pptxBytes)
        )
        assertEquals("বাংলাদেশ", pptDoc.slides.single().title)
        assertEquals(listOf("কর্মকর্তা"), pptDoc.slides.single().bullets)
    }

    @Test
    fun backupEngine_roundTripsFullJsonAndSelectiveCategories() {
        val engine = com.example.browser.BrowserBackupEngine
        val snapshot = com.example.browser.BackupExportSnapshot(
            exportedAtMs = 1_760_000_000_000L,
            bookmarks = listOf(
                BookmarkEntity(id = 1L, url = "https://kotlinlang.org", title = "Kotlin \"Docs\"", createdAt = 1000L),
                BookmarkEntity(id = 2L, url = "https://bn.wikipedia.org", title = "বাংলা উইকিপিডিয়া", createdAt = 2000L)
            ),
            shortcuts = listOf(
                com.example.data.local.ShortcutEntity(
                    id = 10L,
                    title = "Work Folder",
                    url = "",
                    isFolder = true,
                    parentFolderId = null,
                    colorArgb = 0xFF0F62FEL,
                    sortOrder = 0
                ),
                com.example.data.local.ShortcutEntity(
                    id = 11L,
                    title = "GitHub",
                    url = "https://github.com",
                    isFolder = false,
                    parentFolderId = 10L,
                    colorArgb = 0xFF1F2937L,
                    sortOrder = 0
                ),
                com.example.data.local.ShortcutEntity(
                    id = 12L,
                    title = "YouTube",
                    url = "https://www.youtube.com",
                    isFolder = false,
                    parentFolderId = null,
                    colorArgb = 0xFFDC2626L,
                    sortOrder = 1
                )
            ),
            credentials = listOf(
                com.example.data.local.SavedCredentialEntity(
                    id = 5L,
                    host = "github.com",
                    url = "https://github.com/login",
                    username = "dev@example.com",
                    password = "p@ss\"word\\123",
                    updatedAt = 3000L
                )
            ),
            history = listOf(
                HistoryEntity(id = 1L, url = "https://developer.android.com", title = "Android Developers", visitedAt = 4000L)
            ),
            userscripts = listOf(
                com.example.data.local.UserscriptEntity(
                    id = 1L,
                    name = "Clean UI",
                    urlPattern = "*example.com*",
                    scriptCode = "console.log(\"ok\");\nreturn true;",
                    enabled = true,
                    createdAt = 5000L
                )
            ),
            customAdRules = listOf(
                CustomAdRuleEntity(id = 1L, pattern = "ads.tracker.example", isWhitelist = false, createdAt = 6000L),
                CustomAdRuleEntity(id = 2L, pattern = "trusted.example", isWhitelist = true, createdAt = 6001L)
            ),
            siteSettings = listOf(
                com.example.data.local.SiteSettingEntity(
                    host = "news.example",
                    allowAds = true,
                    jsEnabled = false,
                    desktopMode = null,
                    forceContextMenu = true,
                    updatedAt = 7000L
                )
            ),
            cosmeticRules = listOf(
                com.example.data.local.CosmeticRuleEntity(
                    id = 1L,
                    host = "news.example",
                    cssSelector = ".sticky-banner",
                    createdAt = 8000L
                )
            ),
            settings = BrowserSettings(
                themeMode = com.example.data.prefs.ThemeMode.DARK,
                oledBlackMode = true,
                themeAccent = ThemeAccent.EMERALD,
                bottomAddressBar = true,
                desktopModeDefault = false,
                backgroundPlayEnabled = true,
                dnsProvider = com.example.data.prefs.DnsProvider.ADGUARD,
                allowlistedHosts = setOf("example.org"),
                audioEffectConfig = com.example.audio.AudioEffectConfig(
                    enabled = true,
                    bandCount = com.example.audio.EqBandCount.TWENTY,
                    presetId = "custom",
                    bands20Db = List(20) { idx -> if (idx < 3) 6.5f else 0f },
                    bassBoost = 0.72f,
                    virtualizer3D = 0.84f,
                    loudnessGain = 0.33f,
                    reverbRoom = com.example.audio.ReverbRoom.MEDIUM_HALL,
                    speakerMask = 0b10101011,
                    dspEngine = com.example.audio.EqDspEngine.STUDIO_DP,
                    customPresets = listOf(
                        com.example.audio.EqPreset(
                            id = "user_eq_9",
                            name = "Car 3D",
                            category = "Saved",
                            bands20Db = List(20) { 2.5f },
                            bassBoost = 0.8f,
                            virtualizer3D = 0.7f,
                            loudnessGain = 0.25f,
                            reverbRoom = com.example.audio.ReverbRoom.LARGE_ROOM,
                            speakerMask = 0xFF,
                            isUserSaved = true
                        )
                    )
                )
            )
        )

        val fullJson = engine.exportToJson(snapshot)
        val parsed = engine.inspectAndParse(fullJson, "aabrowse_backup.json").getOrThrow()

        assertEquals(com.example.browser.BackupFileFormat.AA_BROWSE_JSON, parsed.format)
        assertEquals(2, parsed.bookmarks.size)
        assertEquals("Kotlin \"Docs\"", parsed.bookmarks[0].title)
        assertEquals("বাংলা উইকিপিডিয়া", parsed.bookmarks[1].title)

        assertEquals(3, parsed.shortcuts.size)
        val importedFolder = parsed.shortcuts.first { it.isFolder }
        val importedChild = parsed.shortcuts.first { it.title == "GitHub" }
        assertEquals(importedFolder.id, importedChild.parentFolderId)

        assertEquals(1, parsed.credentials.size)
        assertEquals("p@ss\"word\\123", parsed.credentials.single().password)
        assertEquals(1, parsed.history.size)
        assertEquals("console.log(\"ok\");\nreturn true;", parsed.userscripts.single().scriptCode)
        assertEquals(2, parsed.customAdRules.size)
        assertEquals(false, parsed.siteSettings.single().jsEnabled)
        assertNull(parsed.siteSettings.single().desktopMode)
        assertEquals(".sticky-banner", parsed.cosmeticRules.single().cssSelector)

        val importedSettings = parsed.settings!!
        assertEquals(com.example.data.prefs.ThemeMode.DARK, importedSettings.themeMode)
        assertTrue(importedSettings.oledBlackMode)
        assertEquals(ThemeAccent.EMERALD, importedSettings.themeAccent)
        assertTrue(importedSettings.bottomAddressBar)
        assertFalse(importedSettings.desktopModeDefault)
        assertTrue(importedSettings.backgroundPlayEnabled)
        assertEquals(com.example.data.prefs.DnsProvider.ADGUARD, importedSettings.dnsProvider)
        assertEquals(setOf("example.org"), importedSettings.allowlistedHosts)
        assertEquals(com.example.audio.EqBandCount.TWENTY, importedSettings.audioEffectConfig.bandCount)
        assertEquals(6.5f, importedSettings.audioEffectConfig.bands20Db[0], 0.01f)
        assertEquals(com.example.audio.ReverbRoom.MEDIUM_HALL, importedSettings.audioEffectConfig.reverbRoom)
        assertEquals(0b10101011, importedSettings.audioEffectConfig.speakerMask)
        assertEquals(com.example.audio.EqDspEngine.STUDIO_DP, importedSettings.audioEffectConfig.dspEngine)
        assertEquals("Car 3D", importedSettings.audioEffectConfig.customPresets.single().name)

        // Selective export excludes omitted categories
        val partialJson = engine.exportToJson(
            snapshot,
            categories = setOf(com.example.browser.BackupCategory.BOOKMARKS)
        )
        val partialParsed = engine.inspectAndParse(partialJson).getOrThrow()
        assertEquals(setOf(com.example.browser.BackupCategory.BOOKMARKS), partialParsed.availableCategories())
        assertTrue(partialParsed.credentials.isEmpty())
        assertNull(partialParsed.settings)
    }

    @Test
    fun backupEngine_exportsAndParsesNetscapeBookmarksHtmlAndPasswordCsv() {
        val engine = com.example.browser.BrowserBackupEngine

        // 1. Netscape HTML Bookmarks
        val bookmarks = listOf(
            BookmarkEntity(url = "https://example.com/a&b=1", title = "A & B <Guide>", createdAt = 1_700_000_000_000L),
            BookmarkEntity(url = "https://bangla.example", title = "বাংলা সাইট", createdAt = 1_700_000_100_000L)
        )
        val html = engine.exportBookmarksHtml(bookmarks)
        val parsedHtml = engine.inspectAndParse(html, "bookmarks.html").getOrThrow()
        assertEquals(com.example.browser.BackupFileFormat.NETSCAPE_HTML, parsedHtml.format)
        assertEquals(2, parsedHtml.bookmarks.size)
        assertEquals("https://example.com/a&b=1", parsedHtml.bookmarks[0].url)
        assertEquals("A & B <Guide>", parsedHtml.bookmarks[0].title)
        assertEquals("বাংলা সাইট", parsedHtml.bookmarks[1].title)

        // 2. Chrome-compatible Password CSV export + import
        val creds = listOf(
            com.example.data.local.SavedCredentialEntity(
                host = "portal.example.org",
                url = "https://portal.example.org/signin",
                username = "alice, admin",
                password = "my\"secret,1",
                updatedAt = 1000L
            )
        )
        val csv = engine.exportPasswordsCsv(creds)
        val parsedCsv = engine.inspectAndParse(csv, "Chrome Passwords.csv").getOrThrow()
        assertEquals(com.example.browser.BackupFileFormat.PASSWORDS_CSV, parsedCsv.format)
        assertEquals(1, parsedCsv.credentials.size)
        assertEquals("portal.example.org", parsedCsv.credentials.single().host)
        assertEquals("alice, admin", parsedCsv.credentials.single().username)
        assertEquals("my\"secret,1", parsedCsv.credentials.single().password)

        // 3. 3-column CSV without header
        val plainCsv = "https://www.mail.test/login,bob@mail.test,pass123"
        val parsed3Col = engine.inspectAndParse(plainCsv, "logins.csv").getOrThrow()
        assertEquals("mail.test", parsed3Col.credentials.single().host)
        assertEquals("bob@mail.test", parsed3Col.credentials.single().username)
        assertEquals("pass123", parsed3Col.credentials.single().password)

        // 4. Empty or invalid files return failure cleanly
        assertTrue(engine.inspectAndParse("   ").isFailure)
        assertTrue(engine.inspectAndParse("{\"format\":\"other-app\"}").isFailure)
    }

    @Test
    fun equalizerAnd3dAudio_supports20PlusPresets_8_16_20Bands_and3DSpeakerSpatialMath() {
        // 1. At least 20 built-in presets and exact 8 / 16 / 20 band grids
        assertTrue(com.example.audio.BUILT_IN_EQ_PRESETS.size >= 20)
        assertEquals(8, com.example.audio.EqBandCount.EIGHT.frequenciesHz.size)
        assertEquals(16, com.example.audio.EqBandCount.SIXTEEN.frequenciesHz.size)
        assertEquals(20, com.example.audio.EqBandCount.TWENTY.frequenciesHz.size)
        assertEquals(8, com.example.audio.SurroundSpeaker.entries.size)

        // 2. Editing a 16-band slider updates the 20-band canonical curve cleanly & clamps bounds
        val initial20 = List(20) { 0f }
        val edited = com.example.audio.AudioDspMath.applyBandEditTo20Curve(
            current20Db = initial20,
            mode = com.example.audio.EqBandCount.SIXTEEN,
            bandIndex = 2, // 100 Hz
            newDb = 22.0f // exceeds +15 dB limit -> should clamp to +15.0 dB
        )
        val displayed16 = com.example.audio.AudioDspMath.extractBandsForMode(
            edited,
            com.example.audio.EqBandCount.SIXTEEN
        )
        assertEquals(16, displayed16.size)
        assertEquals(com.example.audio.MAX_EQ_DB, displayed16[2], 0.25f)

        // 3. Hardware 5-band resampling produces smooth interpolated gains
        val hwResampled = com.example.audio.AudioDspMath.resampleCurveForFrequencies(
            sourceFreqsHz = com.example.audio.EqBandCount.TWENTY.frequenciesHz,
            sourceGainsDb = com.example.audio.BUILT_IN_EQ_PRESETS.first { it.id == "super_bass" }.bands20Db,
            targetFreqsHz = listOf(60, 230, 910, 3600, 14000)
        )
        assertEquals(5, hwResampled.size)
        assertTrue(hwResampled[0] > hwResampled[2])

        // 4. 3D Speaker array toggling dynamically shifts L/R balance & sub/virtualizer strength
        val baseCfg = com.example.audio.AudioEffectConfig(
            enabled = true,
            bandCount = com.example.audio.EqBandCount.SIXTEEN,
            bassBoost = 0.8f,
            virtualizer3D = 0.8f,
            loudnessGain = 0.5f,
            speakerMask = com.example.audio.DEFAULT_SPEAKER_MASK
        )
        val allOnProfile = com.example.audio.AudioDspMath.computeSpatialDspProfile(baseCfg)
        assertTrue(allOnProfile.effectiveBassStrength > 600)
        assertTrue(allOnProfile.effectiveVirtualizerStrength > 500)

        // Turn off subwoofer -> effective bass strength drops significantly
        val subOffMask = com.example.audio.AudioDspMath.toggleSpeakerMask(
            baseCfg.speakerMask,
            com.example.audio.SurroundSpeaker.SUBWOOFER_LFE
        )
        val subOffProfile = com.example.audio.AudioDspMath.computeSpatialDspProfile(
            baseCfg.copy(speakerMask = subOffMask)
        )
        assertTrue(subOffProfile.effectiveBassStrength < allOnProfile.effectiveBassStrength)

        // Mute all speakers -> 0 bass/virtualizer/loudness
        val mutedProfile = com.example.audio.AudioDspMath.computeSpatialDspProfile(
            baseCfg.copy(speakerMask = 0)
        )
        assertEquals(0, mutedProfile.effectiveBassStrength)
        assertEquals(0, mutedProfile.effectiveVirtualizerStrength)
        assertEquals(0, mutedProfile.effectiveLoudnessMb)

        // 5. Custom preset encode/decode round-trip
        val saved = listOf(
            com.example.audio.EqPreset(
                id = "user_1",
                name = "Night Bass",
                category = "Saved",
                bands20Db = List(20) { idx -> if (idx < 4) 8.5f else -1.5f },
                bassBoost = 0.75f,
                virtualizer3D = 0.65f,
                loudnessGain = 0.30f,
                reverbRoom = com.example.audio.ReverbRoom.MEDIUM_HALL,
                speakerMask = 0b10101011,
                isUserSaved = true
            )
        )
        val decoded = com.example.audio.AudioDspMath.decodeUserPresets(
            com.example.audio.AudioDspMath.encodeUserPresets(saved)
        )
        assertEquals(1, decoded.size)
        assertEquals("Night Bass", decoded.single().name)
        assertEquals(com.example.audio.ReverbRoom.MEDIUM_HALL, decoded.single().reverbRoom)
        assertEquals(0b10101011, decoded.single().speakerMask)
        assertEquals(8.5f, decoded.single().bands20Db[0], 0.05f)

        // 6. Left-bank mute creates clear L/R input gain & stage separation and stereo width scales with 3D
        val rightOnlyMask = (1 shl com.example.audio.SurroundSpeaker.FRONT_RIGHT.index) or
            (1 shl com.example.audio.SurroundSpeaker.RIGHT_SURROUND.index) or
            (1 shl com.example.audio.SurroundSpeaker.REAR_RIGHT.index)
        val rightOnlyProfile = com.example.audio.AudioDspMath.computeSpatialDspProfile(
            baseCfg.copy(speakerMask = rightOnlyMask)
        )
        assertTrue(rightOnlyProfile.leftInputGainDb <= -20f)
        assertTrue(rightOnlyProfile.rightInputGainDb > -4f)
        assertTrue(rightOnlyProfile.leftStageGain < 0.25f)
        assertTrue(rightOnlyProfile.rightStageGain > 0.85f)

        val low3dProfile = com.example.audio.AudioDspMath.computeSpatialDspProfile(baseCfg.copy(virtualizer3D = 0f))
        assertTrue(allOnProfile.stereoWidth > low3dProfile.stereoWidth)

        // 7. Web Audio DSP JSON payload includes bands, 3D width, and speaker staging fields
        val payloadJson = com.example.audio.AudioDspMath.toWebAudioPayloadJson(
            baseCfg.copy(bandCount = com.example.audio.EqBandCount.TWENTY)
        )
        assertTrue(payloadJson.contains("\"enabled\":true"))
        assertTrue(payloadJson.contains("\"bandCount\":20"))
        assertTrue(payloadJson.contains("\"freqs\":[31,45,62"))
        assertTrue(payloadJson.contains("\"stereoWidth\":"))
        assertTrue(payloadJson.contains("\"leftGain\":"))
    }

    @Test
    fun webSecurityPolicy_upgradesPublicHttp_exemptsLanAndFallback_andBlocksSchemePivot() {
        val policy = com.example.browser.WebSecurityPolicy
        assertEquals(158, policy.TARGET_CHROMIUM_MAJOR)
        assertEquals("158.0.0.0", policy.TARGET_CHROMIUM_VERSION)

        // Public http:// upgrades to https:// when HTTPS-First is active
        assertEquals(
            "https://example.org/login?next=1",
            policy.computeHttpsUpgradeUrl(
                rawUrl = "http://example.org/login?next=1",
                httpsFirstEnabled = true,
                httpFallbackHosts = emptySet()
            )
        )
        // Disabled toggle does not upgrade
        assertNull(
            policy.computeHttpsUpgradeUrl(
                rawUrl = "http://example.org/",
                httpsFirstEnabled = false,
                httpFallbackHosts = emptySet()
            )
        )
        // Localhost, .local, and RFC1918 LAN addresses stay http://
        assertNull(policy.computeHttpsUpgradeUrl("http://localhost:8080/", true, emptySet()))
        assertNull(policy.computeHttpsUpgradeUrl("http://192.168.1.1/admin", true, emptySet()))
        assertNull(policy.computeHttpsUpgradeUrl("http://10.0.0.5/", true, emptySet()))
        assertNull(policy.computeHttpsUpgradeUrl("http://router.local/", true, emptySet()))
        // Session fallback host is exempted
        assertNull(
            policy.computeHttpsUpgradeUrl(
                rawUrl = "http://legacy.example.net/page",
                httpsFirstEnabled = true,
                httpFallbackHosts = setOf("legacy.example.net")
            )
        )
        assertEquals("http://example.org/path", policy.downgradeHttpsToHttp("https://example.org/path"))

        // Remote web page cannot pivot to file:// or content:// unless browser-initiated
        assertTrue(
            policy.shouldBlockSchemeNavigation(
                targetUrl = "file:///data/user/0/com.example/databases/browser.db",
                currentPageUrl = "https://untrusted.example/page",
                isAppInitiatedLoad = false
            )
        )
        assertTrue(
            policy.shouldBlockSchemeNavigation(
                targetUrl = "content://com.android.contacts/contacts",
                currentPageUrl = "https://untrusted.example/",
                isAppInitiatedLoad = false
            )
        )
        // App-initiated local document load is allowed
        assertFalse(
            policy.shouldBlockSchemeNavigation(
                targetUrl = "file:///data/user/0/com.example/files/saved_pages/test.mht",
                currentPageUrl = "aa://home",
                isAppInitiatedLoad = true
            )
        )
        assertFalse(
            policy.shouldBlockSchemeNavigation(
                targetUrl = "https://kotlinlang.org/docs",
                currentPageUrl = "https://example.org/",
                isAppInitiatedLoad = false
            )
        )

        assertTrue(policy.describeSslError(android.net.http.SslError.SSL_EXPIRED).contains("Expired"))
        assertTrue(
            policy.describeSafeBrowsingThreat(android.webkit.WebViewClient.SAFE_BROWSING_THREAT_PHISHING)
                .contains("Phishing")
        )
    }

    @Test
    fun extensionSecurity_enforcesPerTabTokenAndConfinesInstallDirectories() {
        val polyfill = com.example.extensions.ChromeExtensionEngine.buildChromePolyfillScript(
            ext = com.example.data.local.ExtensionEntity(
                id = "ext_safe_1",
                name = "Safe Ext",
                version = "1.0",
                installDir = "/tmp/nonexistent"
            ),
            bridgeToken = "tok-secret-123",
            exposeOnWindow = false
        )
        // Webpage content scripts keep bridge token & chromeApi confined inside closure
        assertTrue(polyfill.contains("tok-secret-123"))
        assertFalse(polyfill.contains("window.__aaExtChrome = chromeApi"))

        val headerOnlyCors = com.example.extensions.ChromeExtensionEngine.interceptExtensionAssetRequest(
            ext = com.example.data.local.ExtensionEntity(
                id = "invalid/../../../etc",
                name = "Bad",
                version = "1.0",
                installDir = "/etc/passwd"
            ),
            requestUrl = "https://aa-ext.ext_safe_1.invalid/popup.html",
            bridgeToken = "tok"
        )
        // Path traversal extension ID is rejected safely
        assertNull(headerOnlyCors)
    }

    @Test
    fun googleSignInCompatibility_exemptsAuthHostsPreservesRealUaAndAllowsOAuthButtons() {
        val policy = com.example.browser.WebSecurityPolicy
        assertTrue(policy.isGoogleAuthUrl("https://accounts.google.com/v3/signin/identifier"))
        assertTrue(policy.isGoogleAuthUrl("https://accounts.youtube.com/accounts/SetSID"))
        assertTrue(policy.isGoogleAuthUrl("https://myaccount.google.com/"))
        assertFalse(policy.isGoogleAuthUrl("https://www.google.com/search?q=android"))
        assertFalse(policy.isGoogleAuthUrl("https://mail.google.com/mail/u/0/"))
        assertTrue(policy.usesRealGoogleWebProfile("https://accounts.google.com/v3/signin/identifier"))
        assertTrue(policy.usesRealGoogleWebProfile("https://mail.google.com/mail/u/0/"))
        assertTrue(policy.usesRealGoogleWebProfile("https://gmail.com/"))
        assertFalse(policy.usesRealGoogleWebProfile("https://www.google.com/search?q=android"))
        assertTrue(policy.isTrustedAuthUrl("https://github.com/login/oauth/authorize?client_id=1"))
        assertTrue(policy.isTrustedAuthUrl("https://login.microsoftonline.com/common/oauth2/v2.0/authorize"))

        // Auth UA keeps the real WebView Chromium version & mobile Android profile (strips ; wv and Version/4.0)
        val realWebViewUa =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/AP1A.240305.019; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.6778.200 Mobile Safari/537.36"
        val authUas = com.example.browser.buildGoogleAuthUserAgents(realWebViewUa)
        assertEquals("131.0.6778.200", authUas.chromeVersion)
        assertEquals("131", authUas.chromeMajorVersion)
        assertFalse(authUas.mobileUserAgent.contains("; wv"))
        assertFalse(authUas.mobileUserAgent.contains("Version/4.0"))
        assertTrue(authUas.mobileUserAgent.contains("Chrome/131.0.6778.200"))

        // Gmail uses Desktop Linux UA with real WebView Chromium version when Desktop Mode is enabled,
        // while Google Auth hosts still enforce Mobile Android UA even in Desktop Mode.
        val gmailDesktopSelection = com.example.browser.resolveEffectiveUserAgent(
            defaultUa = realWebViewUa,
            isDesktopMode = true,
            forceMobileAuthProfile = policy.isGoogleAuthUrl("https://mail.google.com/mail/u/0/"),
            useRealChromeProfile = policy.usesRealGoogleWebProfile("https://mail.google.com/mail/u/0/")
        )
        assertTrue(gmailDesktopSelection.useDesktopUa)
        assertEquals(
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.200 Safari/537.36",
            gmailDesktopSelection.targetUserAgent
        )

        val gmailMobileSelection = com.example.browser.resolveEffectiveUserAgent(
            defaultUa = realWebViewUa,
            isDesktopMode = false,
            forceMobileAuthProfile = policy.isGoogleAuthUrl("https://mail.google.com/mail/u/0/"),
            useRealChromeProfile = policy.usesRealGoogleWebProfile("https://mail.google.com/mail/u/0/")
        )
        assertFalse(gmailMobileSelection.useDesktopUa)
        assertTrue(gmailMobileSelection.targetUserAgent.contains("Android"))
        assertTrue(gmailMobileSelection.targetUserAgent.contains("Chrome/131.0.6778.200"))

        val authDesktopSelection = com.example.browser.resolveEffectiveUserAgent(
            defaultUa = realWebViewUa,
            isDesktopMode = true,
            forceMobileAuthProfile = policy.isGoogleAuthUrl("https://accounts.google.com/v3/signin/identifier"),
            useRealChromeProfile = policy.usesRealGoogleWebProfile("https://accounts.google.com/v3/signin/identifier")
        )
        assertFalse(authDesktopSelection.useDesktopUa)
        assertTrue(authDesktopSelection.targetUserAgent.contains("Android"))
        assertTrue(authDesktopSelection.targetUserAgent.contains("Chrome/131.0.6778.200"))

        // DoH HTTP interception skips Google Auth & static asset hosts unless explicitly retried
        assertFalse(
            com.example.browser.DohHttpTransport.shouldUseDohForRequest(
                dnsProvider = com.example.data.prefs.DnsProvider.CLOUDFLARE,
                host = "accounts.google.com",
                method = "GET",
                hasRangeHeader = false,
                fallbackHosts = emptySet()
            )
        )
        assertFalse(
            com.example.browser.DohHttpTransport.shouldUseDohForRequest(
                dnsProvider = com.example.data.prefs.DnsProvider.CLOUDFLARE,
                host = "ssl.gstatic.com",
                method = "GET",
                hasRangeHeader = false,
                fallbackHosts = emptySet()
            )
        )
        assertFalse(
            com.example.browser.DohHttpTransport.shouldUseDohForRequest(
                dnsProvider = com.example.data.prefs.DnsProvider.CLOUDFLARE,
                host = "gmail.com",
                method = "GET",
                hasRangeHeader = false,
                fallbackHosts = emptySet()
            )
        )
        assertFalse(
            com.example.browser.DohHttpTransport.shouldUseDohForRequest(
                dnsProvider = com.example.data.prefs.DnsProvider.CLOUDFLARE,
                host = "mail.google.com",
                method = "GET",
                hasRangeHeader = false,
                fallbackHosts = emptySet()
            )
        )
        assertTrue(
            com.example.browser.DohHttpTransport.shouldUseDohForRequest(
                dnsProvider = com.example.data.prefs.DnsProvider.SYSTEM,
                host = "trickbd.com",
                method = "GET",
                hasRangeHeader = false,
                fallbackHosts = setOf("trickbd.com")
            )
        )

        // AdBlock never blocks Google Auth assets or requests on accounts.google.com
        val engine = AdBlockEngine()
        assertNull(
            engine.shouldBlock(
                requestUrl = "https://accounts.google.com/gsi/client",
                pageHost = "example.com",
                adBlockEnabled = true,
                allowlistedHosts = emptySet(),
                customRules = listOf(CustomAdRuleEntity(pattern = "google", isWhitelist = false))
            )
        )

        // Non-trap <button> tap triggering Google Sign-In redirect is allowed without hidden-link interception
        val now = 2_000_000L
        val buttonTap = com.example.browser.TapTargetSnapshot(
            mainUrl = null,
            isTrap = false,
            capturedAtMs = now - 100L
        )
        val oauthResult = com.example.browser.HiddenLinkGuard.evaluateHiddenNavigation(
            targetUrl = "https://accounts.google.com/o/oauth2/v2/auth?client_id=test",
            currentPageUrl = "https://thirdparty-site.org/login",
            isForMainFrame = true,
            isRedirect = false,
            hasGesture = true,
            isBypassedDirectLoad = false,
            tapSnapshot = buttonTap,
            nowMs = now
        )
        assertFalse(oauthResult.intercept)

        // Trap overlay triggering Google Auth is still blocked
        val trapTap = com.example.browser.TapTargetSnapshot(
            mainUrl = null,
            isTrap = true,
            capturedAtMs = now - 50L
        )
        val trapOauthResult = com.example.browser.HiddenLinkGuard.evaluateHiddenNavigation(
            targetUrl = "https://accounts.google.com/o/oauth2/v2/auth?client_id=test",
            currentPageUrl = "https://thirdparty-site.org/login",
            isForMainFrame = true,
            isRedirect = false,
            hasGesture = true,
            isBypassedDirectLoad = false,
            tapSnapshot = trapTap,
            nowMs = now
        )
        assertTrue(trapOauthResult.intercept)
    }

    @Test
    fun extensionRuntime_dnrRulesAndPrioritiesWorkInAdBlockEngine() {
        val blockTracker = DnrRuleSpec(
            id = 1,
            priority = 1,
            actionType = DnrActionType.BLOCK,
            urlFilter = "||tracker.example.org^",
            extensionId = "ext_adguard",
            extensionName = "AdGuard"
        )
        val allowSpecific = DnrRuleSpec(
            id = 2,
            priority = 10,
            actionType = DnrActionType.ALLOW,
            urlFilter = "||tracker.example.org/ok.js",
            extensionId = "ext_adguard",
            extensionName = "AdGuard"
        )
        val domainScopedBlock = DnrRuleSpec(
            id = 3,
            priority = 1,
            actionType = DnrActionType.BLOCK,
            requestDomains = setOf("telemetry.vendor.net"),
            initiatorDomains = setOf("news.site"),
            extensionId = "ext_adguard",
            extensionName = "AdGuard"
        )

        val blockedReason = adBlockEngine.shouldBlock(
            requestUrl = "https://sub.tracker.example.org/pixel.gif",
            pageHost = "example.com",
            adBlockEnabled = false, // extension DNR still works independently
            allowlistedHosts = emptySet(),
            extraDnrRules = listOf(blockTracker, allowSpecific)
        )
        assertNotNull(blockedReason)
        assertTrue(blockedReason!!.contains("AdGuard"))

        val allowedReason = adBlockEngine.shouldBlock(
            requestUrl = "https://tracker.example.org/ok.js",
            pageHost = "example.com",
            adBlockEnabled = true,
            allowlistedHosts = emptySet(),
            extraDnrRules = listOf(blockTracker, allowSpecific)
        )
        assertNull(allowedReason)

        assertNotNull(
            adBlockEngine.shouldBlock(
                requestUrl = "https://api.telemetry.vendor.net/ping",
                pageHost = "news.site",
                adBlockEnabled = false,
                allowlistedHosts = emptySet(),
                extraDnrRules = listOf(domainScopedBlock)
            )
        )
        assertNull(
            adBlockEngine.shouldBlock(
                requestUrl = "https://api.telemetry.vendor.net/ping",
                pageHost = "other.site",
                adBlockEnabled = false,
                allowlistedHosts = emptySet(),
                extraDnrRules = listOf(domainScopedBlock)
            )
        )
    }

    @Test
    fun webViewPool_guardsDesktopRedirectPingPongAndVisitedHistoryDuplicates() {
        val pool = com.example.browser.WebViewPool()
        assertTrue(pool.allowDesktopRewrite("t1", "https://mail.google.com/mail/u/0/"))
        assertFalse(pool.allowDesktopRewrite("t1", "https://mail.google.com/mail/u/0/"))

        assertTrue(pool.shouldInjectForVisitedHistory("t1", "https://trickbd.com/post#top"))
        assertFalse(pool.shouldInjectForVisitedHistory("t1", "https://trickbd.com/post#bottom"))
        assertTrue(pool.shouldInjectForVisitedHistory("t1", "https://trickbd.com/next"))
    }

    @Test
    fun speedDial_accountAndWeatherFoldersContainRequestedUrls() {
        val account = com.example.browser.DEFAULT_SPEED_DIAL_FOLDERS.firstOrNull { it.title == "Account" }
        val weather = com.example.browser.DEFAULT_SPEED_DIAL_FOLDERS.firstOrNull { it.title == "Weather" }
        assertNotNull(account)
        assertNotNull(weather)

        val accountUrls = account!!.items.map { it.url }
        assertTrue(accountUrls.contains("https://mail.google.com"))
        assertTrue(accountUrls.contains("https://mail.com/"))
        assertTrue(accountUrls.contains("https://web.whatsapp.com"))
        assertTrue(accountUrls.contains("https://www.facebook.com"))
        assertTrue(accountUrls.contains("https://www.seedr.cc/files"))
        assertTrue(accountUrls.contains("https://my.pcloud.com"))
        assertTrue(accountUrls.contains("https://www.dropbox.com"))
        assertTrue(accountUrls.contains("https://www.multcloud.com"))
        assertTrue(accountUrls.contains("https://mega.nz"))
        assertTrue(accountUrls.contains("https://www.wps.com"))
        assertTrue(accountUrls.contains("https://www.instagram.com"))
        assertTrue(accountUrls.contains("https://x.com"))
        assertTrue(accountUrls.contains("https://eticket.railway.gov.bd"))
        assertTrue(accountUrls.contains("https://bn.quora.com"))
        assertTrue(accountUrls.contains("https://web.telegram.org"))
        assertTrue(accountUrls.contains("https://www.linkedin.com"))
        assertTrue(accountUrls.contains("https://www.paypal.com"))
        assertTrue(
            accountUrls.contains(
                "https://account.xiaomi.com/fe/service/account/profile?cUserId=ZQXXFs-uO2-aPmYr2sRZmyGd_hA&userId=6844467745&_locale=en_US"
            )
        )

        val weatherUrls = weather!!.items.map { it.url }
        assertTrue(weatherUrls.contains("https://earthquakelist.org/bangladesh/"))
        assertTrue(weatherUrls.contains("https://www.yr.no"))
        assertTrue(weatherUrls.contains("https://met.gt.tc/"))
    }

    @Test
    fun webViewPool_duplicateInitialLoadRespectsWindowAndDesktopMode() {
        val pool = com.example.browser.WebViewPool()
        val t0 = 10_000L
        pool.markInitialLoadForTesting(
            tabId = "tab1",
            url = "https://mail.google.com/mail/u/0/",
            desktopMode = true,
            atMs = t0
        )

        // Different desktopMode must NOT swallow an intentional mode switch
        assertFalse(
            pool.consumeDuplicateInitialLoad(
                tabId = "tab1",
                url = "https://mail.google.com/mail/u/0/",
                expectedDesktopMode = false,
                nowMs = t0 + 500L
            )
        )

        // Matching desktopMode within 4s window consumes once and blocks duplicate reload
        assertTrue(
            pool.consumeDuplicateInitialLoad(
                tabId = "tab1",
                url = "https://mail.google.com/mail/u/0/",
                expectedDesktopMode = true,
                nowMs = t0 + 1_500L
            )
        )
        assertFalse(
            pool.consumeDuplicateInitialLoad(
                tabId = "tab1",
                url = "https://mail.google.com/mail/u/0/",
                expectedDesktopMode = true,
                nowMs = t0 + 1_600L
            )
        )
    }

    @Test
    fun webViewPool_desktopRewriteCooldownBlocksQueryAndSubdomainMutations() {
        val pool = com.example.browser.WebViewPool()
        val t0 = 20_000L
        assertTrue(pool.allowDesktopRewrite("t1", "https://www.facebook.com/?next=1", nowMs = t0))
        // Mutated mobile/desktop URL on same registrable domain is blocked within 30s
        assertFalse(pool.allowDesktopRewrite("t1", "https://m.facebook.com/?next=2&ref=ping", nowMs = t0 + 5_000L))

        // Different domain is allowed immediately
        assertTrue(pool.allowDesktopRewrite("t1", "https://x.com/home", nowMs = t0 + 6_000L))

        // Clearing cooldown allows explicit user toggle again
        pool.clearDesktopRewriteCooldown("t1")
        assertTrue(pool.allowDesktopRewrite("t1", "https://x.com/home", nowMs = t0 + 6_500L))
    }

    @Test
    fun webSecurityPolicy_autoUpgradedHostMatchesSubdomainsAcrossTabAndPolicy() {
        com.example.browser.WebSecurityPolicy.clearAutoUpgradedForTesting()
        val pool = com.example.browser.WebViewPool()
        val t0 = 30_000L

        com.example.browser.WebSecurityPolicy.markAutoUpgradedUrl("https://met.gt.tc/", nowMs = t0)
        assertTrue(pool.wasRecentlyAutoUpgradedHost("any_tab", "http://www.met.gt.tc/?i=1", nowMs = t0 + 2_000L))
        assertFalse(pool.wasRecentlyAutoUpgradedHost("any_tab", "http://other-site.org/", nowMs = t0 + 2_000L))
        assertFalse(pool.wasRecentlyAutoUpgradedHost("any_tab", "http://met.gt.tc/", nowMs = t0 + 35_000L))

        com.example.browser.WebSecurityPolicy.clearAutoUpgradedForTesting()
    }

    @Test
    fun webViewPool_rapidReloadCircuitBreakerEntersCompatThenStopsAndResetsOnTouch() {
        val pool = com.example.browser.WebViewPool()
        val t0 = 50_000L

        assertEquals(
            com.example.browser.ReloadLoopAction.ALLOW,
            pool.recordNavigationAndCheckLoop("t1", "https://looping.example.com/a", nowMs = t0)
        )
        assertEquals(
            com.example.browser.ReloadLoopAction.ALLOW,
            pool.recordNavigationAndCheckLoop("t1", "https://m.looping.example.com/b", nowMs = t0 + 300L)
        )
        // 3rd rapid hit enables compat bypass
        assertEquals(
            com.example.browser.ReloadLoopAction.ENABLE_COMPAT_BYPASS,
            pool.recordNavigationAndCheckLoop("t1", "https://looping.example.com/c", nowMs = t0 + 600L)
        )
        assertTrue(pool.isLoopCompatMode("t1", "https://looping.example.com/any", nowMs = t0 + 700L))

        // 4th and 5th stay in compat bypass
        assertEquals(
            com.example.browser.ReloadLoopAction.ENABLE_COMPAT_BYPASS,
            pool.recordNavigationAndCheckLoop("t1", "https://looping.example.com/d", nowMs = t0 + 900L)
        )
        assertEquals(
            com.example.browser.ReloadLoopAction.ENABLE_COMPAT_BYPASS,
            pool.recordNavigationAndCheckLoop("t1", "https://looping.example.com/e", nowMs = t0 + 1_200L)
        )

        // 6th rapid hit trips circuit breaker to stop loop
        assertEquals(
            com.example.browser.ReloadLoopAction.STOP_LOOP,
            pool.recordNavigationAndCheckLoop("t1", "https://looping.example.com/f", nowMs = t0 + 1_500L)
        )

        // User gesture resets guard cleanly
        pool.resetReloadLoopGuard("t1")
        assertFalse(pool.isLoopCompatMode("t1", "https://looping.example.com/any", nowMs = t0 + 1_600L))
        assertEquals(
            com.example.browser.ReloadLoopAction.ALLOW,
            pool.recordNavigationAndCheckLoop("t1", "https://looping.example.com/", nowMs = t0 + 1_650L)
        )
    }

    @Test
    fun extensionRuntimeBus_throttlesRapidTabReloadLoops() {
        val bus = com.example.extensions.ExtensionRuntimeBus
        bus.clearReloadHistoryForTesting()
        val t0 = 100_000L

        assertTrue(bus.allowReloadActiveTab("ext_a", nowMs = t0))
        // Immediate retry under 4s cooldown is rejected
        assertFalse(bus.allowReloadActiveTab("ext_a", nowMs = t0 + 500L))
        assertFalse(bus.allowReloadActiveTab("ext_a", nowMs = t0 + 3_900L))
        // Separate extension is tracked independently
        assertTrue(bus.allowReloadActiveTab("ext_b", nowMs = t0 + 500L))

        // Spaced reloads succeed up to 3 in 20s window
        assertTrue(bus.allowReloadActiveTab("ext_a", nowMs = t0 + 4_500L))
        assertTrue(bus.allowReloadActiveTab("ext_a", nowMs = t0 + 9_000L))
        // 4th reload within 20s window is blocked even if >4s gap
        assertFalse(bus.allowReloadActiveTab("ext_a", nowMs = t0 + 13_500L))
        // Once oldest entry ages past 20s window, reloads are allowed again
        assertTrue(bus.allowReloadActiveTab("ext_a", nowMs = t0 + 21_000L))

        bus.clearReloadHistoryForTesting()
    }

    @Test
    fun webViewPool_separatesTrustedAuthHopsFromMainDomainBurst() {
        val pool = com.example.browser.WebViewPool()
        val t0 = 200_000L

        assertEquals(
            com.example.browser.ReloadLoopAction.ALLOW,
            pool.recordNavigationAndCheckLoop("t_auth", "https://mail.google.com/mail/u/0/", nowMs = t0)
        )
        assertEquals(
            com.example.browser.ReloadLoopAction.ALLOW,
            pool.recordNavigationAndCheckLoop("t_auth", "https://accounts.google.com/v3/signin/identifier", nowMs = t0 + 250L)
        )
        assertEquals(
            com.example.browser.ReloadLoopAction.ALLOW,
            pool.recordNavigationAndCheckLoop("t_auth", "https://mail.google.com/mail/u/0/?auth=1", nowMs = t0 + 500L)
        )
        assertEquals(
            com.example.browser.ReloadLoopAction.ALLOW,
            pool.recordNavigationAndCheckLoop("t_auth", "https://accounts.google.com/ServiceLogin?continue=https://mail.google.com", nowMs = t0 + 750L)
        )

        // Pure loop stuck on accounts.google.com itself still trips STOP_LOOP on 6th rapid hit
        for (i in 1..4) {
            pool.recordNavigationAndCheckLoop(
                "t_auth",
                "https://accounts.google.com/v3/signin/challenge?step=$i",
                nowMs = t0 + 1_000L + i * 200L
            )
        }
        assertEquals(
            com.example.browser.ReloadLoopAction.STOP_LOOP,
            pool.recordNavigationAndCheckLoop(
                "t_auth",
                "https://accounts.google.com/v3/signin/challenge?step=5",
                nowMs = t0 + 2_000L
            )
        )
    }

    @Test
    fun dohHttpTransport_promotesPreferredWorkingEndpoint() {
        val base = listOf(
            "https://1.1.1.1/dns-query",
            "https://1.0.0.1/dns-query",
            "https://8.8.8.8/resolve"
        )
        assertEquals(base, com.example.browser.DohHttpTransport.reorderEndpointsWithPreferred(base, null))
        assertEquals(
            base,
            com.example.browser.DohHttpTransport.reorderEndpointsWithPreferred(base, "https://unknown.example/dns")
        )
        assertEquals(
            listOf(
                "https://8.8.8.8/resolve",
                "https://1.1.1.1/dns-query",
                "https://1.0.0.1/dns-query"
            ),
            com.example.browser.DohHttpTransport.reorderEndpointsWithPreferred(base, "https://8.8.8.8/resolve")
        )
    }

    @Test
    fun browserViewModel_classifiesTimeoutAndConnectivityFailuresForAutoDohRetry() {
        assertTrue(
            com.example.browser.BrowserViewModel.isTimeoutOrConnectivityFailure(
                com.example.browser.WebLoadError(
                    errorCode = -8,
                    description = "net::ERR_TIMED_OUT",
                    failingUrl = "https://trickbd.com/"
                )
            )
        )
        assertTrue(
            com.example.browser.BrowserViewModel.isTimeoutOrConnectivityFailure(
                com.example.browser.WebLoadError(
                    errorCode = -1,
                    description = "net::ERR_CONNECTION_TIMED_OUT",
                    failingUrl = "https://trickbd.com/"
                )
            )
        )
        assertFalse(
            com.example.browser.BrowserViewModel.isTimeoutOrConnectivityFailure(
                com.example.browser.WebLoadError(
                    errorCode = -2,
                    description = "net::ERR_INTERNET_DISCONNECTED",
                    failingUrl = "https://trickbd.com/"
                )
            )
        )
        assertFalse(
            com.example.browser.BrowserViewModel.isTimeoutOrConnectivityFailure(
                com.example.browser.WebLoadError(
                    errorCode = -11,
                    description = "SSL certificate invalid",
                    failingUrl = "https://trickbd.com/",
                    isSecurityError = true
                )
            )
        )
    }

    @Test
    fun webViewPool_keepsMultipleTabsAliveEvenOnLowRam() {
        assertEquals(6, com.example.browser.WebViewPool.computeMaxLiveWebViews(isLowRam = false, backgroundPlay = false))
        assertEquals(8, com.example.browser.WebViewPool.computeMaxLiveWebViews(isLowRam = false, backgroundPlay = true))
        assertEquals(3, com.example.browser.WebViewPool.computeMaxLiveWebViews(isLowRam = true, backgroundPlay = false))
        assertEquals(4, com.example.browser.WebViewPool.computeMaxLiveWebViews(isLowRam = true, backgroundPlay = true))
    }

    @Test
    @Suppress("DEPRECATION")
    fun trimKeepCountForLevel_ignoresUiHiddenAndScalesWithPressure() {
        assertNull(
            com.example.AABrowseApplication.trimKeepCountForLevel(
                android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
            )
        )
        assertNull(
            com.example.AABrowseApplication.trimKeepCountForLevel(
                android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE
            )
        )
        assertNull(
            com.example.AABrowseApplication.trimKeepCountForLevel(
                android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
            )
        )
        assertEquals(
            4,
            com.example.AABrowseApplication.trimKeepCountForLevel(
                android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
            )
        )
        assertEquals(
            2,
            com.example.AABrowseApplication.trimKeepCountForLevel(
                android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE
            )
        )
        assertEquals(
            1,
            com.example.AABrowseApplication.trimKeepCountForLevel(
                android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE
            )
        )
        assertEquals(
            1,
            com.example.AABrowseApplication.trimKeepCountForLevel(
                android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
            )
        )
    }

    @Test
    fun browserViewModel_resolveBackAction_closesChildTabToParentInsteadOfExiting() {
        val childAtStart = com.example.browser.BrowserTab(
            id = "child-1",
            url = "https://accounts.google.com/signin",
            canGoBack = false,
            parentTabId = "parent-1"
        )
        assertEquals(
            com.example.browser.BrowserViewModel.BackNavigationAction.CLOSE_CHILD_TO_PARENT,
            com.example.browser.BrowserViewModel.resolveBackAction(childAtStart, hasParentTab = true)
        )
        assertEquals(
            com.example.browser.BrowserViewModel.BackNavigationAction.GO_HOME,
            com.example.browser.BrowserViewModel.resolveBackAction(childAtStart, hasParentTab = false)
        )
        assertEquals(
            com.example.browser.BrowserViewModel.BackNavigationAction.WEB_GO_BACK,
            com.example.browser.BrowserViewModel.resolveBackAction(childAtStart.copy(canGoBack = true), hasParentTab = true)
        )
        val homeTab = com.example.browser.BrowserTab(
            id = "home-1",
            url = com.example.browser.HOME_URL,
            canGoBack = false
        )
        assertEquals(
            com.example.browser.BrowserViewModel.BackNavigationAction.NONE,
            com.example.browser.BrowserViewModel.resolveBackAction(homeTab, hasParentTab = false)
        )
    }

    @Test
    fun browserViewModel_shouldRemoveAllowlistOnSiteSettingUpsert_preservesPausedSites() {
        assertFalse(
            com.example.browser.BrowserViewModel.shouldRemoveAllowlistOnSiteSettingUpsert(
                prevAllowAds = false,
                newAllowAds = false
            )
        )
        assertFalse(
            com.example.browser.BrowserViewModel.shouldRemoveAllowlistOnSiteSettingUpsert(
                prevAllowAds = true,
                newAllowAds = true
            )
        )
        assertTrue(
            com.example.browser.BrowserViewModel.shouldRemoveAllowlistOnSiteSettingUpsert(
                prevAllowAds = true,
                newAllowAds = false
            )
        )
    }

    @Test
    fun dohTunnelProxy_needsProxy_reflectsProviderAndFallbackState() {
        assertTrue(com.example.browser.DohTunnelProxy.needsProxy(com.example.data.prefs.DnsProvider.CLOUDFLARE))
        assertTrue(com.example.browser.DohTunnelProxy.needsProxy(com.example.data.prefs.DnsProvider.ADGUARD))
        com.example.browser.DohHttpTransport.enableFallbackForHost("trickbd.com")
        assertTrue(com.example.browser.DohHttpTransport.hasAnyFallbackHost())
        assertTrue(com.example.browser.DohHttpTransport.isFallbackEnabledForHost("www.trickbd.com"))
        assertTrue(com.example.browser.DohTunnelProxy.needsProxy(com.example.data.prefs.DnsProvider.SYSTEM))
    }

    @Test
    fun hiddenLinkGuard_sameSiteMatchesGmailAndGoogleAccounts() {
        assertTrue(
            com.example.browser.HiddenLinkGuard.sameSiteRegistrableDomain(
                "mail.google.com",
                "accounts.google.com"
            )
        )
        assertTrue(
            com.example.browser.WebSecurityPolicy.isTrustedAuthUrl("https://accounts.google.com/v3/signin/identifier")
        )
    }

    @Test
    fun webViewPool_cloudflareChallengeAllowsTurnstileReloadsAndClearsOnDomainChange() {
        val pool = com.example.browser.WebViewPool()
        val t0 = 100_000L

        pool.markCloudflareChallengeActive("cf_tab", "https://southfreak.homes/", nowMs = t0)
        assertTrue(pool.isCloudflareChallengeActive("cf_tab", nowMs = t0 + 1_000L))

        // Turnstile challenge hops on the same site must not trip the 6-hit STOP_LOOP breaker
        for (i in 1..10) {
            val action = pool.recordNavigationAndCheckLoop(
                tabId = "cf_tab",
                url = "https://southfreak.homes/?__cf_chl_rt_tk=token$i",
                nowMs = t0 + i * 300L
            )
            assertTrue(action != com.example.browser.ReloadLoopAction.STOP_LOOP)
        }

        // Navigating to a subresource or same domain preserves challenge state, while another site clears it
        pool.clearCloudflareChallengeIfDifferentDomain("cf_tab", "https://challenges.cloudflare.com/turnstile/v0/api.js")
        assertTrue(pool.isCloudflareChallengeActive("cf_tab", nowMs = t0 + 3_500L))

        pool.clearCloudflareChallengeIfDifferentDomain("cf_tab", "https://wikipedia.org/")
        assertFalse(pool.isCloudflareChallengeActive("cf_tab", nowMs = t0 + 3_600L))
    }

    @Test
    fun adBlockAndDoh_exemptCloudflareInsightsSubdomainsAndChallengeAssets() {
        val engine = AdBlockEngine()
        assertNull(
            engine.shouldBlock(
                requestUrl = "https://static.cloudflareinsights.com/beacon.min.js",
                pageHost = "southfreak.homes",
                adBlockEnabled = true,
                allowlistedHosts = emptySet(),
                extraBlockedPatterns = listOf("cloudflare", "beacon")
            )
        )
        assertFalse(
            com.example.browser.DohHttpTransport.shouldUseDohForRequest(
                dnsProvider = com.example.data.prefs.DnsProvider.CLOUDFLARE,
                host = "static.cloudflareinsights.com",
                method = "GET",
                hasRangeHeader = false,
                fallbackHosts = emptySet()
            )
        )
        assertFalse(
            com.example.browser.DohHttpTransport.shouldUseDohForRequest(
                dnsProvider = com.example.data.prefs.DnsProvider.CLOUDFLARE,
                host = "dash.cloudflare.com",
                method = "GET",
                hasRangeHeader = false,
                fallbackHosts = emptySet()
            )
        )
    }

    @Test
    fun backgroundMedia_ordinaryWebsitesNeverTriggerNotificationOrBackgroundKeepAlive() {
        val homeTab = com.example.browser.BrowserTab(id = "home", url = com.example.browser.HOME_URL, title = "Home")
        val ordinarySite = com.example.browser.BrowserTab(id = "site-1", url = "https://trickbd.com/", title = "TrickBD")
        val tabs = listOf(homeTab, ordinarySite)

        // Ordinary websites without active/paused media must NEVER resolve a notification target
        assertNull(
            com.example.browser.resolveActiveMediaNotificationTarget(
                tabs = tabs,
                playingMediaTabIds = emptySet(),
                pausedMediaTabId = null
            )
        )

        // Even with backgroundPlayEnabled = true, non-media websites must NOT be kept alive in background
        assertFalse(
            com.example.browser.shouldKeepWebViewAliveInBackground(
                tabId = "site-1",
                backgroundPlayEnabled = true,
                activeMediaTabId = null
            )
        )
    }

    @Test
    fun backgroundMedia_playingOrPausedMediaTabShowsNotificationAndExcludesNonMediaTabs() {
        val homeTab = com.example.browser.BrowserTab(id = "home", url = com.example.browser.HOME_URL, title = "Home")
        val ordinarySite = com.example.browser.BrowserTab(id = "site-1", url = "https://trickbd.com/", title = "TrickBD")
        val videoTab = com.example.browser.BrowserTab(id = "vid-1", url = "https://m.youtube.com/watch?v=abc", title = "Music Video")
        val crashedTab = com.example.browser.BrowserTab(id = "vid-2", url = "https://audio.example/track", title = "Audio", hasRenderCrash = true)
        val tabs = listOf(homeTab, ordinarySite, videoTab, crashedTab)

        // Playing video/audio tab resolves with isPlaying = true
        val playingTarget = com.example.browser.resolveActiveMediaNotificationTarget(
            tabs = tabs,
            playingMediaTabIds = setOf("vid-1"),
            pausedMediaTabId = null
        )
        assertEquals("vid-1", playingTarget?.tab?.id)
        assertTrue(playingTarget?.isPlaying == true)

        // Paused video/audio tab (e.g. from notification control) resolves with isPlaying = false
        val pausedTarget = com.example.browser.resolveActiveMediaNotificationTarget(
            tabs = tabs,
            playingMediaTabIds = emptySet(),
            pausedMediaTabId = "vid-1"
        )
        assertEquals("vid-1", pausedTarget?.tab?.id)
        assertFalse(pausedTarget?.isPlaying == true)

        // Home and crashed tabs are always excluded even if referenced
        assertNull(
            com.example.browser.resolveActiveMediaNotificationTarget(
                tabs = tabs,
                playingMediaTabIds = setOf("home", "vid-2"),
                pausedMediaTabId = "home"
            )
        )

        // Only the active media tab stays alive in background when background play is enabled
        assertTrue(
            com.example.browser.shouldKeepWebViewAliveInBackground(
                tabId = "vid-1",
                backgroundPlayEnabled = true,
                activeMediaTabId = "vid-1"
            )
        )
        assertFalse(
            com.example.browser.shouldKeepWebViewAliveInBackground(
                tabId = "site-1",
                backgroundPlayEnabled = true,
                activeMediaTabId = "vid-1"
            )
        )
        assertFalse(
            com.example.browser.shouldKeepWebViewAliveInBackground(
                tabId = "vid-1",
                backgroundPlayEnabled = false,
                activeMediaTabId = "vid-1"
            )
        )
    }

    @Test
    fun webViewPool_clearMediaTab_clearsMatchingTabOnly() {
        val pool = com.example.browser.WebViewPool()
        pool.markMediaTabActive("vid-1")
        assertEquals("vid-1", pool.getLastMediaTabId())

        pool.clearMediaTab("other-tab")
        assertEquals("vid-1", pool.getLastMediaTabId())

        pool.clearMediaTab("vid-1")
        assertNull(pool.getLastMediaTabId())

        pool.markMediaTabActive("vid-2")
        pool.clearMediaTab(null)
        assertNull(pool.getLastMediaTabId())
    }

    @Test
    fun cloudflareChallenge_titleAndDomGuards_detectChallengeAndExemptTurnstile() {
        assertTrue(com.example.browser.isCloudflareChallengeTitle("Just a moment..."))
        assertTrue(com.example.browser.isCloudflareChallengeTitle("Attention Required! | Cloudflare"))
        assertTrue(com.example.browser.isCloudflareChallengeTitle("One more step"))
        assertTrue(com.example.browser.isCloudflareChallengeTitle("Verify you are human"))
        assertTrue(com.example.browser.isCloudflareChallengeTitle("Checking your browser before accessing"))
        assertTrue(com.example.browser.isCloudflareChallengeTitle("Security Check"))
        assertFalse(com.example.browser.isCloudflareChallengeTitle("TrickBD"))
        assertFalse(com.example.browser.isCloudflareChallengeTitle("southfreak.homes"))
        assertFalse(com.example.browser.isCloudflareChallengeTitle(""))
        assertFalse(com.example.browser.isCloudflareChallengeTitle(null))

        val adBlockCssJs = AdBlockEngine().buildCosmeticFilterScript(emptyList())
        assertTrue(adBlockCssJs.contains("challenges.cloudflare.com"))
        assertTrue(adBlockCssJs.contains("/cdn-cgi/challenge-platform/"))
        assertTrue(adBlockCssJs.contains("challenge-form"))
        // Generic /cdn-cgi/ scripts (like email-decode.min.js) and normal pages with embedded Turnstile must not disable AdBlock CSS
        assertFalse(adBlockCssJs.contains("script[src*=\"/cdn-cgi/\"]"))
        assertFalse(adBlockCssJs.contains("turnstile-wrapper"))

        assertTrue(com.example.browser.CF_DOM_PROBE_JS.contains("challenges.cloudflare.com"))
        assertTrue(com.example.browser.CF_DOM_PROBE_JS.contains("/cdn-cgi/challenge-platform/"))
        assertTrue(com.example.browser.CF_DOM_PROBE_JS.contains("Verifying you are human"))
        // Embedded Turnstile on a normal site must NOT abort all page features via CF_DOM_PROBE_JS
        assertFalse(com.example.browser.CF_DOM_PROBE_JS.contains("window.turnstile"))
        assertFalse(com.example.browser.CF_DOM_PROBE_JS.contains("script[src*=\"/cdn-cgi/\"]"))

        assertTrue(com.example.browser.RESTORE_CF_CLEAN_ENV_JS.contains("__aaOrigWinOpen"))
        assertTrue(com.example.browser.RESTORE_CF_CLEAN_ENV_JS.contains("__aaOrigAnchorClick"))
        assertTrue(com.example.browser.RESTORE_CF_CLEAN_ENV_JS.contains("__aaOrigMediaPlay"))
        assertTrue(com.example.browser.RESTORE_CF_CLEAN_ENV_JS.contains("__aaOrigMediaPause"))
        assertTrue(com.example.browser.RESTORE_CF_CLEAN_ENV_JS.contains("__aaMediaPollTimer"))
        assertTrue(com.example.browser.RESTORE_CF_CLEAN_ENV_JS.contains("__aaLoginMo"))
        assertTrue(com.example.browser.RESTORE_CF_CLEAN_ENV_JS.contains("__aaDspMo"))
        assertTrue(com.example.browser.RESTORE_CF_CLEAN_ENV_JS.contains("aa-browse-adblock-css"))

        assertTrue(com.example.browser.MEDIA_PLAYBACK_WATCHER_JS.contains("isCfPage()"))
        assertTrue(com.example.browser.MEDIA_PLAYBACK_WATCHER_JS.contains("__aaOrigMediaPlay"))
        assertTrue(com.example.browser.MEDIA_PLAYBACK_WATCHER_JS.contains("ensureMediaPollTimer"))

        assertTrue(com.example.browser.HIDDEN_LINK_GUARD_JS.contains("__aaOrigWinOpen"))
        assertTrue(com.example.browser.HIDDEN_LINK_GUARD_JS.contains("__aaOrigAnchorClick"))
        assertTrue(com.example.browser.HIDDEN_LINK_GUARD_JS.contains("isTurnstileElement"))
        assertTrue(com.example.browser.HIDDEN_LINK_GUARD_JS.contains("isCloudflareChallengeUrlStr"))
        assertTrue(com.example.browser.HIDDEN_LINK_GUARD_JS.contains(".cf-turnstile"))
        assertTrue(com.example.browser.HIDDEN_LINK_GUARD_JS.contains("#turnstile-wrapper"))

        val bgJs = com.example.browser.buildBackgroundPlayJs(enabled = true, inBackground = false)
        assertTrue(bgJs.contains("isCfPage()"))
        assertTrue(bgJs.contains("isCfWidgetPresent()"))
        assertTrue(bgJs.contains("window.turnstile"))
        assertTrue(bgJs.contains("__aaOrigDocTouched"))
        assertTrue(bgJs.contains("__aaOrigMediaPause"))
    }

    @Test
    fun resolvePopupDisposition_routesGmailSignInOtherPopupsAndHiddenLinksSafely() {
        val cleanGmailTap = com.example.browser.TapTargetSnapshot(
            mainUrl = "https://workspace.google.com/intl/en-US/gmail/",
            isTrap = false,
            capturedAtMs = 1_000L
        )
        assertEquals(
            com.example.browser.PopupDisposition.TRUSTED_AUTH_OVERLAY,
            com.example.browser.resolvePopupDisposition(
                popupUrl = "https://accounts.google.com/v3/signin/identifier?continue=https://mail.google.com/",
                recentTap = cleanGmailTap
            )
        )
        assertEquals(
            com.example.browser.PopupDisposition.TRUSTED_AUTH_OVERLAY,
            com.example.browser.resolvePopupDisposition(
                popupUrl = "https://accounts.google.com/o/oauth2/v2/auth",
                recentTap = null
            )
        )

        val trapTap = com.example.browser.TapTargetSnapshot(
            mainUrl = "https://example.com/watch",
            isTrap = true,
            capturedAtMs = 1_000L
        )
        assertEquals(
            com.example.browser.PopupDisposition.PROMPT_HIDDEN_LINK,
            com.example.browser.resolvePopupDisposition(
                popupUrl = "https://accounts.google.com/o/oauth2/v2/auth",
                recentTap = trapTap
            )
        )

        assertEquals(
            com.example.browser.PopupDisposition.OPEN_NEW_TAB,
            com.example.browser.resolvePopupDisposition(
                popupUrl = "https://mail.google.com/mail/u/0/#inbox",
                recentTap = cleanGmailTap
            )
        )
        assertEquals(
            com.example.browser.PopupDisposition.OPEN_NEW_TAB,
            com.example.browser.resolvePopupDisposition(
                popupUrl = "https://workspace.google.com/gmail/",
                recentTap = null
            )
        )
        assertEquals(
            com.example.browser.PopupDisposition.OPEN_NEW_TAB,
            com.example.browser.resolvePopupDisposition(
                popupUrl = "https://example.com/article?ref=share",
                recentTap = com.example.browser.TapTargetSnapshot(
                    mainUrl = "https://example.com/article",
                    isTrap = false,
                    capturedAtMs = 1_000L
                )
            )
        )
        assertEquals(
            com.example.browser.PopupDisposition.PROMPT_HIDDEN_LINK,
            com.example.browser.resolvePopupDisposition(
                popupUrl = "https://promo.unknown-ad.example/offer",
                recentTap = com.example.browser.TapTargetSnapshot(
                    mainUrl = "https://example.com/article",
                    isTrap = false,
                    capturedAtMs = 1_000L
                )
            )
        )
        assertEquals(
            com.example.browser.PopupDisposition.IGNORE,
            com.example.browser.resolvePopupDisposition(popupUrl = "about:blank", recentTap = null)
        )
        assertEquals(
            com.example.browser.PopupDisposition.IGNORE,
            com.example.browser.resolvePopupDisposition(popupUrl = "mailto:support@example.com", recentTap = null)
        )
        assertFalse(
            com.example.browser.WebSecurityPolicy.shouldBlockSchemeNavigation(
                targetUrl = "https://accounts.google.com/v3/signin/identifier",
                currentPageUrl = "https://mail.google.com/",
                isAppInitiatedLoad = false
            )
        )
    }

    @Test
    fun cloudflareMobileFallback_triggersCompatDropsDesktopUaAndStopsInfiniteReloads() {
        val pool = com.example.browser.WebViewPool()
        val t0 = 500_000L

        pool.markCloudflareChallengeActive("cf_desk", "https://protected.example/", nowMs = t0)
        assertFalse(pool.isCloudflareMobileFallbackActive("cf_desk", "https://protected.example/", nowMs = t0))

        // First 3 CF challenge retries stay ALLOW; 4th triggers ENABLE_COMPAT_BYPASS & mobile fallback
        assertEquals(
            com.example.browser.ReloadLoopAction.ALLOW,
            pool.recordNavigationAndCheckLoop("cf_desk", "https://protected.example/?__cf_chl_tk=1", nowMs = t0 + 1_000L)
        )
        assertEquals(
            com.example.browser.ReloadLoopAction.ALLOW,
            pool.recordNavigationAndCheckLoop("cf_desk", "https://protected.example/?__cf_chl_tk=2", nowMs = t0 + 2_500L)
        )
        assertEquals(
            com.example.browser.ReloadLoopAction.ALLOW,
            pool.recordNavigationAndCheckLoop("cf_desk", "https://protected.example/?__cf_chl_tk=3", nowMs = t0 + 4_000L)
        )
        assertEquals(
            com.example.browser.ReloadLoopAction.ENABLE_COMPAT_BYPASS,
            pool.recordNavigationAndCheckLoop("cf_desk", "https://protected.example/?__cf_chl_tk=4", nowMs = t0 + 5_500L)
        )
        assertTrue(pool.isCloudflareMobileFallbackActive("cf_desk", "https://protected.example/", nowMs = t0 + 5_600L))
        assertTrue(pool.isCloudflareMobileFallbackActive("cf_desk", "https://challenges.cloudflare.com/turnstile/v0/api.js", nowMs = t0 + 5_600L))
        assertFalse(pool.isCloudflareMobileFallbackActive("cf_desk", "https://other-site.org/", nowMs = t0 + 5_600L))

        val defaultAndroidUa = "Mozilla/5.0 (Linux; Android 14; Pixel 8; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/133.0.0.0 Mobile Safari/537.36"
        val normalDesktop = com.example.browser.resolveEffectiveUserAgent(
            defaultUa = defaultAndroidUa,
            isDesktopMode = true,
            forceMobileAuthProfile = false,
            useRealChromeProfile = false,
            forceMobileCloudflareFallback = false
        )
        assertTrue(normalDesktop.useDesktopUa)
        assertTrue(normalDesktop.targetUserAgent.contains("X11; Linux x86_64"))

        val cfFallbackSelection = com.example.browser.resolveEffectiveUserAgent(
            defaultUa = defaultAndroidUa,
            isDesktopMode = true,
            forceMobileAuthProfile = false,
            useRealChromeProfile = false,
            forceMobileCloudflareFallback = true
        )
        assertFalse(cfFallbackSelection.useDesktopUa)
        assertTrue(cfFallbackSelection.targetUserAgent.contains("Android"))
        assertFalse(cfFallbackSelection.targetUserAgent.contains("; wv"))

        // Continued CF retries up to 11 stay compat-bypassed, and the 12th within 25s trips STOP_LOOP + cooldown
        for (i in 5..11) {
            assertEquals(
                com.example.browser.ReloadLoopAction.ENABLE_COMPAT_BYPASS,
                pool.recordNavigationAndCheckLoop(
                    "cf_desk",
                    "https://protected.example/?__cf_chl_tk=$i",
                    nowMs = t0 + 6_000L + (i - 4) * 1_500L
                )
            )
        }
        assertEquals(
            com.example.browser.ReloadLoopAction.STOP_LOOP,
            pool.recordNavigationAndCheckLoop("cf_desk", "https://protected.example/?__cf_chl_tk=12", nowMs = t0 + 18_000L)
        )
        // Circuit remains open during cooldown even on a single subsequent retry
        assertEquals(
            com.example.browser.ReloadLoopAction.STOP_LOOP,
            pool.recordNavigationAndCheckLoop("cf_desk", "https://protected.example/?__cf_chl_tk=13", nowMs = t0 + 25_000L)
        )

        pool.clearCloudflareMobileFallback("cf_desk")
        assertFalse(pool.isCloudflareMobileFallbackActive("cf_desk", "https://protected.example/", nowMs = t0 + 25_100L))
    }

    @Test
    fun desktopModeAndBackgroundScripts_preserveTurnstileIntegrity() {
        assertTrue(com.example.browser.DESKTOP_MODE_JS.contains("__aaDesktopViewportApplied"))
        assertTrue(com.example.browser.DESKTOP_MODE_JS.contains("window.turnstile"))
        assertTrue(com.example.browser.DESKTOP_MODE_JS.contains("cf-chl-widget-"))
        assertFalse(com.example.browser.DESKTOP_MODE_JS.contains("MutationObserver"))

        assertTrue(com.example.browser.RESTORE_CF_CLEAN_ENV_JS.contains("__aaDesktopViewportApplied"))
        assertTrue(com.example.browser.HIDDEN_LINK_GUARD_JS.contains("cf-chl-widget-"))
        assertTrue(com.example.browser.HIDDEN_LINK_GUARD_JS.contains("data-sitekey^=\"0x4\""))

        val bgJs = com.example.browser.buildBackgroundPlayJs(enabled = true, inBackground = false)
        assertTrue(bgJs.contains("ensureDocVisibilityShield"))
        assertTrue(bgJs.contains("restoreDocVisibilityShield"))
        assertTrue(bgJs.contains("if (window.__aaBgPlay && window.__aaInBg && window.__aaHasBgMedia() && !isCfWidgetPresent())"))
        assertTrue(bgJs.contains("__aaShadowScanAt"))
    }

    @Test
    fun webViewPool_rendererAutoRecoveryHandlesOsKillsWithoutCrashLoop() {
        val pool = com.example.browser.WebViewPool()
        val t0 = 200_000L

        // Genuine renderer crash (didCrash = true) must immediately show crash recovery UI
        assertFalse(pool.shouldAutoRecoverFromRendererExit("tab_a", didCrash = true, nowMs = t0))

        // First non-crash OS kill (code -1, didCrash = false) auto-recovers
        assertTrue(pool.shouldAutoRecoverFromRendererExit("tab_b", didCrash = false, nowMs = t0))
        // Repeated kill within 15s falls back to crash recovery UI to avoid a loop
        assertFalse(pool.shouldAutoRecoverFromRendererExit("tab_b", didCrash = false, nowMs = t0 + 5_000L))
        // After cooldown (> 15s), auto-recovery is permitted again
        assertTrue(pool.shouldAutoRecoverFromRendererExit("tab_b", didCrash = false, nowMs = t0 + 25_000L))

        // Pending foreground restore flag is consumed once
        pool.markPendingForegroundRestore("tab_b")
        assertTrue(pool.consumePendingForegroundRestore("tab_b"))
        assertFalse(pool.consumePendingForegroundRestore("tab_b"))
    }

    @Test
    fun variationsSeedSanitizer_cleansCorruptOrUnsignedSeedsWithoutTouchingWebData() {
        val tempDir = kotlin.io.path.createTempDirectory("aa_wv_seed_test").toFile()
        try {
            val seedFile = java.io.File(tempDir, "variations_seed")
            val newSeedFile = java.io.File(tempDir, "variations_seed_new")
            val stampFile = java.io.File(tempDir, "variations_seed_stamp")
            val cookiesFile = java.io.File(tempDir, "Cookies")

            cookiesFile.writeText("cookie_db_bytes")

            // 1. Empty or signature-less seed files should be removed
            seedFile.writeBytes(byteArrayOf(0x2A, 0x03, 0x01, 0x02, 0x03)) // field 5 (seed_data), no field 1 signature
            newSeedFile.writeBytes(ByteArray(0))
            stampFile.writeBytes(byteArrayOf(0x01, 0x02))

            AABrowseApplication.sanitizeCorruptVariationsSeeds(tempDir)

            assertFalse(seedFile.exists())
            assertFalse(newSeedFile.exists())
            assertFalse(stampFile.exists())
            assertTrue(cookiesFile.exists())

            // 2. Valid signed AwVariationsSeed proto (field 1 signature + field 5 seed_data) is preserved
            val validSignedProto = byteArrayOf(
                0x0A, 0x04, 's'.code.toByte(), 'i'.code.toByte(), 'g'.code.toByte(), '1'.code.toByte(),
                0x2A, 0x02, 0x1F, 0x8B.toByte()
            )
            seedFile.writeBytes(validSignedProto)
            stampFile.writeBytes(byteArrayOf(0x08, 0x01))

            AABrowseApplication.sanitizeCorruptVariationsSeeds(tempDir)

            assertTrue(seedFile.exists())
            assertTrue(stampFile.exists())
            assertTrue(cookiesFile.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun desktopGoogleMail_preservesDesktopUaAcrossAuthAndBreaksCrossDomainReloadLoops() {
        assertTrue(com.example.browser.WebSecurityPolicy.isGoogleMailUrl("https://mail.google.com/mail/u/0/"))
        assertTrue(com.example.browser.WebSecurityPolicy.isGoogleMailUrl("https://www.gmail.com/"))
        assertFalse(com.example.browser.WebSecurityPolicy.isGoogleMailUrl("https://accounts.google.com/"))

        val mailAuthUrl =
            "https://accounts.google.com/v3/signin/identifier?service=mail&continue=https%3A%2F%2Fmail.google.com%2Fmail%2F"
        assertTrue(com.example.browser.WebSecurityPolicy.isGoogleMailAuthContinueUrl(mailAuthUrl))
        assertFalse(
            com.example.browser.WebSecurityPolicy.isGoogleMailAuthContinueUrl(
                "https://accounts.google.com/v3/signin/identifier?continue=https%3A%2F%2Fyoutube.com%2F"
            )
        )

        val defaultAndroidUa =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/133.0.0.0 Mobile Safari/537.36"
        val mailAuthDesktopUa = com.example.browser.resolveEffectiveUserAgent(
            defaultUa = defaultAndroidUa,
            isDesktopMode = true,
            forceMobileAuthProfile = true,
            useRealChromeProfile = true,
            allowDesktopForGoogleAuth = true
        )
        assertTrue(mailAuthDesktopUa.useDesktopUa)
        assertTrue(mailAuthDesktopUa.targetUserAgent.contains("X11; Linux x86_64"))

        val regularAuthMobileUa = com.example.browser.resolveEffectiveUserAgent(
            defaultUa = defaultAndroidUa,
            isDesktopMode = true,
            forceMobileAuthProfile = true,
            useRealChromeProfile = true,
            allowDesktopForGoogleAuth = false
        )
        assertFalse(regularAuthMobileUa.useDesktopUa)
        assertTrue(regularAuthMobileUa.targetUserAgent.contains("Android"))

        val pool = com.example.browser.WebViewPool()
        val t0 = 700_000L

        pool.syncDesktopGoogleMailSession("gmail_tab", "https://mail.google.com/mail/u/0/", desktopRequested = true, nowMs = t0)
        assertTrue(pool.isDesktopGoogleMailSessionActive("gmail_tab", nowMs = t0 + 1_000L))
        // Session persists on follow-up accounts.google.com steps
        pool.syncDesktopGoogleMailSession("gmail_tab", "https://accounts.google.com/v3/signin/challenge/pwd", desktopRequested = true, nowMs = t0 + 2_000L)
        assertTrue(pool.isDesktopGoogleMailSessionActive("gmail_tab", nowMs = t0 + 2_500L))
        // Clears when navigating to unrelated external site
        pool.syncDesktopGoogleMailSession("gmail_tab", "https://example.org/", desktopRequested = true, nowMs = t0 + 3_000L)
        assertFalse(pool.isDesktopGoogleMailSessionActive("gmail_tab", nowMs = t0 + 3_000L))

        // Cross-domain Gmail <-> Google Auth loop detection: hops 1..5 ALLOW, hop 6 ENABLE_COMPAT_BYPASS, hop 12 STOP_LOOP
        val loopUrls = listOf(
            "https://mail.google.com/mail/u/0/",
            "https://accounts.google.com/v3/signin/identifier?service=mail",
            "https://mail.google.com/mail/u/0/?authuser=0",
            "https://accounts.google.com/InteractiveLogin?service=mail",
            "https://mail.google.com/mail/u/0/#inbox"
        )
        loopUrls.forEachIndexed { idx, u ->
            assertEquals(
                com.example.browser.ReloadLoopAction.ALLOW,
                pool.recordNavigationAndCheckLoop("gmail_loop", u, nowMs = t0 + idx * 500L)
            )
            assertFalse(pool.isDesktopLoopMobileFallbackActive("gmail_loop", u, nowMs = t0 + idx * 500L))
        }
        assertEquals(
            com.example.browser.ReloadLoopAction.ENABLE_COMPAT_BYPASS,
            pool.recordNavigationAndCheckLoop(
                "gmail_loop",
                "https://accounts.google.com/CheckCookie?service=mail",
                nowMs = t0 + 2_500L
            )
        )
        assertTrue(pool.isDesktopLoopMobileFallbackActive("gmail_loop", "https://mail.google.com/mail/u/0/", nowMs = t0 + 2_600L))
        assertTrue(pool.isDesktopLoopMobileFallbackActive("gmail_loop", "https://accounts.google.com/", nowMs = t0 + 2_600L))

        for (hop in 7..11) {
            val u = if (hop % 2 == 1) "https://mail.google.com/mail/u/0/" else "https://accounts.google.com/v3/signin"
            assertEquals(
                com.example.browser.ReloadLoopAction.ENABLE_COMPAT_BYPASS,
                pool.recordNavigationAndCheckLoop("gmail_loop", u, nowMs = t0 + hop * 500L)
            )
        }
        assertEquals(
            com.example.browser.ReloadLoopAction.STOP_LOOP,
            pool.recordNavigationAndCheckLoop("gmail_loop", "https://accounts.google.com/v3/signin", nowMs = t0 + 6_500L)
        )
        pool.clearDesktopLoopMobileFallback("gmail_loop")
        assertFalse(pool.isDesktopLoopMobileFallbackActive("gmail_loop", "https://mail.google.com/", nowMs = t0 + 6_600L))

        val engine = com.example.adblock.AdBlockEngine()
        assertNull(
            engine.shouldBlock(
                requestUrl = "https://mail.google.com/mail/u/0/log?fmt=1",
                pageHost = "mail.google.com",
                adBlockEnabled = true,
                allowlistedHosts = emptySet(),
                extraBlockedPatterns = listOf("/log?", "pagead")
            )
        )
    }

    @Test
    fun cloudflareTurnstileAndOneShotFallback_preserveCleanEnvAndThrottleRestores() {
        assertEquals(
            "https://example.com/login?foo=1#top",
            com.example.browser.stripCloudflareChallengeQueryParams(
                "https://example.com/login?foo=1&__cf_chl_tk=abc&__cf_chl_rt_tk=def#top"
            )
        )
        assertEquals(
            "https://example.com/",
            com.example.browser.stripCloudflareChallengeQueryParams(
                "https://example.com/?__cf_chl_tk=abc"
            )
        )
        assertEquals(
            "https://example.com/page?a=1&b=2",
            com.example.browser.stripCloudflareChallengeQueryParams(
                "https://example.com/page?a=1&b=2"
            )
        )

        val pool = com.example.browser.WebViewPool()
        val t0 = 900_000L

        pool.markCloudflareWidgetActive("cf_tab", "https://portal.example.com/login", nowMs = t0)
        assertTrue(pool.isCloudflareWidgetActive("cf_tab", "https://portal.example.com/login", nowMs = t0 + 1_000L))
        assertTrue(pool.isCloudflareWidgetActive("cf_tab", "https://challenges.cloudflare.com/turnstile/v0/api.js", nowMs = t0 + 1_000L))
        assertFalse(pool.isCloudflareWidgetActive("cf_tab", "https://unrelated.org/", nowMs = t0 + 1_000L))
        assertFalse(pool.isCloudflareWidgetActive("cf_tab", "https://portal.example.com/login", nowMs = t0 + 130_000L))

        assertTrue(pool.consumeOneShotCfMobileReload("cf_tab", "https://portal.example.com/login", nowMs = t0))
        assertFalse(pool.consumeOneShotCfMobileReload("cf_tab", "https://portal.example.com/login", nowMs = t0 + 10_000L))
        assertTrue(pool.consumeOneShotCfMobileReload("cf_tab", "https://portal.example.com/login", nowMs = t0 + 65_000L))

        assertTrue(pool.tryConsumeCfCleanEnvRestore("cf_tab", nowMs = t0))
        assertFalse(pool.tryConsumeCfCleanEnvRestore("cf_tab", nowMs = t0 + 500L))
        assertTrue(pool.tryConsumeCfCleanEnvRestore("cf_tab", nowMs = t0 + 2_000L))
        pool.resetCfCleanEnvRestoreThrottle("cf_tab")
        assertTrue(pool.tryConsumeCfCleanEnvRestore("cf_tab", nowMs = t0 + 2_100L))

        assertTrue(com.example.browser.CF_WIDGET_PROBE_JS.contains("window.turnstile"))
        assertTrue(com.example.browser.CF_WIDGET_PROBE_JS.contains("challenges.cloudflare.com"))
        assertFalse(com.example.browser.CF_DOM_PROBE_JS.contains("window.turnstile"))
        assertTrue(com.example.browser.RESTORE_CF_CLEAN_ENV_JS.contains("needsRestore"))
    }

    @Test
    fun popupDisposition_routesGmailSignInToTrustedAuthOverlayAndPreventsTrapBypass() {
        val gmailSignInTap = com.example.browser.TapTargetSnapshot(
            mainUrl = "https://accounts.google.com/v3/signin/identifier?service=mail",
            isTrap = false,
            capturedAtMs = 1_000L
        )
        assertEquals(
            com.example.browser.PopupDisposition.TRUSTED_AUTH_OVERLAY,
            com.example.browser.resolvePopupDisposition(
                "https://accounts.google.com/v3/signin/identifier?service=mail",
                gmailSignInTap
            )
        )
        assertEquals(
            com.example.browser.PopupDisposition.TRUSTED_AUTH_OVERLAY,
            com.example.browser.resolvePopupDisposition(
                "https://accounts.google.com/InteractiveLogin",
                null
            )
        )
        assertEquals(
            com.example.browser.PopupDisposition.OPEN_NEW_TAB,
            com.example.browser.resolvePopupDisposition(
                "https://mail.google.com/mail/u/0/#inbox",
                com.example.browser.TapTargetSnapshot(mainUrl = null, isTrap = false, capturedAtMs = 1_000L)
            )
        )
        assertEquals(
            com.example.browser.PopupDisposition.OPEN_NEW_TAB,
            com.example.browser.resolvePopupDisposition(
                "https://workspace.google.com/gmail/",
                null
            )
        )
        // Trap taps should never silently launch a trusted overlay or Google tab
        val trapTap = com.example.browser.TapTargetSnapshot(
            mainUrl = "https://example.com/",
            isTrap = true,
            capturedAtMs = 1_000L
        )
        assertEquals(
            com.example.browser.PopupDisposition.PROMPT_HIDDEN_LINK,
            com.example.browser.resolvePopupDisposition(
                "https://accounts.google.com/v3/signin/identifier",
                trapTap
            )
        )
        assertEquals(
            com.example.browser.PopupDisposition.IGNORE,
            com.example.browser.resolvePopupDisposition("about:blank", null)
        )
    }
}


