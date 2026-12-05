package io.lldab.ossuary.data

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlsTest {
    @Test fun resolveKeepsAPathPrefix() {
        assertEquals("http://h:8105/api/health", Urls.resolve("http://h:8105/", "/api/health"))
        assertEquals("http://h/cards/api/health", Urls.resolve("http://h/cards", "api/health"))
    }

    @Test fun normalise() {
        assertEquals("http://hearth:8105", Urls.normaliseServer(" hearth:8105/ "))
        assertNull(Urls.normaliseServer("ftp://x"))
        assertNull(Urls.normaliseServer(""))
    }

    @Test fun sameOrigin() {
        assertTrue(Urls.sameOrigin("http://h:8105/api/x".toHttpUrl(), "http://h:8105"))
        assertFalse(Urls.sameOrigin("http://h:8106/api/x".toHttpUrl(), "http://h:8105"))
    }
}
