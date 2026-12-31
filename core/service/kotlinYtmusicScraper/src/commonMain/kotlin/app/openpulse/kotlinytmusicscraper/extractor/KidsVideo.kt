package app.openpulse.kotlinytmusicscraper.extractor

import app.openpulse.kotlinytmusicscraper.models.response.PlayerResponse

private const val AUDIO_48K = 139
private const val AUDIO_128K = 140

/**
 * This response reduced to the formats that carry a ready address, or null when it has no sound or no
 * picture to play. The 48 kbps sound is left out when the 128 kbps one is there: it is listed first,
 * and whoever finds none of the usual Opus formats takes the first.
 */
internal fun PlayerResponse.playableAsIs(): PlayerResponse? {
    if (playabilityStatus.status != "OK") return null
    val streams = streamingData ?: return null
    val ready = streams.adaptiveFormats.filter { !it.url.isNullOrEmpty() }
    if (ready.none { it.isAudio } || ready.all { it.isAudio }) return null
    val hasBetterAudio = ready.any { it.itag == AUDIO_128K }
    return copy(
        streamingData =
            streams.copy(
                formats = streams.formats?.filter { !it.url.isNullOrEmpty() },
                adaptiveFormats = ready.filterNot { hasBetterAudio && it.itag == AUDIO_48K },
            ),
    )
}
