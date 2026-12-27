package app.openpulse.domain.data.model.personal

import app.openpulse.domain.data.entities.analytics.query.SongPlaySample
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.time.ExperimentalTime

/** What the listener's own behaviour says about one song. */
data class SongTaste(
    /** Evidence for the song: how much of it was heard, how often, how lately, and likes. */
    val liking: Double = 0.0,
    /** Evidence against it: left early, the earlier the stronger. */
    val against: Double = 0.0,
    /** Like [liking], but fading slowly: tells an old favourite from a song that never mattered. */
    val lasting: Double = 0.0,
    val lastHeard: LocalDateTime? = null,
    val lastSkipped: LocalDateTime? = null,
) {
    /** One skip barely moves a song heard often, but sinks one that has little else going for it. */
    val value: Double get() = liking * (liking + 1) / (liking + 1 + against)

    /** Skipped more than it was enjoyed. */
    val unwanted: Boolean get() = against > liking
}

/** The arithmetic behind the personal start page. Pure, on the device, from its own history. */
object TasteScore {
    /** A play counts half after this many days, so the page follows what is heard now. */
    private const val HALF_LIFE_DAYS = 30.0
    private const val LASTING_HALF_LIFE_DAYS = 240.0
    private const val MILLIS_PER_DAY = 24.0 * 60 * 60 * 1000

    /** A like is worth this many full plays on the day it is given, and fades more slowly. */
    private const val LIKE = 3.0
    private const val LIKE_HALF_LIFE_DAYS = 180.0

    /** A play at this very time of day counts up to this much more, falling off over a few hours. */
    private const val SAME_HOUR = 0.5
    private const val HOURS_SPREAD = 2.5

    /** The same kind of day, working day or weekend, counts a little more. */
    private const val SAME_KIND_OF_DAY = 1.15

    /** Coming back to a song on another day says more than hearing it again right away. */
    private const val RETURNING = 0.25

    /** Below [SKIPPED] of a song it was skipped; up to [ABANDONED] leaving it still counts against it a little. */
    private const val SKIPPED = 0.2
    private const val ABANDONED = 0.5

    private const val FINISHED = 0.85

    /** So many plays' worth of doubt before a song counts as one for a certain time of day. */
    private const val LEANING_DOUBT = 1.5

    /** Skips this close together are a search for something else, not that many verdicts. */
    private const val SEARCHING_MILLIS = 5L * 60 * 1000

    private const val PICKED = 2.0
    private const val FOLLOWED = 1.0

    /** A guest on a song gets part of what its main artist gets. */
    private const val GUEST = 0.4

    /** What each song has going for and against it, from its plays, skips and likes after [since]. */
    fun songs(
        plays: List<SongPlaySample>,
        likes: Map<String, LocalDateTime?>,
        now: LocalDateTime,
        since: LocalDateTime? = null,
    ): Map<String, SongTaste> {
        val counted = plays.filter { since == null || it.timestamp >= since }.sortedBy { it.timestamp }
        val skipTimes = counted.filter { it.share() < SKIPPED }.map { it.timestamp.millis() }
        val songs = HashMap<String, SongTaste>()
        counted.groupBy { it.videoId }.forEach { (videoId, events) ->
            var liking = 0.0
            var against = 0.0
            var lasting = 0.0
            events.forEach { event ->
                val share = event.share()
                val faded = faded(event.timestamp, now, HALF_LIFE_DAYS)
                if (share >= SKIPPED) {
                    liking += share * faded * fitsNow(event.timestamp, now)
                    lasting += share * faded(event.timestamp, now, LASTING_HALF_LIFE_DAYS)
                }
                if (share < ABANDONED) {
                    val around = if (share < SKIPPED) skipTimes.countWithin(event.timestamp.millis(), SEARCHING_MILLIS) else 1
                    against += (ABANDONED - share) / ABANDONED * faded / sqrt(around.toDouble())
                }
            }
            val heard = events.filter { it.share() >= SKIPPED }
            val days = heard.distinctBy { it.timestamp.date }.size
            songs[videoId] =
                SongTaste(
                    liking = liking * (1 + RETURNING * ln(days.coerceAtLeast(1).toDouble())),
                    against = against,
                    lasting = lasting,
                    lastHeard = heard.lastOrNull()?.timestamp,
                    lastSkipped = events.lastOrNull { it.share() < SKIPPED }?.timestamp,
                )
        }
        likes.forEach { (videoId, at) ->
            if (since != null && (at == null || at < since)) return@forEach
            val worth = LIKE * if (at == null) 0.5 else faded(at, now, LIKE_HALF_LIFE_DAYS)
            val song = songs[videoId] ?: SongTaste()
            songs[videoId] = song.copy(liking = song.liking + worth, lasting = song.lasting + LIKE)
        }
        return songs
    }

