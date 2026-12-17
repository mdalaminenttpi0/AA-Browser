package com.example.ui.components

import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.view.TextureView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import kotlinx.coroutines.delay

@Composable
fun LaunchIntroOverlay(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnFinished by rememberUpdatedState(onFinished)
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var completed by remember { mutableStateOf(false) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var rendererRef by remember { mutableStateOf<TransparentVideoSurfaceRenderer?>(null) }

    fun finishOnce() {
        if (!completed) {
            completed = true
            latestOnFinished()
        }
    }

    fun releasePlayback() {
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        rendererRef?.release()
        rendererRef = null
    }

    // Failsafe timeout so slow/broken video decoders never block entry to the home page
    LaunchedEffect(Unit) {
        delay(12_000L)
        finishOnce()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            val mp = mediaPlayer ?: return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_PAUSE -> runCatching {
                    if (mp.isPlaying) mp.pause()
                }
                Lifecycle.Event.ON_RESUME -> runCatching {
                    if (!completed && !mp.isPlaying) mp.start()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            releasePlayback()
        }
    }

    // Transparent overlay: only the keyed-out foreground text, heart, and sparkles are drawn over the home page
    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .testTag("launch_intro_overlay")
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = false
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(
                            surfaceTexture: SurfaceTexture,
                            width: Int,
                            height: Int
                        ) {
                            releasePlayback()
                            var activeRenderer: TransparentVideoSurfaceRenderer? = null
                            activeRenderer = TransparentVideoSurfaceRenderer(
                                outputSurfaceTexture = surfaceTexture,
                                initialWidth = width,
                                initialHeight = height,
                                onVideoSurfaceReady = { videoSurface ->
                                    mainHandler.post {
                                        if (completed || rendererRef !== activeRenderer) {
                                            return@post
                                        }
                                        runCatching {
                                            val afd = context.resources.openRawResourceFd(R.raw.launch_intro)
                                            val mp = MediaPlayer().apply {
                                                setAudioAttributes(
                                                    AudioAttributes.Builder()
                                                        .setUsage(AudioAttributes.USAGE_MEDIA)
                                                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                                                        .build()
                                                )
                                                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                                                afd.close()
                                                setSurface(videoSurface)
                                                setOnVideoSizeChangedListener { _, vw, vh ->
                                                    activeRenderer?.updateVideoSize(vw, vh)
                                                }
                                                setOnPreparedListener { prepared ->
                                                    activeRenderer?.updateVideoSize(
                                                        prepared.videoWidth,
                                                        prepared.videoHeight
                                                    )
                                                    prepared.start()
                                                }
                                                setOnCompletionListener {
                                                    finishOnce()
                                                }
                                                setOnErrorListener { _, _, _ ->
                                                    finishOnce()
                                                    true
                                                }
                                                prepareAsync()
                                            }
                                            mediaPlayer = mp
                                        }.onFailure {
                                            finishOnce()
                                        }
                                    }
                                },
                                onGlError = {
                                    mainHandler.post { finishOnce() }
                                }
                            )
                            rendererRef = activeRenderer
                        }

                        override fun onSurfaceTextureSizeChanged(
                            surfaceTexture: SurfaceTexture,
                            width: Int,
                            height: Int
                        ) {
                            rendererRef?.updateViewSize(width, height)
                        }

                        override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                            releasePlayback()
                            return true
                        }

                        override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit
                    }
                }
            }
        )

        Surface(
            onClick = { finishOnce() },
            shape = RoundedCornerShape(50),
            color = Color.Black.copy(alpha = 0.42f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 12.dp, end = 16.dp)
                .minimumInteractiveComponentSize()
                .testTag("skip_intro_button")
        ) {
            Text(
                text = "Skip",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.92f),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }
    }
}
