package com.campuslinx.unofficial.lobby

import java.net.Socket
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.*

/** Every input still has exactly one reply, as in 4.1.0. Keep several in flight on slower links. */
internal fun guestStream(socket:Socket, stopped:()->Boolean, writeInput:()->Unit, readReply:()->Boolean) {
    val running=AtomicBoolean(true)
    val credits=Semaphore(20)
    // Even with a 500 ms round trip, send fresh controls at 20 Hz. Never queue missed ticks.
    val interval=if(socket is CloudGame)50_000_000L else 40_000_000L
    val writer=thread(isDaemon=true,name="Game controls") {
        try {
            while(running.get() && !stopped()){
                credits.acquire()
                if(!running.get() || stopped())break
                val start=System.nanoTime()
                writeInput()
                val left=interval-(System.nanoTime()-start)
                if(left>0)TimeUnit.NANOSECONDS.sleep(left)
            }
        } catch(_:InterruptedException) {
            // Reader ended.
        } catch(_:Exception) {
            if(running.get())runCatching {socket.close()}
        }
    }
    try {
        while(!stopped()){
            if(!readReply())return
            credits.release()
        }
    } finally {
        running.set(false)
        writer.interrupt()
    }
}

internal data class FramePair<T>(val a:T,val b:T,val ratio:Float,val late:Float=0f)

/** Play snapshots against host simulation time. Arrival jitter must not restart interpolation. */
internal class GuestFrames<T:Any> {
    private data class Stamp<T>(val value:T,val time:Double)
    private val queue=ArrayDeque<Stamp<T>>()
    private var cursor=0.0
    private var lastDraw=0L
    private var lastPush=0L
    private var jitter=0.0
    private var cadence=.05

    @Synchronized fun offer(value:T,seconds:Float,now:Long=System.nanoTime()){
        if(!seconds.isFinite())return
        val t=seconds.toDouble()
        val prev=queue.lastOrNull()
        val step=if(prev==null)0.0 else t-prev.time
        if(prev==null || step<0 || step>.75 || now-lastPush>1_000_000_000L){
            queue.clear()
            cursor=t
            lastDraw=0
            jitter=0.0
            cadence=.05
        }else if(step<.00001){
            queue.removeLast()
        }else {
            val gap=(now-lastPush)*1e-9
            jitter=.88*jitter+.12*abs(gap-step).coerceAtMost(.2)
            cadence=.85*cadence+.15*step.coerceIn(.016,.12)
        }
        lastPush=now
        queue.addLast(Stamp(value,t))
        while(queue.size>16)queue.removeFirst()
    }

    @Synchronized fun sample(now:Long=System.nanoTime()):FramePair<T>? {
        val latest=queue.lastOrNull() ?: return null
        val dt=if(lastDraw==0L)0.0 else ((now-lastDraw)*1e-9).coerceIn(0.0,.1)
        lastDraw=now
        val delay=(cadence*1.2+jitter*1.65).coerceIn(.035,.135)
        val lead=latest.time-cursor
        // Catch up after a burst. Briefly slow down before the buffer runs dry.
        val rate=(1.0+5.0*(lead-delay-cadence*.5)).coerceIn(.78,1.25)
        cursor=if(lead>.32)latest.time-delay else cursor+dt*rate
        cursor=cursor.coerceIn(queue.first().time,latest.time)
        while(queue.size>2 && queue[1].time<=cursor)queue.removeFirst()
        val a=queue.first()
        val b=queue.getOrNull(1) ?: a
        val ratio=if(b.time==a.time)1f else ((cursor-a.time)/(b.time-a.time)).toFloat().coerceIn(0f,1f)
        val late=if(cursor==latest.time) (((now-lastPush)*1e-9)-delay).coerceIn(0.0,.12).toFloat() else 0f
        return FramePair(a.value,b.value,ratio,late)
    }
}

internal fun blendAngle(a:Float,b:Float,t:Float):Float {
    val distance=b-a
    return a+atan2(sin(distance),cos(distance))*t
}