    /**
     * How much each artist (channel id) is liked; below zero, the listener keeps skipping them. Each
     * song adds the logarithm of its score, so one song on repeat does not outweigh an artist of whom
     * many songs are heard.
     */
    fun artists(
        songs: Map<String, SongTaste>,
        artistsOf: (videoId: String) -> List<String>,
        picked: Collection<String>,
        followed: Collection<String>,
    ): Map<String, Double> {
        val scores = HashMap<String, Double>()
        songs.forEach { (videoId, song) ->
            val worth = ln(1 + song.value) - ln(1 + (song.against - song.liking).coerceAtLeast(0.0))
            artistsOf(videoId).distinct().forEachIndexed { index, artist ->
                scores[artist] = (scores[artist] ?: 0.0) + worth * if (index == 0) 1.0 else GUEST
            }
        }
        picked.forEach { scores[it] = (scores[it] ?: 0.0) + PICKED }
        followed.forEach { scores[it] = (scores[it] ?: 0.0) + FOLLOWED }
        return scores
    }

    /**
     * How well new songs go down, 0..1: of the songs met for the first time, the share that was heard
     * and not skipped. Starts in the middle and needs some evidence to move.
     */
    fun openness(
        plays: List<SongPlaySample>,
        since: LocalDateTime? = null,
    ): Double {
        val first =
            plays
                .filter { since == null || it.timestamp >= since }
                .groupBy { it.videoId }
                .map { (_, events) -> events.minBy { it.timestamp } }
                .sortedByDescending { it.timestamp }
                .take(100)
        return (first.count { it.share() >= ABANDONED } + 5.0) / (first.size + 10.0)
    }

    /** How much a song suits this moment: one heard just now can rest, one skipped today stays away. */
    fun rested(
        song: SongTaste,
        now: LocalDateTime,
    ): Double {
        val sinceSkip = song.lastSkipped?.let { now.millis() - it.millis() } ?: Long.MAX_VALUE
        val sinceHeard = song.lastHeard?.let { now.millis() - it.millis() } ?: Long.MAX_VALUE
        return when {
            sinceSkip < MILLIS_PER_DAY -> 0.0
            sinceHeard < MILLIS_PER_DAY / 8 -> 0.3
            else -> 1.0
        }
    }

    /** Once heard a lot, then not for a month, and never turned away: worth bringing back. */
    fun forgotten(
        song: SongTaste,
        now: LocalDateTime,
    ): Boolean =
        !song.unwanted && song.lasting >= 3 && song.lastHeard != null &&
            now.millis() - song.lastHeard.millis() > 30 * MILLIS_PER_DAY

    /**
     * How much more than usual each song is heard at the time [moment] stands for: 1 is no more than
     * the rest of the music, 3 three times as much. A single play moves it only a little.
     */
    fun leanings(
        plays: List<SongPlaySample>,
        moment: PersonalMixKind,
        now: LocalDateTime,
        since: LocalDateTime? = null,
    ): Map<String, Double> {
        val weighed =
            plays
                .filter { it.share() >= SKIPPED && (since == null || it.timestamp >= since) }
                .map { it to it.share() * faded(it.timestamp, now, LASTING_HALF_LIFE_DAYS) }
        val all = weighed.sumOf { it.second }
        val usual = if (all > 0) weighed.filter { moment.covers(it.first.timestamp) }.sumOf { it.second } / all else 0.0
        if (usual <= 0) return emptyMap()
        return weighed
            .groupBy { it.first.videoId }
            .mapValues { (_, events) ->
                val then = events.filter { moment.covers(it.first.timestamp) }.sumOf { it.second }
                ((then + usual * LEANING_DOUBT) / (events.sumOf { it.second } + LEANING_DOUBT) / usual).coerceIn(0.2, 4.0)
            }
    }

