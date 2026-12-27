package com.maxrave.simpmusic.viewModel

import androidx.lifecycle.viewModelScope
import com.maxrave.domain.data.model.personal.TasteArtist
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.repository.ArtistRepository
import com.maxrave.domain.repository.HomeRepository
import com.maxrave.domain.repository.PersonalHomeRepository
import com.maxrave.domain.repository.SearchRepository
import com.maxrave.simpmusic.viewModel.base.BaseViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The page that asks for favourite artists, so the start page knows the listener from the first day. */
class FavoriteArtistsViewModel(
    private val personalHomeRepository: PersonalHomeRepository,
    private val homeRepository: HomeRepository,
    private val artistRepository: ArtistRepository,
    private val searchRepository: SearchRepository,
    private val dataStoreManager: DataStoreManager,
) : BaseViewModel() {
    data class UiState(
        val loading: Boolean = true,
        val suggestions: List<TasteArtist> = emptyList(),
        val picked: List<TasteArtist> = emptyList(),
        val query: String = "",
        /** Null while nothing is searched for. */
        val found: List<TasteArtist>? = null,
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> get() = _uiState
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            val picked = personalHomeRepository.state.first().picked
            _uiState.update { it.copy(picked = picked, suggestions = picked) }
            // The country's most heard artists first, the world's after them.
            listOf(dataStoreManager.location.first(), "ZZ").distinct().forEach { country ->
                val artists =
                    homeRepository
                        .getChartData(country)
                        .firstOrNull()
                        ?.data
                        ?.artists
                        ?.itemArtists
                        .orEmpty()
                        .map { TasteArtist(it.browseId, it.title, it.thumbnails.lastOrNull()?.url) }
                _uiState.update { state ->
                    state.copy(suggestions = (state.suggestions + artists).distinctBy { it.channelId })
                }
            }
            _uiState.update { it.copy(loading = false) }
        }
    }

    fun toggle(artist: TasteArtist) {
        val picking = _uiState.value.picked.none { it.channelId == artist.channelId }
        _uiState.update { state ->
            state.copy(
                picked = if (picking) state.picked + artist else state.picked.filterNot { it.channelId == artist.channelId },
                // One found by searching stays in the grid once the search is cleared.
                suggestions = if (picking) (state.suggestions + artist).distinctBy { it.channelId } else state.suggestions,
            )
        }
        if (picking) revealRelated(artist)
    }

    /** Picking an artist brings similar ones into the grid right after it. */
    private fun revealRelated(artist: TasteArtist) {
        viewModelScope.launch {
            val related =
                artistRepository
                    .getArtistData(artist.channelId)
                    .firstOrNull()
                    ?.data
                    ?.related
                    ?.results
                    .orEmpty()
                    .filter { it.browseId.startsWith("UC") }
                    .take(RELATED)
                    .map { TasteArtist(it.browseId, it.title, it.thumbnails.lastOrNull()?.url) }
            _uiState.update { state ->
                val shown = state.suggestions.mapTo(HashSet()) { it.channelId }
                val at = state.suggestions.indexOfFirst { it.channelId == artist.channelId }
                val new = related.filterNot { it.channelId in shown }
                state.copy(suggestions = state.suggestions.toMutableList().apply { addAll(at + 1, new) })
            }
        }
    }

    fun search(query: String) {
        searchJob?.cancel()
        _uiState.update { it.copy(query = query, found = if (query.isBlank()) null else it.found) }
        if (query.isBlank()) return
        searchJob =
            viewModelScope.launch {
                delay(SEARCH_DELAY_MS)
                val found =
                    searchRepository
                        .getSearchDataArtist(query.trim())
                        .firstOrNull()
                        ?.data
                        .orEmpty()
                        .filter { it.browseId.startsWith("UC") }
                        .map { TasteArtist(it.browseId, it.artist, it.thumbnails.lastOrNull()?.url) }
                        .distinctBy { it.channelId }
                _uiState.update { it.copy(found = found) }
            }
    }

    /** Keeps the picks. Leaving without any is an answer too: the page does not come back by itself. */
    fun save(
        artists: List<TasteArtist>,
        onDone: () -> Unit,
    ) {
        viewModelScope.launch {
            withContext(NonCancellable) { personalHomeRepository.saveArtists(artists) }
            onDone()
        }
    }

    private companion object {
        const val RELATED = 6
        const val SEARCH_DELAY_MS = 350L
    }
}
