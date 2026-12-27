package app.openpulse.domain.data.personal

import app.openpulse.domain.data.entities.analytics.query.SongPlaySample
import app.openpulse.domain.data.model.personal.OpenedPlace
import app.openpulse.domain.data.model.personal.PersonalMixKind
import app.openpulse.domain.data.model.personal.PersonalOrder
import app.openpulse.domain.data.model.personal.SoundMemory
import app.openpulse.domain.data.model.personal.SoundProfile
import app.openpulse.domain.data.model.personal.TasteScore
import app.openpulse.domain.data.model.personal.VideoLikings
import app.openpulse.domain.data.model.pulse.PulseVideo
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PersonalOrderTest {
    private val now = LocalDateTime(2026, 12, 23, 20, 0) // a Wednesday

    @Test
    fun everyHourBelongsToOnePartOfTheDay() {
        (0..23).forEach { hour ->
            assertEquals(1, PersonalMixKind.momentsAt(LocalDateTime(2026, 12, 23, hour, 0)).size)
            assertEquals(2, PersonalMixKind.momentsAt(LocalDateTime(2026, 12, 26, hour, 0)).size)
        }
    }

    @Test
    fun aSongHeardInTheEveningLeansToTheEvening() {
        fun play(
            id: String,
            day: Int,
            hour: Int,
        ) = SongPlaySample(id, LocalDateTime(2026, 12, day, hour, 0), 200, 200)
        val plays = (14..18).flatMap { listOf(play("calm", it, 21), play("wake", it, 7), play("any", it, if (it % 2 == 0) 7 else 21)) }
        val leanings = TasteScore.leanings(plays, PersonalMixKind.EVENING, now)
        assertTrue(leanings.getValue("calm") > 1.4)
        assertTrue(leanings.getValue("wake") < 0.6)
        assertTrue(leanings.getValue("any") in 0.7..1.3)
        assertTrue(TasteScore.leanings(plays, PersonalMixKind.WEEKEND, now).isEmpty())
    }

    @Test
    fun likedResultsMoveUpAndOthersKeepTheirOrder() {
        val items = listOf("a", "b", "c", "d", "e", "f")
        assertEquals(items, PersonalOrder.ranked(items) { 0.0 })
        assertEquals(listOf("e", "a", "b", "c", "d", "f"), PersonalOrder.ranked(items) { if (it == "e") 8.0 else 0.0 })
        assertEquals("b", PersonalOrder.ranked(items) { if (it == "a") -2.0 else 0.0 }.first())
    }

    @Test
    fun typedWordsMatchTheStartOfWords() {
        assertTrue(PersonalOrder.matches("beyon", "Beyoncé"))
        assertTrue(PersonalOrder.matches("me all", "All of Me John Legend"))
        assertTrue(PersonalOrder.matches("dont", "Don't Stop"))
        assertFalse(PersonalOrder.matches("ove", "Lover"))
        assertFalse(PersonalOrder.matches("  ", "Lover"))
    }

    @Test
    fun aChannelWatchedToTheEndComesFirstButOldUploadsDoNot() {
        val day = 24L * 60 * 60 * 1000
        val nowMillis = 100 * day

        fun video(
            id: String,
            channel: String,
            daysOld: Long,
        ) = PulseVideo(id, id, channel, channel, uploadedAt = nowMillis - daysOld * day)
        val likings = VideoLikings(mapOf("liked" to 5.0, "left" to -2.0), setOf("seen"))
        val order =
            PersonalOrder
                .videos(
                    listOf(video("seen", "liked", 0), video("x", "other", 0), video("bad", "left", 0), video("y", "liked", 1), video("old", "liked", 30)),
                    likings,
                    nowMillis,
                ).map { it.id }
        assertEquals(listOf("y", "x", "bad", "seen", "old"), order)
    }

    @Test
    fun aHabitNeedsTwoDaysAtThisTime() {
        fun place(
            id: String,
            vararg times: LocalDateTime,
        ) = OpenedPlace(id, OpenedPlace.Kind.ALBUM, id, times = times.toList())
        val places =
            listOf(
                place("once", LocalDateTime(2026, 12, 22, 20, 0)),
                place("evening", LocalDateTime(2026, 12, 21, 20, 30), LocalDateTime(2026, 12, 22, 19, 45)),
                place("morning", LocalDateTime(2026, 12, 21, 7, 0), LocalDateTime(2026, 12, 22, 7, 0)),
            )
        assertEquals(listOf("evening"), PersonalOrder.usualNow(places, now, 6).map { it.id })
    }

    @Test
    fun comingBackSoonIsTheSameVisit() {
        val place = OpenedPlace("a", OpenedPlace.Kind.ALBUM, "A")
        val once = PersonalOrder.opened(emptyList(), place, now)
        val again = PersonalOrder.opened(once, place.copy(title = "B"), LocalDateTime(2026, 12, 23, 20, 10))
        assertEquals("B", again.single().title)
        assertEquals(1, again.single().times.size)
        assertEquals(2, PersonalOrder.opened(again, place, LocalDateTime(2026, 12, 23, 21, 0)).single().times.size)
    }

    @Test
    fun eachOutputGetsItsOwnSoundBack() {
        val memory = SoundMemory(emptyMap())
        val flat = SoundProfile(volume = 0.5f)
        val bass = SoundProfile(equalizer = true, bands = "6,0", volume = 0.3f)
        assertNull(memory.next("speaker", flat))
        // A new pair of headphones starts with the sound that was on, then keeps its own.
        assertNull(memory.next("headphones", flat))
        assertNull(memory.next("headphones", bass))
        assertTrue(memory.next("speaker", bass)!!.soundsLike(flat))
        assertNull(memory.next("speaker", flat))
        assertTrue(SoundMemory(memory.profiles).next("headphones", flat)!!.soundsLike(bass))
    }

    @Test
    fun theSoundOnTheWayToAProfileDoesNotStay() {
        val memory = SoundMemory(mapOf("a" to SoundProfile(equalizer = true, bands = "6,0", preamp = -3f)))
        val target = memory.next("a", SoundProfile())!!
        // The settings change one after the other, and each step is seen.
        assertNull(memory.next("a", SoundProfile(equalizer = true)))
        assertNull(memory.next("a", target))
        assertTrue(memory.profiles.getValue("a").soundsLike(target))
    }
}
