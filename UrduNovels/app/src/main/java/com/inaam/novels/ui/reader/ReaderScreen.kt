package com.inaam.novels.ui.reader

import android.app.Activity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.inaam.novels.AppConfig
import com.inaam.novels.R
import com.inaam.novels.app
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun ReaderScreen(bookId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val app = context.app
    val vm: ReaderViewModel = viewModel(
        key = "reader_$bookId",
        factory = viewModelFactory { initializer { ReaderViewModel(app, bookId) } },
    )
    val state by vm.state.collectAsState()

    // Protect books + keep screen awake while reading.
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        if (AppConfig.BLOCK_SCREENSHOTS) activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            view.keepScreenOn = false
            if (AppConfig.BLOCK_SCREENSHOTS) activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    // Ad when the book is opened. The book keeps loading behind the ad,
    // so when the ad closes the book is usually already open.
    LaunchedEffect(Unit) {
        if (!vm.openAdHandled) {
            vm.openAdHandled = true
            vm.readingMsSinceAd = 0
            app.ads.showAd(activity, AppConfig.OPEN_AD_MAX_WAIT_MS)
        }
    }

    // Every 20 minutes (AppConfig) of actual reading → short countdown → ad.
    var adCountdown by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(state is ReaderViewModel.UiState.Ready) {
        if (state !is ReaderViewModel.UiState.Ready) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(1000)
                if (app.ads.isShowing) continue
                vm.readingMsSinceAd += 1000
                if (vm.readingMsSinceAd >= AppConfig.READING_AD_INTERVAL_MS) {
                    if (!app.ads.isReady()) {
                        app.ads.preload()
                        continue // try again next second, never block reading
                    }
                    for (i in AppConfig.AD_COUNTDOWN_SECONDS downTo 1) {
                        adCountdown = i
                        delay(1000)
                    }
                    adCountdown = 0
                    vm.readingMsSinceAd = 0
                    app.ads.showAd(activity)
                }
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF2B2B2B)),
    ) {
        when (val s = state) {
            is ReaderViewModel.UiState.Loading -> LoadingView(vm.book?.title.orEmpty(), s.progress, onBack)
            is ReaderViewModel.UiState.Error -> ErrorView(
                notFound = s.notFound,
                onRetry = vm::load,
                onBack = onBack,
            )
            is ReaderViewModel.UiState.Ready -> PdfReader(
                title = vm.book?.title.orEmpty(),
                doc = s.doc,
                startPage = s.startPage,
                onPageChanged = vm::savePage,
                onBack = onBack,
            )
        }

        if (adCountdown > 0) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center),
                shape = RoundedCornerShape(16.dp),
                color = Color.Black.copy(alpha = 0.75f),
            ) {
                Text(
                    stringResource(R.string.ad_in, adCountdown),
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                )
            }
        }
    }
}

@Composable
private fun LoadingView(title: String, progress: Float?, onBack: () -> Unit) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        IconButton(onClick = onBack, modifier = Modifier.statusBarsPadding().padding(4.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
        }
        Column(
            Modifier.align(Alignment.Center).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(24.dp))
            if (progress == null) {
                CircularProgressIndicator()
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.opening_book), style = MaterialTheme.typography.bodyMedium)
            } else {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.width(220.dp).height(8.dp).clip(RoundedCornerShape(4.dp)),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.loading_percent, (progress * 100).roundToInt()),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.first_open_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun ErrorView(notFound: Boolean, onRetry: () -> Unit, onBack: () -> Unit) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        IconButton(onClick = onBack, modifier = Modifier.statusBarsPadding().padding(4.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
        }
        Column(
            Modifier.align(Alignment.Center).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Outlined.ErrorOutline, null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(if (notFound) R.string.error_book_not_found else R.string.error_network),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(20.dp))
            if (notFound) {
                Button(onClick = onBack) { Text(stringResource(R.string.back)) }
            } else {
                Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
            }
        }
    }
}

