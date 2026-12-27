package com.campuslinx.unofficial.portal

/** What a failed HTTP reply from the portal API means for the app. */
enum class PortalHttpFailure {
    /** A real Cloudflare challenge (or mitigation): the connection-check WebView is needed. */
    CLOUDFLARE,

    /** The portal rejected the saved session token: the user has to sign in again. */
    AUTH_LOST,

    /** Any other refusal from the portal: show its message, keep the cached data. */
    REFUSED,
}

/**
 * Decides how to treat a non-2xx reply from the portal API.
 *
 * Only real evidence of a Cloudflare challenge counts as a connection check:
 *  - the `cf-mitigated` header is present (Cloudflare sets it on every challenge), or
 *  - the body is Cloudflare's challenge page ("Just a moment…", `cf-chl`, "Attention Required"…), or
 *  - a 429/503 with an HTML or empty body (edge rate-limit / maintenance page).
 *
 * A reply from the portal itself is never a connection check. In particular the portal answers an
 * expired session with a plain 403 (JSON or its own error page), which used to be mistaken for a
 * Cloudflare challenge and opened the gate WebView by itself, over and over.
 */
internal fun isCloudflareChallengeBody(bodyPrefix: String): Boolean {
    val lower = bodyPrefix.trimStart('\uFEFF', ' ', '\n', '\r', '\t').take(1200).lowercase()
    return lower.contains("just a moment") ||
        lower.contains("cf-chl") ||
        lower.contains("cf_chl") ||
        lower.contains("challenge-platform") ||
        lower.contains("attention required") ||
        lower.contains("checking your browser") ||
        lower.contains("verify you are human")
}

fun classifyPortalHttpFailure(
    code: Int,
    mitigatedHeader: String?,
    bodyPrefix: String,
    hasToken: Boolean,
): PortalHttpFailure {
    if (!mitigatedHeader.isNullOrBlank()) return PortalHttpFailure.CLOUDFLARE

    val head = bodyPrefix.trimStart('\uFEFF', ' ', '\n', '\r', '\t').take(1200)
    if (isCloudflareChallengeBody(head)) return PortalHttpFailure.CLOUDFLARE

    if (code == 429 || code == 503 || code == 403) {
        val looksJson = head.startsWith("{") || head.startsWith("[")
        val looksHtml = head.startsWith("<")
        // An edge block with no JSON body: only 429/503 are treated as Cloudflare when there is no
        // challenge text at all; a 403 without the header or challenge text is a portal reply.
        if (!looksJson && (code == 429 || code == 503) && (looksHtml || head.isEmpty())) {
            return PortalHttpFailure.CLOUDFLARE
        }
    }

    if (hasToken && (code == 401 || code == 403)) return PortalHttpFailure.AUTH_LOST

    return PortalHttpFailure.REFUSED
}
