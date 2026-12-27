package app.openpulse.data.mediaservice

import app.openpulse.domain.data.model.personal.SOUND_PER_OUTPUT_KEY
import app.openpulse.domain.data.model.personal.SoundMemory
import app.openpulse.domain.data.model.personal.SoundProfile
import app.openpulse.domain.manager.DataStoreManager
import app.openpulse.domain.mediaservice.player.MediaPlayerInterface
import app.openpulse.logger.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.seconds

private const val TAG = "PersonalSound"
private const val PROFILES_KEY = "sound_per_output"

/** Keeps the equalizer and the volume for each pair of headphones and brings them back with it. */
internal class PersonalSound(
    private val dataStoreManager: DataStoreManager,
    private val player: () -> MediaPlayerInterface,
    private val setVolume: suspend (Float) -> Unit,
) {
    @Serializable
    private class Stored(
        val last: String? = null,
        val profiles: Map<String, SoundProfile> = emptyMap(),
    )

    private val json = Json { ignoreUnknownKeys = true }
    private var saving: Job? = null

    private val sound: Flow<SoundProfile> =
        combine(
            dataStoreManager.equalizerEnabled,
            dataStoreManager.equalizerBands,
            dataStoreManager.equalizerPreamp,
            dataStoreManager.equalizerAutoEqProfile,
            dataStoreManager.playerVolume,
        ) { enabled, bands, preamp, headphones, volume ->
            SoundProfile(enabled == DataStoreManager.TRUE, bands, preamp, headphones, volume.takeUnless { player().systemKeepsVolume })
        }

    suspend fun follow(scope: CoroutineScope) {
        val output = player().audioOutputs.map { list -> list.firstOrNull { it.isActive }?.soundId?.takeIf { it.isNotEmpty() } }.distinctUntilChanged()
        dataStoreManager.getString(SOUND_PER_OUTPUT_KEY).map { it != DataStoreManager.FALSE }.distinctUntilChanged().collectLatest { enabled ->
            if (!enabled) return@collectLatest
            val stored =
                dataStoreManager.getString(PROFILES_KEY).first()?.let { runCatching { json.decodeFromString<Stored>(it) }.getOrNull() } ?: Stored()
            val memory = SoundMemory(stored.profiles, stored.last)
            combine(output, sound) { now, sound -> now to sound }.collect { (now, sound) ->
                // Until something plays the output is not known.
                val current = now ?: memory.output ?: return@collect
                val before = memory.output to memory.profiles
                val wanted = memory.next(current, sound)
                if (before != memory.output to memory.profiles) {
                    saving?.cancel()
                    saving =
                        scope.launch {
                            delay(1.seconds)
                            dataStoreManager.putString(PROFILES_KEY, json.encodeToString(Stored(current, memory.profiles)))
                        }
                }
                if (wanted != null) {
                    Logger.i(TAG, "another output, its own sound comes back")
                    apply(wanted)
                }
            }
        }
    }

    private suspend fun apply(sound: SoundProfile) {
        dataStoreManager.setEqualizerBands(sound.bands.split(',').mapNotNull { it.trim().toFloatOrNull() })
        dataStoreManager.setEqualizerPreamp(sound.preamp)
        sound.headphones.split('\n').takeIf { it.size == 2 }?.let { (label, bands) ->
            dataStoreManager.setEqualizerAutoEqProfile(label, bands.split(',').mapNotNull { it.trim().toFloatOrNull() })
        }
        dataStoreManager.setEqualizerEnabled(sound.equalizer)
        sound.volume?.let {
            setVolume(it)
            dataStoreManager.setPlayerVolume(it)
        }
    }
}
