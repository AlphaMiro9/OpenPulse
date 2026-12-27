package app.openpulse.kotlinytmusicscraper.extractor

import app.openpulse.domain.data.model.pulse.PulseChannelSort
import app.openpulse.domain.data.model.pulse.PulseVideo
import app.openpulse.domain.data.model.pulse.PulseVideoPage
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
import kotlin.time.Clock

/**
 * A channel's videos read straight from youtube.com's own API, for what NewPipe leaves out: the
 * order, and the search within the channel. Asks in English, because dates and counts are parsed
 * from text; the app writes them in its own language. [post] gets the API path and a JSON body.
 */
class InnerTubeVideos(
    private val country: String,
    private val post: suspend (path: String, body: String) -> String,
) {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * One page of [channelId]'s videos: in the order of [sort], or the matches for [query], which
     * YouTube puts in its own order. [nextPage] comes from the page before.
     */
    suspend fun channelVideos(
        channelId: String,
        sort: PulseChannelSort,
        query: String,
        nextPage: String?,
    ): PulseVideoPage {
        val answer =
            when {
                nextPage != null -> {
                    continuation(nextPage)
                }

                query.isNotBlank() -> {
                    request("browse") {
                        put("browseId", channelId)
                        put("params", SEARCH_TAB)
                        put("query", query.trim())
                    }
                }

                else -> {
                    val latest = browse(channelId, VIDEOS_TAB)
                    // A channel with a handful of videos has no order to choose from.
                    if (sort == PulseChannelSort.NEWEST) latest else latest.orderToken(sort)?.let { continuation(it) } ?: latest
                }
            }
        return answer.page().let { page -> page.copy(items = page.items.map { it.copy(channelId = it.channelId ?: channelId) }) }
    }

    /** The videos of an answer and the token of the page after it. */
    private fun JsonElement.page(): PulseVideoPage {
        // The header has tokens of its own, for the "about" dialog.
        val lists = (this as? JsonObject)?.filterKeys { it != "header" }?.let(::JsonObject) ?: this
        return PulseVideoPage(
            items = lists.videos(),
            nextPage = lists.all("continuationItemRenderer").firstNotNullOfOrNull { it.token() },
        )
    }

    private fun JsonElement.orderToken(sort: PulseChannelSort): String? =
        all("chipViewModel").firstOrNull { it.text("text") == sort.chip }?.token()

    private fun JsonElement.token(): String? = all("continuationCommand").firstNotNullOfOrNull { it.text("token") }

    private suspend fun continuation(token: String) = request("browse") { put("continuation", token) }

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
        private const val SEARCH_TAB = "EgZzZWFyY2jyBgQKAloA"

        /** What YouTube writes on the chip that asks for this order. */
        private val PulseChannelSort.chip: String
            get() =
                when (this) {
                    PulseChannelSort.NEWEST -> "Latest"
                    PulseChannelSort.POPULAR -> "Popular"
                    PulseChannelSort.OLDEST -> "Oldest"
                }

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
    }
}
