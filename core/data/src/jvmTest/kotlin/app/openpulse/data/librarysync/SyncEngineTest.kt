package app.openpulse.data.librarysync

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.openpulse.data.dataStore.DataStoreManagerImpl
import app.openpulse.data.db.Converters
import app.openpulse.data.db.MusicDatabase
import app.openpulse.data.db.datasource.AnalyticsDatasource
import app.openpulse.data.db.datasource.LocalDataSource
import app.openpulse.domain.data.entities.LocalPlaylistEntity
import app.openpulse.domain.data.entities.PairSongLocalPlaylist
import app.openpulse.domain.data.entities.QueueEntity
import app.openpulse.domain.data.entities.SongEntity
import app.openpulse.domain.data.model.browse.album.Track
import app.openpulse.domain.data.model.devicesync.LinkedDevice
import app.openpulse.domain.data.model.devicesync.Pipe
import app.openpulse.domain.extension.now
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDateTime
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Whole devices, each with its own database, talking through a pipe instead of a network. */
class SyncEngineTest {
    private class Device(
        val name: String,
    ) {
        private val folder: File = Files.createTempDirectory("sync-$name").toFile()

        private fun store(file: String) = PreferenceDataStoreFactory.create { File(folder, "$file.preferences_pb") }

        val database =
            Room
                .databaseBuilder<MusicDatabase>(File(folder, "test.db").absolutePath)
                .addTypeConverter(Converters())
                .setDriver(BundledSQLiteDriver())
                .build()
        val dao = database.getSyncDao()
        val settingsFile = store("settings")
        val settings = DataStoreManagerImpl(settingsFile)
        val prefs = SyncPrefs(store("sync"))
        val recorder = SyncChangeRecorder(dao, prefs)
        val local = LocalDataSource(database.getDatabaseDao(), database, recorder)
        val analytics = AnalyticsDatasource(database.getDatabaseDao(), recorder)
        val resume = SyncedResume(settings, local, prefs)
        val syncedSettings = SyncedSettings(settingsFile, prefs)
        var backups = 0
        val engine = SyncEngine(dao, prefs, SyncApplier(dao, local), syncedSettings, resume) { backups++ }
        val device = LinkedDevice(name, name, "Test", null)

        suspend fun tracking(on: Boolean) = settingsFile.edit { it[stringPreferencesKey("local_tracking_enabled")] = if (on) "TRUE" else "FALSE" }

        suspend fun like(
            id: String,
            on: Boolean = true,
        ) {
            dao.insertSongIfMissing(song(id))
            local.updateLiked(liked = if (on) 1 else 0, videoId = id)
        }

        suspend fun likes() = dao.likedSongs().map { it.videoId }.toSet()

        suspend fun playlist(
            title: String,
            vararg songs: String,
        ): Long {
            local.insertLocalPlaylist(LocalPlaylistEntity(title = title))
            val id = dao.localPlaylistsByTitle(title).last().id
            songs.forEach { add(id, it) }
            return id
        }

        suspend fun add(
            playlist: Long,
            id: String,
        ) {
            dao.insertSongIfMissing(song(id))
            local.insertPairSongLocalPlaylist(PairSongLocalPlaylist(playlistId = playlist, songId = id, position = dao.lastPosition(playlist) + 1, inPlaylist = now()))
        }

        suspend fun playlists() = dao.localPlaylists().map { it.title to dao.playlistOrder(it.id) }.sortedBy { it.first }

        suspend fun plays() = dao.eventsWithSyncIdSince(LocalDateTime(2000, 1, 1, 0, 0)).size
    }

    private class Wire(
        private val out: Channel<ByteArray>,
        private val into: Channel<ByteArray>,
    ) : Pipe {
        override suspend fun send(message: ByteArray) = out.send(message)

        override suspend fun receive() = withTimeout(30_000) { into.receive() }
    }

