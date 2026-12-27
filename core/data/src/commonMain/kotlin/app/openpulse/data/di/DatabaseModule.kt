package app.openpulse.data.di

import DatabaseDao
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.openpulse.data.dataStore.DataStoreManagerImpl
import app.openpulse.data.dataStore.createDataStoreInstance
import app.openpulse.data.db.Converters
import app.openpulse.data.db.MusicDatabase
import app.openpulse.data.db.SyncDao
import app.openpulse.data.librarysync.SyncChangeRecorder
import app.openpulse.data.librarysync.SyncPrefs
import app.openpulse.data.librarysync.createLibrarySyncDataStore
import app.openpulse.data.db.datasource.AnalyticsDatasource
import app.openpulse.data.db.datasource.LocalDataSource
import app.openpulse.data.db.getDatabaseBuilder
import app.openpulse.domain.manager.DataStoreManager
import app.openpulse.kotlinytmusicscraper.YouTube
import app.openpulse.spotify.Spotify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import org.koin.dsl.module
import app.openpulse.aiservice.AiClient
import app.openpulse.lyrics.OpenPulseLyricsClient
import kotlin.time.ExperimentalTime
import app.openpulse.autoeq.AutoEq

@OptIn(ExperimentalTime::class)
val databaseModule =
    module {
        single(createdAtStart = true) {
            Converters()
        }
        // Database
        single(createdAtStart = true) {
            getDatabaseBuilder(
                get<Converters>()
            )
                .setDriver(BundledSQLiteDriver())
                .setQueryCoroutineContext(Dispatchers.IO)
                .build()
        }
        // DatabaseDao
        single(createdAtStart = true) {
            get<MusicDatabase>().getDatabaseDao()
        }
        // Library sync (#2663): its own small preferences file, its DAO, and the recorder every
        // write to a synced item goes through.
        single(createdAtStart = true) {
            get<MusicDatabase>().getSyncDao()
        }
        single(createdAtStart = true) {
            SyncPrefs(createLibrarySyncDataStore())
        }
        single(createdAtStart = true) {
            SyncChangeRecorder(get<SyncDao>(), get<SyncPrefs>())
        }
        // LocalDataSource
        single(createdAtStart = true) {
            LocalDataSource(get<DatabaseDao>(), get<MusicDatabase>(), get<SyncChangeRecorder>())
        }
        // AnalyticsDatasource
        single(createdAtStart = true) {
            AnalyticsDatasource(get<DatabaseDao>(), get<SyncChangeRecorder>())
        }
        // Datastore
        single(createdAtStart = true) {
            createDataStoreInstance()
        }
        // DatastoreManager
        single<DataStoreManager>(createdAtStart = true) {
            DataStoreManagerImpl(get<DataStore<Preferences>>())
        }

        // Move YouTube from Singleton to Koin DI
        single(createdAtStart = true) {
            YouTube()
        }

        single(createdAtStart = true) {
            Spotify()
        }

        single(createdAtStart = true) {
            AiClient()
        }

        single(createdAtStart = true) {
            OpenPulseLyricsClient()
        }

        // Not created at start, unlike the rest: nothing needs it until someone opens the AutoEq
        // picker, and it holds an HTTP client the vast majority of sessions never use.
        single {
            AutoEq()
        }
    }