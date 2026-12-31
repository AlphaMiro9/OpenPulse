package app.openpulse.data.di.loader

import app.openpulse.loginsync.localDeviceName
import app.openpulse.data.librarysync.DeviceSyncRepositoryImpl
import app.openpulse.data.librarysync.SyncApplier
import app.openpulse.data.librarysync.SyncEngine
import app.openpulse.data.librarysync.SyncPrefs
import app.openpulse.data.librarysync.SyncedResume
import app.openpulse.data.librarysync.SyncedSettings
import app.openpulse.data.librarysync.backupBeforeMerge
import app.openpulse.data.db.MusicDatabase
import app.openpulse.devicesync.DeviceLinks
import app.openpulse.domain.repository.DeviceSyncRepository
import java.io.File
import app.openpulse.data.io.APP_DATA_DIR
import app.openpulse.data.io.getHomeFolderPath
import app.openpulse.media_jvm.di.loadDesktopPlayerModule
import app.openpulse.data.browserlogin.BrowserLoginRepositoryImpl
import app.openpulse.data.loginsync.LoginSyncHostRepositoryImpl
import app.openpulse.data.loginsync.LoginSyncStore
import app.openpulse.domain.repository.LoginSyncHostRepository
import app.openpulse.domain.repository.BrowserLoginRepository
import org.koin.core.context.loadKoinModules
import org.koin.dsl.module

actual fun loadMediaService() {
    loadDesktopPlayerModule()
}

actual fun loadLoginSyncModule() {
    loadKoinModules(
        module {
            single { LoginSyncStore(get(), get(), get()) }
            single<LoginSyncHostRepository> { LoginSyncHostRepositoryImpl(get()) }
            // Device sync: every device is equal, over iroh.
            single { SyncedSettings(get(), get()) }
            single { SyncedResume(get(), get(), get()) }
            single {
                val prefs = get<SyncPrefs>()
                val database = get<MusicDatabase>()
                SyncEngine(get(), prefs, SyncApplier(get(), get()), get(), get()) { backupBeforeMerge(database, prefs) }
            }
            single<DeviceSyncRepository> {
                DeviceSyncRepositoryImpl(get(), get(), get(), get(), get(), get()) { host ->
                    val device = localDeviceName()
                    DeviceLinks(
                        // Holds a private key, so it stays out of the backup, which copies the settings and the database.
                        file = File(getHomeFolderPath(listOf(APP_DATA_DIR)), "devices.json"),
                        name = device.name,
                        os = device.os,
                        host = host,
                    )
                }
            }
            single<BrowserLoginRepository> { BrowserLoginRepositoryImpl() }
        },
    )
}
