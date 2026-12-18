package com.maxrave.simpmusic.ui.screen.home.wrapped.cards

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.maxrave.simpmusic.ui.screen.home.wrapped.WrappedColors
import com.maxrave.simpmusic.ui.screen.home.wrapped.wrappedFloat
import com.maxrave.simpmusic.ui.screen.home.wrapped.wrappedPop
import com.maxrave.simpmusic.ui.screen.home.wrapped.wrappedReveal
import com.maxrave.simpmusic.viewModel.WrappedYear

/**
 * The vocabulary every Wrapped card is built from — one artwork treatment, one
 * eyebrow, one way to print a huge figure.
 *
 * It lives in a file of its own rather than inside the card that first needed it, because all ten
 * cards use it and two different authors extend it. A shared helper hidden in card 01 reads as
 * card 01's private business, which is how a second version of it gets written for card 10 and the reel quietly stops looking like one object.
 *
 * Everything here is `internal`: shared across the package, invisible outside it.
 */

/**
 * One artwork, as it is.
 *
 * No placeholder and no error slot, matching the app's other artwork call sites: a cover that has
 * not arrived leaves the ground showing.
 */
@Composable
internal fun WrappedArtwork(
    url: String?,
    modifier: Modifier = Modifier,
) {
    // YouTube's 4:3 stills carry black bars above and below the picture; a square cut would show them.
    val bars = url != null && LETTERBOXED_STILL.containsMatchIn(url)
    Box(modifier.clipToBounds()) {
        AsyncImage(
            model =
                ImageRequest
                    .Builder(LocalPlatformContext.current)
                    .data(url)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .diskCacheKey(url ?: "")
                    .crossfade(550)
                    .build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().scale(if (bars) LETTERBOX_ZOOM else 1f),
        )
    }
}

/**
 * A card's star: a sleeve or a portrait in the logo's light, springing in as the [step]th piece and
 * then hanging in the air.
 */
@Composable
internal fun WrappedCover(
    url: String?,
    modifier: Modifier = Modifier,
    step: Int = 1,
    tilt: Float = 0f,
    shape: Shape = RoundedCornerShape(24.dp),
) {
    Box(
        modifier =
            modifier
                .wrappedPop(step)
                .wrappedFloat(tilt)
                .drawBehind {
                    val reach = size.maxDimension * 0.85f
                    drawCircle(
                        Brush.radialGradient(
                            0.45f to WrappedColors.Pink.copy(alpha = 0.55f),
                            0.75f to WrappedColors.Violet.copy(alpha = 0.18f),
                            1f to WrappedColors.Violet.copy(alpha = 0f),
                            radius = reach,
                        ),
                        reach,
                    )
                }.clip(shape)
                .border(2.dp, Brush.linearGradient(WrappedColors.Sweep), shape),
    ) {
        WrappedArtwork(url = url, modifier = Modifier.fillMaxSize())
    }
}

/** Everything the year has a picture for, most-played first, each used once. */
internal fun WrappedYear.covers(): List<String> {
    val all = topTracks.map { it.song.thumbnails } + topAlbums.map { it.album.thumbnails } + topArtists.map { it.artist.thumbnails }
    return all.mapNotNull { url -> url?.takeIf { it.isNotBlank() } }.distinctByArtwork()
}

/** The style of a card's one huge figure: the logo's sweep as ink. */
@Composable
internal fun wrappedFigureStyle(size: TextUnit): TextStyle =
    MaterialTheme.typography.titleLarge.copy(
        brush = Brush.linearGradient(WrappedColors.Sweep),
        fontSize = size,
        fontWeight = FontWeight.ExtraBold,
        lineHeight = 1.em,
        letterSpacing = (-0.045).em,
    )

/**
 * Distinct by the *image*, not by the URL string.
 *
 * YouTube Music hands the same sleeve back under different links, because the requested size is
 * part of the URL: a track row carries `…=w544-h544`, the artist row for the same record carries
 * `…=w120-h120`, and the fallback shape is `i.ytimg.com/vi/<id>/maxresdefault.jpg` entirely. So
 * `distinct()` on the raw string keeps the same cover two or three times — invisible in a list,
 * unmissable in a mosaic, where it reads as the year having fewer records in it than it does.
 *
 * The app already normalises that size segment when it hands artwork to the media session
 * (`JvmMediaPlayerHandlerImpl`); this is the same rule applied to a comparison instead of to a
 * request, so nothing is rewritten — the first URL for each image is the one kept and loaded.
 */
internal fun List<String>.distinctByArtwork(): List<String> = distinctBy { it.artworkKey() }

/** Everything after `=w120-h120` is a rendering instruction, not part of the image's identity. */
private val ARTWORK_SIZE_SEGMENT = Regex("=w\\d+-h\\d+[^/]*$")

/** `i.ytimg.com/vi/<id>/<anything>.jpg` — the id alone identifies the image. */
private val ARTWORK_VIDEO_ID = Regex("/vi/(?<videoId>[^/]+)/")

private fun String.artworkKey(): String =
    ARTWORK_VIDEO_ID.find(this)?.groups?.get("videoId")?.value
        ?: ARTWORK_SIZE_SEGMENT.replace(this, "")

/**
 * The small uppercase line that tells the card what it is about.
 *
 * `bodySmall` — 11sp, the smallest step in the app's own scale and the nearest one to the
 * artboards' 10px eyebrow; `labelSmall` is 14sp and reads as a subtitle rather than a label. Bold
 * is copied on because the scale's smallest step is Normal. The reel runs under
 * `ForceDarkContent`, so the colour arrives with the style and no card asks for one.
 *
 * Uppercased here rather than in the resource so translators receive an ordinary sentence, and
 * only ever on strings Wrapped alone renders: the axis and month labels it shares with the
 * Analytics screen stay as authored, or the same word would read two different ways in one app.
 */
@Composable
internal fun WrappedEyebrow(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text.uppercase(),
        style =
            MaterialTheme.typography.bodySmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.22.em,
            ),
        modifier = modifier.wrappedReveal(0),
    )
}

private val LETTERBOXED_STILL = Regex("/(hq|sd)?default\\.jpg")
private const val LETTERBOX_ZOOM = 1.36f
