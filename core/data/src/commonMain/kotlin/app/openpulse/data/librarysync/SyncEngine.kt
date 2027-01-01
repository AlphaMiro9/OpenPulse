package app.openpulse.data.librarysync

import app.openpulse.data.db.SyncDao
import app.openpulse.domain.data.entities.LocalPlaylistEntity
import app.openpulse.domain.data.model.devicesync.ClocksApartException
import app.openpulse.domain.data.model.devicesync.LinkedDevice
import app.openpulse.domain.data.model.devicesync.Pipe
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlin.math.abs

/** Changes per page; the reader asks for the next one once it has written this one down. */
internal const val SYNC_BATCH = 500

/** Further apart than this, "the newer change wins" would pick the wrong one. */
private const val CLOCKS_APART_MS = 10L * 60 * 1000

/**
 * What two devices tell each other once connected. Every device is equal and keeps a log of the
 * newest change to each item, its own and those it took from others, numbered as they came in. Each
 * reads the other's log from where it left off, writes down what is newer than its own and logs that
 * too, so changes travel on to devices the first one never meets. Reading the same row twice does
 * nothing, so the order and number of rounds never matter.
 */
internal class SyncEngine(
    private val dao: SyncDao,
    private val prefs: SyncPrefs,
    private val applier: SyncApplier,
    private val settings: SyncedSettings,
    private val resume: SyncedResume,
    /** A copy of the database, made before the first merge and before one that removes something. */
    private val backup: suspend () -> Unit,
) {
    private val snapshot = SyncSnapshot(dao)

    /** Two devices may talk to this one at a time; pages are written one after the other. */
    private val writing = Mutex()

    /** Begins the log with this library as it stands, unless it is running already. */
    private suspend fun start() =
        writing.withLock {
            if (prefs.current().logId != null) return@withLock
            val deviceId = prefs.deviceId()
            dao.clearChanges()
            dao.recordLoggedAll(snapshot.build(deviceId))
            prefs.update { it.copy(logId = newSyncId()) }
        }

    /** The last pairing ended: nothing is noted any more, and the next one starts afresh. */
    suspend fun stop() =
        writing.withLock {
            prefs.update {
                it.copy(
                    logId = null,
                    cursors = emptyMap(),
                    pendingSettings = null,
                    pendingSettingsFrom = null,
                    resume = null,
                    resumeFrom = null,
                )
            }
            dao.clearChanges()
        }

    /** What this device exchanges changed: every log is read again from its start, on both sides. */
    suspend fun restart() {
        prefs.update { if (it.logId == null) it else it.copy(logId = newSyncId(), cursors = emptyMap()) }
    }

    /** Returns whether anything new came in, for devices the other one may never meet. */
    suspend fun talk(
        device: LinkedDevice,
        pipe: Pipe,
        calling: Boolean,
    ): Boolean {
        start()
        val options = prefs.current().options
        val mine =
            Opening(
                deviceId = prefs.deviceId(),
                now = nowMillis(),
                logId = prefs.current().logId ?: error("not paired"),
                library = options.library,
                history = options.history && settings.localTracking.first(),
                settings = if (options.settings) settings.snapshot() else null,
                resume = if (options.resume) resume.snapshot() else null,
            )
        pipe.say(Opening.serializer(), mine)
        val theirs = pipe.hear(Opening.serializer())
        if (abs(theirs.now - nowMillis()) > CLOCKS_APART_MS) throw ClocksApartException()

        val both = Kinds(library = mine.library && theirs.library, history = mine.history && theirs.history)
        val news =
            if (calling) {
                read(device, pipe, mine, theirs, both).also { answer(pipe, theirs, both) }
            } else {
                answer(pipe, theirs, both)
                read(device, pipe, mine, theirs, both)
            }
        if (options.settings) theirs.settings?.let { settings.receive(it, device.name) }
        if (options.resume) theirs.resume?.let { resume.receive(it, device.name) }
        return news
    }

    private class Kinds(
        val library: Boolean,
        val history: Boolean,
    ) {
        operator fun contains(change: ChangeWire) = if (change.entity == SyncKind.HISTORY) history else library
    }

    // ===== Reading the other device's log =====

    private suspend fun read(
        device: LinkedDevice,
        pipe: Pipe,
        mine: Opening,
        theirs: Opening,
        kinds: Kinds,
    ): Boolean {
        removeDuplicatePlaylists()
        var since =
            prefs
                .current()
                .cursors[device.id]
                ?.takeIf { it.logId == theirs.logId }
                ?.seq ?: 0L
        var resend = emptyList<String>()
        var news = false
        val firstRead = since == 0L
        while (true) {
            pipe.say(PageRequest.serializer(), PageRequest(since, resend))
            val page = pipe.hear(Page.serializer())
            val written = writing.withLock { write(page, first = since == 0L, firstRead, mine.deviceId, kinds) }
            news = news || written.any
            resend = written.resend
            since = page.newSeq
            // Unless what is exchanged changed meanwhile: then the next round starts over.
            prefs.update { if (it.logId == mine.logId) it.copy(cursors = it.cursors + (device.id to LogCursor(theirs.logId, since))) else it }
            if (!page.hasMore && resend.isEmpty()) break
        }
        pipe.say(PageRequest.serializer(), PageRequest(since, done = true))
        return news
    }

    private class Written(
        val any: Boolean,
        val resend: List<String>,
    )

    private suspend fun write(
        page: Page,
        first: Boolean,
        firstRead: Boolean,
        ownId: String,
        kinds: Kinds,
    ): Written {
        val changes = page.changes.filter { it in kinds && dao.getChange(it.id) == null }
        if (changes.isEmpty()) return Written(false, emptyList())
        if (first || changes.any { it.toEntity().removesSomething }) backup()
        val events = page.events.associateBy { it.syncId }
        val resend = mutableSetOf<String>()
        val sendWhole = mutableSetOf<Long>()
        var any = false
        withContext(SyncApplying) { applier.applyRefs(page.refs) }
        applier.ordered(changes).forEach { change ->
            // Looked up right before applying, so a change the user made here meanwhile is not overwritten.
            if (!change.toEntity().supersedes(dao.latest(change.entity, change.key))) return@forEach
            val playlistId = change.playlistSyncId()
            val deletedHere = playlistId != null && dao.latest(SyncKind.LOCAL_PLAYLIST, playlistId)?.op == SyncOp.DELETE
            val applied = withContext(SyncApplying) { applier.applyOne(change, events, ownId, sendWhole, firstRead) }
            if (applied && deletedHere && dao.localPlaylistBySyncId(playlistId!!) != null) resend += playlistId
            when {
                applied -> {
                    dao.recordLogged(change.toEntity())
                    any = true
                }

                // The deletion lost to a later edit: it is not logged, and the playlist is logged again
                // whole, for the device that deleted it.
                change.isPlaylistDelete() -> dao.localPlaylistBySyncId(change.key)?.let { sendWhole += it.id }
            }
        }
        sendWhole.forEach { id -> dao.localPlaylist(id)?.let { logWhole(it, ownId) } }
        return Written(any || sendWhole.isNotEmpty(), resend.toList())
    }

    private suspend fun logWhole(
        playlist: LocalPlaylistEntity,
        ownId: String,
    ) = snapshot.playlistChanges(playlist, ownId, nowMillis()).forEach { dao.recordLogged(it) }

    // ===== Handing out this device's log =====

    private suspend fun answer(
        pipe: Pipe,
        theirs: Opening,
        kinds: Kinds,
    ) {
        val ownId = prefs.deviceId()
        while (true) {
            val request = pipe.hear(PageRequest.serializer())
            if (request.done) return
            writing.withLock { request.resend.forEach { id -> dao.localPlaylistBySyncId(id)?.let { logWhole(it, ownId) } } }
            pipe.say(Page.serializer(), page(request.since, theirs.deviceId, ownId, kinds))
        }
    }

    private suspend fun page(
        since: Long,
        theirId: String,
        ownId: String,
        kinds: Kinds,
    ): Page {
        val rows = dao.since(since, SYNC_BATCH)
        val wanted =
            rows
                .map { it.toWire() }
                // A device that cleared its history must not get its own plays back from here.
                .filter { it in kinds && !(it.entity == SyncKind.HISTORY && it.device == theirId) }
        val wires = resolve(wanted)
        val events = events(wires, ownId)
        val changes = wires.filter { it.entity != SyncKind.HISTORY || it.key in events.keys }
        return Page(
            changes = changes,
            events = events.values.toList(),
            refs = refs(changes, events.values),
            newSeq = rows.lastOrNull()?.serverSeq ?: since,
            hasMore = rows.size == SYNC_BATCH,
        )
    }

    private suspend fun <T> Pipe.say(
        shape: KSerializer<T>,
        message: T,
    ) = send(syncJson.encodeToString(shape, message).encodeToByteArray())

    private suspend fun <T> Pipe.hear(shape: KSerializer<T>): T = syncJson.decodeFromString(shape, receive().decodeToString())

    // ===== Helpers =====

    private fun ChangeWire.isPlaylistDelete() = entity == SyncKind.LOCAL_PLAYLIST && op == SyncOp.DELETE

    /**
     * Once per device, the copies earlier pairings made of playlists both devices had are deleted (see
     * [SyncApplier.duplicateCopies]), after a backup. They go through the normal delete, so the other
     * devices hear of it, and each keeps the same copy by the same rule.
     */
    private suspend fun removeDuplicatePlaylists() {
        if (prefs.current().playlistsDeduped) return
        val copies = applier.duplicateCopies()
        if (copies.isNotEmpty()) {
            backup()
            applier.deleteCopies(copies)
        }
        prefs.update { it.copy(playlistsDeduped = true) }
    }

    /** The local playlist an edit belongs to; null for a deletion and for every other kind. */
    private fun ChangeWire.playlistSyncId(): String? =
        when {
            entity == SyncKind.LOCAL_PLAYLIST && op == SyncOp.UPSERT -> key
            entity == SyncKind.LOCAL_PLAYLIST_ORDER -> key
            entity == SyncKind.LOCAL_PLAYLIST_TRACK -> key.substringBefore('|')
            else -> null
        }

    /**
     * Fills in what a change only points at: a playlist's name and cover, and its order, are read as
     * they are now. A change to a playlist that is gone is left out.
     */
    private suspend fun resolve(changes: List<ChangeWire>): List<ChangeWire> {
        val kept = mutableListOf<ChangeWire>()
        val playlists = mutableMapOf<String, LocalPlaylistEntity?>()
        val metas = mutableMapOf<Long, PlaylistMeta>()

        suspend fun playlist(syncId: String) = playlists.getOrPut(syncId) { dao.localPlaylistBySyncId(syncId) }

        suspend fun meta(found: LocalPlaylistEntity) =
            metas.getOrPut(found.id) {
                PlaylistMeta(found.title, found.thumbnail, found.youtubePlaylistId, songSetKey(dao.playlistOrder(found.id)))
            }
        changes.forEach { change ->
            when (change.entity) {
                SyncKind.LOCAL_PLAYLIST_TRACK -> {
                    // Carries the playlist along, in case the playlist's own row is in a later batch, and
                    // for a playlist linked to YouTube the song's entry id there.
                    val found = playlist(change.key.substringBefore('|'))
                    val youtubeId = found?.youtubePlaylistId
                    val setVideoId =
                        if (change.value == ON && youtubeId != null) {
                            dao.setVideoIdFor(change.key.substringAfter('|'), youtubeIds(youtubeId))
                        } else {
                            null
                        }
                    kept += change.copy(meta = found?.let { meta(it) }, setVideoId = setVideoId)
                }

                SyncKind.LOCAL_PLAYLIST, SyncKind.LOCAL_PLAYLIST_ORDER -> {
                    if (change.entity == SyncKind.LOCAL_PLAYLIST && change.op != SyncOp.UPSERT) {
                        kept += change
                        return@forEach
                    }
                    val found = playlist(change.key)
                    if (found == null) {
                        return@forEach
                    }
                    val meta = meta(found)
                    kept +=
                        if (change.entity == SyncKind.LOCAL_PLAYLIST) {
                            change.copy(value = syncJson.encodeToString(PlaylistMeta.serializer(), meta))
                        } else {
                            change.copy(value = syncJson.encodeToString(ListSerializer(String.serializer()), dao.playlistOrder(found.id)), meta = meta, copies = true)
                        }
                }

                else -> {
                    kept += change
                }
            }
        }
        return kept
    }

    /** The plays [changes] refer to, by syncId. A play this device made carries [ownId] as its device. */
    private suspend fun events(
        changes: List<ChangeWire>,
        ownId: String,
    ): Map<String, EventWire> {
        val ids = changes.filter { it.entity == SyncKind.HISTORY }.map { it.key }
        if (ids.isEmpty()) return emptyMap()
        return ids
            .chunked(CHUNK)
            .flatMap { dao.eventsBySyncId(it) }
            .associate { row ->
                val syncId = row.syncId!!
                syncId to
                    EventWire(
                        syncId = syncId,
                        timestamp = row.timestamp.toStoredMillis(),
                        videoId = row.videoId,
                        albumBrowseId = row.albumBrowseId,
                        durationSecond = row.durationSecond,
                        listenedSecond = row.listenedSecond,
                        artists = dao.eventArtists(row.eventId),
                        device = row.deviceId ?: ownId,
                    )
            }
    }

    /** The rows [changes] and [events] point at, for the other side to add where it lacks them. */
    private suspend fun refs(
        changes: List<ChangeWire>,
        events: Collection<EventWire>,
    ): SyncRefs {
        val songIds = mutableSetOf<String>()
        val albumIds = mutableSetOf<String>()
        val artistIds = mutableSetOf<String>()
        val playlistIds = mutableSetOf<String>()
        val podcastIds = mutableSetOf<String>()
        changes.forEach { change ->
            when (change.entity) {
                SyncKind.SONG_LIKE -> songIds += change.key
                SyncKind.ALBUM_LIKE -> albumIds += change.key
                SyncKind.ARTIST_FOLLOW -> artistIds += change.key
                SyncKind.PLAYLIST_LIKE -> playlistIds += change.key
                SyncKind.PODCAST_FAVORITE -> podcastIds += change.key
                SyncKind.LOCAL_PLAYLIST_TRACK -> if (change.value == ON) songIds += change.key.substringAfter('|')
            }
        }
        events.forEach { event ->
            songIds += event.videoId
            event.albumBrowseId?.let { albumIds += it }
            artistIds += event.artists
        }
        return SyncRefs(
            songs = songIds.chunked(CHUNK).flatMap { dao.songs(it) }.map { it.toRef() },
            albums = albumIds.chunked(CHUNK).flatMap { dao.albums(it) }.map { it.toRef() },
            artists = artistIds.chunked(CHUNK).flatMap { dao.artists(it) }.map { it.toRef() },
            playlists = playlistIds.chunked(CHUNK).flatMap { dao.playlists(it) }.map { it.toRef() },
            podcasts = podcastIds.chunked(CHUNK).flatMap { dao.podcasts(it) }.map { it.toRef() },
        )
    }

    private companion object {
        // Well under SQLite's bound-parameter limit.
        const val CHUNK = 400
    }
}