    /** What was heard or watched to its end, or nearly. */
    fun finished(plays: List<SongPlaySample>): Set<String> = plays.filter { it.share() >= FINISHED }.mapTo(HashSet()) { it.videoId }

    /** Whole weeks since [at]. */
    fun weeksSince(
        at: LocalDateTime,
        now: LocalDateTime,
    ): Int = ((now.millis() - at.millis()) / MILLIS_PER_DAY / 7).toInt()

    /**
     * A draw in which the heavier entries tend to come first, so the page changes without becoming
     * random. The same [seed] gives the same order, and hiding one entry leaves the others in place.
     */
    fun <T> draw(
        items: List<T>,
        seed: Int,
        id: (T) -> String,
        weight: (T) -> Double,
    ): List<T> =
        items
            .filter { weight(it) > 0 }
            .sortedByDescending { item ->
                val chance = Random(id(item).hashCode() xor seed).nextDouble().coerceAtLeast(1e-12)
                ln(chance) / weight(item)
            }

    /**
     * Merges several rankings into one. What several of them name rises to the top, and [liking]
     * lifts or lowers an entry by what is known about it; at zero or below it is left out.
     */
    fun <T> agree(
        lists: List<List<T>>,
        key: (T) -> Any,
        liking: (T) -> Double,
    ): List<T> {
        val scores = LinkedHashMap<Any, Pair<T, Double>>()
        lists.forEach { list ->
            list.distinctBy(key).forEachIndexed { rank, item ->
                val before = scores[key(item)]
                scores[key(item)] = (before?.first ?: item) to (before?.second ?: 0.0) + 1.0 / (rank + 10)
            }
        }
        return scores.values
            .map { (item, score) -> item to score * liking(item) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    /** Takes from [lists] in turn, so every source gets its place, leaving out what [key] saw before. */
    fun <T> inTurn(
        lists: List<List<T>>,
        key: (T) -> Any,
    ): List<T> {
        val seen = HashSet<Any>()
        return (0 until (lists.maxOfOrNull { it.size } ?: 0))
            .flatMap { row -> lists.mapNotNull { it.getOrNull(row) } }
            .filter { seen.add(key(it)) }
    }

    /** Drops what goes over [max] entries of one [group], keeping the order. */
    fun <T> atMost(
        max: Int,
        items: List<T>,
        group: (T) -> Any?,
    ): List<T> {
        val counts = HashMap<Any, Int>()
        return items.filter { item ->
            val name = group(item) ?: return@filter true
            val count = (counts[name] ?: 0) + 1
            counts[name] = count
            count <= max
        }
    }

    private fun SongPlaySample.share(): Double =
        if (durationSecond > 0) (listenedSecond.toDouble() / durationSecond).coerceIn(0.0, 1.0) else 1.0

    /** More for the time of day and the kind of day it is now, as the same music fits again. */
    private fun fitsNow(
        at: LocalDateTime,
        now: LocalDateTime,
    ): Double {
        val apart = abs((at.hour * 60 + at.minute) - (now.hour * 60 + now.minute)) / 60.0
        val hours = min(apart, 24 - apart)
        val sameHour = 1 + SAME_HOUR * exp(-hours * hours / (2 * HOURS_SPREAD * HOURS_SPREAD))
        return if (at.isWeekend() == now.isWeekend()) sameHour * SAME_KIND_OF_DAY else sameHour
    }

    // Saturday and Sunday are the last two of the seven.
    private fun LocalDateTime.isWeekend() = dayOfWeek.ordinal >= 5

    /** How many of these sorted times lie within [span] of [at], itself included. */
    private fun List<Long>.countWithin(
        at: Long,
        span: Long,
    ): Int {
        fun firstFrom(limit: Long) = binarySearch { if (it < limit) -1 else 1 }.let { -it - 1 }
        return (firstFrom(at + span + 1) - firstFrom(at - span)).coerceAtLeast(1)
    }

    // Both are wall clocks read as UTC, so their difference is right whatever the time zone.
    @OptIn(ExperimentalTime::class)
    private fun LocalDateTime.millis(): Long = toInstant(TimeZone.UTC).toEpochMilliseconds()

    private fun faded(
        at: LocalDateTime,
        now: LocalDateTime,
        halfLifeDays: Double,
    ): Double = 0.5.pow(((now.millis() - at.millis()) / MILLIS_PER_DAY).coerceAtLeast(0.0) / halfLifeDays)
}
