package com.maxrave.simpmusic.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.currentBackStackEntryAsState
import com.maxrave.simpmusic.ui.icon.ArrowBackIosNew
import com.maxrave.simpmusic.ui.icon.Close
import com.maxrave.simpmusic.ui.icon.Search
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.navigation.destination.search.SearchDestination
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.op_back
import simpmusic.composeapp.generated.resources.op_top_search_hint
import simpmusic.composeapp.generated.resources.search

/**
 * The text of the Desktop search, held outside the search page: the field sits in the window's top
 * bar, the suggestions and results on the search page, and both have to see the same text and focus.
 */
object TopSearch {
    /** Whether the top bar is on screen. A window too narrow for it keeps the field on the search page. */
    val shown = mutableStateOf(false)
    val text = mutableStateOf("")
    val focused = mutableStateOf(false)
    val focusRequester = FocusRequester()

    /** Set by the search page while it is shown: runs a search for the text, as Enter does there. */
    var submit: ((String) -> Unit)? = null
}

/** The Desktop top bar: back on the left, the search field in the middle, Spotify style. */
@Composable
fun DesktopTopBar(
    navController: NavController,
    modifier: Modifier = Modifier,
) {
    DisposableEffect(Unit) {
        TopSearch.shown.value = true
        onDispose { TopSearch.shown.value = false }
    }
    val entry by navController.currentBackStackEntryAsState()
    val onSearchPage = entry?.destination?.hasRoute(SearchDestination::class) == true
    val canGoBack = navController.previousBackStackEntry != null
    val focusManager = LocalFocusManager.current
    var text by TopSearch.text
    // Off the search page the field lets go of the focus, so the next click into it opens the page again.
    LaunchedEffect(onSearchPage) { if (!onSearchPage) focusManager.clearFocus() }
    val openSearchPage = {
        if (!onSearchPage) navController.navigate(SearchDestination) { launchSingleTop = true }
    }
    Box(modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp)) {
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable(enabled = canGoBack) { navController.navigateUp() }
                .alpha(if (canGoBack) 1f else 0.4f),
            contentAlignment = Alignment.Center,
        ) {
            Icon(SimpIcons.ArrowBackIosNew, stringResource(Res.string.op_back), Modifier.size(18.dp))
        }
        Row(
            Modifier
                .align(Alignment.Center)
                .padding(horizontal = 56.dp)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(22.dp))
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