    private suspend fun meet(
        a: Device,
        b: Device,
    ) = coroutineScope {
        val there = Channel<ByteArray>(Channel.UNLIMITED)
        val back = Channel<ByteArray>(Channel.UNLIMITED)
        listOf(
            async { a.engine.talk(b.device, Wire(there, back), calling = true) },
            async { b.engine.talk(a.device, Wire(back, there), calling = false) },
        ).awaitAll()
    }

    private suspend fun later() = delay(5)

    @Test
    fun `the first meeting merges and removes nothing, then the newer change wins`() =
        runBlocking {
            val a = Device("a")
            val b = Device("b")
            a.like("one")
            b.like("two")
            meet(a, b)
            assertEquals(setOf("one", "two"), a.likes())
            assertEquals(a.likes(), b.likes())
            assertTrue(a.backups > 0 && b.backups > 0)

            a.like("one", on = false)
            later()
            b.like("one", on = false)
            later()
            b.like("one")
            later()
            a.like("two", on = false)
            meet(b, a)
            assertEquals(setOf("one"), a.likes())
            assertEquals(setOf("one"), b.likes())
            // Nothing left to say.
            assertEquals(listOf(false, false), meet(a, b))
        }

    @Test
    fun `changes travel on to a device the first one never meets`() =
        runBlocking {
            val a = Device("a")
            val b = Device("b")
            val c = Device("c")
            meet(a, b)
            meet(b, c)
            a.like("far")
            val list = a.playlist("Mix", "x", "y")
            meet(a, b)
            meet(b, c)
            assertEquals(setOf("far"), c.likes())
            assertEquals(listOf("Mix" to listOf("x", "y")), c.playlists())
            val there = c.dao.localPlaylistsByTitle("Mix").single().id
            c.add(there, "z")
            meet(c, b)
            meet(b, a)
            assertEquals(listOf("x", "y", "z"), a.dao.playlistOrder(list))
        }

    @Test
    fun `a playlist all three had before stays one playlist everywhere`() =
        runBlocking {
            val devices = listOf("a", "b", "c").map { Device(it) }
            devices.forEach { it.playlist("Party", "s1", "s2") }
            val (a, b, c) = devices
            repeat(4) {
                meet(a, b)
                meet(c, b)
                meet(a, c)
            }
            devices.forEach { assertEquals(listOf("Party" to listOf("s1", "s2")), it.playlists(), it.name) }
            assertEquals(1, devices.map { it.dao.localPlaylists().single().syncId }.toSet().size)
            c.add(c.dao.localPlaylists().single().id, "s3")
            meet(b, c)
            meet(b, a)
            devices.forEach { assertEquals(listOf("s1", "s2", "s3"), it.playlists().single().second, it.name) }
            assertEquals(listOf(false, false), meet(a, b))
        }

    @Test
    fun `a song that is in a playlist twice stays there twice on every device`() =
        runBlocking {
            val a = Device("a")
            val b = Device("b")
            val list = a.playlist("Twice", "x", "y", "x")
            meet(a, b)
            listOf(a, b).forEach { assertEquals(listOf("x", "y", "x"), it.playlists().single().second, it.name) }
            listOf(a, b).forEach { device ->
                val id = device.dao.localPlaylists().single().id
                assertEquals(listOf(0, 1, 2), device.dao.playlistRows(id).map { it.position }, device.name)
            }

            // One more copy there, then one fewer here: only that one goes.
            b.add(b.dao.localPlaylists().single().id, "y")
            meet(a, b)
            assertEquals(listOf("x", "y", "x", "y"), a.dao.playlistOrder(list))
            later()
            val first = a.dao.playlistRows(list).first()
            a.local.removePairSongFromLocalPlaylist(list, "x", first.id)
            meet(b, a)
            listOf(a, b).forEach { assertEquals(listOf("y", "x", "y"), it.playlists().single().second, it.name) }
            assertEquals(listOf(false, false), meet(a, b))
        }

    @Test
    fun `a copy only one of two devices had before pairing is not lost`() =
        runBlocking {
            val a = Device("a")
            val b = Device("b")
            a.playlist("Same", "x", "y", "x")
            later()
            b.playlist("Same", "x", "y")
            repeat(3) { meet(a, b) }
            listOf(a, b).forEach { assertEquals(listOf("x", "x", "y"), it.playlists().single().second.sorted(), it.name) }
            assertEquals(listOf(false, false), meet(a, b))
        }

