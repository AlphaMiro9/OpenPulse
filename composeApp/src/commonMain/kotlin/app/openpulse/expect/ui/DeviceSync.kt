package app.openpulse.expect.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.openpulse.domain.data.model.devicesync.PendingSettings
import app.openpulse.ui.theme.typo
import org.jetbrains.compose.resources.stringResource
import openpulse.composeapp.generated.resources.Res
import openpulse.composeapp.generated.resources.ai_provider
import openpulse.composeapp.generated.resources.combine_local_and_youtube_liked_songs
import openpulse.composeapp.generated.resources.content_country
import openpulse.composeapp.generated.resources.custom_ai_model_id
import openpulse.composeapp.generated.resources.custom_color
import openpulse.composeapp.generated.resources.enable_animated_artwork
import openpulse.composeapp.generated.resources.enable_canvas
import openpulse.composeapp.generated.resources.enable_sponsor_block
import openpulse.composeapp.generated.resources.enable_spotify_lyrics
import openpulse.composeapp.generated.resources.endless_queue
import openpulse.composeapp.generated.resources.help_build_lyrics_database
import openpulse.composeapp.generated.resources.home_limit
import openpulse.composeapp.generated.resources.keep_your_youtube_playlist_offline
import openpulse.composeapp.generated.resources.local_tracking_title
import openpulse.composeapp.generated.resources.lyrics_romanization
import openpulse.composeapp.generated.resources.lyrics_style
import openpulse.composeapp.generated.resources.main_lyrics_provider
import openpulse.composeapp.generated.resources.now_playing_style
import openpulse.composeapp.generated.resources.play_explicit_content
import openpulse.composeapp.generated.resources.preferred_audio_language
import openpulse.composeapp.generated.resources.radio_audio_only
import openpulse.composeapp.generated.resources.sync_follow_to_youtube
import openpulse.composeapp.generated.resources.theme
import openpulse.composeapp.generated.resources.theme_color
import openpulse.composeapp.generated.resources.translation_language
import openpulse.composeapp.generated.resources.use_ai_translation
import openpulse.composeapp.generated.resources.youtube_subtitle_language
import openpulse.composeapp.generated.resources.day_s_ago
import openpulse.composeapp.generated.resources.hour_s_ago
import openpulse.composeapp.generated.resources.library_sync_apply_question
import openpulse.composeapp.generated.resources.library_sync_apply_restart
import openpulse.composeapp.generated.resources.library_sync_just_now
import openpulse.composeapp.generated.resources.library_sync_minutes_ago
import openpulse.composeapp.generated.resources.library_sync_not_now
import openpulse.composeapp.generated.resources.library_sync_settings_from
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** Whether this device can scan a code; one that cannot takes it as text. */
expect val canScanCodes: Boolean

/** The camera looking for a QR code, asking for its permission first. Draws nothing on Desktop. */
@Composable
expect fun CodeScanner(
    onCode: (String) -> Unit,
    modifier: Modifier = Modifier,
)

/** Restarts the app after synced settings were written, the same way a restored backup does. */
expect fun restartAfterSyncedSettings()

/** "3 min ago" for an epoch-millisecond time. */
@OptIn(ExperimentalTime::class)
@Composable
internal fun syncedAgo(millis: Long): String {
    val minutes = (Clock.System.now().toEpochMilliseconds() - millis).coerceAtLeast(0) / 60_000
    return when {
        minutes < 1 -> stringResource(Res.string.library_sync_just_now)
        minutes < 60 -> stringResource(Res.string.library_sync_minutes_ago, minutes.toInt())
        minutes < 24 * 60 -> stringResource(Res.string.hour_s_ago, (minutes / 60).toInt())
        else -> stringResource(Res.string.day_s_ago, (minutes / (24 * 60)).toInt())
    }
}

/** The name the setting carries in Settings; keys without one there are not worth naming. */
private val settingNames =
    mapOf(
        "lyrics_provider" to Res.string.main_lyrics_provider,
        "translation_language" to Res.string.translation_language,
        "use_translation_language" to Res.string.translation_language,
        "use_ai_translation" to Res.string.use_ai_translation,
        "romanization_languages" to Res.string.lyrics_romanization,
        "spotify_lyrics" to Res.string.enable_spotify_lyrics,
        "lyrics_style" to Res.string.lyrics_style,
        "preferred_audio_language" to Res.string.preferred_audio_language,
        "help_build_lyrics_database" to Res.string.help_build_lyrics_database,
        "theme_mode" to Res.string.theme,
        "theme_color_source" to Res.string.theme_color,
        "custom_theme_color" to Res.string.custom_color,
        "now_playing_style" to Res.string.now_playing_style,
        "home_limit" to Res.string.home_limit,
        "explicit_content_enabled" to Res.string.play_explicit_content,
        "location" to Res.string.content_country,
        "radio_audio_only" to Res.string.radio_audio_only,
        "endless_queue" to Res.string.endless_queue,
        "sponsor_block_enabled" to Res.string.enable_sponsor_block,
        "am_animated_artwork" to Res.string.enable_animated_artwork,
        "keep_youtube_playlist_offline" to Res.string.keep_your_youtube_playlist_offline,
        "combine_local_and_youtube_liked" to Res.string.combine_local_and_youtube_liked_songs,
        "sync_follow_to_youtube" to Res.string.sync_follow_to_youtube,
        "local_tracking_enabled" to Res.string.local_tracking_title,
        "ai_provider" to Res.string.ai_provider,
        "custom_model_id" to Res.string.custom_ai_model_id,
        "youtube_subtitle_language" to Res.string.youtube_subtitle_language,
        "spotify_canvas" to Res.string.enable_canvas,
    )

/** A problem worded for the user, with an optional fix next to it. */
@Composable
internal fun SyncProblemBox(
    text: String,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.errorContainer)
                .padding(12.dp),
    ) {
        Text(text = text, style = typo().bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
        if (action != null) {
            TextButton(onClick = onAction, modifier = Modifier.align(Alignment.End)) {
                Text(text = action, color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }
}

/** The other device's settings, named one per line, with Not now / Apply & restart. */
@Composable
internal fun PendingSettingsCard(
    pending: PendingSettings,
    differ: String,
    onNotNow: () -> Unit,
    onApply: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(text = stringResource(Res.string.library_sync_settings_from, pending.fromName), style = typo().titleSmall)
        Text(text = differ, style = typo().bodySmall)
        pending.keys.mapNotNull { settingNames[it] }.distinct().forEach {
            Text(text = "• ${stringResource(it)}", style = typo().bodyMedium)
        }
        Text(text = stringResource(Res.string.library_sync_apply_question), style = typo().bodySmall)
        Row(modifier = Modifier.align(Alignment.End)) {
            TextButton(onClick = onNotNow) { Text(text = stringResource(Res.string.library_sync_not_now), color = LocalContentColor.current) }
            TextButton(onClick = onApply) { Text(text = stringResource(Res.string.library_sync_apply_restart), color = LocalContentColor.current) }
        }
    }
}
