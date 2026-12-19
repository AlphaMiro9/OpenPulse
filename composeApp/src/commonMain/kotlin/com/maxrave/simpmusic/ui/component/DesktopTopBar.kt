package com.maxrave.simpmusic.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.currentBackStackEntryAsState
import com.maxrave.simpmusic.expect.ui.PlatformBackdrop
import com.maxrave.simpmusic.ui.icon.ArrowBackIosNew
import com.maxrave.simpmusic.ui.icon.Search
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.navigation.destination.home.AnalyticsDestination
import com.maxrave.simpmusic.ui.navigation.destination.home.HomeDestination
import com.maxrave.simpmusic.ui.navigation.destination.home.MusicDestination
import com.maxrave.simpmusic.ui.navigation.destination.home.SettingsDestination
import com.maxrave.simpmusic.ui.navigation.destination.library.LibraryDestination
import com.maxrave.simpmusic.ui.navigation.destination.search.SearchDestination
import com.maxrave.simpmusic.ui.navigation.destination.videos.VideosDestination
import com.maxrave.simpmusic.ui.screen.other.RECENT_SEARCHES_SHOWN
import com.maxrave.simpmusic.viewModel.RecentSearchStyle
import com.maxrave.simpmusic.viewModel.SearchViewModel
import kotlin.reflect.KClass
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.op_back
import simpmusic.composeapp.generated.resources.op_top_search_hint
import simpmusic.composeapp.generated.resources.search

/**
 * The text of the Desktop search, held outside the search page: the field sits in [DesktopTopBar],
 * the suggestions and results on the search page, and both have to see the same text and focus.
 */
object TopSearch {
    /** Whether the top bar is on screen. A window too narrow for it keeps the field on the search page. */
    val shown = mutableStateOf(false)
    val text = mutableStateOf("")
    val focused = mutableStateOf(false)
    val focusRequester = FocusRequester()

    /** Set by the search page while it is shown: runs a search for the text, as Enter does there. */
    var submit: ((String) -> Unit)? = null

    /** A search asked for before the search page is there; the page runs it as soon as it is. */
    var pending: String? = null

    /** Where each of [InlinePages] keeps room for the field, in pixels within the page. */
    internal val slots = mutableStateMapOf<KClass<*>, Rect>()
}

/** Pages whose own top row takes back and search in. On every other page they get a row above it. */
private val InlinePages = listOf(HomeDestination::class, MusicDestination::class, LibraryDestination::class)

/** Pages with a back button of their own, most with a search too, which a second row above would only repeat. */
private val OwnSearchPages = listOf(SettingsDestination::class, AnalyticsDestination::class, VideosDestination::class)

private val TopBarHeight = 56.dp
private val ControlSize = GlassControlSize
private val EdgePadding = 16.dp

/** Room an inline page leaves before its row's first item, which otherwise starts at 16dp. */
val TopBarBackWidth = ControlSize + 8.dp

/** Below this the field is only its round button; the search page then shows the whole field. */
private val MinFieldWidth = 160.dp

private class TopBarPage(
    val destination: KClass<*>,
) {
    var coordinates: LayoutCoordinates? = null
}

private val LocalTopBarPage = staticCompositionLocalOf<TopBarPage?> { null }

/** Wraps a Desktop page: leaves the bar's row free above it, unless the page takes the bar in or needs none. */
@Composable
fun DesktopTopBarPage(
    destination: KClass<*>,
    content: @Composable () -> Unit,
) {
    val shown by TopSearch.shown
    val page = remember(destination) { TopBarPage(destination) }
    Box(
        Modifier
            .fillMaxSize()
            .padding(top = if (shown && destination !in InlinePages && destination !in OwnSearchPages) TopBarHeight else 0.dp)
            .onPlaced { page.coordinates = it },
    ) {
        CompositionLocalProvider(LocalTopBarPage provides page, content = content)
    }
}

/** Marks the free space in an inline page's top row that the search field is drawn on. */
@Composable
fun Modifier.topSearchSlot(): Modifier {
    val page = LocalTopBarPage.current ?: return this
    DisposableEffect(page) { onDispose { TopSearch.slots.remove(page.destination) } }
    return onGloballyPositioned { slot ->
        // Measured within the page, so the page sliding in does not drag the field along.
        val root = page.coordinates?.takeIf { it.isAttached } ?: return@onGloballyPositioned
        TopSearch.slots[page.destination] = Rect(root.localPositionOf(slot, Offset.Zero), slot.size.toSize())
    }
}

/**
 * Back and the search field in the top row of the Desktop content panel. One field for all pages,
 * drawn over them, so it keeps its text and focus when typing in it opens the search page: there it
 * takes the whole row, on [InlinePages] it fits into the room the page's own row leaves. Its glass
 * refracts [backdrop], which records the pages and must not take in the bar itself.
 */
