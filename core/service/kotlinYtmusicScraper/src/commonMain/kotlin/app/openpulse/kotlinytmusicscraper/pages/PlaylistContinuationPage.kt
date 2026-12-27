package app.openpulse.kotlinytmusicscraper.pages

import app.openpulse.kotlinytmusicscraper.models.SongItem

data class PlaylistContinuationPage(
    val songs: List<SongItem>,
    val continuation: String?,
)