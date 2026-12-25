package com.example.browser

import android.net.Uri
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R

@Stable
internal class AuthPopupSession(
    val webView: WebView,
    initialUrl: String
) {
    var currentUrl by mutableStateOf(initialUrl)
    var currentTitle by mutableStateOf("")
    var progress by mutableIntStateOf(15)
    var canGoBack by mutableStateOf(false)

    @Volatile
    private var disposed = false

    @Volatile
    private var rendererGone = false

    val isDisposed: Boolean
        get() = disposed

    val isRendererGone: Boolean
        get() = rendererGone

    fun markRendererGone() {
        rendererGone = true
    }

    fun disposeSafely() {
        if (disposed) return
        disposed = true
        runCatching { CookieManager.getInstance().flush() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { webView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO }
        }
        runCatching { webView.clearFocus() }
        safeDestroyWebView(webView, rendererAlreadyGone = rendererGone)
    }
}

@Composable
internal fun OAuthPopupDialog(
    session: AuthPopupSession,
    onDismiss: () -> Unit
) {
    DisposableEffect(session) {
        onDispose {
            session.disposeSafely()
        }
    }

    BackHandler(enabled = true) {
        val canNavigateBack = !session.isDisposed &&
            !session.isRendererGone &&
            runCatching { session.webView.canGoBack() }.getOrDefault(false)
        if (canNavigateBack) {
            runCatching { session.webView.goBack() }
        } else {
            onDismiss()
        }
    }

    val parsedUri = runCatching { Uri.parse(session.currentUrl) }.getOrNull()
    val isHttps = parsedUri?.scheme.equals("https", ignoreCase = true)
    val displayHost = parsedUri?.host?.takeIf { it.isNotBlank() } ?: session.currentUrl
    val displayTitle = session.currentTitle.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.auth_popup_title)

    val scrimInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }

    // Render in the host Activity's own window so Autofill, IME, and WebView share a valid WindowToken.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(
                interactionSource = scrimInteraction,
                indication = null,
                onClick = {}
            )
            .imePadding()
            .padding(horizontal = 10.dp, vertical = 14.dp)
            .testTag("oauth_popup_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize()
                .clickable(
                    interactionSource = cardInteraction,
                    indication = null,
                    onClick = {}
                ),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 12.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (session.canGoBack) {
                        IconButton(
                            onClick = {
                                if (!session.isDisposed && !session.isRendererGone &&
                                    runCatching { session.webView.canGoBack() }.getOrDefault(false)
                                ) {
                                    runCatching { session.webView.goBack() }
                                }
                            },
                            modifier = Modifier.testTag("oauth_popup_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(10.dp))
                    }

                    Icon(
                        imageVector = if (isHttps) Icons.Rounded.Lock else Icons.Rounded.Public,
                        contentDescription = null,
                        tint = if (isHttps) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = displayTitle,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = displayHost,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("oauth_popup_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_close),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                if (session.progress in 1..99) {
                    LinearProgressIndicator(
                        progress = { session.progress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                    )
                } else {
                    HorizontalDivider()
                }

                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            val wv = session.webView
                            if (!session.isDisposed && !session.isRendererGone && wv.isWebViewAlive()) {
                                runCatching {
                                    (wv.parent as? ViewGroup)?.removeView(wv)
                                    wv.layoutParams = FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    addView(wv)
                                    wv.onResume()
                                    wv.resumeTimers()
                                }
                            }
                        }
                    },
                    update = { container ->
                        val wv = session.webView
                        if (session.isDisposed || session.isRendererGone || !wv.isWebViewAlive()) {
                            return@AndroidView
                        }
                        if (container.childCount != 1 || container.getChildAt(0) !== wv) {
                            runCatching {
                                (wv.parent as? ViewGroup)?.removeView(wv)
                                container.removeAllViews()
                                wv.layoutParams = FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                container.addView(wv)
                                wv.onResume()
                                wv.resumeTimers()
                            }
                        }
                    },
                    onRelease = { container ->
                        runCatching { session.webView.clearFocus() }
                        runCatching { container.removeAllViews() }
                    }
                )
            }
        }
    }
}
