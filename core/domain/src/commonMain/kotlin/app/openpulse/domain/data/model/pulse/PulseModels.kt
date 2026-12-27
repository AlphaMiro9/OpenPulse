package app.openpulse.domain.data.model.pulse

import kotlinx.serialization.Serializable

/**
 * A regular YouTube video as OpenPulse's video section (the FreeTube side of the app) shows it.
 * Deliberately independent of the YouTube Music models: these come from the plain YouTube site.
 */
@Serializable
data class PulseVideo(
    val id: String,
    val title: String,
    val channelName: String,
    val channelId: String? = null,
    /** The channel's picture, when the list it came from carries one. */
    val channelThumbnail: String? = null,
    val thumbnail: String? = null,
    val durationSeconds: Long = 0,
    val views: Long? = null,
    val uploadedText: String? = null,
    /** Upload time in epoch milliseconds, when known. Used to sort the subscription feed. */
    val uploadedAt: Long? = null,
    val isLive: Boolean = false,
    val isShort: Boolean = false,
)

/** A channel the user follows locally, without any YouTube account (FreeTube's model). */
@Serializable
data class PulseChannelRef(
    val id: String,
    val name: String,
    val thumbnail: String? = null,
)

data class PulseVideoPage(
    val items: List<PulseVideo>,
    /** Opaque token for the next page, or null when there is none. */
    val nextPage: String?,
)

data class PulseChannel(
    val ref: PulseChannelRef,
    val banner: String?,
    val subscribers: Long?,
    val description: String,
    val videos: List<PulseVideo>,
)

/** The orders YouTube offers on a channel's page. */
enum class PulseChannelSort { NEWEST, POPULAR, OLDEST }

/** Search filters, the ones FreeTube's search offers. */
data class PulseSearchFilter(
    val sort: Sort = Sort.RELEVANCE,
    val uploadDate: UploadDate = UploadDate.ANY,
    val duration: Duration = Duration.ANY,
) {
    enum class Sort { RELEVANCE, DATE, VIEWS }

    enum class UploadDate { ANY, HOUR, DAY, WEEK, MONTH, YEAR }

    /** YouTube's buckets: short is under 4 minutes, medium 4 to 20, long over 20. */
    enum class Duration { ANY, SHORT, MEDIUM, LONG }

    val isDefault: Boolean get() = this == PulseSearchFilter()
}

/**
 * The lists of FreeTube's "Trending" page that YouTube still serves. The plain trending page is
 * gone from YouTube, the per-category ones remain.
 */
enum class PulseExplore(
    val kioskId: String,
) {
    LIVE("live"),
    GAMING("trending_gaming"),
    PODCASTS("trending_podcasts_episodes"),
    MUSIC("trending_music"),
    MOVIES("trending_movies_and_shows"),
}
