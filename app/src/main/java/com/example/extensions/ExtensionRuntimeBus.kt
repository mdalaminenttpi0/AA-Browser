package com.example.extensions

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.webkit.WebView
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.adblock.parseUrlParts
import com.example.browser.DohTunnelProxy
import com.example.data.local.ExtensionEntity
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.lang.ref.WeakReference
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

enum class DnrActionType {
    BLOCK,
    ALLOW,
    ALLOW_ALL_REQUESTS
}

data class DnrRuleSpec(
    val id: Int,
    val priority: Int = 1,
    val actionType: DnrActionType,
    val urlFilter: String? = null,
    val regexFilter: String? = null,
    val requestDomains: Set<String> = emptySet(),
    val excludedRequestDomains: Set<String> = emptySet(),
    val initiatorDomains: Set<String> = emptySet(),
    val excludedInitiatorDomains: Set<String> = emptySet(),
    val isUrlFilterCaseSensitive: Boolean = false,
    val extensionId: String = "",
    val extensionName: String = ""
)

data class ExtensionBackgroundSpec(
    val serviceWorker: String? = null,
    val isModule: Boolean = false,
    val scripts: List<String> = emptyList(),
    val page: String? = null
) {
    val hasBackground: Boolean
        get() = !serviceWorker.isNullOrBlank() || scripts.isNotEmpty() || !page.isNullOrBlank()
}

data class ExtensionProxySpec(
    val extensionId: String,
    val extensionName: String,
    val mode: String, // "fixed_servers", "direct", "system", "pac_script"
    val scheme: String = "http", // "http", "https", "socks4", "socks5"
    val host: String = "",
    val port: Int = 0,
    val bypassList: List<String> = emptyList(),
    val username: String? = null,
    val password: String? = null
) {
    val isActiveFixedProxy: Boolean
        get() = mode.equals("fixed_servers", ignoreCase = true) &&
            host.isNotBlank() &&
            port in 1..65535
}

sealed interface ExtensionHostCommand {
    data class EvaluateOnActiveTab(
        val extensionId: String,
        val jsCode: String,
        val callbackRequestId: String? = null
    ) : ExtensionHostCommand

    data class OpenOptionsPage(val extensionId: String) : ExtensionHostCommand
    data class ReloadActiveTab(val extensionId: String) : ExtensionHostCommand
}

/**
 * Safely decodes raster extension icon files (PNG/WEBP/JPEG) at thumbnail resolution
 * without OOM or crash on malformed/SVG icons.
 */
fun decodeSafeExtensionBitmap(path: String?, targetPx: Int = 96): ImageBitmap? {
    if (path.isNullOrBlank()) return null
    val lower = path.lowercase(Locale.ROOT)
    if (lower.endsWith(".svg") || lower.endsWith(".xml")) return null
    return runCatching {
        val file = File(path)
        if (!file.exists() || !file.isFile) return null
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        var sample = 1
        while ((boundsOpts.outWidth / sample) > targetPx * 2 ||
            (boundsOpts.outHeight / sample) > targetPx * 2
        ) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample.coerceAtLeast(1)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeFile(path, decodeOpts)?.asImageBitmap()
    }.getOrNull()
}

object ExtensionRuntimeBus {

    private val backgroundWebViews = ConcurrentHashMap<String, WeakReference<WebView>>()
    private val popupWebViews = ConcurrentHashMap<String, WeakReference<WebView>>()
    private val tabWebViews = ConcurrentHashMap<String, WeakReference<WebView>>()
    private val proxyConfigs = ConcurrentHashMap<String, ExtensionProxySpec>()
    private val dynamicDnrRulesByExt = ConcurrentHashMap<String, List<DnrRuleSpec>>()
    private val reloadTimestampsByExt = ConcurrentHashMap<String, MutableList<Long>>()
    @Volatile
    private var lastRestoredSignature: String? = null
    private val enabledRulesetsByExt = ConcurrentHashMap<String, Set<String>>()
    private val dynamicScriptsByExt = ConcurrentHashMap<String, List<ExtContentScript>>()

    private val versionCounter = AtomicLong(1L)
    private val _runtimeVersion = MutableStateFlow(1L)
    val runtimeVersion: StateFlow<Long> = _runtimeVersion.asStateFlow()

    private val _hostCommands = MutableSharedFlow<ExtensionHostCommand>(extraBufferCapacity = 64)
    val hostCommands: SharedFlow<ExtensionHostCommand> = _hostCommands.asSharedFlow()

    private val _activeProxySpec = MutableStateFlow<ExtensionProxySpec?>(null)
    val activeProxySpec: StateFlow<ExtensionProxySpec?> = _activeProxySpec.asStateFlow()

