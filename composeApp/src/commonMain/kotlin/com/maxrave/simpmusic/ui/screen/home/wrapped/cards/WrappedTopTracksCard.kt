package com.maxrave.simpmusic.ui.screen.home.wrapped.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.maxrave.domain.utils.connectArtists
import com.maxrave.simpmusic.ui.screen.home.wrapped.WrappedTokens
import com.maxrave.simpmusic.ui.screen.home.wrapped.formatCount
import com.maxrave.simpmusic.ui.screen.home.wrapped.wrappedGround
import com.maxrave.simpmusic.ui.screen.home.wrapped.wrappedReveal
import com.maxrave.simpmusic.viewModel.WrappedTrack
import com.maxrave.simpmusic.viewModel.WrappedYear
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.wrapped_plays
import simpmusic.composeapp.generated.resources.wrapped_tracks_title

/** Card 03 — the song of the year on its sleeve, the next four under it. */
@Composable
fun WrappedTopTracksCard(
    wrapped: WrappedYear,
    modifier: Modifier = Modifier,
) {
    val leader = wrapped.topTracks.firstOrNull() ?: return
    Column(
        modifier = modifier.fillMaxSize().wrappedGround().padding(horizontal = WrappedTokens.ScreenPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(14.dp))
        WrappedEyebrow(stringResource(Res.string.wrapped_tracks_title), Modifier.fillMaxWidth())
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            WrappedCover(url = leader.song.thumbnails, tilt = -3f, modifier = Modifier.size(min(maxWidth * 0.72f, maxHeight * 0.84f)))
        }
        Text(
            text = leader.song.title,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 28.sp, lineHeight = 1.15.em, textAlign = TextAlign.Center),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.wrappedReveal(2),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = trackSubtitle(leader),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.wrappedReveal(3),
        )
        Spacer(Modifier.height(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            wrapped.topTracks.drop(1).forEach { track -> RunnerUpRow(track) }
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun RunnerUpRow(track: WrappedTrack) {
    Row(
        modifier = Modifier.fillMaxWidth().wrappedReveal(track.rank + 2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = track.rank.toString(),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary),
            modifier = Modifier.width(26.dp),
        )
        WrappedArtwork(url = track.song.thumbnails, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = track.song.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = trackSubtitle(track),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** "HIEUTHUHAI · 41 plays", or the plays alone where the track carries no artist. */
@Composable
private fun trackSubtitle(track: WrappedTrack): String {
    val plays = stringResource(Res.string.wrapped_plays, formatCount(track.playCount))
    val artists = track.song.artistName?.connectArtists()?.takeIf { it.isNotBlank() }
    return if (artists == null) plays else "$artists · $plays"
}
