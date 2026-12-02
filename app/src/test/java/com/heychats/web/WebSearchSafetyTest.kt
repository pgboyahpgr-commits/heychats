package com.heychats.web

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSearchSafetyTest {

    @Test
    fun allowsPublicHttpAndHttps() {
        assertTrue(WebSearch.isSafeUrl("https://example.com/article"))
        assertTrue(WebSearch.isSafeUrl("http://news.ycombinator.com/item?id=1"))
        assertTrue(WebSearch.isSafeUrl("https://en.wikipedia.org/wiki/Kotlin_(programming_language)"))
    }

    @Test
    fun blocksLoopbackAndPrivateRanges() {
        assertFalse(WebSearch.isSafeUrl("http://localhost:8080/admin"))
        assertFalse(WebSearch.isSafeUrl("http://127.0.0.1/"))
        assertFalse(WebSearch.isSafeUrl("http://127.1/"))
        assertFalse(WebSearch.isSafeUrl("http://2130706433/"))
        assertFalse(WebSearch.isSafeUrl("http://10.0.0.5/"))
        assertFalse(WebSearch.isSafeUrl("http://192.168.1.1/"))
        assertFalse(WebSearch.isSafeUrl("http://172.16.0.1/"))
        assertFalse(WebSearch.isSafeUrl("http://169.254.169.254/latest/meta-data/"))
        assertFalse(WebSearch.isSafeUrl("http://[::1]/"))
    }

    @Test
    fun blocksIntranetNamesAndBadSchemes() {
        assertFalse(WebSearch.isSafeUrl("http://router/"))
        assertFalse(WebSearch.isSafeUrl("http://printer.local/"))
        assertFalse(WebSearch.isSafeUrl("ftp://example.com/file"))
        assertFalse(WebSearch.isSafeUrl("file:///etc/passwd"))
        assertFalse(WebSearch.isSafeUrl("not a url"))
    }
}
