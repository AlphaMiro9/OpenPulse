package app.openpulse.domain.data.model.mood.genre

import app.openpulse.domain.data.model.searchResult.songs.Thumbnail
import app.openpulse.domain.data.type.HomeContentType

data class Content(
    val playlistBrowseId: String,
    val thumbnail: List<Thumbnail>?,
    val title: Title,
) : HomeContentType