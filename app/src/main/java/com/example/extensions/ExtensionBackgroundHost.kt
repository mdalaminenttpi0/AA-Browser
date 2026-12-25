package com.example.extensions

import android.annotation.SuppressLint
import android.net.http.SslError
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.browser.isWebViewAlive
import com.example.browser.mainTeardownHandler
import com.example.browser.safeDestroyWebView
import com.example.data.local.ExtensionEntity
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

/**
 * Keeps background WebViews (MV3 service_worker / MV2 background.scripts / background.page)
 * running persistently while installed extensions are enabled, across all page navigations.
 */
@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
fun ExtensionBackgroundHost(
    extensions: List<ExtensionEntity>,
    activeTabUrl: String,
    activeTabTitle: String,
    onOpenTab: (String) -> Unit,
    onSendMessageToActiveTab: (extId: String, messageJson: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activeTabSnapshot = remember { AtomicReference(activeTabUrl to activeTabTitle) }
    activeTabSnapshot.set(activeTabUrl to activeTabTitle)
    val latestOnOpenTab by rememberUpdatedState(onOpenTab)
    val latestOnSendMsg by rememberUpdatedState(onSendMessageToActiveTab)

    val activeBackgroundExtensions = remember(extensions) {
        extensions.filter { ext ->
            ext.enabled && ChromeExtensionManager.parseBackgroundConfig(ext).hasBackground
        }
    }

    LaunchedEffect(extensions) {
        ExtensionRuntimeBus.restorePersistedRuntimeState(context, extensions)
    }

    val liveBgViews = remember { mutableMapOf<String, WebView>() }

    DisposableEffect(Unit) {
        onDispose {
            liveBgViews.entries.toList().forEach { (extId, wv) ->
                ExtensionRuntimeBus.unregisterBackgroundWebView(extId, wv)
                safeDestroyWebView(wv, rendererAlreadyGone = false)
            }
            liveBgViews.clear()
        }
    }

    Box(modifier = modifier.size(1.dp)) {
        AndroidView(
            modifier = Modifier.size(1.dp),
            factory = { ctx ->
                FrameLayout(ctx).apply {
                    visibility = View.INVISIBLE
                }
            },
            update = { container ->
                val desiredIds = activeBackgroundExtensions.map { it.id }.toSet()

                // Tear down background WebViews for extensions that were disabled or removed
                liveBgViews.keys.toList().forEach { extId ->
                    if (extId !in desiredIds) {
                        liveBgViews.remove(extId)?.let { wv ->
                            ExtensionRuntimeBus.unregisterBackgroundWebView(extId, wv)
                            runCatching { container.removeView(wv) }
                            safeDestroyWebView(wv, rendererAlreadyGone = false)
                        }
                    }
                }

                // Spin up background WebViews for newly enabled extensions
                activeBackgroundExtensions.forEach { ext ->
                    if (liveBgViews.containsKey(ext.id)) return@forEach

                    val bgSpec = ChromeExtensionManager.parseBackgroundConfig(ext)
                    if (!bgSpec.hasBackground) return@forEach

                    val bridgeToken = UUID.randomUUID().toString()
                    val polyfillJs = ChromeExtensionEngine.buildChromePolyfillScript(
                        ext = ext,
                        bridgeToken = bridgeToken,
                        exposeOnWindow = true,
                        runtimeContext = "background"
                    )

                    val bgWebView = runCatching {
                        WebView(container.context).apply {
                            layoutParams = FrameLayout.LayoutParams(1, 1)
                            // Hidden 1x1 background worker needs no GPU/DRM surface or Autofill session
                            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                            }
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            @Suppress("DEPRECATION")
                            settings.allowFileAccessFromFileURLs = false
                            @Suppress("DEPRECATION")
                            settings.allowUniversalAccessFromFileURLs = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            settings.mediaPlaybackRequiresUserGesture = true

                            val bridge = ExtensionJsBridge(
                                context = container.context.applicationContext,
                                requiredToken = bridgeToken,
                                runtimeContext = "background",
                                onOpenTab = { url -> mainTeardownHandler.post { latestOnOpenTab(url) } },
                                onSendMessageToTab = { extId, msgJson ->
                                    mainTeardownHandler.post { latestOnSendMsg(extId, msgJson) }
                                },
                                activeTabProvider = { activeTabSnapshot.get() }
                            )
                            addJavascriptInterface(bridge, "AABrowseExtBridge")
                        }
                    }.getOrNull() ?: return@forEach

                    bgWebView.apply {

                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val reqUrl = request?.url?.toString() ?: return null
                                return ChromeExtensionEngine.interceptExtensionAssetRequest(
                                    ext = ext,
                                    requestUrl = reqUrl,
                                    bridgeToken = bridgeToken,
                                    runtimeContext = "background"
                                ) ?: super.shouldInterceptRequest(view, request)
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val uri = request?.url ?: return true
                                val host = uri.host.orEmpty()
                                val isExtAsset = host.equals(
                                    ChromeExtensionEngine.extensionVirtualHost(ext.id),
                                    ignoreCase = true
                                ) || (uri.scheme.equals("chrome-extension", ignoreCase = true) &&
                                    host.equals(ext.id, ignoreCase = true))
                                return !isExtAsset
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                if (!view.isWebViewAlive()) return
                                val extIdQ = org.json.JSONObject.quote(ext.id)
                                runCatching {
                                    view?.evaluateJavascript(
                                        """
                                        if (!window.chrome || !window.chrome.runtime) {
                                            $polyfillJs;
                                            window.chrome = window.__aaExtChrome[$extIdQ];
                                            window.browser = window.chrome;
                                        }
                                        """.trimIndent(),
                                        null
                                    )
                                }
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                if (!view.isWebViewAlive()) return
                                runCatching {
                                    view?.evaluateJavascript(
                                        "window.__aaExtTriggerLifecycle && window.__aaExtTriggerLifecycle();",
                                        null
                                    )
                                }
                            }

                            override fun onReceivedSslError(
                                view: WebView?,
                                handler: SslErrorHandler?,
                                error: SslError?
                            ) {
                                handler?.cancel()
                            }

                            @RequiresApi(Build.VERSION_CODES.O)
                            override fun onRenderProcessGone(
                                view: WebView?,
                                detail: RenderProcessGoneDetail?
                            ): Boolean {
                                ExtensionRuntimeBus.unregisterBackgroundWebView(ext.id, view)
                                liveBgViews.remove(ext.id)
                                view?.let {
                                    runCatching { (it.parent as? ViewGroup)?.removeView(it) }
                                    safeDestroyWebView(it, rendererAlreadyGone = true)
                                }
                                return true
                            }
                        }
                    }

                    liveBgViews[ext.id] = bgWebView
                    ExtensionRuntimeBus.registerBackgroundWebView(ext.id, bgWebView)
                    runCatching { container.addView(bgWebView) }
                    runCatching {
                        bgWebView.onResume()
                        bgWebView.resumeTimers()
                    }

                    val targetUrl = if (!bgSpec.page.isNullOrBlank() &&
                        bgSpec.serviceWorker.isNullOrBlank() &&
                        bgSpec.scripts.isEmpty()
                    ) {
                        ChromeExtensionEngine.extensionVirtualBaseUrl(ext.id) +
                            bgSpec.page.trim().replace(Regex("^(?:\\./|/)+"), "")
                    } else {
                        ChromeExtensionEngine.extensionVirtualBaseUrl(ext.id) + "__aa_ext_background.html"
                    }
                    runCatching { bgWebView.loadUrl(targetUrl) }
                }
            }
        )
    }
}
