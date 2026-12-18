package com.maxrave.kotlinytmusicscraper.extractor

import com.maxrave.domain.data.model.pulse.PulseSearchFilter
import com.maxrave.kotlinytmusicscraper.extractor.InnerTubeVideos.Companion.params
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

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
        assertEquals(21_424, InnerTubeVideos.parseCount("21,424 watching"))
        assertNull(InnerTubeVideos.parseCount("No views"))
    }

    @Test
    fun readsAges() {
        assertEquals(1_000_000_000 - 3 * 86_400_000L, InnerTubeVideos.parseAge("Streamed 3 days ago", 1_000_000_000))
        assertNull(InnerTubeVideos.parseAge("Premieres soon", 0))
    }

    @Test
    fun writesSearchFilters() {
        assertEquals("EgIQAQ==", PulseSearchFilter().params())
        assertEquals(
            "CAMSBggDEAEYAg==",
            PulseSearchFilter(PulseSearchFilter.Sort.VIEWS, PulseSearchFilter.UploadDate.WEEK, PulseSearchFilter.Duration.LONG).params(),
        )
    }
}
