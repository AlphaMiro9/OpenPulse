package app.openpulse.data.repository

import app.openpulse.kotlinytmusicscraper.models.response.PlayerResponse

/**
 * What plays as the sound of a song when the wanted quality is missing: the best sound file, else a
 * stream that carries picture and sound. Never a file with a picture only, which would be silent.
 */
internal fun PlayerResponse.StreamingData.soundInstead(): PlayerResponse.StreamingData.Format? =
    adaptiveFormats
        .filter { !it.url.isNullOrEmpty() && it.isAudio && !it.mimeType.startsWith("video") }
        .maxByOrNull { it.bitrate }
        ?: formats.orEmpty().lastOrNull { !it.url.isNullOrEmpty() }
