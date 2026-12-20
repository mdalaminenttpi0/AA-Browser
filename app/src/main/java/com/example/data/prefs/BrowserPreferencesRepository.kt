package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.browserDataStore: DataStore<Preferences> by preferencesDataStore(name = "aa_browse_prefs")

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class ThemeAccent(val label: String, val lightHex: Long, val darkHex: Long) {
    COBALT("Cobalt", 0xFF0F62FE, 0xFF38BDF8),
    EMERALD("Emerald", 0xFF059669, 0xFF34D399),
    CRIMSON("Crimson", 0xFFDC2626, 0xFFFB7185),
    AMBER("Amber", 0xFFD97706, 0xFFFBBF24),
    VIOLET("Violet", 0xFF7C3AED, 0xFFA78BFA),
    CUSTOM("Custom", 0xFF0F62FE, 0xFF38BDF8)
}

enum class WallpaperStyle(val label: String) {
    NONE("Solid"),
    DEFAULT_HERO("Horizon"),
    AURORA_MINT("Aurora Mint"),
    SUNSET_EMBER("Sunset Ember"),
    MIDNIGHT_NEBULA("Midnight Nebula"),
    CUSTOM_PHOTO("My Photo")
}

enum class AnimationStyle(val label: String, val subtitle: String) {
    NONE("Instant", "Zero motion, instant transitions"),
    SUBTLE("Smooth", "Gentle fade transitions"),
    SPRING("Expressive", "Bouncy springs & slide motion")
}

enum class BrowserIconEffect(val label: String, val subtitle: String) {
    NORMAL("Normal", "Clean classic browser icons"),
    FIRE("Blazing Fire", "Flickering flames & rising embers"),
    RAIN("Rain", "Falling raindrops & splash ripples"),
    SNOW("Snowfall", "Drifting snowflakes & frost glow"),
    LIGHTNING("Storm", "Crackling electric lightning arcs"),
    SPARKLE("Starlight", "Floating cosmic sparkles")
}

enum class TextStyleOption(val label: String, val sampleTag: String) {
    MODERN_SANS("Modern Sans", "Space Grotesk & Jakarta"),
    GEOMETRIC("Geometric", "Outfit Rounded"),
    EDITORIAL("Editorial Serif", "Playfair Display"),
    MONO("Monospace", "Roboto & JetBrains Mono"),
    SYSTEM("System Default", "Device Native")
}

enum class CornerStyle(val label: String, val cardRadiusDp: Int) {
    SHARP("Crisp", 6),
    BALANCED("Balanced", 16),
    PILL("Soft Pill", 26)
}

enum class SearchEngine(val label: String, val searchUrlTemplate: String) {
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    GOOGLE("Google", "https://www.google.com/search?q=%s"),
    BRAVE("Brave Search", "https://search.brave.com/search?q=%s"),
    BING("Bing", "https://www.bing.com/search?q=%s")
}

enum class DnsProvider(val label: String, val dohEndpoint: String, val subtitle: String) {
    SYSTEM("System Default", "", "Use network ISP / Android Private DNS"),
    ADGUARD("AdGuard DNS", "https://dns.adguard-dns.com/resolve", "Blocks ads & trackers at DNS level"),
    CLOUDFLARE("Cloudflare 1.1.1.1", "https://cloudflare-dns.com/dns-query", "Fast privacy-first DNS"),
    QUAD9("Quad9 Security", "https://dns.quad9.net:5053/dns-query", "Blocks malicious & phishing domains"),
    GOOGLE("Google DNS", "https://dns.google/resolve", "8.8.8.8 DoH resolver"),
    CUSTOM("Custom DoH", "", "Provide your own DoH JSON endpoint")
}

fun clampUiTextScale(scale: Float): Float = scale.coerceIn(0.85f, 1.35f)
fun clampWebTextZoom(zoom: Int): Int = zoom.coerceIn(75, 175)
fun clampWallpaperDim(dim: Float): Float = dim.coerceIn(0.0f, 0.75f)
fun clampWallpaperBlur(blur: Float): Float = blur.coerceIn(0f, 24f)
fun clampSurfaceOpacity(opacity: Float): Float = opacity.coerceIn(0.70f, 1.0f)