    private fun bumpVersion() {
        _runtimeVersion.value = versionCounter.incrementAndGet()
    }

    fun registerBackgroundWebView(extId: String, webView: WebView) {
        backgroundWebViews[extId] = WeakReference(webView)
    }

    fun unregisterBackgroundWebView(extId: String, webView: WebView? = null) {
        if (webView == null) {
            backgroundWebViews.remove(extId)
        } else {
            val current = backgroundWebViews[extId]?.get()
            if (current == null || current === webView) {
                backgroundWebViews.remove(extId)
            }
        }
    }

    fun registerPopupWebView(extId: String, webView: WebView) {
        popupWebViews[extId] = WeakReference(webView)
    }

    fun unregisterPopupWebView(extId: String, webView: WebView? = null) {
        if (webView == null) {
            popupWebViews.remove(extId)
        } else {
            val current = popupWebViews[extId]?.get()
            if (current == null || current === webView) {
                popupWebViews.remove(extId)
            }
        }
    }

    fun registerTabWebView(tabId: String, webView: WebView) {
        tabWebViews[tabId] = WeakReference(webView)
    }

    fun unregisterTabWebView(tabId: String) {
        tabWebViews.remove(tabId)
    }

    fun deactivateExtension(context: Context, extId: String) {
        backgroundWebViews.remove(extId)
        popupWebViews.remove(extId)
        val removedProxy = proxyConfigs.remove(extId)
        if (removedProxy != null) {
            persistProxyMap(context)
            refreshActiveProxy()
        }
        if (dynamicDnrRulesByExt.containsKey(extId)) {
            dynamicDnrRulesByExt.remove(extId)
        }
        bumpVersion()
    }

    fun clearExtensionPersistentState(context: Context, extId: String) {
        deactivateExtension(context, extId)
        enabledRulesetsByExt.remove(extId)
        dynamicScriptsByExt.remove(extId)
        runCatching {
            context.getSharedPreferences("aa_ext_storage_$extId", Context.MODE_PRIVATE).edit().clear().apply()
            context.getSharedPreferences("aa_ext_runtime_meta", Context.MODE_PRIVATE).edit()
                .remove("dnr_dyn_$extId")
                .remove("dnr_sets_$extId")
                .remove("dyn_scripts_$extId")
                .apply()
        }
        bumpVersion()
    }

    fun restorePersistedRuntimeState(context: Context, enabledExtensions: List<ExtensionEntity>) {
        val enabledList = enabledExtensions.filter { it.enabled }.sortedBy { it.id }
        val enabledIds = enabledList.map { it.id }.toSet()
        val sp = context.getSharedPreferences("aa_ext_runtime_meta", Context.MODE_PRIVATE)
        val proxyMapJson = sp.getString("proxy_configs", null)
        val sigBuilder = StringBuilder()
        sigBuilder.append(enabledList.joinToString(",") { "${it.id}:${it.version}" }).append('|')
        sigBuilder.append(proxyMapJson.orEmpty()).append('|')
        enabledList.forEach { ext ->
            sigBuilder.append(ext.id).append('=')
                .append(sp.getString("dnr_dyn_${ext.id}", null).orEmpty()).append(';')
                .append(sp.getString("dnr_sets_${ext.id}", null).orEmpty()).append(';')
                .append(sp.getString("dyn_scripts_${ext.id}", null).orEmpty()).append('|')
        }
        val signature = sigBuilder.toString()
        if (signature == lastRestoredSignature) {
            return
        }
        lastRestoredSignature = signature

        if (!proxyMapJson.isNullOrBlank()) {
            runCatching {
                val obj = JSONObject(proxyMapJson)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val extId = keys.next()
                    if (extId !in enabledIds) continue
                    val pObj = obj.optJSONObject(extId) ?: continue
                    val bypass = buildList {
                        val arr = pObj.optJSONArray("bypassList")
                        if (arr != null) {
                            for (i in 0 until arr.length()) add(arr.optString(i))
                        }
                    }.filter { it.isNotBlank() }
                    proxyConfigs[extId] = ExtensionProxySpec(
                        extensionId = extId,
                        extensionName = pObj.optString("extensionName", extId),
                        mode = pObj.optString("mode", "direct"),
                        scheme = pObj.optString("scheme", "http"),
                        host = pObj.optString("host", ""),
                        port = pObj.optInt("port", 0),
                        bypassList = bypass,
                        username = pObj.optString("username").takeIf { it.isNotBlank() },
                        password = pObj.optString("password").takeIf { it.isNotBlank() }
                    )
                }
            }
        }
        // Remove proxy configs belonging to extensions that were disabled or removed
        proxyConfigs.keys.toList().forEach { id ->
            if (id !in enabledIds) proxyConfigs.remove(id)
        }
        refreshActiveProxy()

