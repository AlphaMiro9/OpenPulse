package app.openpulse.viewModel

import androidx.lifecycle.viewModelScope
import app.openpulse.common.Config
import app.openpulse.common.Config.REMOVED_SONG_DATE_TIME
import app.openpulse.domain.data.model.personal.HiddenTaste
import app.openpulse.domain.data.model.personal.smartShuffledSongs
import app.openpulse.domain.data.entities.ArtistEntity
import app.openpulse.domain.data.entities.DownloadState
import app.openpulse.domain.data.entities.SongEntity
import app.openpulse.domain.extension.now
import app.openpulse.domain.mediaservice.handler.DownloadHandler
import app.openpulse.domain.mediaservice.handler.PlaylistType
import app.openpulse.domain.mediaservice.handler.QueueData
import app.openpulse.domain.repository.AnalyticsRepository
import app.openpulse.domain.repository.ArtistRepository
import app.openpulse.domain.repository.CacheRepository
import app.openpulse.domain.repository.PersonalHomeRepository
import app.openpulse.domain.repository.SongRepository
import app.openpulse.domain.utils.REPLAY_MIX_PLAYLIST_ID
import app.openpulse.domain.utils.toArrayListTrack
import app.openpulse.domain.utils.toSongEntity
import app.openpulse.domain.utils.toTrack
import app.openpulse.ui.screen.home.analytics.monthFullNameResource
import app.openpulse.ui.screen.library.LibraryDynamicPlaylistType
import app.openpulse.viewModel.base.BaseViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.lastOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.atTime
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.koin.core.component.inject
import openpulse.composeapp.generated.resources.Res
import openpulse.composeapp.generated.resources.op_home_hidden_done
import openpulse.composeapp.generated.resources.playlist
import openpulse.composeapp.generated.resources.removed_download
import openpulse.composeapp.generated.resources.wrapped_recap_month
import openpulse.composeapp.generated.resources.wrapped_recap_month_year

