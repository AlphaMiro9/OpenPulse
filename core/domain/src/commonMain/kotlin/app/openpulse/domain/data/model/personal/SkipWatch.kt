package app.openpulse.domain.data.model.personal

/** Notices when a radio goes the wrong way: songs skipped one after the other. */
class SkipWatch {
    enum class Answer {
        NOTHING,

        /** One skip: have a sure favourite ready, in case the next song is skipped as well. */
        FAVOURITE,

        /** Skipped again: the radio takes another direction. */
        TURN,
    }

    private var inRow = 0
    private var lastAt = 0L

    fun skipped(atMillis: Long): Answer {
        // Long ago is another mood, not the same row of skips.
        if (atMillis - lastAt > FORGET_MILLIS) inRow = 0
        lastAt = atMillis
        inRow++
        return when {
            inRow == 1 -> Answer.FAVOURITE
            inRow % 2 == 0 -> Answer.TURN
            else -> Answer.NOTHING
        }
    }

    /** True when the song was enjoyed, which ends the row; half a song is neither yes nor no. */
    fun heard(share: Double): Boolean {
        if (share < ENJOYED) return false
        inRow = 0
        return true
    }

    fun reset() {
        inRow = 0
    }

    private companion object {
        const val FORGET_MILLIS = 20L * 60 * 1000
        const val ENJOYED = 0.5
    }
}
