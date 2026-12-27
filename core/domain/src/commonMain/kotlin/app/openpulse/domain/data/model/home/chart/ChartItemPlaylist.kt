package app.openpulse.domain.data.model.home.chart

import app.openpulse.domain.data.model.browse.artist.ResultPlaylist

data class ChartItemPlaylist(
    val title: String,
    val playlists: List<ResultPlaylist>,
)