package app.openpulse.data.librarysync

import app.openpulse.domain.data.entities.LocalPlaylistEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

/**
 * How library sync tells that a playlist the other device sends is one this device already had before
 * the two were paired (same name, same songs), and which copy both devices keep when cleaning up.
 */
class PlaylistCopiesTest {
    @Test
    fun `the same songs match whatever their order or repeats`() {
        assertEquals(songSetKey(listOf("a", "b", "c")), songSetKey(listOf("c", "a", "b", "a")))
    }

    @Test
    fun `a song more, a song less or another song does not match`() {
        val key = songSetKey(listOf("a", "b", "c"))
        assertNotEquals(key, songSetKey(listOf("a", "b")))
        assertNotEquals(key, songSetKey(listOf("a", "b", "c", "d")))
        assertNotEquals(key, songSetKey(listOf("a", "b", "x")))
    }

    @Test
    fun `an empty playlist is never matched by its songs`() {
        assertNull(songSetKey(emptyList()))
    }

    @Test
    fun `every device keeps the copy linked to YouTube, then the smallest syncId`() {
        val plain = LocalPlaylistEntity(id = 1, title = "abcvz", syncId = "b")
        val smallest = LocalPlaylistEntity(id = 9, title = "abcvz", syncId = "a")
        val linked = LocalPlaylistEntity(id = 5, title = "abcvz", syncId = "c", youtubePlaylistId = "PL1")
        val neverSynced = LocalPlaylistEntity(id = 0, title = "abcvz")

        assertEquals(linked, listOf(plain, smallest, linked, neverSynced).sortedWith(keptCopyOrder).first())
        // The same copies listed in another order, as another device's ids would have them.
        assertEquals(smallest, listOf(neverSynced, plain, smallest).sortedWith(keptCopyOrder).first())
    }

    @Test
    fun `an order from an app that knows no copies takes none away`() {
        assertEquals(listOf("a", "b", "a"), arranged(listOf("a", "b", "a"), listOf("a", "b"), copies = false, keepCopies = false))
        assertEquals(listOf("b", "a", "a"), arranged(listOf("a", "b", "a"), listOf("b", "a"), copies = false, keepCopies = false))
    }

    @Test
    fun `an order that counts copies adds and removes them, but never a song only here`() {
        assertEquals(listOf("a", "b", "a"), arranged(listOf("a", "b"), listOf("a", "b", "a"), copies = true, keepCopies = false))
        assertEquals(listOf("b", "a", "mine"), arranged(listOf("a", "mine", "b", "a"), listOf("b", "a"), copies = true, keepCopies = false))
        assertEquals(listOf("b", "a", "a"), arranged(listOf("a", "b", "a"), listOf("b", "a"), copies = true, keepCopies = true))
        assertEquals(listOf("a"), arranged(listOf("a"), listOf("a", "gone"), copies = true, keepCopies = false))
    }
}
