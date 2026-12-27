package app.openpulse.domain.data.model.mediaService

import app.openpulse.domain.data.model.searchResult.songs.Album
import app.openpulse.domain.data.model.searchResult.songs.Artist
import app.openpulse.domain.data.model.searchResult.songs.Thumbnail

data class Song(
    val title: String?,
    val artists: List<Artist>?,
    val duration: Long,
    val lyrics: Any,
    val album: Album,
    val videoId: String,
    val thumbnail: Thumbnail?,
    val isLocal: Boolean,
)