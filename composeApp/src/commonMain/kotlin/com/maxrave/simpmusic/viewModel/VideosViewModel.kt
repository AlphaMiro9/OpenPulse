package com.maxrave.simpmusic.viewModel

import androidx.lifecycle.viewModelScope
import com.eygraber.uri.Uri
import com.maxrave.common.Config
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.data.model.pulse.PulseChannel
import com.maxrave.domain.data.model.pulse.PulseChannelRef
import com.maxrave.domain.data.model.pulse.PulseVideo
import com.maxrave.domain.data.model.searchResult.songs.Artist
import com.maxrave.domain.data.model.searchResult.songs.Thumbnail
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.mediaservice.handler.PlaylistType
import com.maxrave.domain.mediaservice.handler.QueueData
import com.maxrave.domain.repository.VideoRepository
import com.maxrave.simpmusic.viewModel.base.BaseViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.op_exported
import simpmusic.composeapp.generated.resources.op_import_failed
import simpmusic.composeapp.generated.resources.op_imported_channels

enum class VideosTab { FEED, SEARCH, CHANNELS, HISTORY }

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
 * The video section of OpenPulse – FreeTube's ideas on top of SimpMusic's player: local
 * subscriptions without an account, a merged subscription feed, plain YouTube search and a
 * private watch history. Playback goes through the shared player, so videos get the same
 * queue, background play, SponsorBlock and fullscreen player as music.
 */
class VideosViewModel(
    private val videoRepository: VideoRepository,
    private val dataStoreManager: DataStoreManager,
) : BaseViewModel() {
    private val _tab = MutableStateFlow(VideosTab.FEED)
    val tab: StateFlow<VideosTab> = _tab.asStateFlow()

    private val _feed = MutableStateFlow(VideoListState())
    val feed: StateFlow<VideoListState> = _feed.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _search = MutableStateFlow(VideoListState())
    val search: StateFlow<VideoListState> = _search.asStateFlow()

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

    val history: StateFlow<List<PulseVideo>> =
        videoRepository.watchHistory.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private var searchJob: Job? = null

    private var feedLoaded = false

    /** Loads the feed the first time the video home is shown. */
    fun ensureFeed() {
        if (feedLoaded) return
        feedLoaded = true
        refreshFeed()
    }

    fun selectTab(tab: VideosTab) {
        _tab.value = tab
    }

    fun refreshFeed() {
        viewModelScope.launch {
            _feed.update { it.copy(loading = true, error = null) }
            videoRepository
                .subscriptionFeed()
                .onSuccess { list -> _feed.value = VideoListState(items = list) }
                .onFailure { e -> _feed.update { it.copy(loading = false, error = e.message ?: e.toString()) } }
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
                    .search(q)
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
                    .search(_query.value, next)
                    .onSuccess { page ->
                        _search.update {
                            it.copy(items = (it.items + page.items).distinctBy { v -> v.id }, nextPage = page.nextPage, loading = false)
                        }
                    }.onFailure { e -> _search.update { it.copy(loading = false, error = e.message) } }
            }
    }

    fun openChannel(channelId: String) {
        viewModelScope.launch {
            _channel.value = ChannelState(loading = true)
            videoRepository
                .channel(channelId)
                .onSuccess { _channel.value = ChannelState(channel = it) }
                .onFailure { e -> _channel.value = ChannelState(error = e.message ?: e.toString()) }
        }
    }

    fun toggleSubscription(channel: PulseChannelRef) {
        viewModelScope.launch {
            if (channel.id in subscribedIds.value) {
                videoRepository.unsubscribe(channel.id)
            } else {
                videoRepository.subscribe(channel)
            }
            refreshFeed()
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
        viewModelScope.launch {
            dataStoreManager.setWatchVideoInsteadOfPlayingAudio(!audioOnly)
            val queue = (list.ifEmpty { listOf(video) }).filterNot { it.isLive && it.id != video.id }
            val tracks = queue.map { it.toTrack() }
            val first = video.toTrack()
            setQueueData(
                QueueData.Data(
                    listTracks = tracks,
                    firstPlayedTrack = first,
                    playlistId = "OPENPULSE_${video.id}",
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
            if (result.isSuccess) refreshFeed()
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

fun formatCount(count: Long): String =
    when {
        count >= 1_000_000_000 -> "${(count / 100_000_000) / 10.0}B".replace(".0B", "B")
        count >= 1_000_000 -> "${(count / 100_000) / 10.0}M".replace(".0M", "M")
        count >= 1_000 -> "${(count / 100) / 10.0}K".replace(".0K", "K")
        else -> count.toString()
    }
