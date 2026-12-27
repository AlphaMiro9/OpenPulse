package app.openpulse.ui.screen.videos

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.eygraber.uri.Uri
import app.openpulse.domain.data.model.pulse.PulseChannelRef
import app.openpulse.domain.data.model.pulse.PulseExplore
import app.openpulse.domain.data.model.pulse.PulseSearchFilter
import app.openpulse.domain.data.model.pulse.PulseVideo
import app.openpulse.expect.ui.DesktopMiniPlayerClearance
import app.openpulse.expect.ui.PlatformBackdrop
import app.openpulse.expect.ui.VerticalScrollBar
import app.openpulse.expect.ui.fileSaverResult
import app.openpulse.expect.ui.filePickerResult
import app.openpulse.expect.ui.layerBackdrop
import app.openpulse.expect.ui.rememberBackdrop
import app.openpulse.extension.mouseDragScroll
import app.openpulse.ui.component.CenterLoadingBox
import app.openpulse.ui.component.EndOfPage
import app.openpulse.ui.component.GlassBarButton
import app.openpulse.ui.component.GlassControlSize
import app.openpulse.ui.component.GlassDropdownMenu
import app.openpulse.ui.component.GlassRim
import app.openpulse.ui.component.GlassSearchField
import app.openpulse.ui.component.SearchTextField
import app.openpulse.ui.component.TopSearch
import app.openpulse.ui.component.liquidGlass
import app.openpulse.ui.icon.ArrowBackIosNew
import app.openpulse.ui.icon.KeyboardArrowDown
import app.openpulse.ui.icon.MoreVert
import app.openpulse.ui.icon.Refresh
import app.openpulse.ui.icon.Search
import app.openpulse.ui.icon.SimpIcons
import app.openpulse.ui.navigation.destination.videos.VideoChannelDestination
import app.openpulse.ui.theme.LocalLiquidGlassEnabled
import app.openpulse.ui.theme.typo
import app.openpulse.viewModel.VideoListState
import app.openpulse.viewModel.VideosTab
import app.openpulse.viewModel.VideosViewModel
import app.openpulse.viewModel.formatDuration
import kotlinx.coroutines.Dispatchers
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import openpulse.composeapp.generated.resources.Res
import openpulse.composeapp.generated.resources.app_icon
import openpulse.composeapp.generated.resources.op_add_watch_later
import openpulse.composeapp.generated.resources.op_back
import openpulse.composeapp.generated.resources.op_clear_history
import openpulse.composeapp.generated.resources.op_date_any
import openpulse.composeapp.generated.resources.op_date_day
import openpulse.composeapp.generated.resources.op_date_hour
import openpulse.composeapp.generated.resources.op_date_month
import openpulse.composeapp.generated.resources.op_date_week
import openpulse.composeapp.generated.resources.op_date_year
import openpulse.composeapp.generated.resources.op_duration
import openpulse.composeapp.generated.resources.op_duration_any
import openpulse.composeapp.generated.resources.op_duration_long
import openpulse.composeapp.generated.resources.op_duration_medium
import openpulse.composeapp.generated.resources.op_duration_short
import openpulse.composeapp.generated.resources.op_empty_feed
import openpulse.composeapp.generated.resources.op_empty_history
import openpulse.composeapp.generated.resources.op_empty_subscriptions
import openpulse.composeapp.generated.resources.op_empty_watch_later
import openpulse.composeapp.generated.resources.op_error
import openpulse.composeapp.generated.resources.op_explore_empty
import openpulse.composeapp.generated.resources.op_explore_gaming
import openpulse.composeapp.generated.resources.op_explore_live
import openpulse.composeapp.generated.resources.op_explore_movies
import openpulse.composeapp.generated.resources.op_explore_music
import openpulse.composeapp.generated.resources.op_explore_podcasts
import openpulse.composeapp.generated.resources.op_export_subscriptions
import openpulse.composeapp.generated.resources.op_feed
import openpulse.composeapp.generated.resources.op_import_subscriptions
import openpulse.composeapp.generated.resources.op_listen_audio
import openpulse.composeapp.generated.resources.op_live
import openpulse.composeapp.generated.resources.op_remove_watch_later
import openpulse.composeapp.generated.resources.op_retry
import openpulse.composeapp.generated.resources.op_search_videos
import openpulse.composeapp.generated.resources.op_sort
import openpulse.composeapp.generated.resources.op_sort_date
import openpulse.composeapp.generated.resources.op_sort_relevance
import openpulse.composeapp.generated.resources.op_sort_views
import openpulse.composeapp.generated.resources.op_subscriptions
import openpulse.composeapp.generated.resources.op_upload_date
import openpulse.composeapp.generated.resources.op_views
import openpulse.composeapp.generated.resources.op_watch_history
import openpulse.composeapp.generated.resources.op_watch_later
import openpulse.composeapp.generated.resources.reload
import openpulse.composeapp.generated.resources.videos

