package com.kaori.shared.core.cache

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class CoverCacheKeyTest {
    @Test
    fun differentSaltAndTokenProduceIdenticalKey() {
        val first = "http://User:Pass@Music.Example.COM:80/rest/getCoverArt?u=alice&t=aaa111&s=saltOne&v=1.16.1&c=kaori&f=json&id=al-42&size=200"
        val second = "http://music.example.com/rest/getCoverArt?size=200&id=al-42&s=saltTwo&t=bbb222&u=alice&p=enc:secret&c=other&v=1.15.0&f=xml"

        val key1 = stableCoverCacheKey(first)
        val key2 = stableCoverCacheKey(second)

        assertEquals("http://music.example.com/rest/getCoverArt?id=al-42&size=200", key1)
        assertEquals(key1, key2)
    }

    @Test
    fun apiKeyAndAuthParamsAreStrippedAndDefaultHttpsPortDropped() {
        val url = "https://navidrome.example.com:443/rest/getCoverArt?id=cover-99&apiKey=nds_super_secret&size=1000&c=kaori&v=1.16.1&f=json"
        val key = stableCoverCacheKey(url)

        assertEquals("https://navidrome.example.com/rest/getCoverArt?id=cover-99&size=1000", key)
        assertFalse(key.contains("apiKey", ignoreCase = true))
        assertFalse(key.contains("nds_super_secret"))
        assertFalse(key.contains(":443"))
    }

    @Test
    fun differentIdOrSizeProduceDistinctKeys() {
        val base = "http://music.example.com:4533/rest/getCoverArt?id=al-1&size=200&s=1&t=a"
        val otherId = "http://music.example.com:4533/rest/getCoverArt?id=al-2&size=200&s=1&t=a"
        val otherSize = "http://music.example.com:4533/rest/getCoverArt?id=al-1&size=1000&s=1&t=a"
        val noSize = "http://music.example.com:4533/rest/getCoverArt?id=al-1&s=1&t=a"

        assertNotEquals(stableCoverCacheKey(base), stableCoverCacheKey(otherId))
        assertNotEquals(stableCoverCacheKey(base), stableCoverCacheKey(otherSize))
        assertNotEquals(stableCoverCacheKey(base), stableCoverCacheKey(noSize))
        assertTrue(stableCoverCacheKey(base).contains(":4533"))
    }

    @Test
    fun nonCoverArtUrlsAndNonHttpSchemesAreUnchanged() {
        val cdn = "https://cdn.example.com/images/cover.jpg?s=1&t=2&apiKey=abc"
        val local = "file:///storage/emulated/0/cover.png"

        assertEquals(cdn, stableCoverCacheKey(cdn))
        assertEquals(local, stableCoverCacheKey(local))
    }

    @Test
    fun ipv6HostAndViewEndpointAreNormalized() {
        val first = "http://[::1]:4533/rest/getCoverArt.view?id=al-7&s=x&t=y"
        val second = "http://[::1]:4533/rest/getCoverArt.view?id=al-7&apiKey=nds_123"

        assertEquals("http://[::1]:4533/rest/getCoverArt.view?id=al-7", stableCoverCacheKey(first))
        assertEquals(stableCoverCacheKey(first), stableCoverCacheKey(second))
    }
}
