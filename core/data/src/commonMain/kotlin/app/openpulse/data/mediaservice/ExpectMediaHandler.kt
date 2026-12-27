package app.openpulse.data.mediaservice

import app.openpulse.domain.manager.DataStoreManager
import app.openpulse.domain.mediaservice.handler.MediaPlayerHandler
import app.openpulse.domain.repository.AnalyticsRepository
import app.openpulse.domain.repository.DiscordRepository
import app.openpulse.domain.repository.LocalPlaylistRepository
import app.openpulse.domain.repository.SongRepository
import app.openpulse.domain.repository.StreamRepository
import kotlinx.coroutines.CoroutineScope

expect fun createMediaServiceHandler(
    dataStoreManager: DataStoreManager,
    songRepository: SongRepository,
    streamRepository: StreamRepository,
    localPlaylistRepository: LocalPlaylistRepository,
    analyticsRepository: AnalyticsRepository,
    discordRepository: DiscordRepository,
    coroutineScope: CoroutineScope,
): MediaPlayerHandler