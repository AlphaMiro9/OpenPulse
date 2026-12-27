package app.openpulse.kotlinytmusicscraper.extractor

import app.openpulse.domain.data.model.pulse.PulseChannel
import app.openpulse.domain.data.model.pulse.PulseExplore
import app.openpulse.domain.data.model.pulse.PulseSearchFilter
import app.openpulse.domain.data.model.pulse.PulseVideo
import app.openpulse.domain.data.model.pulse.PulseVideoPage

/**
 * Plain-YouTube access for OpenPulse's video section (the FreeTube side): video search, channel
 * pages and per-channel feeds. All calls block, callers run them on an IO dispatcher.
 */
expect class PulseVideoExtractor() {
    fun search(
        query: String,
        nextPage: String?,
        filter: PulseSearchFilter = PulseSearchFilter(),
    ): PulseVideoPage

    /** One of the lists YouTube still serves for FreeTube's trending page. */
    fun explore(kind: PulseExplore): List<PulseVideo>

    fun channel(channelId: String): PulseChannel

    /** The latest uploads of one channel, read from its feed (fast, no full channel page). */
    fun channelFeed(channelId: String): List<PulseVideo>
}
