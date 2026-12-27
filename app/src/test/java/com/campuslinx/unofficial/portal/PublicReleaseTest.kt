package com.campuslinx.unofficial.portal

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random
import javax.crypto.KeyGenerator

class PublicReleaseTest {
    @Test fun snapshotRoundTrip() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val record = "example session + records"
        val sealed = PortalVault.seal(record, key)
        assertEquals(record, PortalVault.open(sealed, key))
        assertNotEquals(sealed, PortalVault.seal(record, key))
    }

    @Test fun portalOrigins() {
        assertTrue(PortalOrigin.accepts("https://soaportals.com/"))
        assertTrue(PortalOrigin.accepts("https://challenges.cloudflare.com/", false))
        for (url in listOf("https://challenges.cloudflare.com/", "http://soaportals.com/",
            "https://example.org/soaportals.com", "https://soaportals.com.example.org",
            "https://soaportals.com@example.org", "https://soaportals.com:1234", "file:///test", null))
            assertFalse(PortalOrigin.accepts(url))
    }

    @Test fun retryAndManualCooldown() {
        assertFalse(RefreshPolicy.manualAllowed(30_000, 1))
        assertTrue(RefreshPolicy.manualAllowed(30_001, 1))
        assertTrue(RefreshPolicy.manualAllowed(1, 0))
        assertTrue(RefreshPolicy.failure(1) in 60_000..72_000L)
        assertTrue(RefreshPolicy.failure(100) in 1_500_000..1_800_000L)
    }

    @Test fun forecastForegroundRefreshes() {
        for (users in listOf(15000, 20000)) {
            val rng = Random(42)
            val starts = IntArray(3600)
            repeat(users) {
                var time = RefreshPolicy.resume(rng)
                while (time < 3600000) {
                    starts[(time / 1000).toInt()]++
                    time += RefreshPolicy.normal(rng)
                }
            }
            println("Forecast users=$users total=${starts.sum()} peak=${starts.maxOrNull()} first120=${starts.take(120).sum()}")
            assertEquals(users, starts.take(120).sum())
            assertTrue(starts.sum() <= users * 4)
            assertTrue(starts.maxOrNull()!! < 250)
        }
    }
}
