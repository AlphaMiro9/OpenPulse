package com.simpmusic.media_jvm.mpv

import org.junit.Assert.assertEquals
import org.junit.Test

class ChunkedStreamProxyTest {
    @Test
    fun `a song's own range is dropped and the rest of the URL kept`() {
        assertEquals(
            "https://r.googlevideo.com/videoplayback?itag=250&clen=99&cpn=x",
            ChunkedStreamProxy.withoutRange("https://r.googlevideo.com/videoplayback?itag=250&clen=99&cpn=x&range=0-99"),
        )
    }

    @Test
    fun `a URL without a range stays as it is`() {
        val url = "https://r.googlevideo.com/videoplayback?itag=250&sparams=a%2Crange%2Cb"
        assertEquals(url, ChunkedStreamProxy.withoutRange(url))
    }
}
