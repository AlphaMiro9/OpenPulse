package app.openpulse.domain.data.model.browse.artist

import app.openpulse.domain.data.model.searchResult.songs.Thumbnail
import app.openpulse.domain.data.type.HomeContentType

data class ResultSingle(
    val browseId: String,
    val thumbnails: List<Thumbnail>,
    val title: String,
    val year: String,
) : HomeContentType