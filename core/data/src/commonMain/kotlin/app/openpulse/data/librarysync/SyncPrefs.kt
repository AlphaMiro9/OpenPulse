package app.openpulse.data.librarysync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.openpulse.domain.data.model.devicesync.SyncOptions
import app.openpulse.logger.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private const val TAG = "LibrarySync"

/**
 * Library sync's own small file, `library_sync.preferences_pb`, beside the settings file but NOT in
 * it: the app's backup copies the settings file whole, and a device id or log position restored onto
 * another device would confuse the two.
 */
expect fun createLibrarySyncDataStore(): DataStore<Preferences>

/** Where the database copies taken before a merge that deletes something are kept. */
expect fun syncBackupDirectory(): String

/** How far into another device's log this one has read. */
@Serializable
internal data class LogCursor(
    val logId: String,
    val seq: Long,
)

@Serializable
internal data class SyncPrefsState(
    val deviceId: String? = null,
    /**
     * Names this device's log; null while nothing is paired and nothing is recorded. A new one makes
     * the others read the log from its start.
     */
    val logId: String? = null,
    /** Per paired device. */
    val cursors: Map<String, LogCursor> = emptyMap(),
    val options: SyncOptions = SyncOptions(),
    val lastBackupAt: Long = 0,
    val settingsHash: Int? = null,
    val settingsChangedAt: Long = 0,
    val pendingSettings: SettingsWire? = null,
    val pendingSettingsFrom: String? = null,
    val dismissedSettingsAt: Long = 0,
    val resume: ResumeWire? = null,
    val resumeFrom: String? = null,
    val dismissedResumeAt: Long = 0,
    /** The copies earlier pairings made of playlists both devices had were cleaned up (once per device). */
    val playlistsDeduped: Boolean = false,
)

internal class SyncPrefs(
    private val store: DataStore<Preferences>,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val loaded = CompletableDeferred<Unit>()
    private val _state = MutableStateFlow(SyncPrefsState())
    val state: StateFlow<SyncPrefsState> = _state.asStateFlow()

    init {
        scope.launch {
            try {
                store.data.collect { prefs ->
                    _state.value = decode(prefs[KEY])
                    loaded.complete(Unit)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // Unreadable even after the corruption handler: run unpaired rather than leave every
                // synced write waiting on a load that never comes.
                Logger.e(TAG, "library_sync state unreadable", e)
                loaded.complete(Unit)
            }
        }
    }

    suspend fun current(): SyncPrefsState {
        loaded.await()
        return _state.value
    }

    suspend fun update(transform: (SyncPrefsState) -> SyncPrefsState): SyncPrefsState {
        loaded.await()
        var next = _state.value
        store.edit { prefs ->
            next = transform(decode(prefs[KEY]))
            prefs[KEY] = json.encodeToString(SyncPrefsState.serializer(), next)
        }
        _state.value = next
        return next
    }

    /** This install's id: made once, kept across unpairing, gone with the app's data. */
    suspend fun deviceId(): String =
        current().deviceId ?: update { if (it.deviceId != null) it else it.copy(deviceId = newSyncId()) }.deviceId!!

    private fun decode(raw: String?): SyncPrefsState =
        raw?.let {
            runCatching { json.decodeFromString(SyncPrefsState.serializer(), it) }
                .onFailure { e -> Logger.e(TAG, "library_sync state unreadable, starting unpaired", e) }
                .getOrNull()
        } ?: SyncPrefsState()

    private companion object {
        val KEY = stringPreferencesKey("state")
        val json = Json { ignoreUnknownKeys = true }
    }
}
