package app.openpulse.domain.data.model.personal

import kotlinx.serialization.Serializable

/** On unless switched off; the settings screen writes the same key. */
const val SOUND_PER_OUTPUT_KEY = "sound_per_output_enabled"

/** The sound settings kept for one pair of headphones or one speaker. */
@Serializable
data class SoundProfile(
    val equalizer: Boolean = false,
    val bands: String = "",
    val preamp: Float = 0f,
    val headphones: String = "",
    /** Null where the system itself keeps a volume for each output, as Android does. */
    val volume: Float? = null,
    /** Counts up with each use, so the outputs unused for longest can go. */
    val used: Long = 0,
) {
    fun soundsLike(other: SoundProfile) = copy(used = 0) == other.copy(used = 0)
}

/**
 * Remembers the sound for each output. Fed with the output in use and the settings as they are, it
 * says what to do: an output known from before brings its own sound back, a new one starts with the
 * sound of the last.
 */
class SoundMemory(
    profiles: Map<String, SoundProfile>,
    /** The one in use last. What was changed since then, with nothing playing, counts for it. */
    lastOutput: String? = null,
) {
    var profiles: Map<String, SoundProfile> = profiles
        private set
    var output: String? = lastOutput
        private set
    private var clock = profiles.values.maxOfOrNull { it.used } ?: 0

    /** The sound to switch to, or null when everything stays as it is. */
    fun next(
        newOutput: String,
        current: SoundProfile,
    ): SoundProfile? {
        val switched = newOutput != output
        output = newOutput
        val known = profiles[newOutput]
        if (switched && known != null && !known.soundsLike(current)) return known
        if (switched || known?.soundsLike(current) != true) keep(newOutput, current)
        return null
    }

    private fun keep(
        id: String,
        profile: SoundProfile,
    ) {
        profiles =
            (profiles + (id to profile.copy(used = ++clock)))
                .entries
                .sortedByDescending { it.value.used }
                .take(MAX_OUTPUTS)
                .associate { it.key to it.value }
    }

    private companion object {
        const val MAX_OUTPUTS = 30
    }
}
