package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddHome
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.AutoAwesome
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
import androidx.compose.material.icons.rounded.GraphicEq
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
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.browser.BrowserTab
import com.example.browser.OmniboxSuggestion
import com.example.browser.SuggestionSource
import com.example.browser.computeOmniboxSuggestions
import com.example.data.local.BookmarkEntity
import com.example.data.local.ExtensionEntity
import com.example.data.local.HistoryEntity
import com.example.data.prefs.BrowserIconEffect
import com.example.extensions.decodeSafeExtensionBitmap
import com.example.data.prefs.BrowserSettings
import com.example.data.prefs.SearchEngine
import com.example.ui.theme.LocalBrowserColors
import com.example.ui.theme.threeDBarBevel
import com.example.ui.theme.threeDSphere
import com.example.ui.theme.threeDSurface

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BrowserTopBar(
    activeTab: BrowserTab,
    tabs: List<BrowserTab>,
    searchEngine: SearchEngine,
    isWideLayout: Boolean,
    isBottomToolbar: Boolean,
    singleLineToolbar: Boolean,
    showNavBack: Boolean,
    showNavForward: Boolean,
    showNavDownload: Boolean,
    adBlockEnabled: Boolean,
    isSiteAllowlisted: Boolean,
    isBookmarked: Boolean,
    activeDownloadCount: Int,
    extensions: List<ExtensionEntity> = emptyList(),
    focusTrigger: Int,
    isOmniboxFocused: Boolean,
    omniboxText: String,
    iconEffect: BrowserIconEffect = BrowserIconEffect.NORMAL,
    onOmniboxFocusChanged: (Boolean) -> Unit,
    onOmniboxTextChanged: (String) -> Unit,
    onSubmitInput: (String) -> Unit,
    onShieldClick: () -> Unit,
    onToggleBookmark: () -> Unit,
    onReloadOrStop: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onExtensionActionClick: () -> Unit = {},
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onMoveTab: (tabId: String, targetIndex: Int) -> Unit = { _, _ -> },
    onNewTab: () -> Unit,
    onOpenTabSwitcher: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onOpenThemeStudio: () -> Unit,
    onOpenMenu: () -> Unit
) {
    val semantic = LocalBrowserColors.current
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    val isFocused = isOmniboxFocused
    val textValue = omniboxText

    LaunchedEffect(focusTrigger) {
        if (focusTrigger > 0) {
            onOmniboxTextChanged(if (activeTab.isHome) "" else activeTab.url)
            focusRequester.requestFocus()
        }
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
        tonalElevation = 2.dp,
        modifier = Modifier.threeDBarBevel(
            isDark = semantic.isDark,
            highlightTop = !isBottomToolbar
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (isBottomToolbar) Modifier.navigationBarsPadding() else Modifier.statusBarsPadding())
        ) {
            if (isBottomToolbar) {
                progressBar()
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy((-14).dp)
            ) {
                // Scrollable Top Tab Strip: always keeps "X" close button visible and supports drag-to-reorder
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 6.dp, end = 2.dp)
                ) {
                    val addButtonWidth = 48.dp
                    val rawTabsBudget = (maxWidth - addButtonWidth).coerceAtLeast(120.dp)
                    val gapDp = 4.dp
                    val tabWidth = when {
                        tabs.size <= 1 -> minOf(164.dp, rawTabsBudget)
                        tabs.size == 2 -> ((rawTabsBudget - gapDp) / 2).coerceIn(104.dp, 156.dp)
                        else -> 114.dp
                    }
                    val density = LocalDensity.current
                    val tabSlotPx = with(density) { (tabWidth + gapDp).toPx() }.coerceAtLeast(1f)
                    val tabStripState = rememberLazyListState()
                    val latestTabs by rememberUpdatedState(tabs)
                    val latestOnMoveTab by rememberUpdatedState(onMoveTab)
                    var draggingTabId by remember { mutableStateOf<String?>(null) }
                    var dragOffsetX by remember { mutableFloatStateOf(0f) }

                    LaunchedEffect(activeTab.id, tabs.size) {
                        if (draggingTabId != null) return@LaunchedEffect
                        val idx = tabs.indexOfFirst { it.id == activeTab.id }
                        if (idx >= 0) {
                            val isVisible = tabStripState.layoutInfo.visibleItemsInfo.any { it.index == idx }
                            if (!isVisible) {
                                tabStripState.animateScrollToItem(idx)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LazyRow(
                            state = tabStripState,
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(gapDp),
                            contentPadding = PaddingValues(end = 4.dp)
                        ) {
                            itemsIndexed(tabs, key = { _, t -> t.id }) { _, tab ->
                                val selected = tab.id == activeTab.id
                                val isDraggingThis = draggingTabId == tab.id

                                Box(
                                    modifier = Modifier
                                        .width(tabWidth)
                                        .heightIn(min = 48.dp)
                                        .zIndex(if (isDraggingThis) 2f else 0f)
                                        .graphicsLayer {
                                            translationX = if (isDraggingThis) dragOffsetX else 0f
                                            scaleX = if (isDraggingThis) 1.04f else 1f
                                            scaleY = if (isDraggingThis) 1.04f else 1f
                                        }
                                        .pointerInput(tab.id) {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = {
                                                    draggingTabId = tab.id
                                                    dragOffsetX = 0f
                                                },
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    dragOffsetX += dragAmount.x
                                                    val list = latestTabs
                                                    val curIdx = list.indexOfFirst { it.id == tab.id }
                                                    if (curIdx != -1) {
                                                        val threshold = tabSlotPx * 0.55f
                                                        if (dragOffsetX > threshold && curIdx < list.lastIndex) {
                                                            latestOnMoveTab(tab.id, curIdx + 1)
                                                            dragOffsetX -= tabSlotPx
                                                        } else if (dragOffsetX < -threshold && curIdx > 0) {
                                                            latestOnMoveTab(tab.id, curIdx - 1)
                                                            dragOffsetX += tabSlotPx
                                                        }
                                                    }
                                                },
                                                onDragEnd = {
                                                    draggingTabId = null
                                                    dragOffsetX = 0f
                                                },
                                                onDragCancel = {
                                                    draggingTabId = null
                                                    dragOffsetX = 0f
                                                }
                                            )
                                        }
                                        .clip(RoundedCornerShape(9.dp))
                                        .clickable { onSelectTab(tab.id) }
                                        .testTag("top_strip_tab_${tab.id}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(9.dp),
                                        color = Color.Transparent,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(30.dp)
                                            .then(
                                                if (selected || isDraggingThis) {
                                                    Modifier.threeDSurface(
                                                        cornerRadius = 9.dp,
                                                        baseColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.94f),
                                                        isPressedOrSelected = true,
                                                        extrudeDp = if (isDraggingThis) 3.5.dp else 2.dp,
                                                        shadowDp = if (isDraggingThis) 6.dp else 3.dp
                                                    )
                                                } else {
                                                    Modifier.background(
                                                        MaterialTheme.colorScheme.surface.copy(alpha = 0.34f),
                                                        RoundedCornerShape(9.dp)
                                                    )
                                                }
                                            )
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(start = 6.dp, end = 26.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            when {
                                                tab.isIncognito -> Icon(
                                                    imageVector = Icons.Rounded.VisibilityOff,
                                                    contentDescription = null,
                                                    tint = semantic.privateAccent,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                tab.isHome -> Icon(
                                                    imageVector = Icons.Rounded.Home,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                else -> Icon(
                                                    imageVector = Icons.Rounded.Public,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                            Text(
                                                text = if (tab.isHome) "Start Page" else tab.title.ifBlank { tab.displayHost },
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.CenterEnd)
                                            .minimumInteractiveComponentSize()
                                            .clickable { onCloseTab(tab.id) }
                                            .padding(horizontal = 6.dp, vertical = 6.dp)
                                            .testTag("close_top_tab_${tab.id}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (selected) {
                                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                                                    } else {
                                                        Color.Transparent
                                                    }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = stringResource(R.string.cd_close_tab),
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        IconButton(
                            onClick = onNewTab,
                            modifier = Modifier.testTag("top_strip_new_tab")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.new_tab),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                val useInlineNav = isWideLayout || singleLineToolbar
                val hideOuterButtonsForTyping = !isWideLayout && isFocused

                // Compact Address / Search Pill Bar Row (with inline Back, Forward, Extension, Downloads)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(
                            start = if (isWideLayout) 10.dp else 2.dp,
                            end = if (isWideLayout) 6.dp else 2.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isWideLayout) 2.dp else 0.dp)
                ) {
                    if (useInlineNav && !hideOuterButtonsForTyping) {
                        if (showNavBack) {
                            IconButton(
                                onClick = onBack,
                                enabled = activeTab.canGoBack,
                                modifier = Modifier.testTag("nav_back_button")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = stringResource(R.string.cd_back),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        if (showNavForward) {
                            IconButton(
                                onClick = onForward,
                                enabled = activeTab.canGoForward,
                                modifier = Modifier.testTag("nav_forward_button")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = stringResource(R.string.cd_forward),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    val shieldActive = adBlockEnabled && !isSiteAllowlisted
                    val showFullPillControls = isWideLayout || isFocused || !useInlineNav
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .padding(horizontal = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color.Transparent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(34.dp)
                                .threeDSurface(
                                    cornerRadius = 18.dp,
                                    baseColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.86f),
                                    isPressedOrSelected = isFocused,
                                    extrudeDp = 2.5.dp,
                                    shadowDp = 4.dp
                                )
                        ) {}

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = if (showFullPillControls) 4.dp else 8.dp,
                                    end = if (showFullPillControls) 2.dp else 8.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            // Leading Search Engine / Privacy Shield badge
                            if (showFullPillControls) {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(28.dp)
                                        .clickable(onClick = onShieldClick)
                                        .testTag("shield_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    BrowserIconEffectWrapper(
                                        effect = iconEffect,
                                        seed = 11,
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(CircleShape)
                                                .background(
                                                    when {
                                                        activeTab.isIncognito -> semantic.privateAccent.copy(alpha = 0.22f)
                                                        !activeTab.isHome && shieldActive -> semantic.shieldGreen.copy(alpha = 0.16f)
                                                        else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                                    }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (activeTab.isHome && !activeTab.isIncognito) {
                                                Text(
                                                    text = searchEngine.label.take(1).uppercase(),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = when {
                                                        activeTab.isIncognito -> Icons.Rounded.VisibilityOff
                                                        activeTab.isSecure && !isFocused -> Icons.Rounded.Shield
                                                        else -> Icons.Rounded.Shield
                                                    },
                                                    contentDescription = stringResource(R.string.cd_shield),
                                                    tint = when {
                                                        activeTab.isIncognito -> semantic.privateAccent
                                                        shieldActive -> semantic.shieldGreen
                                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                // Compact status badge inside single-line pill so URL keeps maximum width
                                BrowserIconEffectWrapper(
                                    effect = iconEffect,
                                    seed = 11,
                                    modifier = Modifier.size(20.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(
                                                when {
                                                    activeTab.isIncognito -> semantic.privateAccent.copy(alpha = 0.22f)
                                                    !activeTab.isHome && shieldActive -> semantic.shieldGreen.copy(alpha = 0.16f)
                                                    else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                                }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (activeTab.isHome && !activeTab.isIncognito) {
                                            Text(
                                                text = searchEngine.label.take(1).uppercase(),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        } else {
                                            Icon(
                                                imageVector = if (activeTab.isIncognito) Icons.Rounded.VisibilityOff else Icons.Rounded.Shield,
                                                contentDescription = null,
                                                tint = when {
                                                    activeTab.isIncognito -> semantic.privateAccent
                                                    shieldActive -> semantic.shieldGreen
                                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.size(11.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (textValue.isEmpty() && (isFocused || activeTab.isHome)) {
                                    Text(
                                        text = stringResource(R.string.omnibox_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = if (isFocused) textValue else if (activeTab.isHome) "" else activeTab.displayHost,
                                    onValueChange = onOmniboxTextChanged,
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall.copy(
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
                                                onOmniboxTextChanged(if (activeTab.isHome) "" else activeTab.url)
                                            }
                                            onOmniboxFocusChanged(state.isFocused)
                                        }
                                        .testTag("omnibox_input")
                                )
                            }

                            if (isFocused && textValue.isNotEmpty()) {
                                IconButton(
                                    onClick = { onOmniboxTextChanged("") },
                                    modifier = Modifier.testTag("omnibox_clear_button")
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_clear_url), modifier = Modifier.size(17.dp))
                                }
                            } else if (showFullPillControls && activeTab.isHome) {
                                IconButton(
                                    onClick = onOpenQrScanner,
                                    modifier = Modifier.testTag("omnibox_qr_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.QrCodeScanner,
                                        contentDescription = "Scan QR code",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            } else if (showFullPillControls) {
                                IconButton(
                                    onClick = onToggleBookmark,
                                    modifier = Modifier.testTag("bookmark_toggle_button")
                                ) {
                                    Icon(
                                        imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                        contentDescription = stringResource(R.string.cd_bookmark),
                                        tint = if (isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                                IconButton(
                                    onClick = onReloadOrStop,
                                    modifier = Modifier.testTag("reload_stop_button")
                                ) {
                                    Icon(
                                        imageVector = if (activeTab.isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                                        contentDescription = stringResource(if (activeTab.isLoading) R.string.cd_stop else R.string.cd_reload),
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (hideOuterButtonsForTyping) {
                        IconButton(
                            onClick = { focusManager.clearFocus() },
                            modifier = Modifier.testTag("omnibox_dismiss_focus_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Done editing address"
                            )
                        }
                    } else {
                        if (extensions.isNotEmpty()) {
                            AddressBarExtensionButton(
                                extensions = extensions,
                                onClick = onExtensionActionClick
                            )
                        }
                        if (useInlineNav && showNavDownload) {
                            DownloadsBadgeButton(
                                activeCount = activeDownloadCount,
                                onClick = onOpenDownloads
                            )
                        }
                        TabsBadgeButton(
                            tabCount = tabs.size,
                            isIncognito = activeTab.isIncognito,
                            onClick = onOpenTabSwitcher
                        )
                        if (!useInlineNav) {
                            IconButton(
                                onClick = onOpenThemeStudio,
                                modifier = Modifier.testTag("top_theme_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Palette,
                                    contentDescription = "Customize theme",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        IconButton(onClick = onOpenMenu, modifier = Modifier.testTag("top_menu_button")) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.cd_menu))
                        }
                    }
                }
            }

            val useInlineNav = isWideLayout || singleLineToolbar
            if (!useInlineNav && (showNavBack || showNavForward || showNavDownload)) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showNavBack) {
                        IconButton(
                            onClick = onBack,
                            enabled = activeTab.canGoBack,
                            modifier = Modifier.testTag("nav_back_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back)
                            )
                        }
                    }
                    if (showNavForward) {
                        IconButton(
                            onClick = onForward,
                            enabled = activeTab.canGoForward,
                            modifier = Modifier.testTag("nav_forward_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = stringResource(R.string.cd_forward)
                            )
                        }
                    }
                    if (showNavDownload) {
                        DownloadsBadgeButton(
                            activeCount = activeDownloadCount,
                            onClick = onOpenDownloads
                        )
                    }
                }
            }

            if (!isBottomToolbar) {
                progressBar()
            }
        }
    }
}

@Composable
fun OmniboxSuggestionOverlay(
    visible: Boolean,
    query: String,
    searchEngine: SearchEngine,
    bookmarks: List<BookmarkEntity>,
    history: List<HistoryEntity>,
    isBottomToolbar: Boolean,
    isWideLayout: Boolean,
    onSelectUrl: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val suggestions: List<OmniboxSuggestion> = remember(visible, query, bookmarks, history) {
        if (!visible) emptyList()
        else computeOmniboxSuggestions(query, bookmarks, history, limit = 5)
    }
    val showCard = visible && (suggestions.isNotEmpty() || query.isNotBlank())

    AnimatedVisibility(
        visible = showCard,
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(120)),
        modifier = modifier
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.22f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.Transparent,
                modifier = Modifier
                    .align(if (isBottomToolbar) Alignment.BottomCenter else Alignment.TopCenter)
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .padding(horizontal = if (isWideLayout) 16.dp else 8.dp, vertical = 6.dp)
                    .threeDSurface(
                        cornerRadius = 16.dp,
                        baseColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        extrudeDp = 4.dp,
                        shadowDp = 10.dp
                    )
                    .testTag("omnibox_suggestions_overlay")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (query.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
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
                                .defaultMinSize(minHeight = 48.dp)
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
    onOpenTabSwitcher: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenMenu: () -> Unit
) {
    val semantic = LocalBrowserColors.current
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = semantic.surfaceOpacity),
        tonalElevation = 4.dp,
        modifier = Modifier.threeDBarBevel(isDark = semantic.isDark, highlightTop = false)
    ) {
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
private fun AddressBarExtensionButton(
    extensions: List<ExtensionEntity>,
    onClick: () -> Unit
) {
    if (extensions.isEmpty()) return
    val singleExt = extensions.singleOrNull()
    val singleBitmap = remember(singleExt?.iconPath) {
        singleExt?.iconPath?.let { decodeSafeExtensionBitmap(it, targetPx = 64) }
    }
    val anyEnabled = extensions.any { it.enabled }

    IconButton(
        onClick = onClick,
        modifier = Modifier.testTag("top_extension_button")
    ) {
        if (singleExt != null) {
            if (singleBitmap != null) {
                Image(
                    bitmap = singleBitmap,
                    contentDescription = singleExt.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(20.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .alpha(if (singleExt.enabled) 1f else 0.45f)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Extension,
                    contentDescription = singleExt.name,
                    tint = if (singleExt.enabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                    },
                    modifier = Modifier.size(20.dp)
                )
            }
        } else {
            BadgedBox(
                badge = {
                    val activeCount = extensions.count { it.enabled }
                    if (activeCount > 0) {
                        Badge { Text(activeCount.toString()) }
                    }
                }
            ) {
                Icon(
                    imageVector = Icons.Rounded.Extension,
                    contentDescription = "Extensions (${extensions.size})",
                    tint = if (anyEnabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(20.dp)
                )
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
    val onOpenDownloads: () -> Unit,
    val onToggleBottomToolbar: (Boolean) -> Unit,
    val onToggleSingleLineToolbar: (Boolean) -> Unit,
    val onOpenDocumentReader: () -> Unit,
    val onOpenHtmlPreview: () -> Unit = {},
    val onOpenIconEffects: () -> Unit = {},
    val onOpenEqualizerStudio: () -> Unit = {}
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
                    icon = if (activeTab.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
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
            MenuItem(Icons.Rounded.GraphicEq, "Equalizer & 3D Sound (${settings.audioEffectConfig.bandCount.title})") {
                onDismiss(); callbacks.onOpenEqualizerStudio()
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
            MenuCheckItem(Icons.Rounded.DesktopWindows, "Desktop mode (off = Mobile)", activeTab.isDesktopMode) {
                callbacks.onToggleDesktopMode(it)
            }
            MenuCheckItem(Icons.Rounded.Javascript, "Enable JavaScript", settings.javaScriptEnabled) {
                callbacks.onToggleJavaScript(it)
            }
            MenuCheckItem(Icons.Rounded.Menu, "Force context menu (long press)", settings.forceContextMenuEnabled) {
                callbacks.onToggleForceContextMenu(it)
            }
            MenuCheckItem(Icons.Rounded.SwapVert, "Bottom address & navigation bar", settings.bottomAddressBar) {
                callbacks.onToggleBottomToolbar(it)
            }
            MenuCheckItem(Icons.Rounded.Tune, "Single-line address & nav bar", settings.singleLineToolbar) {
                callbacks.onToggleSingleLineToolbar(it)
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
                MenuItem(Icons.Rounded.InstallMobile, "Add to Homescreen") { onDismiss(); callbacks.onAddToHomescreen() }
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
            MenuItem(Icons.AutoMirrored.Rounded.MenuBook, "Document Reader (PDF, Word, Excel, PPT)") {
                onDismiss(); callbacks.onOpenDocumentReader()
            }
            MenuItem(Icons.Rounded.Visibility, "HTML Preview (Live Editor & Viewer)") {
                onDismiss(); callbacks.onOpenHtmlPreview()
            }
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
            MenuItem(Icons.Rounded.AutoAwesome, "App icon & animation (${settings.iconEffect.label})") {
                onDismiss(); callbacks.onOpenIconEffects()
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
                .size(44.dp)
                .threeDSphere(
                    baseColor = MaterialTheme.colorScheme.primaryContainer,
                    isDark = LocalBrowserColors.current.isDark,
                    shadowOffsetFactor = 0.14f
                )
                .clip(CircleShape),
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtensionQuickPickerSheet(
    extensions: List<ExtensionEntity>,
    onToggleExtension: (id: String, enabled: Boolean) -> Unit,
    onOpenPopup: (ext: ExtensionEntity, openOptions: Boolean) -> Unit,
    onManageExtensions: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Extension,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Extensions (${extensions.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                TextButton(
                    onClick = {
                        onDismiss()
                        onManageExtensions()
                    },
                    modifier = Modifier.testTag("extension_picker_manage_button")
                ) {
                    Text("Manage")
                }
            }

            HorizontalDivider()

            extensions.forEach { ext ->
                val bitmap = remember(ext.iconPath) {
                    decodeSafeExtensionBitmap(ext.iconPath, targetPx = 72)
                }
                val hasPopup = !ext.popupPath.isNullOrBlank()
                val hasOptions = !ext.optionsPath.isNullOrBlank()
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(
                        1.dp,
                        if (ext.enabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                        else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            if (ext.enabled && (hasPopup || hasOptions)) {
                                onDismiss()
                                onOpenPopup(ext, !hasPopup && hasOptions)
                            } else {
                                onToggleExtension(ext.id, !ext.enabled)
                            }
                        }
                        .testTag("extension_picker_item_${ext.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            if (bitmap != null) {
                                Image(
                                    bitmap = bitmap,
                                    contentDescription = ext.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .alpha(if (ext.enabled) 1f else 0.45f)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Extension,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ext.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append("v${ext.version}")
                                    append(if (ext.enabled) " · Active" else " · Paused")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (ext.enabled) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }

                        if (ext.enabled && hasPopup) {
                            IconButton(
                                onClick = {
                                    onDismiss()
                                    onOpenPopup(ext, false)
                                },
                                modifier = Modifier.testTag("extension_picker_popup_${ext.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = "Open ${ext.name} popup"
                                )
                            }
                        }
                        if (ext.enabled && hasOptions) {
                            IconButton(
                                onClick = {
                                    onDismiss()
                                    onOpenPopup(ext, true)
                                },
                                modifier = Modifier.testTag("extension_picker_options_${ext.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = "Open ${ext.name} options"
                                )
                            }
                        }

                        Switch(
                            checked = ext.enabled,
                            onCheckedChange = { onToggleExtension(ext.id, it) }
                        )
                    }
                }
            }
        }
    }
}

