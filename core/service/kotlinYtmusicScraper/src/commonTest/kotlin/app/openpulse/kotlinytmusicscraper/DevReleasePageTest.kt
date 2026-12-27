package app.openpulse.kotlinytmusicscraper

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DevReleasePageTest {
    private val base = "/AlphaMiro9/OpenPulse/releases/download/dev"

    @Test
    fun readsVersionAndFiles() {
        val html =
            """
            <a href="$base/OpenPulse-1.0.31-dev.122-android-arm64-v8a.apk" rel="nofollow">
            <a href="$base/OpenPulse-Dev-1.0.31-dev.122-arm64.msi" rel="nofollow">
            <a href="$base/OpenPulse-Dev-1.0.31-dev.122.msi" rel="nofollow">
            <a href="/AlphaMiro9/OpenPulse/archive/refs/tags/dev.zip" rel="nofollow">
            """.trimIndent()
        val (version, files) = checkNotNull(parseDevReleaseFiles(html))
        assertEquals("1.0.31-dev.122", version)
        assertEquals(3, files.size)
        assertEquals("https://github.com$base/OpenPulse-Dev-1.0.31-dev.122-arm64.msi", files["OpenPulse-Dev-1.0.31-dev.122-arm64.msi"])
    }

    @Test
    fun isNullWithoutADevBuild() {
        assertNull(parseDevReleaseFiles("Not Found"))
    }
}
