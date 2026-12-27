package app.openpulse.data.di.loader

import app.openpulse.media_jvm.di.loadDesktopPlayerModule
import app.openpulse.data.browserlogin.BrowserLoginRepositoryImpl
import app.openpulse.data.librarysync.LibrarySyncHostRepositoryImpl
import app.openpulse.data.librarysync.SyncApplier
import app.openpulse.data.librarysync.SyncEngine
import app.openpulse.data.librarysync.SyncedSettings
import app.openpulse.data.loginsync.LoginSyncHostRepositoryImpl
import app.openpulse.data.loginsync.LoginSyncStore
import app.openpulse.domain.repository.LibrarySyncHostRepository
import app.openpulse.domain.repository.LibrarySyncRepository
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
            // Library sync (#2663): this computer keeps the log and serves its paired phones.
            single { SyncedSettings(get(), get()) }
            single { SyncEngine(get(), get(), SyncApplier(get(), get()), get()) }
            single<LibrarySyncHostRepository> { LibrarySyncHostRepositoryImpl(get(), get(), get(), get(), get(), get()) }
            single<LibrarySyncRepository> { get<LibrarySyncHostRepository>() }
            single<BrowserLoginRepository> { BrowserLoginRepositoryImpl() }
        },
    )
}
