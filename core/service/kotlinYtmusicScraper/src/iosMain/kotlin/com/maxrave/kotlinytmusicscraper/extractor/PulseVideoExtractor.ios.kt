package com.maxrave.kotlinytmusicscraper.extractor

import com.maxrave.domain.data.model.pulse.PulseChannel
import com.maxrave.domain.data.model.pulse.PulseExplore
import com.maxrave.domain.data.model.pulse.PulseSearchFilter
import com.maxrave.domain.data.model.pulse.PulseVideo
import com.maxrave.domain.data.model.pulse.PulseVideoPage

actual class PulseVideoExtractor actual constructor() {
    actual fun search(
        query: String,
        nextPage: String?,
        filter: PulseSearchFilter,
    ): PulseVideoPage = throw UnsupportedOperationException("Video section is not available on iOS yet")

    actual fun channel(channelId: String): PulseChannel = throw UnsupportedOperationException("Video section is not available on iOS yet")

    actual fun explore(kind: PulseExplore): List<PulseVideo> = emptyList()

    actual fun channelFeed(channelId: String): List<PulseVideo> = emptyList()
}
