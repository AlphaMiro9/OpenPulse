package app.openpulse.viewModel

import androidx.lifecycle.viewModelScope
import app.openpulse.common.Config
import app.openpulse.common.VIDEO_QUEUE_ID
import app.openpulse.domain.data.model.browse.album.Track
import app.openpulse.domain.data.model.personal.PersonalOrder
import app.openpulse.domain.data.model.pulse.PulseChannel
import app.openpulse.domain.data.model.pulse.PulseChannelRef
import app.openpulse.domain.data.model.pulse.PulseChannelSort
import app.openpulse.domain.data.model.pulse.PulseExplore
import app.openpulse.domain.data.model.pulse.PulseSearchFilter
import app.openpulse.domain.data.model.pulse.PulseVideo
import app.openpulse.domain.data.model.searchResult.songs.Artist
import app.openpulse.domain.data.model.searchResult.songs.Thumbnail
import app.openpulse.domain.manager.DataStoreManager
import app.openpulse.domain.mediaservice.handler.PlaylistType
import app.openpulse.domain.mediaservice.handler.QueueData
import app.openpulse.domain.repository.PersonalHomeRepository
import app.openpulse.domain.repository.VideoRepository
import app.openpulse.viewModel.base.BaseViewModel
import com.eygraber.uri.Uri
import kotlin.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import openpulse.composeapp.generated.resources.Res
import openpulse.composeapp.generated.resources.op_exported
import openpulse.composeapp.generated.resources.op_import_failed
import openpulse.composeapp.generated.resources.op_imported_channels
import org.jetbrains.compose.resources.getString

enum class VideosTab { FEED, EXPLORE, SEARCH, CHANNELS, WATCH_LATER, HISTORY }

/** A loadable list: [loading] while a request runs, [error] when the last one failed. */
data class VideoListState(
    val items: List<PulseVideo> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val nextPage: String? = null,
)

