package app.openpulse.domain.data.model.personal

import app.openpulse.domain.data.model.pulse.PulseVideo
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow
import kotlin.time.ExperimentalTime

/** Puts search results, videos and the library in the listener's own order. Pure, on the device. */
object PersonalOrder {
    private const val MILLIS_PER_DAY = 24.0 * 60 * 60 * 1000

    /** The first results keep a lead, so a strong match is only overtaken by something well liked. */
    private const val RANK_LEAD = 4
    private const val LIKING_LIFT = 0.8

    /** A new upload counts half after this many days, next to how much its channel is liked. */
    private const val UPLOAD_HALF_LIFE_DAYS = 3.0
    private const val WATCHED = 0.1

    private const val PLACE_HALF_LIFE_DAYS = 21.0
    private const val PLACE_HOURS_SPREAD = 1.5
    private const val OTHER_KIND_OF_DAY = 0.4

    const val MAX_PLACES = 80
    private const val MAX_TIMES = 40

    /** Coming back to a page within this time is the same visit. */
    private const val SAME_VISIT_MILLIS = 30 * 60 * 1000

    /** Around 1: above for what is liked, below for what tends to be skipped. */
    fun lift(liking: Double): Double = if (liking >= 0) 1 + LIKING_LIFT * ln(1 + liking) else 1 / (1 - liking)

    /** Search results in YouTube Music's order, with what the listener likes moved up. */
    fun <T> ranked(
        items: List<T>,
        liking: (T) -> Double,
    ): List<T> =
        items.withIndex().sortedByDescending { (rank, item) -> lift(liking(item)) / (rank + RANK_LEAD) }.map { it.value }

    /** Every word typed starts a word of [text]; accents and case do not matter. */
    fun matches(
        query: String,
        text: String,
    ): Boolean {
        val typed = words(query)
        val there = words(text)
        return typed.isNotEmpty() && typed.all { word -> there.any { it.startsWith(word) } }
    }

    private fun words(text: String) = plain(text).split(' ').filter { it.isNotEmpty() }

    private fun plain(text: String): String =
        buildString {
            text.lowercase().forEach { char ->
                when (char) {
                    in "áàâäãåā" -> append('a')
                    in "éèêëēę" -> append('e')
                    in "íìîïīı" -> append('i')
                    in "óòôöõøō" -> append('o')
                    in "úùûüū" -> append('u')
                    in "çćč" -> append('c')
                    in "ñń" -> append('n')
                    in "şšś" -> append('s')
                    'ğ' -> append('g')
                    'ß' -> append("ss")
                    '\'', '’' -> Unit
                    else -> append(if (char.isLetterOrDigit()) char else ' ')
                }
            }
        }

    /**
     * Channels watched to the end move up, those left early and videos already seen move down. New
     * uploads still come before old ones; a video without a date counts by its place in the list.
     */
    fun videos(
        videos: List<PulseVideo>,
        likings: VideoLikings,
        nowMillis: Long,
    ): List<PulseVideo> =
        videos
            .withIndex()
            .sortedByDescending { (index, video) ->
                val fresh =
                    video.uploadedAt?.let { 0.5.pow((nowMillis - it).coerceAtLeast(0) / MILLIS_PER_DAY / UPLOAD_HALF_LIFE_DAYS) }
                        ?: (RANK_LEAD.toDouble() / (index + RANK_LEAD))
                fresh * lift(likings.of(video.channelId, video.channelName)) * if (likings.isWatched(video.id)) WATCHED else 1.0
            }.map { it.value }

    /** [places] with one more visit; the ones not opened for longest drop out. */
    fun opened(
        places: List<OpenedPlace>,
        place: OpenedPlace,
        now: LocalDateTime,
    ): List<OpenedPlace> {
        val before = places.firstOrNull { it.id == place.id && it.kind == place.kind }
        val times = before?.times.orEmpty()
        val sameVisit = times.lastOrNull()?.let { now.millis() - it.millis() < SAME_VISIT_MILLIS } == true
        val updated = place.copy(times = if (sameVisit) times else (times + now).takeLast(MAX_TIMES))
        return (places.filterNot { it === before } + updated)
            .sortedByDescending { it.times.lastOrNull()?.millis() ?: 0 }
            .take(MAX_PLACES)
    }

    /** What is usually opened around this time of day, on two days at least. */
    fun usualNow(
        places: List<OpenedPlace>,
        now: LocalDateTime,
        count: Int,
    ): List<OpenedPlace> =
        places
            .mapNotNull { place ->
                val near = place.times.filter { closeness(it, now) > 0.4 }
                if (near.distinctBy { it.date }.size < 2) return@mapNotNull null
                place to place.times.sumOf { closeness(it, now) * 0.5.pow((now.millis() - it.millis()) / MILLIS_PER_DAY / PLACE_HALF_LIFE_DAYS) }
            }.sortedByDescending { it.second }
            .take(count)
            .map { it.first }

    /** 1 at the very same time of day, falling off over a few hours; less on the other kind of day. */
    private fun closeness(
        at: LocalDateTime,
        now: LocalDateTime,
    ): Double {
        val apart = abs((at.hour * 60 + at.minute) - (now.hour * 60 + now.minute)) / 60.0
        val hours = min(apart, 24 - apart)
        val sameHour = exp(-hours * hours / (2 * PLACE_HOURS_SPREAD * PLACE_HOURS_SPREAD))
        val sameDay = PersonalMixKind.WEEKEND.covers(at) == PersonalMixKind.WEEKEND.covers(now)
        return if (sameDay) sameHour else sameHour * OTHER_KIND_OF_DAY
    }

    @OptIn(ExperimentalTime::class)
    private fun LocalDateTime.millis(): Long = toInstant(TimeZone.UTC).toEpochMilliseconds()
}
