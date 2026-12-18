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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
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
import com.maxrave.simpmusic.ui.screen.home.analytics.formatListeningTime
import com.maxrave.simpmusic.ui.screen.home.wrapped.WrappedTokens
import com.maxrave.simpmusic.ui.screen.home.wrapped.formatCount
import com.maxrave.simpmusic.ui.screen.home.wrapped.wrappedGround
import com.maxrave.simpmusic.ui.screen.home.wrapped.wrappedReveal
import com.maxrave.simpmusic.viewModel.WrappedArtist
import com.maxrave.simpmusic.viewModel.WrappedYear
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.wrapped_artists_title
import simpmusic.composeapp.generated.resources.wrapped_artists_two_years
import simpmusic.composeapp.generated.resources.wrapped_plays

/** Card 04 — the artist of the year, round like everywhere in the app, the next four under them. */
@Composable
fun WrappedTopArtistsCard(
    wrapped: WrappedYear,
    modifier: Modifier = Modifier,
) {
    val leader = wrapped.topArtists.firstOrNull() ?: return
    Column(
        modifier = modifier.fillMaxSize().wrappedGround().padding(horizontal = WrappedTokens.ScreenPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(14.dp))
        WrappedEyebrow(stringResource(Res.string.wrapped_artists_title), Modifier.fillMaxWidth())
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            WrappedCover(
                url = leader.artist.thumbnails,
                shape = CircleShape,
                modifier = Modifier.size(min(maxWidth * 0.72f, maxHeight * 0.84f)),
            )
        }
        BasicText(
            text = leader.artist.name,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = 22.sp, maxFontSize = NAME_SIZE),
            style = wrappedFigureStyle(NAME_SIZE).copy(lineHeight = 1.15.em, letterSpacing = (-0.025).em, textAlign = TextAlign.Center),
            modifier = Modifier.wrappedReveal(2),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = leaderMeta(leader),
            style = MaterialTheme.typography.bodyMedium.copy(textAlign = TextAlign.Center),
            modifier = Modifier.wrappedReveal(3),
        )
        Spacer(Modifier.height(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            wrapped.topArtists.drop(1).forEach { artist -> RunnerUpRow(artist) }
        }
        Spacer(Modifier.height(14.dp))
    }
}

/** Plays and listening time, and the badge where the same artist won last year too. */
@Composable
private fun leaderMeta(artist: WrappedArtist): String =
    listOfNotNull(
        stringResource(Res.string.wrapped_plays, formatCount(artist.playCount)),
        formatListeningTime(artist.listenedSeconds),
        if (artist.wasTopArtistLastYear) stringResource(Res.string.wrapped_artists_two_years) else null,
    ).joinToString(" · ")

@Composable
private fun RunnerUpRow(artist: WrappedArtist) {
    Row(
        modifier = Modifier.fillMaxWidth().wrappedReveal(artist.rank + 2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = artist.rank.toString(),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary),
            modifier = Modifier.width(26.dp),
        )
        WrappedArtwork(url = artist.artist.thumbnails, modifier = Modifier.size(44.dp).clip(CircleShape))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = artist.artist.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(Res.string.wrapped_plays, formatCount(artist.playCount)),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val NAME_SIZE = 48.sp
