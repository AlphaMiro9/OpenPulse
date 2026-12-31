package app.openpulse.viewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.openpulse.domain.data.model.devicesync.DeviceSyncState
import app.openpulse.domain.data.model.devicesync.PendingSettings
import app.openpulse.domain.data.model.devicesync.ResumeOffer
import app.openpulse.domain.data.model.devicesync.SyncOptions
import app.openpulse.domain.mediaservice.handler.MediaPlayerHandler
import app.openpulse.domain.repository.DeviceSyncRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The user's paired devices, what they exchange, and picking up where another one stopped. */
class DeviceSyncViewModel(
    private val repository: DeviceSyncRepository,
    private val player: MediaPlayerHandler,
) : ViewModel() {
    val state: StateFlow<DeviceSyncState> = repository.state
    val pendingSettings: StateFlow<PendingSettings?> = repository.pendingSettings
    val resumeOffer: StateFlow<ResumeOffer?> = repository.resumeOffer

    private val _joining = MutableStateFlow(false)
    val joining: StateFlow<Boolean> = _joining.asStateFlow()

    fun showCode() = repository.invite()

    fun hideCode() = repository.endInvite()

    /** Any other code is ignored, and the camera keeps looking. */
    fun isCode(text: String) = repository.isInvite(text)

    fun join(text: String) {
        if (_joining.value) return
        _joining.value = true
        viewModelScope.launch {
            try {
                repository.join(text)
            } finally {
                _joining.value = false
            }
        }
    }

    fun remove(id: String) {
        viewModelScope.launch { repository.part(id) }
    }

    fun syncNow() {
        viewModelScope.launch { repository.syncNow() }
    }

    fun change(change: (SyncOptions) -> SyncOptions) {
        viewModelScope.launch { repository.setOptions(change) }
    }

    fun setAnywhere(on: Boolean) = repository.setAnywhere(on)

    fun applySettings(restart: () -> Unit) {
        viewModelScope.launch {
            repository.applyPendingSettings()
            restart()
        }
    }

    fun dismissSettings() {
        viewModelScope.launch { repository.dismissPendingSettings() }
    }

    fun resume() {
        viewModelScope.launch { player.replaceQueueAndPlay { repository.takeResume() } }
    }

    fun dismissResume() {
        viewModelScope.launch { repository.dismissResume() }
    }

    override fun onCleared() = repository.endInvite()
}