/** YouTube's red, used for the LIVE badge. */
internal val YouTubeRed = Color(0xFFFF0033)

/** Below this width the page is a phone: one column, thumbnails edge to edge, like the YouTube app. */
private val PhoneMaxWidth = 600.dp

/**
 * OpenPulse's video section, laid out like YouTube and FreeTube rather than like the music part: a solid
 * top bar with the logo, search and refresh, one row of category chips, and a feed of large thumbnails
 * with the channel's initial beside each title. Phones get a single edge-to-edge column, wider windows a
 * grid of rounded thumbnails.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideosScreen(
    innerPadding: PaddingValues,
    navController: NavController,
    viewModel: VideosViewModel = koinViewModel(),
) {
    val tab by viewModel.tab.collectAsStateWithLifecycle()
    val feed by viewModel.feed.collectAsStateWithLifecycle()
    val search by viewModel.search.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val exploreKind by viewModel.exploreKind.collectAsStateWithLifecycle()
    val explore by viewModel.explore.collectAsStateWithLifecycle()
    val watchLater by viewModel.watchLater.collectAsStateWithLifecycle()
    val watchLaterIds by viewModel.watchLaterIds.collectAsStateWithLifecycle()
    val laterActions = WatchLaterActions(watchLaterIds, viewModel::toggleWatchLater)

    val gridState = rememberLazyGridState()
    val pullState = rememberPullToRefreshState()
    // The search bar is open while results show, or after the search icon was tapped.
    var searchOpen by remember { mutableStateOf(false) }
    val searching = searchOpen || tab == VideosTab.SEARCH

    val importLauncher = filePickerResult { uri -> uri?.let { viewModel.importSubscriptions(Uri.parse(it)) } }
    val exportLauncher =
        fileSaverResult(fileName = "openpulse-subscriptions.db", mimeType = "application/octet-stream") { uri ->
            uri?.let { viewModel.exportSubscriptions(Uri.parse(it)) }
        }

    LaunchedEffect(Unit) { viewModel.ensureFeed() }

    // Endless scrolling through search results.
    LaunchedEffect(gridState, tab) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last ->
                if (tab == VideosTab.SEARCH && last >= gridState.layoutInfo.totalItemsCount - 6) viewModel.loadMoreSearch()
            }
    }
    // A new list starts at its top, as on YouTube.
    LaunchedEffect(tab, exploreKind) { gridState.scrollToItem(0) }

    val openChannel: (String) -> Unit = { id -> navController.navigate(VideoChannelDestination(id)) }
    val refreshing =
        when (tab) {
            VideosTab.FEED -> feed.loading && feed.items.isNotEmpty()
            VideosTab.EXPLORE -> explore.loading && explore.items.isNotEmpty()
            VideosTab.SEARCH -> search.loading && search.items.isNotEmpty() && search.nextPage == null
            else -> false
        }
    val refresh: () -> Unit = {
        when (tab) {
            VideosTab.FEED -> viewModel.refreshFeed()
            VideosTab.EXPLORE -> viewModel.loadExplore()
            VideosTab.SEARCH -> viewModel.search()
            else -> Unit
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val desktopBar by TopSearch.shown
        // The bar and the chips stand on the page's plain ground, which is all their glass refracts.
        val backdrop = rememberBackdrop(MaterialTheme.colorScheme.background)
        Box {
            if (LocalLiquidGlassEnabled.current) Box(Modifier.matchParentSize().layerBackdrop(backdrop))
            Column {
                val closeSearch = {
                    searchOpen = false
                    if (tab == VideosTab.SEARCH) viewModel.selectTab(VideosTab.FEED)
                }
                if (desktopBar) {
                    VideosDesktopBar(
                        backdrop = backdrop,
                        query = query,
                        onQuery = viewModel::setQuery,
                        onSearch = { if (query.isNotBlank()) viewModel.search() },
                        onClear = {
                            viewModel.setQuery("")
                            closeSearch()
                        },
                        canGoBack = tab == VideosTab.SEARCH || navController.previousBackStackEntry != null,
                        onBack = { if (tab == VideosTab.SEARCH) closeSearch() else navController.navigateUp() },
                        onRefresh = refresh,
                    )
                } else {
                    VideosTopBar(
                        searching = searching,
                        query = query,
                        onQuery = viewModel::setQuery,
                        onOpenSearch = { searchOpen = true },
                        onCloseSearch = closeSearch,
                        onSearch = {
                            searchOpen = false
                            viewModel.search()
                        },
                        onRefresh = refresh,
                    )
                }
                if (tab == VideosTab.SEARCH) {
                    SearchFilterRow(backdrop, filter, viewModel::setFilter)
                } else if (!searching) {
                    CategoryRow(
                        backdrop = backdrop,
                        tab = tab,
                        exploreKind = exploreKind,
                        onTab = viewModel::selectTab,
                        onExplore = { kind ->
                            viewModel.selectTab(VideosTab.EXPLORE)
                            viewModel.selectExplore(kind)
                        },
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f))

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val phone = maxWidth < PhoneMaxWidth
            val side: Dp = if (phone) 0.dp else 16.dp
            PullToRefreshBox(
                modifier = Modifier.fillMaxSize(),
                state = pullState,
                isRefreshing = refreshing,
                onRefresh = refresh,
            ) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = if (phone) GridCells.Fixed(1) else GridCells.Adaptive(minSize = 300.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding =
                        PaddingValues(
                            start = side,
                            end = side,
                            top = 12.dp,
                            bottom = innerPadding.calculateBottomPadding() + DesktopMiniPlayerClearance,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(if (phone) 20.dp else 28.dp),
                ) {
                    message?.let { text ->
                        fullLine {
                            Text(
                                text,
                                style = typo().bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable { viewModel.messageShown() }.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                    }
                    when (tab) {
                        VideosTab.FEED ->
                            videoList(
                                state = feed,
                                empty = Res.string.op_empty_feed,
                                onRetry = viewModel::refreshFeed,
                                onPlay = { v, audio -> viewModel.play(v, feed.items, "Feed", audio) },
                                onChannel = openChannel,
                                later = laterActions,
                                edgeToEdge = phone,
                            )

                        VideosTab.SEARCH ->
                            videoList(
                                state = search,
                                empty = null,
                                onRetry = { viewModel.search() },
                                onPlay = { v, audio -> viewModel.play(v, search.items, "\"$query\"", audio) },
                                onChannel = openChannel,
                                later = laterActions,
                                edgeToEdge = phone,
                            )

                        VideosTab.EXPLORE ->
                            videoList(
                                state = explore,
                                empty = Res.string.op_explore_empty,
                                onRetry = viewModel::loadExplore,
                                onPlay = { v, audio -> viewModel.play(v, explore.items, "Explore", audio) },
                                onChannel = openChannel,
                                later = laterActions,
                                edgeToEdge = phone,
                            )

                        VideosTab.WATCH_LATER -> {
                            sectionHeader(Res.string.op_watch_later)
                            videoList(
                                state = VideoListState(items = watchLater),
                                empty = Res.string.op_empty_watch_later,
                                onRetry = {},
                                onPlay = { v, audio -> viewModel.play(v, watchLater, "Watch later", audio) },
                                onChannel = openChannel,
                                later = laterActions,
                                edgeToEdge = phone,
                            )
                        }

                        VideosTab.HISTORY -> {
                            fullLine {
                                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    SectionHeader(stringResource(Res.string.op_watch_history), Modifier.weight(1f))
                                    if (history.isNotEmpty()) {
                                        TextButton(onClick = viewModel::clearHistory) {
                                            Text(stringResource(Res.string.op_clear_history), style = typo().labelMedium)
                                        }
                                    }
                                }
                            }
                            videoList(
                                state = VideoListState(items = history),
                                empty = Res.string.op_empty_history,
                                onRetry = {},
                                onPlay = { v, audio -> viewModel.play(v, history, "History", audio) },
                                onChannel = openChannel,
                                later = laterActions,
                                edgeToEdge = phone,
                            )
                        }

                        VideosTab.CHANNELS -> {
                            fullLine {
                                Column(Modifier.padding(horizontal = 16.dp)) {
                                    SectionHeader(stringResource(Res.string.op_subscriptions))
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        YouTubeChip(stringResource(Res.string.op_import_subscriptions), selected = false) { importLauncher.launch() }
                                        if (subscriptions.isNotEmpty()) {
                                            YouTubeChip(stringResource(Res.string.op_export_subscriptions), selected = false) { exportLauncher.launch() }
                                        }
                                    }
                                }
                            }
                            if (subscriptions.isEmpty()) {
                                fullLine { EmptyHint(stringResource(Res.string.op_empty_subscriptions)) }
                            }
                            items(subscriptions, key = { "ch_" + it.id }) { ch ->
                                ChannelRow(ch) { openChannel(ch.id) }
                            }
                        }
                    }
                    fullLine { EndOfPage(withoutCredit = true) }
                }
            }
            VerticalScrollBar(
                scrollState = gridState,
                modifier = Modifier.padding(bottom = DesktopMiniPlayerClearance),
            )
        }
    }
}

/** YouTube's top bar: logo and title, or the search field with a back arrow while searching. */
@Composable
private fun VideosTopBar(
    searching: Boolean,
    query: String,
    onQuery: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onSearch: () -> Unit,
    onRefresh: () -> Unit,
) {
    val focus = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        Spacer(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars))
        Row(
            Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (searching) {
                IconButton(onClick = {
                    focus.clearFocus(force = true)
                    onCloseSearch()
                }) {
                    Icon(SimpIcons.ArrowBackIosNew, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground)
                }
                SearchTextField(
                    query = query,
                    onQueryChange = onQuery,
                    placeholder = stringResource(Res.string.op_search_videos),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f).padding(end = 8.dp).focusRequester(focusRequester),
                    onSearch = {
                        focus.clearFocus(force = true)
                        onSearch()
                    },
                )
                // Opening the search bar puts the cursor straight into the field, as YouTube does.
                LaunchedEffect(Unit) { if (query.isBlank()) runCatching { focusRequester.requestFocus() } }
            } else {
                Spacer(Modifier.width(8.dp))
                PlayLogo()
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(Res.string.videos),
                    style = typo().titleLarge,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onRefresh) {
                    Icon(SimpIcons.Refresh, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground)
                }
                IconButton(onClick = onOpenSearch) {
                    Icon(SimpIcons.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground)
                }
            }
        }
    }
}

