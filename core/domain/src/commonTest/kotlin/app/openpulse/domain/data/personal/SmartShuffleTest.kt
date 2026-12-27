package app.openpulse.domain.data.personal

import app.openpulse.domain.data.model.personal.ShuffleTaste
import app.openpulse.domain.data.model.personal.SkipWatch
import app.openpulse.domain.data.model.personal.SmartShuffle
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SmartShuffleTest {
    // An item is "artist-number".
    private fun shuffle(
        items: List<String>,
        seed: Int,
        after: String? = null,
    ) = SmartShuffle.order(items, { it }, { it.substringBefore('-') }, after, Random(seed))

    @AfterTest
    fun forget() {
        SmartShuffle.taste = null
    }

    @Test
    fun everySongPlaysExactlyOnce() {
        SmartShuffle.taste = ShuffleTaste(mapOf("a-1" to 5.0, "b-1" to 0.1), mapOf("c" to 2.0))
        val items = listOf("a", "b", "c", "d").flatMap { artist -> (1..9).map { "$artist-$it" } }
        repeat(50) { assertEquals(items.sorted(), shuffle(items, it).sorted()) }
    }

    @Test
    fun anArtistNeverFollowsThemselvesWhileItCanBeAvoided() {
        SmartShuffle.taste = ShuffleTaste(emptyMap(), mapOf("a" to 6.0))
        // Half of all songs by one artist: just about possible to keep apart.
        val items = (1..10).map { "a-$it" } + (1..5).map { "b-$it" } + (1..5).map { "c-$it" }
        repeat(200) { seed ->
            shuffle(items, seed, after = "b").map { it.substringBefore('-') }.zipWithNext().forEach { (one, next) -> assertTrue(one != next) }
        }
    }

    @Test
    fun theArtistPlayingDoesNotComeFirst() {
        SmartShuffle.taste = ShuffleTaste(emptyMap(), mapOf("a" to 9.0))
        repeat(100) { assertFalse(shuffle(listOf("a-1", "a-2", "b-1", "c-1"), it, after = "A, Someone").first().startsWith("a")) }
    }

    @Test
    fun oneArtistAloneStillShuffles() {
        SmartShuffle.taste = ShuffleTaste(emptyMap(), emptyMap())
        val album = (1..12).map { "a-$it" }
        assertTrue(shuffle(album, 1) != shuffle(album, 2))
    }

    @Test
    fun favouritesComeEarlierAndSkippedOnesLater() {
        SmartShuffle.taste = ShuffleTaste(mapOf("a-1" to 4.0, "b-1" to 0.2), emptyMap())
        val items = ('a'..'t').map { "$it-1" }
        val orders = (1..400).map { shuffle(items, it) }
        val loved = orders.map { it.indexOf("a-1") }.average()
        val skipped = orders.map { it.indexOf("b-1") }.average()
        assertTrue(loved < 5, "$loved")
        assertTrue(skipped > 13, "$skipped")
    }

    @Test
    fun aLongQueueIsShuffledQuickly() {
        SmartShuffle.taste = ShuffleTaste(emptyMap(), emptyMap())
        val items = (1..5000).map { "${it % 900}-$it" }
        val time = kotlin.time.measureTime { shuffle(items, 1) }
        assertTrue(time.inWholeMilliseconds < 1500, "$time")
    }

    @Test
    fun twoSkipsInARowTurnTheRadio() {
        val watch = SkipWatch()
        assertEquals(SkipWatch.Answer.FAVOURITE, watch.skipped(0))
        assertEquals(SkipWatch.Answer.TURN, watch.skipped(5_000))
        assertEquals(SkipWatch.Answer.NOTHING, watch.skipped(9_000))
        assertEquals(SkipWatch.Answer.TURN, watch.skipped(12_000))
    }

    @Test
    fun anEnjoyedSongOrALongPauseStartsOver() {
        val watch = SkipWatch()
        watch.skipped(0)
        assertFalse(watch.heard(0.3))
        assertTrue(watch.heard(0.9))
        assertEquals(SkipWatch.Answer.FAVOURITE, watch.skipped(5_000))
        assertEquals(SkipWatch.Answer.FAVOURITE, watch.skipped(5_000 + 21L * 60 * 1000))
    }
}
