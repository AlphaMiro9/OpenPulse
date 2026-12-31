package app.openpulse.data.librarysync

import app.openpulse.data.db.datasource.LocalDataSource
import app.openpulse.domain.data.entities.QueueEntity
import app.openpulse.domain.manager.DataStoreManager
import kotlinx.coroutines.flow.first

/** Songs sent around the one that was playing; a longer queue is cut at both ends. */
private const val QUEUE_BEFORE = 50
private const val QUEUE_AFTER = 200

/**
 * Where listening stopped, carried between devices. It is only ever offered, never put into a player
 * by itself: the queue on this device stays the user's own until they take the other one over.
 */
internal class SyncedResume(
    private val store: DataStoreManager,
    private val local: LocalDataSource,
    private val prefs: SyncPrefs,
) {
    /** Null when nothing was played here yet. */
    suspend fun snapshot(): ResumeWire? {
        val at = store.recentHeardAt.first()
        val videoId = store.recentMediaId.first()
        if (at == 0L || videoId.isEmpty()) return null
        val queue = local.getQueue()?.firstOrNull()?.listTrack.orEmpty()
        val index = queue.indexOfFirst { it.videoId == videoId }
        // Saved while the queue was being rebuilt: the next round has it.
        if (index < 0) return null
        return ResumeWire(
            at = at,
            videoId = videoId,
            positionMs = store.recentPosition.first().toLongOrNull() ?: 0L,
            queue = queue.subList((index - QUEUE_BEFORE).coerceAtLeast(0), (index + QUEUE_AFTER).coerceAtMost(queue.size)),
            queueName = store.playlistFromSaved.first(),
        )
    }

    suspend fun receive(
        remote: ResumeWire,
        fromName: String,
    ) {
        if (remote.queue.none { it.videoId == remote.videoId }) return
        prefs.update {
            val known = maxOf(it.resume?.at ?: 0L, it.dismissedResumeAt)
            if (remote.at > known) it.copy(resume = remote, resumeFrom = fromName) else it
        }
    }

    /** Writes the offer where this device keeps its own last song and queue. */
    suspend fun take(): Boolean {
        val offer = prefs.current().resume ?: return false
        local.recoverQueue(QueueEntity(listTrack = offer.queue))
        store.setPlaylistFromSaved(offer.queueName)
        store.saveRecentSong(offer.videoId, offer.positionMs, heard = true)
        dismiss()
        return true
    }

    suspend fun dismiss() {
        prefs.update { it.copy(dismissedResumeAt = it.resume?.at ?: it.dismissedResumeAt, resume = null, resumeFrom = null) }
    }
}
