package app.openpulse.viewModel

import androidx.lifecycle.viewModelScope
import app.openpulse.domain.data.model.personal.HiddenTaste
import app.openpulse.domain.data.model.personal.LearnedTaste
import app.openpulse.domain.repository.PersonalHomeRepository
import app.openpulse.viewModel.base.BaseViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the personal start page builds on, for the listener to see and correct. */
class LearnedTasteViewModel(
    private val personalHomeRepository: PersonalHomeRepository,
) : BaseViewModel() {
    data class UiState(
        val learned: LearnedTaste,
        val hidden: List<HiddenTaste>,
    )

    /** Null while it is being worked out. */
    val uiState: StateFlow<UiState?> =
        personalHomeRepository.state
            .map { UiState(personalHomeRepository.learned(), it.hidden) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun hide(item: HiddenTaste) {
        viewModelScope.launch { personalHomeRepository.hide(item) }
    }

    fun unhide(id: String) {
        viewModelScope.launch { personalHomeRepository.unhide(id) }
    }
}
