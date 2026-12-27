package app.openpulse.viewModel

import androidx.lifecycle.viewModelScope
import app.openpulse.common.Config
import app.openpulse.domain.data.entities.SongEntity
import app.openpulse.domain.data.model.browse.album.Track
import app.openpulse.domain.data.model.home.HomeDataCombine
import app.openpulse.domain.data.model.home.HomeItem
import app.openpulse.domain.data.model.mood.Mood
import app.openpulse.domain.data.model.personal.HiddenTaste
import app.openpulse.domain.data.model.personal.PersonalMix
import app.openpulse.domain.data.model.personal.PersonalShelf
import app.openpulse.domain.data.model.searchResult.songs.Thumbnail
import app.openpulse.domain.manager.DataStoreManager
import app.openpulse.domain.manager.DataStoreManager.Values.TRUE
import app.openpulse.domain.mediaservice.handler.PlaylistType
import app.openpulse.domain.mediaservice.handler.QueueData
import app.openpulse.domain.repository.HomeRepository
import app.openpulse.domain.repository.PersonalHomeRepository
import app.openpulse.domain.utils.Resource
import app.openpulse.domain.utils.toTrack
import app.openpulse.logger.Logger
import app.openpulse.ui.component.title
import app.openpulse.viewModel.base.BaseViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import openpulse.composeapp.generated.resources.Res
import openpulse.composeapp.generated.resources.music_video
import openpulse.composeapp.generated.resources.new_release
import openpulse.composeapp.generated.resources.op_home_hidden_done
import openpulse.composeapp.generated.resources.op_home_mixes
import openpulse.composeapp.generated.resources.op_home_new_from_artists
import openpulse.composeapp.generated.resources.op_home_quick_picks
import openpulse.composeapp.generated.resources.op_home_similar_to
import openpulse.composeapp.generated.resources.quick_picks
import openpulse.composeapp.generated.resources.song
import openpulse.composeapp.generated.resources.view_count

