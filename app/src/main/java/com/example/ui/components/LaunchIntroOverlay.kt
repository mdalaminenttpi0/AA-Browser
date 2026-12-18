package com.example.ui.components

import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun LaunchIntroOverlay(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val latestOnFinished by rememberUpdatedState(onFinished)

    var completed by remember { mutableStateOf(false) }
    var currentFrame by remember { mutableStateOf<DecodedIntroFrame?>(null) }
    var playerRef by remember { mutableStateOf<TransparentVideoPlayer?>(null) }

    fun finishOnce() {
        if (!completed) {
            completed = true
            playerRef?.release()
            latestOnFinished()
        }
    }

    val player = remember(context) {
        TransparentVideoPlayer(
            context = context,
            rawResId = R.raw.launch_intro,
            onFrame = { frame ->
                if (!completed) {
                    currentFrame = frame
                }
            },
            onFinished = {
                finishOnce()
            }
        )
    }
    playerRef = player

    // Failsafe timeout so slow/broken video decoders never block entry to the home page
    LaunchedEffect(Unit) {
        player.start(coroutineScope)
        delay(12_000L)
        finishOnce()
    }

    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> player.setPaused(true)
                Lifecycle.Event.ON_RESUME -> if (!completed) player.setPaused(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player.release()
        }
    }

    // Transparent Compose overlay: only the keyed-out foreground text, heart, and sparkles are drawn over the home page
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
        Canvas(modifier = Modifier.fillMaxSize()) {
            val frame = currentFrame ?: return@Canvas
            val viewW = size.width.roundToInt().coerceAtLeast(1)
            val viewH = size.height.roundToInt().coerceAtLeast(1)
            val ndc = computeAdaptiveVideoNdcScale(
                viewWidth = viewW,
                viewHeight = viewH,
                videoWidth = frame.videoWidth,
                videoHeight = frame.videoHeight
            )
            val dstW = (size.width * ndc.scaleX).roundToInt().coerceAtLeast(1)
            val dstH = (size.height * ndc.scaleY).roundToInt().coerceAtLeast(1)
            val dstX = ((size.width - dstW) * 0.5f).roundToInt()
            val dstY = ((size.height - dstH) * 0.5f).roundToInt()

            drawImage(
                image = frame.bitmap,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(frame.bitmap.width, frame.bitmap.height),
                dstOffset = IntOffset(dstX, dstY),
                dstSize = IntSize(dstW, dstH),
                filterQuality = FilterQuality.Medium
            )
        }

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
