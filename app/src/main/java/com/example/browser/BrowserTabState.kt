package com.example.browser

import android.graphics.Bitmap
import android.net.Uri
import android.util.Patterns
import com.example.adblock.BlockedRequestLog
import com.example.data.local.BookmarkEntity
import com.example.data.local.HistoryEntity
import com.example.data.prefs.SearchEngine
import java.net.URLEncoder
import java.util.UUID

const val HOME_URL = "aa://home"

enum class BrowserDestination {
    BROWSER,
    TAB_SWITCHER,
    DOWNLOADS,
    LIBRARY,
    SETTINGS,
    SAVED_PAGES,
    ADBLOCK_FILTERS,
    SITE_SETTINGS,
    USERSCRIPTS,
    PASSWORD_MANAGER,
    QR_SCANNER,
    READER_MODE,
    PAGE_SOURCE,
    EXTENSIONS,
    THEME_STUDIO
}

enum class ResourceCategory(val label: String) {
    MEDIA("Audio / Video"),
    IMAGE("Images"),
    SCRIPT("Scripts"),
    STYLE("Styles"),
    DOCUMENT("Links & Docs")
}

data class CapturedResource(
    val url: String,
    val category: ResourceCategory,
    val mimeHint: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

data class ReaderArticle(
    val title: String,
    val byline: String,
    val url: String,
    val paragraphs: List<String>
)

data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val url: String = HOME_URL,
    val title: String = "New Tab",
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isIncognito: Boolean = false,
    val isDesktopMode: Boolean = false,
    val blockedCount: Int = 0,
    val blockedLogs: List<BlockedRequestLog> = emptyList(),
    val capturedResources: List<CapturedResource> = emptyList(),
    val favicon: Bitmap? = null,
    val hasRenderCrash: Boolean = false,
    val isElementPickerActive: Boolean = false,
    val isMuted: Boolean = false,
    val lastAccessedAt: Long = System.currentTimeMillis()
) {
    val isHome: Boolean get() = url == HOME_URL || url.isBlank()

    val displayHost: String
        get() = if (isHome) {
            "AA browse"
        } else {
            runCatching { Uri.parse(url).host?.removePrefix("www.") }
                .getOrNull()
                ?.takeIf { it.isNotBlank() } ?: url
        }

    val isSecure: Boolean get() = url.startsWith("https://", ignoreCase = true)
}

data class SpeedDialItem(
    val title: String,
    val url: String,
    val subtitle: String,
    val badgeLetter: String
)

val DEFAULT_SPEED_DIALS = listOf(
    SpeedDialItem("DuckDuckGo", "https://duckduckgo.com", "Private Search", "D"),
    SpeedDialItem("Wikipedia", "https://en.m.wikipedia.org", "Encyclopedia", "W"),
    SpeedDialItem("Hacker News", "https://news.ycombinator.com", "Tech Feed", "Y"),
    SpeedDialItem("GitHub", "https://github.com", "Code & Repos", "G"),
    SpeedDialItem("MDN Docs", "https://developer.mozilla.org", "Web Reference", "M"),
    SpeedDialItem("BBC News", "https://www.bbc.com/news", "World News", "B"),
    SpeedDialItem("Chrome Store", "https://chromewebstore.google.com", "Extensions", "C"),
    SpeedDialItem("OpenStreetMap", "https://www.openstreetmap.org", "Open Maps", "O")
)

fun resolveInputToUrl(rawInput: String, searchEngine: SearchEngine): String {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return HOME_URL
    if (trimmed.equals(HOME_URL, ignoreCase = true)) return HOME_URL

    if (trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true) ||
        trimmed.startsWith("file://", ignoreCase = true)
    ) {
        return trimmed
    }

    val hasSpace = trimmed.contains(' ')
    val looksLikeHost = !hasSpace && (
        Patterns.WEB_URL.matcher(trimmed).matches() ||
            (trimmed.contains('.') && !trimmed.startsWith('.') && !trimmed.endsWith('.'))
        )

    return if (looksLikeHost) {
        "https://$trimmed"
    } else {
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        searchEngine.searchUrlTemplate.replace("%s", encoded)
    }
}

fun classifyResourceUrl(url: String): ResourceCategory {
    val lower = url.lowercase().substringBefore('?').substringBefore('#')
    return when {
        lower.endsWith(".mp4") || lower.endsWith(".m3u8") || lower.endsWith(".mpd") ||
            lower.endsWith(".webm") || lower.endsWith(".mp3") || lower.endsWith(".aac") ||
            lower.endsWith(".m4a") || lower.endsWith(".ogg") || lower.endsWith(".flac") ||
            lower.endsWith(".wav") -> ResourceCategory.MEDIA
        lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
            lower.endsWith(".webp") || lower.endsWith(".gif") || lower.endsWith(".svg") -> ResourceCategory.IMAGE
        lower.endsWith(".js") || lower.endsWith(".mjs") -> ResourceCategory.SCRIPT
        lower.endsWith(".css") -> ResourceCategory.STYLE
        else -> ResourceCategory.DOCUMENT
    }
}

enum class SuggestionSource {
    BOOKMARK,
    HISTORY
}

data class OmniboxSuggestion(
    val title: String,
    val url: String,
    val source: SuggestionSource
)

fun computeOmniboxSuggestions(
    query: String,
    bookmarks: List<BookmarkEntity>,
    history: List<HistoryEntity>,
    limit: Int = 6
): List<OmniboxSuggestion> {
    val clean = query.trim().lowercase()
    val seenUrls = HashSet<String>()
    val results = mutableListOf<OmniboxSuggestion>()

    bookmarks.forEach { bm ->
        if (results.size >= limit) return@forEach
        val matches = clean.isEmpty() ||
            bm.title.lowercase().contains(clean) ||
            bm.url.lowercase().contains(clean)
        if (matches && seenUrls.add(bm.url)) {
            results.add(
                OmniboxSuggestion(
                    title = bm.title.ifBlank { bm.url },
                    url = bm.url,
                    source = SuggestionSource.BOOKMARK
                )
            )
        }
    }

    history.forEach { h ->
        if (results.size >= limit) return@forEach
        val matches = clean.isEmpty() ||
            h.title.lowercase().contains(clean) ||
            h.url.lowercase().contains(clean)
        if (matches && seenUrls.add(h.url)) {
            results.add(
                OmniboxSuggestion(
                    title = h.title.ifBlank { h.url },
                    url = h.url,
                    source = SuggestionSource.HISTORY
                )
            )
        }
    }

    return results
}
