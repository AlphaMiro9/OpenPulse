package app.openpulse.data.repository

import kotlin.test.Test
import kotlin.test.assertEquals

class LyricsQueryTest {
    @Test
    fun dropsNotesAboutTheUpload() {
        assertEquals("Say Something", lyricsQuery("Say Something (Official Video)"))
        assertEquals("Yellow", lyricsQuery("Yellow [Official Music Video]"))
        assertEquals("Yellow", lyricsQuery("Yellow (Lyric Video)"))
        assertEquals("Numb", lyricsQuery("Numb (Official Music Video) [4K Remastered]"))
    }

    @Test
    fun keepsWhatBelongsToTheSong() {
        assertEquals("Hello Live at the Royal Albert Hall", lyricsQuery("Hello (Live at the Royal Albert Hall)"))
        assertEquals("Umbrella JAY-Z", lyricsQuery("Umbrella (feat. JAY-Z)"))
        assertEquals("Official Girl", lyricsQuery("Official Girl"))
        assertEquals("Official Video", lyricsQuery("(Official Video)"))
    }

    @Test
    fun joinsArtists() = assertEquals("A Great Big World Christina Aguilera", lyricsQuery("A Great Big World, Christina Aguilera"))
}
