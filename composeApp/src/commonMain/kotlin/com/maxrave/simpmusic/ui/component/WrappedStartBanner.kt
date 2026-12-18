package com.maxrave.simpmusic.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.simpmusic.ui.icon.Close
import com.maxrave.simpmusic.ui.icon.PlayArrow
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.screen.home.wrapped.WrappedColors
import com.maxrave.simpmusic.ui.theme.typo
import com.maxrave.simpmusic.viewModel.WrappedViewModel
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.hide
import simpmusic.composeapp.generated.resources.wrapped_entry_title
import simpmusic.composeapp.generated.resources.wrapped_opening_title

private fun DrawScope.glow(
    color: Color,
    x: Float,
) {
    val radius = size.width * 0.4f
    drawCircle(
        Brush.radialGradient(
            0f to color.copy(alpha = 0.45f),
            0.5f to color.copy(alpha = 0.13f),
            1f to color.copy(alpha = 0f),
            center = Offset(x, size.height / 2),
            radius = radius,
        ),
        radius,
        Offset(x, size.height / 2),
    )
}

/**
 * The start page's way into Wrapped. Only there around New Year, and only until it is closed;
 * Settings keeps the year for good.
 */
@Composable
fun WrappedStartBanner(
    onOpen: (year: Int) -> Unit,
    modifier: Modifier = Modifier,
    wrappedViewModel: WrappedViewModel = koinViewModel(),
) {
    val overview by wrappedViewModel.overview.collectAsStateWithLifecycle()
    val year = overview?.yearForStart ?: return

    Row(
        modifier =
            modifier
                .padding(vertical = 12.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(WrappedColors.Ground)
                .drawBehind {
                    // The app icon: red light from the left, violet from the right.
                    glow(WrappedColors.Red, 0f)
                    glow(WrappedColors.Violet, size.width)
                }.border(2.dp, Brush.horizontalGradient(WrappedColors.Sweep), RoundedCornerShape(24.dp))
                .clickable { onOpen(year) }
                .padding(start = 20.dp, end = 8.dp, top = 18.dp, bottom = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = SimpIcons.PlayArrow,
            contentDescription = null,
            tint = Color.White,
            modifier =
                Modifier
                    .clip(CircleShape)
                    .background(Brush.linearGradient(WrappedColors.Fill))
                    .padding(12.dp)
                    .size(28.dp),
        )
        Spacer(Modifier.width(18.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(Res.string.wrapped_entry_title, year.toString()),
                style = typo().titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Text(
                text = stringResource(Res.string.wrapped_opening_title),
                style = typo().bodyMedium,
                color = Color.White.copy(alpha = 0.88f),
            )
        }
        IconButton(onClick = { wrappedViewModel.markSeen(year) }) {
            Icon(SimpIcons.Close, contentDescription = stringResource(Res.string.hide), tint = Color.White)
        }
    }
}
