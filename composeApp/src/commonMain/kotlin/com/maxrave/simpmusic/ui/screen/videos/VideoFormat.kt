package com.maxrave.simpmusic.ui.screen.videos

import androidx.compose.runtime.Composable
import com.maxrave.domain.data.model.pulse.PulseVideo
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.op_ago_days
import simpmusic.composeapp.generated.resources.op_ago_hours
import simpmusic.composeapp.generated.resources.op_ago_minutes
import simpmusic.composeapp.generated.resources.op_ago_months
import simpmusic.composeapp.generated.resources.op_ago_weeks
import simpmusic.composeapp.generated.resources.op_ago_years
import simpmusic.composeapp.generated.resources.op_count_billion
import simpmusic.composeapp.generated.resources.op_count_million
import simpmusic.composeapp.generated.resources.op_count_thousand
import simpmusic.composeapp.generated.resources.op_decimal_separator
import simpmusic.composeapp.generated.resources.op_just_now
import kotlin.time.Clock

/** A short count in the app language: "12,3 Tsd." in German, "12.3K" in English. */
@Composable
fun compactCount(count: Long): String {
    val (unit, res) =
        when {
            count >= 1_000_000_000 -> 1_000_000_000L to Res.string.op_count_billion
            count >= 1_000_000 -> 1_000_000L to Res.string.op_count_million
            count >= 1_000 -> 1_000L to Res.string.op_count_thousand
            else -> return count.toString()
        }
    val tenths = count * 10 / unit
    val whole = tenths / 10
    val fraction = tenths % 10
    val number =
        if (fraction == 0L || whole >= 100) {
            whole.toString()
        } else {
            "$whole${stringResource(Res.string.op_decimal_separator)}$fraction"
        }
    return stringResource(res, number)
}

/**
 * When the video went up, in the app language ("vor 6 Tagen"). Falls back to YouTube's own text
 * only when the extractor could not read a date.
 */
@Composable
fun uploadedAgo(video: PulseVideo): String? {
    val at = video.uploadedAt ?: return video.uploadedText
    val minutes = ((Clock.System.now().toEpochMilliseconds() - at) / 60_000).coerceAtLeast(0)
    val hours = minutes / 60
    val days = hours / 24
    return when {
        minutes < 1 -> stringResource(Res.string.op_just_now)
        hours < 1 -> pluralStringResource(Res.plurals.op_ago_minutes, minutes.toInt(), minutes.toInt())
        days < 1 -> pluralStringResource(Res.plurals.op_ago_hours, hours.toInt(), hours.toInt())
        days < 7 -> pluralStringResource(Res.plurals.op_ago_days, days.toInt(), days.toInt())
        days < 30 -> (days / 7).toInt().let { pluralStringResource(Res.plurals.op_ago_weeks, it, it) }
        days < 365 -> (days / 30).toInt().let { pluralStringResource(Res.plurals.op_ago_months, it, it) }
        else -> (days / 365).toInt().let { pluralStringResource(Res.plurals.op_ago_years, it, it) }
    }
}
