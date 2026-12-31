package app.openpulse.kotlinytmusicscraper

import app.openpulse.kotlinytmusicscraper.extractor.playableAsIs
import app.openpulse.kotlinytmusicscraper.models.response.PlayerResponse
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class KidsVideoTest {
    @OptIn(ExperimentalSerializationApi::class)
    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    private fun response(
        status: String,
        vararg formats: String,
    ) = json.decodeFromString<PlayerResponse>(
        """{"responseContext":{"serviceTrackingParams":[]},"playabilityStatus":{"status":"$status"},
        "streamingData":{"expiresInSeconds":"21540","adaptiveFormats":[${formats.joinToString()}]}}""",
    )

    private fun format(
        itag: Int,
        width: Int? = null,
        url: String? = "https://example.com/$itag",
    ) = """{"itag":$itag,"mimeType":"x","bitrate":1,"quality":"x"""" +
        (width?.let { ""","width":$it""" } ?: "") + (url?.let { ""","url":"$it"""" } ?: "") + "}"

    private fun PlayerResponse?.itags() = this?.streamingData?.adaptiveFormats?.map { it.itag }

    @Test
    fun keepsPictureAndTheBetterSound() {
        assertEquals(listOf(137, 140), response("OK", format(137, 1920), format(139), format(140)).playableAsIs().itags())
        assertEquals(listOf(137, 139), response("OK", format(137, 1920), format(139)).playableAsIs().itags())
    }

    @Test
    fun refusedOrWithoutAddressesIsNothing() {
        assertNull(response("UNPLAYABLE", format(137, 1920), format(140)).playableAsIs())
        assertNull(response("OK", format(137, 1920, url = null), format(140, url = null)).playableAsIs())
        assertNull(response("OK", format(140)).playableAsIs())
    }
}
