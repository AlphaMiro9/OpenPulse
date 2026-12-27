package app.openpulse.kotlinytmusicscraper

/**
 * The dev build behind GitHub's list of release files ([html]): its version ("1.0.6-dev.42"), which every
 * file name carries, and the files with their links. Null when the list names no dev build.
 */
internal fun parseDevReleaseFiles(html: String): Pair<String, Map<String, String>>? {
    val files =
        Regex("""href="(/AlphaMiro9/OpenPulse/releases/download/dev/([^"/]+))"""")
            .findAll(html)
            .associate { it.groupValues[2] to "https://github.com" + it.groupValues[1] }
    val version = files.keys.firstNotNullOfOrNull { Regex("""\d+(?:\.\d+)+-dev\.\d+""").find(it)?.value } ?: return null
    return version to files
}
