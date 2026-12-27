import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import okio.Path.Companion.toPath

fun createDataStore(producePath: () -> String): DataStore<Preferences> {
    return PreferenceDataStoreFactory.createWithPath(
        migrations = listOf(DropTasteProfile),
        produceFile = { producePath().toPath() }
    )
}

/** The AI's reading of the listener's taste, kept until 1.0.31. Nothing shows it any more. */
private object DropTasteProfile : DataMigration<Preferences> {
    private val key = stringPreferencesKey("ai_taste_profile")

    override suspend fun shouldMigrate(currentData: Preferences) = key in currentData

    override suspend fun migrate(currentData: Preferences): Preferences =
        currentData.toMutablePreferences().apply { remove(key) }.toPreferences()

    override suspend fun cleanUp() = Unit
}
