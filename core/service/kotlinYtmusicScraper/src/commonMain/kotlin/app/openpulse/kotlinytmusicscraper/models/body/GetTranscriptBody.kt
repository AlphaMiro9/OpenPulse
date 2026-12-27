package app.openpulse.kotlinytmusicscraper.models.body

import app.openpulse.kotlinytmusicscraper.models.Context
import kotlinx.serialization.Serializable

@Serializable
data class GetTranscriptBody(
    val context: Context,
    val params: String,
)