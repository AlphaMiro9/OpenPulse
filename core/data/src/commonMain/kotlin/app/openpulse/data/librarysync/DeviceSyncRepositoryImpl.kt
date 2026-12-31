package app.openpulse.data.librarysync

import app.openpulse.domain.data.model.devicesync.DeviceConnections
import app.openpulse.domain.data.model.devicesync.DeviceSyncState
import app.openpulse.domain.data.model.devicesync.LinkHost
import app.openpulse.domain.data.model.devicesync.LinkedDevice
import app.openpulse.domain.data.model.devicesync.PendingSettings
import app.openpulse.domain.data.model.devicesync.Pipe
import app.openpulse.domain.data.model.devicesync.ResumeOffer
import app.openpulse.domain.data.model.devicesync.SyncOptions
import app.openpulse.domain.manager.DataStoreManager
import app.openpulse.domain.repository.DeviceSyncRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

internal class DeviceSyncRepositoryImpl(
    private val prefs: SyncPrefs,
    private val engine: SyncEngine,
    private val settings: SyncedSettings,
    private val resume: SyncedResume,
    recorder: SyncChangeRecorder,
    store: DataStoreManager,
    connect: (LinkHost) -> DeviceConnections,
) : DeviceSyncRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var metered = false

    private val links: DeviceConnections =
        connect(
            object : LinkHost {
                override suspend fun talk(
                    device: LinkedDevice,
                    pipe: Pipe,
                    calling: Boolean,
                ) {
                    val news = engine.talk(device, pipe, calling)
                    // On to the devices the other one may never meet.
                    if (news && links.state.value.devices.size > 1) links.touch()
                }

                override suspend fun parted(id: String) {
                    prefs.update { it.copy(cursors = it.cursors - id) }
                    if (links.state.value.devices.isEmpty()) engine.stop()
                }
            },
        )

    override val state: StateFlow<DeviceSyncState> =
        combine(links.state, prefs.state) { link, saved -> DeviceSyncState(link, saved.options) }
            .stateIn(scope, SharingStarted.Eagerly, DeviceSyncState(links.state.value))

    override val pendingSettings: StateFlow<PendingSettings?> =
        prefs.state
            .map { saved -> saved.pendingSettings?.let { PendingSettings(saved.pendingSettingsFrom.orEmpty(), it.values.keys.toList()) } }
            .stateIn(scope, SharingStarted.Eagerly, null)

    // Gone as soon as something newer is heard here.
    override val resumeOffer: StateFlow<ResumeOffer?> =
        combine(prefs.state, store.recentHeardAt) { saved, heardAt ->
            val offer = saved.resume?.takeIf { saved.options.resume && it.at > heardAt } ?: return@combine null
            val track = offer.queue.firstOrNull { it.videoId == offer.videoId } ?: return@combine null
            ResumeOffer(
                fromName = saved.resumeFrom.orEmpty(),
                title = track.title,
                artist = track.artists.orEmpty().joinToString { it.name },
                thumbnail = track.thumbnails?.lastOrNull()?.url,
                positionMs = offer.positionMs,
            )
        }.stateIn(scope, SharingStarted.Eagerly, null)

    init {
        scope.launch { recorder.recorded.collect { links.touch() } }
        scope.launch {
            // History switched back on: fetch the plays that were left out meanwhile.
            settings.localTracking.drop(1).filter { it }.collect {
                engine.restart()
                links.touch()
            }
        }
    }

    override fun invite() = links.invite()

    override fun endInvite() = links.endInvite()

    override fun isInvite(text: String) = links.isInvite(text)

    override suspend fun join(text: String) = links.join(text)

    override suspend fun part(id: String) = links.part(id)

    override suspend fun partAll() = links.state.value.devices.forEach { links.part(it.id) }

    override suspend fun syncNow(asked: Boolean) = links.syncNow(asked)

    override suspend fun setOptions(change: (SyncOptions) -> SyncOptions) {
        val before = prefs.current().options
        val after = prefs.update { it.copy(options = change(it.options)) }.options
        // Turned on again: what was left out meanwhile is read and handed out after all.
        if ((after.library && !before.library) || (after.history && !before.history)) engine.restart()
        if (after.mobileData != before.mobileData) network(metered)
        links.touch()
    }

    override fun setAnywhere(on: Boolean) = links.reach(on)

    override fun network(metered: Boolean) {
        this.metered = metered
        scope.launch { links.network(held = metered && !prefs.current().options.mobileData) }
    }

    override suspend fun applyPendingSettings() = settings.applyPending()

    override suspend fun dismissPendingSettings() = settings.dismissPending()

    override suspend fun takeResume() = resume.take()

    override suspend fun dismissResume() = resume.dismiss()
}
