package com.maxrave.simpmusic.ui.screen.other

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.maxrave.domain.data.model.radiobuilder.RadioSeed
import com.maxrave.domain.data.model.radiobuilder.RadioSeedKind
import com.maxrave.simpmusic.Platform
import com.maxrave.simpmusic.expect.ui.DesktopMiniPlayerClearance
import com.maxrave.simpmusic.expect.ui.PlatformBackHandler
import com.maxrave.simpmusic.expect.ui.VerticalScrollBar
import com.maxrave.simpmusic.expect.ui.rememberBackdrop
import com.maxrave.simpmusic.getPlatform
import com.maxrave.simpmusic.ui.component.CenterLoadingBox
import com.maxrave.simpmusic.ui.component.GlassSearchField
import com.maxrave.simpmusic.ui.theme.typo
import com.maxrave.simpmusic.viewModel.FavoriteArtistsViewModel
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.op_artists_done
import simpmusic.composeapp.generated.resources.op_artists_empty
import simpmusic.composeapp.generated.resources.op_artists_message
import simpmusic.composeapp.generated.resources.op_artists_search
import simpmusic.composeapp.generated.resources.op_artists_skip
import simpmusic.composeapp.generated.resources.op_artists_title

/** Asks for favourite artists, once by itself on a fresh start and from Settings at any time. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoriteArtistsScreen(
    navController: NavController,
    innerPadding: PaddingValues,
    viewModel: FavoriteArtistsViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val backdrop = rememberBackdrop(MaterialTheme.colorScheme.background)
    val bottomClearance =
        if (getPlatform() == Platform.Desktop) DesktopMiniPlayerClearance else innerPadding.calculateBottomPadding()
    val leave: () -> Unit = { viewModel.save(state.picked) { navController.navigateUp() } }
    PlatformBackHandler(enabled = true, onBack = leave)

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TopAppBar(
            title = {
                Text(
                    stringResource(Res.string.op_artists_title),
                    style = typo().titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            actions = {
                if (state.picked.isEmpty()) {
                    TextButton(onClick = leave) { Text(stringResource(Res.string.op_artists_skip)) }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        )
        Text(
            stringResource(Res.string.op_artists_message),
            style = typo().bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 560.dp).padding(horizontal = 16.dp),
        )
        GlassSearchField(
            backdrop = backdrop,
            text = state.query,
            onTextChange = viewModel::search,
            hint = stringResource(Res.string.op_artists_search),
            onSearch = { focusManager.clearFocus() },
            onEscape = { viewModel.search("") },
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val shown = state.found ?: state.suggestions
            when {
                shown.isNotEmpty() -> {
                    val gridState = rememberLazyGridState()
                    val picked = state.picked.mapTo(HashSet()) { it.channelId }
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(116.dp),
                        state = gridState,
                        contentPadding = PaddingValues(horizontal = 9.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(shown, key = { it.channelId }) { artist ->
                            SeedItem(
                                seed = RadioSeed(artist.name, artist.thumbnail, artist.channelId, RadioSeedKind.ARTIST),
                                selected = artist.channelId in picked,
                                onClick = { viewModel.toggle(artist) },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                    VerticalScrollBar(scrollState = gridState)
                }

                state.loading -> CenterLoadingBox(Modifier.fillMaxSize())

                else ->
                    Text(
                        stringResource(Res.string.op_artists_empty),
                        style = typo().bodyMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    )
            }
        }
        Button(
            onClick = leave,
            enabled = state.picked.isNotEmpty(),
            modifier =
                Modifier
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .padding(bottom = bottomClearance)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .height(52.dp),
        ) {
            Text(stringResource(Res.string.op_artists_done, state.picked.size.toString()), color = LocalContentColor.current)
        }
    }
}
