package app.openpulse.common

/**
 * Text and buttons of OpenPulse's Discord status, shared by both Rich Presence clients.
 *
 * Discord buttons only take http(s) links, so "Mithören" points at a small page on the project's
 * GitHub Pages (docs/open/index.html). That page works out the current position from [startedAtMs]
 * and opens OpenPulse with openpulse://watch?v=…&t=…, or falls back to YouTube.
 */
object DiscordPresenceLinks {
    const val OPEN_PAGE = "https://alphamiro9.github.io/OpenPulse/open/"
    const val DOWNLOAD = "https://github.com/AlphaMiro9/OpenPulse/releases/latest"

    /** Discord activity types. */
    const val TYPE_LISTENING = 2
    const val TYPE_WATCHING = 3

    fun type(watching: Boolean): Int = if (watching) TYPE_WATCHING else TYPE_LISTENING

    /**
     * Code of the "Gemeinsam hören" room this user is in, kept up to date by the Listen Together
     * repository. While set, "Mithören" joins that room: friends then stay in sync live, song after
     * song, like Spotify's "Listen Along". Without a room it opens the current song at the same spot.
     */
    @kotlin.concurrent.Volatile
    var listenTogetherRoom: String? = null

    /** Language code of the app ("de-DE"); the labels are German for German and English otherwise. */
    @kotlin.concurrent.Volatile
    var language: String = "en"

    /** Button label and url pairs, at most two (Discord's limit), labels at most 32 characters. */
    fun buttons(
        videoId: String,
        startedAtMs: Long,
        watching: Boolean,
    ): List<Pair<String, String>> {
        val room = listenTogetherRoom
        val german = language.startsWith("de")
        val page = Hotfix.value("discordOpenPage", OPEN_PAGE)
        val join =
            if (room != null) {
                (if (german) "Live mithören in OpenPulse" else "Listen along in OpenPulse") to "$page?room=$room&v=$videoId"
            } else {
                when {
                    german && watching -> "Mitschauen in OpenPulse"
                    german -> "Mithören in OpenPulse"
                    watching -> "Watch in OpenPulse"
                    else -> "Listen in OpenPulse"
                } to
                    "$page?v=$videoId&s=$startedAtMs${if (watching) "&m=video" else ""}"
            }
        return listOf(join, (if (german) "OpenPulse holen" else "Get OpenPulse") to DOWNLOAD)
    }
}
