package com.maxrave.simpmusic.utils

import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.logger.Logger
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.coroutines.cancellation.CancellationException

/** Charts somebody published on the website: a playlist with its author's name. */
@Serializable
data class PublishedCharts(
    val id: String,
    val title: String,
    val author: String,
    val count: Int,
)

/** The OpenPulse website: the pages the app opens, and the published charts (functions/ in this repository). */
object OpenPulseSite {
    private const val HOME = "https://openpulse-app.pages.dev"
    const val CHARTS_URL = "$HOME/charts/"
    const val TOOLS_URL = "$HOME/tools/"

    /** The website takes no more songs than this in one list. */
    const val MAX_SONGS = 500

    private val ID = Regex("[A-Za-z0-9_-]{1,64}")
    private val json = Json { ignoreUnknownKeys = true }

    /** The id in `openpulse://chart?id=…`, or null if it cannot be one. It becomes part of an address. */
    fun chartsId(value: String?): String? = value?.takeIf { ID.matches(it) }

    suspend fun charts(id: String): PublishedCharts? = request { get("$HOME/api/lists/$id") }?.let { json.decodeFromString(it) }

    /** The charts as a file for [com.maxrave.domain.repository.ImportRepository]. */
    suspend fun chartsFile(id: String): String? = request { get("$HOME/api/lists/$id/file") }

    /**
     * Leaves a playlist on the website for an hour and returns the page on which its owner signs in,
     * checks it and publishes it. Until then nobody else sees it.
     */
    suspend fun leaveDraft(
        title: String,
        cover: String?,
        songs: List<SongEntity>,
    ): String? {
        // An own cover is a file on this device; its path is nobody else's business.
        val draft = Draft(title, cover?.takeIf { it.startsWith("https://") }, songs.map { DraftSong(it.title, it.artistName.orEmpty().joinToString(", "), it.videoId, it.durationSeconds, it.thumbnails) })
        val answer =
            request {
                post("$HOME/api/drafts") {
                    contentType(ContentType.Application.Json)
                    setBody(json.encodeToString(draft))
                }
            } ?: return null
        return "$HOME/account/#draft=${json.decodeFromString<DraftId>(answer).id}"
    }

    private suspend fun request(send: suspend HttpClient.() -> HttpResponse): String? =
        try {
            HttpClient(CIO) {
                install(HttpTimeout) { requestTimeoutMillis = 20_000 }
                expectSuccess = false
            }.use { client ->
                val response = client.send()
                if (response.status.isSuccess()) response.bodyAsText() else null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w("OpenPulseSite", "request failed: ${e.message}")
            null
        }

    @Serializable
    private data class Draft(
        val title: String,
        val cover: String?,
        val songs: List<DraftSong>,
    )

    @Serializable
    private data class DraftSong(
        val title: String,
        val artist: String,
        val videoId: String,
        val seconds: Int,
        val picture: String?,
    )

    @Serializable
    private data class DraftId(
        val id: String,
    )
}