@Composable
fun DesktopTopBar(
    navController: NavController,
    backdrop: PlatformBackdrop,
    searchViewModel: SearchViewModel = koinInject(),
) {
    DisposableEffect(Unit) {
        TopSearch.shown.value = true
        onDispose { TopSearch.shown.value = false }
    }
    val entry by navController.currentBackStackEntryAsState()
    val destination = entry?.destination
    val onSearchPage = destination?.hasRoute(SearchDestination::class) == true
    val canGoBack = navController.previousBackStackEntry != null
    val focusManager = LocalFocusManager.current
    var text by TopSearch.text
    // Off the search page the field lets go of the focus, so the next click into it opens the page again.
    LaunchedEffect(onSearchPage) { if (!onSearchPage) focusManager.clearFocus() }
    val openSearchPage = {
        if (!onSearchPage) navController.navigate(SearchDestination) { launchSingleTop = true }
    }

    // Recent searches as a list open under the field, over whatever page is shown. As buttons they are
    // part of the search page, which the first click into the field then opens, as it does without any.
    val searches by searchViewModel.searchHistory.collectAsStateWithLifecycle()
    val recentStyle by searchViewModel.recentSearchStyle.collectAsStateWithLifecycle()
    val asList = recentStyle == RecentSearchStyle.LIST && searches.isNotEmpty()
    var panelOpen by remember { mutableStateOf(false) }
    val panelHover = remember { MutableInteractionSource() }
    val overPanel by panelHover.collectIsHoveredAsState()
    val focused by TopSearch.focused
    LaunchedEffect(entry?.id) { panelOpen = false }
    // A click into the panel takes the focus from the field as well, and must still reach its row.
    LaunchedEffect(focused) { if (!focused && !overPanel) panelOpen = false }
    val openFromField = {
        if (asList && text.isEmpty()) panelOpen = true else openSearchPage()
    }
    val searchFor: (String) -> Unit = { query ->
        panelOpen = false
        focusManager.clearFocus()
        text = query
        val submit = TopSearch.submit
        if (onSearchPage && submit != null) {
            submit(query)
        } else {
            TopSearch.pending = query
            openSearchPage()
        }
    }

    val inlinePage = InlinePages.firstOrNull { destination?.hasRoute(it) == true }
    // Back on a start page the search is over: left standing, its text would open the next one on old
    // suggestions. Albums and artists opened from the results keep it for the way back.
    LaunchedEffect(inlinePage) { if (inlinePage != null) text = "" }
    val slot = inlinePage?.let { TopSearch.slots[it] }
    var lastSlot by remember { mutableStateOf(Rect.Zero) }
    LaunchedEffect(slot) { if (slot != null) lastSlot = slot }
    // 1 in the page's own row, 0 across the whole row. Only a change of page is animated; within a
    // page the field follows its room at once.
    val ownSearch = OwnSearchPages.any { destination?.hasRoute(it) == true }
    val inline by animateFloatAsState(if (inlinePage != null || ownSearch) 1f else 0f, tween(250), label = "topBarInline")
    // The page brings its own search, or is not laid out yet.
    if (ownSearch || (inlinePage != null && slot == null)) return

    val showPanel = panelOpen && asList && text.isEmpty()
    BoxWithConstraints(if (showPanel) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val room = slot ?: lastSlot
        val wideStart = EdgePadding + TopBarBackWidth
        val start = with(density) { lerp(wideStart, room.left.toDp(), inline) }
        val end = with(density) { lerp(maxWidth - EdgePadding, room.right.toDp(), inline) }
        val top = with(density) { lerp((TopBarHeight - ControlSize) / 2, room.top.toDp(), inline) }
        val compact = end - start < MinFieldWidth
        // The round button opens the search page; its field takes the focus once it is there.
        var focusField by remember { mutableStateOf(false) }
        LaunchedEffect(compact, focusField) {
            if (!compact && focusField) {
                focusField = false
                TopSearch.focusRequester.requestFocus()
            }
        }
        GlassBarButton(
            backdrop,
            SimpIcons.ArrowBackIosNew,
            stringResource(Res.string.op_back),
            enabled = canGoBack,
            iconSize = 18.dp,
            modifier = Modifier.offset(x = EdgePadding, y = top),
        ) { navController.navigateUp() }
        if (compact) {
            GlassBarButton(
                backdrop,
                SimpIcons.Search,
                stringResource(Res.string.search),
                Modifier.offset(x = end - ControlSize, y = top),
            ) {
                focusField = true
                openSearchPage()
            }
            return@BoxWithConstraints
        }
        if (showPanel) {
            // Anywhere else on the page closes it, without also pressing what lies there.
            Box(
                Modifier.matchParentSize().pointerInput(Unit) {
                    detectTapGestures {
                        panelOpen = false
                        focusManager.clearFocus()
                    }
                },
            )
            RecentSearchesPanel(
                backdrop = backdrop,
                searches = searches.take(RECENT_SEARCHES_SHOWN),
                onSearch = searchFor,
                onRemove = searchViewModel::deleteSearchHistory,
                onClear = searchViewModel::deleteSearchHistory,
                onBrowse = {
                    panelOpen = false
                    focusManager.clearFocus()
                    openSearchPage()
                },
                modifier =
                    Modifier
                        .offset(x = start, y = top + ControlSize + 8.dp)
                        .width(end - start)
                        .hoverable(panelHover),
            )
        }
        GlassSearchField(
            backdrop = backdrop,
            text = text,
            onTextChange = { text = it },
            hint = stringResource(Res.string.op_top_search_hint),
            onSearch = { TopSearch.submit?.invoke(text.trim()) },
            onOpen = openFromField,
            onEscape = { panelOpen = false },
            onFocusChange = { TopSearch.focused.value = it },
            focusRequester = TopSearch.focusRequester,
            modifier = Modifier.offset(x = start, y = top).width(end - start),
        )
    }
}
