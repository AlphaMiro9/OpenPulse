package app.openpulse.data.mediaservice

import app.openpulse.domain.data.entities.SongEntity
import app.openpulse.domain.data.model.browse.album.Track
import app.openpulse.domain.data.model.personal.SkipWatch
import app.openpulse.domain.mediaservice.handler.MediaPlayerHandler
import app.openpulse.domain.mediaservice.handler.QueueData
import app.openpulse.domain.mediaservice.handler.ToastType
import app.openpulse.domain.repository.PersonalHomeRepository
import app.openpulse.logger.Logger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.TimeSource

private const val TAG = "PersonalListening"

/**
 * Makes the queue listen to the listener. Only a radio, whose songs the app chose itself, is ever
 * changed: a playlist or an album plays as it is, and a song put in the queue by hand keeps its place.
 */
internal class PersonalListening(
    private val personal: PersonalHomeRepository,
    /** In a room the queue belongs to everybody in it. */
    private val inRoom: () -> Boolean,
) {
    private val watch = SkipWatch()
    private val lock = Mutex()
    private val started = TimeSource.Monotonic.markNow()

    // What the radio brought, as opposed to what the listener added.
    private val fromRadio = LinkedHashSet<String>()
    private val skippedArtists = LinkedHashSet<String>()
    private var enjoyed: String? = null
    private var radio: String? = null

    /** What a radio is about to add, without what the listener keeps skipping and what is queued already. */
    suspend fun polish(
        queue: QueueData.Data,
        tracks: List<Track>,
    ): List<Track> {
        if (!queue.isRadio()) return tracks
        val fitting =
            if (personal.listeningEnabled.first() && !inRoom()) {
                personal.polishRadio(tracks, queue.listTracks, queue.listTracks.lastOrNull())
            } else {
                tracks
            }
        lock.withLock {
            fitting.forEach { fromRadio += it.videoId }
            while (fromRadio.size > 1000) fromRadio.remove(fromRadio.first())
        }
        return fitting
    }

    suspend fun heard(
        song: SongEntity,
        share: Double,
    ) {
        lock.withLock {
            if (watch.heard(share)) {
                enjoyed = song.videoId
                skippedArtists.clear()
            }
        }
        personal.refreshShuffle()
    }

    suspend fun skipped(
        handler: MediaPlayerHandler,
        song: SongEntity,
    ) {
        lock.withLock { answer(handler, song) }
        personal.refreshShuffle()
    }

    private suspend fun answer(
        handler: MediaPlayerHandler,
        song: SongEntity,
    ) {
        val queue = handler.queueData.value?.data ?: return
        if (!queue.isRadio() || inRoom() || !personal.listeningEnabled.first()) return
        if (queue.playlistId != radio) {
            // Another radio, another start.
            radio = queue.playlistId
            watch.reset()
            skippedArtists.clear()
            enjoyed = null
        }
        song.artistId.orEmpty().firstOrNull()?.let { skippedArtists += it }
        when (watch.skipped(started.elapsedNow().inWholeMilliseconds)) {
            SkipWatch.Answer.NOTHING -> Unit

            SkipWatch.Answer.FAVOURITE ->
                personal.favourite(skippedArtists, queue.listTracks)?.let { playNext(handler, listOf(it)) }

            SkipWatch.Answer.TURN -> {
                val turn = personal.otherDirection(skippedArtists, queue.listTracks, enjoyed) ?: return
                if (!playNext(handler, turn.tracks)) return
                radio = turn.radioId
                handler.continueRadio(turn.radioId, turn.continuation)
                dropSkippedArtists(handler, after = turn.tracks.size)
                Logger.d(TAG, "The radio takes another direction: ${turn.tracks.size} songs")
                handler.showToast(ToastType.OtherDirection)
            }
        }
    }

    /** False when the queue changed meanwhile, or the listener chose what comes next. */
    private suspend fun playNext(
        handler: MediaPlayerHandler,
        tracks: List<Track>,
    ): Boolean {
        val queue = handler.queueData.value?.data ?: return false
        if (queue.playlistId != radio) return false
        val next = queue.listTracks.getOrNull(handler.currentOrderIndex() + 1)
        if (next != null && next.videoId !in fromRadio) return false
        // Each goes right behind the song playing now, so the last one is put there first.
        tracks.asReversed().forEach { track ->
            fromRadio += track.videoId
            handler.playNext(track)
        }
        return true
    }

    private fun dropSkippedArtists(
        handler: MediaPlayerHandler,
        after: Int,
    ) {
        val tracks = handler.queueData.value?.data?.listTracks ?: return
        val from = handler.currentOrderIndex() + 1 + after
        for (index in tracks.lastIndex downTo from) {
            val track = tracks[index]
            val skipped = track.artists?.firstOrNull()?.id in skippedArtists
            if (skipped && track.videoId in fromRadio) handler.removeMediaItem(index)
        }
    }

    // RDCLAK is a playlist put together by YouTube Music: the listener picked it as it is.
    private fun QueueData.Data.isRadio() = playlistId?.let { it.startsWith("RD") && !it.startsWith("RDCLAK") } == true
}
