package app.openpulse.di

import app.openpulse.viewModel.AlbumViewModel
import app.openpulse.utils.VersionManager
import app.openpulse.viewModel.AnalyticsViewModel
import app.openpulse.viewModel.ListenTogetherSettingsViewModel
import app.openpulse.viewModel.ListenTogetherViewModel
import app.openpulse.viewModel.ArtistViewModel
import app.openpulse.viewModel.BrowseViewModel
import app.openpulse.viewModel.BrowserLoginViewModel
import app.openpulse.viewModel.CommentsViewModel
import app.openpulse.viewModel.RadioBuilderViewModel
import app.openpulse.viewModel.SoundCloudPlayerViewModel
import app.openpulse.viewModel.FavoriteArtistsViewModel
import app.openpulse.viewModel.HomeViewModel
import app.openpulse.viewModel.LearnedTasteViewModel
import app.openpulse.viewModel.ImportViewModel
import app.openpulse.viewModel.LibraryDynamicPlaylistViewModel
import app.openpulse.viewModel.LibrarySidebarViewModel
import app.openpulse.viewModel.LibraryViewModel
import app.openpulse.viewModel.LocalPlaylistViewModel
import app.openpulse.viewModel.LibrarySyncHostViewModel
import app.openpulse.viewModel.LibrarySyncPhoneViewModel
import app.openpulse.viewModel.LogInViewModel
import app.openpulse.viewModel.LoginSyncHostViewModel
import app.openpulse.viewModel.LoginSyncSenderViewModel
import app.openpulse.viewModel.MoodViewModel
import app.openpulse.viewModel.MoreAlbumsViewModel
import app.openpulse.viewModel.NotificationViewModel
import app.openpulse.viewModel.NowPlayingBottomSheetViewModel
import app.openpulse.viewModel.PlaylistViewModel
import app.openpulse.viewModel.PodcastViewModel
import app.openpulse.viewModel.SearchViewModel
import app.openpulse.viewModel.VideosViewModel
import app.openpulse.viewModel.AutoEqViewModel
import app.openpulse.viewModel.SettingsViewModel
import app.openpulse.viewModel.SharedViewModel
import app.openpulse.viewModel.SongSelectionViewModel
import app.openpulse.viewModel.WrappedViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val viewModelModule =
    module {
        single {
            SharedViewModel(
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
            )
        }
        single {
            SearchViewModel(
                get(),
                get(),
                get(),
                get(),
            )
        }
        viewModel {
            SongSelectionViewModel(
                get(),
                get(),
            )
        }
        // Only one of these resolves on a given platform: Desktop binds the host repository, Android the
        // sender. Koin resolves dependencies when a ViewModel is created, not when it is declared.
        viewModel { VideosViewModel(get(), get(), get()) }
        viewModel { LoginSyncHostViewModel(get()) }
        viewModel { LoginSyncSenderViewModel(get(), get()) }
        viewModel { LibrarySyncHostViewModel(get()) }
        viewModel { LibrarySyncPhoneViewModel(get()) }
        viewModel { BrowserLoginViewModel(get()) }
        viewModel { CommentsViewModel(get(), get()) }
        viewModel { FavoriteArtistsViewModel(get(), get(), get(), get(), get()) }
        viewModel { LearnedTasteViewModel(get()) }
        viewModel { SoundCloudPlayerViewModel(get()) }
        viewModel {
            NowPlayingBottomSheetViewModel(
                get(),
                get(),
                get(),
                get(),
            )
        }
        viewModel {
            LibraryViewModel(
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
            )
        }
        viewModel {
            LibraryDynamicPlaylistViewModel(
                get(),
                get(),
                get(),
                get(),
                get(),
            )
        }
        viewModel {
            ImportViewModel(
                get(),
            )
        }
        viewModel {
            AlbumViewModel(
                get(),
                get(),
            )
        }
        viewModel {
            HomeViewModel(
                get(),
                get(),
                get(),
            )
        }
        viewModel {
            AutoEqViewModel(
                get(),
                get(),
            )
        }
        viewModel {
            SettingsViewModel(
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
            )
        }
        viewModel {
            ArtistViewModel(
                get(),
                get(),
                get(),
            )
        }
        viewModel {
            PlaylistViewModel(
                get(),
                get(),
                get(),
            )
        }
        viewModel {
            LogInViewModel(
                get(),
                get(),
            )
        }
        viewModel {
            PodcastViewModel(
                get(),
            )
        }
        viewModel {
            MoreAlbumsViewModel(
                get(),
            )
        }
        viewModel {
            BrowseViewModel(
                get(),
            )
        }
        viewModel {
            RadioBuilderViewModel(
                get(),
                get(),
                get(),
            )
        }
        viewModel {
            LibrarySidebarViewModel(
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
            )
        }
        viewModel {
            LocalPlaylistViewModel(
                get(),
                get(),
                get(),
            )
        }
        viewModel {
            NotificationViewModel(
                get(),
            )
        }
        viewModel {
            MoodViewModel(
                get(),
                get(),
            )
        }
        viewModel {
            AnalyticsViewModel(
                get(),
                get(),
                get(),
                get(),
                get(),
            )
        }
        viewModel {
            WrappedViewModel(
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
            )
        }
        viewModel {
            ListenTogetherSettingsViewModel(get())
        }
        viewModel {
            ListenTogetherViewModel(
                repository = get(),
                dataStore = get(),
                bridge = get(),
            )
        }

    }
