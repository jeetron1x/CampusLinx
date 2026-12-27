package com.campuslinx.unofficial.lobby

import com.campuslinx.unofficial.archive.*
import org.junit.Assert.*
import org.junit.Test
import java.io.*
import java.net.*
import java.util.concurrent.*
import kotlin.concurrent.thread
import kotlin.math.*

class GuestStreamTest {
    @Test fun jitterBurstsDoNotRewindTheGuestClock() {
        val timeline=GuestFrames<Int>()
        var latest=-1f
        var changes=0
        var packet=0
        for(i in 0..360){
            val now=1_000_000_000L+i*16_666_667L
            // Two to three updates occasionally land in the same display refresh.
            while(packet*3+listOf(0,1,3,0,0,5,0,2)[packet%8]<=i) {
                timeline.offer(packet,packet*.05f,now)
                packet++
            }
            val pair=timeline.sample(now)!!
            val x=pair.a+(pair.b-pair.a)*pair.ratio
            assertTrue(x>=latest)
            if(i>60 && x>latest)changes++
            latest=x
        }
        println("Jitter test advanced $changes / 300 display frames")
        assertTrue(changes>=270)
        timeline.offer(0,0f,8_000_000_000L)
        assertEquals(0,timeline.sample(8_000_000_000L)!!.b)
    }

    @Test fun expresswayRendersThroughoutAHalfSecondRoundTrip() {
        val local=InetAddress.getByName("127.0.0.1")
        val delayed=Executors.newSingleThreadScheduledExecutor()
        try {
            LocalRoom(true,test=true,mission=Mission.RACE,express=true).use {host->
                host.start()
                val limit=System.nanoTime()+3_000_000_000
                while(host.invite.isEmpty() && System.nanoTime()<limit)Thread.sleep(5)
                val port=host.invite.substringAfter(':').substringBefore('/').toInt()
                ServerSocket(0,1,local).use {bridge->
                    val code="127.0.0.1:"+bridge.localPort+"/"+host.invite.substringAfterLast('/')
                    LocalRoom(false,code,true,Mission.RACE,true).use {guest->
                        guest.controls=Input(ready=true)
                        guest.start()
                        bridge.soTimeout=3000
                        bridge.accept().use {phone-> Socket(local,port).use {game->
                            fun pipe(a:Socket,b:Socket)=thread(isDaemon=true) {
                                val data=ByteArray(8192)
                                try {
                                    while(true) {
                                        val n=a.getInputStream().read(data)
                                        if(n<0)break
                                        val bytes=data.copyOf(n)
                                        delayed.schedule({runCatching { b.getOutputStream().write(bytes) }; Unit},
                                            250,TimeUnit.MILLISECONDS)
                                    }
                                } catch(_:IOException){}catch(_:RejectedExecutionException){}
                            }
                            phone.tcpNoDelay=true;game.tcpNoDelay=true
                            pipe(phone,game);pipe(game,phone)
                            val intro=System.nanoTime()+4_000_000_000
                            while(host.tick(0f,Input())?.work?.ready!=3 && System.nanoTime()<intro)Thread.sleep(10)
                            assertEquals(3,host.frame!!.work!!.ready)
                            val go=Input(action=1)
                            repeat(34){host.tick(.1f,go)}
                            val view=StreetFrames()
                            val start=System.nanoTime()
                            var old:Scene?=null
                            var changes=0
                            var replies=0
                            var lastClock=-1f
                            var moved=0
                            var distance=0f
                            for(i in 0..180){
                                val target=start+i*16_666_667L
                                val wait=target-System.nanoTime()
                                if(wait>0)TimeUnit.NANOSECONDS.sleep(wait)
                                host.tick(1/60f,go)
                                val frame=guest.frame ?:continue
                                val now=System.nanoTime()
                                val rendered=view.sample(frame,guest.samples.sample(now),guest.me,guest.controls,now)
                                val travel=rendered.players.first {it.id==guest.me}.travel
                                if(i>60) {
                                    if(travel>distance)moved++
                                    if(old!==frame)replies++
                                    if(rendered.clock>lastClock)changes++
                                }
                                distance=travel
                                lastClock=rendered.clock
                                old=frame
                            }
                            println("500ms RTT, 2 seconds: $replies distinct host replies, $changes/120 clock changes, $moved/120 forward car movements")
                            assertEquals("",guest.error)
                            assertTrue("only $replies replies",replies>=30)
                            assertTrue("only $changes display changes",changes>=100)
                            assertTrue("only $moved position updates",moved>=100)
                        }}
                    }
                }
            }
        } finally {delayed.shutdownNow()}
    }
}
