package com.maxrave.domain.repository

import com.maxrave.domain.data.model.pulse.PulseChannel
import com.maxrave.domain.data.model.pulse.PulseChannelRef
import com.maxrave.domain.data.model.pulse.PulseVideo
import com.maxrave.domain.data.model.pulse.PulseVideoPage
import kotlinx.coroutines.flow.Flow

/**
 * The video side of OpenPulse: plain YouTube search, channels and a local, account-free
 * subscription feed, in the spirit of FreeTube.
 */
interface VideoRepository {
    suspend fun search(
        query: String,
        nextPage: String? = null,
    ): Result<PulseVideoPage>

    suspend fun channel(channelId: String): Result<PulseChannel>

    /** Latest uploads of every subscribed channel, newest first. */
    suspend fun subscriptionFeed(): Result<List<PulseVideo>>

    val subscriptions: Flow<List<PulseChannelRef>>

    suspend fun subscribe(channel: PulseChannelRef)

    suspend fun unsubscribe(channelId: String)

    /**
     * Imports subscriptions from a FreeTube `.db` export, a NewPipe JSON export or a YouTube
     * Takeout CSV/JSON. Returns how many new channels were added.
     */
    suspend fun importSubscriptions(content: String): Result<Int>

    /** Exports the subscriptions in FreeTube's profile format, so they can go back to FreeTube. */
    suspend fun exportSubscriptionsFreeTube(): String

    val watchHistory: Flow<List<PulseVideo>>

    suspend fun addToHistory(video: PulseVideo)

    suspend fun clearHistory()
}
