package com.example.extensions

import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebResourceResponse
import com.example.adblock.parseUrlParts
import com.example.browser.HiddenLinkGuard
import com.example.data.local.ExtensionEntity
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

data class ExtContentScript(
    val matches: List<String>,
    val excludeMatches: List<String>,
    val js: List<String>,
    val css: List<String>,
    val runAt: String,
    val allFrames: Boolean
)

/**
 * Shared storage & bridge helper for Chrome WebExtensions running in both page WebViews and popup WebViews.
 * Privileged calls require a per-WebView secret token injected only inside closure-isolated polyfills.
 */
class ExtensionJsBridge(
    private val context: Context,
    private val requiredToken: String = UUID.randomUUID().toString(),
    private val runtimeContext: String = "tab", // "background" | "popup" | "tab"
    private val onOpenTab: (String) -> Unit,
    private val onSendMessageToTab: (extId: String, messageJson: String) -> Unit,
    private val activeTabProvider: () -> Pair<String, String> // (url, title)
) {
    private val validExtIdRegex = Regex("^[a-zA-Z0-9_-]{1,64}$")
    private val extensionsRootCanon: String by lazy {
        runCatching { File(context.filesDir, "extensions").canonicalPath + File.separator }
            .getOrDefault("")
    }

    internal fun isAuthorized(token: String?): Boolean {
        if (requiredToken.isBlank() || token.isNullOrBlank()) return false
        return MessageDigest.isEqual(
            requiredToken.toByteArray(Charsets.UTF_8),
            token.toByteArray(Charsets.UTF_8)
        )
    }

    private fun safeExtId(extId: String?): String? {
        val clean = extId?.trim() ?: return null
        return if (validExtIdRegex.matches(clean)) clean else null
    }

    internal fun resolveConfinedExtensionDir(installDir: String?): File? {
        if (installDir.isNullOrBlank() || extensionsRootCanon.isBlank()) return null
        return runCatching {
            val dir = File(installDir)
            val canon = dir.canonicalPath
            if (canon.startsWith(extensionsRootCanon) && dir.exists() && dir.isDirectory) dir else null
        }.getOrNull()
    }

    private fun prefs(extId: String) =
        context.getSharedPreferences("aa_ext_storage_$extId", Context.MODE_PRIVATE)

    @JavascriptInterface
    fun getStorage(token: String, extId: String, keysJson: String): String {
        if (!isAuthorized(token)) return "{}"
        val cleanId = safeExtId(extId) ?: return "{}"
        val sp = prefs(cleanId)
        val result = JSONObject()
        val trimmed = keysJson.trim()
        if (trimmed.isEmpty() || trimmed == "null" || trimmed == "undefined") {
            sp.all.forEach { (k, v) ->
                result.put(k, parseStoredValue(v?.toString()))
            }
            return result.toString()
        }
        runCatching {
            when {
                trimmed.startsWith("[") -> {
                    val arr = JSONArray(trimmed)
                    for (i in 0 until arr.length()) {
                        val key = arr.optString(i)
                        if (sp.contains(key)) {
                            result.put(key, parseStoredValue(sp.getString(key, null)))
                        }
                    }
                }
                trimmed.startsWith("{") -> {
                    val defaults = JSONObject(trimmed)
                    val keys = defaults.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        if (sp.contains(key)) {
                            result.put(key, parseStoredValue(sp.getString(key, null)))
                        } else {
                            result.put(key, defaults.get(key))
                        }
                    }
                }
                else -> {
                    val key = trimmed.trim('"')
                    if (sp.contains(key)) {
                        result.put(key, parseStoredValue(sp.getString(key, null)))
                    }
                }
            }
        }
        return result.toString()
    }

    @JavascriptInterface
    fun setStorage(token: String, extId: String, dataJson: String) {
        if (!isAuthorized(token)) return
        val cleanId = safeExtId(extId) ?: return
        runCatching {
            val sp = prefs(cleanId)
            val obj = JSONObject(dataJson)
            val editor = sp.edit()
            val changes = JSONObject()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val raw = obj.get(key)
                val existed = sp.contains(key)
                val oldVal = if (existed) parseStoredValue(sp.getString(key, null)) else null
                editor.putString(key, JSONObject().put("v", raw).toString())
                val unchanged = existed && (oldVal?.toString() == raw.toString())
                if (!unchanged) {
                    val delta = JSONObject().put("newValue", raw)
                    if (oldVal != null) delta.put("oldValue", oldVal)
                    changes.put(key, delta)
                }
            }
            editor.apply()
            if (changes.length() > 0) {
                ExtensionRuntimeBus.broadcastStorageChanged(
                    extId = cleanId,
                    changesJson = changes.toString(),
                    areaName = "local",
                    originContext = runtimeContext
                )
            }
        }
    }

    @JavascriptInterface
    fun removeStorage(token: String, extId: String, keysJson: String) {
        if (!isAuthorized(token)) return
        val cleanId = safeExtId(extId) ?: return
        runCatching {
            val sp = prefs(cleanId)
            val editor = sp.edit()
            val changes = JSONObject()
            val trimmed = keysJson.trim()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) {
                    val k = arr.optString(i)
                    if (sp.contains(k)) {
                        val oldVal = parseStoredValue(sp.getString(k, null))
                        if (oldVal != null) changes.put(k, JSONObject().put("oldValue", oldVal))
                    }
                    editor.remove(k)
                }
            } else {
                val k = trimmed.trim('"')
                if (sp.contains(k)) {
                    val oldVal = parseStoredValue(sp.getString(k, null))
                    if (oldVal != null) changes.put(k, JSONObject().put("oldValue", oldVal))
                }
                editor.remove(k)
            }
            editor.apply()
            if (changes.length() > 0) {
                ExtensionRuntimeBus.broadcastStorageChanged(
                    extId = cleanId,
                    changesJson = changes.toString(),
                    areaName = "local",
                    originContext = runtimeContext
                )
            }
        }
    }

    @JavascriptInterface
    fun clearStorage(token: String, extId: String) {
        if (!isAuthorized(token)) return
        val cleanId = safeExtId(extId) ?: return
        val sp = prefs(cleanId)
        val changes = JSONObject()
        sp.all.forEach { (k, v) ->
            val oldVal = parseStoredValue(v?.toString())
            if (oldVal != null) changes.put(k, JSONObject().put("oldValue", oldVal))
        }
        sp.edit().clear().apply()
        if (changes.length() > 0) {
            ExtensionRuntimeBus.broadcastStorageChanged(
                extId = cleanId,
                changesJson = changes.toString(),
                areaName = "local",
                originContext = runtimeContext
            )
        }
    }

    @JavascriptInterface
    fun getI18nMessage(token: String, installDir: String, messageName: String): String {
        if (!isAuthorized(token)) return ""
        val confined = resolveConfinedExtensionDir(installDir) ?: return ""
        val localesMap = ChromeExtensionEngine.loadLocalesMap(confined)
        return localesMap[messageName] ?: ""
    }

    @JavascriptInterface
    fun getActiveTabJson(token: String): String {
        if (!isAuthorized(token)) return "{}"
        val (url, title) = activeTabProvider()
        return JSONObject()
            .put("id", 1)
            .put("index", 0)
            .put("windowId", 1)
            .put("active", true)
            .put("url", url)
            .put("title", title)
            .toString()
    }

    @JavascriptInterface
    fun openTab(token: String, url: String) {
        if (!isAuthorized(token)) return
        val normalized = ChromeExtensionEngine.normalizeExtensionTabUrl(url) ?: return
        onOpenTab(normalized)
    }

    @JavascriptInterface
    fun sendMessageToTab(token: String, extId: String, messageJson: String) {
        if (!isAuthorized(token)) return
        val cleanId = safeExtId(extId) ?: return
        onSendMessageToTab(cleanId, messageJson)
    }

    @JavascriptInterface
    fun sendRuntimeMessage(token: String, extId: String, messageJson: String, requestId: String) {
        if (!isAuthorized(token)) return
        val cleanId = safeExtId(extId) ?: return
        ExtensionRuntimeBus.dispatchMessage(
            extId = cleanId,
            sourceContext = runtimeContext,
            messageJson = messageJson,
            requestId = requestId
        )
    }

    @JavascriptInterface
    fun sendTabMessage(token: String, extId: String, messageJson: String, requestId: String) {
        if (!isAuthorized(token)) return
        val cleanId = safeExtId(extId) ?: return
        ExtensionRuntimeBus.dispatchMessageToActiveTab(
            extId = cleanId,
            messageJson = messageJson,
            requestId = requestId
        )
        onSendMessageToTab(cleanId, messageJson)
    }

    @JavascriptInterface
    fun sendMessageReply(
        token: String,
        extId: String,
        targetContext: String,
        requestId: String,
        replyJson: String
    ) {
        if (!isAuthorized(token)) return
        val cleanId = safeExtId(extId) ?: return
        ExtensionRuntimeBus.sendMessageReply(
            extId = cleanId,
            targetContext = targetContext,
            requestId = requestId,
            replyJson = replyJson
        )
    }

    @JavascriptInterface
    fun setProxySettings(token: String, extId: String, extName: String, detailsJson: String): Boolean {
        if (!isAuthorized(token)) return false
        val cleanId = safeExtId(extId) ?: return false
        return ExtensionRuntimeBus.setProxyFromChromeApi(
            context = context,
            extId = cleanId,
            extName = extName,
            detailsJson = detailsJson
        )
    }

    @JavascriptInterface
    fun clearProxySettings(token: String, extId: String) {
        if (!isAuthorized(token)) return
        val cleanId = safeExtId(extId) ?: return
        ExtensionRuntimeBus.clearProxyFromChromeApi(context, cleanId)
    }

    @JavascriptInterface
    fun getProxySettings(token: String, extId: String): String {
        if (!isAuthorized(token)) return """{"levelOfControl":"controllable_by_this_extension","value":{"mode":"system"}}"""
        val cleanId = safeExtId(extId) ?: return """{"levelOfControl":"controllable_by_this_extension","value":{"mode":"system"}}"""
        return ExtensionRuntimeBus.getProxyDetailsJson(cleanId)
    }

    @JavascriptInterface
    fun updateDynamicDnrRules(token: String, extId: String, extName: String, optionsJson: String) {
        if (!isAuthorized(token)) return
        val cleanId = safeExtId(extId) ?: return
        ExtensionRuntimeBus.updateDynamicDnrRules(context, cleanId, extName, optionsJson)
    }

    @JavascriptInterface
    fun getDynamicDnrRules(token: String, extId: String): String {
        if (!isAuthorized(token)) return "[]"
        val cleanId = safeExtId(extId) ?: return "[]"
        return ExtensionRuntimeBus.getDynamicDnrRulesJson(context, cleanId)
    }

    @JavascriptInterface
    fun updateEnabledDnrRulesets(token: String, extId: String, installDir: String, optionsJson: String) {
        if (!isAuthorized(token)) return
        val cleanId = safeExtId(extId) ?: return
        val confined = resolveConfinedExtensionDir(installDir) ?: return
        ExtensionRuntimeBus.updateEnabledRulesets(context, cleanId, confined.absolutePath, optionsJson)
    }

    @JavascriptInterface
    fun getEnabledDnrRulesets(token: String, extId: String, installDir: String): String {
        if (!isAuthorized(token)) return "[]"
        val cleanId = safeExtId(extId) ?: return "[]"
        val confined = resolveConfinedExtensionDir(installDir) ?: return "[]"
        val sets = ExtensionRuntimeBus.getEnabledRulesets(context, cleanId, confined.absolutePath)
        return JSONArray(sets.toList()).toString()
    }

    @JavascriptInterface
    fun executeScripting(
        token: String,
        extId: String,
        installDir: String,
        action: String,
        injectionJson: String
    ) {
        if (!isAuthorized(token)) return
        val cleanId = safeExtId(extId) ?: return
        val confined = resolveConfinedExtensionDir(installDir) ?: return
        ExtensionRuntimeBus.executeScriptingOnActiveTab(
            extId = cleanId,
            installDir = confined.absolutePath,
            action = action,
            injectionJson = injectionJson
        )
    }

    @JavascriptInterface
    fun registerContentScripts(token: String, extId: String, scriptsJson: String) {
        if (!isAuthorized(token)) return
        val cleanId = safeExtId(extId) ?: return
        ExtensionRuntimeBus.registerDynamicContentScripts(context, cleanId, scriptsJson)
    }

    @JavascriptInterface
    fun unregisterContentScripts(token: String, extId: String) {
        if (!isAuthorized(token)) return
        val cleanId = safeExtId(extId) ?: return
        ExtensionRuntimeBus.unregisterDynamicContentScripts(context, cleanId)
    }

    @JavascriptInterface
    fun getRegisteredContentScripts(token: String, extId: String): String {
        if (!isAuthorized(token)) return "[]"
        val cleanId = safeExtId(extId) ?: return "[]"
        return ExtensionRuntimeBus.getRegisteredContentScriptsJson(cleanId)
    }

    @JavascriptInterface
    fun openOptionsPage(token: String, extId: String) {
        if (!isAuthorized(token)) return
        val cleanId = safeExtId(extId) ?: return
        ExtensionRuntimeBus.requestOpenOptionsPage(cleanId)
    }

    @JavascriptInterface
    fun reloadActiveTab(token: String, extId: String) {
        if (!isAuthorized(token)) return
        val cleanId = safeExtId(extId) ?: return
        ExtensionRuntimeBus.requestReloadActiveTab(cleanId)
    }

    private fun parseStoredValue(wrapper: String?): Any? {
        if (wrapper == null) return null
        return runCatching { JSONObject(wrapper).get("v") }.getOrNull()
    }
}