data class ChannelState(
    val channel: PulseChannel? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

/**
 * The video section of OpenPulse – FreeTube's ideas on top of the music player: local
 * subscriptions without an account, a merged subscription feed, plain YouTube search and a
 * private watch history. Playback goes through the shared player, so videos get the same
 * queue, background play, SponsorBlock and fullscreen player as music.
 */
/** How many videos each trending list gives the "Start" page. */
private const val START_TRENDING_PER_LIST = 8

class VideosViewModel(
    private val videoRepository: VideoRepository,
    private val dataStoreManager: DataStoreManager,
    private val personalHomeRepository: PersonalHomeRepository,
) : BaseViewModel() {
    private val _tab = MutableStateFlow(VideosTab.FEED)
    val tab: StateFlow<VideosTab> = _tab.asStateFlow()

    private val _feed = MutableStateFlow(VideoListState())
    val feed: StateFlow<VideoListState> = _feed.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _search = MutableStateFlow(VideoListState())
    val search: StateFlow<VideoListState> = _search.asStateFlow()

    private val _filter = MutableStateFlow(PulseSearchFilter())
    val filter: StateFlow<PulseSearchFilter> = _filter.asStateFlow()

    private val _exploreKind = MutableStateFlow(PulseExplore.LIVE)
    val exploreKind: StateFlow<PulseExplore> = _exploreKind.asStateFlow()

    private val _explore = MutableStateFlow(VideoListState())
    val explore: StateFlow<VideoListState> = _explore.asStateFlow()

    private val _channel = MutableStateFlow(ChannelState())
    val channel: StateFlow<ChannelState> = _channel.asStateFlow()

    /** One-shot user message (import result etc.), cleared by the screen once shown. */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    val subscriptions: StateFlow<List<PulseChannelRef>> =
        videoRepository.subscriptions.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val subscribedIds: StateFlow<Set<String>> =
        videoRepository.subscriptions
            .map { list -> list.map { it.id }.toSet() }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val watchLater: StateFlow<List<PulseVideo>> =
        videoRepository.watchLater.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val watchLaterIds: StateFlow<Set<String>> =
        videoRepository.watchLater
            .map { list -> list.map { it.id }.toSet() }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val history: StateFlow<List<PulseVideo>> =
        videoRepository.watchHistory.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private var searchJob: Job? = null

    private val _channelVideos = MutableStateFlow(VideoListState())

    /** The videos on the open channel's page, sorted by [channelSort] or found with [channelQuery]. */
    val channelVideos: StateFlow<VideoListState> = _channelVideos.asStateFlow()

    private val _channelSort = MutableStateFlow(PulseChannelSort.NEWEST)
    val channelSort: StateFlow<PulseChannelSort> = _channelSort.asStateFlow()

    private val _channelQuery = MutableStateFlow("")
    val channelQuery: StateFlow<String> = _channelQuery.asStateFlow()

    private var channelVideosOf: String? = null
    private var channelJob: Job? = null

    private var feedLoaded = false
    private var feedJob: Job? = null

    init {
        // Channels are followed in other places too: on the page of a playing video, by an import, by sync.
        viewModelScope.launch {
            videoRepository.subscriptions
                .map { list -> list.map { it.id }.toSet() }
                .distinctUntilChanged()
                .drop(1)
                .collectLatest {
                    delay(300)
                    if (feedLoaded) refreshFeed()
                }
        }
    }

    private val _startTrending = MutableStateFlow<List<PulseVideo>>(emptyList())

    /** Trending videos for the Desktop "Start" page, apart from [explore] so its tab keeps its own. */
    val startTrending: StateFlow<List<PulseVideo>> = _startTrending.asStateFlow()

    private var startLoaded = false

    /** Loads what the "Start" page shows of videos: the feed, and the trending videos. */
    fun ensureStart() {
        ensureFeed()
        if (startLoaded) return
        startLoaded = true
        viewModelScope.launch {
            // YouTube leaves some of these lists empty at times (music and movies, for one), so the row
            // takes turns through whichever have something.
            val lists =
                listOf(PulseExplore.MUSIC, PulseExplore.GAMING, PulseExplore.PODCASTS, PulseExplore.MOVIES)
                    .map { kind -> async { videoRepository.explore(kind).getOrDefault(emptyList()).filterNot { it.isLive } } }
                    .awaitAll()
            _startTrending.value =
                (0 until START_TRENDING_PER_LIST)
                    .flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }
                    .distinctBy { it.id }
                    .byTaste()
            // Nothing at all: the next visit tries again.
            if (_startTrending.value.isEmpty()) startLoaded = false
        }
    }

    /** Channels watched to the end first, what was seen already last. */
    private suspend fun List<PulseVideo>.byTaste(): List<PulseVideo> =
        personalHomeRepository.videoLikings()?.let { PersonalOrder.videos(this, it, Clock.System.now().toEpochMilliseconds()) } ?: this

    /** Loads the feed the first time the video home is shown. */
    fun ensureFeed() {
        if (feedLoaded) return
        feedLoaded = true
        refreshFeed()
    }

    fun selectTab(tab: VideosTab) {
        _tab.value = tab
        if (tab == VideosTab.EXPLORE && _explore.value.items.isEmpty() && !_explore.value.loading) loadExplore()
    }

    fun selectExplore(kind: PulseExplore) {
        if (_exploreKind.value == kind && _explore.value.items.isNotEmpty()) return
        _exploreKind.value = kind
        loadExplore()
    }

    private var exploreJob: Job? = null

    fun loadExplore() {
        exploreJob?.cancel()
        exploreJob =
            viewModelScope.launch {
                _explore.value = VideoListState(loading = true)
                videoRepository
                    .explore(_exploreKind.value)
                    .onSuccess { _explore.value = VideoListState(items = it.byTaste()) }
                    .onFailure { e -> _explore.value = VideoListState(error = e.message ?: e.toString()) }
            }
    }

    /** Ändert einen Suchfilter und sucht erneut, wenn schon gesucht wurde. */
    fun setFilter(filter: PulseSearchFilter) {
        if (_filter.value == filter) return
        _filter.value = filter
        if (_query.value.isNotBlank() && _tab.value == VideosTab.SEARCH) search()
    }

    fun toggleWatchLater(video: PulseVideo) {
        viewModelScope.launch { videoRepository.toggleWatchLater(video) }
    }

    fun refreshFeed() {
        feedJob?.cancel()
        feedJob =
            viewModelScope.launch {
                _feed.update { it.copy(loading = true, error = null) }
                videoRepository
                    .subscriptionFeed()
                    .onSuccess { list -> _feed.value = VideoListState(items = list.byTaste()) }
                    .onFailure { e ->
                        // A newer refresh took over: its result counts, not this one's cancellation.
                        ensureActive()
                        _feed.update { it.copy(loading = false, error = e.message ?: e.toString()) }
                    }
            }
    }

    fun setQuery(text: String) {
        _query.value = text
    }

    fun search(text: String = _query.value) {
        val q = text.trim()
        if (q.isEmpty()) return
        _query.value = q
        _tab.value = VideosTab.SEARCH
        searchJob?.cancel()
        searchJob =
            viewModelScope.launch {
                _search.value = VideoListState(loading = true)
                videoRepository
                    .search(q, null, _filter.value)
                    .onSuccess { page -> _search.value = VideoListState(items = page.items, nextPage = page.nextPage) }
                    .onFailure { e -> _search.value = VideoListState(error = e.message ?: e.toString()) }
            }
    }

    fun loadMoreSearch() {
        val state = _search.value
        val next = state.nextPage ?: return
        if (state.loading) return
        searchJob =
            viewModelScope.launch {
                _search.update { it.copy(loading = true) }
                videoRepository
                    .search(_query.value, next, _filter.value)
                    .onSuccess { page ->
                        _search.update {
                            it.copy(items = (it.items + page.items).distinctBy { v -> v.id }, nextPage = page.nextPage, loading = false)
                        }
                    }.onFailure { e -> _search.update { it.copy(loading = false, error = e.message) } }
            }
    }

    fun openChannel(channelId: String) {
        // Back from one of its videos: the page stays as it was left, scrolled, sorted and searched.
        if (_channel.value.channel?.ref?.id == channelId) return
        _channelSort.value = PulseChannelSort.NEWEST
        _channelQuery.value = ""
        loadChannelVideos(channelId)
        viewModelScope.launch {
            _channel.value = ChannelState(loading = true)
            videoRepository
                .channel(channelId)
                .onSuccess { _channel.value = ChannelState(channel = it) }
                .onFailure { e -> _channel.value = ChannelState(error = e.message ?: e.toString()) }
        }
    }

    fun setChannelSort(sort: PulseChannelSort) {
        val id = channelVideosOf ?: return
        if (_channelSort.value == sort) return
        _channelSort.value = sort
        loadChannelVideos(id)
    }

    /** Searches while typing, once the typing pauses. */
    fun setChannelQuery(query: String) {
        val id = channelVideosOf ?: return
        val changed = query.trim() != _channelQuery.value.trim()
        _channelQuery.value = query
        if (changed) loadChannelVideos(id, wait = if (query.isBlank()) 0 else 500)
    }

    private fun loadChannelVideos(
        channelId: String,
        wait: Long = 0,
    ) {
        channelVideosOf = channelId
        channelJob?.cancel()
        channelJob =
            viewModelScope.launch {
                delay(wait)
                _channelVideos.value = VideoListState(loading = true)
                videoRepository
                    .channelVideos(channelId, _channelSort.value, _channelQuery.value)
                    .also { ensureActive() }
                    .onSuccess { page -> _channelVideos.value = VideoListState(items = page.items, nextPage = page.nextPage) }
                    .onFailure { e -> _channelVideos.value = VideoListState(error = e.message ?: e.toString()) }
            }
    }

    fun loadMoreChannelVideos() {
        val id = channelVideosOf ?: return
        val state = _channelVideos.value
        val next = state.nextPage ?: return
        if (state.loading || channelJob?.isActive == true) return
        channelJob =
            viewModelScope.launch {
                _channelVideos.update { it.copy(loading = true) }
                videoRepository
                    .channelVideos(id, _channelSort.value, _channelQuery.value, next)
                    .also { ensureActive() }
                    .onSuccess { page ->
                        _channelVideos.update {
                            it.copy(items = (it.items + page.items).distinctBy { v -> v.id }, nextPage = page.nextPage, loading = false)
                        }
                    }.onFailure { _channelVideos.update { it.copy(loading = false, nextPage = null) } }
            }
    }

    fun toggleSubscription(channel: PulseChannelRef) {
        viewModelScope.launch {
            if (channel.id in subscribedIds.value) {
                videoRepository.unsubscribe(channel.id)
            } else {
                videoRepository.subscribe(channel)
            }
        }
    }

    /**
     * Plays [video] in the shared player with [list] as the queue. Videos from this section are
     * watched as video unless [audioOnly] is set, which is the "listen like music" path.
     */
    fun play(
        video: PulseVideo,
        list: List<PulseVideo>,
        playlistName: String,
        audioOnly: Boolean = false,
    ) {
        VideoWatch.videoMode.value = !audioOnly
        if (audioOnly) {
            VideoWatch.open.value = false
        } else {
            VideoWatch.queue.value = (list.ifEmpty { listOf(video) }).filterNot { it.isLive && it.id != video.id }
            VideoWatch.playlistName.value = playlistName
            VideoWatch.requested.value = video
            VideoWatch.open.value = true
        }
        viewModelScope.launch {
            dataStoreManager.setWatchVideoInsteadOfPlayingAudio(!audioOnly)
            val queue = (list.ifEmpty { listOf(video) }).filterNot { it.isLive && it.id != video.id }
            val tracks = queue.map { it.toTrack() }
            val first = video.toTrack()
            setQueueData(
                QueueData.Data(
                    listTracks = tracks,
                    firstPlayedTrack = first,
                    playlistId = "$VIDEO_QUEUE_ID${video.id}",
                    playlistName = playlistName,
                    playlistType = PlaylistType.PLAYLIST,
                    continuation = null,
                ),
            )
            loadMediaItem(first, if (audioOnly) Config.SONG_CLICK else Config.VIDEO_CLICK, queue.indexOfFirst { it.id == video.id }.takeIf { it >= 0 })
            videoRepository.addToHistory(video)
        }
    }

    fun clearHistory() {
        viewModelScope.launch { videoRepository.clearHistory() }
    }

    fun importSubscriptions(uri: Uri) {
        viewModelScope.launch {
            val result =
                withContext(Dispatchers.IO) {
                    runCatching { readPickedFile(uri).decodeToString() }
                }.mapCatching { text -> videoRepository.importSubscriptions(text).getOrThrow() }
            _message.value =
                result.fold(
                    onSuccess = { count -> getString(Res.string.op_imported_channels, count) },
                    onFailure = { e -> getString(Res.string.op_import_failed, e.message ?: e.toString()) },
                )
        }
    }

    fun exportSubscriptions(uri: Uri) {
        viewModelScope.launch {
            val text = videoRepository.exportSubscriptionsFreeTube()
            val result = withContext(Dispatchers.IO) { runCatching { writePickedFile(uri, text.encodeToByteArray()) } }
            _message.value =
                result.fold(
                    onSuccess = { getString(Res.string.op_exported) },
                    onFailure = { e -> getString(Res.string.op_import_failed, e.message ?: e.toString()) },
                )
        }
    }

    fun messageShown() {
        _message.value = null
    }
}

