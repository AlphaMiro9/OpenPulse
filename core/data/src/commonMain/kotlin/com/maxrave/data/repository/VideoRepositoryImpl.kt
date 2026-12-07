package com.maxrave.data.repository

import com.maxrave.domain.data.model.pulse.PulseChannel
import com.maxrave.domain.data.model.pulse.PulseChannelRef
import com.maxrave.domain.data.model.pulse.PulseVideo
import com.maxrave.domain.data.model.pulse.PulseVideoPage
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.repository.VideoRepository
import com.maxrave.kotlinytmusicscraper.extractor.PulseVideoExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val KEY_SUBSCRIPTIONS = "openpulse_subscriptions"
private const val KEY_HISTORY = "openpulse_video_history"
private const val HISTORY_LIMIT = 500
private const val FEED_PARALLELISM = 6

internal class VideoRepositoryImpl(
    private val dataStoreManager: DataStoreManager,
) : VideoRepository {
    private val extractor = PulseVideoExtractor()
    private val json = Json { ignoreUnknownKeys = true }
    private val writeLock = Mutex()
    private val channelsSerializer = ListSerializer(PulseChannelRef.serializer())
    private val videosSerializer = ListSerializer(PulseVideo.serializer())

    override suspend fun search(
        query: String,
        nextPage: String?,
    ): Result<PulseVideoPage> = io { extractor.search(query, nextPage) }

    override suspend fun channel(channelId: String): Result<PulseChannel> = io { extractor.channel(channelId) }

    override suspend fun subscriptionFeed(): Result<List<PulseVideo>> =
        runCatching {
            val channels = subscriptions.first()
            val gate = Semaphore(FEED_PARALLELISM)
            coroutineScope {
                channels
                    .map { ch ->
                        async(Dispatchers.IO) {
                            gate.withPermit {
                                runCatching { extractor.channelFeed(ch.id) }
                                    .getOrDefault(emptyList())
                                    .map { it.copy(channelName = it.channelName.ifBlank { ch.name }) }
                            }
                        }
                    }.awaitAll()
                    .flatten()
                    .distinctBy { it.id }
                    .sortedByDescending { it.uploadedAt ?: 0L }
            }
        }

    override val subscriptions: Flow<List<PulseChannelRef>> =
        dataStoreManager.getString(KEY_SUBSCRIPTIONS).map { decode(it, channelsSerializer) }

    override suspend fun subscribe(channel: PulseChannelRef) =
        updateSubscriptions { list -> if (list.any { it.id == channel.id }) list else list + channel }

    override suspend fun unsubscribe(channelId: String) = updateSubscriptions { list -> list.filterNot { it.id == channelId } }

    override suspend fun importSubscriptions(content: String): Result<Int> =
        runCatching {
            val imported = parseImport(content.trim())
            require(imported.isNotEmpty()) { "No channels found in this file" }
            var added = 0
            updateSubscriptions { list ->
                val known = list.map { it.id }.toMutableSet()
                val fresh = imported.filter { known.add(it.id) }
                added = fresh.size
                list + fresh
            }
            added
        }

    override suspend fun exportSubscriptionsFreeTube(): String {
        @Serializable
        data class FtChannel(
            val id: String,
            val name: String,
            val thumbnail: String?,
        )

        @Serializable
        data class FtProfile(
            val name: String,
            val bgColor: String,
            val textColor: String,
            val subscriptions: List<FtChannel>,
            @Suppress("PropertyName") val _id: String,
        )
        val profile =
            FtProfile(
                name = "All Channels",
                bgColor = "#000000",
                textColor = "#FFFFFF",
                subscriptions = subscriptions.first().map { FtChannel(it.id, it.name, it.thumbnail) },
                _id = "allChannels",
            )
        // FreeTube expects one JSON document per line and a trailing newline.
        return json.encodeToString(FtProfile.serializer(), profile) + "\n"
    }

    override val watchHistory: Flow<List<PulseVideo>> =
        dataStoreManager.getString(KEY_HISTORY).map { decode(it, videosSerializer) }

    override suspend fun addToHistory(video: PulseVideo) {
        writeLock.withLock {
            val list = watchHistory.first().filterNot { it.id == video.id }
            dataStoreManager.putString(KEY_HISTORY, json.encodeToString(videosSerializer, (listOf(video) + list).take(HISTORY_LIMIT)))
        }
    }

    override suspend fun clearHistory() {
        writeLock.withLock { dataStoreManager.putString(KEY_HISTORY, "[]") }
    }

    private suspend fun updateSubscriptions(transform: (List<PulseChannelRef>) -> List<PulseChannelRef>) {
        writeLock.withLock {
            val updated = transform(subscriptions.first())
            dataStoreManager.putString(KEY_SUBSCRIPTIONS, json.encodeToString(channelsSerializer, updated))
        }
    }

    private fun <T> decode(
        raw: String?,
        serializer: kotlinx.serialization.KSerializer<List<T>>,
    ): List<T> = raw?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }.orEmpty()

    /** Understands the same files FreeTube's own importer does. */
    private fun parseImport(content: String): List<PulseChannelRef> {
        val channelId = Regex("""UC[A-Za-z0-9_-]{22}""")
        // YouTube Takeout CSV: "Channel Id,Channel Url,Channel Title"
        if (!content.startsWith("{") && !content.startsWith("[")) {
            return content
                .lines()
                .drop(1)
                .mapNotNull { line ->
                    val cols = line.split(",")
                    val id = cols.firstOrNull()?.trim()?.takeIf { channelId.matches(it) } ?: return@mapNotNull null
                    PulseChannelRef(id = id, name = cols.drop(2).joinToString(",").trim().ifBlank { id })
                }
        }
        // FreeTube .db: one profile JSON object per line.
        val lines = content.lines().filter { it.isNotBlank() }
        if (lines.size > 1 || content.contains("\"subscriptions\"") && content.contains("\"_id\"")) {
            val fromProfiles =
                lines.flatMap { line ->
                    val obj = runCatching { json.parseToJsonElement(line).jsonObject }.getOrNull() ?: return@flatMap emptyList()
                    (obj["subscriptions"] as? JsonArray).orEmpty().mapNotNull { el ->
                        val ch = el as? JsonObject ?: return@mapNotNull null
                        val id = ch["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                        PulseChannelRef(id, ch["name"]?.jsonPrimitive?.contentOrNull ?: id, ch["thumbnail"]?.jsonPrimitive?.contentOrNull)
                    }
                }
            if (fromProfiles.isNotEmpty()) return fromProfiles.distinctBy { it.id }
        }
        val root = json.parseToJsonElement(content)
        // NewPipe: {"subscriptions":[{"url":"https://www.youtube.com/channel/UC…","name":"…"}]}
        if (root is JsonObject && root["subscriptions"] != null) {
            return root["subscriptions"]!!.jsonArray.mapNotNull { el ->
                val ch = el.jsonObject
                val url = ch["url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val id = channelId.find(url)?.value ?: return@mapNotNull null
                PulseChannelRef(id, ch["name"]?.jsonPrimitive?.contentOrNull ?: id)
            }
        }
        // YouTube Takeout JSON: [{"snippet":{"resourceId":{"channelId":"UC…"},"title":"…"}}]
        if (root is JsonArray) {
            return root.mapNotNull { el ->
                val snippet = (el as? JsonObject)?.get("snippet")?.jsonObject ?: return@mapNotNull null
                val id =
                    snippet["resourceId"]?.jsonObject?.get("channelId")?.jsonPrimitive?.contentOrNull
                        ?: return@mapNotNull null
                PulseChannelRef(id, snippet["title"]?.jsonPrimitive?.contentOrNull ?: id)
            }
        }
        return emptyList()
    }

    private suspend fun <T> io(block: () -> T): Result<T> = withContext(Dispatchers.IO) { runCatching(block) }
}
