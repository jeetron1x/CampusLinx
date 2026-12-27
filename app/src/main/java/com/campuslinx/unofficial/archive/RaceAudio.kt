package com.campuslinx.unofficial.archive

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.Random
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

// The model-specific engine recordings are credited in assets/fleet/engine-credits.txt.
internal class RaceAudio(private val assets:android.content.res.AssetManager) {
    private fun recording(name:String):FloatArray {
        val raw=assets.open("fleet/$name.pcm").use { it.readBytes() }
        val shorts=java.nio.ByteBuffer.wrap(raw).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return FloatArray(shorts.remaining()) { shorts.get()/32768f }
    }
    private companion object {
        const val RATE=22050
        const val FRAMES=512
    }
    @Volatile private var running=false
    @Volatile private var enabled=false
    @Volatile private var speed=0f       // 0..1 of top speed
    @Volatile private var load=0f        // 0..1 throttle
    @Volatile private var scrub=0f       // 0..1 tyre scrub / brake hiss
    @Volatile private var beepStamp=0
    @Volatile private var beepFreq=600f
    @Volatile private var beepLength=100
    @Volatile private var thumpStamp=0
    @Volatile private var chimeStamp=0
    private var thread:Thread?=null

    fun start() {
        if(running) return
        running=true
        thread=Thread({ loop() },"after-hours-audio").apply { isDaemon=true; start() }
    }

    fun release() {
        running=false;enabled=false
        try { thread?.join(500) } catch(_:InterruptedException) {}
        thread=null
    }

    // Called every frame (cheap volatile writes only).
    fun update(on:Boolean,speedRatio:Float,throttle:Float,scrubAmount:Float) {
        enabled=on
        speed=speedRatio.coerceIn(0f,1.2f)
        load=throttle.coerceIn(0f,1f)
        scrub=scrubAmount.coerceIn(0f,1f)
    }

    fun beep(freq:Float,seconds:Float) {
        beepFreq=freq;beepLength=(seconds*1000).toInt().coerceAtLeast(20);beepStamp++
    }
    fun thump(strength:Float=.7f) {
        if(strength>.2f) thumpStamp++
    }
    fun chime() { chimeStamp++ }

