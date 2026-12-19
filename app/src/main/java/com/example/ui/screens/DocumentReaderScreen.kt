package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.browser.DocumentKind
import com.example.browser.DocumentReaderState
import com.example.browser.ParsedDocument
import com.example.browser.PptSlide
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.withStyle
import com.example.browser.DocumentSearchHelper
import com.example.browser.WordParagraphFormat
import com.example.browser.WordRun
import com.example.browser.WordTableCell
import com.example.browser.WordTextAlign
import com.example.browser.WordVerticalAlign
import com.example.browser.WordBlock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

private val DOC_PICKER_MIMES = arrayOf(
    "application/pdf",
    "application/msword",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.ms-excel",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "text/csv",
    "text/comma-separated-values",
    "application/vnd.ms-powerpoint",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "text/html",
    "application/xhtml+xml"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentReaderScreen(
    state: DocumentReaderState,
    onOpenDocumentUri: (Uri, String?) -> Unit,
    onMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val docPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onOpenDocumentUri(uri, context.contentResolver.getType(uri))
        }
    }

    val docSearchKey = when (state) {
        is DocumentReaderState.Ready -> "${state.sourceUri}|${state.document.title}"
        else -> ""
    }
    var searchVisible by remember(docSearchKey) { mutableStateOf(false) }
    var searchQuery by remember(docSearchKey) { mutableStateOf("") }

    BackHandler(enabled = searchVisible && state is DocumentReaderState.Ready) {
        searchVisible = false
        searchQuery = ""
    }

    val titleText = when (state) {
        is DocumentReaderState.Idle -> "Document Reader"
        is DocumentReaderState.Loading -> state.title
        is DocumentReaderState.Ready -> state.document.title
        is DocumentReaderState.Error -> state.title
    }

    val kind = when (state) {
        is DocumentReaderState.Ready -> state.document.kind
        else -> DocumentKind.UNKNOWN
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
                        modifier = Modifier.testTag("doc_reader_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (state is DocumentReaderState.Ready) {
                            val badgeColor = when (kind) {
                                DocumentKind.PDF -> Color(0xFFDC2626)
                                DocumentKind.WORD -> Color(0xFF2563EB)
                                DocumentKind.EXCEL -> Color(0xFF16A34A)
                                DocumentKind.POWERPOINT -> Color(0xFFEA580C)
                                DocumentKind.UNKNOWN -> MaterialTheme.colorScheme.primary
                            }
                            Surface(
                                color = badgeColor.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = kind.badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = badgeColor,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = titleText,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    if (state is DocumentReaderState.Ready) {
                        IconButton(
                            onClick = {
                                if (searchVisible) {
                                    searchVisible = false
                                    searchQuery = ""
                                } else {
                                    searchVisible = true
                                }
                            },
                            modifier = Modifier.testTag("doc_reader_search_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "Search in preview",
                                tint = if (searchVisible) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                    IconButton(
                        onClick = { docPickerLauncher.launch(DOC_PICKER_MIMES) },
                        modifier = Modifier.testTag("doc_reader_open_picker_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = "Open document file"
                        )
                    }
                    if (state is DocumentReaderState.Ready) {
                        IconButton(
                            onClick = {
                                openExternalDocument(context, state.sourceUri, state.mimeType, onMessage)
                            },
                            modifier = Modifier.testTag("doc_reader_open_external_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = "Open in another app"
                            )
                        }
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
            when (state) {
                is DocumentReaderState.Idle -> {
                    EmptyDocumentReaderPlaceholder(
                        onPickFile = { docPickerLauncher.launch(DOC_PICKER_MIMES) }
                    )
                }
                is DocumentReaderState.Loading -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = "Opening ${state.title}...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                is DocumentReaderState.Error -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = "Could not open document",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { docPickerLauncher.launch(DOC_PICKER_MIMES) }) {
                                Text("Choose Another")
                            }
                            if (state.sourceUri != null) {
                                FilledTonalButton(
                                    onClick = {
                                        openExternalDocument(
                                            context,
                                            state.sourceUri,
                                            state.mimeType ?: "*/*",
                                            onMessage
                                        )
                                    }
                                ) {
                                    Text("Open Externally")
                                }
                            }
                        }
                    }
                }
                is DocumentReaderState.Ready -> {
                    val onCloseSearch = {
                        searchVisible = false
                        searchQuery = ""
                    }
                    when (val doc = state.document) {
                        is ParsedDocument.PdfDocument -> PdfViewerBody(
                            doc = doc,
                            searchVisible = searchVisible,
                            searchQuery = searchQuery,
                            onSearchQueryChange = { searchQuery = it },
                            onCloseSearch = onCloseSearch
                        )
                        is ParsedDocument.WordDocument -> WordViewerBody(
                            doc = doc,
                            searchVisible = searchVisible,
                            searchQuery = searchQuery,
                            onSearchQueryChange = { searchQuery = it },
                            onCloseSearch = onCloseSearch
                        )
                        is ParsedDocument.ExcelDocument -> ExcelViewerBody(
                            doc = doc,
                            context = context,
                            onMessage = onMessage,
                            searchVisible = searchVisible,
                            searchQuery = searchQuery,
                            onSearchQueryChange = { searchQuery = it },
                            onCloseSearch = onCloseSearch
                        )
                        is ParsedDocument.PowerPointDocument -> PowerPointViewerBody(
                            doc = doc,
                            searchVisible = searchVisible,
                            searchQuery = searchQuery,
                            onSearchQueryChange = { searchQuery = it },
                            onCloseSearch = onCloseSearch
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DocumentSearchBar(
    visible: Boolean,
    query: String,
    placeholder: String,
    statusText: String?,
    hasNavigation: Boolean,
    canNavigate: Boolean,
    keyboardType: KeyboardType = KeyboardType.Text,
    onQueryChange: (String) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    trailingExtra: (@Composable () -> Unit)? = null
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(visible) {
        if (visible) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically()
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 2.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("doc_reader_search_bar")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 6.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = placeholder,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingIcon = if (query.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = { onQueryChange("") },
                                    modifier = Modifier.testTag("doc_reader_search_clear")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear search",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        } else null,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = keyboardType,
                            imeAction = ImeAction.Search
                        ),
                        keyboardActions = KeyboardActions(
                            onSearch = { if (canNavigate) onNext() }
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(focusRequester)
                            .testTag("doc_reader_search_input")
                    )

                    if (hasNavigation) {
                        IconButton(
                            onClick = onPrev,
                            enabled = canNavigate,
                            modifier = Modifier.testTag("doc_reader_search_prev")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowUp,
                                contentDescription = "Previous match"
                            )
                        }
                        IconButton(
                            onClick = onNext,
                            enabled = canNavigate,
                            modifier = Modifier.testTag("doc_reader_search_next")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Next match"
                            )
                        }
                    }

                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("doc_reader_search_close")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close search"
                        )
                    }
                }

                if (!statusText.isNullOrBlank() || trailingExtra != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 12.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (!statusText.isNullOrBlank()) {
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                        trailingExtra?.invoke()
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyDocumentReaderPlaceholder(onPickFile: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, tint = Color(0xFFDC2626), modifier = Modifier.size(34.dp))
            Icon(Icons.Rounded.Description, contentDescription = null, tint = Color(0xFF2563EB), modifier = Modifier.size(34.dp))
            Icon(Icons.Rounded.GridOn, contentDescription = null, tint = Color(0xFF16A34A), modifier = Modifier.size(34.dp))
            Icon(Icons.Rounded.Slideshow, contentDescription = null, tint = Color(0xFFEA580C), modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Built-in Document Reader",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Read PDF, Word (.docx/.doc), Excel (.xlsx/.csv/.xls), and PowerPoint (.pptx/.ppt) files directly inside AA browse.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
        FilledTonalButton(
            onClick = onPickFile,
            modifier = Modifier.testTag("empty_doc_picker_button")
        ) {
            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("  Choose Document")
        }
    }
}

// ==================== PDF VIEWER ====================

@Composable
private fun PdfViewerBody(
    doc: ParsedDocument.PdfDocument,
    searchVisible: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit
) {
    var zoomScale by remember(doc.filePath) { mutableFloatStateOf(1.0f) }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val renderMutex = remember(doc.filePath) { Mutex() }

    val rendererHolder = remember(doc.filePath) {
        runCatching {
            val file = File(doc.filePath)
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            pfd to renderer
        }.getOrNull()
    }

    DisposableEffect(rendererHolder) {
        onDispose {
            runCatching { rendererHolder?.second?.close() }
            runCatching { rendererHolder?.first?.close() }
        }
    }

    if (rendererHolder == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Failed to open PDF file.", color = MaterialTheme.colorScheme.error)
        }
        return
    }

    val renderer = rendererHolder.second
    val totalPages = renderer.pageCount
    val parsedPage = searchQuery.trim().toIntOrNull()

    LaunchedEffect(parsedPage, totalPages) {
        if (parsedPage != null && parsedPage in 1..totalPages) {
            listState.animateScrollToItem(parsedPage - 1)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Controls strip
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val firstVisible = (listState.firstVisibleItemIndex + 1).coerceIn(1, totalPages.coerceAtLeast(1))
                Text(
                    text = "Page $firstVisible / $totalPages",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { zoomScale = (zoomScale - 0.25f).coerceAtLeast(1.0f) },
                        enabled = zoomScale > 1.0f
                    ) {
                        Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out")
                    }
                    Text(
                        text = "${(zoomScale * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium
                    )
                    IconButton(
                        onClick = { zoomScale = (zoomScale + 0.25f).coerceAtMost(2.5f) },
                        enabled = zoomScale < 2.5f
                    ) {
                        Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in")
                    }
                }
            }
        }

        val currentPage = (listState.firstVisibleItemIndex + 1).coerceIn(1, totalPages.coerceAtLeast(1))
        DocumentSearchBar(
            visible = searchVisible,
            query = searchQuery,
            placeholder = if (totalPages > 0) "Jump to page (1–$totalPages)..." else "No pages",
            statusText = when {
                searchQuery.isBlank() -> "PDF rendered as pages — enter a page number (1–$totalPages)"
                parsedPage != null && parsedPage in 1..totalPages -> "Jumped to Page $parsedPage of $totalPages"
                else -> "Enter a valid page between 1 and $totalPages"
            },
            hasNavigation = totalPages > 1,
            canNavigate = totalPages > 1,
            keyboardType = KeyboardType.Number,
            onQueryChange = { raw ->
                val digitsOnly = raw.filter { it.isDigit() }
                onSearchQueryChange(digitsOnly)
            },
            onPrev = {
                val target = (currentPage - 1).coerceAtLeast(1)
                coroutineScope.launch { listState.animateScrollToItem(target - 1) }
            },
            onNext = {
                val target = (currentPage + 1).coerceAtMost(totalPages.coerceAtLeast(1))
                coroutineScope.launch { listState.animateScrollToItem(target - 1) }
            },
            onClose = onCloseSearch
        )

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
        ) {
            val density = LocalDensity.current
            val baseWidthPx = with(density) { (maxWidth - 24.dp).toPx().toInt().coerceAtLeast(360) }
            val targetRenderWidth = (baseWidthPx * zoomScale.coerceAtMost(2.2f)).toInt().coerceAtMost(2400)
            val horizontalScroll = rememberScrollState()

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (zoomScale > 1.01f) Modifier.horizontalScroll(horizontalScroll) else Modifier),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                items(totalPages, key = { it }) { pageIdx ->
                    val pageWidthDp = (maxWidth - 24.dp) * zoomScale
                    val bitmap by produceState<Bitmap?>(initialValue = null, doc.filePath, pageIdx, targetRenderWidth) {
                        value = withContext(Dispatchers.Default) {
                            renderMutex.withLock {
                                runCatching {
                                    renderer.openPage(pageIdx).use { page ->
                                        val ratio = page.height.toFloat() / page.width.toFloat().coerceAtLeast(1f)
                                        val outW = targetRenderWidth
                                        val outH = (outW * ratio).toInt().coerceAtLeast(1)
                                        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                                        bmp.eraseColor(AndroidColor.WHITE)
                                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                        bmp
                                    }
                                }.getOrNull()
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        shadowElevation = 2.dp,
                        color = Color.White,
                        modifier = Modifier.width(pageWidthDp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            val rendered = bitmap
                            if (rendered != null) {
                                Image(
                                    bitmap = rendered.asImageBitmap(),
                                    contentDescription = "PDF page ${pageIdx + 1}",
                                    contentScale = ContentScale.FillWidth,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(340.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                }
                            }
                            Text(
                                text = "Page ${pageIdx + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF64748B),
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// ==================== WORD VIEWER ====================

@Composable
private fun WordViewerBody(
    doc: ParsedDocument.WordDocument,
    searchVisible: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit
) {
    var scalePercent by remember(doc.title) { mutableIntStateOf(100) }
    var filterMatchesOnly by remember(doc.title) { mutableStateOf(false) }
    var paperMode by remember(doc.title) { mutableStateOf(true) }
    var currentMatchIdx by remember(doc.title) { mutableIntStateOf(0) }
    val listState = rememberLazyListState()

    val textScale = scalePercent / 100f
    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val wordMatches = remember(doc.blocks, searchQuery) {
        DocumentSearchHelper.findWordMatches(doc.blocks, searchQuery)
    }
    val totalOccurrences = remember(wordMatches) {
        wordMatches.sumOf { it.matchCount }
    }

    LaunchedEffect(wordMatches) {
        currentMatchIdx = 0
    }

    val safeMatchIdx = if (wordMatches.isEmpty()) 0 else currentMatchIdx.coerceIn(0, wordMatches.lastIndex)
    val focusedBlockIndex = wordMatches.getOrNull(safeMatchIdx)?.blockIndex

    val displayedBlocks = remember(doc.blocks, wordMatches, searchQuery, filterMatchesOnly) {
        if (searchQuery.isBlank() || !filterMatchesOnly) {
            doc.blocks.mapIndexed { idx, block -> idx to block }
        } else {
            val matchingBlockIndices = wordMatches.map { it.blockIndex }.toHashSet()
            doc.blocks.mapIndexedNotNull { idx, block ->
                if (matchingBlockIndices.contains(idx)) idx to block else null
            }
        }
    }

    LaunchedEffect(focusedBlockIndex, filterMatchesOnly, displayedBlocks) {
        if (focusedBlockIndex != null) {
            val posInDisplayed = displayedBlocks.indexOfFirst { it.first == focusedBlockIndex }
            if (posInDisplayed >= 0) {
                listState.animateScrollToItem(posInDisplayed + 1)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = paperMode,
                        onClick = { paperMode = !paperMode },
                        modifier = Modifier.testTag("word_paper_mode_chip"),
                        label = {
                            Text(
                                text = if (paperMode) "Paper" else "Theme",
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Article,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                    Text(
                        text = if (searchQuery.isBlank()) "${doc.blocks.size} blocks"
                        else "$totalOccurrences matches",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { scalePercent = (scalePercent - 10).coerceAtLeast(70) },
                        modifier = Modifier.testTag("word_zoom_out")
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = "Zoom out text")
                    }
                    Text("${scalePercent}%", style = MaterialTheme.typography.labelMedium)
                    IconButton(
                        onClick = { scalePercent = (scalePercent + 10).coerceAtMost(180) },
                        modifier = Modifier.testTag("word_zoom_in")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Zoom in text")
                    }
                }
            }
        }

        DocumentSearchBar(
            visible = searchVisible,
            query = searchQuery,
            placeholder = "Search inside Word document...",
            statusText = when {
                searchQuery.isBlank() -> "Type to search paragraphs & tables"
                wordMatches.isEmpty() -> "No matches found"
                else -> "Match ${safeMatchIdx + 1} / ${wordMatches.size} sections ($totalOccurrences hits)"
            },
            hasNavigation = true,
            canNavigate = wordMatches.isNotEmpty(),
            onQueryChange = onSearchQueryChange,
            onPrev = {
                if (wordMatches.isNotEmpty()) {
                    currentMatchIdx = if (safeMatchIdx - 1 < 0) wordMatches.lastIndex else safeMatchIdx - 1
                }
            },
            onNext = {
                if (wordMatches.isNotEmpty()) {
                    currentMatchIdx = (safeMatchIdx + 1) % wordMatches.size
                }
            },
            onClose = onCloseSearch,
            trailingExtra = {
                FilterChip(
                    selected = filterMatchesOnly,
                    onClick = { filterMatchesOnly = !filterMatchesOnly },
                    label = {
                        Text(
                            text = "Filter",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                )
            }
        )

        doc.note?.let { note ->
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        val canvasBackdrop = if (paperMode) {
            if (isDarkTheme) Color(0xFF1A1D24) else Color(0xFFE9EDF3)
        } else {
            MaterialTheme.colorScheme.background
        }
        val pageSurfaceColor = if (paperMode) Color.White else MaterialTheme.colorScheme.surface
        val pageBorderColor = if (paperMode) Color(0xFFCBD5E1) else MaterialTheme.colorScheme.outlineVariant
        val defaultTextColor = if (paperMode) Color(0xFF111827) else MaterialTheme.colorScheme.onSurface
        val subtleBorderColor = if (paperMode) Color(0xFFCBD5E1) else MaterialTheme.colorScheme.outlineVariant
        val adaptDarkColors = !paperMode && isDarkTheme

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(canvasBackdrop)
        ) {
            SelectionContainer {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 820.dp)
                        .align(Alignment.TopCenter),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)
                ) {
                    item(key = "word_page_top") {
                        Surface(
                            color = pageSurfaceColor,
                            shape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp),
                            border = BorderStroke(1.dp, pageBorderColor.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Spacer(modifier = Modifier.height(18.dp))
                        }
                    }

                    itemsIndexed(
                        items = displayedBlocks,
                        key = { _, (origIdx, _) -> "word_block_$origIdx" }
                    ) { _, (origIdx, block) ->
                        val isFocusedMatch = searchQuery.isNotBlank() && origIdx == focusedBlockIndex
                        Surface(
                            color = if (isFocusedMatch) {
                                if (paperMode) Color(0xFFFFFBEB) else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.18f)
                            } else {
                                pageSurfaceColor
                            },
                            border = BorderStroke(
                                width = if (isFocusedMatch) 1.5.dp else 0.5.dp,
                                color = if (isFocusedMatch) {
                                    Color(0xFFF59E0B)
                                } else {
                                    pageBorderColor.copy(alpha = 0.2f)
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 2.dp)
                            ) {
                                when (block) {
                                    is WordBlock.RichParagraph -> {
                                        RichParagraphBlockView(
                                            block = block,
                                            textScale = textScale,
                                            defaultTextColor = defaultTextColor,
                                            subtleBorderColor = subtleBorderColor,
                                            adaptDarkColors = adaptDarkColors,
                                            searchQuery = searchQuery
                                        )
                                    }
                                    is WordBlock.Table -> {
                                        WordRichTableCard(
                                            table = block,
                                            textScale = textScale,
                                            defaultTextColor = defaultTextColor,
                                            subtleBorderColor = subtleBorderColor,
                                            paperMode = paperMode,
                                            adaptDarkColors = adaptDarkColors,
                                            searchQuery = searchQuery
                                        )
                                    }
                                    is WordBlock.ImageBlock -> {
                                        WordEmbeddedImageView(block = block)
                                    }
                                    is WordBlock.PageBreak -> {
                                        WordPageBreakDivider(
                                            pageNumber = block.pageNumber,
                                            borderColor = subtleBorderColor
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item(key = "word_page_bottom") {
                        Surface(
                            color = pageSurfaceColor,
                            shape = RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp),
                            border = BorderStroke(1.dp, pageBorderColor.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Spacer(modifier = Modifier.height(22.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RichParagraphBlockView(
    block: WordBlock.RichParagraph,
    textScale: Float,
    defaultTextColor: Color,
    subtleBorderColor: Color,
    adaptDarkColors: Boolean,
    searchQuery: String,
    inTableCell: Boolean = false
) {
    val fmt = block.format
    if (block.runs.isEmpty()) {
        if (!inTableCell) {
            Spacer(modifier = Modifier.height((fmt.spaceAfterDp.coerceAtLeast(8f) * textScale).dp))
        }
        return
    }

    val topPad = if (inTableCell) 1.dp else (fmt.spaceBeforeDp * textScale.coerceAtMost(1.2f)).dp
    val bottomPad = if (inTableCell) 2.dp else (fmt.spaceAfterDp * textScale.coerceAtMost(1.2f)).dp
    val startPad = if (inTableCell) (fmt.leftIndentDp * 0.4f).dp else fmt.leftIndentDp.dp

    val textAlign = when (fmt.align) {
        WordTextAlign.START -> TextAlign.Start
        WordTextAlign.CENTER -> TextAlign.Center
        WordTextAlign.END -> TextAlign.End
        WordTextAlign.JUSTIFY -> TextAlign.Justify
    }

    val baseFontSize = if (inTableCell) 12.5f else 14f
    val maxRunSize = block.runs.maxOfOrNull { it.fontSizeSp ?: baseFontSize } ?: baseFontSize
    val computedLineHeight = (maxRunSize * textScale * fmt.lineSpacingMultiplier).coerceAtLeast(16f).sp

    val annotated = remember(block.runs, textScale, defaultTextColor, adaptDarkColors, searchQuery) {
        buildWordAnnotatedString(
            runs = block.runs,
            defaultFontSizeSp = baseFontSize,
            textScale = textScale,
            defaultTextColor = defaultTextColor,
            adaptDarkColors = adaptDarkColors,
            searchQuery = searchQuery,
            firstLineIndentDp = if (block.listMarker == null) fmt.firstLineIndentDp else 0f,
            lineHeightSp = computedLineHeight.value
        )
    }

    val shadingModifier = if (fmt.shadingArgb != null) {
        Modifier
            .background(Color(fmt.shadingArgb), RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    } else {
        Modifier
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = startPad, top = topPad, bottom = bottomPad)
            .then(shadingModifier)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (fmt.hasLeftBorder) {
                        Modifier.padding(start = 2.dp)
                    } else {
                        Modifier
                    }
                ),
            verticalAlignment = Alignment.Top
        ) {
            if (fmt.hasLeftBorder) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(20.dp)
                        .background(
                            fmt.leftBorderColorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.primary,
                            RoundedCornerShape(2.dp)
                        )
                )
                Spacer(modifier = Modifier.width(8.dp))
            }

            if (!block.listMarker.isNullOrBlank()) {
                val firstRunColor = block.runs.firstOrNull()?.colorArgb?.let {
                    adaptWordColor(Color(it), adaptDarkColors)
                } ?: defaultTextColor
                Text(
                    text = block.listMarker,
                    fontSize = (baseFontSize * textScale).sp,
                    lineHeight = computedLineHeight,
                    fontWeight = FontWeight.Medium,
                    color = firstRunColor,
                    modifier = Modifier
                        .widthIn(min = 20.dp)
                        .padding(end = 6.dp)
                )
            }

            Text(
                text = annotated,
                textAlign = textAlign,
                lineHeight = computedLineHeight,
                color = defaultTextColor,
                modifier = Modifier.weight(1f)
            )
        }

        if (fmt.hasBottomBorder) {
            HorizontalDivider(
                thickness = 1.dp,
                color = subtleBorderColor,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

private fun buildWordAnnotatedString(
    runs: List<WordRun>,
    defaultFontSizeSp: Float,
    textScale: Float,
    defaultTextColor: Color,
    adaptDarkColors: Boolean,
    searchQuery: String,
    firstLineIndentDp: Float,
    lineHeightSp: Float
): AnnotatedString = buildAnnotatedString {
    val hasFirstLineIndent = firstLineIndentDp > 1f
    if (hasFirstLineIndent) {
        pushStyle(
            ParagraphStyle(
                textIndent = TextIndent(firstLine = (firstLineIndentDp * textScale).sp),
                lineHeight = lineHeightSp.sp
            )
        )
    }

    runs.forEach { run ->
        val rawSize = run.fontSizeSp ?: defaultFontSizeSp
        val scaledSize = when (run.verticalAlign) {
            WordVerticalAlign.SUPERSCRIPT, WordVerticalAlign.SUBSCRIPT -> rawSize * textScale * 0.72f
            WordVerticalAlign.BASELINE -> rawSize * textScale
        }
        val runColor = run.colorArgb?.let { adaptWordColor(Color(it), adaptDarkColors) } ?: defaultTextColor
        val decorations = buildList {
            if (run.isUnderline) add(TextDecoration.Underline)
            if (run.isStrikethrough) add(TextDecoration.LineThrough)
        }
        val spanStyle = SpanStyle(
            fontWeight = if (run.isBold) FontWeight.Bold else FontWeight.Normal,
            fontStyle = if (run.isItalic) FontStyle.Italic else FontStyle.Normal,
            textDecoration = if (decorations.isNotEmpty()) TextDecoration.combine(decorations) else TextDecoration.None,
            fontSize = scaledSize.sp,
            color = runColor,
            background = run.highlightArgb?.let { Color(it) } ?: Color.Unspecified,
            baselineShift = when (run.verticalAlign) {
                WordVerticalAlign.SUPERSCRIPT -> BaselineShift.Superscript
                WordVerticalAlign.SUBSCRIPT -> BaselineShift.Subscript
                WordVerticalAlign.BASELINE -> null
            },
            fontFamily = when {
                run.isMonospace -> FontFamily.Monospace
                run.isSerif -> FontFamily.Serif
                else -> FontFamily.SansSerif
            }
        )

        val externalUrl = run.linkUrl?.takeIf { url ->
            url.startsWith("http://", ignoreCase = true) ||
                url.startsWith("https://", ignoreCase = true) ||
                url.startsWith("mailto:", ignoreCase = true)
        }

        if (externalUrl != null) {
            pushLink(
                LinkAnnotation.Url(
                    url = externalUrl,
                    styles = TextLinkStyles(style = spanStyle)
                )
            )
        } else {
            pushStyle(spanStyle)
        }

        if (searchQuery.isBlank()) {
            append(run.text)
        } else {
            appendWithSearchHighlight(run.text, searchQuery)
        }

        pop()
    }

    if (hasFirstLineIndent) {
        pop()
    }
}

private fun AnnotatedString.Builder.appendWithSearchHighlight(text: String, query: String) {
    var start = 0
    while (start < text.length) {
        val hit = text.indexOf(query, startIndex = start, ignoreCase = true)
        if (hit < 0) {
            append(text.substring(start))
            break
        }
        if (hit > start) {
            append(text.substring(start, hit))
        }
        withStyle(
            SpanStyle(
                background = Color(0xFFFDE047),
                color = Color(0xFF111827),
                fontWeight = FontWeight.Bold
            )
        ) {
            append(text.substring(hit, hit + query.length))
        }
        start = hit + query.length
    }
}

private fun adaptWordColor(color: Color, adaptDarkColors: Boolean): Color {
    if (!adaptDarkColors) return color
    // In Theme dark mode, flip near-black document text so it remains legible
    return if (color.luminance() < 0.14f) Color(0xFFE5E7EB) else color
}

@Composable
private fun WordRichTableCard(
    table: WordBlock.Table,
    textScale: Float,
    defaultTextColor: Color,
    subtleBorderColor: Color,
    paperMode: Boolean,
    adaptDarkColors: Boolean,
    searchQuery: String
) {
    val colWeights = remember(table.columnWidths, table.rows) {
        if (table.columnWidths.isNotEmpty()) table.columnWidths
        else {
            val cols = table.rows.maxOfOrNull { r -> r.cells.sumOf { it.colSpan } }?.coerceAtLeast(1) ?: 1
            List(cols) { 1f / cols }
        }
    }
    val totalCols = colWeights.size.coerceAtLeast(1)
    val useHorizontalScroll = totalCols > 5
    val totalScrollWidthDp = (totalCols * 124f).coerceAtLeast(520f)
    val outerBorder = if (table.hasBorders) BorderStroke(0.8.dp, subtleBorderColor) else null

    Surface(
        shape = RoundedCornerShape(4.dp),
        border = outerBorder,
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        val columnModifier = if (useHorizontalScroll) {
            Modifier.horizontalScroll(rememberScrollState())
        } else {
            Modifier.fillMaxWidth()
        }

        Column(modifier = columnModifier) {
            table.rows.forEachIndexed { rowIdx, row ->
                Row(
                    modifier = (if (useHorizontalScroll) Modifier.width(totalScrollWidthDp.dp) else Modifier.fillMaxWidth())
                        .height(IntrinsicSize.Min)
                ) {
                    var colCursor = 0
                    row.cells.forEach { cell ->
                        val span = cell.colSpan.coerceAtLeast(1)
                        val spanWeight = (0 until span).sumOf { offset ->
                            colWeights.getOrElse(colCursor + offset) { 1f / totalCols }.toDouble()
                        }.toFloat().coerceAtLeast(0.05f)
                        colCursor += span

                        val cellBg = when {
                            cell.shadingArgb != null -> {
                                val rawBg = Color(cell.shadingArgb)
                                if (adaptDarkColors && rawBg.luminance() > 0.72f) {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                } else rawBg
                            }
                            row.isHeader -> {
                                if (paperMode) Color(0xFFF1F5F9)
                                else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                            }
                            else -> Color.Transparent
                        }

                        val cellBorder = if (table.hasBorders && cell.hasBorders) {
                            Modifier.border(0.5.dp, subtleBorderColor.copy(alpha = 0.8f))
                        } else {
                            Modifier
                        }

                        val cellWidthModifier = if (useHorizontalScroll) {
                            Modifier.width((spanWeight * totalScrollWidthDp).dp)
                        } else {
                            Modifier.weight(spanWeight)
                        }

                        Box(
                            contentAlignment = if (cell.verticalCenter) Alignment.CenterStart else Alignment.TopStart,
                            modifier = cellWidthModifier
                                .fillMaxHeight()
                                .background(cellBg)
                                .then(cellBorder)
                                .padding(horizontal = 7.dp, vertical = 5.dp)
                        ) {
                            if (!cell.vMergeContinue) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    cell.paragraphs.forEach { cellPara ->
                                        val effectivePara = if (row.isHeader) {
                                            cellPara.copy(
                                                runs = cellPara.runs.map { it.copy(isBold = true) }
                                            )
                                        } else {
                                            cellPara
                                        }
                                        RichParagraphBlockView(
                                            block = effectivePara,
                                            textScale = textScale,
                                            defaultTextColor = defaultTextColor,
                                            subtleBorderColor = subtleBorderColor,
                                            adaptDarkColors = adaptDarkColors,
                                            searchQuery = searchQuery,
                                            inTableCell = true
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
private fun WordEmbeddedImageView(block: WordBlock.ImageBlock) {
    val imageBitmap = remember(block.bytes) {
        runCatching {
            BitmapFactory.decodeByteArray(block.bytes, 0, block.bytes.size)?.asImageBitmap()
        }.getOrNull()
    } ?: return

    val aspect = (imageBitmap.width.toFloat() / imageBitmap.height.coerceAtLeast(1).toFloat())
        .coerceIn(0.25f, 4.5f)
    val align = when (block.align) {
        WordTextAlign.START -> Alignment.CenterStart
        WordTextAlign.END -> Alignment.CenterEnd
        WordTextAlign.CENTER, WordTextAlign.JUSTIFY -> Alignment.Center
    }

    Box(
        contentAlignment = align,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        val sizeModifier = if (block.widthDp != null) {
            Modifier.widthIn(max = block.widthDp.dp)
        } else {
            Modifier.fillMaxWidth(0.92f)
        }
        Image(
            bitmap = imageBitmap,
            contentDescription = block.altText.ifBlank { "Document image" },
            contentScale = ContentScale.Fit,
            modifier = sizeModifier.aspectRatio(aspect)
        )
    }
}

@Composable
private fun WordPageBreakDivider(
    pageNumber: Int,
    borderColor: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f), color = borderColor.copy(alpha = 0.7f))
        Text(
            text = "Page $pageNumber",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        HorizontalDivider(modifier = Modifier.weight(1f), color = borderColor.copy(alpha = 0.7f))
    }
}

private fun buildHighlightedString(
    text: String,
    query: String,
    focused: Boolean = false
): AnnotatedString = buildAnnotatedString {
    if (query.isBlank()) {
        append(text)
    } else {
        var start = 0
        while (start < text.length) {
            val hit = text.indexOf(query, startIndex = start, ignoreCase = true)
            if (hit < 0) {
                append(text.substring(start))
                break
            }
            if (hit > start) {
                append(text.substring(start, hit))
            }
            withStyle(
                SpanStyle(
                    background = if (focused) Color(0xFFFB923C) else Color(0xFFFDE047),
                    color = Color(0xFF111827),
                    fontWeight = FontWeight.Bold
                )
            ) {
                append(text.substring(hit, hit + query.length))
            }
            start = hit + query.length
        }
    }
}

@Composable
private fun DocumentTableCard(
    rows: List<List<String>>,
    searchQuery: String = ""
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            rows.forEachIndexed { rowIdx, row ->
                Row(
                    modifier = Modifier.background(
                        if (rowIdx == 0) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        else if (rowIdx % 2 == 1) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                        else Color.Transparent
                    )
                ) {
                    row.forEach { cell ->
                        Text(
                            text = remember(cell, searchQuery) { buildHighlightedString(cell, searchQuery) },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (rowIdx == 0) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier
                                .widthIn(min = 96.dp, max = 220.dp)
                                .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

// ==================== EXCEL VIEWER ====================

@Composable
private fun ExcelViewerBody(
    doc: ParsedDocument.ExcelDocument,
    context: Context,
    onMessage: (String) -> Unit,
    searchVisible: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit
) {
    var selectedSheetIdx by remember(doc.title) { mutableIntStateOf(0) }
    var inspectedCell by remember { mutableStateOf<Pair<String, String>?>(null) }
    var currentMatchIdx by remember(doc.title) { mutableIntStateOf(0) }

    val verticalListState = rememberLazyListState()
    val horizontalScroll = rememberScrollState()
    val density = LocalDensity.current

    val matches = remember(doc.sheets, searchQuery) {
        DocumentSearchHelper.findExcelMatches(doc.sheets, searchQuery)
    }

    LaunchedEffect(matches) {
        currentMatchIdx = 0
    }

    val safeMatchIdx = if (matches.isEmpty()) 0 else currentMatchIdx.coerceIn(0, matches.lastIndex)
    val focusedMatch = matches.getOrNull(safeMatchIdx)

    LaunchedEffect(focusedMatch) {
        if (focusedMatch != null) {
            if (selectedSheetIdx != focusedMatch.sheetIndex) {
                selectedSheetIdx = focusedMatch.sheetIndex
            }
            verticalListState.animateScrollToItem(focusedMatch.rowIndex)
            val targetX = with(density) { (focusedMatch.colIndex * 128.dp.toPx() - 48.dp.toPx()).toInt().coerceAtLeast(0) }
            horizontalScroll.animateScrollTo(targetX)
        }
    }

    val activeSheet = doc.sheets.getOrNull(selectedSheetIdx) ?: doc.sheets.firstOrNull()

    Column(modifier = Modifier.fillMaxSize()) {
        doc.note?.let { note ->
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        DocumentSearchBar(
            visible = searchVisible,
            query = searchQuery,
            placeholder = "Search cells across sheets...",
            statusText = when {
                searchQuery.isBlank() -> "Type to search all cells & sheets"
                matches.isEmpty() -> "No matching cells found"
                else -> {
                    val hit = focusedMatch!!
                    val hitSheet = doc.sheets.getOrNull(hit.sheetIndex)?.name ?: "Sheet ${hit.sheetIndex + 1}"
                    "Match ${safeMatchIdx + 1} / ${matches.size} • $hitSheet ${hit.cellRef}"
                }
            },
            hasNavigation = true,
            canNavigate = matches.isNotEmpty(),
            onQueryChange = onSearchQueryChange,
            onPrev = {
                if (matches.isNotEmpty()) {
                    currentMatchIdx = if (safeMatchIdx - 1 < 0) matches.lastIndex else safeMatchIdx - 1
                }
            },
            onNext = {
                if (matches.isNotEmpty()) {
                    currentMatchIdx = (safeMatchIdx + 1) % matches.size
                }
            },
            onClose = onCloseSearch
        )

        if (doc.sheets.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(doc.sheets) { idx, sheet ->
                    val sheetMatchCount = if (searchQuery.isBlank()) 0 else matches.count { it.sheetIndex == idx }
                    FilterChip(
                        selected = idx == selectedSheetIdx,
                        onClick = { selectedSheetIdx = idx },
                        label = {
                            Text(
                                if (sheetMatchCount > 0) "${sheet.name} ($sheetMatchCount)" else sheet.name
                            )
                        }
                    )
                }
            }
            HorizontalDivider()
        }

        if (activeSheet == null || activeSheet.rows.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "This worksheet is empty.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            val colCount = activeSheet.rows.maxOfOrNull { it.size } ?: 0

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .horizontalScroll(horizontalScroll)
            ) {
                // Column Letter Header Row
                Row(
                    modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .width(48.dp)
                            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "#",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    for (col in 0 until colCount) {
                        Box(
                            modifier = Modifier
                                .width(128.dp)
                                .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = DocumentSearchHelper.indexToExcelColName(col),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                LazyColumn(
                    state = verticalListState,
                    modifier = Modifier.weight(1f)
                ) {
                    itemsIndexed(activeSheet.rows) { rowIdx, row ->
                        val isHeader = rowIdx == 0
                        Row(
                            modifier = Modifier.background(
                                when {
                                    isHeader -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                    rowIdx % 2 == 0 -> MaterialTheme.colorScheme.surface
                                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
                                }
                            )
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(48.dp)
                                    .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${rowIdx + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            for (col in 0 until colCount) {
                                val cellVal = row.getOrElse(col) { "" }
                                val cellRef = "${DocumentSearchHelper.indexToExcelColName(col)}${rowIdx + 1}"
                                val hasMatch = searchQuery.isNotBlank() && cellVal.contains(searchQuery.trim(), ignoreCase = true)
                                val isFocusedCell = focusedMatch != null &&
                                    focusedMatch.sheetIndex == selectedSheetIdx &&
                                    focusedMatch.rowIndex == rowIdx &&
                                    focusedMatch.colIndex == col
                                val cellBg = when {
                                    isFocusedCell -> Color(0xFFFED7AA).copy(alpha = 0.55f)
                                    hasMatch -> Color(0xFFFEF08A).copy(alpha = 0.35f)
                                    else -> Color.Transparent
                                }
                                val borderWidth = if (isFocusedCell) 2.dp else 0.5.dp
                                val borderColor = if (isFocusedCell) {
                                    Color(0xFFEA580C)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                }
                                Box(
                                    modifier = Modifier
                                        .width(128.dp)
                                        .background(cellBg)
                                        .border(borderWidth, borderColor)
                                        .clickable(enabled = cellVal.isNotEmpty()) {
                                            inspectedCell = cellRef to cellVal
                                        }
                                        .padding(horizontal = 8.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text(
                                        text = remember(cellVal, searchQuery, isFocusedCell) {
                                            buildHighlightedString(cellVal, searchQuery.trim(), focused = isFocusedCell)
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = if (isHeader || isFocusedCell) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 2,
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

    inspectedCell?.let { (ref, text) ->
        AlertDialog(
            onDismissRequest = { inspectedCell = null },
            title = { Text("Cell $ref") },
            text = {
                SelectionContainer {
                    Text(text = text, style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("Cell $ref", text))
                        onMessage("Copied cell $ref")
                        inspectedCell = null
                    }
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("  Copy")
                }
            },
            dismissButton = {
                TextButton(onClick = { inspectedCell = null }) { Text("Close") }
            }
        )
    }
}

// ==================== POWERPOINT VIEWER ====================

@Composable
private fun PowerPointViewerBody(
    doc: ParsedDocument.PowerPointDocument,
    searchVisible: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit
) {
    var currentSlideIdx by remember(doc.title) { mutableIntStateOf(0) }
    var showAllSlides by remember(doc.title) { mutableStateOf(false) }
    var currentMatchIdx by remember(doc.title) { mutableIntStateOf(0) }
    val allSlidesListState = rememberLazyListState()

    if (doc.slides.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = doc.note ?: "No slides found in presentation.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val matches = remember(doc.slides, searchQuery) {
        DocumentSearchHelper.findPowerPointMatches(doc.slides, searchQuery)
    }
    val totalHits = remember(matches) { matches.sumOf { it.matchCount } }

    LaunchedEffect(matches) {
        currentMatchIdx = 0
    }

    val safeMatchIdx = if (matches.isEmpty()) 0 else currentMatchIdx.coerceIn(0, matches.lastIndex)
    val focusedMatch = matches.getOrNull(safeMatchIdx)

    LaunchedEffect(focusedMatch, showAllSlides) {
        if (focusedMatch != null) {
            currentSlideIdx = focusedMatch.slideIndex
            if (showAllSlides) {
                allSlidesListState.animateScrollToItem(focusedMatch.slideIndex)
            }
        }
    }

    val safeIndex = currentSlideIdx.coerceIn(0, doc.slides.lastIndex)

    Column(modifier = Modifier.fillMaxSize()) {
        doc.note?.let { note ->
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (showAllSlides) "${doc.slides.size} slides" else "Slide ${safeIndex + 1} / ${doc.slides.size}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!showAllSlides) {
                        IconButton(
                            onClick = { if (safeIndex > 0) currentSlideIdx = safeIndex - 1 },
                            enabled = safeIndex > 0
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous slide")
                        }
                        IconButton(
                            onClick = { if (safeIndex < doc.slides.lastIndex) currentSlideIdx = safeIndex + 1 },
                            enabled = safeIndex < doc.slides.lastIndex
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next slide")
                        }
                    }
                    FilterChip(
                        selected = showAllSlides,
                        onClick = { showAllSlides = !showAllSlides },
                        leadingIcon = {
                            Icon(Icons.Rounded.ViewAgenda, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(if (showAllSlides) "Single" else "All") }
                    )
                }
            }
        }

        DocumentSearchBar(
            visible = searchVisible,
            query = searchQuery,
            placeholder = "Search slides, bullets, tables & notes...",
            statusText = when {
                searchQuery.isBlank() -> "Type to search across ${doc.slides.size} slides"
                matches.isEmpty() -> "No matches found"
                else -> "Slide ${focusedMatch!!.slideNumber} • ${safeMatchIdx + 1} / ${matches.size} slides ($totalHits hits)"
            },
            hasNavigation = true,
            canNavigate = matches.isNotEmpty(),
            onQueryChange = onSearchQueryChange,
            onPrev = {
                if (matches.isNotEmpty()) {
                    currentMatchIdx = if (safeMatchIdx - 1 < 0) matches.lastIndex else safeMatchIdx - 1
                }
            },
            onNext = {
                if (matches.isNotEmpty()) {
                    currentMatchIdx = (safeMatchIdx + 1) % matches.size
                }
            },
            onClose = onCloseSearch
        )

        val trimmedQuery = searchQuery.trim()
        val matchingSlideIndexSet = remember(matches) { matches.map { it.slideIndex }.toHashSet() }

        if (showAllSlides) {
            LazyColumn(
                state = allSlidesListState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 820.dp)
                    .align(Alignment.CenterHorizontally),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                itemsIndexed(doc.slides, key = { _, s -> s.number }) { idx, slide ->
                    SlideCard(
                        slide = slide,
                        searchQuery = trimmedQuery,
                        isFocusedMatch = focusedMatch?.slideIndex == idx
                    )
                }
            }
        } else {
            val activeSlide = doc.slides[safeIndex]
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 820.dp)
                    .align(Alignment.CenterHorizontally)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SlideCard(
                    slide = activeSlide,
                    searchQuery = trimmedQuery,
                    isFocusedMatch = focusedMatch?.slideIndex == safeIndex
                )
            }

            // Slide thumbnail strip at bottom
            HorizontalDivider()
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(doc.slides) { idx, slide ->
                    val selected = idx == safeIndex
                    val hasSearchHit = trimmedQuery.isNotEmpty() && matchingSlideIndexSet.contains(idx)
                    Surface(
                        onClick = { currentSlideIdx = idx },
                        shape = RoundedCornerShape(10.dp),
                        color = when {
                            selected -> MaterialTheme.colorScheme.primaryContainer
                            hasSearchHit -> Color(0xFFFEF08A).copy(alpha = 0.35f)
                            else -> MaterialTheme.colorScheme.surface
                        },
                        border = BorderStroke(
                            width = if (selected || hasSearchHit) 2.dp else 1.dp,
                            color = when {
                                selected -> MaterialTheme.colorScheme.primary
                                hasSearchHit -> Color(0xFFF59E0B)
                                else -> MaterialTheme.colorScheme.outlineVariant
                            }
                        ),
                        modifier = Modifier.width(124.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Slide ${slide.number}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = slide.title,
                                style = MaterialTheme.typography.bodySmall,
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

@Composable
private fun SlideCard(
    slide: PptSlide,
    searchQuery: String = "",
    isFocusedMatch: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isFocusedMatch) 2.dp else 1.dp,
            color = if (isFocusedMatch) Color(0xFFEA580C) else MaterialTheme.colorScheme.outlineVariant
        ),
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        SelectionContainer {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = Color(0xFFEA580C).copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "SLIDE ${slide.number}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFEA580C),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Text(
                    text = remember(slide.title, searchQuery, isFocusedMatch) {
                        buildHighlightedString(slide.title, searchQuery, focused = isFocusedMatch)
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (slide.bullets.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    slide.bullets.forEach { bullet ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFEA580C)
                            )
                            Text(
                                text = remember(bullet, searchQuery, isFocusedMatch) {
                                    buildHighlightedString(bullet, searchQuery, focused = isFocusedMatch)
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                slide.tables.forEach { table ->
                    DocumentTableCard(rows = table, searchQuery = searchQuery)
                }

                if (slide.notes.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "Speaker Notes",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = remember(slide.notes, searchQuery, isFocusedMatch) {
                                    buildHighlightedString(slide.notes, searchQuery, focused = isFocusedMatch)
                                },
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

private fun openExternalDocument(
    context: Context,
    uri: Uri,
    mimeType: String,
    onMessage: (String) -> Unit
) {
    val shareUri = if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
        runCatching {
            androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                File(uri.path!!)
            )
        }.getOrDefault(uri)
    } else uri

    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(shareUri, mimeType.ifBlank { "*/*" })
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "Open document with"))
    }.onFailure {
        onMessage("No external app found to open this file")
    }
}
