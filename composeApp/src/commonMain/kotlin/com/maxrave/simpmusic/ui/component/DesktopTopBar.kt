package com.maxrave.simpmusic.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.toSize
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.currentBackStackEntryAsState
import com.maxrave.simpmusic.ui.icon.ArrowBackIosNew
import com.maxrave.simpmusic.ui.icon.Close
import com.maxrave.simpmusic.ui.icon.Search
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.navigation.destination.home.HomeDestination
import com.maxrave.simpmusic.ui.navigation.destination.home.MusicDestination
import com.maxrave.simpmusic.ui.navigation.destination.library.LibraryDestination
import com.maxrave.simpmusic.ui.navigation.destination.search.SearchDestination
import com.maxrave.simpmusic.ui.navigation.destination.videos.VideosDestination
import com.maxrave.simpmusic.ui.theme.typo
import kotlin.reflect.KClass
import org.jetbrains.compose.resources.stringResource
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

    /** Where each of [InlinePages] keeps room for the field, in pixels within the page. */
    internal val slots = mutableStateMapOf<KClass<*>, Rect>()
}

/** Pages whose own top row takes back and search in. On every other page they get a row above it. */
private val InlinePages = listOf(HomeDestination::class, MusicDestination::class, VideosDestination::class, LibraryDestination::class)

private val TopBarHeight = 56.dp
private val ControlSize = 44.dp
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

/** Wraps a Desktop page: leaves the bar's row free above it, unless the page takes the bar in. */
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
            .padding(top = if (shown && destination !in InlinePages) TopBarHeight else 0.dp)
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
 * takes the whole row, on [InlinePages] it fits into the room the page's own row leaves.
 */
@Composable
fun DesktopTopBar(navController: NavController) {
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

    val inlinePage = InlinePages.firstOrNull { destination?.hasRoute(it) == true }
    val slot = inlinePage?.let { TopSearch.slots[it] }
    var lastSlot by remember { mutableStateOf(Rect.Zero) }
    LaunchedEffect(slot) { if (slot != null) lastSlot = slot }
    // 1 in the page's own row, 0 across the whole row. Only a change of page is animated; within a
    // page the field follows its room at once.
    val inline by animateFloatAsState(if (inlinePage != null) 1f else 0f, tween(250), label = "topBarInline")
    // The page uses its whole row itself, as Videos does while searching there, or is not laid out yet.
    if (inlinePage != null && slot == null) return

    BoxWithConstraints(Modifier.fillMaxWidth()) {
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
        Box(
            Modifier
                .offset(x = EdgePadding, y = top)
                .size(ControlSize)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable(enabled = canGoBack) { navController.navigateUp() }
                .alpha(if (canGoBack) 1f else 0.4f),
            contentAlignment = Alignment.Center,
        ) {
            Icon(SimpIcons.ArrowBackIosNew, stringResource(Res.string.op_back), Modifier.size(18.dp))
        }
        if (compact) {
            Box(
                Modifier
                    .offset(x = end - ControlSize, y = top)
                    .size(ControlSize)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable {
                        focusField = true
                        openSearchPage()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(SimpIcons.Search, stringResource(Res.string.search), Modifier.size(22.dp))
            }
            return@BoxWithConstraints
        }
        Row(
            Modifier
                .offset(x = start, y = top)
                .width(end - start)
                .height(ControlSize)
                .clip(RoundedCornerShape(ControlSize / 2))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable {
                    openSearchPage()
                    TopSearch.focusRequester.requestFocus()
                }.padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                SimpIcons.Search,
                contentDescription = stringResource(Res.string.search),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                if (text.isEmpty()) {
                    Text(
                        stringResource(Res.string.op_top_search_hint),
                        style = typo().bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                BasicTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        openSearchPage()
                    },
                    singleLine = true,
                    textStyle = typo().bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .focusRequester(TopSearch.focusRequester)
                            .onFocusChanged {
                                TopSearch.focused.value = it.isFocused
                                if (it.isFocused) openSearchPage()
                            }.onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (event.key) {
                                    Key.Enter, Key.NumPadEnter -> {
                                        TopSearch.submit?.invoke(text.trim())
                                        true
                                    }

                                    Key.Escape -> {
                                        focusManager.clearFocus()
                                        true
                                    }

                                    else -> false
                                }
                            },
                )
            }
            if (text.isNotEmpty()) {
                Box(
                    Modifier.size(32.dp).clip(CircleShape).clickable { text = "" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(SimpIcons.Close, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}
