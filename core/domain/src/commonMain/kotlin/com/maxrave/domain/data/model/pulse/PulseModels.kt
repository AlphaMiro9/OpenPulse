package com.maxrave.domain.data.model.pulse

import kotlinx.serialization.Serializable

/**
 * A regular YouTube video as OpenPulse's video section (the FreeTube side of the app) shows it.
 * Deliberately independent of the YouTube Music models: these come from the plain YouTube site.
 */
@Serializable
data class PulseVideo(
    val id: String,
    val title: String,
    val channelName: String,
    val channelId: String? = null,
    val thumbnail: String? = null,
    val durationSeconds: Long = 0,
    val views: Long? = null,
    val uploadedText: String? = null,
    /** Upload time in epoch milliseconds, when known. Used to sort the subscription feed. */
    val uploadedAt: Long? = null,
    val isLive: Boolean = false,
    val isShort: Boolean = false,
)

/** A channel the user follows locally, without any YouTube account (FreeTube's model). */
@Serializable
data class PulseChannelRef(
    val id: String,
    val name: String,
    val thumbnail: String? = null,
)

data class PulseVideoPage(
    val items: List<PulseVideo>,
    /** Opaque token for the next page, or null when there is none. */
    val nextPage: String?,
)

data class PulseChannel(
    val ref: PulseChannelRef,
    val banner: String?,
    val subscribers: Long?,
    val description: String,
    val videos: List<PulseVideo>,
)
