package app.openpulse.data.repository

import app.openpulse.kotlinytmusicscraper.models.response.PlayerResponse.StreamingData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SoundChoiceTest {
    private fun format(
        itag: Int,
        bitrate: Int,
        width: Int? = null,
        url: String? = "https://example.com/$itag",
        type: String = if (width == null) "audio/mp4" else "video/mp4",
    ) = StreamingData.Format(
        itag = itag, url = url, mimeType = type, bitrate = bitrate, width = width, height = null, contentLength = null,
        quality = "", fps = null, qualityLabel = null, averageBitrate = null, audioQuality = null, approxDurationMs = null,
        audioSampleRate = null, audioChannels = null, loudnessDb = null, lastModified = null, signatureCipher = null,
    )

    private fun data(
        adaptive: List<StreamingData.Format>,
        both: List<StreamingData.Format> = emptyList(),
    ) = StreamingData(hlsManifestUrl = null, formats = both, adaptiveFormats = adaptive, expiresInSeconds = 1)

    @Test
    fun takesTheBestSoundFile() {
        val streams = data(listOf(format(249, 50), format(140, 130), format(137, 4000, width = 1920)), listOf(format(18, 500, width = 640)))
        assertEquals(140, streams.soundInstead()?.itag)
    }

    @Test
    fun neverTakesAPictureWithoutSound() {
        assertNull(data(listOf(format(137, 4000, width = 1920), format(399, 9000, type = "video/webm"))).soundInstead())
        assertEquals(18, data(listOf(format(137, 4000, width = 1920)), listOf(format(18, 500, width = 640))).soundInstead()?.itag)
    }

    @Test
    fun skipsFilesWithoutAddress() {
        assertEquals(249, data(listOf(format(249, 50), format(140, 130, url = null))).soundInstead()?.itag)
    }
}
