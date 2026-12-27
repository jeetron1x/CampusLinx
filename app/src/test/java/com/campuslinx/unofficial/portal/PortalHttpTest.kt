package com.campuslinx.unofficial.portal

import org.junit.Assert.assertEquals
import org.junit.Test

class PortalHttpTest {

    private val challengeHtml =
        "<!DOCTYPE html><html lang=\"en-US\"><head><title>Just a moment...</title></head><body>cf_chl_opt</body></html>"

    @Test fun cloudflareHeaderAloneIsAChallenge() {
        assertEquals(
            PortalHttpFailure.CLOUDFLARE,
            classifyPortalHttpFailure(403, "challenge", "anything", hasToken = true),
        )
        assertEquals(
            PortalHttpFailure.CLOUDFLARE,
            classifyPortalHttpFailure(403, "challenge", "", hasToken = false),
        )
    }

    @Test fun challengePageBodyIsCloudflareEvenWithoutHeader() {
        assertEquals(
            PortalHttpFailure.CLOUDFLARE,
            classifyPortalHttpFailure(403, null, challengeHtml, hasToken = true),
        )
        assertEquals(
            PortalHttpFailure.CLOUDFLARE,
            classifyPortalHttpFailure(503, null, "  <html><title>Just a moment...</title></html>", hasToken = false),
        )
    }

    @Test fun portalJson403WithSessionIsAuthLostNotGate() {
        // What the portal returns for an expired token: a JSON 403 from the portal backend.
        val body = "{\"status\":{\"responseStatus\":\"Failed\",\"errors\":[\"Forbidden\"]},\"statusCode\":403}"
        assertEquals(
            PortalHttpFailure.AUTH_LOST,
            classifyPortalHttpFailure(403, null, body, hasToken = true),
        )
    }

    @Test fun portalPlain403WithSessionIsAuthLostNotGate() {
        assertEquals(PortalHttpFailure.AUTH_LOST, classifyPortalHttpFailure(403, null, "Forbidden", hasToken = true))
        assertEquals(PortalHttpFailure.AUTH_LOST, classifyPortalHttpFailure(403, null, "", hasToken = true))
        assertEquals(PortalHttpFailure.AUTH_LOST, classifyPortalHttpFailure(401, null, "{}", hasToken = true))
    }

    @Test fun portalJson403WithoutSessionIsRefused() {
        // Login calls have no token: a portal refusal must show the message, not open the gate.
        val body = "{\"status\":{\"responseStatus\":\"Failed\",\"errors\":[\"Invalid captcha\"]}}"
        assertEquals(PortalHttpFailure.REFUSED, classifyPortalHttpFailure(403, null, body, hasToken = false))
        assertEquals(PortalHttpFailure.REFUSED, classifyPortalHttpFailure(401, null, body, hasToken = false))
    }

    @Test fun portalJson429And503AreNotCloudflare() {
        val body = "{\"message\":\"Too many requests\"}"
        assertEquals(PortalHttpFailure.REFUSED, classifyPortalHttpFailure(429, null, body, hasToken = true))
        assertEquals(PortalHttpFailure.REFUSED, classifyPortalHttpFailure(503, null, body, hasToken = false))
    }

    @Test fun html503FromEdgeIsCloudflare() {
        assertEquals(
            PortalHttpFailure.CLOUDFLARE,
            classifyPortalHttpFailure(503, null, "<html><body>Service temporarily unavailable</body></html>", hasToken = true),
        )
        assertEquals(PortalHttpFailure.CLOUDFLARE, classifyPortalHttpFailure(429, null, "", hasToken = false))
    }

    @Test fun ordinaryErrorsAreRefused() {
        assertEquals(PortalHttpFailure.REFUSED, classifyPortalHttpFailure(400, null, "{\"error\":\"bad request\"}", hasToken = true))
        assertEquals(PortalHttpFailure.REFUSED, classifyPortalHttpFailure(404, null, "<html>Not found</html>", hasToken = false))
        assertEquals(PortalHttpFailure.REFUSED, classifyPortalHttpFailure(500, null, "", hasToken = true))
    }

    @Test fun leadingWhitespaceAndBomDoNotHideJson() {
        assertEquals(
            PortalHttpFailure.AUTH_LOST,
            classifyPortalHttpFailure(403, null, "\uFEFF  \n {\"status\":403}", hasToken = true),
        )
        assertEquals(
            PortalHttpFailure.CLOUDFLARE,
            classifyPortalHttpFailure(403, null, "\n\t <!doctype html><title>Just a moment...</title>", hasToken = true),
        )
    }

    @Test fun detectsChallengeBodyHelper() {
        org.junit.Assert.assertTrue(isCloudflareChallengeBody(challengeHtml))
        org.junit.Assert.assertTrue(isCloudflareChallengeBody("  <html><title>Verify you are human</title></html>"))
        org.junit.Assert.assertFalse(isCloudflareChallengeBody("{\"message\":\"Too many requests\"}"))
        org.junit.Assert.assertFalse(isCloudflareChallengeBody("<html><body>Service temporarily unavailable</body></html>"))
    }
}
