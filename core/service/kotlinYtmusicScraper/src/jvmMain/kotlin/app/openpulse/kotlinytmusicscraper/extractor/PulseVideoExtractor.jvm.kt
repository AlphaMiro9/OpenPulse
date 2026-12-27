package app.openpulse.kotlinytmusicscraper.extractor

import app.openpulse.domain.data.model.pulse.PulseChannel
import app.openpulse.domain.data.model.pulse.PulseChannelRef
import app.openpulse.domain.data.model.pulse.PulseChannelSort
import app.openpulse.domain.data.model.pulse.PulseExplore
import app.openpulse.domain.data.model.pulse.PulseSearchFilter
import app.openpulse.domain.data.model.pulse.PulseVideo
import app.openpulse.domain.data.model.pulse.PulseVideoPage
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.search.filter.YoutubeFilters
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

actual class PulseVideoExtractor actual constructor() {
    private val youtube get() = ServiceList.YouTube

    actual fun search(
        query: String,
        nextPage: String?,
        filter: PulseSearchFilter,
    ): PulseVideoPage {
        ensureInit()
        val handler =
            youtube.searchQHFactory.let { f ->
                f.fromQuery(query, listOf(f.getFilterItem(YoutubeFilters.ID_CF_MAIN_VIDEOS)), filter.sortFilterIds().map { f.getFilterItem(it) })
            }
        val page = nextPage?.let { pages[it] }
        val (items, next) =
            if (page == null) {
                val info = SearchInfo.getInfo(youtube, handler)
                info.relatedItems to info.nextPage
            } else {
                val more = SearchInfo.getMoreItems(youtube, handler, page)
                more.items to more.nextPage
            }
        return PulseVideoPage(
            items = items.toPulseVideos(),
            nextPage = next?.let { remember(it) },
        )
    }

    actual fun explore(kind: PulseExplore): List<PulseVideo> {
        ensureInit()
        val kiosk = youtube.kioskList.getExtractorById(kind.kioskId, null)
        kiosk.fetchPage()
        return kiosk.initialPage.items.toPulseVideos()
    }

    actual fun channel(channelId: String): PulseChannel {
        ensureInit()
        val info = ChannelInfo.getInfo(youtube, channelUrl(channelId))
        val avatar = info.avatars.best()
        val videosTab = info.tabs.firstOrNull { it.contentFilters.contains(ChannelTabs.VIDEOS) }
        val videos =
            videosTab
                ?.let { ChannelTabInfo.getInfo(youtube, it).relatedItems }
                .orEmpty()
                .toPulseVideos()
                .map {
                    it.copy(
                        channelId = it.channelId ?: channelId,
                        channelName = it.channelName.ifBlank { info.name },
                        channelThumbnail = it.channelThumbnail ?: avatar,
                    )
                }
        return PulseChannel(
            ref = PulseChannelRef(id = channelId, name = info.name, thumbnail = avatar),
            banner = info.banners.best(),
            subscribers = info.subscriberCount.takeIf { it >= 0 },
            description = info.description.orEmpty(),
            videos = videos,
        )
    }

    actual suspend fun channelVideos(
        channelId: String,
        sort: PulseChannelSort,
        query: String,
        nextPage: String?,
    ): PulseVideoPage {
        ensureInit()
        return innerTube.channelVideos(channelId, sort, query, nextPage)
    }

    actual fun channelFeed(channelId: String): List<PulseVideo> {
        ensureInit()
        val feed = youtube.getFeedExtractor(channelUrl(channelId)) ?: return emptyList()
        feed.fetchPage()
        return feed.initialPage.items
            .toPulseVideos()
            .map { it.copy(channelId = it.channelId ?: channelId) }
    }

    private fun List<InfoItem>.toPulseVideos(): List<PulseVideo> =
        filterIsInstance<StreamInfoItem>().mapNotNull { item ->
            val id = videoId(item.url) ?: return@mapNotNull null
            PulseVideo(
                id = id,
                title = item.name,
                channelName = item.uploaderName.orEmpty(),
                channelId = item.uploaderUrl?.let { channelIdFromUrl(it) },
                channelThumbnail = item.uploaderAvatars.best()?.let { avatarUrl(it) },
                thumbnail = item.thumbnails.best()?.let { fullThumbnailUrl(it) } ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg",
                durationSeconds = item.duration.coerceAtLeast(0),
                views = item.viewCount.takeIf { it >= 0 },
                uploadedText = item.textualUploadDate,
                uploadedAt = runCatching { item.uploadDate?.offsetDateTime()?.toInstant()?.toEpochMilli() }.getOrNull(),
                isLive = item.streamType == StreamType.LIVE_STREAM,
                isShort = item.isShortFormContent,
            )
        }

    private fun List<Image>.best(): String? = maxByOrNull { it.height }?.url

    /** YouTube's sort filters for [PulseSearchFilter]; the defaults add nothing. */
    private fun PulseSearchFilter.sortFilterIds(): List<Int> =
        listOfNotNull(
            when (sort) {
                PulseSearchFilter.Sort.RELEVANCE -> null
                PulseSearchFilter.Sort.DATE -> YoutubeFilters.ID_SF_SORT_BY_DATE
                PulseSearchFilter.Sort.VIEWS -> YoutubeFilters.ID_SF_SORT_BY_VIEWS
            },
            when (uploadDate) {
                PulseSearchFilter.UploadDate.ANY -> null
                PulseSearchFilter.UploadDate.HOUR -> YoutubeFilters.ID_SF_UPLOAD_DATE_HOUR
                PulseSearchFilter.UploadDate.DAY -> YoutubeFilters.ID_SF_UPLOAD_DATE_DAY
                PulseSearchFilter.UploadDate.WEEK -> YoutubeFilters.ID_SF_UPLOAD_DATE_WEEK
                PulseSearchFilter.UploadDate.MONTH -> YoutubeFilters.ID_SF_UPLOAD_DATE_MONTH
                PulseSearchFilter.UploadDate.YEAR -> YoutubeFilters.ID_SF_UPLOAD_DATE_YEAR
            },
            when (duration) {
                PulseSearchFilter.Duration.ANY -> null
                PulseSearchFilter.Duration.SHORT -> YoutubeFilters.ID_SF_DURATION_SHORT
                PulseSearchFilter.Duration.MEDIUM -> YoutubeFilters.ID_SF_DURATION_MEDIUM
                PulseSearchFilter.Duration.LONG -> YoutubeFilters.ID_SF_DURATION_LONG
            },
        )

    private companion object {
        private val pages = ConcurrentHashMap<String, Page>()

        fun remember(page: Page): String = UUID.randomUUID().toString().also { pages[it] = page }

        private val innerTube =
            InnerTubeVideos(country = Locale.getDefault().country.ifBlank { "US" }) { path, body ->
                val answer =
                    NewPipe.getDownloader().post(
                        "https://www.youtube.com/youtubei/v1/$path?prettyPrint=false",
                        mapOf("Content-Type" to listOf("application/json"), "Origin" to listOf("https://www.youtube.com")),
                        body.encodeToByteArray(),
                    )
                if (answer.responseCode() !in 200..299) error("YouTube answered ${answer.responseCode()}")
                answer.responseBody()
            }

        fun channelUrl(id: String) = "https://www.youtube.com/channel/$id"

        /** Lists link a 68 px picture, too coarse for a phone; the size is part of the address. */
        fun avatarUrl(url: String) = url.replace(Regex("=s\\d+-"), "=s176-")

        /**
         * Lists link a preview shrunk to about 336 px. Without the query the same address is the full picture.
         * Only for these two names: the others (a chapter's frame, a custom crop) exist with their query alone.
         */
        fun fullThumbnailUrl(url: String) =
            if (Regex("""/vi/[A-Za-z0-9_-]{11}/(hq720|hqdefault)\.jpg\?""").containsMatchIn(url)) url.substringBefore('?') else url

        fun videoId(url: String): String? =
            Regex("""(?:v=|youtu\.be/|/shorts/|/live/)([A-Za-z0-9_-]{11})""").find(url)?.groupValues?.get(1)

        fun channelIdFromUrl(url: String): String? = Regex("""/channel/(UC[A-Za-z0-9_-]{22})""").find(url)?.groupValues?.get(1)

        @Synchronized
        fun ensureInit() {
            if (NewPipe.getDownloader() == null) {
                NewPipe.init(BraveNewPipeDownloaderImpl(proxy = null))
            }
        }
    }
}
