package app.openpulse.data.di.loader

import app.openpulse.media3.di.loadMediaService
import app.openpulse.data.librarysync.LibrarySyncPhoneRepositoryImpl
import app.openpulse.data.librarysync.SyncApplier
import app.openpulse.data.librarysync.SyncEngine
import app.openpulse.data.librarysync.SyncedSettings
import app.openpulse.data.loginsync.LoginSyncSenderRepositoryImpl
import app.openpulse.data.loginsync.LoginSyncStore
import app.openpulse.domain.repository.LibrarySyncPhoneRepository
import app.openpulse.domain.repository.LibrarySyncRepository
import app.openpulse.domain.repository.LoginSyncSenderRepository
import org.koin.core.context.loadKoinModules
import app.openpulse.loginsync.LoginSyncClient
import app.openpulse.loginsync.PairedSyncClient
import org.koin.dsl.module

actual fun loadMediaService() {
    loadMediaService()
}

actual fun loadLoginSyncModule() {
    loadKoinModules(
        module {
            single { LoginSyncStore(get(), get(), get()) }
            single<LoginSyncSenderRepository> { LoginSyncSenderRepositoryImpl(get(), LoginSyncClient()) }
            // Library sync (#2663): this phone drives every round with the computer it is paired with.
            single { SyncedSettings(get(), get()) }
            single { SyncEngine(get(), get(), SyncApplier(get(), get()), get()) }
            single<LibrarySyncPhoneRepository> {
                LibrarySyncPhoneRepositoryImpl(get(), get(), get(), get(), get(), get(), get(), PairedSyncClient())
            }
            single<LibrarySyncRepository> { get<LibrarySyncPhoneRepository>() }
        },
    )
}
