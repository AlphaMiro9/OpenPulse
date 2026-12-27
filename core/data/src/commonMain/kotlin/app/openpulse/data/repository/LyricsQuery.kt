package app.openpulse.data.repository

private val FEATURING = Regex("\\((feat\\.|ft.|cùng với|con|mukana|com|avec|合作音乐人: ) ")
private val JOINERS = Regex("( và | & | и | e | und |, |和| dan)")

/** "(Official Video)", "[Official Music Video]", "(Lyric Video)" and the like: about the upload, not the song. */
private val UPLOAD_NOTE =
    Regex(
        """\s*[(\[][^()\[\]]*\b(?:official|offizielles)\b[^()\[\]]*[)\]]|\s*[(\[]\s*(?:lyrics?|music|audio|hd|hq|4k)(?:\s+(?:video|visuali[sz]er|remaster(?:ed)?))?\s*[)\]]""",
        RegexOption.IGNORE_CASE,
    )

/** [name] of a song or artist as the lyrics servers find it. */
internal fun lyricsQuery(name: String): String {
    // A title that is nothing but such a note stays as it is.
    val song = name.replace(UPLOAD_NOTE, "").ifBlank { name }
    return song
        .replace(FEATURING, " ")
        .replace(JOINERS, " ")
        .replace("  ", " ")
        .replace(Regex("([()])"), "")
        .replace(".", " ")
        .trim()
}