class LibraryDynamicPlaylistViewModel(
    private val songRepository: SongRepository,
    private val artistRepository: ArtistRepository,
    private val analyticsRepository: AnalyticsRepository,
    private val cacheRepository: CacheRepository,
    private val personalHomeRepository: PersonalHomeRepository,
) : BaseViewModel() {
    private val downloadUtils: DownloadHandler by inject()

    private val _listFavoriteSong: MutableStateFlow<List<SongEntity>> = MutableStateFlow(emptyList())
    val listFavoriteSong: StateFlow<List<SongEntity>> get() = _listFavoriteSong

    private val _listFollowedArtist: MutableStateFlow<List<ArtistEntity>> = MutableStateFlow(emptyList())
    val listFollowedArtist: StateFlow<List<ArtistEntity>> get() = _listFollowedArtist

    private val _listMostPlayedSong: MutableStateFlow<List<SongEntity>> = MutableStateFlow(emptyList())
    val listMostPlayedSong: StateFlow<List<SongEntity>> get() = _listMostPlayedSong

    private val _listDownloadedSong: MutableStateFlow<List<SongEntity>> = MutableStateFlow(emptyList())
    val listDownloadedSong: StateFlow<List<SongEntity>> get() = _listDownloadedSong

    /**
     * One month's top songs, filled in only once a route names the month.
     *
     * Unlike the four lists above it is not started in [init] and not observed: there is no
     * "current" month here — the screen may be showing any of the last twelve — so loading is
     * driven by [getMonthlyRecapSong].
     */
    private val _listMonthlyRecapSong: MutableStateFlow<List<SongEntity>> = MutableStateFlow(emptyList())
    val listMonthlyRecapSong: StateFlow<List<SongEntity>> get() = _listMonthlyRecapSong

    /**
     * The name of the month [_listMonthlyRecapSong] currently holds, resolved when it was loaded.
     *
     * Resolved there rather than where the queue is built because "Recap January" needs a format
     * argument, and the only `getString` that takes one suspends — [playAll] and [shuffle] do not.
     * Loading already runs in a coroutine, so the name comes free at the one moment it is knowable.
     */
    private var loadedRecapName: String? = null

    /**
     * Liked songs crediting one artist, filled in once a route names the artist — the same shape as
     * [_listMonthlyRecapSong], since there is no artist to observe until then.
     */
    private val _listArtistLikedSong: MutableStateFlow<List<SongEntity>> = MutableStateFlow(emptyList())
    val listArtistLikedSong: StateFlow<List<SongEntity>> get() = _listArtistLikedSong

    /** That artist's name for the header, or null when the artist was never stored. */
    private val _artistLikedName: MutableStateFlow<String?> = MutableStateFlow(null)
    val artistLikedName: StateFlow<String?> get() = _artistLikedName

    /**
     * Songs the player cache holds in full and that are not downloaded — what plays offline without
     * having been downloaded. Loaded on demand like the recap: the player cache is no database
     * table, so there is nothing to observe, and the screen reloads it each time it opens.
     */
    private val _listCachedSong: MutableStateFlow<List<SongEntity>> = MutableStateFlow(emptyList())
    val listCachedSong: StateFlow<List<SongEntity>> get() = _listCachedSong
    private var cachedSongJob: Job? = null

    /** The local Replay Mix, loaded on demand like the recap: see [loadReplayMixSongs]. */
    private val _listReplayMixSong: MutableStateFlow<List<SongEntity>> = MutableStateFlow(emptyList())
    val listReplayMixSong: StateFlow<List<SongEntity>> get() = _listReplayMixSong

    /** One of the app's own mixes, the same songs as on its card. */
    private val _listPersonalMixSong: MutableStateFlow<List<SongEntity>> = MutableStateFlow(emptyList())
    val listPersonalMixSong: StateFlow<List<SongEntity>> get() = _listPersonalMixSong

    init {
        getFavoriteSong()
        getFollowedArtist()
        getMostPlayedSong()
        getDownloadedSong()
    }

    private fun getFavoriteSong() {
        viewModelScope.launch {
            songRepository.getLikedSongs().collectLatest { likedSong ->
                _listFavoriteSong.value =
                    likedSong.sortedByDescending {
                        it.favoriteAt ?: REMOVED_SONG_DATE_TIME
                    }
            }
        }
    }

    private fun getFollowedArtist() {
        viewModelScope.launch {
            artistRepository.getFollowedArtists().collectLatest { followedArtist ->
                _listFollowedArtist.value =
                    followedArtist.sortedByDescending {
                        it.followedAt ?: REMOVED_SONG_DATE_TIME
                    }
            }
        }
    }

    private fun getMostPlayedSong() {
        viewModelScope.launch {
            songRepository.getMostPlayedSongs().collectLatest { mostPlayedSong ->
                _listMostPlayedSong.value = mostPlayedSong.sortedByDescending { it.totalPlayTime }
            }
        }
    }

    private fun getDownloadedSong() {
        viewModelScope.launch {
            songRepository.getDownloadedSongs().collectLatest { downloadedSong ->
                _listDownloadedSong.value =
                    (downloadedSong ?: emptyList()).sortedByDescending {
                        it.downloadedAt ?: REMOVED_SONG_DATE_TIME
                    }
            }
        }
    }

    /**
     * One calendar month's top songs, newest ranking first.
     *
     * Same two steps the Analytics screen's top-tracks list takes — the ranking from
     * [app.openpulse.domain.repository.AnalyticsRepository], then each row's `videoId` paired with
     * its stored [SongEntity] — so a recap and the Analytics list can never disagree about what
     * was played.
     *
     * The month's bounds are local wall-clock and inclusive at both ends, matching
     * `WrappedViewModel.yearRange`: the query underneath matches with `BETWEEN`, so ending at
     * midnight on the 1st of the next month would drop the last day of this one.
     */
    fun getMonthlyRecapSong(recap: LibraryDynamicPlaylistType.MonthlyRecap) {
        viewModelScope.launch {
            loadedRecapName = recapName(recap)
            val firstDay = LocalDate(recap.year, recap.month, 1)
            val lastDay = firstDay.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)
            analyticsRepository
                .queryTopPlayedSongsInRange(
                    startTimestamp = firstDay.atTime(0, 0),
                    endTimestamp = lastDay.atTime(23, 59, 59),
                ).collectLatest { rows ->
                    _listMonthlyRecapSong.value =
                        rows
                            // Capped after resolving, not before: a row whose song row is gone
                            // would otherwise leave a "top 50" 49 long. The query already stops at
                            // 100, so this reaches at most that far — the same shape as
                            // `WrappedViewModel.resolveTop`.
                            .mapNotNull { songRepository.getSongById(it.videoId).lastOrNull() }
                            .take(MONTHLY_RECAP_LIMIT)
                }
        }
    }

    /**
     * Liked songs crediting [artistLiked]'s artist, ordered like [getFavoriteSong] so this list and
     * Favorites agree. Observed rather than read once: unliking a song here drops it from the list.
     */
    fun getArtistLikedSong(artistLiked: LibraryDynamicPlaylistType.ArtistLiked) {
        viewModelScope.launch {
            _artistLikedName.value = artistRepository.getArtistById(artistLiked.channelId).firstOrNull()?.name
        }
        viewModelScope.launch {
            songRepository.getLikedSongsByArtist(artistLiked.channelId).collectLatest { likedSong ->
                _listArtistLikedSong.value =
                    likedSong.sortedByDescending {
                        it.favoriteAt ?: REMOVED_SONG_DATE_TIME
                    }
            }
        }
    }

    fun getCachedSong() {
        cachedSongJob?.cancel()
        cachedSongJob =
            viewModelScope.launch {
                _listCachedSong.value = loadCachedSongs(cacheRepository, songRepository)
            }
    }

    fun getReplayMixSong() {
        viewModelScope.launch {
            _listReplayMixSong.value = loadReplayMixSongs(analyticsRepository, songRepository)
        }
    }

    fun getPersonalMix(type: LibraryDynamicPlaylistType.Personal) {
        viewModelScope.launch {
            val songs = personalHomeRepository.mix(type.kind)?.tracks.orEmpty().map { it.toSongEntity() }
            _listPersonalMixSong.value = songs
            // Stored like a radio's songs: adding several of them to a playlist only finds songs
            // that are in the database.
            songs.forEach { songRepository.insertSong(it.copy(inLibrary = REMOVED_SONG_DATE_TIME)).firstOrNull() }
        }
    }

    /** Never suggested again, and gone from the list at once. */
    fun hide(item: HiddenTaste) {
        _listPersonalMixSong.update { songs ->
            songs.filterNot { if (item.isArtist) item.id in it.artistId.orEmpty() else it.videoId == item.id }
        }
        viewModelScope.launch {
            personalHomeRepository.hide(item)
            makeToast(getString(Res.string.op_home_hidden_done))
        }
    }

    /**
     * Removes the downloads behind the Downloaded list's multi-select action, the same way the
     * song menu's Download toggle does.
     *
     * The rows leave the list first: [SongRepository.getDownloadedSongs] is read once rather than
     * observed, so nothing else would take them off the screen.
     */
    fun removeDownloads(videoIds: List<String>) {
        if (videoIds.isEmpty()) return
        _listDownloadedSong.update { songs -> songs.filterNot { it.videoId in videoIds } }
        viewModelScope.launch {
            // Off the main thread: Desktop's removeDownload scans the downloads folder once per
            // song, and a selection can hold 25 of them.
            withContext(Dispatchers.IO) {
                videoIds.forEach { videoId ->
                    downloadUtils.removeDownload(videoId)
                    songRepository.updateDownloadState(videoId, DownloadState.STATE_NOT_DOWNLOADED)
                }
            }
            // One toast for the batch, as the other selection actions do.
            makeToast(getString(Res.string.removed_download))
        }
    }

    fun removeFromCache(videoId: String) {
        viewModelScope.launch {
            cacheRepository.removeCachedSong(videoId)
            getCachedSong()
        }
    }

    /** "Recap January", or "Recap January 2025" once the year stops being obvious. */
    private suspend fun recapName(recap: LibraryDynamicPlaylistType.MonthlyRecap): String {
        val month =
            org.jetbrains.compose.resources
                .getString(monthFullNameResource(Month(recap.month)))
        return if (recap.year == now().date.year) {
            org.jetbrains.compose.resources
                .getString(Res.string.wrapped_recap_month, month)
        } else {
            org.jetbrains.compose.resources
                .getString(Res.string.wrapped_recap_month_year, month, recap.year.toString())
        }
    }

    /**
     * What the Now Playing screen calls the queue this screen started.
     *
     * A recap cannot answer [LibraryDynamicPlaylistType.name] with its own name, so it is the one
     * case read from the name resolved at load time instead.
     */
    private fun playlistName(type: LibraryDynamicPlaylistType): String {
        val name =
            when (type) {
                is LibraryDynamicPlaylistType.MonthlyRecap -> loadedRecapName ?: getString(type.name())
                is LibraryDynamicPlaylistType.ArtistLiked ->
                    listOfNotNull(getString(type.name()), _artistLikedName.value).joinToString(" · ")
                else -> getString(type.name())
            }
        // A mix is named on its own, as YouTube's mixes are: "Replay Mix", not "Playlist Replay Mix".
        if (type == LibraryDynamicPlaylistType.ReplayMix || type is LibraryDynamicPlaylistType.Personal) return name
        return "${getString(Res.string.playlist)} $name"
    }

    /** Replay Mix plays as a radio and is extended once it runs out; every other list just ends. */
    private fun queueId(type: LibraryDynamicPlaylistType): String? =
        if (type == LibraryDynamicPlaylistType.ReplayMix) REPLAY_MIX_PLAYLIST_ID else null

    fun playSong(
        videoId: String,
        type: LibraryDynamicPlaylistType,
    ) {
        val (targetList, playTrack) =
            when (type) {
                LibraryDynamicPlaylistType.Favorite -> listFavoriteSong.value to listFavoriteSong.value.find { it.videoId == videoId }
                LibraryDynamicPlaylistType.Downloaded -> listDownloadedSong.value to listDownloadedSong.value.find { it.videoId == videoId }
                LibraryDynamicPlaylistType.Cached -> listCachedSong.value to listCachedSong.value.find { it.videoId == videoId }
                LibraryDynamicPlaylistType.ReplayMix -> listReplayMixSong.value to listReplayMixSong.value.find { it.videoId == videoId }
                is LibraryDynamicPlaylistType.Personal -> listPersonalMixSong.value to listPersonalMixSong.value.find { it.videoId == videoId }
                LibraryDynamicPlaylistType.Followed -> return
                LibraryDynamicPlaylistType.MostPlayed -> listMostPlayedSong.value to listMostPlayedSong.value.find { it.videoId == videoId }
                is LibraryDynamicPlaylistType.MonthlyRecap ->
                    listMonthlyRecapSong.value to listMonthlyRecapSong.value.find { it.videoId == videoId }
                is LibraryDynamicPlaylistType.ArtistLiked ->
                    listArtistLikedSong.value to listArtistLikedSong.value.find { it.videoId == videoId }
                else -> return
            }
        if (playTrack == null) return
        setQueueData(
            QueueData.Data(
                listTracks = targetList.toArrayListTrack(),
                firstPlayedTrack = playTrack.toTrack(),
                playlistId = queueId(type),
                playlistName = playlistName(type),
                playlistType = PlaylistType.RADIO,
                continuation = null,
            ),
        )
        loadMediaItem(
            playTrack.toTrack(),
            Config.PLAYLIST_CLICK,
            targetList.indexOf(playTrack).coerceAtLeast(0),
        )
    }

    private fun getSongList(type: LibraryDynamicPlaylistType): List<SongEntity> =
        when (type) {
            LibraryDynamicPlaylistType.Favorite -> listFavoriteSong.value
            LibraryDynamicPlaylistType.Downloaded -> listDownloadedSong.value
            LibraryDynamicPlaylistType.Cached -> listCachedSong.value
            LibraryDynamicPlaylistType.ReplayMix -> listReplayMixSong.value
            is LibraryDynamicPlaylistType.Personal -> listPersonalMixSong.value
            LibraryDynamicPlaylistType.MostPlayed -> listMostPlayedSong.value
            is LibraryDynamicPlaylistType.MonthlyRecap -> listMonthlyRecapSong.value
            is LibraryDynamicPlaylistType.ArtistLiked -> listArtistLikedSong.value
            else -> emptyList()
        }

    fun playAll(type: LibraryDynamicPlaylistType) {
        val targetList = getSongList(type)
        val firstTrack = targetList.firstOrNull() ?: return
        setQueueData(
            QueueData.Data(
                listTracks = targetList.toArrayListTrack(),
                firstPlayedTrack = firstTrack.toTrack(),
                playlistId = queueId(type),
                playlistName = playlistName(type),
                playlistType = PlaylistType.RADIO,
                continuation = null,
            ),
        )
        loadMediaItem(
            firstTrack.toTrack(),
            Config.PLAYLIST_CLICK,
            0,
        )
    }

    fun shuffle(type: LibraryDynamicPlaylistType) {
        val targetList = getSongList(type)
        if (targetList.isEmpty()) return
        val shuffledList = targetList.smartShuffledSongs()
        val firstTrack = shuffledList.first()
        setQueueData(
            QueueData.Data(
                listTracks = shuffledList.toArrayListTrack(),
                firstPlayedTrack = firstTrack.toTrack(),
                playlistId = queueId(type),
                playlistName = playlistName(type),
                playlistType = PlaylistType.RADIO,
                continuation = null,
            ),
        )
        loadMediaItem(
            firstTrack.toTrack(),
            Config.PLAYLIST_CLICK,
            0,
        )
    }

    companion object {
        /** Songs a monthly recap holds. The ranking underneath already stops at 100. */
        private const val MONTHLY_RECAP_LIMIT = 50
    }
}

