package app.openpulse.data.di

import app.openpulse.common.AppIdentity
import app.openpulse.common.Config.SERVICE_SCOPE
import app.openpulse.data.io.fileDir
import app.openpulse.data.repository.AccountRepositoryImpl
import app.openpulse.data.repository.AlbumRepositoryImpl
import app.openpulse.data.repository.AnalyticsRepositoryImpl
import app.openpulse.data.repository.ArtistRepositoryImpl
import app.openpulse.data.repository.AutoEqRepositoryImpl
import app.openpulse.data.lyrics.LyricsRomanizerRepositoryImpl
import app.openpulse.data.repository.CommonRepositoryImpl
import app.openpulse.data.repository.DiscordRepositoryImpl
import app.openpulse.data.repository.HomeRepositoryImpl
import app.openpulse.data.repository.ImportRepositoryImpl
import app.openpulse.data.repository.LocalPlaylistRepositoryImpl
import app.openpulse.data.repository.LyricsCanvasRepositoryImpl
import app.openpulse.data.repository.PlaylistRepositoryImpl
import app.openpulse.data.repository.PodcastRepositoryImpl
import app.openpulse.data.repository.SearchRepositoryImpl
import app.openpulse.data.repository.SongRepositoryImpl
import app.openpulse.data.repository.StreamRepositoryImpl
import app.openpulse.data.repository.PersonalHomeRepositoryImpl
import app.openpulse.data.repository.UpdateRepositoryImpl
import app.openpulse.domain.repository.AccountRepository
import app.openpulse.domain.repository.AlbumRepository
import app.openpulse.domain.repository.AnalyticsRepository
import app.openpulse.domain.repository.ArtistRepository
import app.openpulse.domain.repository.AutoEqRepository
import app.openpulse.domain.repository.LyricsRomanizerRepository
import app.openpulse.domain.repository.CommonRepository
import app.openpulse.domain.repository.DiscordRepository
import app.openpulse.domain.repository.HomeRepository
import app.openpulse.domain.repository.ImportRepository
import app.openpulse.domain.repository.LocalPlaylistRepository
import app.openpulse.domain.repository.LyricsCanvasRepository
import app.openpulse.domain.repository.PlaylistRepository
import app.openpulse.domain.repository.PodcastRepository
import app.openpulse.domain.repository.SearchRepository
import app.openpulse.domain.repository.SongRepository
import app.openpulse.domain.repository.StreamRepository
import app.openpulse.domain.repository.PersonalHomeRepository
import app.openpulse.domain.repository.UpdateRepository
import org.koin.core.qualifier.named
import org.koin.dsl.module

import app.openpulse.data.repository.VideoRepositoryImpl
import app.openpulse.domain.repository.VideoRepository

val repositoryModule =
    module {
        single<AccountRepository>(createdAtStart = true) {
            AccountRepositoryImpl(get(), get())
        }

        single<AlbumRepository>(createdAtStart = true) {
            AlbumRepositoryImpl(get(), get())
        }

        single<ArtistRepository>(createdAtStart = true) {
            ArtistRepositoryImpl(get(), get(), get())
        }

        single<CommonRepository>(createdAtStart = true) {
            CommonRepositoryImpl(get(named(SERVICE_SCOPE)), get(), get(), get(), get(), get()).apply {
                this.init("${fileDir()}/ytdlp-cookie.txt", get(), get<AppIdentity>().isDevBuild)
            }
        }

        // At start: a Full build drops the token kizzy's login left behind as soon as it launches.
        single<DiscordRepository>(createdAtStart = true) {
            DiscordRepositoryImpl(get())
        }

        // Lazy for the same reason its client is: the picker is the only thing that wants it.
        single<AutoEqRepository> {
            AutoEqRepositoryImpl(get(), get())
        }

        // Lazy: constructing it costs a few File.length() calls (plus, while the pack is missing,
        // one background read of the stored selection), but the kuromoji dictionary behind it is
        // loaded on first Japanese line, or right after a download installs it, and never at
        // startup — so this must NOT be createdAtStart, or every launch pays for a feature most
        // listeners leave off. The path is where Android keeps the downloaded ipadic pack (the
        // APK no longer bundles it); Desktop and iOS ignore it.
        single<LyricsRomanizerRepository> {
            LyricsRomanizerRepositoryImpl("${fileDir()}/kuromoji-ipadic", get())
        }

        single<HomeRepository>(createdAtStart = true) {
            HomeRepositoryImpl(get(), get())
        }

        single<ImportRepository>(createdAtStart = true) {
            ImportRepositoryImpl(get(), get())
        }

        single<LocalPlaylistRepository>(createdAtStart = true) {
            LocalPlaylistRepositoryImpl(get(), get())
        }

        single<LyricsCanvasRepository>(createdAtStart = true) {
            LyricsCanvasRepositoryImpl(get(), get(), get(), get(), get())
        }

        single<PlaylistRepository>(createdAtStart = true) {
            PlaylistRepositoryImpl(get(), get(), get())
        }

        single<PodcastRepository>(createdAtStart = true) {
            PodcastRepositoryImpl(get(), get())
        }

        single<VideoRepository> {
            VideoRepositoryImpl(get())
        }

        single<SearchRepository>(createdAtStart = true) {
            SearchRepositoryImpl(get(), get())
        }

        single<SongRepository>(createdAtStart = true) {
            SongRepositoryImpl(get(), get(), get())
        }

        single<StreamRepository>(createdAtStart = true) {
            StreamRepositoryImpl(get(), get())
        }

        single<UpdateRepository>(createdAtStart = true) {
            UpdateRepositoryImpl(get())
        }

        single<AnalyticsRepository>(createdAtStart = true) {
            AnalyticsRepositoryImpl(get())
        }

        single<PersonalHomeRepository> {
            PersonalHomeRepositoryImpl(get(), get(), get(), get())
        }
    }