object ChromeExtensionEngine {

    fun extensionVirtualHost(extId: String): String =
        "ext-${extId.lowercase(Locale.ROOT)}.aabrowse.local"

    fun extensionVirtualBaseUrl(extId: String): String =
        "https://${extensionVirtualHost(extId)}/"

    fun normalizeExtensionTabUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return null
        if (trimmed.startsWith("chrome-extension://", ignoreCase = true)) {
            val parts = parseUrlParts(trimmed) ?: return null
            val extId = parts.host.takeIf { it.isNotBlank() } ?: return null
            val rel = parts.path.trimStart('/')
            val query = parts.query?.takeIf { it.isNotBlank() }?.let { "?$it" }.orEmpty()
            return extensionVirtualBaseUrl(extId) + rel + query
        }
        return trimmed.takeIf { HiddenLinkGuard.isHttpOrHttps(it) }
    }

    fun parseContentScripts(json: String): List<ExtContentScript> {
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        ExtContentScript(
                            matches = obj.optJSONArray("matches").toStringList(),
                            excludeMatches = obj.optJSONArray("excludeMatches").toStringList(),
                            js = obj.optJSONArray("js").toStringList(),
                            css = obj.optJSONArray("css").toStringList(),
                            runAt = obj.optString("runAt", "document_idle"),
                            allFrames = obj.optBoolean("allFrames", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun matchesUrl(url: String, matches: List<String>, excludeMatches: List<String>): Boolean {
        if (url.startsWith("aa://") || url.startsWith("about:")) return false
        if (excludeMatches.any { matchChromePattern(url, it) }) return false
        return matches.any { matchChromePattern(url, it) }
    }

    fun matchChromePattern(url: String, pattern: String): Boolean {
        val p = pattern.trim()
        if (p == "<all_urls>") {
            return url.startsWith("http://", true) ||
                url.startsWith("https://", true) ||
                url.startsWith("file://", true)
        }
        val schemeSep = p.indexOf("://")
        if (schemeSep <= 0) return false
        val patScheme = p.substring(0, schemeSep).lowercase(Locale.ROOT)
        val rest = p.substring(schemeSep + 3)
        val pathStart = rest.indexOf('/')
        val patHost = if (pathStart >= 0) rest.substring(0, pathStart).lowercase(Locale.ROOT) else rest.lowercase(Locale.ROOT)
        val patPath = if (pathStart >= 0) rest.substring(pathStart) else "/*"

        val parts = parseUrlParts(url) ?: return false
        val urlScheme = parts.scheme
        val urlHost = parts.host
        val urlPath = parts.path + (parts.query?.let { "?$it" } ?: "")

        val schemeOk = when (patScheme) {
            "*" -> urlScheme == "http" || urlScheme == "https"
            else -> urlScheme == patScheme
        }
        if (!schemeOk) return false

        val hostOk = when {
            patHost == "*" -> true
            patHost.startsWith("*.") -> {
                val base = patHost.removePrefix("*.")
                urlHost == base || urlHost.endsWith(".$base")
            }
            else -> urlHost == patHost
        }
        if (!hostOk) return false

        val pathRegex = patPath.split("*").joinToString(".*") { Regex.escape(it) }
        return runCatching { Regex("^$pathRegex$").matches(urlPath) }.getOrDefault(false)
    }

    private fun jsonQuote(value: String): String {
        val sb = StringBuilder(value.length + 4)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '/' -> sb.append("\\/")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20 || ch == '\u2028' || ch == '\u2029') {
                    sb.append(String.format(Locale.ROOT, "\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private fun jsonStringMap(map: Map<String, String>): String {
        if (map.isEmpty()) return "{}"
        return map.entries.joinToString(prefix = "{", postfix = "}", separator = ",") { (k, v) ->
            "${jsonQuote(k)}:${jsonQuote(v)}"
        }
    }

    fun buildChromePolyfillScript(
        ext: ExtensionEntity,
        bridgeToken: String = "",
        exposeOnWindow: Boolean = true,
        runtimeContext: String = "tab"
    ): String {
        val extIdQuoted = jsonQuote(ext.id)
        val extNameQuoted = jsonQuote(ext.name)
        val bridgeTokenQuoted = jsonQuote(bridgeToken)
        val baseUrlQuoted = jsonQuote(extensionVirtualBaseUrl(ext.id))
        val installDirQuoted = jsonQuote(ext.installDir)
        val contextQuoted = jsonQuote(runtimeContext)
        val manifestJson = runCatching {
            val f = File(ext.installDir, "manifest.json")
            if (f.exists()) JSONObject(f.readText()).toString() else "{}"
        }.getOrDefault("{}")
        val localesJson = jsonStringMap(loadLocalesMap(File(ext.installDir)))

        val exposeWindowBlock = if (exposeOnWindow) {
            """
                window.__aaExtChrome = window.__aaExtChrome || {};
                window.__aaExtChrome[extId] = chromeApi;
                if (runtimeCtx === 'background' && typeof self !== 'undefined') {
                    try {
                        self.chrome = chromeApi;
                        self.browser = chromeApi;
                        if (typeof self.skipWaiting !== 'function') {
                            self.skipWaiting = function() { return Promise.resolve(); };
                        }
                        if (!self.clients) {
                            self.clients = {
                                claim: function() { return Promise.resolve(); },
                                matchAll: function() { return Promise.resolve([]); }
                            };
                        }
                        if (typeof self.importScripts !== 'function') {
                            self.importScripts = function() {
                                for (var i = 0; i < arguments.length; i++) {
                                    try {
                                        var xhr = new XMLHttpRequest();
                                        xhr.open('GET', chromeApi.runtime.getURL(String(arguments[i])), false);
                                        xhr.send(null);
                                        if (xhr.status >= 200 && xhr.status < 300 && xhr.responseText) {
                                            (0, eval)(xhr.responseText);
                                        }
                                    } catch (e) { console.warn('importScripts error:', e); }
                                }
                            };
                        }
                    } catch (e) {}
                }
            """.trimIndent()
        } else {
            ""
        }

        return """
            (function() {
                var extId = $extIdQuoted;
                var extName = $extNameQuoted;
                var bridgeToken = $bridgeTokenQuoted;
                var runtimeCtx = $contextQuoted;
                ${if (exposeOnWindow) "window.__aaExtChrome = window.__aaExtChrome || {}; if (window.__aaExtChrome[extId]) return window.__aaExtChrome[extId];" else ""}

                var baseUrl = $baseUrlQuoted;
                var installDir = $installDirQuoted;
                var manifestObj = $manifestJson;
                var localesObj = $localesJson;
                var msgListeners = [];
                var storageListeners = [];
                var installedListeners = [];
                var startupListeners = [];
                var proxyChangeListeners = [];
                var alarmListeners = [];
                var alarmTimers = {};
                var pendingReplies = {};
                var reqSeq = 0;

                function resolvePromiseOrCallback(val, cb) {
                    if (typeof cb === 'function') {
                        try { cb(val); } catch(e) {}
                        return undefined;
                    }
                    return Promise.resolve(val);
                }

                function nextReqId() {
                    reqSeq += 1;
                    return runtimeCtx + '_' + extId + '_' + Date.now() + '_' + reqSeq;
                }

                function makeStorageArea(areaName) {
                    return {
                        get: function(keys, cb) {
                            if (typeof keys === 'function') {
                                cb = keys;
                                keys = null;
                            }
                            var out = {};
                            try {
                                if (window.AABrowseExtBridge && bridgeToken) {
                                    var keyStr = (keys === undefined || keys === null) ? 'null' : JSON.stringify(keys);
                                    out = JSON.parse(window.AABrowseExtBridge.getStorage(bridgeToken, extId, keyStr) || '{}');
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback(out, cb);
                        },
                        set: function(items, cb) {
                            try {
                                if (window.AABrowseExtBridge && bridgeToken && items) {
                                    window.AABrowseExtBridge.setStorage(bridgeToken, extId, JSON.stringify(items));
                                    if (runtimeCtx !== 'tab') {
                                        var changes = {};
                                        Object.keys(items).forEach(function(k) {
                                            changes[k] = { newValue: items[k] };
                                        });
                                        storageListeners.forEach(function(fn) {
                                            try { fn(changes, areaName); } catch(e) {}
                                        });
                                    }
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback(undefined, cb);
                        },
                        remove: function(keys, cb) {
                            try {
                                if (window.AABrowseExtBridge && bridgeToken && keys) {
                                    window.AABrowseExtBridge.removeStorage(bridgeToken, extId, JSON.stringify(keys));
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback(undefined, cb);
                        },
                        clear: function(cb) {
                            try {
                                if (window.AABrowseExtBridge && bridgeToken) {
                                    window.AABrowseExtBridge.clearStorage(bridgeToken, extId);
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback(undefined, cb);
                        },
                        getBytesInUse: function(keys, cb) {
                            if (typeof keys === 'function') { cb = keys; }
                            return resolvePromiseOrCallback(0, cb);
                        }
                    };
                }

                var chromeApi = {
                    runtime: {
                        id: extId,
                        lastError: null,
                        getManifest: function() { return manifestObj; },
                        getURL: function(path) {
                            var clean = String(path || '').replace(/^\/+/, '');
                            return baseUrl + clean;
                        },
                        getPlatformInfo: function(cb) {
                            return resolvePromiseOrCallback({ os: 'android', arch: 'arm', nacl_arch: 'arm' }, cb);
                        },
                        openOptionsPage: function(cb) {
                            try {
                                if (window.AABrowseExtBridge && bridgeToken && window.AABrowseExtBridge.openOptionsPage) {
                                    window.AABrowseExtBridge.openOptionsPage(bridgeToken, extId);
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback(undefined, cb);
                        },
                        sendMessage: function(extOrMsg, msgOrOpt, optOrCb, maybeCb) {
                            var message = (typeof extOrMsg === 'string' && arguments.length > 1) ? msgOrOpt : extOrMsg;
                            var cb = null;
                            for (var i = arguments.length - 1; i >= 0; i--) {
                                if (typeof arguments[i] === 'function') { cb = arguments[i]; break; }
                            }
                            var responded = false;
                            var reqId = nextReqId();
                            var promiseResolve = null;
                            var outPromise = typeof cb === 'function' ? undefined : new Promise(function(resolve) {
                                promiseResolve = resolve;
                            });
                            function finishWith(resp) {
                                if (responded) return;
                                responded = true;
                                delete pendingReplies[reqId];
                                if (window.__aaExtPendingReplies) delete window.__aaExtPendingReplies[reqId];
                                if (typeof cb === 'function') {
                                    try { cb(resp); } catch (e) {}
                                } else if (promiseResolve) {
                                    promiseResolve(resp);
                                }
                            }
                            pendingReplies[reqId] = finishWith;
                            window.__aaExtPendingReplies = window.__aaExtPendingReplies || {};
                            window.__aaExtPendingReplies[reqId] = finishWith;

                            msgListeners.forEach(function(fn) {
                                try {
                                    fn(message, { id: extId }, function(resp) {
                                        finishWith(resp);
                                    });
                                } catch (e) {}
                            });

                            try {
                                if (!responded && window.AABrowseExtBridge && bridgeToken && window.AABrowseExtBridge.sendRuntimeMessage) {
                                    window.AABrowseExtBridge.sendRuntimeMessage(bridgeToken, extId, JSON.stringify(message === undefined ? null : message), reqId);
                                }
                            } catch (e) {}

                            setTimeout(function() {
                                if (!responded) finishWith(undefined);
                            }, 1800);

                            return outPromise;
                        },
                        onMessage: {
                            addListener: function(fn) { if (typeof fn === 'function') msgListeners.push(fn); },
                            removeListener: function(fn) { msgListeners = msgListeners.filter(function(f){ return f !== fn; }); },
                            hasListener: function(fn) { return msgListeners.indexOf(fn) !== -1; }
                        },
                        onInstalled: {
                            addListener: function(fn) { if (typeof fn === 'function') installedListeners.push(fn); },
                            removeListener: function(fn) { installedListeners = installedListeners.filter(function(f){ return f !== fn; }); },
                            hasListener: function(fn) { return installedListeners.indexOf(fn) !== -1; }
                        },
                        onStartup: {
                            addListener: function(fn) { if (typeof fn === 'function') startupListeners.push(fn); },
                            removeListener: function(fn) { startupListeners = startupListeners.filter(function(f){ return f !== fn; }); },
                            hasListener: function(fn) { return startupListeners.indexOf(fn) !== -1; }
                        },
                        onConnect: { addListener: function() {}, removeListener: function() {} },
                        connect: function() {
                            return { postMessage: function(){}, onMessage: { addListener: function(){}, removeListener: function(){} }, onDisconnect: { addListener: function(){}, removeListener: function(){} }, disconnect: function(){} };
                        }
                    },
                    extension: {
                        getURL: function(path) {
                            var clean = String(path || '').replace(/^\/+/, '');
                            return baseUrl + clean;
                        }
                    },
                    storage: {
                        local: makeStorageArea('local'),
                        sync: makeStorageArea('sync'),
                        session: makeStorageArea('session'),
                        managed: makeStorageArea('managed'),
                        onChanged: {
                            addListener: function(fn) { if (typeof fn === 'function') storageListeners.push(fn); },
                            removeListener: function(fn) { storageListeners = storageListeners.filter(function(f){ return f !== fn; }); },
                            hasListener: function(fn) { return storageListeners.indexOf(fn) !== -1; }
                        }
                    },
                    i18n: {
                        getUILanguage: function() { return navigator.language || 'en'; },
                        getAcceptLanguages: function(cb) { return resolvePromiseOrCallback([navigator.language || 'en'], cb); },
                        getMessage: function(name, subs) {
                            if (name === '@@extension_id') return extId;
                            var msg = localesObj[name] || '';
                            if (!msg && window.AABrowseExtBridge && bridgeToken) {
                                msg = window.AABrowseExtBridge.getI18nMessage(bridgeToken, installDir, name) || '';
                            }
                            if (Array.isArray(subs)) {
                                subs.forEach(function(s, idx) {
                                    msg = msg.replace('$' + (idx + 1), String(s));
                                });
                            }
                            return msg || name;
                        }
                    },
                    tabs: {
                        query: function(queryInfo, cb) {
                            if (typeof queryInfo === 'function') cb = queryInfo;
                            var tab = { id: 1, index: 0, windowId: 1, active: true, url: location.href, title: document.title };
                            try {
                                if (window.AABrowseExtBridge && bridgeToken) {
                                    tab = JSON.parse(window.AABrowseExtBridge.getActiveTabJson(bridgeToken));
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback([tab], cb);
                        },
                        get: function(tabId, cb) {
                            var tab = { id: tabId || 1, index: 0, windowId: 1, active: true, url: location.href, title: document.title };
                            try {
                                if (window.AABrowseExtBridge && bridgeToken) {
                                    tab = JSON.parse(window.AABrowseExtBridge.getActiveTabJson(bridgeToken));
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback(tab, cb);
                        },
                        getCurrent: function(cb) {
                            return chromeApi.tabs.get(1, cb);
                        },
                        create: function(props, cb) {
                            var resolvedTabUrl = props && props.url ? String(props.url) : '';
                            if (resolvedTabUrl) {
                                try { resolvedTabUrl = new URL(resolvedTabUrl, baseUrl).href; } catch (e) {}
                                if (window.AABrowseExtBridge && bridgeToken) {
                                    window.AABrowseExtBridge.openTab(bridgeToken, resolvedTabUrl);
                                }
                            }
                            return resolvePromiseOrCallback({ id: 2, windowId: 1, url: resolvedTabUrl }, cb);
                        },
                        sendMessage: function(tabId, message, optionsOrCb, maybeCb) {
                            var cb = typeof optionsOrCb === 'function' ? optionsOrCb : maybeCb;
                            var reqId = nextReqId();
                            var responded = false;
                            var promiseResolve = null;
                            var outPromise = typeof cb === 'function' ? undefined : new Promise(function(resolve) {
                                promiseResolve = resolve;
                            });
                            function finishWith(resp) {
                                if (responded) return;
                                responded = true;
                                delete pendingReplies[reqId];
                                if (window.__aaExtPendingReplies) delete window.__aaExtPendingReplies[reqId];
                                if (typeof cb === 'function') {
                                    try { cb(resp); } catch (e) {}
                                } else if (promiseResolve) {
                                    promiseResolve(resp);
                                }
                            }
                            pendingReplies[reqId] = finishWith;
                            window.__aaExtPendingReplies = window.__aaExtPendingReplies || {};
                            window.__aaExtPendingReplies[reqId] = finishWith;
                            try {
                                if (window.AABrowseExtBridge && bridgeToken) {
                                    if (window.AABrowseExtBridge.sendTabMessage) {
                                        window.AABrowseExtBridge.sendTabMessage(bridgeToken, extId, JSON.stringify(message === undefined ? null : message), reqId);
                                    } else {
                                        window.AABrowseExtBridge.sendMessageToTab(bridgeToken, extId, JSON.stringify(message));
                                    }
                                }
                            } catch (e) {}
                            msgListeners.forEach(function(fn) {
                                try { fn(message, { id: extId, tab: { id: tabId } }, finishWith); } catch(e) {}
                            });
                            setTimeout(function() {
                                if (!responded) finishWith(undefined);
                            }, 1800);
                            return outPromise;
                        },
                        reload: function(tabId, props, cb) {
                            var callback = typeof tabId === 'function' ? tabId : (typeof props === 'function' ? props : cb);
                            try {
                                if (window.AABrowseExtBridge && bridgeToken && window.AABrowseExtBridge.reloadActiveTab) {
                                    window.AABrowseExtBridge.reloadActiveTab(bridgeToken, extId);
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback(undefined, callback);
                        },
                        update: function(tabId, updateProps, cb) {
                            var props = (typeof tabId === 'object') ? tabId : updateProps;
                            var callback = (typeof tabId === 'function') ? tabId : ((typeof updateProps === 'function') ? updateProps : cb);
                            var resolvedTabUrl = props && props.url ? String(props.url) : '';
                            if (resolvedTabUrl) {
                                try { resolvedTabUrl = new URL(resolvedTabUrl, baseUrl).href; } catch (e) {}
                                if (window.AABrowseExtBridge && bridgeToken) {
                                    window.AABrowseExtBridge.openTab(bridgeToken, resolvedTabUrl);
                                }
                            }
                            return resolvePromiseOrCallback({ id: 1, windowId: 1, url: resolvedTabUrl }, callback);
                        },
                        onUpdated: { addListener: function() {}, removeListener: function() {} },
                        onActivated: { addListener: function() {}, removeListener: function() {} },
                        onRemoved: { addListener: function() {}, removeListener: function() {} }
                    },
                    windows: {
                        getCurrent: function(opts, cb) {
                            if (typeof opts === 'function') cb = opts;
                            return resolvePromiseOrCallback({ id: 1, focused: true, type: 'normal' }, cb);
                        },
                        getLastFocused: function(opts, cb) {
                            if (typeof opts === 'function') cb = opts;
                            return resolvePromiseOrCallback({ id: 1, focused: true, type: 'normal' }, cb);
                        },
                        getAll: function(opts, cb) {
                            if (typeof opts === 'function') cb = opts;
                            return resolvePromiseOrCallback([{ id: 1, focused: true, type: 'normal' }], cb);
                        }
                    },
                    scripting: {
                        insertCSS: function(inj, cb) {
                            try {
                                if (runtimeCtx === 'tab' && inj && inj.css && typeof document !== 'undefined') {
                                    var st = document.createElement('style');
                                    st.textContent = String(inj.css);
                                    (document.head || document.documentElement).appendChild(st);
                                } else if (window.AABrowseExtBridge && bridgeToken && window.AABrowseExtBridge.executeScripting) {
                                    window.AABrowseExtBridge.executeScripting(bridgeToken, extId, installDir, 'insertCSS', JSON.stringify(inj || {}));
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback(undefined, cb);
                        },
                        removeCSS: function(inj, cb) {
                            try {
                                if (window.AABrowseExtBridge && bridgeToken && window.AABrowseExtBridge.executeScripting) {
                                    window.AABrowseExtBridge.executeScripting(bridgeToken, extId, installDir, 'removeCSS', JSON.stringify(inj || {}));
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback(undefined, cb);
                        },
                        executeScript: function(inj, cb) {
                            try {
                                if (inj && window.AABrowseExtBridge && bridgeToken && window.AABrowseExtBridge.executeScripting) {
                                    var payload = {
                                        files: inj.files || [],
                                        funcSource: typeof inj.func === 'function' ? inj.func.toString() : '',
                                        argsJson: JSON.stringify(inj.args || [])
                                    };
                                    window.AABrowseExtBridge.executeScripting(bridgeToken, extId, installDir, 'executeScript', JSON.stringify(payload));
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback([], cb);
                        },
                        registerContentScripts: function(scripts, cb) {
                            try {
                                if (window.AABrowseExtBridge && bridgeToken && window.AABrowseExtBridge.registerContentScripts) {
                                    window.AABrowseExtBridge.registerContentScripts(bridgeToken, extId, JSON.stringify(scripts || []));
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback(undefined, cb);
                        },
                        getRegisteredContentScripts: function(f, cb) {
                            var callback = typeof f === 'function' ? f : cb;
                            var list = [];
                            try {
                                if (window.AABrowseExtBridge && bridgeToken && window.AABrowseExtBridge.getRegisteredContentScripts) {
                                    list = JSON.parse(window.AABrowseExtBridge.getRegisteredContentScripts(bridgeToken, extId) || '[]');
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback(list, callback);
                        },
                        unregisterContentScripts: function(f, cb) {
                            var callback = typeof f === 'function' ? f : cb;
                            try {
                                if (window.AABrowseExtBridge && bridgeToken && window.AABrowseExtBridge.unregisterContentScripts) {
                                    window.AABrowseExtBridge.unregisterContentScripts(bridgeToken, extId);
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback(undefined, callback);
                        }
                    },
                    proxy: {
                        settings: {
                            set: function(details, cb) {
                                try {
                                    if (window.AABrowseExtBridge && bridgeToken && window.AABrowseExtBridge.setProxySettings) {
                                        window.AABrowseExtBridge.setProxySettings(bridgeToken, extId, extName, JSON.stringify(details || {}));
                                        var updated = JSON.parse(window.AABrowseExtBridge.getProxySettings(bridgeToken, extId) || '{}');
                                        proxyChangeListeners.forEach(function(fn) { try { fn(updated); } catch (e) {} });
                                    }
                                } catch (e) {}
                                return resolvePromiseOrCallback(undefined, cb);
                            },
                            get: function(details, cb) {
                                if (typeof details === 'function') cb = details;
                                var out = { levelOfControl: 'controllable_by_this_extension', value: { mode: 'system' } };
                                try {
                                    if (window.AABrowseExtBridge && bridgeToken && window.AABrowseExtBridge.getProxySettings) {
                                        out = JSON.parse(window.AABrowseExtBridge.getProxySettings(bridgeToken, extId) || '{}');
                                    }
                                } catch (e) {}
                                return resolvePromiseOrCallback(out, cb);
                            },
                            clear: function(details, cb) {
                                if (typeof details === 'function') cb = details;
                                try {
                                    if (window.AABrowseExtBridge && bridgeToken && window.AABrowseExtBridge.clearProxySettings) {
                                        window.AABrowseExtBridge.clearProxySettings(bridgeToken, extId);
                                        var cleared = { levelOfControl: 'controllable_by_this_extension', value: { mode: 'system' } };
                                        proxyChangeListeners.forEach(function(fn) { try { fn(cleared); } catch (e) {} });
                                    }
                                } catch (e) {}
                                return resolvePromiseOrCallback(undefined, cb);
                            },
                            onChange: {
                                addListener: function(fn) { if (typeof fn === 'function') proxyChangeListeners.push(fn); },
                                removeListener: function(fn) { proxyChangeListeners = proxyChangeListeners.filter(function(f){ return f !== fn; }); }
                            }
                        },
                        onProxyError: { addListener: function() {}, removeListener: function() {} }
                    },
                    management: {
                        getSelf: function(cb) {
                            return resolvePromiseOrCallback({
                                id: extId,
                                name: manifestObj.name || extId,
                                version: manifestObj.version || '1.0',
                                enabled: true,
                                installType: 'normal',
                                type: 'extension'
                            }, cb);
                        }
                    },
                    action: {
                        setBadgeText: function(d, cb) { return resolvePromiseOrCallback(undefined, cb); },
                        setBadgeBackgroundColor: function(d, cb) { return resolvePromiseOrCallback(undefined, cb); },
                        setTitle: function(d, cb) { return resolvePromiseOrCallback(undefined, cb); },
                        setPopup: function(d, cb) { return resolvePromiseOrCallback(undefined, cb); },
                        setIcon: function(d, cb) { return resolvePromiseOrCallback(undefined, cb); },
                        onClicked: { addListener: function() {}, removeListener: function() {} }
                    },
                    browserAction: {
                        setBadgeText: function(d, cb) { return resolvePromiseOrCallback(undefined, cb); },
                        setBadgeBackgroundColor: function(d, cb) { return resolvePromiseOrCallback(undefined, cb); },
                        setTitle: function(d, cb) { return resolvePromiseOrCallback(undefined, cb); },
                        setPopup: function(d, cb) { return resolvePromiseOrCallback(undefined, cb); },
                        setIcon: function(d, cb) { return resolvePromiseOrCallback(undefined, cb); },
                        onClicked: { addListener: function() {}, removeListener: function() {} }
                    },
                    permissions: {
                        contains: function(p, cb) { return resolvePromiseOrCallback(true, cb); },
                        request: function(p, cb) { return resolvePromiseOrCallback(true, cb); },
                        remove: function(p, cb) { return resolvePromiseOrCallback(true, cb); },
                        getAll: function(cb) { return resolvePromiseOrCallback({ permissions: manifestObj.permissions || [], origins: ['<all_urls>'] }, cb); },
                        onAdded: { addListener: function() {}, removeListener: function() {} },
                        onRemoved: { addListener: function() {}, removeListener: function() {} }
                    },
                    alarms: {
                        create: function(name, info) {
                            var alarmName = (typeof name === 'string') ? name : '';
                            var alarmInfo = (typeof name === 'object') ? name : (info || {});
                            if (alarmTimers[alarmName]) {
                                clearTimeout(alarmTimers[alarmName]);
                                clearInterval(alarmTimers[alarmName]);
                            }
                            var delayMs = ((alarmInfo && alarmInfo.delayInMinutes) ? alarmInfo.delayInMinutes * 60000 : 1000);
                            var periodMs = (alarmInfo && alarmInfo.periodInMinutes) ? alarmInfo.periodInMinutes * 60000 : 0;
                            alarmTimers[alarmName] = setTimeout(function() {
                                var ev = { name: alarmName, scheduledTime: Date.now() };
                                alarmListeners.forEach(function(fn) { try { fn(ev); } catch (e) {} });
                                if (periodMs > 0) {
                                    alarmTimers[alarmName] = setInterval(function() {
                                        var evLoop = { name: alarmName, scheduledTime: Date.now() };
                                        alarmListeners.forEach(function(fn) { try { fn(evLoop); } catch (e) {} });
                                    }, Math.max(periodMs, 5000));
                                }
                            }, Math.max(delayMs, 250));
                        },
                        get: function(n, cb) { return resolvePromiseOrCallback(null, typeof n === 'function' ? n : cb); },
                        getAll: function(cb) { return resolvePromiseOrCallback([], cb); },
                        clear: function(n, cb) {
                            var key = (typeof n === 'string') ? n : '';
                            if (alarmTimers[key]) {
                                clearTimeout(alarmTimers[key]);
                                clearInterval(alarmTimers[key]);
                                delete alarmTimers[key];
                            }
                            return resolvePromiseOrCallback(true, typeof n === 'function' ? n : cb);
                        },
                        onAlarm: {
                            addListener: function(fn) { if (typeof fn === 'function') alarmListeners.push(fn); },
                            removeListener: function(fn) { alarmListeners = alarmListeners.filter(function(f){ return f !== fn; }); }
                        }
                    },
                    contextMenus: {
                        create: function() {},
                        removeAll: function(cb) { return resolvePromiseOrCallback(undefined, cb); },
                        onClicked: { addListener: function() {}, removeListener: function() {} }
                    },
                    declarativeNetRequest: {
                        getDynamicRules: function(cb) {
                            var rules = [];
                            try {
                                if (window.AABrowseExtBridge && bridgeToken && window.AABrowseExtBridge.getDynamicDnrRules) {
                                    rules = JSON.parse(window.AABrowseExtBridge.getDynamicDnrRules(bridgeToken, extId) || '[]');
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback(rules, cb);
                        },
                        updateDynamicRules: function(opts, cb) {
                            try {
                                if (window.AABrowseExtBridge && bridgeToken && window.AABrowseExtBridge.updateDynamicDnrRules) {
                                    window.AABrowseExtBridge.updateDynamicDnrRules(bridgeToken, extId, extName, JSON.stringify(opts || {}));
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback(undefined, cb);
                        },
                        getEnabledRulesets: function(cb) {
                            var sets = [];
                            try {
                                if (window.AABrowseExtBridge && bridgeToken && window.AABrowseExtBridge.getEnabledDnrRulesets) {
                                    sets = JSON.parse(window.AABrowseExtBridge.getEnabledDnrRulesets(bridgeToken, extId, installDir) || '[]');
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback(sets, cb);
                        },
                        updateEnabledRulesets: function(opts, cb) {
                            try {
                                if (window.AABrowseExtBridge && bridgeToken && window.AABrowseExtBridge.updateEnabledDnrRulesets) {
                                    window.AABrowseExtBridge.updateEnabledDnrRulesets(bridgeToken, extId, installDir, JSON.stringify(opts || {}));
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback(undefined, cb);
                        }
                    }
                };

                $exposeWindowBlock
                window.__aaExtMsgDispatchers = window.__aaExtMsgDispatchers || {};
                window.__aaExtMsgDispatchers[extId] = window.__aaExtMsgDispatchers[extId] || [];
                window.__aaExtMsgDispatchers[extId].push(function(msgJson, requestId, sourceCtx) {
                    try {
                        var parsed = JSON.parse(msgJson);
                        var replied = false;
                        msgListeners.forEach(function(fn) {
                            try {
                                fn(parsed, { id: extId }, function(resp) {
                                    if (!replied && requestId && sourceCtx && window.AABrowseExtBridge && bridgeToken && window.AABrowseExtBridge.sendMessageReply) {
                                        replied = true;
                                        window.AABrowseExtBridge.sendMessageReply(
                                            bridgeToken,
                                            extId,
                                            sourceCtx,
                                            requestId,
                                            JSON.stringify(resp === undefined ? null : resp)
                                        );
                                    }
                                });
                            } catch (e) {}
                        });
                    } catch (e) {}
                });

                window.__aaExtDispatchMessage = window.__aaExtDispatchMessage || function(targetId, msgJson) {
                    var list = window.__aaExtMsgDispatchers && window.__aaExtMsgDispatchers[targetId];
                    if (Array.isArray(list)) {
                        list.forEach(function(fn) { try { fn(msgJson, '', ''); } catch(e) {} });
                    }
                };

                window.__aaExtOnExternalMessage = window.__aaExtOnExternalMessage || function(targetId, msgJson, requestId, sourceCtx) {
                    var list = window.__aaExtMsgDispatchers && window.__aaExtMsgDispatchers[targetId];
                    if (Array.isArray(list)) {
                        list.forEach(function(fn) { try { fn(msgJson, requestId, sourceCtx); } catch(e) {} });
                    }
                };

                window.__aaExtPendingReplies = window.__aaExtPendingReplies || {};
                window.__aaExtResolveMessage = window.__aaExtResolveMessage || function(requestId, replyJson) {
                    var resolver = window.__aaExtPendingReplies && window.__aaExtPendingReplies[requestId];
                    if (typeof resolver === 'function') {
                        var parsedReply = undefined;
                        try { parsedReply = JSON.parse(replyJson); } catch (e) {}
                        resolver(parsedReply);
                    }
                };

                window.__aaExtStorageDispatchers = window.__aaExtStorageDispatchers || {};
                window.__aaExtStorageDispatchers[extId] = window.__aaExtStorageDispatchers[extId] || [];
                window.__aaExtStorageDispatchers[extId].push(function(changesJson, areaName) {
                    try {
                        var parsedChanges = JSON.parse(changesJson || '{}');
                        storageListeners.forEach(function(fn) {
                            try { fn(parsedChanges, areaName || 'local'); } catch (e) {}
                        });
                    } catch (e) {}
                });

                window.__aaExtDispatchStorageChanged = window.__aaExtDispatchStorageChanged || function(targetId, changesJson, areaName) {
                    var list = window.__aaExtStorageDispatchers && window.__aaExtStorageDispatchers[targetId];
                    if (Array.isArray(list)) {
                        list.forEach(function(fn) { try { fn(changesJson, areaName); } catch (e) {} });
                    }
                };

                window.__aaExtTriggerLifecycle = function() {
                    window.__aaExtLifecycleFired = window.__aaExtLifecycleFired || {};
                    if (window.__aaExtLifecycleFired[extId]) return;
                    window.__aaExtLifecycleFired[extId] = true;
                    installedListeners.forEach(function(fn) {
                        try { fn({ reason: 'update' }); } catch (e) {}
                    });
                    startupListeners.forEach(function(fn) {
                        try { fn(); } catch (e) {}
                    });
                };

                return chromeApi;
            })()
        """.trimIndent()
    }

    fun buildInjectionPayloadForPage(
        ext: ExtensionEntity,
        pageUrl: String,
        targetRunAt: String,
        bridgeToken: String = ""
    ): String? {
        val staticScripts = parseContentScripts(ext.contentScriptsJson)
        val dynamicScripts = ExtensionRuntimeBus.getDynamicContentScripts(ext.id)
        val scripts = staticScripts + dynamicScripts
        val matching = scripts.mapIndexedNotNull { idx, cs ->
            if (cs.runAt == targetRunAt && matchesUrl(pageUrl, cs.matches, cs.excludeMatches)) {
                idx to cs
            } else null
        }
        if (matching.isEmpty()) return null

        val installDir = File(ext.installDir)
        if (!installDir.exists()) return null

        val polyfillExpr = buildChromePolyfillScript(
            ext = ext,
            bridgeToken = bridgeToken,
            exposeOnWindow = false,
            runtimeContext = "tab"
        )

        val entryKeys = matching.map { (idx, _) -> JSONObject.quote("${ext.id}:$targetRunAt:$idx") }

        val sb = StringBuilder()
        sb.append("(function() {\n")
        sb.append("window.__aaExtInjected = window.__aaExtInjected || {};\n")
        sb.append("var __aaNeedInject = false;\n")
        entryKeys.forEach { keyQ ->
            sb.append("if (!window.__aaExtInjected[$keyQ]) __aaNeedInject = true;\n")
        }
        sb.append("if (!__aaNeedInject) return;\n")
        sb.append("var __aaLocalChrome = ").append(polyfillExpr).append(";\n")

        matching.forEachIndexed { listPos, (idx, cs) ->
            val entryKeyQuoted = entryKeys[listPos]
            sb.append("(function() {\n")
            sb.append("if (window.__aaExtInjected[$entryKeyQuoted]) return;\n")
            sb.append("window.__aaExtInjected[$entryKeyQuoted] = true;\n")

            cs.css.forEach { cssPath ->
                val f = resolveSafeFile(installDir, cssPath)
                if (f != null && f.exists()) {
                    val rawCssText = runCatching { f.readText() }.getOrNull()
                    if (!rawCssText.isNullOrBlank()) {
                        val cssText = rawCssText.replace("__MSG_@@extension_id__", ext.id)
                        val quotedCss = JSONObject.quote(cssText)
                        val styleId = JSONObject.quote("aa-ext-css-${ext.id}-$idx-${cssPath.hashCode()}")
                        sb.append(
                            """
                            (function() {
                                var id = $styleId;
                                var el = document.getElementById(id);
                                if (!el) {
                                    el = document.createElement('style');
                                    el.id = id;
                                    (document.head || document.documentElement).appendChild(el);
                                }
                                el.textContent = $quotedCss;
                            })();
                            """.trimIndent()
                        ).append("\n")
                    }
                }
            }

            val jsChunks = cs.js.mapNotNull { jsPath ->
                val f = resolveSafeFile(installDir, jsPath)
                if (f != null && f.exists()) {
                    runCatching { f.readText() }.getOrNull()?.takeIf { it.isNotBlank() }
                } else null
            }
            if (jsChunks.isNotEmpty()) {
                val extIdQuoted = JSONObject.quote(ext.id)
                val combinedJs = jsChunks.joinToString("\n;\n")
                sb.append("(function(chrome, browser) {\n")
                sb.append("try {\n")
                sb.append(combinedJs).append("\n")
                sb.append("} catch (__aaExtErr) {\n")
                sb.append("console.warn('AA Extension [' + $extIdQuoted + '] error:', __aaExtErr);\n")
                sb.append("}\n")
                sb.append("})(__aaLocalChrome, __aaLocalChrome);\n")
            }
            sb.append("})();\n")
        }
        sb.append("})();\n")
        return sb.toString()
    }

    fun interceptExtensionAssetRequest(
        ext: ExtensionEntity,
        requestUrl: String,
        bridgeToken: String = "",
        runtimeContext: String = "tab"
    ): WebResourceResponse? {
        val parts = parseUrlParts(requestUrl) ?: return null
        val isVirtualHost = parts.host == extensionVirtualHost(ext.id)
        val isChromeExtensionScheme = parts.scheme == "chrome-extension" &&
            parts.host == ext.id.lowercase(Locale.ROOT)
        if (!isVirtualHost && !isChromeExtensionScheme) return null

        val relPath = parts.path.trimStart('/')
            .let { if (it.isEmpty()) ext.popupPath ?: "index.html" else it }

        if (relPath == "__aa_ext_bootstrap.js") {
            val polyfill = buildChromePolyfillScript(
                ext = ext,
                bridgeToken = bridgeToken,
                exposeOnWindow = true,
                runtimeContext = runtimeContext
            )
            val extIdQ = jsonQuote(ext.id)
            val bootstrapJs = "$polyfill;\nwindow.chrome = window.__aaExtChrome[$extIdQ];\nwindow.browser = window.chrome;\n"
            val bootstrapHeaders = mapOf(
                "Access-Control-Allow-Origin" to "*",
                "X-Content-Type-Options" to "nosniff",
                "Cache-Control" to "no-cache"
            )
            return WebResourceResponse(
                "application/javascript",
                "utf-8",
                200,
                "OK",
                bootstrapHeaders,
                ByteArrayInputStream(bootstrapJs.toByteArray(Charsets.UTF_8))
            )
        }

        if (relPath == "__aa_ext_background.html") {
            val bg = ChromeExtensionManager.parseBackgroundConfig(ext)
            val scriptTags = buildString {
                append("<script src=\"/__aa_ext_bootstrap.js\"></script>\n")
                val sw = bg.serviceWorker
                if (!sw.isNullOrBlank()) {
                    val cleanSw = sw.trim().replace(Regex("^(?:\\./|/)+"), "")
                    if (bg.isModule) {
                        append("<script type=\"module\" src=\"/$cleanSw\"></script>\n")
                    } else {
                        append("<script src=\"/$cleanSw\"></script>\n")
                    }
                }
                bg.scripts.forEach { s ->
                    val cleanS = s.trim().replace(Regex("^(?:\\./|/)+"), "")
                    append("<script src=\"/$cleanS\"></script>\n")
                }
            }
            val bgHtml = "<!DOCTYPE html><html><head><meta charset=\"utf-8\">$scriptTags</head><body></body></html>"
            val bgHeaders = mapOf(
                "Access-Control-Allow-Origin" to "*",
                "X-Content-Type-Options" to "nosniff",
                "Cache-Control" to "no-cache"
            )
            return WebResourceResponse(
                "text/html",
                "utf-8",
                200,
                "OK",
                bgHeaders,
                ByteArrayInputStream(bgHtml.toByteArray(Charsets.UTF_8))
            )
        }

        val file = resolveSafeFile(File(ext.installDir), relPath) ?: return null
        if (!file.exists() || !file.isFile) {
            return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        }

        val mime = guessMimeType(file.name)
        val isHtml = mime == "text/html"
        val headers = mapOf(
            "Access-Control-Allow-Origin" to if (isHtml) extensionVirtualBaseUrl(ext.id).trimEnd('/') else "*",
            "Access-Control-Allow-Methods" to "GET, HEAD, OPTIONS",
            "Access-Control-Allow-Headers" to "*",
            "X-Content-Type-Options" to "nosniff",
            "Cache-Control" to "no-cache"
        )
        if (isHtml) {
            val rawHtml = runCatching { file.readText() }.getOrNull()
            if (rawHtml != null) {
                val bootstrapTag = "<script src=\"/__aa_ext_bootstrap.js\"></script>"
                val headMatch = Regex("(?i)<head[^>]*>").find(rawHtml)
                val injectedHtml = if (headMatch != null) {
                    val idx = headMatch.range.last + 1
                    rawHtml.substring(0, idx) + bootstrapTag + rawHtml.substring(idx)
                } else {
                    bootstrapTag + rawHtml
                }
                return WebResourceResponse(
                    mime,
                    "utf-8",
                    200,
                    "OK",
                    headers,
                    ByteArrayInputStream(injectedHtml.toByteArray(Charsets.UTF_8))
                )
            }
        }
        return WebResourceResponse(mime, "utf-8", 200, "OK", headers, FileInputStream(file))
    }

    fun loadLocalesMap(installDir: File): Map<String, String> {
        val manifestFile = File(installDir, "manifest.json")
        val defaultLocale = runCatching {
            if (manifestFile.exists()) JSONObject(manifestFile.readText()).optString("default_locale", "en")
            else "en"
        }.getOrDefault("en")

        val candidates = listOf(
            File(installDir, "_locales/$defaultLocale/messages.json"),
            File(installDir, "_locales/en/messages.json"),
            File(installDir, "_locales/en_US/messages.json")
        )
        val msgFile = candidates.firstOrNull { it.exists() }
            ?: File(installDir, "_locales").listFiles()?.firstOrNull { File(it, "messages.json").exists() }
                ?.let { File(it, "messages.json") }
            ?: return emptyMap()

        return runCatching {
            val obj = JSONObject(msgFile.readText())
            val map = mutableMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val msg = obj.optJSONObject(key)?.optString("message") ?: continue
                map[key] = msg
            }
            map
        }.getOrDefault(emptyMap())
    }

    fun resolveSafeFile(rootDir: File, relativePath: String): File? {
        val clean = relativePath.trimStart('/').replace('\\', '/')
        val candidate = File(rootDir, clean)
        return runCatching {
            val rootCanon = rootDir.canonicalPath + File.separator
            val candCanon = candidate.canonicalPath
            if (candCanon.startsWith(rootCanon) || candCanon == rootDir.canonicalPath) candidate else null
        }.getOrNull()
    }

    private fun guessMimeType(fileName: String): String {
        val lower = fileName.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".html") || lower.endsWith(".htm") -> "text/html"
            lower.endsWith(".js") || lower.endsWith(".mjs") -> "application/javascript"
            lower.endsWith(".css") -> "text/css"
            lower.endsWith(".json") -> "application/json"
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
            lower.endsWith(".svg") -> "image/svg+xml"
            lower.endsWith(".webp") -> "image/webp"
            lower.endsWith(".woff2") -> "font/woff2"
            lower.endsWith(".woff") -> "font/woff"
            lower.endsWith(".wasm") -> "application/wasm"
            else -> "application/octet-stream"
        }
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until length()) {
                val v = optString(i)
                if (v.isNotBlank()) add(v)
            }
        }
    }
}
