package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Javascript
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.browser.BijoyUnicodeConverter
import com.example.browser.DocumentSearchHelper
import com.example.browser.HtmlConsoleEntry
import com.example.browser.HtmlConsoleLevel
import com.example.browser.HtmlPreviewState
import com.example.browser.HtmlPreviewUtils
import com.example.browser.HtmlPreviewViewMode
import com.example.browser.isWebViewAlive
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.delay

private val QUICK_SNIPPETS = listOf(
    "<div>" to "\n<div class=\"box\">\n  \n</div>",
    "<h1>" to "\n<h1>Heading</h1>",
    "<p>" to "\n<p>Paragraph text</p>",
    "<button>" to "\n<button onclick=\"alert('Hello!')\">Click Me</button>",
    "<style>" to "\n<style>\n  body { font-family: sans-serif; }\n</style>",
    "<script>" to "\n<script>\n  console.log('Ready');\n</script>",
    "<table>" to "\n<table border=\"1\" cellpadding=\"6\">\n  <tr><th>Col 1</th><th>Col 2</th></tr>\n  <tr><td>A</td><td>B</td></tr>\n</table>"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HtmlPreviewScreen(
    state: HtmlPreviewState,
    onCodeChanged: (String) -> Unit,
    onOpenHtmlUri: (Uri) -> Unit,
    onOpenInBrowserTab: (String) -> Unit,
    onMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    var viewMode by remember { mutableStateOf(HtmlPreviewViewMode.SPLIT) }
    var desktopViewport by remember { mutableStateOf(false) }
    var jsEnabled by remember { mutableStateOf(true) }
    var showConsole by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var previewTitle by remember { mutableStateOf("") }
    val consoleLogs = remember { mutableStateListOf<HtmlConsoleEntry>() }
    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var findCounts by remember { mutableStateOf(0 to 0) }
    var activeWebView by remember { mutableStateOf<WebView?>(null) }

    BackHandler(enabled = searchVisible) {
        searchVisible = false
        searchQuery = ""
        activeWebView?.clearMatches()
        findCounts = 0 to 0
    }

    var debouncedHtml by remember { mutableStateOf(state.html) }
    LaunchedEffect(state.html) {
        if (state.html != debouncedHtml) {
            delay(220L)
            debouncedHtml = state.html
        }
    }

    LaunchedEffect(activeWebView, searchVisible, searchQuery, debouncedHtml, viewMode) {
        val wv = activeWebView ?: return@LaunchedEffect
        val q = searchQuery.trim()
        if (searchVisible && q.isNotEmpty() && viewMode != HtmlPreviewViewMode.CODE) {
            wv.findAllAsync(q)
        } else {
            wv.clearMatches()
            findCounts = 0 to 0
        }
    }

    val openHtmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onOpenHtmlUri(uri)
        }
    }

    val saveHtmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(state.html.toByteArray(Charsets.UTF_8))
                } ?: error("Cannot write file")
            }.onSuccess {
                onMessage("Saved HTML file")
            }.onFailure { err ->
                onMessage("Save failed: ${err.localizedMessage ?: "Error"}")
            }
        }
    }

    val lineCount = remember(state.html) {
        if (state.html.isEmpty()) 0 else state.html.count { it == '\n' } + 1
    }
    val errorCount = consoleLogs.count { it.level == HtmlConsoleLevel.ERROR }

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
                        modifier = Modifier.testTag("html_preview_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = previewTitle.takeIf { it.isNotBlank() } ?: state.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "$lineCount lines • ${state.html.length} chars",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { openHtmlLauncher.launch(HtmlPreviewUtils.HTML_PICKER_MIMES) },
                        modifier = Modifier.testTag("html_preview_open_file_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = "Open HTML file"
                        )
                    }
                    IconButton(
                        onClick = {
                            val suggested = state.title
                                .substringBeforeLast('.')
                                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                                .ifBlank { "preview" } + ".html"
                            saveHtmlLauncher.launch(suggested)
                        },
                        modifier = Modifier.testTag("html_preview_save_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SaveAlt,
                            contentDescription = "Save HTML file"
                        )
                    }
                    IconButton(
                        onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("HTML", state.html))
                            onMessage("Copied HTML (${state.html.length} chars)")
                        },
                        modifier = Modifier.testTag("html_preview_copy_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Copy HTML"
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { showMoreMenu = true },
                            modifier = Modifier.testTag("html_preview_more_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "More HTML tools"
                            )
                        }
                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false }
                        ) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.ContentPaste, contentDescription = null) },
                                text = { Text("Paste HTML from clipboard") },
                                onClick = {
                                    showMoreMenu = false
                                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val clipText = cb.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                    if (clipText.isBlank()) {
                                        onMessage("Clipboard is empty")
                                    } else {
                                        onCodeChanged(clipText)
                                        debouncedHtml = clipText
                                        onMessage("Pasted ${clipText.length} chars")
                                    }
                                }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null) },
                                text = { Text("Reset starter template") },
                                onClick = {
                                    showMoreMenu = false
                                    onCodeChanged(HtmlPreviewUtils.DEFAULT_TEMPLATE)
                                    debouncedHtml = HtmlPreviewUtils.DEFAULT_TEMPLATE
                                    consoleLogs.clear()
                                    reloadTick++
                                }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.ClearAll, contentDescription = null) },
                                text = { Text("Clear editor") },
                                onClick = {
                                    showMoreMenu = false
                                    onCodeChanged("")
                                    debouncedHtml = ""
                                    consoleLogs.clear()
                                }
                            )
                            val extUrl = state.baseUrl?.takeIf {
                                it.startsWith("http://", true) || it.startsWith("https://", true)
                            }
                            if (extUrl != null) {
                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null)
                                    },
                                    text = { Text("Open source URL in tab") },
                                    onClick = {
                                        showMoreMenu = false
                                        onOpenInBrowserTab(extUrl)
                                    }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Mode Switcher & Preview Toolbar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("html_preview_mode_selector")
                    ) {
                        HtmlPreviewViewMode.entries.forEachIndexed { index, mode ->
                            SegmentedButton(
                                selected = viewMode == mode,
                                onClick = { viewMode = mode },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = HtmlPreviewViewMode.entries.size
                                ),
                                icon = {
                                    SegmentedButtonDefaults.Icon(active = viewMode == mode) {
                                        Icon(
                                            imageVector = when (mode) {
                                                HtmlPreviewViewMode.SPLIT -> Icons.Rounded.VerticalSplit
                                                HtmlPreviewViewMode.PREVIEW -> Icons.Rounded.Visibility
                                                HtmlPreviewViewMode.CODE -> Icons.Rounded.Code
                                            },
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            ) {
                                Text(mode.label, maxLines = 1)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = desktopViewport,
                            onClick = { desktopViewport = !desktopViewport },
                            modifier = Modifier.testTag("html_preview_viewport_chip"),
                            label = { Text(if (desktopViewport) "Desktop" else "Mobile") },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (desktopViewport) Icons.Rounded.DesktopWindows else Icons.Rounded.PhoneAndroid,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                        FilterChip(
                            selected = jsEnabled,
                            onClick = { jsEnabled = !jsEnabled },
                            modifier = Modifier.testTag("html_preview_js_chip"),
                            label = { Text(if (jsEnabled) "JS On" else "JS Off") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Javascript,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        )
                        FilterChip(
                            selected = showConsole,
                            onClick = { showConsole = !showConsole },
                            modifier = Modifier.testTag("html_preview_console_chip"),
                            label = {
                                val badge = if (consoleLogs.isEmpty()) "" else " (${consoleLogs.size})"
                                Text(
                                    text = "Console$badge",
                                    color = if (errorCount > 0 && !showConsole) MaterialTheme.colorScheme.error else Color.Unspecified
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Terminal,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                        FilterChip(
                            selected = searchVisible,
                            onClick = {
                                if (searchVisible) {
                                    searchVisible = false
                                    searchQuery = ""
                                    activeWebView?.clearMatches()
                                    findCounts = 0 to 0
                                } else {
                                    searchVisible = true
                                }
                            },
                            modifier = Modifier.testTag("html_preview_search_button"),
                            label = { Text("Search") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                        FilterChip(
                            selected = false,
                            onClick = {
                                debouncedHtml = state.html
                                reloadTick++
                            },
                            modifier = Modifier.testTag("html_preview_reload_chip"),
                            label = { Text("Refresh") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            val codeMatches = remember(state.html, searchQuery) {
                DocumentSearchHelper.countOccurrences(state.html, searchQuery.trim())
            }
            val searchFocusRequester = remember { FocusRequester() }
            LaunchedEffect(searchVisible) {
                if (searchVisible) {
                    runCatching { searchFocusRequester.requestFocus() }
                }
            }

            AnimatedVisibility(
                visible = searchVisible,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                placeholder = { Text("Search in HTML preview...") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                trailingIcon = if (searchQuery.isNotEmpty()) {
                                    {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Clear search",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                } else null,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        if (viewMode != HtmlPreviewViewMode.CODE && findCounts.second > 0) {
                                            activeWebView?.findNext(true)
                                        }
                                    }
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(searchFocusRequester)
                                    .testTag("html_preview_search_input")
                            )
                            if (viewMode != HtmlPreviewViewMode.CODE) {
                                IconButton(
                                    onClick = { activeWebView?.findNext(false) },
                                    enabled = findCounts.second > 0
                                ) {
                                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous match")
                                }
                                IconButton(
                                    onClick = { activeWebView?.findNext(true) },
                                    enabled = findCounts.second > 0
                                ) {
                                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next match")
                                }
                            }
                            IconButton(
                                onClick = {
                                    searchVisible = false
                                    searchQuery = ""
                                    activeWebView?.clearMatches()
                                    findCounts = 0 to 0
                                }
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Close search")
                            }
                        }
                        if (searchQuery.isNotBlank()) {
                            val status = if (viewMode == HtmlPreviewViewMode.CODE) {
                                "$codeMatches matches in source"
                            } else if (findCounts.second > 0) {
                                "Preview match ${findCounts.first + 1} / ${findCounts.second} • $codeMatches in source"
                            } else {
                                "0 matches in preview • $codeMatches in source"
                            }
                            Text(
                                text = status,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp)
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }

            // Main Split / Preview / Code Canvas
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val isWide = maxWidth >= 700.dp

                when (viewMode) {
                    HtmlPreviewViewMode.PREVIEW -> {
                        HtmlWebViewPane(
                            html = debouncedHtml,
                            baseUrl = state.baseUrl,
                            desktopViewport = desktopViewport,
                            jsEnabled = jsEnabled,
                            reloadTick = reloadTick,
                            onTitleChanged = { previewTitle = it },
                            onConsoleEntry = { entry ->
                                if (consoleLogs.size >= 80) consoleLogs.removeAt(0)
                                consoleLogs.add(entry)
                            },
                            onReloadStarted = { consoleLogs.clear() },
                            onOpenExternalLink = onOpenInBrowserTab,
                            onFindMatchesUpdated = { active, total -> findCounts = active to total },
                            onWebViewAvailable = { activeWebView = it },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    HtmlPreviewViewMode.CODE -> {
                        HtmlCodeEditorPane(
                            code = state.html,
                            onCodeChanged = onCodeChanged,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    HtmlPreviewViewMode.SPLIT -> {
                        if (isWide) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                HtmlCodeEditorPane(
                                    code = state.html,
                                    onCodeChanged = onCodeChanged,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                HtmlWebViewPane(
                                    html = debouncedHtml,
                                    baseUrl = state.baseUrl,
                                    desktopViewport = desktopViewport,
                                    jsEnabled = jsEnabled,
                                    reloadTick = reloadTick,
                                    onTitleChanged = { previewTitle = it },
                                    onConsoleEntry = { entry ->
                                        if (consoleLogs.size >= 80) consoleLogs.removeAt(0)
                                        consoleLogs.add(entry)
                                    },
                                    onReloadStarted = { consoleLogs.clear() },
                                    onOpenExternalLink = onOpenInBrowserTab,
                                    onFindMatchesUpdated = { active, total -> findCounts = active to total },
                                    onWebViewAvailable = { activeWebView = it },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxSize()) {
                                HtmlWebViewPane(
                                    html = debouncedHtml,
                                    baseUrl = state.baseUrl,
                                    desktopViewport = desktopViewport,
                                    jsEnabled = jsEnabled,
                                    reloadTick = reloadTick,
                                    onTitleChanged = { previewTitle = it },
                                    onConsoleEntry = { entry ->
                                        if (consoleLogs.size >= 80) consoleLogs.removeAt(0)
                                        consoleLogs.add(entry)
                                    },
                                    onReloadStarted = { consoleLogs.clear() },
                                    onOpenExternalLink = onOpenInBrowserTab,
                                    onFindMatchesUpdated = { active, total -> findCounts = active to total },
                                    onWebViewAvailable = { activeWebView = it },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                )
                                HorizontalDivider(
                                    thickness = 2.dp,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                )
                                HtmlCodeEditorPane(
                                    code = state.html,
                                    onCodeChanged = onCodeChanged,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            // Collapsible JS Console Output Panel
            AnimatedVisibility(visible = showConsole) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(156.dp)
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "JavaScript Console (${consoleLogs.size})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Clear",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { consoleLogs.clear() }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        if (consoleLogs.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No console messages yet. Use console.log(...) in <script>.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                items(consoleLogs) { entry ->
                                    val tint = when (entry.level) {
                                        HtmlConsoleLevel.ERROR -> MaterialTheme.colorScheme.error
                                        HtmlConsoleLevel.WARN -> Color(0xFFD97706)
                                        HtmlConsoleLevel.LOG -> MaterialTheme.colorScheme.onSurface
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Text(
                                            text = "L${entry.lineNumber}",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = entry.message,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 12.sp,
                                            color = tint,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HtmlCodeEditorPane(
    code: String,
    onCodeChanged: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val lines = remember(code) { code.split('\n') }
    val scrollVertical = rememberScrollState()
    val scrollHorizontal = rememberScrollState()

    Column(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerLowest)
    ) {
        // Quick HTML Tag Snippet Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            QUICK_SNIPPETS.forEach { (label, snippet) ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onCodeChanged(code + snippet) }
                ) {
                    Text(
                        text = label,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scrollVertical)
                .padding(vertical = 8.dp)
        ) {
            // Line Number Gutter
            Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier
                    .padding(start = 8.dp, end = 10.dp)
                    .width(34.dp)
            ) {
                lines.forEachIndexed { idx, _ ->
                    Text(
                        text = "${idx + 1}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(scrollHorizontal)
                    .padding(end = 12.dp)
            ) {
                if (code.isEmpty()) {
                    Text(
                        text = "Write or paste HTML, CSS, or JavaScript here...",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.5.sp,
                        lineHeight = 19.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                    )
                }
                BasicTextField(
                    value = code,
                    onValueChange = onCodeChanged,
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.5.sp,
                        lineHeight = 19.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("html_preview_code_input")
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun HtmlWebViewPane(
    html: String,
    baseUrl: String?,
    desktopViewport: Boolean,
    jsEnabled: Boolean,
    reloadTick: Int,
    onTitleChanged: (String) -> Unit,
    onConsoleEntry: (HtmlConsoleEntry) -> Unit,
    onReloadStarted: () -> Unit,
    onOpenExternalLink: (String) -> Unit,
    onFindMatchesUpdated: (Int, Int) -> Unit,
    onWebViewAvailable: (WebView?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var lastLoadedSignature by remember { mutableStateOf<String?>(null) }
    val latestBaseUrl by rememberUpdatedState(baseUrl)
    val latestOnTitleChanged by rememberUpdatedState(onTitleChanged)
    val latestOnConsoleEntry by rememberUpdatedState(onConsoleEntry)
    val latestOnOpenExternalLink by rememberUpdatedState(onOpenExternalLink)
    val latestOnFindMatchesUpdated by rememberUpdatedState(onFindMatchesUpdated)
    val latestJsEnabled by rememberUpdatedState(jsEnabled)
    val latestOnWebViewAvailable by rememberUpdatedState(onWebViewAvailable)

    val webView = remember(context) {
        WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setFindListener { activeMatchOrdinal, numberOfMatches, isDoneCounting ->
                if (isDoneCounting) {
                    latestOnFindMatchesUpdated(activeMatchOrdinal, numberOfMatches)
                }
            }
            settings.apply {
                allowFileAccess = false
                allowContentAccess = false
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                domStorageEnabled = false
                builtInZoomControls = true
                displayZoomControls = false
                setSupportZoom(true)
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            }
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    if (latestJsEnabled && view.isWebViewAlive()) {
                        runCatching {
                            view?.evaluateJavascript(BijoyUnicodeConverter.BIJOY_WEB_DOM_CONVERTER_JS, null)
                        }
                    }
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val target = request?.url?.toString().orEmpty()
                    if (target.startsWith("http://", ignoreCase = true) ||
                        target.startsWith("https://", ignoreCase = true)
                    ) {
                        val sanitizedBase = HtmlPreviewUtils.sanitizePreviewBaseUrl(latestBaseUrl)
                        if (target != sanitizedBase && !target.startsWith(HtmlPreviewUtils.DEFAULT_BASE_URL)) {
                            latestOnOpenExternalLink(target)
                            return true
                        }
                    }
                    // Block file://, intent://, etc. inside sandboxed HTML preview
                    return !target.startsWith("about:", ignoreCase = true) &&
                        !target.startsWith("data:", ignoreCase = true)
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: android.webkit.RenderProcessGoneDetail?
                ): Boolean {
                    latestOnWebViewAvailable(null)
                    view?.let { com.example.browser.safeDestroyWebView(it, rendererAlreadyGone = true) }
                    return true
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onReceivedTitle(view: WebView?, title: String?) {
                    val clean = title?.trim().orEmpty()
                    if (clean.isNotEmpty() && clean != "about:blank" && !clean.startsWith("preview.local")) {
                        latestOnTitleChanged(clean)
                    }
                }

                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                    if (consoleMessage == null) return false
                    val lvl = when (consoleMessage.messageLevel()) {
                        ConsoleMessage.MessageLevel.ERROR -> HtmlConsoleLevel.ERROR
                        ConsoleMessage.MessageLevel.WARNING -> HtmlConsoleLevel.WARN
                        else -> HtmlConsoleLevel.LOG
                    }
                    latestOnConsoleEntry(
                        HtmlConsoleEntry(
                            level = lvl,
                            message = consoleMessage.message().orEmpty(),
                            lineNumber = consoleMessage.lineNumber()
                        )
                    )
                    return true
                }
            }
        }
    }

    DisposableEffect(webView) {
        latestOnWebViewAvailable(webView)
        onDispose {
            latestOnWebViewAvailable(null)
            com.example.browser.safeDestroyWebView(webView, rendererAlreadyGone = false)
        }
    }

    LaunchedEffect(webView, html, baseUrl, desktopViewport, jsEnabled, reloadTick) {
        if (!webView.isWebViewAlive()) return@LaunchedEffect
        val signature = "${html.hashCode()}|$baseUrl|$desktopViewport|$jsEnabled|$reloadTick|${html.length}"
        if (lastLoadedSignature != signature) {
            lastLoadedSignature = signature
            onReloadStarted()
            runCatching {
                webView.settings.apply {
                    javaScriptEnabled = jsEnabled
                    useWideViewPort = desktopViewport
                    loadWithOverviewMode = desktopViewport
                    userAgentString = if (desktopViewport) {
                        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                    } else {
                        null
                    }
                }
                webView.loadDataWithBaseURL(
                    HtmlPreviewUtils.sanitizePreviewBaseUrl(baseUrl),
                    HtmlPreviewUtils.normalizeForPreview(html),
                    "text/html",
                    "UTF-8",
                    null
                )
            }
        }
    }

    AndroidView(
        factory = { webView },
        modifier = modifier
            .background(Color.White)
            .testTag("html_preview_webview")
    )
}
