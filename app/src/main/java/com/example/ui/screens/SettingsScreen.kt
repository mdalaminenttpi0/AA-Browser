package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.prefs.BrowserSettings
import com.example.data.prefs.SearchEngine
import com.example.data.prefs.ThemeMode
import com.example.ui.theme.LocalBrowserColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: BrowserSettings,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetSearchEngine: (SearchEngine) -> Unit,
    onSetAdBlockEnabled: (Boolean) -> Unit,
    onSetCosmeticFilterEnabled: (Boolean) -> Unit,
    onSetJavaScriptEnabled: (Boolean) -> Unit,
    onSetForceDarkWebContent: (Boolean) -> Unit,
    onSetDesktopModeDefault: (Boolean) -> Unit,
    onRemoveAllowlistHost: (String) -> Unit,
    onClearAllBrowsingData: () -> Unit,
    onOpenThemeStudio: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var showClearDialog by remember { mutableStateOf(false) }
    val semantic = LocalBrowserColors.current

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
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge
                    )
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
                // Appearance Card
                item {
                    SettingsSectionCard(title = "Appearance & Dark Mode") {
                        Text(
                            text = "App Theme",
                            style = MaterialTheme.typography.titleSmall
                        )
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        ) {
                            ThemeMode.entries.forEachIndexed { index, mode ->
                                SegmentedButton(
                                    selected = settings.themeMode == mode,
                                    onClick = { onSetThemeMode(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = ThemeMode.entries.size
                                    ),
                                    modifier = Modifier.testTag("theme_mode_${mode.name.lowercase()}")
                                ) {
                                    Text(mode.label)
                                }
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                        SettingsSwitchRow(
                            title = "Dark Web Pages",
                            subtitle = "Automatically adapt web pages in dark mode (Android 13+)",
                            checked = settings.forceDarkWebContent,
                            onCheckedChange = onSetForceDarkWebContent,
                            testTag = "switch_dark_web_pages"
                        )

                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                        Surface(
                            onClick = onOpenThemeStudio,
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("open_theme_studio_from_settings")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Palette,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Open Theme Studio",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${settings.themeAccent.label} • ${settings.wallpaperStyle.label} • ${settings.textStyleOption.label}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                // Ad & Tracker Blocker Card
                item {
                    SettingsSectionCard(title = "Privacy Shield (Ad Blocker)") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = semantic.shieldGreen
                            )
                            Text(
                                text = "${settings.totalAdsBlocked} total ads & trackers blocked",
                                style = MaterialTheme.typography.titleSmall,
                                color = semantic.shieldGreen,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        SettingsSwitchRow(
                            title = "Block Ads & Trackers",
                            subtitle = "Intercept known ad servers, analytics pixels, and popups",
                            checked = settings.adBlockEnabled,
                            onCheckedChange = onSetAdBlockEnabled,
                            testTag = "switch_ad_blocker"
                        )

                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                        SettingsSwitchRow(
                            title = "Cosmetic Element Filtering",
                            subtitle = "Hide empty ad containers and sponsored banners on pages",
                            checked = settings.cosmeticFilterEnabled,
                            onCheckedChange = onSetCosmeticFilterEnabled,
                            testTag = "switch_cosmetic_filter"
                        )

                        if (settings.allowlistedHosts.isNotEmpty()) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                            Text(
                                text = "Paused Sites (Allowlist)",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                settings.allowlistedHosts.take(6).forEach { host ->
                                    FilterChip(
                                        selected = true,
                                        onClick = { onRemoveAllowlistHost(host) },
                                        label = { Text(host) },
                                        trailingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Remove $host"
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Search & Engine Card
                item {
                    SettingsSectionCard(title = "Search & Engine") {
                        Text(
                            text = "Default Search Engine",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SearchEngine.entries.take(2).forEach { engine ->
                                FilterChip(
                                    selected = settings.searchEngine == engine,
                                    onClick = { onSetSearchEngine(engine) },
                                    label = { Text(engine.label) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SearchEngine.entries.drop(2).forEach { engine ->
                                FilterChip(
                                    selected = settings.searchEngine == engine,
                                    onClick = { onSetSearchEngine(engine) },
                                    label = { Text(engine.label) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                        SettingsSwitchRow(
                            title = "Enable JavaScript",
                            subtitle = "Required by most interactive websites",
                            checked = settings.javaScriptEnabled,
                            onCheckedChange = onSetJavaScriptEnabled,
                            testTag = "switch_javascript"
                        )

                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                        SettingsSwitchRow(
                            title = "Desktop Site by Default",
                            subtitle = "Request desktop viewport for new tabs",
                            checked = settings.desktopModeDefault,
                            onCheckedChange = onSetDesktopModeDefault,
                            testTag = "switch_desktop_default"
                        )
                    }
                }

                // Browsing Data Card
                item {
                    SettingsSectionCard(title = "Data & Storage") {
                        Surface(
                            onClick = { showClearDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("clear_browsing_data_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteForever,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                                Column {
                                    Text(
                                        text = "Clear Browsing Data",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Text(
                                        text = "Clears cached pages, cookies, and browsing history",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear Browsing Data?") },
            text = {
                Text("This will remove your browsing history, cookies, and cached web files. Your bookmarks and downloaded files will stay intact.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearAllBrowsingData()
                        showClearDialog = false
                    },
                    modifier = Modifier.testTag("confirm_clear_data_button")
                ) {
                    Text("Clear All", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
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
