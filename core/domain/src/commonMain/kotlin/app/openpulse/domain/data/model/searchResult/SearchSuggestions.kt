package app.openpulse.domain.data.model.searchResult

import app.openpulse.domain.data.type.SearchResultType

data class SearchSuggestions(
    val queries: List<String>,
    val recommendedItems: List<SearchResultType>,
)