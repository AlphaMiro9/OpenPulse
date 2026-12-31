package app.openpulse.domain.data.model.devicesync

import kotlinx.serialization.Serializable

/** What this device exchanges with the user's others. Each device decides for itself. */
@Serializable
data class SyncOptions(
    /** Likes, followed artists, saved albums, playlists and podcasts, own playlists. */
    val library: Boolean = true,
    val history: Boolean = true,
    /** The song last played, where it stopped and the queue behind it. */
    val resume: Boolean = true,
    val settings: Boolean = true,
    /** Take over another device's settings without asking. */
    val settingsUnasked: Boolean = false,
    val mobileData: Boolean = false,
)

data class DeviceSyncState(
    val link: LinkState = LinkState(),
    val options: SyncOptions = SyncOptions(),
) {
    val paired: Boolean get() = link.devices.isNotEmpty()

    /** Epoch milliseconds of the last complete round with any device. */
    val syncedAt: Long? get() = link.devices.mapNotNull { it.syncedAt }.maxOrNull()
}

/** Settings another device sent that differ from this one's; applied only once the user agrees. */
data class PendingSettings(
    val fromName: String,
    /** DataStore key names of the settings that differ. */
    val keys: List<String>,
)

/** What was playing on another device, more recently than anything here. */
data class ResumeOffer(
    val fromName: String,
    val title: String,
    val artist: String,
    val thumbnail: String?,
    val positionMs: Long,
)
