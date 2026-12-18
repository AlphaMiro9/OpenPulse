package com.maxrave.kotlinytmusicscraper.extractor

import com.maxrave.domain.data.model.pulse.PulseChannel
import com.maxrave.domain.data.model.pulse.PulseChannelRef
import com.maxrave.domain.data.model.pulse.PulseExplore
import com.maxrave.domain.data.model.pulse.PulseSearchFilter
import com.maxrave.domain.data.model.pulse.PulseVideo
import com.maxrave.domain.data.model.pulse.PulseVideoPage
import com.mohamedrejeb.ksoup.entities.KsoupEntities
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.io.encoding.Base64
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * The video section read straight from youtube.com's own API, for platforms without NewPipe (iOS).
 * Asks in English, because dates and counts are parsed from text; the app writes them in its own
 * language. [post] gets the API path and a JSON body, [get] a full URL.
 */
class InnerTubeVideos(
    private val country: String,
    private val post: suspend (path: String, body: String) -> String,
    private val get: suspend (url: String) -> String,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun search(
        query: String,
        nextPage: String?,
        filter: PulseSearchFilter,
    ): PulseVideoPage {
        val answer =
            request("search") {
                if (nextPage == null) {
                    put("query", query)
                    put("params", filter.params())
                } else {
                    put("continuation", nextPage)
                }
            }
        return PulseVideoPage(
            items = answer.videos(),
            nextPage = answer.all("continuationCommand").firstNotNullOfOrNull { it.text("token") },
        )
    }

    suspend fun explore(kind: PulseExplore): List<PulseVideo> =
        when (kind) {
            PulseExplore.LIVE -> browse("UC4R8DWoMoI7CAwX8_LjQHig", "EgdsaXZldGFikgEDCKEK").videos()
            PulseExplore.GAMING -> browse("UCOpNcN46UbXVtpKMrmU4Abg", "Egh0cmVuZGluZw%3D%3D").videos()
            PulseExplore.PODCASTS -> browse("FEpodcasts_destination", "qgcCCAM%3D").videos()
            // YouTube serves its charts only to its own page, so these are the month's most watched.
            PulseExplore.MUSIC -> mostWatched("official music video")
            PulseExplore.MOVIES -> mostWatched("official movie trailer")
        }

    private suspend fun mostWatched(query: String): List<PulseVideo> =
        search(query, null, PulseSearchFilter(PulseSearchFilter.Sort.VIEWS, PulseSearchFilter.UploadDate.MONTH)).items

    suspend fun channel(channelId: String): PulseChannel {
        val answer = browse(channelId, VIDEOS_TAB)
        val about = answer.all("channelMetadataRenderer").firstOrNull()
        val header = answer.all("pageHeaderViewModel").firstOrNull()
        val name = about?.text("title") ?: error("YouTube does not know the channel $channelId")
        val subscribers =
            header
                ?.all("metadataParts")
                ?.flatMap { it.texts() }
                ?.firstOrNull { it.contains("subscriber") }
        return PulseChannel(
            ref = PulseChannelRef(id = channelId, name = name, thumbnail = about.field("avatar")?.largestImage()),
            banner = header?.all("imageBannerViewModel")?.firstOrNull()?.largestImage(),
            subscribers = subscribers?.let { parseCount(it) },
            description = about.text("description").orEmpty(),
            videos = answer.videos().map { it.copy(channelId = channelId, channelName = name) },
        )
    }

    /** The channel's feed, which has exact dates but no lengths. */
    suspend fun channelFeed(channelId: String): List<PulseVideo> {
        val feed = get("https://www.youtube.com/feeds/videos.xml?channel_id=$channelId")

        fun String.tag(name: String) = Regex("<$name(?:\\s[^>]*)?>([\\s\\S]*?)</$name>").find(this)?.groupValues?.get(1)
        return Regex("<entry>([\\s\\S]*?)</entry>").findAll(feed).map { it.groupValues[1] }.mapNotNull { entry ->
            val id = entry.tag("yt:videoId") ?: return@mapNotNull null
            PulseVideo(
                id = id,
                title = KsoupEntities.decodeHtml(entry.tag("title").orEmpty()),
                channelName = KsoupEntities.decodeHtml(entry.tag("name").orEmpty()),
                channelId = channelId,
                thumbnail = thumbnailOf(id),
                views = Regex("<media:statistics views=\"(\\d+)\"").find(entry)?.groupValues?.get(1)?.toLongOrNull(),
                uploadedAt = entry.tag("published")?.let { runCatching { Instant.parse(it).toEpochMilliseconds() }.getOrNull() },
                isShort = entry.contains("youtube.com/shorts/"),
            )
        }.toList()
    }

    private suspend fun browse(
        id: String,
        params: String,
    ) = request("browse") {
        put("browseId", id)
        put("params", params)
    }

    private suspend fun request(
        path: String,
        fields: JsonObjectBuilder.() -> Unit,
    ): JsonElement {
        val body =
            buildJsonObject {
                putJsonObject("context") {
                    putJsonObject("client") {
                        put("clientName", "WEB")
                        put("clientVersion", WEB_VERSION)
                        put("hl", "en")
                        put("gl", country)
                    }
                }
                fields()
            }
        return json.parseToJsonElement(post(path, body.toString()))
    }

    /** Every video in the answer, whichever of YouTube's two formats the page uses. */
    private fun JsonElement.videos(): List<PulseVideo> =
        (all("videoRenderer") + all("gridVideoRenderer")).mapNotNull { it.classicVideo() }
            .plus(all("lockupViewModel").mapNotNull { it.lockupVideo() })
            .distinctBy { it.id }

    private fun JsonElement.classicVideo(): PulseVideo? {
        val id = text("videoId") ?: return null
        val byline = field("ownerText") ?: field("longBylineText") ?: field("shortBylineText")
        val badge = all("thumbnailOverlayTimeStatusRenderer").firstOrNull()
        val style = badge?.text("style")
        val uploaded = field("publishedTimeText")?.label()
        return PulseVideo(
            id = id,
            title = field("title")?.label() ?: return null,
            channelName = byline?.label().orEmpty(),
            channelId = byline?.all("browseEndpoint")?.firstNotNullOfOrNull { it.text("browseId") },
            thumbnail = field("thumbnail")?.largestImage() ?: thumbnailOf(id),
            durationSeconds = parseLength(field("lengthText")?.label() ?: badge?.field("text")?.label()),
            views = field("viewCountText")?.label()?.let { parseCount(it) },
            uploadedText = uploaded,
            uploadedAt = uploaded?.let { parseAge(it) },
            isLive = style == "LIVE",
            isShort = style == "SHORTS",
        )
    }

    private fun JsonElement.lockupVideo(): PulseVideo? {
        if (text("contentType")?.endsWith("_VIDEO") != true) return null
        val id = text("contentId") ?: return null
        val about = field("metadata")?.field("lockupMetadataViewModel") ?: return null
        val rows = about.all("metadataParts").map { it.texts() }
        val facts = rows.flatten()
        val badges = field("contentImage")?.all("thumbnailBadgeViewModel").orEmpty()
        val uploaded = facts.firstOrNull { AGE.containsMatchIn(it) }
        val channel = about.all("browseEndpoint").firstNotNullOfOrNull { it.text("browseId") }
        return PulseVideo(
            id = id,
            title = about.field("title")?.text("content") ?: return null,
            // A channel's own page leaves its name out, so the first row is only a name with more below it.
            channelName = rows.takeIf { it.size > 1 }?.first()?.firstOrNull().orEmpty(),
            channelId = channel,
            thumbnail = field("contentImage")?.field("thumbnailViewModel")?.field("image")?.largestImage() ?: thumbnailOf(id),
            durationSeconds = badges.firstNotNullOfOrNull { b -> parseLength(b.text("text")).takeIf { it > 0 } } ?: 0,
            views = facts.firstOrNull { it.contains("view") || it.contains("watching") }?.let { parseCount(it) },
            uploadedText = uploaded,
            uploadedAt = uploaded?.let { parseAge(it) },
            isLive = badges.any { it.text("badgeStyle")?.endsWith("_LIVE") == true },
        )
    }

    private fun JsonElement.field(name: String): JsonElement? = (this as? JsonObject)?.get(name)

    private fun JsonElement.text(name: String): String? = (field(name) as? JsonPrimitive)?.contentOrNull

    /** YouTube's older text: `simpleText`, or `runs` to join. */
    private fun JsonElement.label(): String? =
        text("simpleText") ?: (field("runs") as? JsonArray)?.joinToString("") { it.text("text").orEmpty() }

    /** The texts of a `metadataParts` list. */
    private fun JsonElement.texts(): List<String> =
        (this as? JsonArray)?.mapNotNull { it.field("text")?.text("content") }.orEmpty()

    /** Every value stored under [name], at any depth. */
    private fun JsonElement.all(name: String): List<JsonElement> =
        buildList {
            fun walk(element: JsonElement) {
                when (element) {
                    is JsonObject -> element.forEach { (key, value) -> if (key == name) add(value) else walk(value) }
                    is JsonArray -> element.forEach { walk(it) }
                    else -> Unit
                }
            }
            walk(this@all)
        }

    private fun JsonElement.largestImage(): String? =
        (all("thumbnails") + all("sources"))
            .firstNotNullOfOrNull { it as? JsonArray }
            ?.maxByOrNull { it.text("width")?.toIntOrNull() ?: 0 }
            ?.text("url")
            ?.let { if (it.startsWith("//")) "https:$it" else it }

    companion object {
        private const val WEB_VERSION = "2.20261210.01.00"
        private const val VIDEOS_TAB = "EgZ2aWRlb3PyBgQKAjoA"
        private val AGE = Regex("(\\d+)\\s+(second|minute|hour|day|week|month|year)s?\\s+ago")

        private fun thumbnailOf(id: String) = "https://i.ytimg.com/vi/$id/hqdefault.jpg"

        /** "1:02:03" in seconds; anything else ("LIVE", nothing) is 0. */
        internal fun parseLength(text: String?): Long {
            val parts = text?.trim()?.split(':')?.map { it.toLongOrNull() ?: return 0 } ?: return 0
            return if (parts.size < 2) 0 else parts.fold(0L) { sum, part -> sum * 60 + part }
        }

        /** "1,234,567 views" or "1.26M subscribers". */
        internal fun parseCount(text: String): Long? {
            val match = Regex("([\\d.,]+)\\s*([KMB])?\\b").find(text) ?: return null
            val number = match.groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
            val unit =
                when (match.groupValues[2]) {
                    "K" -> 1_000
                    "M" -> 1_000_000
                    "B" -> 1_000_000_000
                    else -> 1
                }
            return (number * unit).toLong()
        }

        /** "3 days ago" as a time, as exact as YouTube says it. */
        internal fun parseAge(
            text: String,
            now: Long = Clock.System.now().toEpochMilliseconds(),
        ): Long? {
            val (count, unit) = AGE.find(text)?.destructured ?: return null
            val seconds =
                when (unit) {
                    "second" -> 1L
                    "minute" -> 60L
                    "hour" -> 3_600L
                    "day" -> 86_400L
                    "week" -> 7 * 86_400L
                    "month" -> 30 * 86_400L
                    else -> 365 * 86_400L
                }
            return now - count.toLong() * seconds * 1000
        }

        /** The search's `params`: a small protobuf, 1 = order, 2 = {1 = age, 2 = kind (video), 3 = length}. */
        internal fun PulseSearchFilter.params(): String {
            val inner =
                buildList<Int> {
                    if (uploadDate != PulseSearchFilter.UploadDate.ANY) addAll(listOf(0x08, uploadDate.ordinal))
                    addAll(listOf(0x10, 1))
                    when (duration) {
                        PulseSearchFilter.Duration.ANY -> Unit
                        PulseSearchFilter.Duration.SHORT -> addAll(listOf(0x18, 1))
                        PulseSearchFilter.Duration.LONG -> addAll(listOf(0x18, 2))
                        PulseSearchFilter.Duration.MEDIUM -> addAll(listOf(0x18, 3))
                    }
                }
            val order =
                when (sort) {
                    PulseSearchFilter.Sort.RELEVANCE -> emptyList()
                    PulseSearchFilter.Sort.DATE -> listOf(0x08, 2)
                    PulseSearchFilter.Sort.VIEWS -> listOf(0x08, 3)
                }
            val bytes = order + listOf(0x12, inner.size) + inner
            return Base64.encode(ByteArray(bytes.size) { bytes[it].toByte() })
        }
    }
}
