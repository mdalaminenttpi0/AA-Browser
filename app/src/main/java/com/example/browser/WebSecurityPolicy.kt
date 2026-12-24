package com.example.browser

import android.net.http.SslError
import android.webkit.WebViewClient
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Security policy helpers for HTTPS-First upgrades, local/private network exemptions,
 * scheme isolation between remote web pages and local file URIs, and error classification.
 */
object WebSecurityPolicy {

    const val TARGET_CHROMIUM_MAJOR = 158
    const val TARGET_CHROMIUM_VERSION = "158.0.0.0"

    private const val AUTO_UPGRADE_MEMORY_MS = 30_000L

    private val httpFallbackHosts = ConcurrentHashMap.newKeySet<String>()
    private val recentAutoUpgradedDomains = ConcurrentHashMap<String, Long>()

    fun allowHttpFallbackForUrl(url: String?) {
        val host = HiddenLinkGuard.extractHost(url) ?: return
        httpFallbackHosts.add(host)
    }

    fun getHttpFallbackHostsSnapshot(): Set<String> = httpFallbackHosts.toSet()

    fun markAutoUpgradedUrl(url: String?, nowMs: Long = System.currentTimeMillis()) {
        val host = HiddenLinkGuard.extractHost(url) ?: return
        recentAutoUpgradedDomains[host] = nowMs
        HiddenLinkGuard.registrableDomain(host)?.let { reg ->
            recentAutoUpgradedDomains[reg] = nowMs
        }
    }

    fun wasRecentlyAutoUpgraded(url: String?, nowMs: Long = System.currentTimeMillis()): Boolean {
        val host = HiddenLinkGuard.extractHost(url) ?: return false
        val reg = HiddenLinkGuard.registrableDomain(host)
        val keys = if (reg != null && reg != host) listOf(host, reg) else listOf(host)
        for (key in keys) {
            val atMs = recentAutoUpgradedDomains[key] ?: continue
            if ((nowMs - atMs) in 0L..AUTO_UPGRADE_MEMORY_MS) {
                return true
            } else {
                recentAutoUpgradedDomains.remove(key, atMs)
            }
        }
        return false
    }

    internal fun clearAutoUpgradedForTesting() {
        recentAutoUpgradedDomains.clear()
        httpFallbackHosts.clear()
    }

