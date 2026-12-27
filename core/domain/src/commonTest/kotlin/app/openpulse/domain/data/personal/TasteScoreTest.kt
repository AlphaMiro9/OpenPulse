package app.openpulse.domain.data.personal

import app.openpulse.domain.data.entities.analytics.query.SongPlaySample
import app.openpulse.domain.data.model.personal.SongTaste
import app.openpulse.domain.data.model.personal.TasteScore
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TasteScoreTest {
    private val now = LocalDateTime(2026, 12, 27, 20, 0)

    private fun play(
        id: String,
        at: LocalDateTime,
        listened: Long = 200,
    ) = SongPlaySample(id, at, durationSecond = 200, listenedSecond = listened)

    @Test
    fun recentPlaysOutweighOldOnes() {
        val scores =
            TasteScore.songs(
                listOf(play("new", LocalDateTime(2026, 12, 26, 20, 0)), play("old", LocalDateTime(2026, 9, 26, 20, 0))),
                emptyMap(),
                now,
            )
        assertTrue(scores.getValue("new").value > scores.getValue("old").value * 4)
    }

    @Test
    fun aSongHeardToTheEndCountsMore() {
        val at = LocalDateTime(2026, 12, 26, 20, 0)
        val scores = TasteScore.songs(listOf(play("full", at), play("part", at, listened = 50)), emptyMap(), now)
        assertTrue(scores.getValue("full").value > scores.getValue("part").value * 4)
    }

    @Test
    fun theTimeOfDayCountsAcrossMidnight() {
        val late = LocalDateTime(2026, 12, 27, 23, 0)
        val scores =
            TasteScore.songs(
                listOf(play("night", LocalDateTime(2026, 12, 27, 1, 0)), play("noon", LocalDateTime(2026, 12, 27, 12, 0))),
                emptyMap(),
                late,
            )
        assertTrue(scores.getValue("night").value > scores.getValue("noon").value)
    }

    @Test
    fun resetForgetsPlaysAndLikesFromBefore() {
        val before = LocalDateTime(2026, 12, 20, 20, 0)
        val since = LocalDateTime(2026, 12, 25, 0, 0)
        val scores =
            TasteScore.songs(
                listOf(play("before", before), play("after", LocalDateTime(2026, 12, 26, 20, 0))),
                mapOf("likedBefore" to before, "likedUndated" to null, "likedAfter" to LocalDateTime(2026, 12, 26, 8, 0)),
                now,
                since,
            )
        assertEquals(setOf("after", "likedAfter"), scores.keys)
    }

    @Test
    fun manySongsBeatOneOnRepeat() {
        val songs = mapOf("loop" to SongTaste(12.0)) + (1..6).associate { "s$it" to SongTaste(2.0) }
        val artists = TasteScore.artists(songs, { listOf(if (it == "loop") "one" else "many") }, emptyList(), emptyList())
        assertTrue(artists.getValue("many") > artists.getValue("one"))
    }

    @Test
    fun picksCountWithoutAnyHistory() {
        val artists = TasteScore.artists(emptyMap(), { emptyList() }, picked = listOf("a"), followed = listOf("b"))
        assertTrue(artists.getValue("a") > artists.getValue("b"))
    }

    @Test
    fun sourcesTakeTurnsWithoutRepeats() {
        assertEquals(listOf(1, 4, 2, 3), TasteScore.inTurn(listOf(listOf(1, 2, 3), listOf(4, 1))) { it })
    }

    @Test
    fun oneArtistCannotFillTheRow() {
        assertEquals(listOf("a1", "a2", "b1"), TasteScore.atMost(2, listOf("a1", "a2", "a3", "b1")) { it.first() })
    }

    @Test
    fun oneSkipDoesNotSinkAFavourite() {
        val plays = (1..10).map { play("fav", LocalDateTime(2026, 12, 10 + it, 20, 0)) } + play("fav", LocalDateTime(2026, 12, 26, 9, 0), 5)
        val before = TasteScore.songs(plays.dropLast(1), emptyMap(), now).getValue("fav")
        val after = TasteScore.songs(plays, emptyMap(), now).getValue("fav")
        assertTrue(after.value < before.value && after.value > before.value * 0.8)
        assertTrue(!after.unwanted)
    }

    @Test
    fun aSongOnlySkippedIsUnwanted() {
        val song = TasteScore.songs(listOf(play("no", LocalDateTime(2026, 12, 26, 20, 0), 5)), emptyMap(), now).getValue("no")
        assertTrue(song.unwanted)
        assertEquals(0.0, song.value)
    }

    @Test
    fun anInstantSkipSaysMoreThanALateOne() {
        val at = LocalDateTime(2026, 12, 26, 20, 0)
        val instant = TasteScore.songs(listOf(play("a", at, 2)), emptyMap(), now).getValue("a")
        val late = TasteScore.songs(listOf(play("a", at, 38)), emptyMap(), now).getValue("a")
        assertTrue(instant.against > late.against)
    }

    @Test
    fun skippingThroughTheQueueCountsLessPerSong() {
        val alone = TasteScore.songs(listOf(play("s1", LocalDateTime(2026, 12, 26, 20, 0), 5)), emptyMap(), now)
        val spree = TasteScore.songs((1..9).map { play("s$it", LocalDateTime(2026, 12, 26, 20, 0, it * 5), 5) }, emptyMap(), now)
        assertEquals(alone.getValue("s1").against / 3, spree.getValue("s1").against, 0.01)
    }

    @Test
    fun anArtistSkippedOnManySongsGoesBelowZero() {
        val skips = (1..4).map { play("s$it", LocalDateTime(2026, 12, 20 + it, 20, 0), 5) }
        val artists = TasteScore.artists(TasteScore.songs(skips, emptyMap(), now), { listOf("artist") }, emptyList(), emptyList())
        assertTrue(artists.getValue("artist") < -1)
    }

    @Test
    fun returningOnOtherDaysBeatsRepeatingAtOnce() {
        val days = (20..23).map { play("days", LocalDateTime(2026, 12, it, 20, 0)) }
        val loop = (0..3).map { play("loop", LocalDateTime(2026, 12, 23, 20, it * 4)) }
        val scores = TasteScore.songs(days + loop, emptyMap(), now)
        assertTrue(scores.getValue("days").value > scores.getValue("loop").value)
    }

    @Test
    fun opennessFollowsHowNewSongsGoDown() {
        val at = LocalDateTime(2026, 12, 26, 20, 0)
        val enjoyed = TasteScore.openness((1..30).map { play("s$it", at) })
        val skipped = TasteScore.openness((1..30).map { play("s$it", at, 5) })
        assertEquals(0.5, TasteScore.openness(emptyList()))
        assertTrue(enjoyed > 0.8 && skipped < 0.2)
    }

    @Test
    fun skippedTodayStaysAwayAndOldFavouritesReturn() {
        val skipped = SongTaste(liking = 9.0, lastSkipped = LocalDateTime(2026, 12, 27, 12, 0))
        assertEquals(0.0, TasteScore.rested(skipped, now))
        val old = SongTaste(liking = 0.5, lasting = 6.0, lastHeard = LocalDateTime(2026, 10, 1, 12, 0))
        assertTrue(TasteScore.forgotten(old, now))
        assertTrue(!TasteScore.forgotten(old.copy(against = 2.0), now))
    }

    @Test
    fun whatSeveralSourcesNameComesFirst() {
        val merged = TasteScore.agree(listOf(listOf("a", "x"), listOf("b", "x"), listOf("c", "no")), { it }) { if (it == "no") 0.0 else 1.0 }
        assertEquals(listOf("x", "a", "b", "c"), merged)
    }

    @Test
    fun theDrawFavoursTheStrongest() {
        val first = (1..500).count { seed -> TasteScore.draw(listOf("weak", "strong"), seed, { it }) { if (it == "weak") 1.0 else 9.0 }.first() == "strong" }
        assertTrue(first in 400..490)
    }
}
