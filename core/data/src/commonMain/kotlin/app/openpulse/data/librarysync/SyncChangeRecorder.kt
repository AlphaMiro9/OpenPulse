package app.openpulse.data.librarysync

import app.openpulse.data.db.SyncDao
import app.openpulse.domain.data.entities.sync.SyncChangeEntity
import app.openpulse.logger.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

private const val TAG = "LibrarySync"

/**
 * Called by every write to a synced item (LocalDataSource, AnalyticsDatasource) to note the change
 * for the paired devices. Records nothing while unpaired, and nothing while another device's changes
 * are being applied ([SyncApplying]). Each change goes into this device's log with the next number;
 * the other devices read it from there.
 *
 * A failure here is logged and swallowed: the user's own write has already happened and must not be
 * reported as failed because sync could not take note of it.
 */
internal class SyncChangeRecorder(
    private val dao: SyncDao,
    private val prefs: SyncPrefs,
) {
    private val _recorded = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Emits after something was noted, so it can reach the other devices within seconds. */
    val recorded: SharedFlow<Unit> = _recorded.asSharedFlow()

    /** Playback stopped or moved on: nothing to log, but where it stands is worth telling. */
    fun playbackMoved() {
        _recorded.tryEmit(Unit)
    }

    /** Whether a change made now would be recorded. Cheap; lets callers skip reads they only need for sync. */
    suspend fun active(): Boolean = currentCoroutineContext()[SyncApplyingKey] == null && prefs.current().logId != null

    suspend fun flag(
        kind: String,
        key: String,
        on: Boolean,
    ) = record(kind, key, SyncOp.SET, if (on) ON else OFF)

    /** The playlist's name or cover changed, or it was created; what it now is is read when sent. */
    suspend fun playlistMeta(playlistId: Long) {
        if (!active()) return
        playlistSyncId(playlistId)?.let { record(SyncKind.LOCAL_PLAYLIST, it, SyncOp.UPSERT, null) }
    }

    suspend fun playlistDeleted(syncId: String) = record(SyncKind.LOCAL_PLAYLIST, syncId, SyncOp.DELETE, null)

    suspend fun playlistTrack(
        playlistId: Long,
        videoId: String,
        inPlaylist: Boolean,
    ) {
        if (!active()) return
        val syncId = playlistSyncId(playlistId) ?: return
        record(SyncKind.LOCAL_PLAYLIST_TRACK, "$syncId|$videoId", SyncOp.SET, if (inPlaylist) ON else OFF)
        // An added song lands at the end; the order is what puts it where the user sees it.
        record(SyncKind.LOCAL_PLAYLIST_ORDER, syncId, SyncOp.SET, null)
    }

    /** Songs moved in the playlist; the order itself is read when sent, so a run of moves sends one. */
    suspend fun playlistOrder(playlistId: Long) {
        if (!active()) return
        playlistSyncId(playlistId)?.let { record(SyncKind.LOCAL_PLAYLIST_ORDER, it, SyncOp.SET, null) }
    }

    suspend fun play(syncId: String) = record(SyncKind.HISTORY, syncId, SyncOp.ADD, null)

    /**
     * The playlist was linked to YouTube (or the link changed): it goes out whole, so every song
     * carries its YouTube entry id and the other side can edit the YouTube playlist too.
     */
    suspend fun playlistWhole(playlistId: Long) {
        if (!active()) return
        val playlist = dao.localPlaylist(playlistId) ?: return
        SyncSnapshot(dao).playlistChanges(playlist, prefs.deviceId(), nowMillis()).forEach { store(it) }
    }

    /** A song's entry id in a linked YouTube playlist arrived after the song was added: send the song again with it. */
    suspend fun setVideoIdAdded(
        videoId: String,
        youtubePlaylistId: String,
    ) {
        if (!active() || youtubePlaylistId.isEmpty()) return
        val playlist = dao.localPlaylistByYoutubeIds(youtubeIds(youtubePlaylistId)) ?: return
        if (dao.pairCount(playlist.id, videoId) == 0) return
        val syncId = playlistSyncId(playlist.id) ?: return
        record(SyncKind.LOCAL_PLAYLIST_TRACK, "$syncId|$videoId", SyncOp.SET, ON)
    }

    /** The playlist's syncId, given one now if it has none (a playlist made before sync existed). */
    suspend fun playlistSyncId(playlistId: Long): String? {
        val playlist = dao.localPlaylist(playlistId) ?: return null
        return playlist.syncId ?: newSyncId().also { dao.setLocalPlaylistSyncId(playlistId, it) }
    }

    private suspend fun record(
        kind: String,
        key: String,
        op: String,
        value: String?,
    ) {
        if (!active()) return
        store(
            SyncChangeEntity(
                changeId = newSyncId(),
                entity = kind,
                entityKey = key,
                op = op,
                value = value,
                changedAt = nowMillis(),
                deviceId = prefs.deviceId(),
            ),
        )
    }

    private suspend fun store(change: SyncChangeEntity) {
        try {
            // Never older than what it replaces, even when this device's clock runs behind.
            val before = dao.latest(change.entity, change.entityKey)?.changedAt ?: 0L
            dao.recordLogged(if (change.changedAt > before) change else change.copy(changedAt = before + 1))
            _recorded.tryEmit(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Logger.e(TAG, "record ${change.entity} failed", e)
        }
    }
}
