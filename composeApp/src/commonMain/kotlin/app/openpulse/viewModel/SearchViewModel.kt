package app.openpulse.viewModel

import androidx.lifecycle.viewModelScope
import app.openpulse.domain.data.model.personal.Likings
import app.openpulse.domain.data.model.personal.OwnMatches
import app.openpulse.domain.data.model.personal.PersonalOrder
import app.openpulse.domain.data.model.searchResult.songs.Thumbnail
import app.openpulse.domain.repository.PersonalHomeRepository
import app.openpulse.Platform
import app.openpulse.getPlatform
import app.openpulse.domain.data.entities.SearchHistory
import app.openpulse.domain.data.model.searchResult.albums.AlbumsResult
import app.openpulse.domain.data.model.searchResult.artists.ArtistsResult
import app.openpulse.domain.data.model.searchResult.playlists.PlaylistsResult
import app.openpulse.domain.data.model.searchResult.songs.SongsResult
import app.openpulse.domain.data.model.mood.Mood
import app.openpulse.domain.data.model.searchResult.videos.VideosResult
import app.openpulse.domain.data.type.SearchResultType
import app.openpulse.domain.manager.DataStoreManager
import app.openpulse.domain.repository.HomeRepository
import app.openpulse.domain.repository.SearchRepository
import app.openpulse.domain.utils.Resource
import app.openpulse.domain.utils.toQueryList
import app.openpulse.logger.LogLevel
import app.openpulse.logger.Logger
import app.openpulse.viewModel.base.BaseViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import openpulse.composeapp.generated.resources.Res
import openpulse.composeapp.generated.resources.albums
import openpulse.composeapp.generated.resources.all
import openpulse.composeapp.generated.resources.artists
import openpulse.composeapp.generated.resources.featured_playlists
import openpulse.composeapp.generated.resources.playlists
import openpulse.composeapp.generated.resources.podcasts
import openpulse.composeapp.generated.resources.songs
import openpulse.composeapp.generated.resources.videos

// State cho tìm kiếm
data class SearchScreenState(
    val searchType: SearchType = SearchType.ALL,
    val searchAllResult: List<SearchResultType> = emptyList(),
    val searchSongsResult: List<SongsResult> = emptyList(),
    val searchVideosResult: List<VideosResult> = emptyList(),
    val searchAlbumsResult: List<AlbumsResult> = emptyList(),
    val searchArtistsResult: List<ArtistsResult> = emptyList(),
    val searchPlaylistsResult: List<PlaylistsResult> = emptyList(),
    val searchFeaturedPlaylistsResult: List<PlaylistsResult> = emptyList(),
    val searchPodcastsResult: List<PlaylistsResult> = emptyList(),
    val suggestQueries: List<String> = emptyList(),
    val suggestYTItems: List<SearchResultType> = emptyList(),
)

// Loại tìm kiếm
enum class SearchType {
    ALL,
    SONGS,
    VIDEOS,
    ALBUMS,
    ARTISTS,
    PLAYLISTS,
    FEATURED_PLAYLISTS,
    PODCASTS,
}

fun SearchType.toStringRes(): StringResource =
    when (this) {
        SearchType.ALL -> Res.string.all
        SearchType.SONGS -> Res.string.songs
        SearchType.VIDEOS -> Res.string.videos
        SearchType.ALBUMS -> Res.string.albums
        SearchType.ARTISTS -> Res.string.artists
        SearchType.PLAYLISTS -> Res.string.playlists
        SearchType.FEATURED_PLAYLISTS -> Res.string.featured_playlists
        SearchType.PODCASTS -> Res.string.podcasts
    }

// UI state cho tìm kiếm
sealed class SearchScreenUIState {
    object Empty : SearchScreenUIState()

    object Loading : SearchScreenUIState()

    object Success : SearchScreenUIState()

    object Error : SearchScreenUIState()
}

/** How recent searches are shown: as buttons above the moods, or as a list. */
enum class RecentSearchStyle { BUTTONS, LIST }

