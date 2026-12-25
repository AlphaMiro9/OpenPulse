package com.maxrave.simpmusic.utils

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OpenPulseSiteTest {
    @Test
    fun `an id becomes part of an address only if it is one`() {
        assertEquals("aB3_-x", OpenPulseSite.chartsId("aB3_-x"))
        listOf(null, "", "../me", "a/b", "a?b", "a b", "a".repeat(65)).forEach { assertNull(OpenPulseSite.chartsId(it), "$it") }
    }

    @Test
    fun `a banner may point at published charts`() {
        assertTrue(isAppLinkAvailable("simpmusic://chart?id=abc", localTrackingOn = false, youTubeLoggedIn = false))
    }
}
