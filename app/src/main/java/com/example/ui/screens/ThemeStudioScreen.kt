package com.example.ui.screens

import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.prefs.AnimationStyle
import com.example.data.prefs.BrowserIconEffect
import com.example.data.prefs.BrowserSettings
import com.example.data.prefs.CornerStyle
import com.example.data.prefs.TextStyleOption
import com.example.data.prefs.ThemeAccent
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.WallpaperStyle
import com.example.ui.components.AABrowseBrandMark
import com.example.ui.components.BrowserIconEffectPickerRow
import com.example.ui.components.WallpaperBackdrop
import com.example.ui.theme.LocalBrowserColors
import com.example.ui.theme.fontFamiliesForOption
import com.example.ui.theme.threeDSphere
import com.example.ui.theme.threeDSurface
import java.util.Locale
import kotlin.math.roundToInt

private data class ThemePresetSpec(
    val title: String,
    val subtitle: String,
    val swatchColor: Color,
    val themeMode: ThemeMode,
    val oledBlackMode: Boolean,
    val themeAccent: ThemeAccent,
    val wallpaperStyle: WallpaperStyle,
    val animatedWallpaper: Boolean,
    val animationStyle: AnimationStyle,
    val textStyleOption: TextStyleOption,
    val cornerStyle: CornerStyle
)

