package com.maxrave.simpmusic.ui.screen.other

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.maxrave.domain.data.model.personal.HiddenTaste
import com.maxrave.domain.utils.connectArtists
import com.maxrave.domain.utils.toListName
import com.maxrave.simpmusic.Platform
import com.maxrave.simpmusic.expect.ui.DesktopMiniPlayerClearance
import com.maxrave.simpmusic.expect.ui.VerticalScrollBar
import com.maxrave.simpmusic.getPlatform
import com.maxrave.simpmusic.ui.component.CenterLoadingBox
import com.maxrave.simpmusic.ui.component.TopSearch
import com.maxrave.simpmusic.ui.icon.ArrowBackIosNew
import com.maxrave.simpmusic.ui.icon.Close
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.theme.ArtworkShape
import com.maxrave.simpmusic.ui.theme.typo
import com.maxrave.simpmusic.viewModel.LearnedTasteViewModel
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.artists
import simpmusic.composeapp.generated.resources.op_learned_empty
import simpmusic.composeapp.generated.resources.op_learned_hidden
import simpmusic.composeapp.generated.resources.op_learned_message
import simpmusic.composeapp.generated.resources.op_learned_remove
import simpmusic.composeapp.generated.resources.op_learned_restore
import simpmusic.composeapp.generated.resources.op_learned_title
import simpmusic.composeapp.generated.resources.songs

/** Shows what the personal start page builds on. The cross takes an entry out, and it can be brought back. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LearnedTasteScreen(
    navController: NavController,
    innerPadding: PaddingValues,
    viewModel: LearnedTasteViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopAppBar(
            title = { Text(stringResource(Res.string.op_learned_title), style = typo().titleMedium) },
            navigationIcon = {
                // Desktop's top row already has a back button.
                if (!TopSearch.shown.value) {
                    IconButton(onClick = { navController.navigateUp() }) {
                        Icon(SimpIcons.ArrowBackIosNew, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        )
        val shown = state ?: return@Column CenterLoadingBox(Modifier.fillMaxSize())
        val listState = rememberLazyListState()
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                contentPadding =
                    PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        bottom = if (getPlatform() == Platform.Desktop) DesktopMiniPlayerClearance else innerPadding.calculateBottomPadding(),
                    ),
                modifier = Modifier.fillMaxSize(),
            ) {
                item {
                    val known = shown.learned.artists.isNotEmpty() || shown.learned.songs.isNotEmpty()
                    Text(
                        stringResource(if (known) Res.string.op_learned_message else Res.string.op_learned_empty),
                        style = typo().bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (shown.learned.artists.isNotEmpty()) {
                    item { Heading(stringResource(Res.string.artists)) }
                    items(shown.learned.artists, key = { "a" + it.channelId }) { artist ->
                        Entry(artist.name, null, artist.thumbnail, CircleShape, Modifier.animateItem()) {
                            RemoveButton { viewModel.hide(HiddenTaste(artist.channelId, artist.name, isArtist = true)) }
                        }
                    }
                }
                if (shown.learned.songs.isNotEmpty()) {
                    item { Heading(stringResource(Res.string.songs)) }
                    items(shown.learned.songs, key = { "s" + it.videoId }) { song ->
                        Entry(
                            song.title,
                            song.artists.toListName().connectArtists(),
                            song.thumbnails?.lastOrNull()?.url,
                            ArtworkShape,
                            Modifier.animateItem(),
                        ) {
                            RemoveButton { viewModel.hide(HiddenTaste(song.videoId, song.title, isArtist = false)) }
                        }
                    }
                }
                if (shown.hidden.isNotEmpty()) {
                    item { Heading(stringResource(Res.string.op_learned_hidden)) }
                    items(shown.hidden, key = { "h" + it.id }) { hidden ->
                        Entry(hidden.name, null, null, null, Modifier.animateItem()) {
                            TextButton(onClick = { viewModel.unhide(hidden.id) }) {
                                Text(stringResource(Res.string.op_learned_restore))
                            }
                        }
                    }
                }
            }
            VerticalScrollBar(scrollState = listState)
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        style = typo().titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(top = 20.dp, bottom = 6.dp),
    )
}

@Composable
private fun RemoveButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            SimpIcons.Close,
            contentDescription = stringResource(Res.string.op_learned_remove),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** [pictureShape] null leaves the picture out. */
@Composable
private fun Entry(
    title: String,
    subtitle: String?,
    picture: String?,
    pictureShape: Shape?,
    modifier: Modifier = Modifier,
    action: @Composable () -> Unit,
) {
    Row(
        modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (pictureShape != null) {
            AsyncImage(
                model = picture,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .size(48.dp)
                        .clip(pictureShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = typo().bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrEmpty()) {
                Text(
                    subtitle,
                    style = typo().bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        action()
    }
}
