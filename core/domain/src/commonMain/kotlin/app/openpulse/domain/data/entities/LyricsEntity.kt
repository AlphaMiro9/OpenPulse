package app.openpulse.domain.data.entities

import androidx.room.Entity
import androidx.room.PrimaryKey
import app.openpulse.domain.data.model.metadata.Line

@Entity(tableName = "lyrics")
data class LyricsEntity(
    @PrimaryKey(autoGenerate = false) val videoId: String,
    val error: Boolean,
    val lines: List<Line>?,
    val syncType: String?,
)