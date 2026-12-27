package app.openpulse.kotlinytmusicscraper.extractor

import app.openpulse.domain.data.model.pulse.PulseChannel
import app.openpulse.domain.data.model.pulse.PulseChannelSort
import app.openpulse.domain.data.model.pulse.PulseExplore
import app.openpulse.domain.data.model.pulse.PulseSearchFilter
import app.openpulse.domain.data.model.pulse.PulseVideo
import app.openpulse.domain.data.model.pulse.PulseVideoPage

actual class PulseVideoExtractor actual constructor() {
    actual fun search(
        query: String,
        nextPage: String?,
        filter: PulseSearchFilter,
    ): PulseVideoPage = throw UnsupportedOperationException("Video section is not available on iOS yet")

    actual fun channel(channelId: String): PulseChannel = throw UnsupportedOperationException("Video section is not available on iOS yet")

    actual fun explore(kind: PulseExplore): List<PulseVideo> = emptyList()

    actual suspend fun channelVideos(
        channelId: String,
        sort: PulseChannelSort,
        query: String,
        nextPage: String?,
    ): PulseVideoPage = PulseVideoPage(emptyList(), null)

    actual fun channelFeed(channelId: String): List<PulseVideo> = emptyList()
}
