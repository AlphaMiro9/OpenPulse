package com.maxrave.data.di

import com.maxrave.common.Config
import com.maxrave.data.mediaservice.PersonalListening
import com.maxrave.data.mediaservice.PersonalSound
import com.maxrave.data.mediaservice.createMediaServiceHandler
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.repository.ListenTogetherRepository
import com.maxrave.domain.mediaservice.handler.PlayerEvent
import com.maxrave.domain.mediaservice.player.MediaPlayerInterface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.core.qualifier.named
import org.koin.dsl.module

val mediaHandlerModule =
    module {
        single {
            val koin = getKoin()
            PersonalListening(
                personal = get(),
                inRoom = { koin.get<ListenTogetherRepository>().room.value.inRoom },
            )
        }

        single(createdAtStart = true) {
            val scope = get<CoroutineScope>(named(Config.SERVICE_SCOPE))
            val koin = getKoin()
            PersonalSound(
                dataStoreManager = get(),
                player = { koin.get<MediaPlayerInterface>() },
                setVolume = { koin.get<MediaPlayerHandler>().onPlayerEvent(PlayerEvent.UpdateVolume(it)) },
            ).also { sound -> scope.launch { sound.follow(scope) } }
        }

        single<MediaPlayerHandler>(createdAtStart = true) {
            createMediaServiceHandler(
                dataStoreManager = get(),
                songRepository = get(),
                streamRepository = get(),
                localPlaylistRepository = get(),
                analyticsRepository = get(),
                discordRepository = get(),
                coroutineScope = get<CoroutineScope>(named(Config.SERVICE_SCOPE)),
            )
        }
    }