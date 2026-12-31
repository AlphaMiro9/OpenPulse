package app.openpulse.domain.repository

import app.openpulse.domain.data.model.devicesync.DeviceSyncState
import app.openpulse.domain.data.model.devicesync.PendingSettings
import app.openpulse.domain.data.model.devicesync.ResumeOffer
import app.openpulse.domain.data.model.devicesync.SyncOptions
import kotlinx.coroutines.flow.StateFlow

/**
 * Keeps one person's devices alike: library, listening history, where they stopped listening and
 * selected settings. Every device is equal, any number can be paired, and nobody in between can read
 * along. Bound on Android and Desktop only.
 */
interface DeviceSyncRepository {
    val state: StateFlow<DeviceSyncState>
    val pendingSettings: StateFlow<PendingSettings?>
    val resumeOffer: StateFlow<ResumeOffer?>

    /** Shows a QR code in [state] for five minutes. */
    fun invite()

    fun endInvite()

    fun isInvite(text: String): Boolean

    /** Pairs with the device that shows [text]. False when it failed; [state] says why. */
    suspend fun join(text: String): Boolean

    suspend fun part(id: String)

    /**
     * Leaves every pairing. Clearing the listening history calls this, so the deletion never travels
     * to the other devices.
     */
    suspend fun partAll()

    suspend fun syncNow(asked: Boolean = true)

    suspend fun setOptions(change: (SyncOptions) -> SyncOptions)

    fun setAnywhere(on: Boolean)

    /** Told by the platform whenever the network changes. */
    fun network(metered: Boolean)

    /** Writes [pendingSettings] into this device's settings; the caller restarts the app afterwards. */
    suspend fun applyPendingSettings()

    suspend fun dismissPendingSettings()

    /** Puts the offered song and queue where this device keeps its own; the player then restores them. */
    suspend fun takeResume(): Boolean

    suspend fun dismissResume()
}