class HomeViewModel(
    private val dataStoreManager: DataStoreManager,
    private val homeRepository: HomeRepository,
    private val personalHomeRepository: PersonalHomeRepository,
) : BaseViewModel() {
    private val _homeItemList: MutableStateFlow<List<HomeItem>> =
        MutableStateFlow(arrayListOf())

    /** The listener's own shelves, worked out on the device; null until the first ones are ready. */
    private val personalShelves: MutableStateFlow<List<HomeItem>?> = MutableStateFlow(null)
    private var personalJob: Job? = null

    private var _params: MutableStateFlow<String?> = MutableStateFlow(null)
    val params: StateFlow<String?> = _params

    /**
     * The personal shelves first, YouTube's below them. A mood shows YouTube's alone. Without an answer
     * from YouTube the list stays empty, so the page still says that it is offline.
     */
    val homeItemList: StateFlow<List<HomeItem>> =
        combine(_homeItemList, personalShelves, _params) { youTube, personal, params ->
            if (youTube.isEmpty() || params != null || personal.isNullOrEmpty()) {
                youTube
            } else {
                // Our own quick picks take the place of YouTube's.
                val quickPicks = getString(Res.string.quick_picks)
                personal + youTube.filterNot { it.title == quickPicks }
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _askForArtists = MutableStateFlow(false)

    /** Nothing is known about the listener yet: the page that asks for favourite artists should open. */
    val askForArtists: StateFlow<Boolean> = _askForArtists

    private var _homeListState = MutableStateFlow<ListState>(ListState.IDLE)
    val homeListState: StateFlow<ListState> = _homeListState

    private var _continuation = MutableStateFlow<String?>(null)
    val continuation: StateFlow<String?> = _continuation

    private val _exploreMoodItem: MutableStateFlow<Mood?> = MutableStateFlow(null)
    val exploreMoodItem: StateFlow<Mood?> = _exploreMoodItem
    private val _accountInfo: MutableStateFlow<Pair<String?, String?>?> = MutableStateFlow(null)
    val accountInfo: StateFlow<Pair<String?, String?>?> = _accountInfo

    private var homeJob: Job? = null

    val showSnackBarErrorState = MutableSharedFlow<String>()

    private val _newRelease: MutableStateFlow<List<HomeItem>> = MutableStateFlow(arrayListOf())
    val newRelease: StateFlow<List<HomeItem>> = _newRelease

    val loading = MutableStateFlow<Boolean>(true)
    private var regionCode: String = ""
    private var language: String = ""

    private val _songEntity: MutableStateFlow<SongEntity?> = MutableStateFlow(null)
    val songEntity: StateFlow<SongEntity?> = _songEntity

    // For showing alert that should log in to YouTube
    private val _showLogInAlert: MutableStateFlow<Boolean> = MutableStateFlow(false)
    val showLogInAlert: StateFlow<Boolean> = _showLogInAlert

    val dataSyncId =
        dataStoreManager
            .dataSyncId
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    private val _mainHomeThumbnail: MutableStateFlow<String?> = MutableStateFlow(null)
    val mainHomeThumbnail: StateFlow<String?> = _mainHomeThumbnail

    // The page background image YouTube sends with Home, null when it sends none.
    private val _homeBackground: MutableStateFlow<String?> = MutableStateFlow(null)
    val homeBackground: StateFlow<String?> = _homeBackground

    init {
        if (runBlocking { dataStoreManager.cookie.first() }.isEmpty() &&
            runBlocking {
                dataStoreManager.shouldShowLogInRequiredAlert.first() == TRUE
            }
        ) {
            _showLogInAlert.update { true }
        }
        homeJob = Job()
        viewModelScope.launch {
            // Also runs again after a reset, a new pick or a hidden song.
            combine(personalHomeRepository.enabled, personalHomeRepository.state) { enabled, state -> enabled to state }
                .distinctUntilChanged()
                .collect {
                    loadPersonalShelves(refresh = false)
                    _askForArtists.value = personalHomeRepository.shouldAskForArtists()
                }
        }
        viewModelScope.launch {
            language = dataStoreManager.language.first()
            //  refresh when region change
            val job1 =
                launch {
                    dataStoreManager.location.distinctUntilChanged().collect {
                        regionCode = it
                        getHomeItemList(params.value)
                    }
                }
            //  refresh when language change
            val job2 =
                launch {
                    dataStoreManager.language.distinctUntilChanged().collect {
                        language = it
                        getHomeItemList(params.value)
                    }
                }
            val job3 =
                launch {
                    dataStoreManager.cookie.distinctUntilChanged().collect {
                        getHomeItemList(params.value)
                        _accountInfo.emit(
                            Pair(
                                dataStoreManager.getString("AccountName").first(),
                                dataStoreManager.getString("AccountThumbUrl").first(),
                            ),
                        )
                    }
                }
            val job4 =
                launch {
                    params.collectLatest {
                        getHomeItemList(it)
                    }
                }
            val job5 =
                launch {
                    dataStoreManager
                        .cookie
                        .distinctUntilChanged()
                        .collectLatest {
                            if (it.isNotEmpty()) {
                                Logger.w(tag, "Cookie changed, refreshing home")
                                loading.value = true
                                delay(1000) // To wait for the cookie to be saved properly
                                getHomeItemList(params.value)
                            }
                        }
                }
            val job6 =
                launch {
                    homeItemList.collectLatest { list ->
                        _mainHomeThumbnail.value =
                            list
                                .firstOrNull()
                                ?.contents
                                ?.firstOrNull()
                                ?.thumbnails
                                ?.lastOrNull()
                                ?.url
                    }
                }
            job1.join()
            job2.join()
            job3.join()
            job4.join()
            job5.join()
            job6.join()
        }
    }

    fun doneShowLogInAlert(neverShowAgain: Boolean = false) {
        viewModelScope.launch {
            _showLogInAlert.update { false }
            if (neverShowAgain) {
                dataStoreManager.setShouldShowLogInRequiredAlert(false)
            }
        }
    }

    fun getHomeItemList(params: String? = null) {
        loading.value = true
        _homeListState.value = ListState.LOADING
        language = runBlocking { dataStoreManager.language.first() }
        regionCode = runBlocking { dataStoreManager.location.first() }
        homeJob?.cancel()
        homeJob =
            viewModelScope.launch {
                combine(
                    homeRepository.getHomeData(
                        params,
                        getString(Res.string.view_count),
                        getString(Res.string.song),
                    ),
                    homeRepository.getMoodAndMomentsData(),
                    homeRepository.getNewRelease(
                        getString(Res.string.new_release),
                        getString(Res.string.music_video),
                    ),
                ) { home, exploreMood, newRelease ->
                    HomeDataCombine(home, exploreMood, newRelease)
                }.collect { result ->
                    val home = result.home
                    Logger.d("home size", "${home.data?.second?.size}")
                    val exploreMoodItem = result.mood
                    val newRelease = result.newRelease
                    when (home) {
                        is Resource.Success -> {
                            _continuation.value = home.data?.first
                            _homeItemList.value = home.data?.second ?: listOf()
                            _homeBackground.value = home.data?.third
                        }

                        else -> {
                            _continuation.value = null
                            _homeItemList.value = listOf()
                        }
                    }
                    if (continuation.value.isNullOrEmpty()) {
                        _homeListState.value = ListState.PAGINATION_EXHAUST
                    } else {
                        _homeListState.value = ListState.IDLE
                    }
                    when (newRelease) {
                        is Resource.Success -> {
                            _newRelease.value = newRelease.data ?: arrayListOf()
                        }

                        else -> {
                            _newRelease.value = arrayListOf()
                        }
                    }
                    when (exploreMoodItem) {
                        is Resource.Success -> {
                            _exploreMoodItem.value = exploreMoodItem.data
                        }

                        else -> {
                            _exploreMoodItem.value = null
                        }
                    }
                    Logger.d("HomeViewModel", "getHomeItemList: $result")
                    dataStoreManager.cookie.first().let {
                        if (it != "") {
                            _accountInfo.emit(
                                Pair(
                                    dataStoreManager.getString("AccountName").first(),
                                    dataStoreManager.getString("AccountThumbUrl").first(),
                                ),
                            )
                        }
                    }
                    when {
                        home is Resource.Error -> home.message
                        exploreMoodItem is Resource.Error -> exploreMoodItem.message
                        else -> null
                    }?.let {
                        showSnackBarErrorState.emit(it)
                        Logger.w("Error", "getHomeItemList: ${home.message}")
                        Logger.w("Error", "getHomeItemList: ${exploreMoodItem.message}")
                    }
                    // The page opens with the personal shelves in place, instead of moving down when they come.
                    if (params == null) withTimeoutOrNull(PERSONAL_WAIT_MS) { personalShelves.first { it != null } }
                    loading.value = false
                }
            }
    }

    /** Pulled down: a new selection in the personal shelves, and YouTube's shelves again. */
    fun refresh() {
        loadPersonalShelves(refresh = true)
        getHomeItemList(params.value)
    }

    private fun loadPersonalShelves(refresh: Boolean) {
        personalJob?.cancel()
        if (refresh) personalShelves.value = null
        personalJob =
            viewModelScope.launch {
                personalShelves.value =
                    try {
                        personalHomeRepository.shelves(refresh).map { it.toHomeItem() }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Logger.e(tag, "Personal shelves failed: ${e.message}", e)
                        emptyList()
                    }
            }
    }

    private fun PersonalShelf.toHomeItem(): HomeItem =
        when (this) {
            is PersonalShelf.QuickPicks ->
                HomeItem(contents = cards, title = getString(Res.string.op_home_quick_picks), itemsPerColumn = 4, isPersonal = true)

            is PersonalShelf.Mixes ->
                HomeItem(contents = emptyList(), title = getString(Res.string.op_home_mixes), isPersonal = true, mixes = mixes)

            is PersonalShelf.SimilarTo ->
                HomeItem(
                    contents = contents,
                    title = artist.name,
                    subtitle = getString(Res.string.op_home_similar_to),
                    thumbnail = artist.thumbnail?.let { listOf(Thumbnail(544, it, 544)) },
                    channelId = artist.channelId,
                    isPersonal = true,
                )

            is PersonalShelf.NewFromArtists ->
                HomeItem(contents = contents, title = getString(Res.string.op_home_new_from_artists), isPersonal = true)
        }

    /** The page opens by itself only this once, however the listener leaves it. */
    fun artistsAsked() {
        _askForArtists.value = false
        viewModelScope.launch { personalHomeRepository.saveArtists(emptyList()) }
    }

    fun hide(item: HiddenTaste) {
        viewModelScope.launch {
            personalHomeRepository.hide(item)
            makeToast(getString(Res.string.op_home_hidden_done))
        }
    }

    /** A shelf's "Play all": YouTube's own finite queue of that shelf's songs, or a personal shelf's own. */
    fun playAll(item: HomeItem) {
        item.playAllEndpoint?.let { return playFromEndpoint(it, item.title) }
        play(item.contents.filter { !it?.videoId.isNullOrEmpty() }.mapNotNull { it?.toTrack() }, item.title)
    }

    fun playMix(mix: PersonalMix) = play(mix.tracks, getString(mix.kind.title()))

    private fun play(
        tracks: List<Track>,
        name: String,
    ) {
        val first = tracks.firstOrNull() ?: return
        setQueueData(
            QueueData.Data(
                listTracks = ArrayList(tracks),
                firstPlayedTrack = first,
                playlistId = null,
                playlistName = name,
                playlistType = PlaylistType.PLAYLIST,
                continuation = null,
            ),
        )
        loadMediaItem(first, Config.PLAYLIST_CLICK, 0)
    }

    fun getContinueHomeItem(continuation: String?) {
        viewModelScope.launch {
            if (continuation.isNullOrEmpty()) {
                _homeListState.value = ListState.PAGINATION_EXHAUST
                return@launch
            } else {
                log("Get more home item with continuation: $continuation")
                _homeListState.value = ListState.PAGINATING
                homeRepository
                    .getHomeDataContinue(
                        continuation,
                        getString(Res.string.view_count),
                        getString(Res.string.song),
                    ).collect { home ->
                        when (home) {
                            is Resource.Success -> {
                                _continuation.value = home.data?.first
                                val newItems = home.data?.second ?: listOf()
                                _homeItemList.update { it + newItems }
                                if (home.data?.first.isNullOrEmpty()) {
                                    _homeListState.value = ListState.PAGINATION_EXHAUST
                                } else {
                                    _homeListState.value = ListState.IDLE
                                }
                            }

                            is Resource.Error -> {
                                _continuation.value = null
                                Logger.w(tag, "getContinueHomeItem: ${home.message}")
                                showSnackBarErrorState.emit(home.message ?: "Unknown error")
                                _homeListState.value = ListState.PAGINATION_EXHAUST
                            }
                        }
                    }
            }
        }
    }

    fun setParams(params: String?) {
        _params.value = params
    }

    override fun onCleared() {
        super.onCleared()
        homeJob?.cancel()
    }

    companion object {
        private const val PERSONAL_WAIT_MS = 5_000L

        // Home params
        const val HOME_PARAMS_RELAX = "ggM8SgQIBxADSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
        const val HOME_PARAMS_SLEEP = "ggM8SgQIBxABSgQIBRADSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
        const val HOME_PARAMS_ENERGIZE = "ggM8SgQIBxABSgQIBRABSgQICRADSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
        const val HOME_PARAMS_SAD = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChADSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
        const val HOME_PARAMS_ROMANCE = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRADSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
        const val HOME_PARAMS_FEEL_GOOD = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBADSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
        const val HOME_PARAMS_WORKOUT = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBADSgQIDhABSgQIAxABSgQIBhAB"
        const val HOME_PARAMS_PARTY = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhADSgQIAxABSgQIBhAB"
        const val HOME_PARAMS_COMMUTE = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxADSgQIBhAB"
        const val HOME_PARAMS_FOCUS = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAD"
    }
}