/**
 * The Desktop bar, as on YouTube: logo and title on the left, the search in the middle, refresh on the
 * right. The sides are equally wide, so the search stays centred; a narrow bar drops logo and title.
 */
@Composable
private fun VideosDesktopBar(
    backdrop: PlatformBackdrop,
    query: String,
    onQuery: (String) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit,
    canGoBack: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
) {
    val focus = LocalFocusManager.current
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) {
        val showTitle = maxWidth >= 620.dp
        val side = if (showTitle) 176.dp else GlassControlSize
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.width(side), verticalAlignment = Alignment.CenterVertically) {
                GlassBarButton(backdrop, SimpIcons.ArrowBackIosNew, stringResource(Res.string.op_back), enabled = canGoBack, iconSize = 18.dp) {
                    focus.clearFocus()
                    onBack()
                }
                if (showTitle) {
                    Spacer(Modifier.width(12.dp))
                    PlayLogo()
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(Res.string.videos),
                        style = typo().titleLarge,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                    )
                }
            }
            Box(Modifier.weight(1f).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                GlassSearchField(
                    backdrop = backdrop,
                    text = query,
                    onTextChange = onQuery,
                    hint = stringResource(Res.string.op_search_videos),
                    onSearch = {
                        focus.clearFocus()
                        onSearch()
                    },
                    onClear = onClear,
                    modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                )
            }
            Box(Modifier.width(side), contentAlignment = Alignment.CenterEnd) {
                GlassBarButton(backdrop, SimpIcons.Refresh, stringResource(Res.string.reload), onClick = onRefresh)
            }
        }
    }
}

