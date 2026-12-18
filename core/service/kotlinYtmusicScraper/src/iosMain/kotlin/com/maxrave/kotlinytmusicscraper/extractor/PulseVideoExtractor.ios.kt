package com.maxrave.kotlinytmusicscraper.extractor

import com.maxrave.domain.data.model.pulse.PulseChannel
import com.maxrave.domain.data.model.pulse.PulseExplore
import com.maxrave.domain.data.model.pulse.PulseSearchFilter
import com.maxrave.domain.data.model.pulse.PulseVideo
import com.maxrave.domain.data.model.pulse.PulseVideoPage
import com.maxrave.kotlinytmusicscraper.getCountry
import com.maxrave.ktorext.getEngine
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.runBlocking

/** NewPipe is a JVM library, so iOS reads the video section through [InnerTubeVideos]. */
actual class PulseVideoExtractor actual constructor() {
    private val client = HttpClient(getEngine()) { expectSuccess = true }
    private val videos =
        InnerTubeVideos(
            country = getCountry(),
            post = { path, body ->
                client
                    .post("https://www.youtube.com/youtubei/v1/$path?prettyPrint=false") {
                        contentType(ContentType.Application.Json)
                        setBody(body)
                    }.bodyAsText()
            },
            get = { url -> client.get(url).bodyAsText() },
        )

    actual fun search(
        query: String,
        nextPage: String?,
        filter: PulseSearchFilter,
    ): PulseVideoPage = runBlocking { videos.search(query, nextPage, filter) }

    actual fun channel(channelId: String): PulseChannel = runBlocking { videos.channel(channelId) }

    actual fun explore(kind: PulseExplore): List<PulseVideo> = runBlocking { videos.explore(kind) }

    actual fun channelFeed(channelId: String): List<PulseVideo> = runBlocking { videos.channelFeed(channelId) }
}