/**
 * The local Replay Mix: the songs played most in the last [REPLAY_MIX_WEEK_DAYS] days, then the
 * songs of the last [REPLAY_MIX_MONTH_DAYS] days not already in it, up to [REPLAY_MIX_LIMIT]. Both
 * windows end at midnight today, so the list stays the same all day and changes once a day. Used by
 * the Replay Mix list and by the card in Library that previews it, so the two always agree.
 */
internal suspend fun loadReplayMixSongs(
    analyticsRepository: AnalyticsRepository,
    songRepository: SongRepository,
): List<SongEntity> {
    val today = now().date
    val end = today.atTime(0, 0)
    val ranked =
        listOf(REPLAY_MIX_WEEK_DAYS, REPLAY_MIX_MONTH_DAYS).flatMap { days ->
            analyticsRepository
                .queryTopPlayedSongsInRange(today.minus(days, DateTimeUnit.DAY).atTime(0, 0), end)
                .first()
        }
    val ids = ranked.map { it.videoId }.distinct()
    if (ids.isEmpty()) return emptyList()
    // Keeps the ranking order and drops songs whose row is gone.
    return songRepository.getSongsByListVideoId(ids).first().take(REPLAY_MIX_LIMIT)
}

private const val REPLAY_MIX_WEEK_DAYS = 7
private const val REPLAY_MIX_MONTH_DAYS = 30
private const val REPLAY_MIX_LIMIT = 100

/**
 * Songs the player cache holds in full and that are not downloaded, last played first — the
 * "Cached" list, and the card in Library that previews it. A cached song whose row was swept by
 * "clear listening history" has nothing to show, so it is left out.
 */
internal suspend fun loadCachedSongs(
    cacheRepository: CacheRepository,
    songRepository: SongRepository,
): List<SongEntity> {
    val ids = cacheRepository.getFullyCachedSongIds()
    if (ids.isEmpty()) return emptyList()
    return songRepository
        .getSongsByListVideoId(ids)
        .first()
        .filter { it.downloadState != DownloadState.STATE_DOWNLOADED }
        .sortedByDescending { it.inLibrary }
}