data class BrowserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val oledBlackMode: Boolean = false,
    val themeAccent: ThemeAccent = ThemeAccent.COBALT,
    val customAccentArgb: Long = 0xFF0F62FE,
    val wallpaperStyle: WallpaperStyle = WallpaperStyle.DEFAULT_HERO,
    val customWallpaperPath: String = "",
    val wallpaperDim: Float = 0.25f,
    val wallpaperBlur: Float = 0f,
    val animatedWallpaper: Boolean = true,
    val animationStyle: AnimationStyle = AnimationStyle.SPRING,
    val iconEffect: BrowserIconEffect = BrowserIconEffect.NORMAL,
    val uiTextScale: Float = 1.0f,
    val webTextZoom: Int = 100,
    val textStyleOption: TextStyleOption = TextStyleOption.MODERN_SANS,
    val cornerStyle: CornerStyle = CornerStyle.BALANCED,
    val surfaceOpacity: Float = 0.94f,
    val bottomAddressBar: Boolean = false,
    val singleLineToolbar: Boolean = true,
    val showNavBack: Boolean = true,
    val showNavForward: Boolean = true,
    val showNavHome: Boolean = true,
    val showNavDownload: Boolean = true,
    val searchEngine: SearchEngine = SearchEngine.DUCKDUCKGO,
    val adBlockEnabled: Boolean = true,
    val cosmeticFilterEnabled: Boolean = true,
    val javaScriptEnabled: Boolean = true,
    val forceDarkWebContent: Boolean = true,
    val desktopModeDefault: Boolean = true,
    val backgroundPlayEnabled: Boolean = false,
    val forceContextMenuEnabled: Boolean = false,
    val captureMediaEnabled: Boolean = true,
    val dnsProvider: DnsProvider = DnsProvider.CLOUDFLARE,
    val customDnsUrl: String = "",
    val totalAdsBlocked: Long = 0L,
    val allowlistedHosts: Set<String> = emptySet(),
    val speedDialSeeded: Boolean = false
)

class BrowserPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val OLED_BLACK_MODE = booleanPreferencesKey("oled_black_mode")
        val THEME_ACCENT = stringPreferencesKey("theme_accent")
        val CUSTOM_ACCENT_ARGB = longPreferencesKey("custom_accent_argb")
        val WALLPAPER_STYLE = stringPreferencesKey("wallpaper_style")
        val CUSTOM_WALLPAPER_PATH = stringPreferencesKey("custom_wallpaper_path")
        val WALLPAPER_DIM = floatPreferencesKey("wallpaper_dim")
        val WALLPAPER_BLUR = floatPreferencesKey("wallpaper_blur")
        val ANIMATED_WALLPAPER = booleanPreferencesKey("animated_wallpaper")
        val ANIMATION_STYLE = stringPreferencesKey("animation_style")
        val ICON_EFFECT = stringPreferencesKey("icon_effect")
        val UI_TEXT_SCALE = floatPreferencesKey("ui_text_scale")
        val WEB_TEXT_ZOOM = intPreferencesKey("web_text_zoom")
        val TEXT_STYLE_OPTION = stringPreferencesKey("text_style_option")
        val CORNER_STYLE = stringPreferencesKey("corner_style")
        val SURFACE_OPACITY = floatPreferencesKey("surface_opacity")
        val BOTTOM_ADDRESS_BAR = booleanPreferencesKey("bottom_address_bar")
        val SINGLE_LINE_TOOLBAR = booleanPreferencesKey("single_line_toolbar")
        val SHOW_NAV_BACK = booleanPreferencesKey("show_nav_back")
        val SHOW_NAV_FORWARD = booleanPreferencesKey("show_nav_forward")
        val SHOW_NAV_HOME = booleanPreferencesKey("show_nav_home")
        val SHOW_NAV_DOWNLOAD = booleanPreferencesKey("show_nav_download")
        val SEARCH_ENGINE = stringPreferencesKey("search_engine")
        val AD_BLOCK_ENABLED = booleanPreferencesKey("ad_block_enabled")
        val COSMETIC_FILTER_ENABLED = booleanPreferencesKey("cosmetic_filter_enabled")
        val JAVASCRIPT_ENABLED = booleanPreferencesKey("javascript_enabled")
        val FORCE_DARK_WEB = booleanPreferencesKey("force_dark_web")
        val DESKTOP_MODE_DEFAULT = booleanPreferencesKey("desktop_mode_default")
        val BACKGROUND_PLAY = booleanPreferencesKey("background_play")
        val FORCE_CONTEXT_MENU = booleanPreferencesKey("force_context_menu")
        val CAPTURE_MEDIA = booleanPreferencesKey("capture_media")
        val DNS_PROVIDER = stringPreferencesKey("dns_provider")
        val CUSTOM_DNS_URL = stringPreferencesKey("custom_dns_url")
        val TOTAL_ADS_BLOCKED = longPreferencesKey("total_ads_blocked")
        val ALLOWLISTED_HOSTS = stringSetPreferencesKey("allowlisted_hosts")
        val SPEED_DIAL_SEEDED = booleanPreferencesKey("speed_dial_seeded")
    }

    val settingsFlow: Flow<BrowserSettings> = context.browserDataStore.data.map { prefs ->
        val theme = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.SYSTEM
        val accent = prefs[Keys.THEME_ACCENT]?.let { runCatching { ThemeAccent.valueOf(it) }.getOrNull() }
            ?: ThemeAccent.COBALT
        val wallpaper = prefs[Keys.WALLPAPER_STYLE]?.let { runCatching { WallpaperStyle.valueOf(it) }.getOrNull() }
            ?: WallpaperStyle.DEFAULT_HERO
        val animStyle = prefs[Keys.ANIMATION_STYLE]?.let { runCatching { AnimationStyle.valueOf(it) }.getOrNull() }
            ?: AnimationStyle.SPRING
        val iconEffect = prefs[Keys.ICON_EFFECT]?.let { runCatching { BrowserIconEffect.valueOf(it) }.getOrNull() }
            ?: BrowserIconEffect.NORMAL
        val textStyle = prefs[Keys.TEXT_STYLE_OPTION]?.let { runCatching { TextStyleOption.valueOf(it) }.getOrNull() }
            ?: TextStyleOption.MODERN_SANS
        val corners = prefs[Keys.CORNER_STYLE]?.let { runCatching { CornerStyle.valueOf(it) }.getOrNull() }
            ?: CornerStyle.BALANCED
        val engine = prefs[Keys.SEARCH_ENGINE]?.let { runCatching { SearchEngine.valueOf(it) }.getOrNull() }
            ?: SearchEngine.DUCKDUCKGO
        val dns = prefs[Keys.DNS_PROVIDER]?.let { runCatching { DnsProvider.valueOf(it) }.getOrNull() }
            ?: DnsProvider.CLOUDFLARE

        BrowserSettings(
            themeMode = theme,
            oledBlackMode = prefs[Keys.OLED_BLACK_MODE] ?: false,
            themeAccent = accent,
            customAccentArgb = prefs[Keys.CUSTOM_ACCENT_ARGB] ?: 0xFF0F62FE,
            wallpaperStyle = wallpaper,
            customWallpaperPath = prefs[Keys.CUSTOM_WALLPAPER_PATH] ?: "",
            wallpaperDim = clampWallpaperDim(prefs[Keys.WALLPAPER_DIM] ?: 0.25f),
            wallpaperBlur = clampWallpaperBlur(prefs[Keys.WALLPAPER_BLUR] ?: 0f),
            animatedWallpaper = prefs[Keys.ANIMATED_WALLPAPER] ?: true,
            animationStyle = animStyle,
            iconEffect = iconEffect,
            uiTextScale = clampUiTextScale(prefs[Keys.UI_TEXT_SCALE] ?: 1.0f),
            webTextZoom = clampWebTextZoom(prefs[Keys.WEB_TEXT_ZOOM] ?: 100),
            textStyleOption = textStyle,
            cornerStyle = corners,
            surfaceOpacity = clampSurfaceOpacity(prefs[Keys.SURFACE_OPACITY] ?: 0.94f),
            bottomAddressBar = prefs[Keys.BOTTOM_ADDRESS_BAR] ?: false,
            singleLineToolbar = prefs[Keys.SINGLE_LINE_TOOLBAR] ?: true,
            showNavBack = prefs[Keys.SHOW_NAV_BACK] ?: true,
            showNavForward = prefs[Keys.SHOW_NAV_FORWARD] ?: true,
            showNavHome = prefs[Keys.SHOW_NAV_HOME] ?: true,
            showNavDownload = prefs[Keys.SHOW_NAV_DOWNLOAD] ?: true,
            searchEngine = engine,
            adBlockEnabled = prefs[Keys.AD_BLOCK_ENABLED] ?: true,
            cosmeticFilterEnabled = prefs[Keys.COSMETIC_FILTER_ENABLED] ?: true,
            javaScriptEnabled = prefs[Keys.JAVASCRIPT_ENABLED] ?: true,
            forceDarkWebContent = prefs[Keys.FORCE_DARK_WEB] ?: true,
            desktopModeDefault = prefs[Keys.DESKTOP_MODE_DEFAULT] ?: true,
            backgroundPlayEnabled = prefs[Keys.BACKGROUND_PLAY] ?: false,
            forceContextMenuEnabled = prefs[Keys.FORCE_CONTEXT_MENU] ?: false,
            captureMediaEnabled = prefs[Keys.CAPTURE_MEDIA] ?: true,
            dnsProvider = dns,
            customDnsUrl = prefs[Keys.CUSTOM_DNS_URL] ?: "",
            totalAdsBlocked = prefs[Keys.TOTAL_ADS_BLOCKED] ?: 0L,
            allowlistedHosts = prefs[Keys.ALLOWLISTED_HOSTS] ?: emptySet(),
            speedDialSeeded = prefs[Keys.SPEED_DIAL_SEEDED] ?: false
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.browserDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setOledBlackMode(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.OLED_BLACK_MODE] = enabled }
    }

    suspend fun setThemeAccent(accent: ThemeAccent) {
        context.browserDataStore.edit { it[Keys.THEME_ACCENT] = accent.name }
    }

    suspend fun setCustomAccentArgb(argb: Long) {
        context.browserDataStore.edit {
            it[Keys.CUSTOM_ACCENT_ARGB] = argb
            it[Keys.THEME_ACCENT] = ThemeAccent.CUSTOM.name
        }
    }

    suspend fun setWallpaperStyle(style: WallpaperStyle) {
        context.browserDataStore.edit { it[Keys.WALLPAPER_STYLE] = style.name }
    }

    suspend fun setCustomWallpaperPath(path: String) {
        context.browserDataStore.edit {
            it[Keys.CUSTOM_WALLPAPER_PATH] = path
            it[Keys.WALLPAPER_STYLE] = WallpaperStyle.CUSTOM_PHOTO.name
        }
    }

    suspend fun setWallpaperDim(dim: Float) {
        context.browserDataStore.edit { it[Keys.WALLPAPER_DIM] = clampWallpaperDim(dim) }
    }

    suspend fun setWallpaperBlur(blur: Float) {
        context.browserDataStore.edit { it[Keys.WALLPAPER_BLUR] = clampWallpaperBlur(blur) }
    }

    suspend fun setAnimatedWallpaper(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.ANIMATED_WALLPAPER] = enabled }
    }

    suspend fun setAnimationStyle(style: AnimationStyle) {
        context.browserDataStore.edit { it[Keys.ANIMATION_STYLE] = style.name }
    }

    suspend fun setIconEffect(effect: BrowserIconEffect) {
        context.browserDataStore.edit { it[Keys.ICON_EFFECT] = effect.name }
    }

    suspend fun setUiTextScale(scale: Float) {
        context.browserDataStore.edit { it[Keys.UI_TEXT_SCALE] = clampUiTextScale(scale) }
    }

    suspend fun setWebTextZoom(zoom: Int) {
        context.browserDataStore.edit { it[Keys.WEB_TEXT_ZOOM] = clampWebTextZoom(zoom) }
    }

    suspend fun setTextStyleOption(option: TextStyleOption) {
        context.browserDataStore.edit { it[Keys.TEXT_STYLE_OPTION] = option.name }
    }

    suspend fun setCornerStyle(style: CornerStyle) {
        context.browserDataStore.edit { it[Keys.CORNER_STYLE] = style.name }
    }

    suspend fun setSurfaceOpacity(opacity: Float) {
        context.browserDataStore.edit { it[Keys.SURFACE_OPACITY] = clampSurfaceOpacity(opacity) }
    }

    suspend fun setBottomAddressBar(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.BOTTOM_ADDRESS_BAR] = enabled }
    }

    suspend fun setSingleLineToolbar(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.SINGLE_LINE_TOOLBAR] = enabled }
    }

    suspend fun setShowNavBack(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.SHOW_NAV_BACK] = enabled }
    }

    suspend fun setShowNavForward(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.SHOW_NAV_FORWARD] = enabled }
    }

    suspend fun setShowNavHome(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.SHOW_NAV_HOME] = enabled }
    }

    suspend fun setShowNavDownload(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.SHOW_NAV_DOWNLOAD] = enabled }
    }

    suspend fun applyThemePreset(
        themeMode: ThemeMode,
        oledBlackMode: Boolean,
        themeAccent: ThemeAccent,
        wallpaperStyle: WallpaperStyle,
        animatedWallpaper: Boolean,
        animationStyle: AnimationStyle,
        textStyleOption: TextStyleOption,
        cornerStyle: CornerStyle
    ) {
        context.browserDataStore.edit {
            it[Keys.THEME_MODE] = themeMode.name
            it[Keys.OLED_BLACK_MODE] = oledBlackMode
            it[Keys.THEME_ACCENT] = themeAccent.name
            it[Keys.WALLPAPER_STYLE] = wallpaperStyle.name
            it[Keys.ANIMATED_WALLPAPER] = animatedWallpaper
            it[Keys.ANIMATION_STYLE] = animationStyle.name
            it[Keys.TEXT_STYLE_OPTION] = textStyleOption.name
            it[Keys.CORNER_STYLE] = cornerStyle.name
        }
    }

    suspend fun resetThemeToDefaults() {
        context.browserDataStore.edit {
            it[Keys.THEME_MODE] = ThemeMode.SYSTEM.name
            it[Keys.OLED_BLACK_MODE] = false
            it[Keys.THEME_ACCENT] = ThemeAccent.COBALT.name
            it[Keys.CUSTOM_ACCENT_ARGB] = 0xFF0F62FE
            it[Keys.WALLPAPER_STYLE] = WallpaperStyle.DEFAULT_HERO.name
            it[Keys.CUSTOM_WALLPAPER_PATH] = ""
            it[Keys.WALLPAPER_DIM] = 0.25f
            it[Keys.WALLPAPER_BLUR] = 0f
            it[Keys.ANIMATED_WALLPAPER] = true
            it[Keys.ANIMATION_STYLE] = AnimationStyle.SPRING.name
            it[Keys.ICON_EFFECT] = BrowserIconEffect.NORMAL.name
            it[Keys.UI_TEXT_SCALE] = 1.0f
            it[Keys.WEB_TEXT_ZOOM] = 100
            it[Keys.TEXT_STYLE_OPTION] = TextStyleOption.MODERN_SANS.name
            it[Keys.CORNER_STYLE] = CornerStyle.BALANCED.name
            it[Keys.SURFACE_OPACITY] = 0.94f
            it[Keys.BOTTOM_ADDRESS_BAR] = false
            it[Keys.SINGLE_LINE_TOOLBAR] = true
            it[Keys.SHOW_NAV_BACK] = true
            it[Keys.SHOW_NAV_FORWARD] = true
            it[Keys.SHOW_NAV_HOME] = true
            it[Keys.SHOW_NAV_DOWNLOAD] = true
        }
    }

    suspend fun setSearchEngine(engine: SearchEngine) {
        context.browserDataStore.edit { it[Keys.SEARCH_ENGINE] = engine.name }
    }

    suspend fun setAdBlockEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.AD_BLOCK_ENABLED] = enabled }
    }

    suspend fun setCosmeticFilterEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.COSMETIC_FILTER_ENABLED] = enabled }
    }

    suspend fun setJavaScriptEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.JAVASCRIPT_ENABLED] = enabled }
    }

    suspend fun setForceDarkWebContent(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.FORCE_DARK_WEB] = enabled }
    }

    suspend fun setDesktopModeDefault(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.DESKTOP_MODE_DEFAULT] = enabled }
    }

    suspend fun setBackgroundPlayEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.BACKGROUND_PLAY] = enabled }
    }

    suspend fun setForceContextMenuEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.FORCE_CONTEXT_MENU] = enabled }
    }

    suspend fun setCaptureMediaEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.CAPTURE_MEDIA] = enabled }
    }

    suspend fun setDnsConfig(provider: DnsProvider, customUrl: String) {
        context.browserDataStore.edit {
            it[Keys.DNS_PROVIDER] = provider.name
            it[Keys.CUSTOM_DNS_URL] = customUrl.trim()
        }
    }

    suspend fun incrementBlockedCount(delta: Long = 1L) {
        context.browserDataStore.edit { prefs ->
            val current = prefs[Keys.TOTAL_ADS_BLOCKED] ?: 0L
            prefs[Keys.TOTAL_ADS_BLOCKED] = current + delta
        }
    }

    suspend fun toggleAllowlistHost(host: String) {
        val normalized = host.lowercase().removePrefix("www.")
        context.browserDataStore.edit { prefs ->
            val current = prefs[Keys.ALLOWLISTED_HOSTS] ?: emptySet()
            prefs[Keys.ALLOWLISTED_HOSTS] = if (current.contains(normalized)) {
                current - normalized
            } else {
                current + normalized
            }
        }
    }

    suspend fun removeAllowlistHost(host: String) {
        val normalized = host.lowercase().removePrefix("www.")
        context.browserDataStore.edit { prefs ->
            val current = prefs[Keys.ALLOWLISTED_HOSTS] ?: emptySet()
            prefs[Keys.ALLOWLISTED_HOSTS] = current - normalized
        }
    }

    suspend fun setSpeedDialSeeded(seeded: Boolean) {
        context.browserDataStore.edit { it[Keys.SPEED_DIAL_SEEDED] = seeded }
    }
}
