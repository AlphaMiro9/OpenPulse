package app.openpulse.data.mediaservice

import app.openpulse.domain.repository.AnalyticsRepository
import app.openpulse.domain.repository.DiscordRepository

actual fun createMediaServiceHandler(
    dataStoreManager: app.openpulse.domain.manager.DataStoreManager,
    songRepository: app.openpulse.domain.repository.SongRepository,
    streamRepository: app.openpulse.domain.repository.StreamRepository,
    localPlaylistRepository: app.openpulse.domain.repository.LocalPlaylistRepository,
    analyticsRepository: AnalyticsRepository,
    discordRepository: DiscordRepository,
    coroutineScope: kotlinx.coroutines.CoroutineScope,
): app.openpulse.domain.mediaservice.handler.MediaPlayerHandler =
    MediaServiceHandlerImpl(
        dataStoreManager,
        songRepository,
        streamRepository,
        localPlaylistRepository,
        analyticsRepository,
        discordRepository,
        coroutineScope,
    )