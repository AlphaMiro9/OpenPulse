package com.maxrave.simpmusic.ui.screen.home.wrapped.cards

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.maxrave.simpmusic.ui.screen.home.wrapped.WrappedTokens
import com.maxrave.simpmusic.ui.screen.home.wrapped.formatCount
import com.maxrave.simpmusic.ui.screen.home.wrapped.wrappedGround
import com.maxrave.simpmusic.ui.screen.home.wrapped.wrappedReveal
import com.maxrave.simpmusic.viewModel.WrappedYear
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.wrapped_opening_days
import simpmusic.composeapp.generated.resources.wrapped_opening_lead
import simpmusic.composeapp.generated.resources.wrapped_opening_title
import simpmusic.composeapp.generated.resources.wrapped_opening_tracks

/** Card 01 — the year, with the covers that made it fanned out above. */
@Composable
fun WrappedOpeningCard(
    wrapped: WrappedYear,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().wrappedGround().padding(horizontal = WrappedTokens.ScreenPadding)) {
        CoverFan(wrapped.covers().take(FAN_SIZE), Modifier.fillMaxWidth().weight(1f))
        WrappedEyebrow(stringResource(Res.string.wrapped_opening_title))
        Spacer(Modifier.height(6.dp))
        BasicText(
            text = wrapped.year.toString(),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 64.sp, maxFontSize = YEAR_SIZE),
            style = wrappedFigureStyle(YEAR_SIZE),
            modifier = Modifier.wrappedReveal(1),
        )
        Spacer(Modifier.height(10.dp))
        OpeningLead(wrapped)
        Spacer(Modifier.height(20.dp))
    }
}

/** The favourite in front, the next two leaning out behind it. */
@Composable
private fun CoverFan(
    urls: List<String>,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = min(maxWidth * 0.56f, maxHeight * 0.62f)
        urls.drop(1).forEachIndexed { index, url ->
            val direction = if (index == 0) -1 else 1
            WrappedCover(
                url = url,
                step = 4 + index,
                tilt = 11f * direction,
                modifier = Modifier.offset(x = side * 0.5f * direction, y = side * 0.06f).size(side * 0.82f),
            )
        }
        urls.firstOrNull()?.let { WrappedCover(url = it, step = 2, tilt = -2f, modifier = Modifier.size(side)) }
    }
}

/** "Du hast OpenPulse geöffnet an 12 von 365 Tagen. 9 Songs liefen dabei." */
@Composable
private fun OpeningLead(wrapped: WrappedYear) {
    val lead = stringResource(Res.string.wrapped_opening_lead)
    val days =
        stringResource(
            Res.string.wrapped_opening_days,
            formatCount(wrapped.stats.activeDays),
            formatCount(wrapped.daysInYear),
        )
    val tracks = stringResource(Res.string.wrapped_opening_tracks, formatCount(wrapped.stats.distinctTracks))
    Text(
        text = "$lead $days. $tracks",
        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 1.5.em),
        modifier = Modifier.widthIn(max = 300.dp).wrappedReveal(3),
    )
}

private const val FAN_SIZE = 3
private val YEAR_SIZE = 132.sp
