package app.openpulse.data.db

import androidx.room.Room
import androidx.room.RoomDatabase
import app.openpulse.common.DB_NAME
import app.openpulse.data.io.APP_DATA_DIR
import app.openpulse.data.io.getHomeFolderPath
import java.io.File

actual fun getDatabaseBuilder(
    converters: Converters
): RoomDatabase.Builder<MusicDatabase> {
    return Room.databaseBuilder<MusicDatabase>(
        name = getDatabasePath()
    ).addTypeConverter(converters)
}

actual fun getDatabasePath(): String {
    val dbFile = File(getHomeFolderPath(listOf(APP_DATA_DIR, "db")), DB_NAME)
    return dbFile.absolutePath
}