package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddHome
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPasteGo
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HideImage
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Javascript
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.browser.BrowserTab
import com.example.browser.OmniboxSuggestion
import com.example.browser.SuggestionSource
import com.example.browser.computeOmniboxSuggestions
import com.example.data.local.BookmarkEntity
import com.example.data.local.ExtensionEntity
import com.example.data.local.HistoryEntity
import com.example.data.prefs.BrowserSettings
import com.example.data.prefs.SearchEngine
import com.example.ui.theme.LocalBrowserColors

@Composable
fun BrowserTopBar(
    activeTab: BrowserTab,
    tabs: List<BrowserTab>,
    bookmarks: List<BookmarkEntity>,
    history: List<HistoryEntity>,
    searchEngine: SearchEngine,
    isWideLayout: Boolean,
    isBottomToolbar: Boolean,
    adBlockEnabled: Boolean,
    isSiteAllowlisted: Boolean,
    isBookmarked: Boolean,
    activeDownloadCount: Int,
    focusTrigger: Int,
    onSubmitInput: (String) -> Unit,
    onShieldClick: () -> Unit,
    onToggleBookmark: () -> Unit,
    onReloadOrStop: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: () -> Unit,
    onOpenTabSwitcher: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenMenu: () -> Unit
) {
    val semantic = LocalBrowserColors.current
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    var isFocused by remember { mutableStateOf(false) }
    var textValue by remember(activeTab.id, activeTab.url) {
        mutableStateOf(if (activeTab.isHome) "" else activeTab.url)
    }

    LaunchedEffect(focusTrigger) {
        if (focusTrigger > 0) {
            textValue = if (activeTab.isHome) "" else activeTab.url
            focusRequester.requestFocus()
        }
    }

    val suggestions: List<OmniboxSuggestion> = remember(isFocused, textValue, bookmarks, history) {
        if (!isFocused) emptyList()
        else computeOmniboxSuggestions(textValue, bookmarks, history, limit = 5)
    }

    val progressBar: @Composable () -> Unit = {
        if (activeTab.isLoading) {
            LinearProgressIndicator(
                progress = { (activeTab.progress / 100f).coerceIn(0.05f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
            )
        } else {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }

    Surface(
        color = if (activeTab.isIncognito) {
            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.28f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = semantic.surfaceOpacity)
        },
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (isBottomToolbar) Modifier else Modifier.statusBarsPadding())
        ) {
            if (isBottomToolbar) {
                progressBar()
            }

            if (isBottomToolbar) {
                AnimatedVisibility(visible = isFocused && (suggestions.isNotEmpty() || textValue.isNotBlank())) {
                    OmniboxSuggestionList(
                        query = textValue,
                        searchEngine = searchEngine,
                        suggestions = suggestions,
                        onSelectUrl = { target ->
                            focusManager.clearFocus()
                            onSubmitInput(target)
                        }
                    )
                }
            }
            if (isWideLayout) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    tabs.forEach { tab ->
                        val selected = tab.id == activeTab.id
                        Surface(
                            onClick = { onSelectTab(tab.id) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            },
                            modifier = Modifier.widthIn(min = 120.dp, max = 210.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (tab.isIncognito) {
                                    Icon(
                                        imageVector = Icons.Rounded.VisibilityOff,
                                        contentDescription = null,
                                        tint = semantic.privateAccent,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                Text(
                                    text = tab.title.ifBlank { tab.displayHost },
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .clickable { onCloseTab(tab.id) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.cd_close_tab),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                    IconButton(onClick = onNewTab) {
                        Icon(imageVector = Icons.Rounded.Add, contentDescription = stringResource(R.string.new_tab))
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isWideLayout) {
                    IconButton(onClick = onBack, enabled = activeTab.canGoBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                    IconButton(onClick = onForward, enabled = activeTab.canGoForward) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = stringResource(R.string.cd_forward))
                    }
                    IconButton(onClick = onHome) {
                        Icon(Icons.Rounded.Home, contentDescription = stringResource(R.string.cd_home))
                    }
                }

                val shieldActive = adBlockEnabled && !isSiteAllowlisted
                Surface(
                    onClick = onShieldClick,
                    shape = RoundedCornerShape(14.dp),
                    color = if (shieldActive) {
                        semantic.shieldGreen.copy(alpha = 0.14f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("shield_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = stringResource(R.string.cd_shield),
                            tint = if (shieldActive) semantic.shieldGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        if (activeTab.blockedCount > 0) {
                            Text(
                                text = activeTab.blockedCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (shieldActive) semantic.shieldGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                    border = BorderStroke(
                        width = if (isFocused) 1.5.dp else 1.dp,
                        color = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = when {
                                activeTab.isIncognito -> Icons.Rounded.VisibilityOff
                                activeTab.isHome || isFocused -> Icons.Rounded.Search
                                activeTab.isSecure -> Icons.Rounded.Lock
                                else -> Icons.Rounded.Search
                            },
                            contentDescription = null,
                            tint = when {
                                activeTab.isIncognito -> semantic.privateAccent
                                activeTab.isSecure && !isFocused -> semantic.shieldGreen
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(16.dp)
                        )

                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (textValue.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.omnibox_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = if (isFocused) textValue else if (activeTab.isHome) "" else activeTab.displayHost,
                                onValueChange = { textValue = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Go
                                ),
                                keyboardActions = KeyboardActions(
                                    onGo = {
                                        val input = textValue.trim()
                                        focusManager.clearFocus()
                                        if (input.isNotEmpty()) onSubmitInput(input)
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester)
                                    .onFocusChanged { state ->
                                        if (state.isFocused && !isFocused) {
                                            textValue = if (activeTab.isHome) "" else activeTab.url
                                        }
                                        isFocused = state.isFocused
                                    }
                                    .testTag("omnibox_input")
                            )
                        }

                        if (isFocused && textValue.isNotEmpty()) {
                            IconButton(
                                onClick = { textValue = "" },
                                modifier = Modifier.testTag("omnibox_clear_button")
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_clear_url), modifier = Modifier.size(18.dp))
                            }
                        } else if (!activeTab.isHome) {
                            IconButton(
                                onClick = onToggleBookmark,
                                modifier = Modifier.testTag("bookmark_toggle_button")
                            ) {
                                Icon(
                                    imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                    contentDescription = stringResource(R.string.cd_bookmark),
                                    tint = if (isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = onReloadOrStop,
                                modifier = Modifier.testTag("reload_stop_button")
                            ) {
                                Icon(
                                    imageVector = if (activeTab.isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                                    contentDescription = stringResource(if (activeTab.isLoading) R.string.cd_stop else R.string.cd_reload),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                if (isWideLayout) {
                    TabsBadgeButton(tabCount = tabs.size, isIncognito = activeTab.isIncognito, onClick = onOpenTabSwitcher)
                    DownloadsBadgeButton(activeCount = activeDownloadCount, onClick = onOpenDownloads)
                    IconButton(onClick = onOpenMenu) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.cd_menu))
                    }
                }
            }

            if (!isBottomToolbar) {
                AnimatedVisibility(visible = isFocused && (suggestions.isNotEmpty() || textValue.isNotBlank())) {
                    OmniboxSuggestionList(
                        query = textValue,
                        searchEngine = searchEngine,
                        suggestions = suggestions,
                        onSelectUrl = { target ->
                            focusManager.clearFocus()
                            onSubmitInput(target)
                        }
                    )
                }
                progressBar()
            }
        }
    }
}

@Composable
private fun OmniboxSuggestionList(
    query: String,
    searchEngine: SearchEngine,
    suggestions: List<OmniboxSuggestion>,
    onSelectUrl: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (query.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelectUrl(query) }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Go / Search ${searchEngine.label}: \"${query.trim()}\"",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        suggestions.forEach { item ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelectUrl(item.url) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (item.source == SuggestionSource.BOOKMARK) {
                        Icons.Rounded.Bookmark
                    } else {
                        Icons.Rounded.History
                    },
                    contentDescription = null,
                    tint = if (item.source == SuggestionSource.BOOKMARK) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.url,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun BrowserBottomBar(
    canGoBack: Boolean,
    canGoForward: Boolean,
    tabCount: Int,
    isIncognito: Boolean,
    activeDownloadCount: Int,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit,
    onOpenTabSwitcher: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenMenu: () -> Unit
) {
    val semantic = LocalBrowserColors.current
    Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = semantic.surfaceOpacity), tonalElevation = 4.dp) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, enabled = canGoBack, modifier = Modifier.testTag("nav_back_button")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                }
                IconButton(onClick = onForward, enabled = canGoForward, modifier = Modifier.testTag("nav_forward_button")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = stringResource(R.string.cd_forward))
                }
                IconButton(onClick = onHome, modifier = Modifier.testTag("nav_home_button")) {
                    Icon(Icons.Rounded.Home, contentDescription = stringResource(R.string.cd_home))
                }
                TabsBadgeButton(tabCount = tabCount, isIncognito = isIncognito, onClick = onOpenTabSwitcher)
                DownloadsBadgeButton(activeCount = activeDownloadCount, onClick = onOpenDownloads)
                IconButton(onClick = onOpenMenu, modifier = Modifier.testTag("nav_menu_button")) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.cd_menu))
                }
            }
        }
    }
}

@Composable
private fun TabsBadgeButton(tabCount: Int, isIncognito: Boolean, onClick: () -> Unit) {
    val semantic = LocalBrowserColors.current
    IconButton(onClick = onClick, modifier = Modifier.testTag("nav_tabs_button")) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .border(
                    width = 2.dp,
                    color = if (isIncognito) semantic.privateAccent else MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(7.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (tabCount > 99) "99" else tabCount.toString(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (isIncognito) semantic.privateAccent else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun DownloadsBadgeButton(activeCount: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.testTag("nav_downloads_button")) {
        if (activeCount > 0) {
            BadgedBox(badge = { Badge { Text(activeCount.toString()) } }) {
                Icon(Icons.Rounded.Download, contentDescription = stringResource(R.string.cd_downloads))
            }
        } else {
            Icon(Icons.Rounded.Download, contentDescription = stringResource(R.string.cd_downloads))
        }
    }
}

@Composable
fun FindInPageBar(
    query: String,
    activeMatch: Int,
    totalMatches: Int,
    onQueryChange: (String) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Rounded.FindInPage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .weight(1f)
                    .testTag("find_in_page_input"),
                decorationBox = { inner ->
                    if (query.isEmpty()) {
                        Text(
                            text = "Find in page...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    inner()
                }
            )
            Text(
                text = if (query.isEmpty()) "" else "$activeMatch/$totalMatches",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            IconButton(onClick = onPrev) {
                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous match")
            }
            IconButton(onClick = onNext) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next match")
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = "Close find")
            }
        }
    }
}

data class BrowserMenuCallbacks(
    val onNewTab: (Boolean) -> Unit,
    val onCloneTab: () -> Unit,
    val onReopenClosedTab: () -> Unit,
    val onToggleMuteTab: () -> Unit,
    val onBackgroundPlayToggle: (Boolean) -> Unit,
    val onViewPageSource: () -> Unit,
    val onViewPageSourceWith: () -> Unit,
    val onPrintPage: () -> Unit,
    val onSavePage: () -> Unit,
    val onOpenSavedPages: () -> Unit,
    val onFindInPage: () -> Unit,
    val onCopyLink: () -> Unit,
    val onCopyAllTabLinks: () -> Unit,
    val onAddToHomescreen: () -> Unit,
    val onOpenBookmarks: () -> Unit,
    val onOpenHistory: () -> Unit,
    val onShareLink: () -> Unit,
    val onShareLinkToBrowser: () -> Unit,
    val onToggleDarkMode: (Boolean) -> Unit,
    val onToggleDesktopMode: (Boolean) -> Unit,
    val onToggleJavaScript: (Boolean) -> Unit,
    val onToggleBookmark: () -> Unit,
    val onAddToShortcuts: () -> Unit,
    val onBookmarkAllTabs: () -> Unit,
    val onReaderMode: () -> Unit,
    val onToggleForceContextMenu: (Boolean) -> Unit,
    val onManageAdblockFilters: () -> Unit,
    val onOpenSiteSettings: () -> Unit,
    val onOpenUserscripts: () -> Unit,
    val onOpenExtensions: () -> Unit,
    val onOpenExtensionPopup: (ExtensionEntity) -> Unit,
    val onOpenThemeStudio: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onOpenAbout: () -> Unit,
    val onOpenPasswordManager: () -> Unit,
    val onOpenCustomDns: () -> Unit,
    val onRememberTabsAndExit: () -> Unit,
    val onExitBrowser: () -> Unit,
    val onToggleBlockAds: (Boolean) -> Unit,
    val onToggleDisableAdblockOnSite: (Boolean) -> Unit,
    val onHideElement: () -> Unit,
    val onToggleCaptureMedia: (Boolean) -> Unit,
    val onViewPageResources: () -> Unit,
    val onTranslatePage: () -> Unit,
    val onOpenInApp: () -> Unit,
    val onScanQrCode: () -> Unit,
    val onImportCookies: () -> Unit,
    val onLoginExternalBrowser: () -> Unit,
    val onOpenGrabber: () -> Unit,
    val onOpenClipboardLinks: () -> Unit,
    val onClearBrowsingData: () -> Unit,
    val onReadWebpageAloud: () -> Unit,
    val onForceVideoFullscreen: () -> Unit,
    val onEnterPip: () -> Unit,
    val onOpenDownloads: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserMenuSheet(
    activeTab: BrowserTab,
    settings: BrowserSettings,
    extensions: List<ExtensionEntity>,
    canReopenClosedTab: Boolean,
    isDarkTheme: Boolean,
    isBookmarked: Boolean,
    isSiteAllowlisted: Boolean,
    callbacks: BrowserMenuCallbacks,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            // Top quick-access grid
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MenuQuickTile(Icons.Rounded.Add, "New Tab", { onDismiss(); callbacks.onNewTab(false) }, Modifier.weight(1f))
                MenuQuickTile(Icons.Rounded.VisibilityOff, "Private", { onDismiss(); callbacks.onNewTab(true) }, Modifier.weight(1f))
                MenuQuickTile(Icons.Rounded.Bookmarks, "Bookmarks", { onDismiss(); callbacks.onOpenBookmarks() }, Modifier.weight(1f))
                MenuQuickTile(Icons.Rounded.Download, "Downloads", { onDismiss(); callbacks.onOpenDownloads() }, Modifier.weight(1f))
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // Media & Playback
            if (!activeTab.isHome) {
                MenuCheckItem(
                    icon = if (activeTab.isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                    title = "Mute site audio",
                    checked = activeTab.isMuted,
                    onCheckedChange = { callbacks.onToggleMuteTab() }
                )
            }
            MenuCheckItem(Icons.Rounded.Headphones, "Background play", settings.backgroundPlayEnabled) {
                callbacks.onBackgroundPlayToggle(it)
            }
            MenuCheckItem(Icons.Rounded.VideoLibrary, "Capture audio/video", settings.captureMediaEnabled) {
                callbacks.onToggleCaptureMedia(it)
            }
            MenuItem(Icons.Rounded.SaveAlt, "Grabber") { onDismiss(); callbacks.onOpenGrabber() }
            if (!activeTab.isHome) {
                MenuItem(Icons.Rounded.RecordVoiceOver, "Read webpage aloud") { onDismiss(); callbacks.onReadWebpageAloud() }
                MenuItem(Icons.Rounded.Fullscreen, "Force video fullscreen") { onDismiss(); callbacks.onForceVideoFullscreen() }
            }
            MenuItem(Icons.Rounded.PictureInPictureAlt, "Enter picture-in-picture") { onDismiss(); callbacks.onEnterPip() }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // Adblock & Privacy
            MenuBadgeCheckItem(
                icon = Icons.Rounded.Block,
                title = "Block Ads",
                badgeCount = activeTab.blockedCount,
                checked = settings.adBlockEnabled,
                onCheckedChange = callbacks.onToggleBlockAds
            )
            if (!activeTab.isHome) {
                MenuCheckItem(
                    icon = Icons.Rounded.Shield,
                    title = "Disable Adblocker on this website",
                    checked = isSiteAllowlisted,
                    onCheckedChange = callbacks.onToggleDisableAdblockOnSite
                )
                MenuItem(Icons.Rounded.HideImage, "Hide element") { onDismiss(); callbacks.onHideElement() }
            }
            MenuItem(Icons.Rounded.Public, "Manage adblock hosts & filters") { onDismiss(); callbacks.onManageAdblockFilters() }
            MenuItem(Icons.Rounded.Tune, "Site settings list") { onDismiss(); callbacks.onOpenSiteSettings() }
            MenuItem(Icons.Rounded.Key, "Password manager") { onDismiss(); callbacks.onOpenPasswordManager() }
            MenuItem(Icons.Rounded.Dns, "Connect custom DNS") { onDismiss(); callbacks.onOpenCustomDns() }
            MenuItem(Icons.Rounded.CleaningServices, "Clear browsing data") { onDismiss(); callbacks.onClearBrowsingData() }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // Page & Display Toggles
            MenuCheckItem(Icons.Rounded.DarkMode, "Dark mode", isDarkTheme) {
                callbacks.onToggleDarkMode(it)
            }
            MenuCheckItem(Icons.Rounded.DesktopWindows, "Request desktop site", activeTab.isDesktopMode) {
                callbacks.onToggleDesktopMode(it)
            }
            MenuCheckItem(Icons.Rounded.Javascript, "Enable JavaScript", settings.javaScriptEnabled) {
                callbacks.onToggleJavaScript(it)
            }
            MenuCheckItem(Icons.Rounded.Menu, "Force context menu (long press)", settings.forceContextMenuEnabled) {
                callbacks.onToggleForceContextMenu(it)
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // Page Tools & Sharing
            if (!activeTab.isHome) {
                MenuItem(Icons.Rounded.FindInPage, "Find in Page") { onDismiss(); callbacks.onFindInPage() }
                MenuItem(Icons.AutoMirrored.Rounded.MenuBook, "Reader Mode") { onDismiss(); callbacks.onReaderMode() }
                MenuItem(Icons.Rounded.Translate, "Translate page") { onDismiss(); callbacks.onTranslatePage() }
                MenuItem(Icons.Rounded.Code, "View page source") { onDismiss(); callbacks.onViewPageSource() }
                MenuItem(Icons.AutoMirrored.Rounded.OpenInNew, "View page source with") { onDismiss(); callbacks.onViewPageSourceWith() }
                MenuItem(Icons.Rounded.Layers, "View Page Resources") { onDismiss(); callbacks.onViewPageResources() }
                MenuItem(Icons.Rounded.Print, "Print page") { onDismiss(); callbacks.onPrintPage() }
                MenuItem(Icons.Rounded.Save, "Save page") { onDismiss(); callbacks.onSavePage() }
                MenuItem(Icons.Rounded.ContentCopy, "Copy link") { onDismiss(); callbacks.onCopyLink() }
                MenuItem(Icons.Rounded.Share, "Share link") { onDismiss(); callbacks.onShareLink() }
                MenuItem(Icons.Rounded.OpenInBrowser, "Share link to browser") { onDismiss(); callbacks.onShareLinkToBrowser() }
                MenuItem(Icons.Rounded.Apps, "Open in App") { onDismiss(); callbacks.onOpenInApp() }
                MenuItem(Icons.Rounded.OpenInBrowser, "Login using external browser") { onDismiss(); callbacks.onLoginExternalBrowser() }
                MenuItem(Icons.Rounded.Cookie, "Import cookies") { onDismiss(); callbacks.onImportCookies() }
                MenuItem(Icons.Rounded.AddToHomeScreen, "Add to Homescreen") { onDismiss(); callbacks.onAddToHomescreen() }
                MenuItem(
                    icon = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkAdd,
                    title = if (isBookmarked) "Remove Bookmark" else "Add Bookmark"
                ) { onDismiss(); callbacks.onToggleBookmark() }
                MenuItem(Icons.Rounded.AddHome, "Add to Shortcuts") { onDismiss(); callbacks.onAddToShortcuts() }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // Tabs, Library & Tools
            MenuItem(Icons.Rounded.FileCopy, "Clone Tab") { onDismiss(); callbacks.onCloneTab() }
            if (canReopenClosedTab) {
                MenuItem(Icons.Rounded.Restore, "Reopen closed tab") {
                    onDismiss(); callbacks.onReopenClosedTab()
                }
            }
            MenuItem(Icons.Rounded.ContentCopy, "Copy all tab links") { onDismiss(); callbacks.onCopyAllTabLinks() }
            MenuItem(Icons.Rounded.Star, "Bookmark all tabs") { onDismiss(); callbacks.onBookmarkAllTabs() }
            MenuItem(Icons.Rounded.ContentPasteGo, "Open tab for all links available in clipboard") {
                onDismiss(); callbacks.onOpenClipboardLinks()
            }
            MenuItem(Icons.Rounded.QrCodeScanner, "Scan QR code") { onDismiss(); callbacks.onScanQrCode() }
            MenuItem(Icons.Rounded.SaveAlt, "Saved pages") { onDismiss(); callbacks.onOpenSavedPages() }
            MenuItem(Icons.Rounded.History, "History") { onDismiss(); callbacks.onOpenHistory() }
            MenuItem(Icons.Rounded.Code, "Userscripts") { onDismiss(); callbacks.onOpenUserscripts() }
            val enabledExtCount = extensions.count { it.enabled }
            MenuItem(
                icon = Icons.Rounded.Extension,
                title = if (enabledExtCount > 0) "Extensions ($enabledExtCount active)" else "Extensions (Chrome Web Store)"
            ) { onDismiss(); callbacks.onOpenExtensions() }
            extensions.filter { it.enabled && (!it.popupPath.isNullOrBlank() || !it.optionsPath.isNullOrBlank()) }
                .forEach { ext ->
                    MenuItem(
                        icon = Icons.Rounded.Tune,
                        title = "Open ${ext.name}"
                    ) {
                        onDismiss()
                        callbacks.onOpenExtensionPopup(ext)
                    }
                }
            MenuItem(Icons.Rounded.Palette, "Theme Studio (Wallpaper, Fonts & Animations)") {
                onDismiss(); callbacks.onOpenThemeStudio()
            }
            MenuItem(Icons.Rounded.Settings, stringResource(R.string.settings_title)) { onDismiss(); callbacks.onOpenSettings() }
            MenuItem(Icons.Rounded.Info, "About") { onDismiss(); callbacks.onOpenAbout() }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            MenuItem(Icons.AutoMirrored.Rounded.ExitToApp, "Remember tabs & Exit Browser") {
                onDismiss(); callbacks.onRememberTabsAndExit()
            }
            MenuItem(Icons.AutoMirrored.Rounded.ExitToApp, "Exit Browser") {
                onDismiss(); callbacks.onExitBrowser()
            }
        }
    }
}

@Composable
private fun MenuQuickTile(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = label, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Text(text = label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
private fun MenuItem(icon: ImageVector, title: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun MenuCheckItem(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun MenuBadgeCheckItem(
    icon: ImageVector,
    title: String,
    badgeCount: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        BadgedBox(
            badge = {
                if (badgeCount > 0) {
                    Badge { Text(badgeCount.toString()) }
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(text = title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
    }
}
