package com.maxrave.simpmusic.ui.screen.home.wrapped.cards

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.maxrave.simpmusic.ui.screen.home.wrapped.WrappedEqualizer
import com.maxrave.simpmusic.ui.screen.home.wrapped.WrappedTokens
import com.maxrave.simpmusic.ui.screen.home.wrapped.formatCount
import com.maxrave.simpmusic.ui.screen.home.wrapped.wholeDays
import com.maxrave.simpmusic.ui.screen.home.wrapped.wholeMinutes
import com.maxrave.simpmusic.ui.screen.home.wrapped.wrappedCountUp
import com.maxrave.simpmusic.ui.screen.home.wrapped.wrappedGround
import com.maxrave.simpmusic.ui.screen.home.wrapped.wrappedPop
import com.maxrave.simpmusic.ui.screen.home.wrapped.wrappedReveal
import com.maxrave.simpmusic.viewModel.WrappedYear
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.wrapped_minutes_caption
import simpmusic.composeapp.generated.resources.wrapped_minutes_title
import simpmusic.composeapp.generated.resources.wrapped_minutes_unit
import simpmusic.composeapp.generated.resources.wrapped_minutes_whole_days

/** Card 02 — one number, counting up under the logo's sound bars. */
@Composable
fun WrappedMinutesCard(
    wrapped: WrappedYear,
    modifier: Modifier = Modifier,
) {
    val seconds = wrapped.stats.listenedSeconds
    Column(modifier.fillMaxSize().wrappedGround().padding(horizontal = WrappedTokens.ScreenPadding)) {
        Spacer(Modifier.height(14.dp))
        WrappedEyebrow(stringResource(Res.string.wrapped_minutes_title))
        Spacer(Modifier.weight(0.5f))
        WrappedEqualizer(Modifier.fillMaxWidth().weight(2f).wrappedPop(1))
        Spacer(Modifier.weight(0.35f))
        val minutes = wholeMinutes(seconds)
        // Sized by the final number, so the figure keeps its size while it counts up to it.
        val figureSize =
            when (formatCount(minutes).length) {
                in 0..4 -> 112.sp
                in 5..6 -> 88.sp
                else -> 68.sp
            }
        Text(
            text = formatCount(wrappedCountUp(minutes)),
            maxLines = 1,
            softWrap = false,
            style = wrappedFigureStyle(figureSize),
            modifier = Modifier.wrappedReveal(1),
        )
        Text(
            text = stringResource(Res.string.wrapped_minutes_unit),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.3.em),
            modifier = Modifier.wrappedReveal(2),
        )
        Spacer(Modifier.weight(0.5f))
        val days = wholeDays(seconds)
        val caveat = stringResource(Res.string.wrapped_minutes_caption)
        Text(
            // "0 whole days" is nothing to be proud of, so it stays unsaid.
            text = if (days > 0) stringResource(Res.string.wrapped_minutes_whole_days, formatCount(days)) + " " + caveat else caveat,
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 1.55.em),
            modifier = Modifier.wrappedReveal(6),
        )
        Spacer(Modifier.weight(0.4f))
    }
}