    @Test
    fun `an edit after a deletion brings the whole playlist back`() =
        runBlocking {
            val a = Device("a")
            val b = Device("b")
            val id = a.playlist("Keep", "k1", "k2")
            meet(a, b)
            b.local.deleteLocalPlaylist(b.dao.localPlaylists().single().id)
            later()
            a.add(id, "k3")
            repeat(2) { meet(a, b) }
            listOf(a, b).forEach { assertEquals(listOf("k1", "k2", "k3"), it.playlists().single().second.sorted(), it.name) }

            a.local.deleteLocalPlaylist(a.dao.localPlaylists().single().id)
            meet(a, b)
            assertTrue(b.playlists().isEmpty())
        }

    @Test
    fun `history is exchanged once and only where it is wanted`() =
        runBlocking {
            val a = Device("a")
            val b = Device("b")
            // Kept unless switched off, so an untouched switch counts as on.
            b.tracking(false)
            a.dao.insertSongIfMissing(song("p"))
            // More than two pages.
            repeat(1100) { a.analytics.insertPlaybackEvent("p", listOf("artist"), null, 200, 100) }
            b.prefs.update { it.copy(options = it.options.copy(history = false)) }
            meet(a, b)
            assertEquals(0, b.plays())
            b.tracking(true)
            b.engine.restart()
            meet(b, a)
            assertEquals(0, b.plays())
            b.prefs.update { it.copy(options = it.options.copy(history = true)) }
            b.engine.restart()
            meet(b, a)
            assertEquals(1100, b.plays())
            meet(a, b)
            assertEquals(1100, a.plays())
            assertEquals(1100, b.plays())
        }

    @Test
    fun `a fresh install is offered the settings and never offers its own`() =
        runBlocking {
            val used = Device("a")
            val fresh = Device("b")
            used.settingsFile.edit { it[booleanPreferencesKey("explicit_content_enabled")] = false }
            used.syncedSettings.snapshot()
            later()
            meet(fresh, used)
            assertNotNull(fresh.prefs.current().pendingSettings)
            assertNull(used.prefs.current().pendingSettings)
        }

    @Test
    fun `settings are asked about and listening goes on elsewhere`() =
        runBlocking {
            val a = Device("a")
            val b = Device("b")
            val key = booleanPreferencesKey("explicit_content_enabled")
            b.settingsFile.edit { it[key] = false }
            a.syncedSettings.snapshot()
            b.syncedSettings.snapshot()
            later()
            a.settingsFile.edit { it[key] = true }
            a.local.recoverQueue(QueueEntity(listTrack = listOf(track("q1"), track("q2"))))
            a.settings.saveRecentSong("q2", 42_000, heard = true)
            meet(a, b)
            assertEquals(false, b.settingsFile.data.first()[key])
            assertNotNull(b.prefs.current().pendingSettings)
            b.syncedSettings.applyPending()
            assertEquals(true, b.settingsFile.data.first()[key])

            assertEquals("q2", b.prefs.current().resume?.videoId)
            assertTrue(b.resume.take())
            assertEquals("q2" to "42000", b.settings.recentMediaId.first() to b.settings.recentPosition.first())
            assertEquals(listOf("q1", "q2"), b.local.getQueue()!!.first().listTrack.map { it.videoId })
            assertNull(b.prefs.current().resume)
            assertFalse(b.resume.take())
        }
}

private fun song(id: String) = SongRef(videoId = id, duration = "3:00", durationSeconds = 180, isAvailable = true, isExplicit = false, likeStatus = "", title = id, videoType = "").toEntity()

private fun track(id: String) =
    Track(null, null, null, 180, isAvailable = true, isExplicit = false, likeStatus = null, thumbnails = null, title = id, videoId = id, videoType = null, category = null, feedbackTokens = null, resultType = null)