        enabledList.forEach { ext ->
            sp.getString("dnr_dyn_${ext.id}", null)?.let { raw ->
                runCatching {
                    val arr = JSONArray(raw)
                    dynamicDnrRulesByExt[ext.id] = parseDnrRuleArray(arr, ext.id, ext.name)
                }
            }
            sp.getString("dnr_sets_${ext.id}", null)?.let { raw ->
                runCatching {
                    val arr = JSONArray(raw)
                    val set = buildSet {
                        for (i in 0 until arr.length()) {
                            val s = arr.optString(i)
                            if (s.isNotBlank()) add(s)
                        }
                    }
                    enabledRulesetsByExt[ext.id] = set
                }
            }
            sp.getString("dyn_scripts_${ext.id}", null)?.let { raw ->
                dynamicScriptsByExt[ext.id] = ChromeExtensionEngine.parseContentScripts(raw)
            }
        }
        bumpVersion()
    }

    private fun refreshActiveProxy() {
        val chosen = proxyConfigs.values.lastOrNull { it.isActiveFixedProxy }
        _activeProxySpec.value = chosen
        DohTunnelProxy.setExtensionProxy(chosen)
    }

    private fun persistProxyMap(context: Context) {
        runCatching {
            val root = JSONObject()
            proxyConfigs.forEach { (extId, spec) ->
                root.put(
                    extId,
                    JSONObject()
                        .put("extensionName", spec.extensionName)
                        .put("mode", spec.mode)
                        .put("scheme", spec.scheme)
                        .put("host", spec.host)
                        .put("port", spec.port)
                        .put("bypassList", JSONArray(spec.bypassList))
                        .put("username", spec.username.orEmpty())
                        .put("password", spec.password.orEmpty())
                )
            }
            context.getSharedPreferences("aa_ext_runtime_meta", Context.MODE_PRIVATE)
                .edit()
                .putString("proxy_configs", root.toString())
                .apply()
        }
    }

    fun setProxyFromChromeApi(
        context: Context,
        extId: String,
        extName: String,
        detailsJson: String
    ): Boolean {
        val parsed = parseProxyDetails(extId, extName, detailsJson) ?: return false
        if (parsed.mode.equals("direct", ignoreCase = true) ||
            parsed.mode.equals("system", ignoreCase = true)
        ) {
            proxyConfigs.remove(extId)
        } else if (parsed.isActiveFixedProxy) {
            proxyConfigs[extId] = parsed
        }
        persistProxyMap(context)
        refreshActiveProxy()
        return true
    }

    fun clearProxyFromChromeApi(context: Context, extId: String) {
        proxyConfigs.remove(extId)
        persistProxyMap(context)
        refreshActiveProxy()
    }

    fun getProxyDetailsJson(extId: String): String {
        val spec = proxyConfigs[extId]
        val valueObj = if (spec == null || !spec.isActiveFixedProxy) {
            JSONObject().put("mode", "system")
        } else {
            val proxyServer = JSONObject()
                .put("scheme", spec.scheme)
                .put("host", spec.host)
                .put("port", spec.port)
            JSONObject()
                .put("mode", spec.mode)
                .put(
                    "rules",
                    JSONObject()
                        .put("singleProxy", proxyServer)
                        .put("bypassList", JSONArray(spec.bypassList))
                )
        }
        return JSONObject()
            .put("levelOfControl", "controlled_by_this_extension")
            .put("value", valueObj)
            .toString()
    }

    internal fun parseProxyDetails(extId: String, extName: String, detailsJson: String): ExtensionProxySpec? {
        return runCatching {
            val root = JSONObject(detailsJson)
            val valObj = root.optJSONObject("value") ?: root
            val mode = valObj.optString("mode", "system").lowercase(Locale.ROOT)
            if (mode == "direct" || mode == "system") {
                return@runCatching ExtensionProxySpec(
                    extensionId = extId,
                    extensionName = extName,
                    mode = mode
                )
            }
            if (mode == "fixed_servers") {
                val rules = valObj.optJSONObject("rules") ?: return@runCatching null
                val server = rules.optJSONObject("singleProxy")
                    ?: rules.optJSONObject("proxyForHttps")
                    ?: rules.optJSONObject("proxyForHttp")
                    ?: rules.optJSONObject("fallbackProxy")
                    ?: return@runCatching null
                val rawScheme = server.optString("scheme", "http").lowercase(Locale.ROOT)
                val normalizedScheme = when (rawScheme) {
                    "https", "http", "socks4", "socks5" -> rawScheme
                    else -> "http"
                }
                val host = server.optString("host").trim()
                val port = server.optInt("port", if (normalizedScheme == "https") 443 else 80)
                val bypassList = buildList {
                    val arr = rules.optJSONArray("bypassList")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val b = arr.optString(i).trim()
                            if (b.isNotBlank()) add(b)
                        }
                    }
                }
                val user = server.optString("username").takeIf { it.isNotBlank() }
                val pass = server.optString("password").takeIf { it.isNotBlank() }
                if (host.isBlank() || port !in 1..65535) return@runCatching null
                return@runCatching ExtensionProxySpec(
                    extensionId = extId,
                    extensionName = extName,
                    mode = mode,
                    scheme = normalizedScheme,
                    host = host,
                    port = port,
                    bypassList = bypassList,
                    username = user,
                    password = pass
                )
            }
            null
        }.getOrNull()
    }

    fun dispatchMessage(
        extId: String,
        sourceContext: String, // "background" | "popup" | "tab"
        messageJson: String,
        requestId: String
    ) {
        val extQ = JSONObject.quote(extId)
        val msgQ = JSONObject.quote(messageJson)
        val reqQ = JSONObject.quote(requestId)
        val srcQ = JSONObject.quote(sourceContext)
        val script = "window.__aaExtOnExternalMessage && window.__aaExtOnExternalMessage($extQ, $msgQ, $reqQ, $srcQ);"

        when (sourceContext) {
            "background" -> {
                popupWebViews[extId]?.get()?.let { wv -> wv.post { wv.evaluateJavascript(script, null) } }
                tabWebViews.values.mapNotNull { it.get() }.forEach { wv ->
                    wv.post { wv.evaluateJavascript(script, null) }
                }
            }
            "popup" -> {
                val bg = backgroundWebViews[extId]?.get()
                if (bg != null) {
                    bg.post { bg.evaluateJavascript(script, null) }
                } else {
                    tabWebViews.values.mapNotNull { it.get() }.forEach { wv ->
                        wv.post { wv.evaluateJavascript(script, null) }
                    }
                }
            }
            else -> {
                val bg = backgroundWebViews[extId]?.get()
                if (bg != null) {
                    bg.post { bg.evaluateJavascript(script, null) }
                }
                popupWebViews[extId]?.get()?.let { wv ->
                    wv.post { wv.evaluateJavascript(script, null) }
                }
            }
        }
    }

    fun dispatchMessageToActiveTab(
        extId: String,
        messageJson: String,
        requestId: String
    ) {
        val extQ = JSONObject.quote(extId)
        val msgQ = JSONObject.quote(messageJson)
        val reqQ = JSONObject.quote(requestId)
        val srcQ = JSONObject.quote("tabs")
        val script = "window.__aaExtOnExternalMessage && window.__aaExtOnExternalMessage($extQ, $msgQ, $reqQ, $srcQ);"
        tabWebViews.values.mapNotNull { it.get() }.forEach { wv ->
            wv.post { wv.evaluateJavascript(script, null) }
        }
    }

    fun sendMessageReply(
        extId: String,
        targetContext: String,
        requestId: String,
        replyJson: String
    ) {
        val reqQ = JSONObject.quote(requestId)
        val replyQ = JSONObject.quote(replyJson)
        val script = "window.__aaExtResolveMessage && window.__aaExtResolveMessage($reqQ, $replyQ);"
        when (targetContext) {
            "background" -> {
                backgroundWebViews[extId]?.get()?.let { wv -> wv.post { wv.evaluateJavascript(script, null) } }
            }
            "popup" -> {
                popupWebViews[extId]?.get()?.let { wv -> wv.post { wv.evaluateJavascript(script, null) } }
            }
            else -> {
                tabWebViews.values.mapNotNull { it.get() }.forEach { wv ->
                    wv.post { wv.evaluateJavascript(script, null) }
                }
            }
        }
    }

    fun broadcastStorageChanged(
        extId: String,
        changesJson: String,
        areaName: String,
        originContext: String
    ) {
        val extQ = JSONObject.quote(extId)
        val chQ = JSONObject.quote(changesJson)
        val areaQ = JSONObject.quote(areaName)
        val script = "window.__aaExtDispatchStorageChanged && window.__aaExtDispatchStorageChanged($extQ, $chQ, $areaQ);"
        if (originContext != "background") {
            backgroundWebViews[extId]?.get()?.let { wv -> wv.post { wv.evaluateJavascript(script, null) } }
        }
        if (originContext != "popup") {
            popupWebViews[extId]?.get()?.let { wv -> wv.post { wv.evaluateJavascript(script, null) } }
        }
        tabWebViews.values.mapNotNull { it.get() }.forEach { wv ->
            wv.post { wv.evaluateJavascript(script, null) }
        }
    }

    fun updateDynamicDnrRules(
        context: Context,
        extId: String,
        extName: String,
        optionsJson: String
    ) {
        runCatching {
            val opts = JSONObject(optionsJson)
            val removeIds = buildSet {
                val arr = opts.optJSONArray("removeRuleIds")
                if (arr != null) {
                    for (i in 0 until arr.length()) add(arr.optInt(i))
                }
            }
            val addArr = opts.optJSONArray("addRules") ?: JSONArray()
            val addedRules = parseDnrRuleArray(addArr, extId, extName)
            val addedIds = addedRules.map { it.id }.toSet()

            val current = dynamicDnrRulesByExt[extId].orEmpty()
                .filterNot { it.id in removeIds || it.id in addedIds }
            val updated = current + addedRules
            dynamicDnrRulesByExt[extId] = updated

            val outJson = JSONArray()
            // Re-serialize compact JSON array so rules persist cleanly
            val originalSaved = context.getSharedPreferences("aa_ext_runtime_meta", Context.MODE_PRIVATE)
                .getString("dnr_dyn_$extId", null)
            val mergedRaw = JSONArray()
            if (!originalSaved.isNullOrBlank()) {
                runCatching {
                    val prevArr = JSONArray(originalSaved)
                    for (i in 0 until prevArr.length()) {
                        val obj = prevArr.optJSONObject(i) ?: continue
                        val id = obj.optInt("id", -1)
                        if (id !in removeIds && id !in addedIds) {
                            mergedRaw.put(obj)
                        }
                    }
                }
            }
            for (i in 0 until addArr.length()) {
                val obj = addArr.optJSONObject(i) ?: continue
                mergedRaw.put(obj)
            }
            context.getSharedPreferences("aa_ext_runtime_meta", Context.MODE_PRIVATE)
                .edit()
                .putString("dnr_dyn_$extId", mergedRaw.toString())
                .apply()
            outJson.length()
            bumpVersion()
        }
    }

    fun getDynamicDnrRulesJson(context: Context, extId: String): String {
        return context.getSharedPreferences("aa_ext_runtime_meta", Context.MODE_PRIVATE)
            .getString("dnr_dyn_$extId", "[]")
            .orEmpty()
            .ifBlank { "[]" }
    }

    fun updateEnabledRulesets(context: Context, extId: String, installDir: String, optionsJson: String) {
        runCatching {
            val opts = JSONObject(optionsJson)
            val current = getEnabledRulesets(context, extId, installDir).toMutableSet()
            val disableArr = opts.optJSONArray("disableRulesetIds")
            if (disableArr != null) {
                for (i in 0 until disableArr.length()) current.remove(disableArr.optString(i))
            }
            val enableArr = opts.optJSONArray("enableRulesetIds")
            if (enableArr != null) {
                for (i in 0 until enableArr.length()) {
                    val id = enableArr.optString(i).trim()
                    if (id.isNotBlank()) current.add(id)
                }
            }
            enabledRulesetsByExt[extId] = current
            context.getSharedPreferences("aa_ext_runtime_meta", Context.MODE_PRIVATE)
                .edit()
                .putString("dnr_sets_$extId", JSONArray(current.toList()).toString())
                .apply()
            bumpVersion()
        }
    }

    fun getEnabledRulesets(context: Context, extId: String, installDir: String): Set<String> {
        enabledRulesetsByExt[extId]?.let { return it }
        val sp = context.getSharedPreferences("aa_ext_runtime_meta", Context.MODE_PRIVATE)
        val saved = sp.getString("dnr_sets_$extId", null)
        if (!saved.isNullOrBlank()) {
            val parsed = runCatching {
                val arr = JSONArray(saved)
                buildSet {
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i)
                        if (s.isNotBlank()) add(s)
                    }
                }
            }.getOrNull()
            if (parsed != null) {
                enabledRulesetsByExt[extId] = parsed
                return parsed
            }
        }
        val manifestDefaults = runCatching {
            val f = File(installDir, "manifest.json")
            if (!f.exists()) return@runCatching emptySet()
            val resources = JSONObject(f.readText())
                .optJSONObject("declarative_net_request")
                ?.optJSONArray("rule_resources")
                ?: return@runCatching emptySet()
            buildSet {
                for (i in 0 until resources.length()) {
                    val res = resources.optJSONObject(i) ?: continue
                    if (res.optBoolean("enabled", true)) {
                        val id = res.optString("id").trim()
                        if (id.isNotBlank()) add(id)
                    }
                }
            }
        }.getOrDefault(emptySet())
        enabledRulesetsByExt[extId] = manifestDefaults
        return manifestDefaults
    }

    fun getDynamicDnrRulesForExt(extId: String): List<DnrRuleSpec> = dynamicDnrRulesByExt[extId].orEmpty()

    fun registerDynamicContentScripts(context: Context, extId: String, scriptsJson: String) {
        runCatching {
            val arr = JSONArray(scriptsJson)
            val parsed = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val matches = obj.optJSONArray("matches")?.toStringList().orEmpty()
                    if (matches.isEmpty()) continue
                    val js = obj.optJSONArray("js")?.toStringList().orEmpty()
                    val css = obj.optJSONArray("css")?.toStringList().orEmpty()
                    val exclude = obj.optJSONArray("excludeMatches")?.toStringList()
                        ?: obj.optJSONArray("exclude_matches")?.toStringList()
                        ?: emptyList()
                    val runAt = obj.optString("runAt").ifBlank { obj.optString("run_at", "document_idle") }
                    add(
                        ExtContentScript(
                            matches = matches,
                            excludeMatches = exclude,
                            js = js,
                            css = css,
                            runAt = runAt,
                            allFrames = obj.optBoolean("allFrames", obj.optBoolean("all_frames", false))
                        )
                    )
                }
            }
            val current = dynamicScriptsByExt[extId].orEmpty()
            val updated = current + parsed
            dynamicScriptsByExt[extId] = updated
            val storeArr = JSONArray()
            updated.forEach { cs ->
                storeArr.put(
                    JSONObject()
                        .put("matches", JSONArray(cs.matches))
                        .put("excludeMatches", JSONArray(cs.excludeMatches))
                        .put("js", JSONArray(cs.js))
                        .put("css", JSONArray(cs.css))
                        .put("runAt", cs.runAt)
                        .put("allFrames", cs.allFrames)
                )
            }
            context.getSharedPreferences("aa_ext_runtime_meta", Context.MODE_PRIVATE)
                .edit()
                .putString("dyn_scripts_$extId", storeArr.toString())
                .apply()
            bumpVersion()
        }
    }

    fun unregisterDynamicContentScripts(context: Context, extId: String) {
        dynamicScriptsByExt.remove(extId)
        context.getSharedPreferences("aa_ext_runtime_meta", Context.MODE_PRIVATE)
            .edit()
            .remove("dyn_scripts_$extId")
            .apply()
        bumpVersion()
    }

    fun getDynamicContentScripts(extId: String): List<ExtContentScript> =
        dynamicScriptsByExt[extId].orEmpty()

    fun getRegisteredContentScriptsJson(extId: String): String {
        val scripts = dynamicScriptsByExt[extId].orEmpty()
        val arr = JSONArray()
        scripts.forEachIndexed { idx, cs ->
            arr.put(
                JSONObject()
                    .put("id", "dyn_$idx")
                    .put("matches", JSONArray(cs.matches))
                    .put("excludeMatches", JSONArray(cs.excludeMatches))
                    .put("js", JSONArray(cs.js))
                    .put("css", JSONArray(cs.css))
                    .put("runAt", cs.runAt)
                    .put("allFrames", cs.allFrames)
            )
        }
        return arr.toString()
    }

    fun executeScriptingOnActiveTab(
        extId: String,
        installDir: String,
        action: String, // "insertCSS" | "removeCSS" | "executeScript"
        injectionJson: String
    ) {
        val rootDir = File(installDir)
        runCatching {
            val inj = JSONObject(injectionJson)
            when (action) {
                "insertCSS" -> {
                    val cssParts = mutableListOf<String>()
                    val inlineCss = inj.optString("css")
                    if (inlineCss.isNotBlank()) cssParts.add(inlineCss)
                    val files = inj.optJSONArray("files")
                    if (files != null && rootDir.exists()) {
                        for (i in 0 until files.length()) {
                            val rel = files.optString(i)
                            val f = ChromeExtensionEngine.resolveSafeFile(rootDir, rel)
                            if (f != null && f.exists()) {
                                runCatching { f.readText() }.getOrNull()?.takeIf { it.isNotBlank() }?.let(cssParts::add)
                            }
                        }
                    }
                    if (cssParts.isNotEmpty()) {
                        val combined = cssParts.joinToString("\n")
                        val styleIdQ = JSONObject.quote("aa-ext-dyn-css-$extId")
                        val cssQ = JSONObject.quote(combined)
                        val js = """
                            (function() {
                                var id = $styleIdQ;
                                var el = document.getElementById(id);
                                if (!el) {
                                    el = document.createElement('style');
                                    el.id = id;
                                    (document.head || document.documentElement).appendChild(el);
                                }
                                el.textContent = (el.textContent || '') + '\n' + $cssQ;
                            })();
                        """.trimIndent()
                        _hostCommands.tryEmit(ExtensionHostCommand.EvaluateOnActiveTab(extId, js))
                    }
                }
                "removeCSS" -> {
                    val styleIdQ = JSONObject.quote("aa-ext-dyn-css-$extId")
                    val js = "var el = document.getElementById($styleIdQ); if (el) el.remove();"
                    _hostCommands.tryEmit(ExtensionHostCommand.EvaluateOnActiveTab(extId, js))
                }
                "executeScript" -> {
                    val files = inj.optJSONArray("files")
                    val chunks = mutableListOf<String>()
                    if (files != null && rootDir.exists()) {
                        for (i in 0 until files.length()) {
                            val rel = files.optString(i)
                            val f = ChromeExtensionEngine.resolveSafeFile(rootDir, rel)
                            if (f != null && f.exists()) {
                                runCatching { f.readText() }.getOrNull()?.takeIf { it.isNotBlank() }?.let(chunks::add)
                            }
                        }
                    }
                    val funcSource = inj.optString("funcSource")
                    if (funcSource.isNotBlank()) {
                        val argsJson = inj.optString("argsJson", "[]")
                        chunks.add("($funcSource).apply(null, $argsJson);")
                    }
                    if (chunks.isNotEmpty()) {
                        val extIdQ = JSONObject.quote(extId)
                        val combined = chunks.joinToString("\n;\n")
                        val js = """
                            (function() {
                                try {
                                    $combined
                                } catch (e) {
                                    console.warn('AA Extension [' + $extIdQ + '] scripting error:', e);
                                }
                            })();
                        """.trimIndent()
                        _hostCommands.tryEmit(ExtensionHostCommand.EvaluateOnActiveTab(extId, js))
                    }
                }
            }
        }
    }

    fun requestOpenOptionsPage(extId: String) {
        _hostCommands.tryEmit(ExtensionHostCommand.OpenOptionsPage(extId))
    }

    internal fun allowReloadActiveTab(
        extId: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val cleanId = extId.ifBlank { "_global" }
        synchronized(reloadTimestampsByExt) {
            val history = reloadTimestampsByExt.getOrPut(cleanId) { mutableListOf() }
            history.removeAll { ts -> (nowMs - ts) !in 0L..20_000L }
            val lastTs = history.lastOrNull()
            if (lastTs != null && (nowMs - lastTs) in 0L until 4_000L) {
                return false
            }
            if (history.size >= 3) {
                return false
            }
            history.add(nowMs)
            return true
        }
    }

    internal fun clearReloadHistoryForTesting() {
        synchronized(reloadTimestampsByExt) {
            reloadTimestampsByExt.clear()
        }
    }

    fun requestReloadActiveTab(extId: String) {
        if (allowReloadActiveTab(extId)) {
            _hostCommands.tryEmit(ExtensionHostCommand.ReloadActiveTab(extId))
        }
    }

    internal fun parseDnrRuleArray(arr: JSONArray, extId: String, extName: String): List<DnrRuleSpec> {
        return buildList {
            for (i in 0 until arr.length()) {
                val rule = arr.optJSONObject(i) ?: continue
                val actionObj = rule.optJSONObject("action") ?: continue
                val actionType = when (actionObj.optString("type").lowercase(Locale.ROOT)) {
                    "block" -> DnrActionType.BLOCK
                    "allow" -> DnrActionType.ALLOW
                    "allowallrequests" -> DnrActionType.ALLOW_ALL_REQUESTS
                    else -> continue
                }
                val cond = rule.optJSONObject("condition") ?: JSONObject()
                val urlFilter = cond.optString("urlFilter").takeIf { it.isNotBlank() }
                val regexFilter = cond.optString("regexFilter").takeIf { it.isNotBlank() }
                val reqDomains = cond.optJSONArray("requestDomains").toDomainSet()
                val exclReqDomains = cond.optJSONArray("excludedRequestDomains").toDomainSet()
                val initDomains = (cond.optJSONArray("initiatorDomains") ?: cond.optJSONArray("domains")).toDomainSet()
                val exclInitDomains = (cond.optJSONArray("excludedInitiatorDomains")
                    ?: cond.optJSONArray("excludedDomains")).toDomainSet()

                if (urlFilter == null && regexFilter == null && reqDomains.isEmpty()) continue
                add(
                    DnrRuleSpec(
                        id = rule.optInt("id", i + 1),
                        priority = rule.optInt("priority", 1),
                        actionType = actionType,
                        urlFilter = urlFilter,
                        regexFilter = regexFilter,
                        requestDomains = reqDomains,
                        excludedRequestDomains = exclReqDomains,
                        initiatorDomains = initDomains,
                        excludedInitiatorDomains = exclInitDomains,
                        isUrlFilterCaseSensitive = cond.optBoolean("isUrlFilterCaseSensitive", false),
                        extensionId = extId,
                        extensionName = extName
                    )
                )
            }
        }
    }

    internal fun matchesDnrRule(
        rule: DnrRuleSpec,
        requestUrl: String,
        reqHost: String,
        initiatorHost: String?
    ): Boolean {
        val cleanReqHost = reqHost.lowercase(Locale.ROOT).removePrefix("www.")
        val cleanInitHost = initiatorHost?.lowercase(Locale.ROOT)?.removePrefix("www.")

        if (rule.requestDomains.isNotEmpty() && !hostMatchesAny(cleanReqHost, rule.requestDomains)) {
            return false
        }
        if (rule.excludedRequestDomains.isNotEmpty() && hostMatchesAny(cleanReqHost, rule.excludedRequestDomains)) {
            return false
        }
        if (rule.initiatorDomains.isNotEmpty()) {
            if (cleanInitHost.isNullOrBlank() || !hostMatchesAny(cleanInitHost, rule.initiatorDomains)) {
                return false
            }
        }
        if (rule.excludedInitiatorDomains.isNotEmpty() && !cleanInitHost.isNullOrBlank()) {
            if (hostMatchesAny(cleanInitHost, rule.excludedInitiatorDomains)) {
                return false
            }
        }

        val regex = rule.regexFilter
        if (!regex.isNullOrBlank()) {
            val opts = if (rule.isUrlFilterCaseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
            return runCatching { Regex(regex, opts).containsMatchIn(requestUrl) }.getOrDefault(false)
        }

        val uf = rule.urlFilter ?: return true
        return matchesDnrUrlFilter(requestUrl, cleanReqHost, uf, rule.isUrlFilterCaseSensitive)
    }

    private fun hostMatchesAny(host: String, domainSet: Set<String>): Boolean {
        return domainSet.any { d -> host == d || host.endsWith(".$d") }
    }

    internal fun matchesDnrUrlFilter(
        url: String,
        reqHost: String,
        rawFilter: String,
        caseSensitive: Boolean
    ): Boolean {
        val filter = rawFilter.trim()
        if (filter.isEmpty() || filter == "*") return true

        val subject = if (caseSensitive) url else url.lowercase(Locale.ROOT)
        val pat = if (caseSensitive) filter else filter.lowercase(Locale.ROOT)

        // MV3 domain anchor: ||domain.com/path^
        if (pat.startsWith("||")) {
            val afterAnchor = pat.removePrefix("||")
            val sepIdx = afterAnchor.indexOfAny(charArrayOf('/', '^', '*'))
            val domainToken = (if (sepIdx >= 0) afterAnchor.substring(0, sepIdx) else afterAnchor)
                .trim().removePrefix("www.")
            if (domainToken.isNotBlank()) {
                val hostMatched = reqHost == domainToken || reqHost.endsWith(".$domainToken")
                if (!hostMatched) return false
                if (sepIdx < 0 || sepIdx == afterAnchor.lastIndex && (afterAnchor.endsWith("^") || afterAnchor.endsWith("/"))) {
                    return true
                }
            }
            val compiled = compileUrlFilterPattern(afterAnchor, anchorStart = false)
            return runCatching { Regex(compiled).containsMatchIn(subject) }.getOrDefault(false)
        }

        val anchorStart = pat.startsWith("|") && !pat.startsWith("||")
        val body = if (anchorStart) pat.substring(1) else pat
        val compiled = compileUrlFilterPattern(body, anchorStart = anchorStart)
        return runCatching { Regex(compiled).containsMatchIn(subject) }.getOrDefault(false)
    }

    private fun compileUrlFilterPattern(pattern: String, anchorStart: Boolean): String {
        val sb = StringBuilder()
        var work = pattern
        var anchorEnd = false
        if (work.endsWith("|")) {
            anchorEnd = true
            work = work.dropLast(1)
        }
        if (anchorStart) sb.append('^')
        for (ch in work) {
            when (ch) {
                '*' -> sb.append(".*")
                '^' -> sb.append("(?:[^a-zA-Z0-9_.%-]|$)")
                else -> sb.append(Regex.escape(ch.toString()))
            }
        }
        if (anchorEnd) sb.append('$')
        return sb.toString()
    }

    private fun JSONArray?.toDomainSet(): Set<String> {
        if (this == null) return emptySet()
        return buildSet {
            for (i in 0 until length()) {
                val v = optString(i).trim().lowercase(Locale.ROOT).removePrefix("www.")
                if (v.isNotBlank()) add(v)
            }
        }
    }

    private fun JSONArray.toStringList(): List<String> = buildList {
        for (i in 0 until length()) {
            val v = optString(i).trim()
            if (v.isNotBlank()) add(v)
        }
    }
}
