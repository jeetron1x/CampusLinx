package com.campuslinx.unofficial.portal

import java.net.URI

internal object PortalOrigin {
    fun accepts(url: String?, main: Boolean = true): Boolean {
        val uri = runCatching { URI(url ?: return false) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", true) || uri.rawUserInfo != null || uri.port !in setOf(-1, 443)) return false
        return uri.host.equals("soaportals.com", true) ||
            (!main && uri.host.equals("challenges.cloudflare.com", true))
    }
}
