package com.example

import com.example.adblock.AdBlockEngine
import com.example.browser.ResourceCategory
import com.example.browser.SuggestionSource
import com.example.browser.classifyResourceUrl
import com.example.browser.computeOmniboxSuggestions
import com.example.data.local.BookmarkEntity
import com.example.data.local.CustomAdRuleEntity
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
        assertEquals("eimadpbcbfnmbkopoojfekhnkhdbieeh", ChromeExtensionManager.extractChromeExtensionId("EIMADPBCBFNMBKOPOOJFEKHNKHDBIEEH"))
        assertNull(ChromeExtensionManager.extractChromeExtensionId("https://example.com/not-an-extension"))
        assertTrue(ChromeExtensionManager.isChromeWebStoreUrl(url))
        assertFalse(ChromeExtensionManager.isChromeWebStoreUrl("https://github.com"))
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
        assertTrue(defaults.showNavHome)
        assertTrue(defaults.showNavDownload)
        assertTrue(defaults.desktopModeDefault)
        assertTrue(com.example.browser.BrowserTab().isDesktopMode)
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
    fun appIconManager_mapsAllEffectsToUniqueAliasesAndMipmaps() {
        val aliases = BrowserIconEffect.entries.map { com.example.browser.AppIconManager.aliasClassNameFor(it) }
        val mipmaps = BrowserIconEffect.entries.map { com.example.browser.AppIconManager.mipmapResFor(it) }
        assertEquals(BrowserIconEffect.entries.size, aliases.distinct().size)
        assertEquals(BrowserIconEffect.entries.size, mipmaps.distinct().size)
        assertEquals("com.example.AppIconNormal", com.example.browser.AppIconManager.aliasClassNameFor(BrowserIconEffect.NORMAL))
        assertEquals("com.example.AppIconFire", com.example.browser.AppIconManager.aliasClassNameFor(BrowserIconEffect.FIRE))
        assertEquals("com.example.AppIconRain", com.example.browser.AppIconManager.aliasClassNameFor(BrowserIconEffect.RAIN))
    }
}
