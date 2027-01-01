package app.openpulse.data.di.loader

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
import android.content.Context
import android.os.Build
import computer.iroh.IrohAndroid
import app.openpulse.media3.di.loadMediaService
import app.openpulse.data.loginsync.LoginSyncSenderRepositoryImpl
import app.openpulse.data.loginsync.LoginSyncStore
import app.openpulse.domain.repository.LoginSyncSenderRepository
import org.koin.core.context.loadKoinModules
import app.openpulse.loginsync.LoginSyncClient
import org.koin.dsl.module

actual fun loadMediaService() {
    loadMediaService()
}

actual fun loadLoginSyncModule() {
    loadKoinModules(
        module {
            single { LoginSyncStore(get(), get(), get()) }
            single<LoginSyncSenderRepository> { LoginSyncSenderRepositoryImpl(get(), LoginSyncClient()) }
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
                    val context = get<Context>()
                    IrohAndroid.installAndroidContext(context)
                    DeviceLinks(
                        // Holds a private key; Android copies nothing from this folder into its backups.
                        file = File(context.noBackupFilesDir, "devices.json"),
                        // Some models carry the maker's name already.
                        name =
                            if (Build.MODEL.startsWith(Build.MANUFACTURER, ignoreCase = true)) {
                                Build.MODEL
                            } else {
                                "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
                            },
                        os = "Android ${Build.VERSION.RELEASE}",
                        host = host,
                    )
                }
            }
        },
    )
}