    private fun loop() {
        val pcm=ShortArray(FRAMES)
        val rnd=Random(7)
        val minBuf=AudioTrack.getMinBufferSize(RATE,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT)
        val bufBytes=max(FRAMES*2*6,if(minBuf>0) minBuf*2 else 0)
        var track:AudioTrack?=null
        try {
            track=AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(bufBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            if(track.state!=AudioTrack.STATE_INITIALIZED) { track.release();track=null }
        } catch(_:Throwable) { track=null }
        // Synth state.
        val sounds=List(6) { car -> List(3) { recording("motor${car}_$it") } }
        var model=raceCarStyle
        val tuning=floatArrayOf(.88f,1.04f,.99f,1.31f,1.14f,.91f)
        val cursor=FloatArray(3)
        fun sample(k:Int,rate:Float):Float {
            val a=sounds[model][k]
            val x=cursor[k]
            val i=x.toInt()
            val j=if(i+1==a.size) 0 else i+1
            cursor[k]=if(x+rate>=a.size) x+rate-a.size else x+rate
            return a[i]+(a[j]-a[i])*(x-i)
        }
        var rev=.15f;var gain=0f;var curSpeed=0f;var curLoad=0f;var curScrub=0f
        var nzLp=0f;var rumbleLp=0f
        var beepT=0;var beepDur=0;var beepF=600f;var beepPhase=0f
        var thumpEnv=0f;var thumpF=70f;var thumpPhase=0f
        var chimeT=0;var chimeNote=3;var chimePhase=0f
        var seenBeep=0;var seenThump=0;var seenChime=0
        var active=false
        while(running) {
            // Events requested since the last chunk. Beeps, thumps and the finish chime still sound
            // while the engine is muted (e.g. the chime plays as the car crosses the line and the
            // engine fades out), so they are consumed before deciding whether to render a chunk.
            if(beepStamp!=seenBeep) {
                seenBeep=beepStamp;beepDur=(beepLength*RATE/1000).coerceAtLeast(120);beepT=beepDur;beepF=beepFreq;beepPhase=0f
            }
            if(thumpStamp!=seenThump) {
                seenThump=thumpStamp;thumpEnv=1f;thumpF=58f+rnd.nextFloat()*16f;thumpPhase=0f
            }
            if(chimeStamp!=seenChime) {
                seenChime=chimeStamp;chimeT=0;chimeNote=0;chimePhase=0f
            }
            val quiet=!enabled && beepT==0 && thumpEnv==0f && chimeNote>2 && gain<.002f
            if(quiet) {
                if(active) { active=false;gain=0f }
                if(track!=null) try { if(track.playState==AudioTrack.PLAYSTATE_PLAYING) track.pause() } catch(_:Throwable) {}
                try { Thread.sleep(12) } catch(_:InterruptedException) { break }
                continue
            }
            if(track==null) {
                try { Thread.sleep(40) } catch(_:InterruptedException) { break }
                beepT=0;thumpEnv=0f;chimeNote=3
                continue
            }
            if(!active) {
                try { track.play();active=true } catch(_:Throwable) { try { track.release() } catch(_:Throwable) {};track=null;continue }
            }
            val on=enabled
            // Smooth targets so pitch and gain glide instead of stepping.
            curSpeed+=(speed-curSpeed)*.09f
            curLoad+=(load-curLoad)*.08f
            curScrub+=(scrub-curScrub)*.14f
            gain+=((if(on) 1f else 0f)-gain)*.28f
            val rpm=gearRev(speed*SPEED_LIMIT)
            rev+=(rpm-rev)*.22f
            if(model!=raceCarStyle) { model=raceCarStyle;cursor.fill(0f) }
            val rate=(.60f+rev*1.07f)*tuning[model]
            val high=((rev-.48f)*1.8f).coerceIn(0f,1f)
            val engineAmp=(.39f+.41f*curLoad+.16f*curSpeed)*gain
            val scrubAmp=.2f*curScrub*gain
            var peak=0f
            for(i in 0 until FRAMES) {
                val a=sample(0,rate)
                val b=sample(1,rate*.95f)
                val c=sample(2,rate*when(model) { 0->.85f;5->.73f;else->1.11f })
                val e=(a+(b-a)*(curLoad*rev+rev*.67f).coerceIn(0f,1f))*(1f-high)+high*c
                val n=rnd.nextFloat()*2f-1f
                nzLp+=(n-nzLp)*.22f
                rumbleLp+=(n-rumbleLp)*.035f
                var s=e*engineAmp+(rumbleLp*.5f+nzLp*.08f)*engineAmp
                // Tyre scrub / brake hiss.
                s+=(n-nzLp)*scrubAmp
                // Beep.
                if(beepT>0) {
                    val left=beepT.toFloat()/beepDur
                    val env=if(left>.9f) (1f-left)/.1f else if(left<.15f) left/.15f else 1f
                    beepPhase+=beepF/RATE;if(beepPhase>=1f) beepPhase-=1f
                    s+=sin(beepPhase*6.283185f)*.26f*env
                    beepT--
                }
                // Impact thump.
                if(thumpEnv>.004f) {
                    thumpPhase+=thumpF/RATE;if(thumpPhase>=1f) thumpPhase-=1f
                    s+=sin(thumpPhase*6.283185f)*.5f*thumpEnv*thumpEnv+nzLp*.35f*thumpEnv
                    thumpEnv*=.9992f
                    if(thumpEnv<.004f) thumpEnv=0f
                }
                // Finish chime: three rising notes.
                if(chimeNote in 0..2) {
                    val noteF=when(chimeNote) {0->659f;1->880f;else->1109f}
                    chimePhase+=noteF/RATE;if(chimePhase>=1f) chimePhase-=1f
                    val t=(chimeT%(RATE*.16f))/(RATE*.16f)
                    val env=if(t>.7f) (1f-t)/.3f else 1f
                    s+=(sin(chimePhase*6.283185f)*.6f+sin(chimePhase*12.566f)*.15f)*.22f*env
                    chimeT++
                    if(chimeT>=RATE*.16f) { chimeT=0;chimePhase=0f;chimeNote++ }
                }
                if(s>1f) s=1f else if(s<-1f) s=-1f
                peak=max(peak,abs(s))
                pcm[i]=(s*30000f).toInt().toShort()
            }
            try {
                track.write(pcm,0,FRAMES)
            } catch(_:Throwable) { try { track.release() } catch(_:Throwable) {};track=null;active=false }
        }
        try { track?.stop() } catch(_:Throwable) {}
        try { track?.release() } catch(_:Throwable) {}
    }
}
