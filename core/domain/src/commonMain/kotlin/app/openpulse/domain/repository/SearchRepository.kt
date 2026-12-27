package app.openpulse.domain.repository

import app.openpulse.domain.data.entities.SearchHistory
import app.openpulse.domain.data.model.searchResult.SearchSuggestions
import app.openpulse.domain.data.model.searchResult.albums.AlbumsResult
import app.openpulse.domain.data.model.searchResult.artists.ArtistsResult
import app.openpulse.domain.data.model.searchResult.playlists.PlaylistsResult
import app.openpulse.domain.data.model.searchResult.songs.SongsResult
import app.openpulse.domain.data.model.searchResult.videos.VideosResult
import app.openpulse.domain.utils.Resource
import kotlinx.coroutines.flow.Flow

interface SearchRepository {
    fun getSearchHistory(): Flow<List<SearchHistory>>

    fun insertSearchHistory(searchHistory: SearchHistory): Flow<Long>

    suspend fun deleteSearchHistory()

    suspend fun deleteSearchHistory(query: String)

    fun getSearchDataSong(query: String): Flow<Resource<ArrayList<SongsResult>>>

    fun getSearchDataVideo(query: String): Flow<Resource<ArrayList<VideosResult>>>

    /**
     * Ids of an unfiltered search in YouTube Music's order of relevance, with its songs and videos as
     * video results (some never show up in the filtered searches); empty when it fails.
     */
    suspend fun getSearchRanking(query: String): Pair<List<String>, List<VideosResult>>

    fun getSearchDataPodcast(query: String): Flow<Resource<ArrayList<PlaylistsResult>>>

    fun getSearchDataFeaturedPlaylist(query: String): Flow<Resource<ArrayList<PlaylistsResult>>>

    fun getSearchDataArtist(query: String): Flow<Resource<ArrayList<ArtistsResult>>>

    fun getSearchDataAlbum(query: String): Flow<Resource<ArrayList<AlbumsResult>>>

    fun getSearchDataPlaylist(query: String): Flow<Resource<ArrayList<PlaylistsResult>>>

    fun getSuggestQuery(query: String): Flow<Resource<SearchSuggestions>>
}