/** The OpenPulse logo at the start of the bar, where YouTube shows its own. */
@Composable
private fun PlayLogo() {
    Image(
        painter = painterResource(Res.drawable.app_icon),
        contentDescription = null,
        modifier = Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)),
    )
}

/** One row of categories, YouTube's chip bar: subscriptions, the trending lists, and your own lists. */
@Composable
private fun CategoryRow(
    backdrop: PlatformBackdrop,
    tab: VideosTab,
    exploreKind: PulseExplore,
    onTab: (VideosTab) -> Unit,
    onExplore: (PulseExplore) -> Unit,
) {
    val scroll = rememberScrollState()
    val exploreLabels =
        listOf(
            PulseExplore.LIVE to Res.string.op_explore_live,
            PulseExplore.GAMING to Res.string.op_explore_gaming,
            PulseExplore.PODCASTS to Res.string.op_explore_podcasts,
            PulseExplore.MUSIC to Res.string.op_explore_music,
            PulseExplore.MOVIES to Res.string.op_explore_movies,
        )
    Row(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .mouseDragScroll(scroll)
            .horizontalScroll(scroll)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        YouTubeChip(stringResource(Res.string.op_feed), selected = tab == VideosTab.FEED, backdrop = backdrop) { onTab(VideosTab.FEED) }
        exploreLabels.forEach { (kind, label) ->
            YouTubeChip(stringResource(label), selected = tab == VideosTab.EXPLORE && exploreKind == kind, backdrop = backdrop) { onExplore(kind) }
        }
        Box(Modifier.width(1.dp).height(24.dp).background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.2f)))
        YouTubeChip(stringResource(Res.string.op_subscriptions), selected = tab == VideosTab.CHANNELS, backdrop = backdrop) { onTab(VideosTab.CHANNELS) }
        YouTubeChip(stringResource(Res.string.op_watch_later), selected = tab == VideosTab.WATCH_LATER, backdrop = backdrop) { onTab(VideosTab.WATCH_LATER) }
        YouTubeChip(stringResource(Res.string.op_watch_history), selected = tab == VideosTab.HISTORY, backdrop = backdrop) { onTab(VideosTab.HISTORY) }
    }
}

