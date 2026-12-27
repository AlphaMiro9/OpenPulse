package app.openpulse.domain.repository

import app.openpulse.domain.data.model.pulse.PulseChannel
import app.openpulse.domain.data.model.pulse.PulseChannelRef
import app.openpulse.domain.data.model.pulse.PulseChannelSort
import app.openpulse.domain.data.model.pulse.PulseExplore
import app.openpulse.domain.data.model.pulse.PulseSearchFilter
import app.openpulse.domain.data.model.pulse.PulseVideo
import app.openpulse.domain.data.model.pulse.PulseVideoPage
import kotlinx.coroutines.flow.Flow

/**
 * The video side of OpenPulse: plain YouTube search, channels and a local, account-free
 * subscription feed, in the spirit of FreeTube.
 */
interface VideoRepository {
    suspend fun search(
        query: String,
        nextPage: String? = null,
        filter: PulseSearchFilter = PulseSearchFilter(),
    ): Result<PulseVideoPage>

    /** FreeTube's trending page: the per-category lists YouTube still serves. */
    suspend fun explore(kind: PulseExplore): Result<List<PulseVideo>>

    suspend fun channel(channelId: String): Result<PulseChannel>

    /** One page of a channel's videos: in the order of [sort], or those matching [query] in YouTube's own order. */
    suspend fun channelVideos(
        channelId: String,
        sort: PulseChannelSort = PulseChannelSort.NEWEST,
        query: String = "",
        nextPage: String? = null,
    ): Result<PulseVideoPage>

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

    /** FreeTube's "Watch later": a local list, newest first. */
    val watchLater: Flow<List<PulseVideo>>

    /** Adds [video] to Watch later, or removes it when it is already there. */
    suspend fun toggleWatchLater(video: PulseVideo)

    val watchHistory: Flow<List<PulseVideo>>

    suspend fun addToHistory(video: PulseVideo)

    suspend fun clearHistory()
}
