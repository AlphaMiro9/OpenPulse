package app.openpulse.domain.data.model.personal

import app.openpulse.domain.data.model.browse.album.Track
import app.openpulse.domain.data.model.home.Content
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.Serializable

/** An artist the listener's taste is made of: heard, liked, followed or picked. */
@Serializable
data class TasteArtist(
    val channelId: String,
    val name: String,
    val thumbnail: String? = null,
)

/** A song or an artist (its channel id) the listener does not want suggested. */
@Serializable
data class HiddenTaste(
    val id: String,
    val name: String,
    val isArtist: Boolean,
)

/**
 * What the suggestions keep besides the listening history itself. The scores are never stored, they
 * are worked out from the history each time. Stays on this device: it is no setting that syncs.
 */
@Serializable
data class PersonalTasteState(
    /** Set by "Reset suggestions": what was heard or liked before counts no more. */
    val since: LocalDateTime? = null,
    val picked: List<TasteArtist> = emptyList(),
    val hidden: List<HiddenTaste> = emptyList(),
    /** The listener picked artists or skipped the question; it is not asked again. */
    val asked: Boolean = false,
)

/** The start page's own shelves, best first. The app adds the titles. */
sealed interface PersonalShelf {
    data class QuickPicks(
        val cards: List<Content>,
    ) : PersonalShelf

    data class Mixes(
        val mixes: List<PersonalMix>,
    ) : PersonalShelf

    data class SimilarTo(
        val artist: TasteArtist,
        val contents: List<Content>,
    ) : PersonalShelf

    data class NewFromArtists(
        val contents: List<Content>,
    ) : PersonalShelf
}

/** Where a radio goes on after songs were skipped: what plays next, and the radio that follows. */
class RadioTurn(
    val tracks: List<Track>,
    val radioId: String,
    val continuation: String?,
)

/** What the suggestions build on, strongest first, for the page that shows it. */
data class LearnedTaste(
    val artists: List<TasteArtist>,
    val songs: List<Track>,
)
