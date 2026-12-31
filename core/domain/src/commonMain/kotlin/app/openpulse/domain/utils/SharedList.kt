package app.openpulse.domain.utils

/** The page a shared `playlist?list=…` link belongs to, with the id that page opens with. */
sealed interface SharedList {
    val id: String

    data class Album(override val id: String) : SharedList

    data class Podcast(override val id: String) : SharedList

    data class Playlist(override val id: String) : SharedList

    companion object {
        /** Only YouTube can tell whether one of these is an album, a podcast or a playlist. */
        fun needsAnswer(listId: String): Boolean = listId.removePrefix("VL").let { it.startsWith("OLAK5uy_") || it.startsWith("PL") }

        /** [page] is the page YouTube named for the list, null without an answer. */
        fun of(
            listId: String,
            page: String? = null,
        ): SharedList {
            val bare = listId.removePrefix("VL")
            return when {
                bare.startsWith("MPSP") -> Podcast(bare)
                // The playlist page only knows a radio without the VL.
                bare.isRadioPlaylistId() -> Playlist(bare)
                page?.startsWith("MPRE") == true -> Album(page)
                page?.startsWith("MPSP") == true -> Podcast(page)
                else -> Playlist("VL$bare")
            }
        }
    }
}