private val CURATED_PRESETS = listOf(
    ThemePresetSpec(
        title = "Obsidian Neon 3D",
        subtitle = "OLED 3D • Aurora",
        swatchColor = Color(0xFF38BDF8),
        themeMode = ThemeMode.DARK,
        oledBlackMode = true,
        themeAccent = ThemeAccent.COBALT,
        wallpaperStyle = WallpaperStyle.MIDNIGHT_NEBULA,
        animatedWallpaper = true,
        animationStyle = AnimationStyle.SPRING,
        textStyleOption = TextStyleOption.MODERN_SANS,
        cornerStyle = CornerStyle.BALANCED
    ),
    ThemePresetSpec(
        title = "Mint Aurora 3D",
        subtitle = "Light 3D • Geometric",
        swatchColor = Color(0xFF059669),
        themeMode = ThemeMode.LIGHT,
        oledBlackMode = false,
        themeAccent = ThemeAccent.EMERALD,
        wallpaperStyle = WallpaperStyle.AURORA_MINT,
        animatedWallpaper = true,
        animationStyle = AnimationStyle.SPRING,
        textStyleOption = TextStyleOption.GEOMETRIC,
        cornerStyle = CornerStyle.PILL
    ),
    ThemePresetSpec(
        title = "Editorial Paper 3D",
        subtitle = "Serif 3D • Tactile",
        swatchColor = Color(0xFFDC2626),
        themeMode = ThemeMode.LIGHT,
        oledBlackMode = false,
        themeAccent = ThemeAccent.CRIMSON,
        wallpaperStyle = WallpaperStyle.NONE,
        animatedWallpaper = false,
        animationStyle = AnimationStyle.SUBTLE,
        textStyleOption = TextStyleOption.EDITORIAL,
        cornerStyle = CornerStyle.SHARP
    ),
    ThemePresetSpec(
        title = "Sunset Glass 3D",
        subtitle = "Warm 3D • Expressive",
        swatchColor = Color(0xFFA78BFA),
        themeMode = ThemeMode.DARK,
        oledBlackMode = false,
        themeAccent = ThemeAccent.VIOLET,
        wallpaperStyle = WallpaperStyle.SUNSET_EMBER,
        animatedWallpaper = true,
        animationStyle = AnimationStyle.SPRING,
        textStyleOption = TextStyleOption.MODERN_SANS,
        cornerStyle = CornerStyle.PILL
    ),
    ThemePresetSpec(
        title = "Cyber Mono 3D",
        subtitle = "Amber 3D • Crisp",
        swatchColor = Color(0xFFFBBF24),
        themeMode = ThemeMode.DARK,
        oledBlackMode = true,
        themeAccent = ThemeAccent.AMBER,
        wallpaperStyle = WallpaperStyle.MIDNIGHT_NEBULA,
        animatedWallpaper = false,
        animationStyle = AnimationStyle.NONE,
        textStyleOption = TextStyleOption.MONO,
        cornerStyle = CornerStyle.SHARP
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeStudioScreen(
    settings: BrowserSettings,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetOledBlackMode: (Boolean) -> Unit,
    onSetThemeAccent: (ThemeAccent) -> Unit,
    onSetCustomAccentArgb: (Long) -> Unit,
    onSetWallpaperStyle: (WallpaperStyle) -> Unit,
    onPickCustomWallpaperUri: (Uri) -> Unit,
    onSetWallpaperDim: (Float) -> Unit,
    onSetWallpaperBlur: (Float) -> Unit,
    onSetAnimatedWallpaper: (Boolean) -> Unit,
    onSetAnimationStyle: (AnimationStyle) -> Unit,
    onSetIconEffect: (BrowserIconEffect) -> Unit,
    onSetUiTextScale: (Float) -> Unit,
    onSetWebTextZoom: (Int) -> Unit,
    onSetTextStyleOption: (TextStyleOption) -> Unit,
    onSetCornerStyle: (CornerStyle) -> Unit,
    onSetSurfaceOpacity: (Float) -> Unit,
    onSetBottomAddressBar: (Boolean) -> Unit,
    onSetSingleLineToolbar: (Boolean) -> Unit,
    onSetShowNavBack: (Boolean) -> Unit,
    onSetShowNavForward: (Boolean) -> Unit,
    onSetShowNavHome: (Boolean) -> Unit,
    onSetShowNavDownload: (Boolean) -> Unit,
    onApplyPreset: (
        ThemeMode,
        Boolean,
        ThemeAccent,
        WallpaperStyle,
        Boolean,
        AnimationStyle,
        TextStyleOption,
        CornerStyle
    ) -> Unit,
    onResetDefaults: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val semantic = LocalBrowserColors.current
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onPickCustomWallpaperUri(uri)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("theme_studio_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = {
                    Text(
                        text = "Theme Studio",
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                actions = {
                    TextButton(
                        onClick = onResetDefaults,
                        modifier = Modifier.testTag("theme_studio_reset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(" Reset")
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp)
                    .align(Alignment.TopCenter),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Live Interactive Preview
                item {
                    LiveThemePreviewCard(
                        settings = settings,
                        isDark = semantic.isDark
                    )
                }

                // 1-Tap Presets
                item {
                    StudioSectionCard(
                        title = "Curated Theme Presets",
                        icon = Icons.Rounded.Palette
                    ) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(CURATED_PRESETS) { preset ->
                                val presetRadius = settings.cornerStyle.cardRadiusDp.dp
                                Surface(
                                    onClick = {
                                        onApplyPreset(
                                            preset.themeMode,
                                            preset.oledBlackMode,
                                            preset.themeAccent,
                                            preset.wallpaperStyle,
                                            preset.animatedWallpaper,
                                            preset.animationStyle,
                                            preset.textStyleOption,
                                            preset.cornerStyle
                                        )
                                    },
                                    shape = RoundedCornerShape(presetRadius),
                                    color = Color.Transparent,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .threeDSurface(
                                            cornerRadius = presetRadius,
                                            baseColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f),
                                            accentRim = preset.swatchColor,
                                            extrudeDp = 3.5.dp
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(24.dp)
                                                .threeDSphere(baseColor = preset.swatchColor, isDark = semantic.isDark)
                                                .clip(CircleShape)
                                        )
                                        Column {
                                            Text(
                                                text = preset.title,
                                                style = MaterialTheme.typography.titleSmall
                                            )
                                            Text(
                                                text = preset.subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Color & Mode
                item {
                    StudioSectionCard(
                        title = "Mode & Accent Color",
                        icon = Icons.Rounded.ColorLens
                    ) {
                        Text(
                            text = "Brightness Mode",
                            style = MaterialTheme.typography.titleSmall
                        )
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        ) {
                            ThemeMode.entries.forEachIndexed { idx, mode ->
                                SegmentedButton(
                                    selected = settings.themeMode == mode,
                                    onClick = { onSetThemeMode(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, ThemeMode.entries.size),
                                    modifier = Modifier.testTag("studio_mode_${mode.name.lowercase()}")
                                ) {
                                    Text(mode.label)
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        StudioSwitchRow(
                            title = "Pure OLED Black",
                            subtitle = "True #000000 background in dark mode",
                            checked = settings.oledBlackMode,
                            onCheckedChange = onSetOledBlackMode,
                            testTag = "studio_oled_switch"
                        )

                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                        Text(
                            text = "Accent Palette",
                            style = MaterialTheme.typography.titleSmall
                        )
                        LazyRow(
                            modifier = Modifier.padding(top = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(ThemeAccent.entries) { accent ->
                                val selected = settings.themeAccent == accent
                                val swatch = if (accent == ThemeAccent.CUSTOM) {
                                    Color((settings.customAccentArgb and 0x00FFFFFFL) or 0xFF000000L)
                                } else {
                                    Color(if (semantic.isDark) accent.darkHex else accent.lightHex)
                                }
                                val accentCardColor = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.90f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.68f)
                                }
                                Surface(
                                    onClick = { onSetThemeAccent(accent) },
                                    shape = RoundedCornerShape(14.dp),
                                    color = Color.Transparent,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .threeDSurface(
                                            cornerRadius = 14.dp,
                                            baseColor = accentCardColor,
                                            accentRim = swatch,
                                            isPressedOrSelected = selected,
                                            extrudeDp = if (selected) 4.dp else 2.5.dp
                                        )
                                        .testTag("studio_accent_${accent.name.lowercase()}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(22.dp)
                                                .threeDSphere(baseColor = swatch, isDark = semantic.isDark)
                                                .clip(CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (selected) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = accent.label,
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                }
                            }
                        }

                        if (settings.themeAccent == ThemeAccent.CUSTOM) {
                            Spacer(Modifier.height(14.dp))
                            CustomRgbAccentEditor(
                                currentArgb = settings.customAccentArgb,
                                onArgbChanged = onSetCustomAccentArgb
                            )
                        }
                    }
                }

                // Wallpaper & Effects
                item {
                    StudioSectionCard(
                        title = "Wallpaper & Backdrop Effects",
                        icon = Icons.Rounded.Wallpaper
                    ) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(WallpaperStyle.entries) { style ->
                                FilterChip(
                                    selected = settings.wallpaperStyle == style,
                                    onClick = {
                                        if (style == WallpaperStyle.CUSTOM_PHOTO && settings.customWallpaperPath.isBlank()) {
                                            photoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        } else {
                                            onSetWallpaperStyle(style)
                                        }
                                    },
                                    label = { Text(style.label) },
                                    modifier = Modifier.testTag("studio_wallpaper_${style.name.lowercase()}")
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        FilledTonalButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("studio_pick_photo_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Image,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text("  Pick Wallpaper Photo from Gallery")
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                        StudioSwitchRow(
                            title = "Animated Aurora Motion",
                            subtitle = "Smooth floating light waves over wallpaper",
                            checked = settings.animatedWallpaper,
                            onCheckedChange = onSetAnimatedWallpaper,
                            testTag = "studio_animated_wallpaper_switch"
                        )

                        Spacer(Modifier.height(12.dp))
                        StudioSliderRow(
                            label = "Wallpaper Dim",
                            valueText = "${(settings.wallpaperDim * 100).roundToInt()}%",
                            value = settings.wallpaperDim,
                            valueRange = 0f..0.75f,
                            onValueChange = onSetWallpaperDim
                        )

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Spacer(Modifier.height(8.dp))
                            StudioSliderRow(
                                label = "Wallpaper Blur",
                                valueText = "${settings.wallpaperBlur.roundToInt()} dp",
                                value = settings.wallpaperBlur,
                                valueRange = 0f..24f,
                                onValueChange = onSetWallpaperBlur
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        StudioSliderRow(
                            label = "Card & Toolbar Opacity",
                            valueText = "${(settings.surfaceOpacity * 100).roundToInt()}%",
                            value = settings.surfaceOpacity,
                            valueRange = 0.70f..1.0f,
                            onValueChange = onSetSurfaceOpacity
                        )
                    }
                }

                // Animations & Corner Shape
                item {
                    StudioSectionCard(
                        title = "Animations & Shape",
                        icon = Icons.Rounded.Animation
                    ) {
                        Text(
                            text = "UI Transition Animation",
                            style = MaterialTheme.typography.titleSmall
                        )
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        ) {
                            AnimationStyle.entries.forEachIndexed { idx, style ->
                                SegmentedButton(
                                    selected = settings.animationStyle == style,
                                    onClick = { onSetAnimationStyle(style) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, AnimationStyle.entries.size),
                                    modifier = Modifier.testTag("studio_anim_${style.name.lowercase()}")
                                ) {
                                    Text(style.label)
                                }
                            }
                        }
                        Text(
                            text = settings.animationStyle.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp)
                        )

                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                        Text(
                            text = "App Icon & Animation",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "${settings.iconEffect.label} — ${settings.iconEffect.subtitle}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
                        )
                        BrowserIconEffectPickerRow(
                            currentEffect = settings.iconEffect,
                            onSelect = onSetIconEffect
                        )

                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RoundedCorner,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Corner Roundness",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        ) {
                            CornerStyle.entries.forEachIndexed { idx, style ->
                                SegmentedButton(
                                    selected = settings.cornerStyle == style,
                                    onClick = { onSetCornerStyle(style) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, CornerStyle.entries.size),
                                    modifier = Modifier.testTag("studio_corner_${style.name.lowercase()}")
                                ) {
                                    Text(style.label)
                                }
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                        Text(
                            text = "Address & Navigation Bar",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Place Home, Back, Forward & Download with the address bar at Top or Bottom",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        ) {
                            listOf(false to "Top", true to "Bottom").forEachIndexed { idx, (isBottom, label) ->
                                SegmentedButton(
                                    selected = settings.bottomAddressBar == isBottom,
                                    onClick = { onSetBottomAddressBar(isBottom) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, 2),
                                    modifier = Modifier.testTag("studio_toolbar_${label.lowercase()}")
                                ) {
                                    Text(label)
                                }
                            }
                        }
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        ) {
                            listOf(true to "One Line", false to "Two Rows").forEachIndexed { idx, (singleLine, label) ->
                                SegmentedButton(
                                    selected = settings.singleLineToolbar == singleLine,
                                    onClick = { onSetSingleLineToolbar(singleLine) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, 2),
                                    modifier = Modifier.testTag("studio_toolbar_layout_${if (singleLine) "single" else "two"}")
                                ) {
                                    Text(label)
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = settings.showNavBack,
                                onClick = { onSetShowNavBack(!settings.showNavBack) },
                                label = { Text("Back") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null) },
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = settings.showNavForward,
                                onClick = { onSetShowNavForward(!settings.showNavForward) },
                                label = { Text("Forward") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = settings.showNavHome,
                                onClick = { onSetShowNavHome(!settings.showNavHome) },
                                label = { Text("Home") },
                                leadingIcon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = settings.showNavDownload,
                                onClick = { onSetShowNavDownload(!settings.showNavDownload) },
                                label = { Text("Download") },
                                leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Text Size & Text Style
                item {
                    StudioSectionCard(
                        title = "Text Style & Font Size",
                        icon = Icons.Rounded.FormatSize
                    ) {
                        Text(
                            text = "Font Style",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Column(
                            modifier = Modifier.padding(top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TextStyleOption.entries.forEach { option ->
                                val selected = settings.textStyleOption == option
                                val (displayFont, bodyFont, _) = fontFamiliesForOption(option)
                                val fontCardColor = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f)
                                }
                                Surface(
                                    onClick = { onSetTextStyleOption(option) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color.Transparent,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .threeDSurface(
                                            cornerRadius = 12.dp,
                                            baseColor = fontCardColor,
                                            isPressedOrSelected = selected,
                                            extrudeDp = if (selected) 3.5.dp else 2.dp
                                        )
                                        .testTag("studio_font_${option.name.lowercase()}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = option.label,
                                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = displayFont),
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "Aa Bb Cc • ${option.sampleTag}",
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = bodyFont),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "Selected",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                        StudioSliderRow(
                            label = "Browser UI Text Size",
                            valueText = "${(settings.uiTextScale * 100).roundToInt()}%",
                            value = settings.uiTextScale,
                            valueRange = 0.85f..1.35f,
                            onValueChange = onSetUiTextScale
                        )

                        Spacer(Modifier.height(8.dp))
                        StudioSliderRow(
                            label = "Webpage Text Zoom",
                            valueText = "${settings.webTextZoom}%",
                            value = settings.webTextZoom.toFloat(),
                            valueRange = 75f..175f,
                            onValueChange = { onSetWebTextZoom(it.roundToInt()) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveThemePreviewCard(
    settings: BrowserSettings,
    isDark: Boolean
) {
    val corner = settings.cornerStyle.cardRadiusDp.dp
    val pillCorner = (settings.cornerStyle.cardRadiusDp * 0.75f).coerceAtLeast(4f).dp
    val badgeCorner = (settings.cornerStyle.cardRadiusDp * 0.65f).coerceAtLeast(4f).dp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(182.dp)
            .threeDSurface(
                cornerRadius = corner,
                baseColor = MaterialTheme.colorScheme.surface,
                extrudeDp = 4.5.dp,
                shadowDp = 8.dp
            )
            .clip(RoundedCornerShape(corner))
    ) {
        WallpaperBackdrop(
            wallpaperStyle = settings.wallpaperStyle,
            customWallpaperPath = settings.customWallpaperPath,
            wallpaperDim = settings.wallpaperDim,
            wallpaperBlur = settings.wallpaperBlur,
            animatedWallpaper = settings.animatedWallpaper,
            animationStyle = settings.animationStyle,
            isDark = isDark,
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Mini 3D Omnibox Preview
            Surface(
                shape = RoundedCornerShape(pillCorner),
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .threeDSurface(
                        cornerRadius = pillCorner,
                        baseColor = MaterialTheme.colorScheme.surface.copy(alpha = settings.surfaceOpacity),
                        isDark = isDark,
                        extrudeDp = 3.dp
                    )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "https://aabrowse.dev/3d-preview",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "${settings.webTextZoom}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // Mini 3D Content Card Preview
            Surface(
                shape = RoundedCornerShape(corner),
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .threeDSurface(
                        cornerRadius = corner,
                        baseColor = MaterialTheme.colorScheme.surface.copy(alpha = settings.surfaceOpacity),
                        isDark = isDark,
                        extrudeDp = 4.dp
                    )
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AABrowseBrandMark(
                        effect = settings.iconEffect,
                        size = 36.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AA browse 3D Preview",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${settings.iconEffect.label} • ${settings.textStyleOption.label} • ${(settings.uiTextScale * 100).roundToInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        color = Color.Transparent,
                        shape = RoundedCornerShape(badgeCorner),
                        modifier = Modifier.threeDSurface(
                            cornerRadius = badgeCorner,
                            baseColor = MaterialTheme.colorScheme.primary,
                            isDark = isDark,
                            extrudeDp = 2.5.dp,
                            isPressedOrSelected = true
                        )
                    ) {
                        Text(
                            text = "3D Active",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomRgbAccentEditor(
    currentArgb: Long,
    onArgbChanged: (Long) -> Unit
) {
    val red = ((currentArgb shr 16) and 0xFF).toInt()
    val green = ((currentArgb shr 8) and 0xFF).toInt()
    val blue = (currentArgb and 0xFF).toInt()

    fun updateChannel(r: Int = red, g: Int = green, b: Int = blue) {
        val next = (0xFFL shl 24) or ((r and 0xFF).toLong() shl 16) or ((g and 0xFF).toLong() shl 8) or (b and 0xFF).toLong()
        onArgbChanged(next)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Custom RGB Accent", style = MaterialTheme.typography.labelLarge)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .threeDSphere(baseColor = Color((currentArgb and 0x00FFFFFFL) or 0xFF000000L))
                            .clip(CircleShape)
                    )
                    Text(
                        text = String.format(Locale.US, "#%02X%02X%02X", red, green, blue),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            RgbSlider("R", red, Color(0xFFEF4444)) { updateChannel(r = it) }
            RgbSlider("G", green, Color(0xFF10B981)) { updateChannel(g = it) }
            RgbSlider("B", blue, Color(0xFF3B82F6)) { updateChannel(b = it) }
        }
    }
}

@Composable
private fun RgbSlider(
    channelLabel: String,
    value: Int,
    tint: Color,
    onValueChange: (Int) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = channelLabel,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = tint,
            modifier = Modifier.widthIn(min = 18.dp)
        )
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.roundToInt().coerceIn(0, 255)) },
            valueRange = 0f..255f,
            colors = SliderDefaults.colors(
                thumbColor = tint,
                activeTrackColor = tint
            ),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.widthIn(min = 28.dp)
        )
    }
}

@Composable
private fun StudioSectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable () -> Unit
) {
    val cornerDp = LocalBrowserColors.current.cardCornerDp.dp
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .threeDSurface(
                cornerRadius = cornerDp,
                baseColor = MaterialTheme.colorScheme.surface,
                extrudeDp = 4.dp,
                shadowDp = 6.dp
            )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 12.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = title.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }
            content()
        }
    }
}

@Composable
private fun StudioSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun StudioSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, style = MaterialTheme.typography.titleSmall)
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange
        )
    }
}