class SearchViewModel(
    private val dataStoreManager: DataStoreManager,
    private val searchRepository: SearchRepository,
    private val homeRepository: HomeRepository,
    private val personalHomeRepository: PersonalHomeRepository,
) : BaseViewModel() {
    private val _searchScreenUIState = MutableStateFlow<SearchScreenUIState>(SearchScreenUIState.Empty)
    val searchScreenUIState: StateFlow<SearchScreenUIState> get() = _searchScreenUIState.asStateFlow()

    private val _searchScreenState = MutableStateFlow(SearchScreenState())
    val searchScreenState: StateFlow<SearchScreenState> get() = _searchScreenState.asStateFlow()

    private val _searchHistory: MutableStateFlow<List<String>> = MutableStateFlow(emptyList())
    val searchHistory: StateFlow<List<String>> get() = _searchHistory.asStateFlow()

    /** Until it is chosen in Settings: buttons on Desktop, the list on phones. */
    private val _recentSearchStyle =
        MutableStateFlow(
            runBlocking { dataStoreManager.getString(RECENT_SEARCH_STYLE_KEY).first() }
                .let { saved -> RecentSearchStyle.entries.firstOrNull { it.name == saved } }
                ?: if (getPlatform() == Platform.Desktop) RecentSearchStyle.BUTTONS else RecentSearchStyle.LIST,
        )
    val recentSearchStyle: StateFlow<RecentSearchStyle> get() = _recentSearchStyle.asStateFlow()

    fun setRecentSearchStyle(style: RecentSearchStyle) {
        _recentSearchStyle.value = style
        viewModelScope.launch { dataStoreManager.putString(RECENT_SEARCH_STYLE_KEY, style.name) }
    }

    /** Browse categories shown on the empty search screen, the way YouTube Music itself does. */
    private val _moodAndGenres: MutableStateFlow<Mood?> = MutableStateFlow(null)
    val moodAndGenres: StateFlow<Mood?> get() = _moodAndGenres.asStateFlow()

    /** Cover art per category params, filled in as tiles scroll into view. */
    private val _moodArtwork: MutableStateFlow<Map<String, String>> = MutableStateFlow(emptyMap())
    val moodArtwork: StateFlow<Map<String, String>> get() = _moodArtwork.asStateFlow()

    private val requestedArtwork = mutableSetOf<String>()

    var regionCode: String? = null
    var language: String? = null

    init {
        regionCode = runBlocking { dataStoreManager.location.first() }
        language = runBlocking { dataStoreManager.language.first() }
        getSearchHistory()
        getMoodAndGenres()
    }

    /**
     * Fetched once for the app's lifetime — this ViewModel is a Koin `single`, and the category
     * list changes about as often as YouTube ships a new mood, so re-fetching on every visit to
     * the search tab would be pure waste.
     */
    private fun getMoodAndGenres() {
        if (_moodAndGenres.value != null) return
        viewModelScope.launch {
            homeRepository.getMoodAndMomentsData().collect { resource ->
                if (resource is Resource.Success) {
                    _moodAndGenres.value = resource.data
                }
            }
        }
    }

    /**
     * Resolve the cover for one category. Called from the tile itself, so only categories the user
     * actually scrolls to cost a request — [requestedArtwork] keeps a tile scrolling in and out of
     * view from firing it again.
     */
    fun loadMoodArtwork(params: String) {
        if (!requestedArtwork.add(params)) return
        viewModelScope.launch {
            homeRepository.getMoodCategoryArtwork(params).collect { url ->
                if (url != null) {
                    _moodArtwork.update { it + (params to url) }
                }
            }
        }
    }

    private fun getSearchHistory() {
        viewModelScope.launch {
            searchRepository.getSearchHistory().collect { values ->
                if (values.isNotEmpty()) {
                    values.toQueryList().reversed().let { list ->
                        _searchHistory.value = list
                        log("Search history updated: $list")
                    }
                } else {
                    _searchHistory.value = emptyList()
                    log("Search history is empty")
                }
            }
        }
    }

    fun insertSearchHistory(query: String) {
        viewModelScope.launch {
            searchRepository.insertSearchHistory(SearchHistory(query = query)).collectLatest {
                Logger.d(tag, "Inserted search history: $query, $it")
                getSearchHistory()
            }
        }
    }

    fun deleteSearchHistory(query: String) {
        viewModelScope.launch {
            searchRepository.deleteSearchHistory(query)
            getSearchHistory()
        }
    }

    fun deleteSearchHistory() {
        viewModelScope.launch {
            searchRepository.deleteSearchHistory()
            delay(1000)
            getSearchHistory()
        }
    }

    fun searchSongs(query: String) {
        _searchScreenUIState.value = SearchScreenUIState.Loading
        viewModelScope.launch {
            searchRepository.getSearchDataSong(query).collect { values ->
                when (values) {
                    is Resource.Success -> {
                        values.data?.let { songsList ->
                            val likings = personalHomeRepository.likings()
                            _searchScreenState.update { state ->
                                state.copy(searchSongsResult = songsList.likedFirst(likings))
                            }
                        }
                        _searchScreenUIState.value = SearchScreenUIState.Success
                    }

                    is Resource.Error -> {
                        _searchScreenUIState.value = SearchScreenUIState.Error
                    }
                }
            }
        }
    }

    fun searchAll(query: String) {
        _searchScreenUIState.value = SearchScreenUIState.Loading
        viewModelScope.launch {
            var song = ArrayList<SongsResult>()
            val video = ArrayList<VideosResult>()
            var album = ArrayList<AlbumsResult>()
            var artist = ArrayList<ArtistsResult>()
            var playlist = ArrayList<PlaylistsResult>()
            var featuredPlaylist = ArrayList<PlaylistsResult>()
            var podcast = ArrayList<PlaylistsResult>()
            val temp: ArrayList<SearchResultType> = ArrayList()

            val job1 =
                launch {
                    searchRepository.getSearchDataSong(query).collect { values ->
                        when (values) {
                            is Resource.Success -> values.data?.let { song = it }
                            is Resource.Error -> {}
                        }
                    }
                }
            val job2 =
                launch {
                    searchRepository.getSearchDataArtist(query).collect { values ->
                        when (values) {
                            is Resource.Success -> values.data?.let { artist = it }
                            is Resource.Error -> {}
                        }
                    }
                }
            val job3 =
                launch {
                    searchRepository
                        .getSearchDataAlbum(query)
                        .collect { values ->
                            when (values) {
                                is Resource.Success -> values.data?.let { album = it }
                                is Resource.Error -> {}
                            }
                        }
                }
            val job4 =
                launch {
                    searchRepository.getSearchDataPlaylist(query).collect { values ->
                        when (values) {
                            is Resource.Success -> values.data?.let { playlist = it }
                            is Resource.Error -> {}
                        }
                    }
                }
            val job5 =
                launch {
                    searchRepository.getSearchDataVideo(query).collect { values ->
                        when (values) {
                            is Resource.Success -> values.data?.let { video.addAll(it) }
                            is Resource.Error -> {}
                        }
                    }
                }
            val job6 =
                launch {
                    searchRepository.getSearchDataFeaturedPlaylist(query).collect { values ->
                        when (values) {
                            is Resource.Success -> values.data?.let { featuredPlaylist = it }
                            is Resource.Error -> {}
                        }
                    }
                }
            val job7 =
                launch {
                    searchRepository.getSearchDataPodcast(query).collect { values ->
                        when (values) {
                            is Resource.Success -> values.data?.let { podcast = it }
                            is Resource.Error -> {}
                        }
                    }
                }
            var ranking: List<String> = emptyList()
            var rankedTracks: List<VideosResult> = emptyList()
            val job8 =
                launch {
                    val (ids, tracks) = searchRepository.getSearchRanking(query)
                    ranking = ids
                    rankedTracks = tracks
                }
            job1.join()
            job2.join()
            job3.join()
            job4.join()
            job5.join()
            job6.join()
            job7.join()
            job8.join()

            try {
                if (artist.size >= 3) {
                    for (i in 0..2) {
                        temp += artist[i]
                    }
                    temp.addAll(song)
                    temp.addAll(video)
                    temp.addAll(album)
                    temp.addAll(playlist)
                    temp.addAll(featuredPlaylist)
                    temp.addAll(podcast)
                } else {
                    temp.addAll(artist)
                    temp.addAll(song)
                    temp.addAll(video)
                    temp.addAll(album)
                    temp.addAll(playlist)
                    temp.addAll(featuredPlaylist)
                    temp.addAll(podcast)
                }

                // YouTube Music's own relevance order, as its unfiltered search ranks them: a long mix
                // asked for by name ("3h gaming music") comes first instead of after every single song.
                // What the ranking does not name keeps its place behind, in the order above.
                val rank = ranking.withIndex().associate { (i, id) -> id.removePrefix("VL") to i }
                // Top songs and videos the filtered searches did not return, so a mix asked for by
                // name is there even when the video filter leaves it out.
                val shown = temp.mapNotNull { it.rankingId() }.toSet()
                temp.addAll(rankedTracks.filter { it.videoId !in shown && it.videoId in rank })
                val ranked =
                    if (rank.isEmpty()) {
                        temp
                    } else {
                        temp.withIndex()
                            .sortedWith(compareBy({ (_, item) -> rank[item.rankingId()] ?: Int.MAX_VALUE }, { it.index }))
                            .map { it.value }
                    }

                val likings = personalHomeRepository.likings()
                _searchScreenState.update { state ->
                    state.copy(
                        searchType = SearchType.ALL,
                        searchAllResult = ranked.likedFirst(likings),
                        searchSongsResult = song.likedFirst(likings),
                        searchArtistsResult = artist.likedFirst(likings),
                        searchAlbumsResult = album,
                        searchPlaylistsResult = playlist,
                        searchVideosResult = video,
                        searchFeaturedPlaylistsResult = featuredPlaylist,
                        searchPodcastsResult = podcast,
                    )
                }
                _searchScreenUIState.value = SearchScreenUIState.Success
            } catch (e: Exception) {
                e.printStackTrace()
                _searchScreenUIState.value = SearchScreenUIState.Error
            }
        }
    }

    private var suggestJob: Job? = null

    /** The listener's own artists and songs at once, YouTube's suggestions behind them when they come. */
    fun suggestQuery(query: String) {
        suggestJob?.cancel()
        suggestJob = viewModelScope.launch {
            val own = personalHomeRepository.ownMatches(query).toResults()
            _searchScreenState.update { it.copy(suggestYTItems = own) }
            searchRepository.getSuggestQuery(query).collect { values ->
                when (values) {
                    is Resource.Success -> {
                        values.data?.let { suggestData ->
                            _searchScreenState.update { state ->
                                state.copy(
                                    suggestQueries = suggestData.queries,
                                    suggestYTItems = (own + suggestData.recommendedItems).distinctBy { it.rankingId() ?: it },
                                )
                            }
                        }
                    }

                    is Resource.Error -> {
                        // Không cần xử lý lỗi đặc biệt cho gợi ý
                        log("Error fetching suggest queries: ${values.message}", LogLevel.ERROR)
                    }
                }
            }
        }
    }

    fun searchAlbums(query: String) {
        _searchScreenUIState.value = SearchScreenUIState.Loading
        viewModelScope.launch {
            searchRepository.getSearchDataAlbum(query).collect { values ->
                when (values) {
                    is Resource.Success -> {
                        values.data?.let { albumsList ->
                            _searchScreenState.update { state ->
                                state.copy(
                                    searchType = SearchType.ALBUMS,
                                    searchAlbumsResult = albumsList,
                                )
                            }
                        }
                        _searchScreenUIState.value = SearchScreenUIState.Success
                    }

                    is Resource.Error -> {
                        _searchScreenUIState.value = SearchScreenUIState.Error
                    }
                }
            }
        }
    }

    fun searchFeaturedPlaylist(query: String) {
        _searchScreenUIState.value = SearchScreenUIState.Loading
        viewModelScope.launch {
            searchRepository.getSearchDataFeaturedPlaylist(query).collect { values ->
                when (values) {
                    is Resource.Success -> {
                        values.data?.let { featuredPlaylistList ->
                            _searchScreenState.update { state ->
                                state.copy(
                                    searchType = SearchType.FEATURED_PLAYLISTS,
                                    searchFeaturedPlaylistsResult = featuredPlaylistList,
                                )
                            }
                        }
                        _searchScreenUIState.value = SearchScreenUIState.Success
                    }

                    is Resource.Error -> {
                        _searchScreenUIState.value = SearchScreenUIState.Error
                    }
                }
            }
        }
    }

    fun searchPodcast(query: String) {
        _searchScreenUIState.value = SearchScreenUIState.Loading
        viewModelScope.launch {
            searchRepository.getSearchDataPodcast(query).collect { values ->
                when (values) {
                    is Resource.Success -> {
                        values.data?.let { podcastList ->
                            _searchScreenState.update { state ->
                                state.copy(
                                    searchType = SearchType.PODCASTS,
                                    searchPodcastsResult = podcastList,
                                )
                            }
                        }
                        _searchScreenUIState.value = SearchScreenUIState.Success
                    }

                    is Resource.Error -> {
                        _searchScreenUIState.value = SearchScreenUIState.Error
                    }
                }
            }
        }
    }

    fun searchArtists(query: String) {
        _searchScreenUIState.value = SearchScreenUIState.Loading
        viewModelScope.launch {
            searchRepository.getSearchDataArtist(query).collect { values ->
                when (values) {
                    is Resource.Success -> {
                        values.data?.let { artistsList ->
                            _searchScreenState.update { state ->
                                state.copy(
                                    searchType = SearchType.ARTISTS,
                                    searchArtistsResult = artistsList,
                                )
                            }
                        }
                        _searchScreenUIState.value = SearchScreenUIState.Success
                    }

                    is Resource.Error -> {
                        _searchScreenUIState.value = SearchScreenUIState.Error
                    }
                }
            }
        }
    }

    fun searchPlaylists(query: String) {
        _searchScreenUIState.value = SearchScreenUIState.Loading
        viewModelScope.launch {
            searchRepository.getSearchDataPlaylist(query).collect { values ->
                when (values) {
                    is Resource.Success -> {
                        values.data?.let { playlistsList ->
                            _searchScreenState.update { state ->
                                state.copy(
                                    searchType = SearchType.PLAYLISTS,
                                    searchPlaylistsResult = playlistsList,
                                )
                            }
                        }
                        _searchScreenUIState.value = SearchScreenUIState.Success
                    }

                    is Resource.Error -> {
                        _searchScreenUIState.value = SearchScreenUIState.Error
                    }
                }
            }
        }
    }

    fun searchVideos(query: String) {
        _searchScreenUIState.value = SearchScreenUIState.Loading
        viewModelScope.launch {
            searchRepository.getSearchDataVideo(query).collect { values ->
                when (values) {
                    is Resource.Success -> {
                        values.data?.let { videosList ->
                            _searchScreenState.update { state ->
                                state.copy(
                                    searchType = SearchType.VIDEOS,
                                    searchVideosResult = videosList,
                                )
                            }
                        }
                        _searchScreenUIState.value = SearchScreenUIState.Success
                    }

                    is Resource.Error -> {
                        _searchScreenUIState.value = SearchScreenUIState.Error
                    }
                }
            }
        }
    }

    fun setSearchType(searchType: SearchType) {
        _searchScreenState.update { state ->
            state.copy(searchType = searchType)
        }
    }
}

