package com.campuslinx.unofficial.lobby

import org.junit.Assert.*
import org.junit.Test

class LobbyNetTest {
    @Test fun qrRoundTripsBothTransportsAndRejectsWrongGame() {
        for(invite in listOf("192.168.1.47:16233/156231","relay.example.org/"+LobbyNet.token()+"/123456")){
            val info=LobbyQr.payload("SPIRIT_ARENA",invite)
            val pixels=LobbyQr.render(info)
            val read=checkNotNull(LobbyQr.decode(LobbyQr.SIDE,LobbyQr.SIDE,pixels))
            assertEquals(invite,LobbyNet.unpack(read,"SPIRIT_ARENA"))
            assertThrows(IllegalArgumentException::class.java) { LobbyNet.unpack(read,"KITCHEN") }
        }
    }
    @Test fun invalidAddressesAndInvitationsAreRejected() {
        val token=LobbyNet.token()
        for(bad in listOf("127.0.0.1:6050/123456","10.0.0.1:3333/1234",
            "192.168.1.2:65536/123456","192.168.1.2:80/123456","10.0.0.333:2000/452323",
            "https://relay.example.org/$token/123456","relay.example.org/a/123456",
            "8.8.8.8:2048/123456","server.local/$token/123456","relay.example.org/$token/123456\nJOIN")) {
            assertTrue(bad, runCatching { LobbyNet.unpack("CLX1|TEST|$bad","TEST") }.isFailure)
        }
    }
    @Test fun repeatedInternetImagesDecodeAndNeverContainTheHostSecret() {
        repeat(50){
            val room=LobbyNet.token()
            val invite="campuslinx-qr-relay.jeetron1x.workers.dev/$room/123456"
            val payload=LobbyQr.payload("HOSTEL_1",invite)
            val raw=LobbyQr.decode(LobbyQr.SIDE,LobbyQr.SIDE,LobbyQr.render(payload))
            assertEquals("CLX1|HOSTEL_1|$invite",raw)
        }
    }
    @Test fun readsAnInviteInsideALandscapeScreenshot() {
        val text=LobbyQr.payload("RACE_EXPRESS","relay.example.org/"+"ab".repeat(24)+"/123456")
        val img=LobbyQr.render(text)
        val side=LobbyQr.SIDE
        val canvas=IntArray(1920*1080){0xff141414.toInt()}
        for(row in 0 until side) img.copyInto(canvas,(row+135)*1920+330,row*side,(row+1)*side)
        assertEquals(text,LobbyQr.decode(1920,1080,canvas))
        assertNull(LobbyQr.decode(64,64,IntArray(4096)))
        assertEquals(4,LobbyQr.sample(8192,4096))
        assertThrows(IllegalArgumentException::class.java){LobbyQr.sample(0,-1)}
    }
}
