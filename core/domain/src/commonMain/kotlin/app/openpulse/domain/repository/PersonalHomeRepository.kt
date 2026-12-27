package app.openpulse.domain.repository

import app.openpulse.domain.data.model.browse.album.Track
import app.openpulse.domain.data.model.personal.Likings
import app.openpulse.domain.data.model.personal.OpenedPlace
import app.openpulse.domain.data.model.personal.OwnMatches
import app.openpulse.domain.data.model.personal.PersonalMix
import app.openpulse.domain.data.model.personal.PersonalMixKind
import app.openpulse.domain.data.model.personal.SuggestionReason
import app.openpulse.domain.data.model.personal.VideoLikings
import app.openpulse.domain.data.model.personal.HiddenTaste
import app.openpulse.domain.data.model.personal.LearnedTaste
import app.openpulse.domain.data.model.personal.PersonalShelf
import app.openpulse.domain.data.model.personal.PersonalTasteState
import app.openpulse.domain.data.model.personal.RadioTurn
import app.openpulse.domain.data.model.personal.TasteArtist
import kotlinx.coroutines.flow.Flow

/**
 * The start page's personal shelves. The listener's taste is worked out on the device from the local
 * history and never sent anywhere. YouTube Music is only asked for the page of an artist or for what
 * goes with one song, the same requests opening that artist or song makes.
 */
interface PersonalHomeRepository {
    val enabled: Flow<Boolean>

    suspend fun setEnabled(enabled: Boolean)

    /** Whether shuffling and radios follow the listener's taste. */
    val listeningEnabled: Flow<Boolean>

    suspend fun setListeningEnabled(enabled: Boolean)

    /** Works out again what the shuffle goes by. */
    suspend fun refreshShuffle()

    /** [tracks] without what is hidden, keeps being skipped or is [queued]; no artist twice in a row. */
    suspend fun polishRadio(
        tracks: List<Track>,
        queued: List<Track>,
        last: Track?,
    ): List<Track>

    /** A song the listener is sure to like, by none of the [skippedArtists]. */
    suspend fun favourite(
        skippedArtists: Set<String>,
        queued: List<Track>,
    ): Track?

    /** Another way for a radio to go on; [enjoyed] is the last song in it that was heard. */
    suspend fun otherDirection(
        skippedArtists: Set<String>,
        queued: List<Track>,
        enjoyed: String?,
    ): RadioTurn?

    val state: Flow<PersonalTasteState>

    /** Nothing heard, liked, followed or picked yet, and the question for artists is still open. */
    suspend fun shouldAskForArtists(): Boolean

    /** Keeps the picked artists; an empty list means the question was skipped. */
    suspend fun saveArtists(artists: List<TasteArtist>)

    /** Empty while nothing is known about the listener. [refresh] mixes a new selection. */
    suspend fun shelves(refresh: Boolean): List<PersonalShelf>

    /** One of the app's own mixes, the same as on its card; null when there is too little for it yet. */
    suspend fun mix(kind: PersonalMixKind): PersonalMix?

    /** Why the song was suggested, or null when it was not. */
    fun reason(videoId: String): SuggestionReason?

    /** Whether search, library and videos follow the listener's taste. */
    val orderEnabled: Flow<Boolean>

    suspend fun setOrderEnabled(enabled: Boolean)

    /** The listener's own artists and songs that match [query], the best liked first. */
    suspend fun ownMatches(query: String): OwnMatches

    /** For putting search results in order; null while that is switched off or nothing is known. */
    suspend fun likings(): Likings?

    /** For putting videos in order; null while that is switched off or nothing was watched. */
    suspend fun videoLikings(): VideoLikings?

    /** Notes that a playlist, an album or an artist was opened, for [usualPlaces]. */
    suspend fun opened(place: OpenedPlace)

    /** What the listener usually opens around this time. */
    val usualPlaces: Flow<List<OpenedPlace>>

    /** Forgets when what was opened, along with the listening history. */
    suspend fun forgetOpened()

    suspend fun learned(): LearnedTaste

    suspend fun hide(item: HiddenTaste)

    suspend fun unhide(id: String)

    /** Forgets everything learned: history and likes up to now no longer count, picks and hidden ones go. */
    suspend fun reset()
}