/** YouTube's chip: a small rounded rectangle, light when selected, glass or plain grey otherwise. */
@Composable
internal fun YouTubeChip(
    text: String,
    selected: Boolean,
    trailingArrow: Boolean = false,
    backdrop: PlatformBackdrop? = null,
    onClick: () -> Unit,
) {
    val bg = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.1f)
    val fg = if (selected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onBackground
    val shape = RoundedCornerShape(8.dp)
    val glass = backdrop?.takeIf { !selected && LocalLiquidGlassEnabled.current }
    Row(
        Modifier
            .height(32.dp)
            .then(if (glass != null) Modifier.liquidGlass(glass, shape, highlight = GlassRim) else Modifier)
            .clip(shape)
            .then(if (glass != null) Modifier else Modifier.background(bg))
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = if (trailingArrow) 6.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = typo().labelMedium, fontWeight = FontWeight.Medium, color = fg, maxLines = 1)
        if (trailingArrow) {
            Icon(SimpIcons.KeyboardArrowDown, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
        }
    }
}

/** YouTube's search filters as chips with a drop-down each: sort, upload date, length. */
@Composable
private fun SearchFilterRow(
    backdrop: PlatformBackdrop,
    filter: PulseSearchFilter,
    onFilter: (PulseSearchFilter) -> Unit,
) {
    val sorts = PulseSearchFilter.Sort.entries
    val dates = PulseSearchFilter.UploadDate.entries
    val durations = PulseSearchFilter.Duration.entries
    val sortLabels = listOf(Res.string.op_sort_relevance, Res.string.op_sort_date, Res.string.op_sort_views)
    val dateLabels =
        listOf(Res.string.op_date_any, Res.string.op_date_hour, Res.string.op_date_day, Res.string.op_date_week, Res.string.op_date_month, Res.string.op_date_year)
    val durationLabels = listOf(Res.string.op_duration_any, Res.string.op_duration_short, Res.string.op_duration_medium, Res.string.op_duration_long)
    val scroll = rememberScrollState()
    Row(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .mouseDragScroll(scroll)
            .horizontalScroll(scroll)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            backdrop = backdrop,
            title = Res.string.op_sort,
            labels = sortLabels,
            selected = sorts.indexOf(filter.sort),
            isDefault = filter.sort == PulseSearchFilter.Sort.RELEVANCE,
        ) { onFilter(filter.copy(sort = sorts[it])) }
        FilterChip(
            backdrop = backdrop,
            title = Res.string.op_upload_date,
            labels = dateLabels,
            selected = dates.indexOf(filter.uploadDate),
            isDefault = filter.uploadDate == PulseSearchFilter.UploadDate.ANY,
        ) { onFilter(filter.copy(uploadDate = dates[it])) }
        FilterChip(
            backdrop = backdrop,
            title = Res.string.op_duration,
            labels = durationLabels,
            selected = durations.indexOf(filter.duration),
            isDefault = filter.duration == PulseSearchFilter.Duration.ANY,
        ) { onFilter(filter.copy(duration = durations[it])) }
    }
}

