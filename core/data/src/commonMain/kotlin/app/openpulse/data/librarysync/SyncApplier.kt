package app.openpulse.data.librarysync

import app.openpulse.data.db.SyncDao
import app.openpulse.data.db.datasource.LocalDataSource
import app.openpulse.domain.data.entities.LocalPlaylistEntity
import app.openpulse.domain.data.entities.PairSongLocalPlaylist
import app.openpulse.domain.data.entities.SetVideoIdEntity
import app.openpulse.domain.data.entities.analytics.PlaybackEventEntity
import app.openpulse.domain.data.entities.sync.SyncChangeEntity
import app.openpulse.domain.extension.now
import app.openpulse.logger.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

private const val TAG = "LibrarySync"

/**
 * Writes the other device's changes into this database, one at a time; [SyncEngine] decides which
 * changes win and calls [applyOne] for each, inside [SyncApplying], so the write hooks do not record
 * them back as this device's own. Everything goes through LocalDataSource or SyncDao, never a
 * repository, so nothing it does reaches YouTube.
 */
internal class SyncApplier(
    private val dao: SyncDao,
    private val local: LocalDataSource,
) {
    suspend fun applyRefs(refs: SyncRefs) {
        refs.songs.forEach { dao.insertSongIfMissing(it.toEntity()) }
        refs.albums.forEach { dao.insertAlbumIfMissing(it.toEntity()) }
        refs.artists.forEach { dao.insertArtistIfMissing(it.toEntity()) }
        refs.playlists.forEach { dao.insertPlaylistIfMissing(it.toEntity()) }
        refs.podcasts.forEach { dao.insertPodcastIfMissing(it.toEntity()) }
    }

    /** A playlist exists before songs go into it, songs are in it before they are ordered, and it is deleted last. */
    fun ordered(changes: List<ChangeWire>): List<ChangeWire> = changes.sortedWith(compareBy({ stage(it) }, { it.at }))

    private fun stage(change: ChangeWire): Int =
        when {
            change.entity == SyncKind.LOCAL_PLAYLIST_ALIAS -> 0
            change.entity == SyncKind.LOCAL_PLAYLIST && change.op == SyncOp.UPSERT -> 1
            change.entity == SyncKind.LOCAL_PLAYLIST_ORDER -> 3
            change.entity == SyncKind.LOCAL_PLAYLIST && change.op == SyncOp.DELETE -> 4
            else -> 2
        }

    /**
     * Returns whether this database now holds what the change says. False when it was skipped: a
     * song for a playlist this side deleted later, a deletion that lost to a later edit here, a play
     * already present, or a failure. Only changes that returned true are logged, so no other device
     * is ever sent a state this one does not have.
     *
     * @param ownDeviceId plays this device made itself come back marked as its own.
     * @param sendWhole collects local playlists this side must log again whole: one that was the same
     *   as the other device's, so each side gets the songs only the other has.
     * @param firstRead the other device's log is read from its start: nothing here is taken away yet.
     */
    suspend fun applyOne(
        change: ChangeWire,
        events: Map<String, EventWire>,
        ownDeviceId: String,
        sendWhole: MutableSet<Long>,
        firstRead: Boolean,
    ): Boolean =
        try {
            val on = change.value == ON
            val at = if (on) change.at.millisToWall() else null
            when (change.entity) {
                SyncKind.SONG_LIKE -> dao.setSongLiked(change.key, on, at).let { true }
                SyncKind.ARTIST_FOLLOW -> dao.setArtistFollowed(change.key, on, at).let { true }
                SyncKind.ALBUM_LIKE -> dao.setAlbumLiked(change.key, on, at).let { true }
                SyncKind.PLAYLIST_LIKE -> dao.setPlaylistLiked(change.key, on, at).let { true }
                SyncKind.PODCAST_FAVORITE -> dao.setPodcastFavorite(change.key, on, at).let { true }
                SyncKind.LOCAL_PLAYLIST -> if (change.op == SyncOp.DELETE) deletePlaylist(change) else upsertPlaylist(change, ownDeviceId, sendWhole)
                SyncKind.LOCAL_PLAYLIST_TRACK -> applyTrack(change, on, ownDeviceId, sendWhole)
                SyncKind.LOCAL_PLAYLIST_ORDER -> applyOrder(change, ownDeviceId, sendWhole, firstRead)
                SyncKind.LOCAL_PLAYLIST_ALIAS -> applyAlias(change, ownDeviceId, sendWhole)
                SyncKind.HISTORY -> events[change.key]?.let { addPlay(it, ownDeviceId) } ?: false
                else -> false.also { Logger.w(TAG, "unknown change kind ${change.entity}") }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            // A song row that never arrived, a playlist deleted meanwhile: skip it, the rest of the round is still worth having.
            Logger.e(TAG, "apply ${change.entity} failed", e)
            false
        }

    private suspend fun upsertPlaylist(
        change: ChangeWire,
        ownDeviceId: String,
        sendWhole: MutableSet<Long>,
    ): Boolean {
        val meta = change.value?.let { syncJson.decodeFromString(PlaylistMeta.serializer(), it) } ?: return false
        val existing = dao.localPlaylistBySyncId(change.key)
        if (existing == null) {
            return ensurePlaylist(change.key, meta, ownDeviceId, sendWhole) != null
        } else {
            dao.setLocalPlaylistMeta(existing.id, meta.title, meta.thumbnail)
            dao.setLocalPlaylistLink(existing.id, meta.youtubePlaylistId, linkState(meta.youtubePlaylistId))
        }
        return true
    }

    /**
     * The local playlist with [syncId], made from [meta] when this side has none. A playlist here that
     * is linked to the same YouTube playlist, or has the same name and songs, is the same playlist: no
     * copy is made, and the smaller of the two ids stands for it on every device. When that is the
     * other device's, this side takes it ([rename]); when it is this side's own, null is returned, and
     * the other device takes ours as soon as it reads it.
     */
    private suspend fun ensurePlaylist(
        syncId: String,
        meta: PlaylistMeta,
        ownDeviceId: String,
        sendWhole: MutableSet<Long>,
    ): LocalPlaylistEntity? {
        dao.localPlaylistBySyncId(syncId)?.let { return it }
        // Known under its new id by now.
        if (dao.latest(SyncKind.LOCAL_PLAYLIST_ALIAS, syncId) != null) return null
        val twin = meta.youtubePlaylistId?.let { dao.localPlaylistByYoutubeIds(youtubeIds(it)) } ?: sameCopy(meta)
        if (twin != null) {
            sendWhole += twin.id
            val own = twin.syncId
            if (own != null && own < syncId) return null
            if (own != null) rename(own, syncId, ownDeviceId)
            dao.setLocalPlaylistSyncId(twin.id, syncId)
            dao.setLocalPlaylistMeta(twin.id, meta.title, meta.thumbnail)
            return dao.localPlaylistBySyncId(syncId)
        }
        local.insertLocalPlaylist(
            LocalPlaylistEntity(
                title = meta.title,
                thumbnail = meta.thumbnail,
                tracks = emptyList(),
                youtubePlaylistId = meta.youtubePlaylistId,
                syncState = linkState(meta.youtubePlaylistId),
                syncId = syncId,
            ),
        )
        return dao.localPlaylistBySyncId(syncId)
    }

    /** Tells every other device that [old] is now [new], and drops what was logged under the old id. */
    private suspend fun rename(
        old: String,
        new: String,
        ownDeviceId: String,
    ) {
        // Logged before the old rows go: the log's numbers must never run backwards.
        dao.recordLogged(SyncChangeEntity(newSyncId(), SyncKind.LOCAL_PLAYLIST_ALIAS, old, SyncOp.SET, new, nowMillis(), ownDeviceId))
        dao.deletePlaylistChanges(old, "$old|")
    }

    private suspend fun applyAlias(
        change: ChangeWire,
        ownDeviceId: String,
        sendWhole: MutableSet<Long>,
    ): Boolean {
        val new = change.value ?: return false
        val mine = dao.localPlaylistBySyncId(change.key) ?: return true
        rename(change.key, new, ownDeviceId)
        val other = dao.localPlaylistBySyncId(new)
        if (other == null) {
            dao.setLocalPlaylistSyncId(mine.id, new)
            sendWhole += mine.id
            return true
        }
        // Both are here already: what only the old one has goes into the other.
        val missing = dao.playlistOrder(mine.id).without(dao.playlistOrder(other.id))
        missing.forEach { addSong(other.id, it) }
        local.updateLocalPlaylistTracks(dao.playlistOrder(other.id), other.id)
        local.deleteLocalPlaylist(mine.id)
        if (missing.isNotEmpty()) sendWhole += other.id
        return true
    }

    private suspend fun addSong(
        playlistId: Long,
        videoId: String,
        position: Int? = null,
    ) = local.insertPairSongLocalPlaylist(
        PairSongLocalPlaylist(
            playlistId = playlistId,
            songId = videoId,
            position = position ?: (dao.lastPosition(playlistId) + 1),
            inPlaylist = now(),
        ),
    )

    /** A playlist here with [meta]'s name and songs, first in [keptCopyOrder]. */
    private suspend fun sameCopy(
        meta: PlaylistMeta,
    ): LocalPlaylistEntity? {
        val songs = meta.songs ?: return null
        return dao
            .localPlaylistsByTitle(meta.title)
            .filter { songSetKey(dao.playlistOrder(it.id)) == songs }
            .sortedWith(keptCopyOrder)
            .firstOrNull()
    }

    /**
     * Copies of one playlist (same name, same songs) that pairings before [sameCopy] existed left on
     * this device: every one but the copy [keptCopyOrder] puts first. Empty playlists are never
     * grouped, nor are two of which one holds a song more often.
     */
    suspend fun duplicateCopies(): List<LocalPlaylistEntity> =
        dao
            .localPlaylists()
            .groupBy { it.title to dao.playlistOrder(it.id).sorted() }
            .filterKeys { it.second.isNotEmpty() }
            .values
            .flatMap { copies -> copies.sortedWith(keptCopyOrder).drop(1) }

    /** Deleted the normal way, outside [SyncApplying], so each deletion is recorded for the other device. */
    suspend fun deleteCopies(copies: List<LocalPlaylistEntity>) {
        copies.forEach { local.deleteLocalPlaylist(it.id) }
        Logger.i(TAG, "removed ${copies.size} duplicate playlists: ${copies.joinToString { "${it.id}" }}")
    }

    private fun linkState(youtubePlaylistId: String?) =
        if (youtubePlaylistId != null) LocalPlaylistEntity.YouTubeSyncState.Synced else LocalPlaylistEntity.YouTubeSyncState.NotSynced

    /**
     * The playlist a song or order change belongs to, made from the change's [ChangeWire.meta] when
     * its own row has not arrived yet — unless this side deleted it after the change was made.
     */
    private suspend fun playlistFor(
        syncId: String,
        change: ChangeWire,
        ownDeviceId: String,
        sendWhole: MutableSet<Long>,
    ): LocalPlaylistEntity? {
        dao.localPlaylistBySyncId(syncId)?.let { return it }
        val meta = change.meta ?: return null
        val last = dao.latest(SyncKind.LOCAL_PLAYLIST, syncId)
        if (last != null && last.op == SyncOp.DELETE && last.changedAt >= change.at) return null
        return ensurePlaylist(syncId, meta, ownDeviceId, sendWhole)
    }

    /**
     * False when the deletion lost to a later edit and the playlist was kept. The edits weighed are
     * the ones in this side's log.
     */
    private suspend fun deletePlaylist(change: ChangeWire): Boolean {
        val playlist = dao.localPlaylistBySyncId(change.key) ?: return true
        val prefix = "${change.key}|"
        val lastEdit = dao.latestPlaylistEdit(change.key, prefix)
        if (lastEdit != null && lastEdit > change.at) return false
        local.deleteLocalPlaylist(playlist.id)
        return true
    }

    private suspend fun applyTrack(
        change: ChangeWire,
        inPlaylist: Boolean,
        ownDeviceId: String,
        sendWhole: MutableSet<Long>,
    ): Boolean {
        val syncId = change.key.substringBefore('|')
        val videoId = change.key.substringAfter('|')
        val playlist = if (inPlaylist) playlistFor(syncId, change, ownDeviceId, sendWhole) else dao.localPlaylistBySyncId(syncId)
        // Taking a song out of a playlist this side does not have leaves it as the change says.
        if (playlist == null) return !inPlaylist
        val present = dao.pairCount(playlist.id, videoId) > 0
        if (inPlaylist && !present) {
            addSong(playlist.id, videoId)
            local.updateLocalPlaylistTracks((playlist.tracks ?: emptyList()) + videoId, playlist.id)
        }
        val youtubeId = playlist.youtubePlaylistId
        if (inPlaylist && youtubeId != null && change.setVideoId != null) {
            // So removing the song here also removes it from the YouTube playlist.
            local.insertSetVideoId(SetVideoIdEntity(videoId = videoId, setVideoId = change.setVideoId, youtubePlaylistId = youtubeId))
        }
        if (!inPlaylist && present) {
            local.deletePairSongLocalPlaylist(playlist.id, videoId)
            local.updateLocalPlaylistTracks((playlist.tracks ?: emptyList()).filterNot { it == videoId }, playlist.id)
        }
        return true
    }

    private suspend fun applyOrder(
        change: ChangeWire,
        ownDeviceId: String,
        sendWhole: MutableSet<Long>,
        firstRead: Boolean,
    ): Boolean {
        val wanted = change.value?.let { syncJson.decodeFromString(ListSerializer(String.serializer()), it) } ?: return false
        val playlist = playlistFor(change.key, change, ownDeviceId, sendWhole) ?: return false
        val rows = dao.playlistRows(playlist.id)
        val current = rows.map { it.songId }
        val next = arranged(current, wanted, change.copies, keepCopies = firstRead)
        // A copy only this side had: the other device gets it back.
        if (firstRead && change.copies && next.without(wanted).any { it in wanted }) sendWhole += playlist.id
        if (next == current && next == playlist.tracks && rows.withIndex().all { (index, row) -> row.position == index }) return true
        val left = rows.groupByTo(mutableMapOf()) { it.songId }
        next.forEachIndexed { index, videoId ->
            val row = left[videoId]?.removeFirstOrNull()
            if (row == null) addSong(playlist.id, videoId, index) else dao.setPosition(row.id, index)
        }
        left.values.flatten().forEach { dao.deletePlaylistRow(it.id) }
        local.updateLocalPlaylistTracks(next, playlist.id)
        return true
    }

    private suspend fun addPlay(
        event: EventWire,
        ownDeviceId: String,
    ): Boolean {
        if (dao.eventCount(event.syncId) > 0) return false
        dao.insertEventWithArtists(
            PlaybackEventEntity(
                timestamp = event.timestamp.storedMillisToDateTime(),
                videoId = event.videoId,
                albumBrowseId = event.albumBrowseId,
                durationSecond = event.durationSecond,
                listenedSecond = event.listenedSecond,
                syncId = event.syncId,
                deviceId = event.device.takeUnless { it == ownDeviceId },
            ),
            event.artists,
        )
        return true
    }
}

/** A YouTube playlist id in both spellings the app stores: bare and with the "VL" browse prefix. */
internal fun youtubeIds(youtubePlaylistId: String): List<String> {
    val bare = youtubePlaylistId.removePrefix("VL")
    return listOf(bare, "VL$bare")
}
