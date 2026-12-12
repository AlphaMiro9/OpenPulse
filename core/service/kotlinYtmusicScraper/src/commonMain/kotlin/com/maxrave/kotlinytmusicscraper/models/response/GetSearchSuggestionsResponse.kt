package com.maxrave.kotlinytmusicscraper.models.response

import com.maxrave.kotlinytmusicscraper.models.SearchSuggestionsSectionRenderer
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