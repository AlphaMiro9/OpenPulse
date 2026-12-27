package com.maxrave.domain.repository

import com.maxrave.domain.data.model.personal.HiddenTaste
import com.maxrave.domain.data.model.personal.LearnedTaste
import com.maxrave.domain.data.model.personal.PersonalShelf
import com.maxrave.domain.data.model.personal.PersonalTasteState
import com.maxrave.domain.data.model.personal.TasteArtist
import kotlinx.coroutines.flow.Flow

/**
 * The start page's personal shelves. The listener's taste is worked out on the device from the local
 * history and never sent anywhere. YouTube Music is only asked for the page of an artist or for what
 * goes with one song, the same requests opening that artist or song makes.
 */
interface PersonalHomeRepository {
    val enabled: Flow<Boolean>

    suspend fun setEnabled(enabled: Boolean)

    val state: Flow<PersonalTasteState>

    /** Nothing heard, liked, followed or picked yet, and the question for artists is still open. */
    suspend fun shouldAskForArtists(): Boolean

    /** Keeps the picked artists; an empty list means the question was skipped. */
    suspend fun saveArtists(artists: List<TasteArtist>)

    /** Empty while nothing is known about the listener. [refresh] mixes a new selection. */
    suspend fun shelves(refresh: Boolean): List<PersonalShelf>

    suspend fun learned(): LearnedTaste

    suspend fun hide(item: HiddenTaste)

    suspend fun unhide(id: String)

    /** Forgets everything learned: history and likes up to now no longer count, picks and hidden ones go. */
    suspend fun reset()
}
