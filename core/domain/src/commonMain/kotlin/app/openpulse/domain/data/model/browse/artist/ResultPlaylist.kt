package app.openpulse.domain.data.model.browse.artist

import app.openpulse.domain.data.model.searchResult.songs.Thumbnail
import app.openpulse.domain.data.type.HomeContentType

data class ResultPlaylist(
    val id: String,
    val author: String,
    val thumbnails: List<Thumbnail>,
    val title: String,
) : HomeContentType