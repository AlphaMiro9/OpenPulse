package app.openpulse.kotlinytmusicscraper.models.response

import app.openpulse.kotlinytmusicscraper.models.SearchSuggestionsSectionRenderer
import kotlinx.serialization.Serializable

@Serializable
data class GetSearchSuggestionsResponse(
    val contents: List<Content>?,
) {
    @Serializable
    data class Content(
        // Optional: YouTube Music now mixes other section kinds into the list for some inputs, and a
        // required field made the whole response fail to parse, taking every suggestion with it.
        val searchSuggestionsSectionRenderer: SearchSuggestionsSectionRenderer? = null,
    )
}