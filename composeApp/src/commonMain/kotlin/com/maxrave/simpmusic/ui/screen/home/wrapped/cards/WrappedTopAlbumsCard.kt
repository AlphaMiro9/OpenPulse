package com.maxrave.simpmusic.ui.screen.home.wrapped.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.maxrave.simpmusic.viewModel.WrappedAlbum
import com.maxrave.simpmusic.viewModel.WrappedYear
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.wrapped_albums_title
import simpmusic.composeapp.generated.resources.wrapped_plays

/** Card 05 — the record of the year, and the others lined up beneath it. */
@Composable
fun WrappedTopAlbumsCard(
    wrapped: WrappedYear,
    modifier: Modifier = Modifier,
) {
    val leader = wrapped.topAlbums.firstOrNull() ?: return
    Column(
        modifier = modifier.fillMaxSize().wrappedGround().padding(horizontal = WrappedTokens.ScreenPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(14.dp))
        WrappedEyebrow(stringResource(Res.string.wrapped_albums_title), Modifier.fillMaxWidth())
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            WrappedCover(url = leader.album.thumbnails, tilt = 2f, modifier = Modifier.size(min(maxWidth * 0.8f, maxHeight * 0.86f)))
        }
        Text(
            text = leader.album.title,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 28.sp, lineHeight = 1.15.em, textAlign = TextAlign.Center),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.wrappedReveal(2),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = albumSubtitle(leader),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.wrappedReveal(3),
        )
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
            wrapped.topAlbums.drop(1).forEach { album ->
                WrappedCover(
                    url = album.album.thumbnails,
                    step = album.rank + 2,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f, fill = false).widthIn(max = 90.dp).aspectRatio(1f),
                )
            }
        }
        Spacer(Modifier.height(26.dp))
    }
}

/** "HIEUTHUHAI · 186 plays", or the plays alone where the album carries no artist. */
@Composable
private fun albumSubtitle(album: WrappedAlbum): String {
    val plays = stringResource(Res.string.wrapped_plays, formatCount(album.playCount))
    val artists = album.album.artistName?.connectArtists()?.takeIf { it.isNotBlank() }
    return if (artists == null) plays else "$artists · $plays"
}
