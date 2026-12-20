package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SpeakerGroup
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.audio.AudioDspMath
import com.example.audio.AudioDspStatus
import com.example.audio.AudioEffectConfig
import com.example.audio.BUILT_IN_EQ_PRESETS
import com.example.audio.DEFAULT_SPEAKER_MASK
import com.example.audio.EqBandCount
import com.example.audio.EqDspEngine
import com.example.audio.EqPreset
import com.example.audio.MAX_EQ_DB
import com.example.audio.MIN_EQ_DB
import com.example.audio.ReverbRoom
import com.example.audio.SurroundSpeaker
import com.example.audio.clampEqDb
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val StudioBgTop = Color(0xFF091019)
private val StudioBgBottom = Color(0xFF0F1B2B)
private val StudioCardSurface = Color(0xFF152436)
private val StudioCardElevated = Color(0xFF1C3047)
private val StudioCyan = Color(0xFF38BDF8)
private val StudioElectricBlue = Color(0xFF2563EB)
private val StudioMint = Color(0xFF34D399)
private val StudioTextPrimary = Color(0xFFF1F5F9)
private val StudioTextMuted = Color(0xFF94A3B8)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerStudioScreen(
    config: AudioEffectConfig,
    status: AudioDspStatus,
    isPreviewPlaying: Boolean = false,
    onTogglePreview: () -> Unit = {},
    onStopPreview: () -> Unit = {},
    onSetDspEngine: (EqDspEngine) -> Unit = {},
    onSetEnabled: (Boolean) -> Unit,
    onSetBandCount: (EqBandCount) -> Unit,
    onUpdateBandGain: (bandIndex: Int, gainDb: Float) -> Unit,
    onSelectPreset: (EqPreset) -> Unit,
    onSaveCustomPreset: (String) -> Unit,
    onDeleteCustomPreset: (String) -> Unit,
    onToggleSpeaker: (SurroundSpeaker) -> Unit,
    onSetSpeakerMask: (Int) -> Unit,
    onSetBassBoost: (Float) -> Unit,
    onSetVirtualizer3D: (Float) -> Unit,
    onSetLoudnessGain: (Float) -> Unit,
    onSetReverbRoom: (ReverbRoom) -> Unit,
    onResetAll: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    DisposableEffect(Unit) {
        onDispose { onStopPreview() }
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Equalizer, 1 = 3D Speakers
    var showAllPresetsSheet by remember { mutableStateOf(false) }
    var showSavePresetDialog by remember { mutableStateOf(false) }

    val allPresets = remember(config.customPresets) {
        AudioDspMath.allPresets(config.customPresets)
    }
    val activePreset = remember(config.presetId, config.customPresets) {
        AudioDspMath.findPresetById(config.presetId, config.customPresets)
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = StudioBgTop
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(listOf(StudioBgTop, StudioBgBottom))
                )
                .padding(innerPadding)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top Studio App Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("eq_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = StudioTextPrimary
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (selectedTab == 0) {
                            "${config.bandCount.title} Equalizer"
                        } else {
                            "3D Speakers Controls"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = StudioTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        !config.enabled -> StudioTextMuted.copy(alpha = 0.4f)
                                        status.isAttached -> StudioMint
                                        else -> StudioCyan
                                    }
                                )
                        )
                        val statusText = when {
                            !config.enabled -> "Bypassed (Tap power to activate)"
                            status.activeSessionsCount > 0 -> "${status.backendLabel} • System & Media (${status.activeSessionsCount})"
                            else -> "${status.backendLabel} • Global Mix Active"
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (config.enabled) StudioCyan else StudioTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    onClick = onTogglePreview,
                    shape = RoundedCornerShape(14.dp),
                    color = if (isPreviewPlaying) StudioMint.copy(alpha = 0.22f) else StudioCardSurface,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isPreviewPlaying) StudioMint else StudioCyan.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("eq_test_sound_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isPreviewPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPreviewPlaying) "Stop 3D Sound Test" else "Play 3D Sound Test",
                            tint = if (isPreviewPlaying) StudioMint else StudioCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (isPreviewPlaying) "Stop" else "Test 3D",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (isPreviewPlaying) StudioMint else StudioTextPrimary,
                            maxLines = 1
                        )
                    }
                }

                TextButton(
                    onClick = { showSavePresetDialog = true },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("eq_save_preset_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Save,
                        contentDescription = null,
                        tint = StudioCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "SAVE",
                        color = StudioCyan,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Segmented Studio Mode Switcher (Equalizer | 3D Surround Speakers)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(StudioCardSurface)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StudioTabButton(
                    selected = selectedTab == 0,
                    icon = Icons.Rounded.GraphicEq,
                    label = "${config.bandCount.count}-Band EQ",
                    onClick = { selectedTab = 0 },
                    testTag = "studio_tab_equalizer",
                    modifier = Modifier.weight(1f)
                )
                StudioTabButton(
                    selected = selectedTab == 1,
                    icon = Icons.Rounded.SpeakerGroup,
                    label = "3D Speakers (${config.activeSpeakerCount()}/8)",
                    onClick = { selectedTab = 1 },
                    testTag = "studio_tab_3d_speakers",
                    modifier = Modifier.weight(1f)
                )
            }

            AnimatedContent(
                targetState = selectedTab,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                label = "eq_studio_tab"
            ) { tab ->
                if (tab == 0) {
                    EqualizerMainPanel(
                        config = config,
                        allPresets = allPresets,
                        activePreset = activePreset,
                        onSetEnabled = onSetEnabled,
                        onSetBandCount = onSetBandCount,
                        onUpdateBandGain = onUpdateBandGain,
                        onSelectPreset = onSelectPreset,
                        onOpenAllPresets = { showAllPresetsSheet = true },
                        onOpen3DSpeakers = { selectedTab = 1 },
                        onResetAll = onResetAll
                    )
                } else {
                    Surround3DSpeakersPanel(
                        config = config,
                        onToggleSpeaker = onToggleSpeaker,
                        onSetSpeakerMask = onSetSpeakerMask,
                        onSetBassBoost = onSetBassBoost,
                        onSetVirtualizer3D = onSetVirtualizer3D,
                        onSetLoudnessGain = onSetLoudnessGain,
                        onSetReverbRoom = onSetReverbRoom,
                        onSetDspEngine = onSetDspEngine,
                        onOpenEqualizer = { selectedTab = 0 },
                        onResetAll = onResetAll,
                        onDone = onBack
                    )
                }
            }
        }
    }

    if (showAllPresetsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAllPresetsSheet = false },
            containerColor = StudioBgBottom,
            contentColor = StudioTextPrimary
        ) {
            PresetsBrowserSheetContent(
                presets = allPresets,
                activePresetId = config.presetId,
                onSelectPreset = { preset ->
                    onSelectPreset(preset)
                    showAllPresetsSheet = false
                },
                onDeleteCustomPreset = onDeleteCustomPreset
            )
        }
    }

    if (showSavePresetDialog) {
        var presetName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            containerColor = StudioCardSurface,
            titleContentColor = StudioTextPrimary,
            textContentColor = StudioTextMuted,
            title = { Text("Save Equalizer Preset") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Saves your ${config.bandCount.title} curve, bass, 3D depth, and speaker stage.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = presetName,
                        onValueChange = { presetName = it },
                        singleLine = true,
                        label = { Text("Preset Name") },
                        placeholder = { Text("e.g. My Car Bass") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("eq_save_preset_name_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveCustomPreset(presetName.trim().ifBlank { "Custom Studio" })
                        showSavePresetDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = StudioBgTop),
                    modifier = Modifier.testTag("eq_confirm_save_preset_button")
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSavePresetDialog = false }) {
                    Text("Cancel", color = StudioTextMuted)
                }
            }
        )
    }
}

