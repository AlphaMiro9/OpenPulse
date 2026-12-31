package app.openpulse.domain.utils

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SharedListTest {
    @Test
    fun followsTheAnswerOfYouTube() {
        assertEquals(SharedList.Album("MPREb_1"), SharedList.of("OLAK5uy_1", "MPREb_1"))
        assertEquals(SharedList.Podcast("MPSPPL1"), SharedList.of("PL1", "MPSPPL1"))
        assertEquals(SharedList.Playlist("VLPL1"), SharedList.of("PL1", "VLPL1"))
    }

    @Test
    fun staysAPlaylistWithoutAnAnswer() {
        assertEquals(SharedList.Playlist("VLPL1"), SharedList.of("PL1"))
        assertEquals(SharedList.Playlist("VLPL1"), SharedList.of("VLPL1"))
    }

    @Test
    fun knowsPodcastsAndRadiosByTheirId() {
        assertEquals(SharedList.Podcast("MPSPPL1"), SharedList.of("MPSPPL1"))
        assertEquals(SharedList.Playlist("RDAMVMabc"), SharedList.of("RDAMVMabc"))
        assertEquals(SharedList.Playlist("VLRDCLAK5uy_1"), SharedList.of("RDCLAK5uy_1"))
    }

    @Test
    fun asksOnlyWhereTheIdDoesNotTell() {
        assertTrue(SharedList.needsAnswer("OLAK5uy_1"))
        assertTrue(SharedList.needsAnswer("VLPL1"))
        assertFalse(SharedList.needsAnswer("MPSPPL1"))
        assertFalse(SharedList.needsAnswer("RDAMVMabc"))
    }
}