/** A chip that shows its current choice (or its title while unchanged) and opens a list to pick from. */
@Composable
private fun FilterChip(
    backdrop: PlatformBackdrop,
    title: StringResource,
    labels: List<StringResource>,
    selected: Int,
    isDefault: Boolean,
    onSelect: (Int) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        YouTubeChip(
            text = if (isDefault) stringResource(title) else stringResource(labels[selected]),
            selected = !isDefault,
            trailingArrow = true,
            backdrop = backdrop,
        ) { open = true }
        GlassDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            labels.forEachIndexed { i, label ->
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(label),
                            style = typo().labelMedium,
                            fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        open = false
                        onSelect(i)
                    },
                )
            }
        }
    }
}

private fun LazyGridScope.fullLine(content: @Composable () -> Unit) {
    item(span = { GridItemSpan(maxLineSpan) }) { content() }
}

private fun LazyGridScope.sectionHeader(title: StringResource) {
    fullLine { SectionHeader(stringResource(title), Modifier.padding(horizontal = 16.dp)) }
}

@Composable
private fun SectionHeader(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        style = typo().titleLarge,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = modifier,
    )
}

private fun LazyGridScope.videoList(
    state: VideoListState,
    empty: StringResource?,
    onRetry: () -> Unit,
    onPlay: (PulseVideo, Boolean) -> Unit,
    onChannel: (String) -> Unit,
    later: WatchLaterActions? = null,
    edgeToEdge: Boolean = false,
) {
    if (state.items.isEmpty() && !state.loading && state.error == null && empty != null) {
        fullLine { EmptyHint(stringResource(empty)) }
    }
    items(state.items, key = { it.id }) { video ->
        VideoCard(
            video,
            onPlay = { audio -> onPlay(video, audio) },
            onChannel = onChannel,
            savedForLater = later?.let { video.id in it.ids },
            onToggleLater = later?.let { l -> { l.toggle(video) } },
            edgeToEdge = edgeToEdge,
        )
    }
    if (state.loading) {
        fullLine { CenterLoadingBox(Modifier.fillMaxWidth().height(160.dp)) }
    }
    state.error?.let { error ->
        fullLine {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    stringResource(Res.string.op_error, error),
                    style = typo().bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
                TextButton(onClick = onRetry) { Text(stringResource(Res.string.op_retry), style = typo().labelMedium) }
            }
        }
    }
}

