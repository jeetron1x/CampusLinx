package com.campuslinx.unofficial.coop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CoopQrTest {

    @Test fun friendQrTextRoundTrips() {
        val text = CoopQr.friendText("ABCD2345")
        assertEquals("campuslinx:friend:ABCD2345", text)
        assertEquals("ABCD2345", CoopQr.parseFriend(text))
    }

    @Test fun inviteQrTextRoundTrips() {
        val text = CoopQr.inviteText("WXYZ6789")
        assertEquals("campuslinx:party:WXYZ6789", text)
        assertEquals("WXYZ6789", CoopQr.parseInvite(text))
    }

    @Test fun friendParseAcceptsPlainCodesAndMessyText() {
        assertEquals("ABCD2345", CoopQr.parseFriend("ABCD2345"))
        assertEquals("ABCD2345", CoopQr.parseFriend("  campuslinx:friend:abcd2345 "))
        assertEquals("ABCD2345", CoopQr.parseFriend("campuslinx:friend:ABCD-2345"))
    }

    @Test fun friendParseRejectsInvitesAndJunk() {
        assertNull(CoopQr.parseFriend(CoopQr.inviteText("WXYZ6789")))
        assertNull(CoopQr.parseFriend("https://example.com/abcd2345"))
        assertNull(CoopQr.parseFriend("ABCD234"))
        assertNull(CoopQr.parseFriend("ABCD2340")) // 0 is not in the code alphabet
        assertNull(CoopQr.parseFriend(""))
    }

    @Test fun inviteParseNeedsTheInvitePrefix() {
        assertNull(CoopQr.parseInvite(CoopQr.friendText("ABCD2345")))
        assertNull(CoopQr.parseInvite("ABCD2345"))
        assertNull(CoopQr.parseInvite("campuslinx:party:SHORT"))
        assertEquals("ABCD2345", CoopQr.parseInvite("campuslinx:party:ABCD2345"))
    }
}