private fun OwnMatches.toResults(): List<SearchResultType> =
    artists.map { artist ->
        ArtistsResult(
            artist = artist.name,
            browseId = artist.channelId,
            category = "",
            radioId = "",
            resultType = "artist",
            shuffleId = "",
            thumbnails = listOfNotNull(artist.thumbnail?.let { Thumbnail(544, it, 544) }),
        )
    } +
        songs.map { song ->
            SongsResult(
                album = song.album,
                artists = song.artists,
                category = null,
                duration = song.duration,
                durationSeconds = song.durationSeconds,
                feedbackTokens = song.feedbackTokens,
                isExplicit = song.isExplicit,
                resultType = "song",
                thumbnails = song.thumbnails,
                title = song.title,
                videoId = song.videoId,
                videoType = song.videoType,
                year = song.year.orEmpty(),
            )
        }

/** What the listener likes moved up in YouTube Music's own order. */
private fun <T : SearchResultType> List<T>.likedFirst(likings: Likings?): ArrayList<T> =
    if (likings == null) {
        ArrayList(this)
    } else {
        ArrayList(
            PersonalOrder.ranked(this) { item ->
                when (item) {
                    is SongsResult -> likings.of(item.videoId, item.artists.orEmpty().map { it.id })
                    is VideosResult -> likings.of(item.videoId, item.artists.orEmpty().map { it.id })
                    is AlbumsResult -> likings.of(null, item.artists.map { it.id })
                    is ArtistsResult -> likings.of(null, listOf(item.browseId))
                    else -> 0.0
                }
            },
        )
    }

/** The id YouTube Music's search ranking knows this result by. */
private fun SearchResultType.rankingId(): String? =
    when (this) {
        is SongsResult -> videoId
        is VideosResult -> videoId
        is AlbumsResult -> browseId
        is ArtistsResult -> browseId
        is PlaylistsResult -> browseId.removePrefix("VL")
        else -> null
    }

private const val RECENT_SEARCH_STYLE_KEY = "recent_search_style"