@Composable
private fun StudioTabButton(
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) StudioElectricBlue.copy(alpha = 0.85f) else Color.Transparent,
        modifier = modifier.testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Color.White else StudioTextMuted,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) Color.White else StudioTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EqualizerMainPanel(
    config: AudioEffectConfig,
    allPresets: List<EqPreset>,
    activePreset: EqPreset?,
    onSetEnabled: (Boolean) -> Unit,
    onSetBandCount: (EqBandCount) -> Unit,
    onUpdateBandGain: (bandIndex: Int, gainDb: Float) -> Unit,
    onSelectPreset: (EqPreset) -> Unit,
    onOpenAllPresets: () -> Unit,
    onOpen3DSpeakers: () -> Unit,
    onResetAll: () -> Unit
) {
    val gains = remember(config.bands20Db, config.bandCount) {
        config.displayedBandGains()
    }
    val freqLabels = config.bandCount.frequencyLabels

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Preset Selector Header + Horizontal Preset Bar (30+ built-in + saved)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Presets (${allPresets.size}) • ${activePreset?.name ?: "Custom"}",
                style = MaterialTheme.typography.labelLarge,
                color = StudioTextPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = onOpenAllPresets,
                modifier = Modifier.testTag("eq_all_presets_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = StudioCyan,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("Browse All (${allPresets.size})", color = StudioCyan, fontWeight = FontWeight.Bold)
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(allPresets, key = { it.id }) { preset ->
                val isSelected = config.presetId == preset.id
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectPreset(preset) },
                    label = {
                        Text(
                            text = preset.name,
                            maxLines = 1,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = StudioCardSurface,
                        labelColor = StudioTextMuted,
                        selectedContainerColor = StudioCyan.copy(alpha = 0.22f),
                        selectedLabelColor = StudioCyan
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        borderColor = Color.White.copy(alpha = 0.1f),
                        selectedBorderColor = StudioCyan
                    ),
                    modifier = Modifier.testTag("eq_preset_chip_${preset.id}")
                )
            }
        }

        // Main Spline Curve Graphic Equalizer Deck
        Surface(
            color = StudioCardSurface.copy(alpha = 0.85f),
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Gain (dB)",
                    style = MaterialTheme.typography.labelLarge,
                    color = StudioTextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(6.dp))

                SplineEqualizerCanvas(
                    gainsDb = gains,
                    freqLabels = freqLabels,
                    enabled = config.enabled,
                    onUpdateBandGain = onUpdateBandGain,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )

                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Drag band up/down • Double-tap band to 0 dB${if (config.bandCount != EqBandCount.EIGHT) " • Swipe sideways" else ""}",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioTextMuted,
                    textAlign = TextAlign.Center
                )
            }
        }

        // Quick 3D + Reset strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = onOpen3DSpeakers,
                color = StudioCardSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.35f)),
                modifier = Modifier
                    .weight(1f)
                    .testTag("eq_quick_3d_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = null,
                        tint = StudioCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "3D Stage (${config.activeSpeakerCount()}/8) • Bass ${(config.bassBoost * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                onClick = onResetAll,
                color = StudioCardSurface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.testTag("eq_reset_flat_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Reset Equalizer",
                        tint = StudioTextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "FLAT",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = StudioTextMuted
                    )
                }
            }
        }

        // Bottom Controls Bar (Power Toggle Left + 8 | 16 | 20 Band Pill Right — inspired by Screenshot 2)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = { onSetEnabled(!config.enabled) },
                    shape = CircleShape,
                    color = if (config.enabled) StudioCyan.copy(alpha = 0.2f) else StudioCardSurface,
                    border = BorderStroke(
                        width = 1.5.dp,
                        color = if (config.enabled) StudioCyan else StudioTextMuted.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("eq_power_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.PowerSettingsNew,
                            contentDescription = if (config.enabled) "Disable Equalizer" else "Enable Equalizer",
                            tint = if (config.enabled) StudioCyan else StudioTextMuted
                        )
                    }
                }
                Column {
                    Text(
                        text = if (config.enabled) "EQ Active" else "EQ Off",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (config.enabled) StudioTextPrimary else StudioTextMuted
                    )
                    Text(
                        text = "System-wide DSP",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTextMuted
                    )
                }
            }

            // 8 | 16 | 20 Band Selector Pill
            Surface(
                color = StudioCardSurface,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
            ) {
                Row(
                    modifier = Modifier.padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Band",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTextMuted,
                        modifier = Modifier.padding(start = 8.dp, end = 4.dp)
                    )
                    EqBandCount.entries.forEach { mode ->
                        val active = config.bandCount == mode
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable { onSetBandCount(mode) }
                                .testTag("eq_band_mode_${mode.count}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(if (active) StudioCyan else Color.Transparent),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.shortLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) StudioBgTop else StudioTextPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SplineEqualizerCanvas(
    gainsDb: List<Float>,
    freqLabels: List<String>,
    enabled: Boolean,
    onUpdateBandGain: (Int, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val bandCount = gainsDb.size.coerceAtLeast(1)

    BoxWithConstraints(modifier = modifier) {
        val minColWidth = when {
            bandCount <= 8 -> maxWidth / bandCount
            else -> maxOf(maxWidth / bandCount, 48.dp)
        }
        val contentWidth = minColWidth * bandCount
        val scrollState = rememberScrollState()

        Box(
            modifier = Modifier
                .fillMaxSize()
                .horizontalScroll(scrollState)
        ) {
            Box(
                modifier = Modifier
                    .width(contentWidth)
                    .fillMaxHeight()
            ) {
                val trackTopDp = 28.dp
                val trackBottomDp = 28.dp

                // Smooth Spline Curve + Gradient Fill Layer
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = trackTopDp, bottom = trackBottomDp)
                ) {
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) return@Canvas
                    val zeroY = h * 0.5f
                    val colW = w / bandCount

                    fun gainToY(db: Float): Float {
                        val norm = (clampEqDb(db) - MIN_EQ_DB) / (MAX_EQ_DB - MIN_EQ_DB)
                        return h * (1f - norm)
                    }

                    // 0 dB center reference line
                    drawLine(
                        color = Color.White.copy(alpha = 0.14f),
                        start = Offset(0f, zeroY),
                        end = Offset(w, zeroY),
                        strokeWidth = 1.5f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                    )

                    val pts = gainsDb.mapIndexed { i, db ->
                        Offset(colW * (i + 0.5f), gainToY(db))
                    }

                    // Vertical grid tracks per frequency
                    pts.forEach { p ->
                        drawLine(
                            color = Color.White.copy(alpha = 0.12f),
                            start = Offset(p.x, 0f),
                            end = Offset(p.x, h),
                            strokeWidth = 1.5f
                        )
                    }

                    if (pts.isNotEmpty()) {
                        val linePath = Path().apply {
                            moveTo(0f, pts.first().y)
                            lineTo(pts.first().x, pts.first().y)
                            for (i in 0 until pts.lastIndex) {
                                val p0 = pts[i]
                                val p1 = pts[i + 1]
                                val midX = (p0.x + p1.x) * 0.5f
                                cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                            }
                            lineTo(w, pts.last().y)
                        }

                        val fillPath = Path().apply {
                            addPath(linePath)
                            lineTo(w, zeroY)
                            lineTo(0f, zeroY)
                            close()
                        }

                        val activeAccent = if (enabled) StudioCyan else StudioTextMuted
                        val activeFillEnd = if (enabled) StudioElectricBlue else StudioCardElevated

                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    activeAccent.copy(alpha = 0.52f),
                                    activeFillEnd.copy(alpha = 0.24f),
                                    activeAccent.copy(alpha = 0.38f)
                                )
                            )
                        )

                        drawPath(
                            path = linePath,
                            color = if (enabled) Color.White.copy(alpha = 0.92f) else StudioTextMuted,
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                        )

                        // Glowing circular nodes on the curve
                        pts.forEach { p ->
                            if (enabled) {
                                drawCircle(
                                    color = StudioCyan.copy(alpha = 0.32f),
                                    radius = 11.dp.toPx(),
                                    center = p
                                )
                            }
                            drawCircle(
                                color = if (enabled) Color.White else StudioTextMuted,
                                radius = 5.5.dp.toPx(),
                                center = p
                            )
                        }
                    }
                }

                // Per-band draggable vertical touch columns + top dB / bottom Hz readouts
                val latestGainsDb by rememberUpdatedState(gainsDb)
                Row(modifier = Modifier.fillMaxSize()) {
                    gainsDb.forEachIndexed { idx, gainDb ->
                        val hzLabel = freqLabels.getOrElse(idx) { "" }
                        var dragAccumulatorDb by remember(idx, bandCount) { mutableStateOf(gainDb) }

                        BoxWithConstraints(
                            modifier = Modifier
                                .width(minColWidth)
                                .fillMaxHeight()
                                .testTag("eq_band_column_$idx")
                                .pointerInput(idx, bandCount) {
                                    detectTapGestures(
                                        onDoubleTap = {
                                            dragAccumulatorDb = 0f
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onUpdateBandGain(idx, 0f)
                                        }
                                    )
                                }
                                .pointerInput(idx, bandCount) {
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            dragAccumulatorDb = latestGainsDb.getOrElse(idx) { 0f }
                                        },
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            val trackPx = (size.height - 56.dp.toPx()).coerceAtLeast(100f)
                                            val deltaDb = -(dragAmount / trackPx) * (MAX_EQ_DB - MIN_EQ_DB)
                                            val prevZeroSide = dragAccumulatorDb >= 0f
                                            dragAccumulatorDb = clampEqDb(dragAccumulatorDb + deltaDb)
                                            val nextZeroSide = dragAccumulatorDb >= 0f
                                            if (prevZeroSide != nextZeroSide) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                            onUpdateBandGain(idx, dragAccumulatorDb)
                                        }
                                    )
                                }
                        ) {
                            // Top dB readout
                            Text(
                                text = AudioDspMath.formatDb(gainDb),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (enabled) StudioTextPrimary else StudioTextMuted,
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 4.dp)
                            )

                            // Bottom Frequency label
                            Text(
                                text = hzLabel,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = StudioTextMuted,
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Surround3DSpeakersPanel(
    config: AudioEffectConfig,
    onToggleSpeaker: (SurroundSpeaker) -> Unit,
    onSetSpeakerMask: (Int) -> Unit,
    onSetBassBoost: (Float) -> Unit,
    onSetVirtualizer3D: (Float) -> Unit,
    onSetLoudnessGain: (Float) -> Unit,
    onSetReverbRoom: (ReverbRoom) -> Unit,
    onSetDspEngine: (EqDspEngine) -> Unit,
    onOpenEqualizer: () -> Unit,
    onResetAll: () -> Unit,
    onDone: () -> Unit
) {
    val scrollState = rememberScrollState()
    val haptic = LocalHapticFeedback.current
    val pulseTransition = rememberInfiniteTransition(label = "3d_speaker_pulse")
    val pulsePhase by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_ring"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Tap on the speaker to turn it On/Off",
            style = MaterialTheme.typography.bodyMedium,
            color = StudioTextMuted,
            textAlign = TextAlign.Center
        )

        // Interactive 8-Speaker 3D Spatial Arena (inspired by Screenshot 1)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(320.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF13263C), StudioBgTop)
                    )
                )
        ) {
            val density = LocalDensity.current
            val widthPx = with(density) { maxWidth.toPx() }
            val heightPx = with(density) { maxHeight.toPx() }
            val centerX = widthPx * 0.5f
            val centerY = heightPx * 0.5f
            val maxRadiusPx = minOf(widthPx, heightPx) * 0.43f

            Canvas(modifier = Modifier.fillMaxSize()) {
                // Concentric 3D soundstage rings
                val waveRadius = maxRadiusPx * (0.25f + 0.72f * pulsePhase)
                if (config.enabled && config.activeSpeakerCount() > 0) {
                    drawCircle(
                        color = StudioCyan.copy(alpha = (1f - pulsePhase) * 0.28f),
                        radius = waveRadius,
                        center = Offset(centerX, centerY),
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
                drawCircle(
                    color = Color.White.copy(alpha = 0.06f),
                    radius = maxRadiusPx * 0.52f,
                    center = Offset(centerX, centerY),
                    style = Stroke(width = 1.dp.toPx())
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.06f),
                    radius = maxRadiusPx * 0.85f,
                    center = Offset(centerX, centerY),
                    style = Stroke(width = 1.dp.toPx())
                )

                // Dotted rays from listener head to each of the 8 speakers
                SurroundSpeaker.entries.forEach { sp ->
                    val rad = sp.angleDegrees * (PI / 180.0)
                    val r = maxRadiusPx * sp.ringRadiusRatio
                    val sx = centerX + (cos(rad) * r).toFloat()
                    val sy = centerY + (sin(rad) * r).toFloat()
                    val active = config.enabled && sp.isEnabledIn(config.speakerMask)
                    drawLine(
                        color = if (active) StudioCyan.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.14f),
                        start = Offset(centerX, centerY),
                        end = Offset(sx, sy),
                        strokeWidth = if (active) 2.2f else 1.2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                    )
                }

                // Central 3D Listener Head + Glowing Cyan Visor
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF475569), Color(0xFF1E293B))
                    ),
                    radius = 22.dp.toPx(),
                    center = Offset(centerX, centerY)
                )
                drawArc(
                    color = if (config.enabled) StudioCyan else StudioTextMuted,
                    startAngle = 200f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(centerX - 18.dp.toPx(), centerY - 14.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(36.dp.toPx(), 24.dp.toPx()),
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // 8 Interactive Speaker Nodes
            val nodeSizeDp = 56.dp
            val halfNodePx = with(density) { (nodeSizeDp / 2).toPx() }
            SurroundSpeaker.entries.forEach { speaker ->
                val rad = speaker.angleDegrees * (PI / 180.0)
                val r = maxRadiusPx * speaker.ringRadiusRatio
                val sx = centerX + (cos(rad) * r).toFloat() - halfNodePx
                val sy = centerY + (sin(rad) * r).toFloat() - halfNodePx
                val isSpeakerOn = speaker.isEnabledIn(config.speakerMask)

                SpeakerOrbNode(
                    speaker = speaker,
                    isOn = isSpeakerOn,
                    masterActive = config.enabled,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onToggleSpeaker(speaker)
                    },
                    modifier = Modifier
                        .offset { IntOffset(sx.roundToInt(), sy.roundToInt()) }
                        .size(nodeSizeDp)
                        .testTag("speaker_node_${speaker.index}")
                )
            }
        }

        // Quick 3D Stage Presets Row
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            val stageModes = listOf(
                Triple("All 8 Surround", DEFAULT_SPEAKER_MASK, "all8"),
                Triple("5.1 Cinema", 0b10101011, "cinema51"),
                Triple("Front Stereo", 0b10000010, "stereo"),
                Triple("Sub + Front", 0b10010011, "subfront")
            )
            items(stageModes, key = { it.third }) { (label, mask, tag) ->
                val selected = config.speakerMask == mask
                FilterChip(
                    selected = selected,
                    onClick = { onSetSpeakerMask(mask) },
                    label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = StudioCardSurface,
                        labelColor = StudioTextMuted,
                        selectedContainerColor = StudioCyan.copy(alpha = 0.22f),
                        selectedLabelColor = StudioCyan
                    ),
                    modifier = Modifier.testTag("stage_preset_$tag")
                )
            }
        }

        // DSP Sliders Card (Bass Boost, 3D Surround Depth, Immersion Loudness)
        Surface(
            color = StudioCardSurface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                EffectSliderRow(
                    title = "Bass Boost",
                    value = config.bassBoost,
                    accent = StudioCyan,
                    onValueChange = onSetBassBoost,
                    testTag = "slider_bass_boost"
                )
                EffectSliderRow(
                    title = "3D Surround Immersion",
                    value = config.virtualizer3D,
                    accent = StudioMint,
                    onValueChange = onSetVirtualizer3D,
                    testTag = "slider_3d_virtualizer"
                )
                EffectSliderRow(
                    title = "System Loudness Boost",
                    value = config.loudnessGain,
                    accent = Color(0xFFA78BFA),
                    onValueChange = onSetLoudnessGain,
                    testTag = "slider_loudness_boost"
                )

                Text(
                    text = "3D Room Acoustics",
                    style = MaterialTheme.typography.labelLarge,
                    color = StudioTextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ReverbRoom.entries) { room ->
                        val selected = config.reverbRoom == room
                        FilterChip(
                            selected = selected,
                            onClick = { onSetReverbRoom(room) },
                            label = { Text(room.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = StudioCardElevated,
                                labelColor = StudioTextMuted,
                                selectedContainerColor = StudioCyan.copy(alpha = 0.25f),
                                selectedLabelColor = StudioCyan
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("reverb_room_${room.name.lowercase()}")
                        )
                    }
                }

                Text(
                    text = "DSP Engine Mode",
                    style = MaterialTheme.typography.labelLarge,
                    color = StudioTextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(EqDspEngine.entries) { engine ->
                        val selected = config.dspEngine == engine
                        FilterChip(
                            selected = selected,
                            onClick = { onSetDspEngine(engine) },
                            label = { Text(engine.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = StudioCardElevated,
                                labelColor = StudioTextMuted,
                                selectedContainerColor = StudioMint.copy(alpha = 0.22f),
                                selectedLabelColor = StudioMint
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("eq_engine_${engine.name.lowercase()}")
                        )
                    }
                }
            }
        }

        // Bottom Bar matching Screenshot 1: Equalizer | RESET | DONE
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = onOpenEqualizer,
                modifier = Modifier.testTag("3d_to_equalizer_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = StudioTextPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("Equalizer", color = StudioTextPrimary, fontWeight = FontWeight.SemiBold)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = onResetAll,
                    modifier = Modifier.testTag("eq_reset_button")
                ) {
                    Text("RESET", color = StudioCyan, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onDone,
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = StudioBgTop),
                    modifier = Modifier.testTag("eq_done_button")
                ) {
                    Text("DONE", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SpeakerOrbNode(
    speaker: SurroundSpeaker,
    isOn: Boolean,
    masterActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeGlow = isOn && masterActive
    Box(
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension * 0.44f
            val c = center
            // Outer 3D speaker housing bezel
            drawCircle(
                brush = Brush.linearGradient(
                    colors = if (isOn) {
                        listOf(Color(0xFFE2E8F0), Color(0xFF64748B))
                    } else {
                        listOf(Color(0xFF475569), Color(0xFF1E293B))
                    }
                ),
                radius = r,
                center = c
            )
            // Inner dark acoustic cone
            drawCircle(
                brush = Brush.radialGradient(
                    colors = if (isOn) {
                        listOf(Color(0xFF0F172A), Color(0xFF1E293B))
                    } else {
                        listOf(Color(0xFF090D16), Color(0xFF111827))
                    },
                    center = c,
                    radius = r * 0.78f
                ),
                radius = r * 0.78f,
                center = c
            )
            // Glowing LED ring when active
            if (activeGlow) {
                drawCircle(
                    color = StudioCyan.copy(alpha = 0.85f),
                    radius = r * 0.84f,
                    center = c,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }
        Text(
            text = speaker.shortLabel,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (activeGlow) StudioCyan else if (isOn) Color.White else StudioTextMuted
        )
    }
}

@Composable
private fun EffectSliderRow(
    title: String,
    value: Float,
    accent: Color,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = StudioTextPrimary,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "${(value * 100f).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = value.coerceIn(0f, 1f),
            onValueChange = onValueChange,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = Color.White.copy(alpha = 0.14f)
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun PresetsBrowserSheetContent(
    presets: List<EqPreset>,
    activePresetId: String,
    onSelectPreset: (EqPreset) -> Unit,
    onDeleteCustomPreset: (String) -> Unit
) {
    val grouped = remember(presets) { presets.groupBy { it.category } }
    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Equalizer & 3D Presets (${presets.size})",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = StudioTextPrimary
            )
            Text(
                text = "Tap any profile to tune 8 / 16 / 20 bands & 3D Sound",
                style = MaterialTheme.typography.bodySmall,
                color = StudioTextMuted
            )
        }

        grouped.forEach { (category, list) ->
            item(key = "header_$category") {
                Text(
                    text = category.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = StudioCyan,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            items(list, key = { it.id }) { preset ->
                val selected = preset.id == activePresetId
                Surface(
                    onClick = { onSelectPreset(preset) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) StudioCyan.copy(alpha = 0.18f) else StudioCardSurface,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (selected) StudioCyan else Color.White.copy(alpha = 0.08f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("preset_sheet_item_${preset.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = if (selected) StudioCyan else StudioTextMuted
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preset.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) StudioCyan else StudioTextPrimary
                            )
                            Text(
                                text = "Bass ${(preset.bassBoost * 100).roundToInt()}% • 3D ${(preset.virtualizer3D * 100).roundToInt()}% • ${preset.reverbRoom.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioTextMuted
                            )
                        }
                        if (preset.isUserSaved) {
                            IconButton(
                                onClick = { onDeleteCustomPreset(preset.id) },
                                modifier = Modifier.testTag("delete_preset_${preset.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete preset ${preset.name}",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
