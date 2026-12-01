package com.inaam.novels.ui.home

import android.os.SystemClock
import android.text.format.DateUtils
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import com.inaam.novels.AppConfig
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Badge
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inaam.novels.R
import com.inaam.novels.ads.BannerAd
import com.inaam.novels.app
import com.inaam.novels.data.Book
import com.inaam.novels.data.ReadingProgress
import com.inaam.novels.ui.components.BookCover
import com.inaam.novels.ui.theme.Emerald
import com.inaam.novels.ui.theme.EmeraldDark
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(onOpenBook: (Book) -> Unit, onOpenAdmin: () -> Unit = {}) {
    val context = LocalContext.current
    val app = context.app
    val catalog by app.catalog.state.collectAsState()
    val progress by app.progress.all.collectAsState()
    val adsReady by app.ads.sdkReady.collectAsState()
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }

    // Fetch the latest list in the background (the saved list shows instantly).
    LaunchedEffect(Unit) {
        if (!catalog.loadedFromNetwork) app.catalog.refresh()
    }

    val books = remember(catalog.books, query) { catalog.books.filter { it.matches(query) } }
    val recent = remember(progress, query) {
        progress.values.sortedByDescending { it.lastReadAt }.filter { it.book.matches(query) }
    }
    val pager = rememberPagerState(pageCount = { 2 })

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Header(
            query = query,
            onQueryChange = { query = it },
            onSecretTaps = onOpenAdmin,
            onSwitchLanguage = {
                app.setLanguage(if (app.settings.language == "ur") "en" else "ur")
            },
        )

        PrimaryTabRow(
            selectedTabIndex = pager.currentPage,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            TabItem(
                selected = pager.currentPage == 0,
                label = stringResource(R.string.tab_books),
                icon = Icons.AutoMirrored.Outlined.MenuBook,
                count = books.size,
                onClick = { scope.launch { pager.animateScrollToPage(0) } },
            )
            TabItem(
                selected = pager.currentPage == 1,
                label = stringResource(R.string.tab_recent),
                icon = Icons.Outlined.History,
                count = recent.size,
                onClick = { scope.launch { pager.animateScrollToPage(1) } },
            )
        }

        HorizontalPager(
            state = pager,
            modifier = Modifier.weight(1f),
            beyondViewportPageCount = 1,
        ) { page ->
            PullToRefreshBox(
                isRefreshing = catalog.isRefreshing,
                onRefresh = { scope.launch { app.catalog.refresh() } },
                modifier = Modifier.fillMaxSize(),
            ) {
                if (page == 0) {
                    BooksTab(
                        books = books,
                        progress = progress,
                        query = query,
                        error = catalog.error,
                        isRefreshing = catalog.isRefreshing,
                        onRetry = { scope.launch { app.catalog.refresh() } },
                        onOpen = onOpenBook,
                    )
                } else {
                    RecentTab(
                        items = recent,
                        query = query,
                        onOpen = { onOpenBook(it.book) },
                        onRemove = { app.progress.remove(it.bookId) },
                    )
                }
            }
        }

        if (adsReady) BannerAd() else Spacer(Modifier.navigationBarsPadding())
    }
}

@Composable
private fun Header(
    query: String,
    onQueryChange: (String) -> Unit,
    onSecretTaps: () -> Unit,
    onSwitchLanguage: () -> Unit,
) {
    val focus = LocalFocusManager.current
    // Hidden door for the owner: tap the app name 5 times quickly.
    var taps by remember { mutableIntStateOf(0) }
    var lastTap by remember { mutableLongStateOf(0L) }
    val noRipple = remember { MutableInteractionSource() }
    Box(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(EmeraldDark, Emerald)))
            .statusBarsPadding()
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 14.dp),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.app_title),
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(interactionSource = noRipple, indication = null) {
                            val now = SystemClock.uptimeMillis()
                            taps = if (now - lastTap < 1500) taps + 1 else 1
                            lastTap = now
                            if (taps >= AppConfig.ADMIN_TAPS) {
                                taps = 0
                                onSecretTaps()
                            }
                        },
                )
                TextButton(onClick = onSwitchLanguage) {
                    Icon(
                        Icons.Filled.Translate,
                        contentDescription = stringResource(R.string.language_switch_desc),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.language_switch),
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            TextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Filled.Close, stringResource(R.string.clear_search))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 8.dp)
                    .shadow(2.dp, RoundedCornerShape(28.dp)),
            )
        }
    }
}