/**
 * What the YouTube-style watch page shows. Set when a video is started from the video section, so the
 * page can show views, channel and the next videos, which the shared player does not know.
 */
object VideoWatch {
    val queue = MutableStateFlow<List<PulseVideo>>(emptyList())
    val playlistName = MutableStateFlow("")
    val requested = MutableStateFlow<PulseVideo?>(null)
    val open = MutableStateFlow(false)

    /** False after "listen as audio": the music player is the right page then. */
    val videoMode = MutableStateFlow(false)
}

/** A 16:9 thumbnail is what tells the shared player this queue item is a video, not a song. */
fun PulseVideo.toTrack(): Track =
    Track(
        album = null,
        artists = listOf(Artist(id = channelId, name = channelName)),
        duration = formatDuration(durationSeconds),
        durationSeconds = durationSeconds.toInt(),
        isAvailable = true,
        isExplicit = false,
        likeStatus = "INDIFFERENT",
        thumbnails = listOf(Thumbnail(720, thumbnail ?: "https://i.ytimg.com/vi/$id/hq720.jpg", 1280)),
        title = title,
        videoId = id,
        videoType = "MUSIC_VIDEO_TYPE_UGC",
        category = null,
        feedbackTokens = null,
        resultType = "video",
        year = null,
    )

fun formatDuration(seconds: Long): String {
    if (seconds <= 0) return ""
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "$h:${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}" else "$m:${s.toString().padStart(2, '0')}"
}
