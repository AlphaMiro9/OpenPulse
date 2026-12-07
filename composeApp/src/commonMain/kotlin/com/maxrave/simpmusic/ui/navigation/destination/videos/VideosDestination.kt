package com.maxrave.simpmusic.ui.navigation.destination.videos

import kotlinx.serialization.Serializable

/** The video home: subscription feed, YouTube search, channels and history. */
@Serializable
data object VideosDestination

@Serializable
data class VideoChannelDestination(
    val channelId: String,
)