@Composable
private fun TabItem(selected: Boolean, label: String, icon: ImageVector, count: Int, onClick: () -> Unit) {
    Tab(
        selected = selected,
        onClick = onClick,
        selectedContentColor = MaterialTheme.colorScheme.primary,
        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Row(
            Modifier.padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
            if (count > 0) {
                Spacer(Modifier.width(6.dp))
                Badge(
                    containerColor = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (selected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                ) { Text("$count") }
            }
        }
    }
}

@Composable
private fun BooksTab(
    books: List<Book>,
    progress: Map<String, ReadingProgress>,
    query: String,
    error: Boolean,
    isRefreshing: Boolean,
    onRetry: () -> Unit,
    onOpen: (Book) -> Unit,
) {
    when {
        books.isEmpty() && query.isNotBlank() -> EmptyState(
            Icons.Outlined.SearchOff,
            stringResource(R.string.no_results, query),
        )
        books.isEmpty() && error -> EmptyState(
            Icons.Outlined.CloudOff,
            stringResource(R.string.error_network),
            action = stringResource(R.string.retry),
            onAction = onRetry,
        )
        books.isEmpty() && !isRefreshing -> EmptyState(
            Icons.AutoMirrored.Outlined.MenuBook,
            stringResource(R.string.no_books),
            action = stringResource(R.string.refresh),
            onAction = onRetry,
        )
        else -> LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 108.dp),
            contentPadding = PaddingValues(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (error) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.CloudOff, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(R.string.offline_showing_saved),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
                        }
                    }
                }
            }
            items(books, key = { it.id }) { book ->
                BookGridItem(book, progress[book.id], onClick = { onOpen(book) })
            }
        }
    }
}

@Composable
private fun BookGridItem(book: Book, progress: ReadingProgress?, onClick: () -> Unit) {
    Column(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Box {
            BookCover(
                book,
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.68f)
                    .shadow(6.dp, RoundedCornerShape(10.dp))
                    .clip(RoundedCornerShape(10.dp)),
            )
            if (book.isNew) {
                Surface(
                    color = MaterialTheme.colorScheme.secondary,
                    shape = RoundedCornerShape(bottomEnd = 10.dp, topStart = 10.dp),
                    modifier = Modifier.align(Alignment.TopStart),
                ) {
                    Text(
                        stringResource(R.string.new_badge),
                        color = MaterialTheme.colorScheme.onSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            if (progress != null && progress.pageCount > 0) {
                LinearProgressIndicator(
                    progress = { progress.percent / 100f },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(8.dp)
                        .height(4.dp)
                        .clip(CircleShape),
                    color = MaterialTheme.colorScheme.secondary,
                    trackColor = Color.White.copy(alpha = 0.5f),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            book.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        if (book.author.isNotBlank()) {
            Text(
                book.author,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

@Composable
private fun RecentTab(
    items: List<ReadingProgress>,
    query: String,
    onOpen: (ReadingProgress) -> Unit,
    onRemove: (ReadingProgress) -> Unit,
) {
    if (items.isEmpty()) {
        if (query.isNotBlank()) {
            EmptyState(Icons.Outlined.SearchOff, stringResource(R.string.no_results, query))
        } else {
            EmptyState(
                Icons.Outlined.History,
                stringResource(R.string.no_recent),
                subtitle = stringResource(R.string.no_recent_hint),
            )
        }
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(items, key = { it.bookId }) { p -> RecentRow(p, onOpen, onRemove) }
    }
}

@Composable
private fun RecentRow(
    p: ReadingProgress,
    onOpen: (ReadingProgress) -> Unit,
    onRemove: (ReadingProgress) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth().clickable { onOpen(p) },
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            BookCover(
                p.book,
                Modifier
                    .width(64.dp)
                    .aspectRatio(0.68f)
                    .clip(RoundedCornerShape(8.dp)),
                titleSize = 9.sp,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    p.book.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (p.book.author.isNotBlank()) {
                    Text(
                        p.book.author,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { p.percent / 100f },
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.page_of, p.page + 1, p.pageCount.coerceAtLeast(p.page + 1)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "  •  " + DateUtils.getRelativeTimeSpanString(
                            p.lastReadAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(
                        onClick = { onOpen(p) },
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
                    ) {
                        Text(stringResource(R.string.continue_reading))
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { onRemove(p) }) {
                        Icon(
                            Icons.Filled.Close,
                            stringResource(R.string.remove_recent),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    // Scrollable so pull-to-refresh also works on empty screens.
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(32.dp)) {
        item {
            Column(
                Modifier.fillMaxWidth().padding(top = 64.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        icon, null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(40.dp),
                    )
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                if (action != null && onAction != null) {
                    Spacer(Modifier.height(18.dp))
                    FilledTonalButton(onClick = onAction) { Text(action) }
                }
            }
        }
    }
}
