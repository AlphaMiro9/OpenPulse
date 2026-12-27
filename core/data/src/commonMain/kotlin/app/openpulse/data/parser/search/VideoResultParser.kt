package app.openpulse.data.parser.search

import app.openpulse.domain.data.model.searchResult.songs.Artist
import app.openpulse.domain.data.model.searchResult.songs.Thumbnail
import app.openpulse.domain.data.model.searchResult.videos.VideosResult
import app.openpulse.domain.utils.LIVE_RESULT_TYPE
import app.openpulse.kotlinytmusicscraper.models.SongItem
import app.openpulse.kotlinytmusicscraper.pages.SearchResult

internal fun parseSearchVideo(result: SearchResult): ArrayList<VideosResult> {
    val songsResult: ArrayList<VideosResult> = arrayListOf()
    result.items.forEach {
        val song = it as SongItem
        songsResult.add(
            VideosResult(
                artists =
                    song.artists.map { artistItem ->
                        Artist(
                            id = artistItem.id,
                            name = artistItem.name,
                        )
                    },
                category = "Video",
                duration = if (song.duration != null) "%02d:%02d".format(song.duration!! / 60, song.duration!! % 60) else "",
                durationSeconds = song.duration ?: 0,
                resultType = if (song.isLive) LIVE_RESULT_TYPE else "Video",
                thumbnails = listOf(Thumbnail(306, Regex("([wh])120").replace(song.thumbnail, "$1544"), 544)),
                title = song.title,
                videoId = song.id,
                videoType = song.musicVideoType,
                views = null,
                year = "",
            ),
        )
    }
    return songsResult
}