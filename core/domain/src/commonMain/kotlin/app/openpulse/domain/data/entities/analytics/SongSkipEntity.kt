package app.openpulse.domain.data.entities.analytics

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import app.openpulse.domain.extension.now
import kotlinx.datetime.LocalDateTime

/**
 * A song left within its first fifth. It is no play, so the history, Analytics and Wrapped never see
 * it; only the personal start page does. Stays on this device: library sync does not carry it.
 */
@Entity(
    tableName = "song_skip",
    indices = [Index(value = ["timestamp"])],
)
data class SongSkipEntity(
    @PrimaryKey(autoGenerate = true) val skipId: Long = 0,
    val videoId: String,
    val timestamp: LocalDateTime = now(),
    val durationSecond: Long,
    val listenedSecond: Long,
)
