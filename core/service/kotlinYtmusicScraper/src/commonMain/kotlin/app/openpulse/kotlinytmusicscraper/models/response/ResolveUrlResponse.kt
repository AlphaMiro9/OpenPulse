package app.openpulse.kotlinytmusicscraper.models.response

import app.openpulse.kotlinytmusicscraper.models.NavigationEndpoint
import kotlinx.serialization.Serializable

@Serializable
data class ResolveUrlResponse(
    val endpoint: NavigationEndpoint? = null,
)
