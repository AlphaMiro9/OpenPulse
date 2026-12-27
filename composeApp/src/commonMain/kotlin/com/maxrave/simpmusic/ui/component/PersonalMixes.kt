package com.maxrave.simpmusic.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapLayoutInfoProvider
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.maxrave.domain.data.model.personal.OpenedPlace
import com.maxrave.domain.data.model.personal.PersonalMix
import com.maxrave.domain.data.model.personal.PersonalMixKind
import com.maxrave.domain.data.model.personal.SuggestionReason
import com.maxrave.domain.repository.PersonalHomeRepository
import com.maxrave.simpmusic.Platform
import com.maxrave.simpmusic.extension.mouseDragScroll
import com.maxrave.simpmusic.getPlatform
import com.maxrave.simpmusic.ui.navigation.destination.library.LibraryDynamicPlaylistDestination
import com.maxrave.simpmusic.ui.navigation.destination.list.AlbumDestination
import com.maxrave.simpmusic.ui.navigation.destination.list.ArtistDestination
import com.maxrave.simpmusic.ui.navigation.destination.list.LocalPlaylistDestination
import com.maxrave.simpmusic.ui.navigation.destination.list.PlaylistDestination
import com.maxrave.simpmusic.ui.screen.library.LibraryDynamicPlaylistType
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.op_library_usual
import simpmusic.composeapp.generated.resources.op_mix_afternoon
import simpmusic.composeapp.generated.resources.op_mix_evening
import simpmusic.composeapp.generated.resources.op_mix_moment_subtitle
import simpmusic.composeapp.generated.resources.op_mix_morning
import simpmusic.composeapp.generated.resources.op_mix_new
import simpmusic.composeapp.generated.resources.op_mix_new_subtitle
import simpmusic.composeapp.generated.resources.op_mix_rediscover
import simpmusic.composeapp.generated.resources.op_mix_rediscover_subtitle
import simpmusic.composeapp.generated.resources.op_mix_weekend
import simpmusic.composeapp.generated.resources.op_why_afternoon
import simpmusic.composeapp.generated.resources.op_why_artist
import simpmusic.composeapp.generated.resources.op_why_evening
import simpmusic.composeapp.generated.resources.op_why_gladly
import simpmusic.composeapp.generated.resources.op_why_goes_with
import simpmusic.composeapp.generated.resources.op_why_long_ago
import simpmusic.composeapp.generated.resources.op_why_morning
import simpmusic.composeapp.generated.resources.op_why_often
import simpmusic.composeapp.generated.resources.op_why_similar
import simpmusic.composeapp.generated.resources.op_why_weekend

fun PersonalMixKind.title(): StringResource =
    when (this) {
        PersonalMixKind.MORNING -> Res.string.op_mix_morning
        PersonalMixKind.AFTERNOON -> Res.string.op_mix_afternoon
        PersonalMixKind.EVENING -> Res.string.op_mix_evening
        PersonalMixKind.WEEKEND -> Res.string.op_mix_weekend
        PersonalMixKind.REDISCOVER -> Res.string.op_mix_rediscover
        PersonalMixKind.NEW_FOR_YOU -> Res.string.op_mix_new
    }

fun PersonalMixKind.subtitle(): StringResource =
    when (this) {
        PersonalMixKind.REDISCOVER -> Res.string.op_mix_rediscover_subtitle
        PersonalMixKind.NEW_FOR_YOU -> Res.string.op_mix_new_subtitle
        else -> Res.string.op_mix_moment_subtitle
    }

/** The light of the time a mix is for; the two others have colours of their own. */
private fun PersonalMixKind.light(): Color =
    when (this) {
        PersonalMixKind.MORNING -> Color(0xFFE8743B)
        PersonalMixKind.AFTERNOON -> Color(0xFF1583A8)
        PersonalMixKind.EVENING -> Color(0xFF4B3AA8)
        PersonalMixKind.WEEKEND -> Color(0xFFC2307A)
        PersonalMixKind.REDISCOVER -> Color(0xFF8A5A2B)
        PersonalMixKind.NEW_FOR_YOU -> Color(0xFF1B8A5A)
    }

/** Says in one sentence why a song was suggested. */
@Composable
fun SuggestionReason.text(): String =
    when (this) {
        SuggestionReason.HeardOften -> stringResource(Res.string.op_why_often)
        SuggestionReason.HeardGladly -> stringResource(Res.string.op_why_gladly)
        is SuggestionReason.FitsMoment ->
            stringResource(
                when (moment) {
                    PersonalMixKind.MORNING -> Res.string.op_why_morning
                    PersonalMixKind.AFTERNOON -> Res.string.op_why_afternoon
                    PersonalMixKind.WEEKEND -> Res.string.op_why_weekend
                    else -> Res.string.op_why_evening
                },
            )
        is SuggestionReason.LongAgo -> stringResource(Res.string.op_why_long_ago, weeks.toString())
        is SuggestionReason.GoesWith -> stringResource(Res.string.op_why_goes_with, title)
        is SuggestionReason.ByArtist -> stringResource(Res.string.op_why_artist, name)
        is SuggestionReason.SimilarTo -> stringResource(Res.string.op_why_similar, artist)
    }

