package com.maxrave.simpmusic.viewModel

import androidx.lifecycle.viewModelScope
import com.maxrave.domain.data.model.personal.HiddenTaste
import com.maxrave.domain.data.model.personal.LearnedTaste
import com.maxrave.domain.repository.PersonalHomeRepository
import com.maxrave.simpmusic.viewModel.base.BaseViewModel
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
