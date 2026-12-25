package com.example.ui.components

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.browser.isWebViewAlive
import com.example.browser.mainTeardownHandler
import com.example.data.local.ExtensionEntity
import com.example.extensions.ChromeExtensionEngine
import com.example.extensions.ExtensionJsBridge
import com.example.extensions.ExtensionRuntimeBus
import java.util.concurrent.atomic.AtomicReference

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtensionPopupSheet(
    extension: ExtensionEntity,
    openOptions: Boolean,
    activeTabUrl: String,
    activeTabTitle: String,
    onOpenTab: (String) -> Unit,
    onSendMessageToActiveTab: (extId: String, messageJson: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activeTabSnapshot = remember { AtomicReference(activeTabUrl to activeTabTitle) }
    activeTabSnapshot.set(activeTabUrl to activeTabTitle)
    val relativePath = remember(extension, openOptions) {
        if (openOptions && !extension.optionsPath.isNullOrBlank()) {
            extension.optionsPath
        } else {
            extension.popupPath ?: extension.optionsPath ?: "index.html"
        }
    }
    val entryUrl = remember(extension.id, relativePath) {
        ChromeExtensionEngine.extensionVirtualBaseUrl(extension.id) +
            relativePath.trim().replace(Regex("^(?:\\./|/)+"), "")
    }
    val bridgeToken = remember(extension.id) { java.util.UUID.randomUUID().toString() }
    val polyfillJs = remember(extension, bridgeToken) {
        ChromeExtensionEngine.buildChromePolyfillScript(
            ext = extension,
            bridgeToken = bridgeToken,
            exposeOnWindow = true,
            runtimeContext = "popup"
        )
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Extension,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = extension.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (openOptions) "Extension Options" else "Extension Popup",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close extension popup")
                }
            }

            HorizontalDivider()

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 340.dp, max = 520.dp)
                    .clip(RoundedCornerShape(14.dp))
            ) {
                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 380.dp, max = 520.dp),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            @Suppress("DEPRECATION")
                            settings.allowFileAccessFromFileURLs = false
                            @Suppress("DEPRECATION")
                            settings.allowUniversalAccessFromFileURLs = false
                            settings.setGeolocationEnabled(false)
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            runCatching {
                                android.webkit.CookieManager.getInstance().setAcceptCookie(true)
                                android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            }

                            val bridge = ExtensionJsBridge(
                                context = context.applicationContext,
                                requiredToken = bridgeToken,
                                runtimeContext = "popup",
                                onOpenTab = { url -> mainTeardownHandler.post { onOpenTab(url); onDismiss() } },
                                onSendMessageToTab = { extId, msgJson ->
                                    mainTeardownHandler.post { onSendMessageToActiveTab(extId, msgJson) }
                                },
                                activeTabProvider = { activeTabSnapshot.get() }
                            )
                            addJavascriptInterface(bridge, "AABrowseExtBridge")
                            ExtensionRuntimeBus.registerPopupWebView(extension.id, this)

                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val reqUrl = request?.url?.toString() ?: return null
                                    return ChromeExtensionEngine.interceptExtensionAssetRequest(
                                        ext = extension,
                                        requestUrl = reqUrl,
                                        bridgeToken = bridgeToken,
                                        runtimeContext = "popup"
                                    ) ?: super.shouldInterceptRequest(view, request)
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    if (!view.isWebViewAlive()) return true
                                    val uri = request?.url ?: return true
                                    val host = uri.host.orEmpty()
                                    val isExtAsset = host.equals(ChromeExtensionEngine.extensionVirtualHost(extension.id), ignoreCase = true) ||
                                        (uri.scheme.equals("chrome-extension", ignoreCase = true) && host.equals(extension.id, ignoreCase = true))
                                    if (isExtAsset) {
                                        return false
                                    }
                                    val target = uri.toString()
                                    if (com.example.browser.HiddenLinkGuard.isHttpOrHttps(target)) {
                                        mainTeardownHandler.post { onOpenTab(target); onDismiss() }
                                    }
                                    return true
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                    if (!view.isWebViewAlive()) return
                                    val extIdQ = org.json.JSONObject.quote(extension.id)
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
                                    val extIdQ = org.json.JSONObject.quote(extension.id)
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

                                override fun onRenderProcessGone(
                                    view: WebView?,
                                    detail: android.webkit.RenderProcessGoneDetail?
                                ): Boolean {
                                    view?.let { com.example.browser.safeDestroyWebView(it, rendererAlreadyGone = true) }
                                    mainTeardownHandler.post { onDismiss() }
                                    return true
                                }
                            }
                            runCatching { loadUrl(entryUrl) }
                        }
                    },
                    onRelease = { wv ->
                        ExtensionRuntimeBus.unregisterPopupWebView(extension.id, wv)
                        com.example.browser.safeDestroyWebView(wv, rendererAlreadyGone = false)
                    }
                )
            }
        }
    }
}