    fun isLocalDocumentUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.trim().lowercase(Locale.ROOT)
        return lower.startsWith("file://") || lower.startsWith("content://")
    }

    fun isRemoteWebOrigin(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.trim().lowercase(Locale.ROOT)
        return lower.startsWith("http://") || lower.startsWith("https://")
    }

    fun isGoogleAuthHost(host: String?): Boolean {
        val clean = host?.trim()?.lowercase(Locale.ROOT)?.removePrefix("www.") ?: return false
        if (clean.isEmpty()) return false
        return clean == "accounts.google.com" ||
            clean.startsWith("accounts.google.") ||
            clean == "accounts.youtube.com" ||
            clean == "myaccount.google.com" ||
            clean == "consent.google.com" ||
            clean == "consent.youtube.com" ||
            clean == "gds.google.com" ||
            clean == "ogs.google.com" ||
            clean == "oauth2.googleapis.com" ||
            clean == "passwords.google.com"
    }

    fun isGoogleAuthAssetHost(host: String?): Boolean {
        val clean = host?.trim()?.lowercase(Locale.ROOT)?.removePrefix("www.") ?: return false
        if (clean.isEmpty()) return false
        return isGoogleAuthHost(clean) ||
            clean == "apis.google.com" ||
            clean == "ssl.gstatic.com" ||
            clean == "gstatic.com" ||
            clean == "identitytoolkit.googleapis.com" ||
            clean == "securetoken.googleapis.com"
    }

    fun isGoogleAuthUrl(url: String?): Boolean {
        if (!isRemoteWebOrigin(url)) return false
        val host = HiddenLinkGuard.extractHost(url) ?: return false
        return isGoogleAuthHost(host)
    }

    fun isGoogleMailHost(host: String?): Boolean {
        val clean = host?.trim()?.lowercase(Locale.ROOT)?.removePrefix("www.") ?: return false
        return clean == "gmail.com" ||
            clean == "mail.google.com" ||
            clean == "inbox.google.com"
    }

    fun isGoogleMailUrl(url: String?): Boolean {
        if (!isRemoteWebOrigin(url)) return false
        val host = HiddenLinkGuard.extractHost(url) ?: return false
        return isGoogleMailHost(host)
    }

    fun isGoogleMailAuthContinueUrl(url: String?): Boolean {
        if (!isGoogleAuthUrl(url)) return false
        val lower = url?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return lower.contains("service=mail") ||
            lower.contains("mail.google.com") ||
            lower.contains("gmail.com") ||
            lower.contains("inbox.google.com")
    }

    fun usesRealGoogleWebProfile(url: String?): Boolean {
        if (!isRemoteWebOrigin(url)) return false
        val host = HiddenLinkGuard.extractHost(url) ?: return false
        return isGoogleAuthHost(host) || isGoogleMailHost(host)
    }

    fun isTrustedAuthUrl(url: String?): Boolean {
        if (!isRemoteWebOrigin(url)) return false
        if (isGoogleAuthUrl(url)) return true
        val host = HiddenLinkGuard.extractHost(url) ?: return false
        val lower = url!!.trim().lowercase(Locale.ROOT)
        return host == "login.microsoftonline.com" ||
            host == "login.live.com" ||
            host == "appleid.apple.com" ||
            host == "oauth.reddit.com" ||
            (host == "github.com" && lower.contains("/login/oauth")) ||
            (host == "discord.com" && lower.contains("/oauth2"))
    }

    /**
     * Prevents remote web pages from navigating or redirecting to local file:// or content:// URIs,
     * unless explicitly initiated by the browser (e.g. from Downloads, Bookmarks, or Omnibox).
     */
    fun shouldBlockSchemeNavigation(
        targetUrl: String,
        currentPageUrl: String?,
        isAppInitiatedLoad: Boolean
    ): Boolean {
        val scheme = extractScheme(targetUrl) ?: return true
        return when (scheme) {
            "http", "https" -> false
            "about" -> !targetUrl.trim().equals("about:blank", ignoreCase = true) && !isAppInitiatedLoad
            "file", "content" -> !isAppInitiatedLoad && !isLocalDocumentUrl(currentPageUrl)
            "blob", "data" -> isRemoteWebOrigin(currentPageUrl) && !isAppInitiatedLoad && scheme == "data"
            else -> true
        }
    }

    fun isPrivateOrLocalHost(host: String?): Boolean {
        val clean = host?.trim()?.lowercase(Locale.ROOT)?.removePrefix("[")?.removeSuffix("]")
            ?: return true
        if (clean.isEmpty()) return true
        if (clean == "localhost" ||
            clean.endsWith(".localhost") ||
            clean.endsWith(".local") ||
            clean == "::1" ||
            clean == "0:0:0:0:0:0:0:1"
        ) {
            return true
        }
        val octets = clean.split('.')
        if (octets.size == 4 && octets.all { it.toIntOrNull() in 0..255 }) {
            val a = octets[0].toInt()
            val b = octets[1].toInt()
            if (a == 127 || a == 10 || a == 0) return true
            if (a == 169 && b == 254) return true
            if (a == 192 && b == 168) return true
            if (a == 172 && b in 16..31) return true
            if (a == 100 && b in 64..127) return true
        }
        if (clean.startsWith("fc") || clean.startsWith("fd") || clean.startsWith("fe80:")) {
            return true
        }
        return false
    }

    /**
     * Upgrades public http:// URLs to https:// when HTTPS-First is enabled, skipping
     * localhost/private LAN hosts and hosts explicitly exempted in the current session.
     */
    fun computeHttpsUpgradeUrl(
        rawUrl: String,
        httpsFirstEnabled: Boolean,
        httpFallbackHosts: Set<String>
    ): String? {
        if (!httpsFirstEnabled) return null
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true)) return null
        val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val host = parsed.host?.lowercase(Locale.ROOT) ?: return null
        if (isPrivateOrLocalHost(host)) return null
        val normalizedHost = host.removePrefix("www.")
        if (httpFallbackHosts.contains(normalizedHost) || httpFallbackHosts.contains(host)) {
            return null
        }
        return "https://" + trimmed.substring(7)
    }

    fun downgradeHttpsToHttp(httpsUrl: String): String? {
        val trimmed = httpsUrl.trim()
        return if (trimmed.startsWith("https://", ignoreCase = true)) {
            "http://" + trimmed.substring(8)
        } else null
    }

    fun describeSslError(primaryError: Int?): String = when (primaryError) {
        SslError.SSL_EXPIRED -> "SSL Certificate Expired (net::ERR_CERT_DATE_INVALID)"
        SslError.SSL_NOTYETVALID -> "SSL Certificate Not Yet Valid (net::ERR_CERT_DATE_INVALID)"
        SslError.SSL_IDMISMATCH -> "SSL Hostname Mismatch (net::ERR_CERT_COMMON_NAME_INVALID)"
        SslError.SSL_UNTRUSTED -> "Untrusted SSL Certificate Authority (net::ERR_CERT_AUTHORITY_INVALID)"
        SslError.SSL_DATE_INVALID -> "SSL Certificate Date Invalid (net::ERR_CERT_DATE_INVALID)"
        else -> "SSL Connection Untrusted (net::ERR_SSL_PROTOCOL_ERROR)"
    }

    fun describeSafeBrowsingThreat(threatType: Int): String = when (threatType) {
        WebViewClient.SAFE_BROWSING_THREAT_MALWARE -> "Harmful Malware Blocked (Safe Browsing)"
        WebViewClient.SAFE_BROWSING_THREAT_PHISHING -> "Deceptive Phishing Site Blocked (Safe Browsing)"
        WebViewClient.SAFE_BROWSING_THREAT_UNWANTED_SOFTWARE -> "Unwanted Software Blocked (Safe Browsing)"
        WebViewClient.SAFE_BROWSING_THREAT_BILLING -> "Deceptive Billing Page Blocked (Safe Browsing)"
        else -> "Dangerous Site Blocked (Safe Browsing)"
    }

    private fun extractScheme(url: String): String? {
        val trimmed = url.trim()
        val colonIdx = trimmed.indexOf(':')
        if (colonIdx <= 0) return null
        return trimmed.substring(0, colonIdx).lowercase(Locale.ROOT)
    }
}
