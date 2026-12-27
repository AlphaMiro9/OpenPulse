package app.openpulse.kotlinytmusicscraper.extractor

import app.openpulse.domain.data.model.pulse.PulseChannelSort
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InnerTubeVideosTest {
    @Test
    fun readsLengths() {
        assertEquals(3723, InnerTubeVideos.parseLength("1:02:03"))
        assertEquals(635, InnerTubeVideos.parseLength("10:35"))
        assertEquals(0, InnerTubeVideos.parseLength("LIVE"))
        assertEquals(0, InnerTubeVideos.parseLength(null))
    }

    @Test
    fun readsCounts() {
        assertEquals(37_683_824, InnerTubeVideos.parseCount("37,683,824 views"))
        assertEquals(1_260_000, InnerTubeVideos.parseCount("1.26M subscribers"))
        assertNull(InnerTubeVideos.parseCount("No views"))
    }

    @Test
    fun readsAges() {
        assertEquals(1_000_000_000 - 3 * 86_400_000L, InnerTubeVideos.parseAge("Streamed 3 days ago", 1_000_000_000))
        assertNull(InnerTubeVideos.parseAge("Premieres soon", 0))
    }

    /** What was asked of YouTube, answered from [answers] in turn. */
    private class Asked(
        private vararg val answers: String,
    ) {
        val bodies = mutableListOf<String>()
        val videos = InnerTubeVideos("CH") { _, body -> answers[bodies.size].also { bodies += body } }
    }

    private fun token(value: String) = """{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"$value"}}}}"""

    private fun video(id: String) =
        """{"lockupViewModel":{"contentId":"$id","contentType":"LOCKUP_CONTENT_TYPE_VIDEO","contentImage":{"thumbnailViewModel":{"image":{"sources":[{"url":"u","width":1}]},"overlays":[{"thumbnailBadgeViewModel":{"text":"26:53"}}]}},"metadata":{"lockupMetadataViewModel":{"title":{"content":"T $id"},"metadata":{"metadataRows":[{"metadataParts":[{"text":{"content":"1.4K views"}},{"text":{"content":"2 hours ago"}}]}]}}}}}"""

    private fun chip(name: String) = """{"chipViewModel":{"text":"$name","tapCommand":{"continuationCommand":{"token":"chip-$name"}}}}"""

    private val firstPage =
        """{"header":{"about":${token("about")}},"contents":{"chips":[${chip("Latest")},${chip("Popular")},${chip("Oldest")}],"grid":[${video("a")},${token("next")}]}}"""

    @Test
    fun newestIsTheFirstPageAndItsTokenIsNotTheHeaders() {
        val asked = Asked(firstPage)
        val page = runBlocking { asked.videos.channelVideos("UC1", PulseChannelSort.NEWEST, "", null) }
        assertEquals("next", page.nextPage)
        val video = page.items.single()
        assertEquals(listOf("a", "T a", "UC1"), listOf(video.id, video.title, video.channelId))
        assertEquals(1613, video.durationSeconds)
        assertEquals(1400, video.views)
    }

    @Test
    fun otherOrdersFollowTheirChip() {
        val asked = Asked(firstPage, """{"onResponseReceivedActions":[${video("old")}]}""")
        val page = runBlocking { asked.videos.channelVideos("UC1", PulseChannelSort.OLDEST, "", null) }
        assertTrue(asked.bodies[1].contains("chip-Oldest"))
        assertEquals("old", page.items.single().id)
        assertNull(page.nextPage)
    }

    @Test
    fun searchAsksForTheWordsAndLaterPagesForTheirToken() {
        val asked = Asked(firstPage, firstPage)
        runBlocking { asked.videos.channelVideos("UC1", PulseChannelSort.POPULAR, " Dok ", null) }
        assertTrue(asked.bodies[0].contains(""""query":"Dok""""))
        runBlocking { asked.videos.channelVideos("UC1", PulseChannelSort.POPULAR, "Dok", "next") }
        assertTrue(asked.bodies[1].contains(""""continuation":"next""""))
    }
}