/**
 * One video as YouTube shows it: the thumbnail with its length, then the channel's round initial, the
 * title in two lines and "channel · views · age" below, and a ⋮ menu. With [edgeToEdge] (phones) the
 * thumbnail runs to the screen edges without rounded corners.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoCard(
    video: PulseVideo,
    onPlay: (audioOnly: Boolean) -> Unit,
    onChannel: (String) -> Unit,
    savedForLater: Boolean? = null,
    onToggleLater: (() -> Unit)? = null,
    edgeToEdge: Boolean = false,
) {
    var menu by remember { mutableStateOf(false) }
    val thumbShape = if (edgeToEdge) RoundedCornerShape(0.dp) else RoundedCornerShape(12.dp)
    Column(
        Modifier.combinedClickable(onClick = { onPlay(false) }, onLongClick = { menu = true }),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(thumbShape)
                .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f)),
        ) {
            // Some lists link only the 480 px picture although an HD one exists. Very old videos have none:
            // that request fails and the linked picture stays.
            var hdMissing by remember(video.id) { mutableStateOf(false) }
            AsyncImage(
                model = if (hdMissing) video.thumbnail else video.thumbnail?.replace("/hqdefault.jpg", "/hq720.jpg"),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { hdMissing = true },
                modifier = Modifier.fillMaxSize(),
            )
            val badge = if (video.isLive) stringResource(Res.string.op_live) else formatDuration(video.durationSeconds)
            if (badge.isNotEmpty()) {
                Text(
                    badge,
                    style = typo().labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    modifier =
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (video.isLive) YouTubeRed else Color(0xCC000000))
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
        }
        Row(
            Modifier.padding(start = if (edgeToEdge) 12.dp else 0.dp, top = 12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            ChannelPicture(
                video.channelName,
                video.channelThumbnail,
                Modifier.clip(CircleShape).clickable(enabled = video.channelId != null) { video.channelId?.let(onChannel) },
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    video.title,
                    style = typo().titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                val meta =
                    listOfNotNull(
                        video.channelName.takeIf { it.isNotBlank() },
                        video.views?.let { stringResource(Res.string.op_views, compactCount(it)) },
                        uploadedAgo(video),
                    ).joinToString(" · ")
                Text(
                    meta,
                    style = typo().bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    // The small Poppins line cut off the stem of its first letter; a hair of start padding keeps it whole.
                    modifier = Modifier.padding(start = 1.dp),
                )
            }
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(36.dp)) {
                    Icon(SimpIcons.MoreVert, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(20.dp))
                }
                GlassDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.op_listen_audio), style = typo().labelSmall) },
                        onClick = {
                            menu = false
                            onPlay(true)
                        },
                    )
                    if (savedForLater != null && onToggleLater != null) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(if (savedForLater) Res.string.op_remove_watch_later else Res.string.op_add_watch_later),
                                    style = typo().labelSmall,
                                )
                            },
                            onClick = {
                                menu = false
                                onToggleLater()
                            },
                        )
                    }
                    video.channelId?.let { id ->
                        DropdownMenuItem(
                            text = { Text(video.channelName, style = typo().labelSmall) },
                            onClick = {
                                menu = false
                                onChannel(id)
                            },
                        )
                    }
                }
            }
        }
    }
}

/** The channel's round picture. Its first letter in a coloured circle shows while there is none. */
@Composable
internal fun ChannelPicture(
    name: String,
    thumbnail: String?,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
) {
    val palette =
        listOf(
            Color(0xFFE53935),
            Color(0xFF8E24AA),
            Color(0xFF3949AB),
            Color(0xFF039BE5),
            Color(0xFF00897B),
            Color(0xFF7CB342),
            Color(0xFFFB8C00),
            Color(0xFF6D4C41),
        )
    val color = palette[(name.hashCode() and Int.MAX_VALUE) % palette.size]
    Box(
        modifier.size(size).clip(CircleShape).background(color),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.trim().firstOrNull()?.uppercase() ?: "?",
            style = typo().labelMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
        if (thumbnail != null) {
            AsyncImage(
                model = thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** A followed channel: round picture and name, as in YouTube's channel list. */
@Composable
private fun ChannelRow(
    channel: PulseChannelRef,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelPicture(channel.name, channel.thumbnail, size = 48.dp)
        Spacer(Modifier.width(16.dp))
        Text(
            channel.name,
            style = typo().labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun EmptyHint(text: String) {
    Text(
        text,
        style = typo().bodyMedium,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp),
    )
}

/** Welche Videos in "Später ansehen" liegen, und wie man eines hinzufügt oder entfernt. */
class WatchLaterActions(
    val ids: Set<String>,
    val toggle: (PulseVideo) -> Unit,
)