@OptIn(FlowPreview::class, ExperimentalMaterial3Api::class)
@Composable
private fun PdfReader(
    title: String,
    doc: PdfDocument,
    startPage: Int,
    onPageChanged: (Int) -> Unit,
    onBack: () -> Unit,
) {
    val app = LocalContext.current.app
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = startPage)
    val zoom = rememberZoomState()
    val scope = rememberCoroutineScope()
    var barsVisible by rememberSaveable { mutableStateOf(true) }
    var barsTick by remember { mutableIntStateOf(0) }
    var showGoTo by remember { mutableStateOf(false) }
    var night by remember { mutableStateOf(app.settings.nightReading) }
    var showZoomHint by remember { mutableStateOf(!app.settings.zoomHintShown) }

    val currentPage by remember { derivedStateOf { listState.centerPage() } }

    LaunchedEffect(listState) {
        snapshotFlow { listState.centerPage() }
            .distinctUntilChanged()
            .debounce(400)
            .collect { onPageChanged(it) }
    }
    // Hide the bars automatically after a few seconds for a clean reading view.
    LaunchedEffect(barsVisible, barsTick, showGoTo) {
        if (barsVisible && !showGoTo) {
            delay(4000)
            barsVisible = false
        }
    }
    LaunchedEffect(showZoomHint) {
        if (showZoomHint) {
            delay(3500)
            showZoomHint = false
            app.settings.zoomHintShown = true
        }
    }

    val density = LocalDensity.current
    val screenWidthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() }
    // Render a bit sharper than the screen so zoomed text stays readable.
    val renderWidth = (screenWidthPx * 1.4f).toInt().coerceIn(600, 1800)

    val invert = remember {
        ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    -0.9f, 0f, 0f, 0f, 235f,
                    0f, -0.9f, 0f, 0f, 235f,
                    0f, 0f, -0.9f, 0f, 235f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }

    Box(Modifier.fillMaxSize()) {
        ZoomableBox(state = zoom, onTap = { barsVisible = !barsVisible }) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(count = doc.pageCount, key = { it }) { index ->
                    PdfPage(doc, index, renderWidth, if (night) invert else null)
                }
            }
        }

        // Top bar
        AnimatedVisibility(
            visible = barsVisible,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f), shadowElevation = 4.dp) {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            stringResource(R.string.page_of, currentPage + 1, doc.pageCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (zoom.isZoomed) {
                        IconButton(onClick = { zoom.reset() }) {
                            Icon(Icons.Filled.ZoomOutMap, stringResource(R.string.reset_zoom))
                        }
                    }
                    IconButton(onClick = {
                        night = !night
                        app.settings.nightReading = night
                    }) {
                        Icon(
                            if (night) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                            stringResource(if (night) R.string.day_mode else R.string.night_mode),
                        )
                    }
                    IconButton(onClick = { showGoTo = true }) {
                        Icon(Icons.Filled.Numbers, stringResource(R.string.go_to_page))
                    }
                }
            }
        }

        // Bottom page slider
        AnimatedVisibility(
            visible = barsVisible && doc.pageCount > 1,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            var dragging by remember { mutableStateOf(false) }
            var sliderValue by remember { mutableFloatStateOf(0f) }
            val shownPage = if (dragging) sliderValue.roundToInt() else currentPage
            Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f), shadowElevation = 4.dp) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.page_short, shownPage + 1, doc.pageCount),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.width(84.dp),
                    )
                    Slider(
                        value = if (dragging) sliderValue else currentPage.toFloat(),
                        onValueChange = {
                            dragging = true
                            sliderValue = it
                            barsVisible = true
                            barsTick++
                        },
                        onValueChangeFinished = {
                            val target = sliderValue.roundToInt()
                            dragging = false
                            scope.launch { listState.scrollToItem(target) }
                        },
                        valueRange = 0f..(doc.pageCount - 1).toFloat(),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showZoomHint,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Surface(shape = RoundedCornerShape(16.dp), color = Color.Black.copy(alpha = 0.7f)) {
                Text(
                    stringResource(R.string.zoom_hint),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
            }
        }
    }

    if (showGoTo) {
        GoToPageDialog(
            pageCount = doc.pageCount,
            onDismiss = { showGoTo = false },
            onGo = { page ->
                showGoTo = false
                zoom.reset()
                scope.launch { listState.scrollToItem(page) }
            },
        )
    }
}

private tailrec fun android.content.Context.findActivity(): Activity = when (this) {
    is Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> error("No activity")
}

/** Page whose area is in the middle of the screen. */
private fun LazyListState.centerPage(): Int {
    val info = layoutInfo
    val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
    return info.visibleItemsInfo.firstOrNull { it.offset <= center && it.offset + it.size >= center }?.index
        ?: firstVisibleItemIndex
}

@Composable
private fun PdfPage(doc: PdfDocument, index: Int, width: Int, filter: ColorFilter?) {
    var bitmap by remember(index, width) { mutableStateOf(doc.cachedBitmap(index, width)) }
    LaunchedEffect(index, width) {
        if (bitmap == null) bitmap = runCatching { doc.render(index, width) }.getOrNull()
    }
    val bmp = bitmap
    val aspect = if (bmp != null) bmp.width.toFloat() / bmp.height else doc.aspectOf(index)
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(aspect.coerceIn(0.2f, 5f))
            .background(if (filter != null) Color(0xFF1E1E1E) else Color.White),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) {
            Image(
                bitmap = remember(bmp) { bmp.asImageBitmap() },
                contentDescription = null,
                contentScale = ContentScale.FillWidth,
                filterQuality = FilterQuality.High,
                colorFilter = filter,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                Spacer(Modifier.height(8.dp))
                Text("${index + 1}", color = Color.Gray)
            }
        }
    }
}

@Composable
private fun GoToPageDialog(pageCount: Int, onDismiss: () -> Unit, onGo: (Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    fun submit() {
        val n = text.trim().toIntOrNull()
        if (n == null || n !in 1..pageCount) error = true else onGo(n - 1)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.go_to_page)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { v -> text = v.filter { it.isDigit() }.take(6); error = false },
                label = { Text(stringResource(R.string.enter_page, pageCount)) },
                isError = error,
                supportingText = if (error) {
                    { Text(stringResource(R.string.invalid_page, pageCount)) }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                keyboardActions = KeyboardActions(onDone = { submit() }),
            )
        },
        confirmButton = { TextButton(onClick = { submit() }) { Text(stringResource(R.string.go)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