/** The start page's row of the app's own mixes. */
@Composable
fun PersonalMixesRow(
    title: String,
    mixes: List<PersonalMix>,
    navController: NavController,
    onPlay: (PersonalMix) -> Unit,
) {
    val state = rememberLazyListState()
    val fling = rememberSnapFlingBehavior(SnapLayoutInfoProvider(lazyListState = state))
    Column {
        Text(
            text = title,
            style = typo().headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            modifier = Modifier.padding(vertical = 5.dp),
        )
        LazyRow(
            modifier = Modifier.mouseDragScroll(state, fling),
            state = state,
            flingBehavior = fling,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(mixes, key = { it.kind.name }) { mix ->
                MixCard(
                    mix = mix,
                    onOpen = {
                        navController.navigate(
                            LibraryDynamicPlaylistDestination(LibraryDynamicPlaylistType.Personal(mix.kind).toStringParams()),
                        )
                    },
                    onPlay = { onPlay(mix) },
                )
            }
        }
    }
}

@Composable
private fun MixCard(
    mix: PersonalMix,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
) {
    val desktop = getPlatform() == Platform.Desktop
    val (hover, active) = rememberCardHover(enabled = desktop)
    val size = if (desktop) 200.dp else 176.dp
    val light = mix.kind.light()
    Column(
        hover
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpen)
            .padding(6.dp)
            .width(size),
    ) {
        Box(Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(light)) {
            Covers(mix.covers, Modifier.fillMaxSize().hoverZoom(active))
            // The covers glow through the colour of the mix, and the name stands on its darkest part.
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(light.copy(alpha = 0.6f), light.copy(alpha = 0.1f)))))
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.7f), 0.6f to Color.Transparent)),
            )
            Text(
                text = stringResource(mix.kind.title()),
                style = typo().titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
            )
            // A phone has no pointer to hover with, so there the button is simply there.
            HoverPlayButton(visible = active || !desktop, onClick = onPlay)
        }
        Text(
            text = stringResource(mix.kind.subtitle()),
            style = typo().bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** Four covers as a square, or one that fills it. */
@Composable
private fun Covers(
    covers: List<String>,
    modifier: Modifier,
) {
    if (covers.size < 4) {
        AsyncImage(covers.firstOrNull(), contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
        return
    }
    Column(modifier) {
        covers.chunked(2).forEach { row ->
            Row(Modifier.weight(1f)) {
                row.forEach { cover ->
                    AsyncImage(cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxSize())
                }
            }
        }
    }
}

/** What is usually opened around this time, two to a row, on top of the library. */
@Composable
fun UsualPlaces(
    places: List<OpenedPlace>,
    navController: NavController,
) {
    if (places.isEmpty()) return
    val perRow = if (getPlatform() == Platform.Desktop) 3 else 2
    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(Res.string.op_library_usual),
            style = typo().titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        places.chunked(perRow).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { place -> PlaceTile(place, Modifier.weight(1f)) { navController.open(place) } }
                repeat(perRow - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun PlaceTile(
    place: OpenedPlace,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val round = place.kind == OpenedPlace.Kind.ARTIST
    Row(
        modifier
            .height(56.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = place.thumbnail,
            contentDescription = null,
            placeholder = rememberHolderPainter(),
            error = rememberHolderPainter(),
            fallback = rememberHolderPainter(),
            contentScale = ContentScale.Crop,
            modifier = if (round) Modifier.padding(6.dp).size(44.dp).clip(CircleShape) else Modifier.size(56.dp),
        )
        Text(
            text = place.title,
            style = typo().labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
        )
    }
}

private fun NavController.open(place: OpenedPlace) {
    when (place.kind) {
        OpenedPlace.Kind.PLAYLIST -> navigate(PlaylistDestination(playlistId = place.id))
        OpenedPlace.Kind.LOCAL_PLAYLIST -> place.id.toLongOrNull()?.let { navigate(LocalPlaylistDestination(it)) }
        OpenedPlace.Kind.ALBUM -> navigate(AlbumDestination(place.id))
        OpenedPlace.Kind.ARTIST -> navigate(ArtistDestination(place.id))
    }
}

/** Notes on this device that this page was opened, once its title is there. */
@Composable
fun RememberOpened(
    kind: OpenedPlace.Kind,
    id: String?,
    title: String?,
    thumbnail: String?,
) {
    val personal = koinInject<PersonalHomeRepository>()
    LaunchedEffect(kind, id, title) {
        if (!id.isNullOrBlank() && !title.isNullOrBlank()) personal.opened(OpenedPlace(id, kind, title, thumbnail))
    }
}
