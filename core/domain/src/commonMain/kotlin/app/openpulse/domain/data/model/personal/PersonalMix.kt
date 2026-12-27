package app.openpulse.domain.data.model.personal

import app.openpulse.domain.data.model.browse.album.Track
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.Serializable

/** The mixes the app puts together itself. The names are part of routes and stored, so they stay. */
enum class PersonalMixKind {
    MORNING,
    AFTERNOON,
    EVENING,
    WEEKEND,

    /** Loved once, not heard for a while. */
    REDISCOVER,

    /** Songs never heard before, new every week. */
    NEW_FOR_YOU,
    ;

    /** Whether this mix is about a time, and [at] lies in it. */
    fun covers(at: LocalDateTime): Boolean =
        when (this) {
            MORNING -> at.hour in 5..10
            AFTERNOON -> at.hour in 11..16
            EVENING -> at.hour >= 17 || at.hour < 5
            WEEKEND -> at.dayOfWeek.ordinal >= 5
            REDISCOVER, NEW_FOR_YOU -> false
        }

    val isMoment: Boolean get() = this != REDISCOVER && this != NEW_FOR_YOU

    companion object {
        /** The times it is [now]: one part of the day, and the weekend when it is one. */
        fun momentsAt(now: LocalDateTime): List<PersonalMixKind> = entries.filter { it.covers(now) }
    }
}

data class PersonalMix(
    val kind: PersonalMixKind,
    val tracks: List<Track>,
) {
    /** Different covers for the card, first songs first. */
    val covers: List<String>
        get() = tracks.mapNotNull { it.thumbnails?.lastOrNull()?.url }.distinct().take(4)
}

/** Why a song was suggested. Set where it is chosen, never made up afterwards. */
sealed interface SuggestionReason {
    data object HeardOften : SuggestionReason

    data object HeardGladly : SuggestionReason

    data class FitsMoment(
        val moment: PersonalMixKind,
    ) : SuggestionReason

    data class LongAgo(
        val weeks: Int,
    ) : SuggestionReason

    /** YouTube Music plays it together with this song the listener likes. */
    data class GoesWith(
        val title: String,
    ) : SuggestionReason

    data class ByArtist(
        val name: String,
    ) : SuggestionReason

    data class SimilarTo(
        val artist: String,
    ) : SuggestionReason
}

/** A playlist, an album or an artist the listener opened, and when. */
@Serializable
data class OpenedPlace(
    val id: String,
    val kind: Kind,
    val title: String,
    val thumbnail: String? = null,
    val times: List<LocalDateTime> = emptyList(),
) {
    enum class Kind { PLAYLIST, LOCAL_PLAYLIST, ALBUM, ARTIST }
}

/** Known artists and songs that match what is typed into the search. */
class OwnMatches(
    val artists: List<TasteArtist> = emptyList(),
    val songs: List<Track> = emptyList(),
)

/** How much songs and artists are liked, for putting results in order; below zero, they are skipped. */
class Likings(
    private val songs: Map<String, Double>,
    private val artists: Map<String, Double>,
) {
    fun of(
        videoId: String?,
        artistIds: List<String?>,
    ): Double {
        val artist = artistIds.mapNotNull { artists[it] }.maxByOrNull { kotlin.math.abs(it) } ?: 0.0
        return (songs[videoId] ?: 0.0) * 2 + artist
    }
}

/** What the videos are ordered by: channels by id and by name, and what was watched to its end. */
class VideoLikings(
    private val channels: Map<String, Double>,
    private val watched: Set<String>,
) {
    fun of(
        channelId: String?,
        channelName: String,
    ): Double = channels[channelId] ?: channels[channelName.lowercase()] ?: 0.0

    fun isWatched(videoId: String) = videoId in watched
}
