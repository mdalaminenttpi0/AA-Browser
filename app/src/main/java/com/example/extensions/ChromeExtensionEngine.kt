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
            val obj = JSONObject(dataJson)
            val editor = prefs(cleanId).edit()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val raw = obj.get(key)
                editor.putString(key, JSONObject().put("v", raw).toString())
            }
            editor.apply()
        }
    }

    @JavascriptInterface
    fun removeStorage(token: String, extId: String, keysJson: String) {
        if (!isAuthorized(token)) return
        val cleanId = safeExtId(extId) ?: return
        runCatching {
            val editor = prefs(cleanId).edit()
            val trimmed = keysJson.trim()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) editor.remove(arr.optString(i))
            } else {
                editor.remove(trimmed.trim('"'))
            }
            editor.apply()
        }
    }

    @JavascriptInterface
    fun clearStorage(token: String, extId: String) {
        if (!isAuthorized(token)) return
        val cleanId = safeExtId(extId) ?: return
        prefs(cleanId).edit().clear().apply()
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
        if (HiddenLinkGuard.isHttpOrHttps(url)) {
            onOpenTab(url.trim())
        }
    }

    @JavascriptInterface
    fun sendMessageToTab(token: String, extId: String, messageJson: String) {
        if (!isAuthorized(token)) return
        val cleanId = safeExtId(extId) ?: return
        onSendMessageToTab(cleanId, messageJson)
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
        exposeOnWindow: Boolean = true
    ): String {
        val extIdQuoted = jsonQuote(ext.id)
        val bridgeTokenQuoted = jsonQuote(bridgeToken)
        val baseUrlQuoted = jsonQuote(extensionVirtualBaseUrl(ext.id))
        val installDirQuoted = jsonQuote(ext.installDir)
        val manifestJson = runCatching {
            val f = File(ext.installDir, "manifest.json")
            if (f.exists()) JSONObject(f.readText()).toString() else "{}"
        }.getOrDefault("{}")
        val localesJson = jsonStringMap(loadLocalesMap(File(ext.installDir)))

        val exposeWindowBlock = if (exposeOnWindow) {
            """
                window.__aaExtChrome = window.__aaExtChrome || {};
                window.__aaExtChrome[extId] = chromeApi;
            """.trimIndent()
        } else {
            ""
        }

        return """
            (function() {
                var extId = $extIdQuoted;
                var bridgeToken = $bridgeTokenQuoted;
                ${if (exposeOnWindow) "window.__aaExtChrome = window.__aaExtChrome || {}; if (window.__aaExtChrome[extId]) return window.__aaExtChrome[extId];" else ""}

                var baseUrl = $baseUrlQuoted;
                var installDir = $installDirQuoted;
                var manifestObj = $manifestJson;
                var localesObj = $localesJson;
                var msgListeners = [];
                var storageListeners = [];

                function resolvePromiseOrCallback(val, cb) {
                    if (typeof cb === 'function') {
                        try { cb(val); } catch(e) {}
                        return undefined;
                    }
                    return Promise.resolve(val);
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
                                    var changes = {};
                                    Object.keys(items).forEach(function(k) {
                                        changes[k] = { newValue: items[k] };
                                    });
                                    storageListeners.forEach(function(fn) {
                                        try { fn(changes, areaName); } catch(e) {}
                                    });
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
                            return resolvePromiseOrCallback(undefined, cb);
                        },
                        sendMessage: function(extOrMsg, msgOrOpt, optOrCb, maybeCb) {
                            var message = (typeof extOrMsg === 'string' && arguments.length > 1) ? msgOrOpt : extOrMsg;
                            var cb = null;
                            for (var i = arguments.length - 1; i >= 0; i--) {
                                if (typeof arguments[i] === 'function') { cb = arguments[i]; break; }
                            }
                            var responded = false;
                            msgListeners.forEach(function(fn) {
                                try {
                                    fn(message, { id: extId }, function(resp) {
                                        responded = true;
                                        if (typeof cb === 'function') cb(resp);
                                    });
                                } catch (e) {}
                            });
                            return typeof cb === 'function' ? undefined : Promise.resolve(undefined);
                        },
                        onMessage: {
                            addListener: function(fn) { if (typeof fn === 'function') msgListeners.push(fn); },
                            removeListener: function(fn) { msgListeners = msgListeners.filter(function(f){ return f !== fn; }); },
                            hasListener: function(fn) { return msgListeners.indexOf(fn) !== -1; }
                        },
                        onInstalled: { addListener: function() {}, removeListener: function() {} },
                        onStartup: { addListener: function() {}, removeListener: function() {} },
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
                            if (props && props.url && window.AABrowseExtBridge && bridgeToken) {
                                window.AABrowseExtBridge.openTab(bridgeToken, props.url);
                            }
                            return resolvePromiseOrCallback({ id: 2, windowId: 1, url: props ? props.url : '' }, cb);
                        },
                        sendMessage: function(tabId, message, optionsOrCb, maybeCb) {
                            var cb = typeof optionsOrCb === 'function' ? optionsOrCb : maybeCb;
                            try {
                                if (window.AABrowseExtBridge && bridgeToken) {
                                    window.AABrowseExtBridge.sendMessageToTab(bridgeToken, extId, JSON.stringify(message));
                                }
                            } catch (e) {}
                            msgListeners.forEach(function(fn) {
                                try { fn(message, { id: extId, tab: { id: tabId } }, function(r){ if (cb) cb(r); }); } catch(e) {}
                            });
                            return typeof cb === 'function' ? undefined : Promise.resolve(undefined);
                        },
                        reload: function(tabId, props, cb) {
                            return resolvePromiseOrCallback(undefined, typeof tabId === 'function' ? tabId : (typeof props === 'function' ? props : cb));
                        },
                        update: function(tabId, updateProps, cb) {
                            var props = (typeof tabId === 'object') ? tabId : updateProps;
                            var callback = (typeof tabId === 'function') ? tabId : ((typeof updateProps === 'function') ? updateProps : cb);
                            if (props && props.url && window.AABrowseExtBridge && bridgeToken) {
                                window.AABrowseExtBridge.openTab(bridgeToken, props.url);
                            }
                            return resolvePromiseOrCallback({ id: 1, windowId: 1, url: props ? props.url : '' }, callback);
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
                                if (inj && inj.css && typeof document !== 'undefined') {
                                    var st = document.createElement('style');
                                    st.textContent = String(inj.css);
                                    (document.head || document.documentElement).appendChild(st);
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback(undefined, cb);
                        },
                        removeCSS: function(inj, cb) { return resolvePromiseOrCallback(undefined, cb); },
                        executeScript: function(inj, cb) { return resolvePromiseOrCallback([], cb); },
                        registerContentScripts: function(s, cb) { return resolvePromiseOrCallback(undefined, cb); },
                        getRegisteredContentScripts: function(f, cb) { return resolvePromiseOrCallback([], typeof f === 'function' ? f : cb); },
                        unregisterContentScripts: function(f, cb) { return resolvePromiseOrCallback(undefined, typeof f === 'function' ? f : cb); }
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
                        create: function() {},
                        get: function(n, cb) { return resolvePromiseOrCallback(null, typeof n === 'function' ? n : cb); },
                        getAll: function(cb) { return resolvePromiseOrCallback([], cb); },
                        clear: function(n, cb) { return resolvePromiseOrCallback(true, typeof n === 'function' ? n : cb); },
                        onAlarm: { addListener: function() {}, removeListener: function() {} }
                    },
                    contextMenus: {
                        create: function() {},
                        removeAll: function(cb) { return resolvePromiseOrCallback(undefined, cb); },
                        onClicked: { addListener: function() {}, removeListener: function() {} }
                    },
                    declarativeNetRequest: {
                        getDynamicRules: function(cb) { return resolvePromiseOrCallback([], cb); },
                        updateDynamicRules: function(o, cb) { return resolvePromiseOrCallback(undefined, cb); },
                        getEnabledRulesets: function(cb) { return resolvePromiseOrCallback([], cb); },
                        updateEnabledRulesets: function(o, cb) { return resolvePromiseOrCallback(undefined, cb); }
                    }
                };

                $exposeWindowBlock
                window.__aaExtMsgDispatchers = window.__aaExtMsgDispatchers || {};
                window.__aaExtMsgDispatchers[extId] = window.__aaExtMsgDispatchers[extId] || [];
                window.__aaExtMsgDispatchers[extId].push(function(msgJson) {
                    try {
                        var parsed = JSON.parse(msgJson);
                        msgListeners.forEach(function(fn) {
                            try { fn(parsed, { id: extId }, function() {}); } catch (e) {}
                        });
                    } catch (e) {}
                });
                window.__aaExtDispatchMessage = function(targetId, msgJson) {
                    var list = window.__aaExtMsgDispatchers && window.__aaExtMsgDispatchers[targetId];
                    if (Array.isArray(list)) {
                        list.forEach(function(fn) { try { fn(msgJson); } catch(e) {} });
                    }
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
        val scripts = parseContentScripts(ext.contentScriptsJson)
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
            exposeOnWindow = false
        )

        val sb = StringBuilder()
        sb.append("(function() {\n")
        sb.append("window.__aaExtInjected = window.__aaExtInjected || {};\n")
        sb.append("var __aaLocalChrome = ").append(polyfillExpr).append(";\n")

        matching.forEach { (idx, cs) ->
            val entryKeyQuoted = JSONObject.quote("${ext.id}:$targetRunAt:$idx")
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
        }
        sb.append("})();\n")
        return sb.toString()
    }

    fun interceptExtensionAssetRequest(
        ext: ExtensionEntity,
        requestUrl: String,
        bridgeToken: String = ""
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
                exposeOnWindow = true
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
