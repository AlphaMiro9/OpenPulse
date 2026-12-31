package app.openpulse.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.openpulse.domain.data.model.devicesync.ResumeOffer
import app.openpulse.ui.icon.Close
import app.openpulse.ui.icon.PlayArrow
import app.openpulse.ui.icon.SimpIcons
import app.openpulse.ui.theme.ArtworkShape
import app.openpulse.ui.theme.typo
import app.openpulse.viewModel.DeviceSyncViewModel
import coil3.compose.AsyncImage
import openpulse.composeapp.generated.resources.Res
import openpulse.composeapp.generated.resources.library_sync_not_now
import openpulse.composeapp.generated.resources.op_resume_from
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** The song another device stopped at, one tap away from going on here. */
@Composable
fun ResumeOfferCard(
    modifier: Modifier = Modifier,
    viewModel: DeviceSyncViewModel = koinViewModel(),
) {
    val offer by viewModel.resumeOffer.collectAsStateWithLifecycle()
    // Still drawn while the card folds away.
    var last by remember { mutableStateOf<ResumeOffer?>(null) }
    offer?.let { last = it }
    AnimatedVisibility(offer != null, modifier) {
        val shown = last ?: return@AnimatedVisibility
        val minutes = shown.positionMs / 60_000
        val seconds = (shown.positionMs / 1000 % 60).toString().padStart(2, '0')
        Row(
            Modifier
                .padding(vertical = 8.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable(onClick = viewModel::resume)
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(
                model = shown.thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(52.dp).clip(ArtworkShape).background(MaterialTheme.colorScheme.surfaceContainerHighest),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(Res.string.op_resume_from, shown.fromName),
                    style = typo().bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    shown.title,
                    style = typo().titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOf(shown.artist, "$minutes:$seconds").filter { it.isNotBlank() }.joinToString(" · "),
                    style = typo().bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(SimpIcons.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(28.dp))
            IconButton(onClick = viewModel::dismissResume) {
                Icon(
                    SimpIcons.Close,
                    contentDescription = stringResource(Res.string.library_sync_not_now),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
