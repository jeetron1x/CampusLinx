package com.campuslinx.unofficial.kitchen

import android.app.Activity
import android.app.AlertDialog
import android.graphics.*
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.*
import android.widget.EditText
import android.widget.FrameLayout
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.campuslinx.unofficial.R
import kotlin.math.*

// Kitchen Chaos - Poppy Playtime pass. Landscape GL view with a canvas HUD drawn on top:
// order tickets along the top, left joystick, one large action button whose icon and label change
// (Pick up / Drop / Chop / Serve / Repair), a dash button, and Host / Join / Leave for 1-4 player
// Wi-Fi co-op. Everything is sized in a 360-unit-tall design space so it reads the same on any phone.
class KitchenActivity:Activity() {
    private lateinit var surface:GLSurfaceView
    private lateinit var hud:KitchenHud
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window,false)
        WindowInsetsControllerCompat(window,window.decorView).apply {
            systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        // Note: not apply { assets=assets } - inside apply both names would be the renderer's own property.
        val renderer=KitchenRenderer().also { it.assets=this.assets }
        surface=GLSurfaceView(this).apply { setEGLContextClientVersion(2);preserveEGLContextOnPause=true;setRenderer(renderer) }
        hud=KitchenHud(this,renderer)
        setContentView(FrameLayout(this).apply { addView(surface);addView(hud) })
    }
    override fun onPause() { hud.pause();surface.onPause();super.onPause() }
    override fun onResume() { super.onResume();surface.onResume();hud.resume() }
    override fun onDestroy() { hud.close();super.onDestroy() }
}

private class KitchenHud(private val activity:Activity,private val gl:KitchenRenderer):View(activity) {
    private var session=KitchenSession()
    private var link:KitchenLink?=null
    private var controls=KitchenInput()
    private var active=true
    private var last=0L
    private var scale=1f
    private var w=812f
    private var stick=-1
    private var stamp=0
    private var frame:KitchenFrame?=null
    private var notice=""
    private var noticeUntil=0L
    private var sentResult=false
    private var mommyAwake=false
    private var musicWanted=true
    private val buttons=mutableMapOf<String,RectF>()
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val bold=Typeface.create("sans-serif",Typeface.BOLD)
    private val grey=0xffa3a7ad.toInt()
    private val white=0xfff5f3ee.toInt()
    private val ink=0xff14161a.toInt()
    private val line=0xff474b51.toInt()
    private val accent=0xffffc24a.toInt()
    private val hapticOn=activity.intent.getBooleanExtra("haptic",true)

    // Joystick base (design units).
    private val joyX=88f
    private val joyY=272f
    private val joyR=56f

    // ---- Audio: original synthesised clips in res/raw (kc_*), plus the looping music box BGM ----
    private val attrs=AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private val pool=SoundPool.Builder().setMaxStreams(6).setAudioAttributes(attrs).build()
    private val sPick=pool.load(context,R.raw.kc_pick,1)
    private val sDrop=pool.load(context,R.raw.kc_drop,1)
    private val sChop=pool.load(context,R.raw.kc_chop,1)
    private val sDash=pool.load(context,R.raw.kc_dash,1)
    private val sServe=pool.load(context,R.raw.kc_serve,1)
    private val sOrder=pool.load(context,R.raw.kc_order,1)
    private val sFail=pool.load(context,R.raw.kc_fail,1)
    private val sBump=pool.load(context,R.raw.kc_bump,1)
    private val sTick=pool.load(context,R.raw.kc_tick,1)
    private val sEvent=pool.load(context,R.raw.kc_event,1)
    private val sFire=pool.load(context,R.raw.kc_fire,1)
    private val sEnd=pool.load(context,R.raw.kc_end,1)
    private val sStar=pool.load(context,R.raw.kc_star,1)
    private val sGrowl=pool.load(context,R.raw.kc_growl,1)
    private val sVoice=pool.load(context,R.raw.kc_voice,1)
    private val sSting=pool.load(context,R.raw.kc_sting,1)
    private var bgm=MediaPlayer.create(context,R.raw.kc_bgm)?.apply { isLooping=true;setVolume(.26f,.26f) }
    private var endPlayed=false
    private var lastLungeVoice=0L

    fun close() { link?.close();link=null;pool.release();runCatching { bgm?.release() };bgm=null }
    fun pause() {
        active=false;stick=-1;controls=controls.copy(x=0f,z=0f);link?.command=controls
        runCatching { bgm?.pause() }
    }
    fun resume() { active=true;last=0L;if(musicWanted) runCatching { bgm?.start() };invalidate() }

    private fun sfx(id:Int,vol:Float=.55f,rate:Float=1f) { if(id!=0) pool.play(id,vol,vol,1,0,rate) }
    private fun buzz(kind:Int) { if(hapticOn) performHapticFeedback(kind) }
    private fun notice(s:String) { notice=s;noticeUntil=System.nanoTime()+3_000_000_000L }

    private fun reset(players:Int=1) {
        session.reset(players);last=0L;stamp=0;stick=-1;controls=KitchenInput()
        sentResult=false;endPlayed=false;mommyAwake=false;notice=""
    }
    private fun network(code:String?) {
        link?.close();reset(1)
        val l=KitchenLink(code)
        link=l;l.start()
        // Both ends run a four-slot world so guests can take any free slot; absent chefs are parked.
        session.reset(MAX_PLAYERS)
    }
    private fun join() {
        val field=EditText(activity).apply { hint="IP:port/key";isSingleLine=true }
        AlertDialog.Builder(activity).setTitle("Join a trusted Wi-Fi room")
            .setMessage("Type the invite shown on the host phone. Only game inputs and positions are shared. Traffic is unencrypted.")
            .setView(field).setPositiveButton("Join") { _,_->network(field.text.toString().trim()) }
            .setNegativeButton("Cancel",null).show()
    }

    /** Sound + haptic for each gameplay signal. The kitchen brief: ticks and rings, heavier buzzes for
     *  burns, refusals, stumbles and Mommy. */
    private fun feedback(note:String) {
        when {
            note=="Picked up" -> { sfx(sPick,.50f,1.05f);buzz(HapticFeedbackConstants.VIRTUAL_KEY) }
            note=="Dropped" || note.startsWith("On the board") || note.startsWith("On the stove") || note.startsWith("Dish dropped") -> sfx(sDrop,.50f)
            note.startsWith("Chop ") -> { sfx(sChop,.55f,1f);buzz(HapticFeedbackConstants.VIRTUAL_KEY) }
            note.startsWith("Chopped") -> { sfx(sChop,.60f,.82f);sfx(sTick,.45f,1.2f);buzz(HapticFeedbackConstants.VIRTUAL_KEY) }
            note=="Dash" -> sfx(sDash,.42f)
            note=="Stumble" -> { sfx(sBump,.6f);buzz(HapticFeedbackConstants.LONG_PRESS) }
            note=="Dish ready — SERVE it!" -> { sfx(sTick,.5f,1.1f);sfx(sOrder,.3f,1.3f) }
            note.startsWith("Burnt") -> { sfx(sFail,.6f,.8f);buzz(HapticFeedbackConstants.LONG_PRESS);postDelayed({ buzz(HapticFeedbackConstants.LONG_PRESS) },150) }
            note.startsWith("+") -> { sfx(sServe,.62f);buzz(HapticFeedbackConstants.VIRTUAL_KEY) }
            note.startsWith("Nobody ordered") || note=="Chop it first!" || note=="Already cooked!" || note=="It's burnt!" || note=="Still cooking!" ->
                { sfx(sFail,.42f,1.3f);buzz(HapticFeedbackConstants.VIRTUAL_KEY) }
            note.startsWith("Order lost") -> { sfx(sFail,.5f,.9f);buzz(HapticFeedbackConstants.LONG_PRESS) }
            note.startsWith("New order") -> sfx(sOrder,.42f)
            note.startsWith("Mommy got") -> { sfx(sGrowl,.62f,.9f);buzz(HapticFeedbackConstants.LONG_PRESS) }
            note=="Mommy lunges!" -> {
                sfx(sGrowl,.55f,1.1f)
                val now=System.nanoTime()
                if(now-lastLungeVoice>9_000_000_000L) { lastLungeVoice=now;sfx(sVoice,.55f,1f) }
            }
            note=="POWER CUT! The lights are gone…" -> { sfx(sEvent,.62f,.82f);sfx(sSting,.50f) }
            note.startsWith("FIRE on the stove") -> { sfx(sEvent,.62f,1f);sfx(sFire,.55f) }
            note=="Fire out!" -> { sfx(sServe,.42f,1.25f);buzz(HapticFeedbackConstants.VIRTUAL_KEY) }
            note.startsWith("A RAT!") -> { sfx(sEvent,.62f,1.2f);sfx(sBump,.35f,1.5f) }
            note=="Rat scared off!" -> { sfx(sBump,.55f,1.2f);buzz(HapticFeedbackConstants.VIRTUAL_KEY) }
            note.startsWith("The rat stole") -> { sfx(sFail,.55f,1.1f);buzz(HapticFeedbackConstants.LONG_PRESS) }
            note=="Round over" -> {
                if(!endPlayed) {
                    endPlayed=true;sfx(sEnd,.6f)
                    val stars=frame?.stars ?: 0
                    for(k in 0 until stars) postDelayed({ sfx(sStar,.6f,1f+k*.12f) },380L+k*260L)
                }
            }
        }
    }

    private fun advance(now:Long):KitchenFrame {
        val seconds=if(last==0L) 0.0 else (now-last)/1e9
        last=now
        val net=link
        if(net?.error?.isNotEmpty()==true) {
            val error=net.error;link?.close();link=null;reset(1);notice(error)
        }
        val l=link
        val me=if(l!=null && !l.host) l.me.coerceIn(0,MAX_PLAYERS-1) else 0
        val f:KitchenFrame
        if(l!=null && !l.host) {
            // Guest: send inputs, draw the host's snapshots.
            l.command=controls
            f=l.view(me) ?: session.current.copy(me=me)
        } else {
            val inputs=l?.controls(session.world,controls) ?: listOf(controls)
            val running=session.advance(seconds,inputs)
            f=running.copy(me=0)
            l?.frame=running
        }
        gl.local=me
        gl.frame=f
        frame=f
        if(f.events!=stamp) { stamp=f.events;feedback(f.note) }
        if(f.mommy.active && !mommyAwake) {
            mommyAwake=true;sfx(sGrowl,.50f,.85f)
            if(f.event==EV_NONE) notice("Mommy Long Legs is awake — keep away from her claws!")
        }
        if(!f.mommy.active && !f.roundOver) mommyAwake=false
        if(f.roundOver && f.served>=1 && !sentResult && (l==null || l.host)) {
            sentResult=true
            activity.setResult(Activity.RESULT_OK)
        }
        return f
    }
    private fun restart() {
        session.reset(if(link?.host==true) MAX_PLAYERS else 1)
        endPlayed=false;sentResult=false;mommyAwake=false;stamp=0;stick=-1;controls=KitchenInput();last=0L
    }

    private fun Canvas.text(s:String,x:Float,y:Float,size:Float=12f,c:Int=white,left:Boolean=false) {
        paint.style=Paint.Style.FILL
        paint.textSize=size;paint.color=c;paint.typeface=bold
        paint.textAlign=if(left) Paint.Align.LEFT else Paint.Align.CENTER
        drawText(s,x,y-(paint.ascent()+paint.descent())/2,paint)
    }
    private fun Canvas.key(id:String,s:String,x:Float,y:Float,width:Float,height:Float=29f,selected:Boolean=false) {
        val r=RectF(x,y,x+width,y+height)
        buttons[id]=r
        paint.style=Paint.Style.FILL
        paint.color=if(selected) white else 0xcc121417.toInt()
        drawRoundRect(r,10f,10f,paint)
        paint.style=Paint.Style.STROKE;paint.color=if(selected) white else line;paint.strokeWidth=1.1f
        drawRoundRect(r,10f,10f,paint);paint.style=Paint.Style.FILL
        text(s,r.centerX(),r.centerY(),if(height>42f) 15f else 11.5f,if(selected) ink else white)
    }
    private fun Canvas.pill(x:Float,cy:Float,halfW:Float,h:Float,fill:Int) {
        val r=RectF(x-halfW,cy-h/2,x+halfW,cy+h/2)
        paint.style=Paint.Style.FILL;paint.color=fill;drawRoundRect(r,h/2,h/2,paint)
    }

    // Icons for the action button. kind: 0 pick up, 1 drop, 2 chop, 3 serve, 4 repair.
    private fun Canvas.actionIcon(cx:Float,cy:Float,kind:Int,c:Int) {
        paint.color=c;paint.style=Paint.Style.STROKE;paint.strokeWidth=3.4f
        paint.strokeCap=Paint.Cap.ROUND;paint.strokeJoin=Paint.Join.ROUND
        when(kind) {
            0,1 -> {
                val tray=Path()
                tray.moveTo(cx-15f,cy+2f);tray.lineTo(cx-15f,cy+12f);tray.lineTo(cx+15f,cy+12f);tray.lineTo(cx+15f,cy+2f)
                drawPath(tray,paint)
                if(kind==0) { drawLine(cx,cy+6f,cx,cy-12f,paint);drawLine(cx,cy-12f,cx-7f,cy-5f,paint);drawLine(cx,cy-12f,cx+7f,cy-5f,paint) }
                else { drawLine(cx,cy-13f,cx,cy+4f,paint);drawLine(cx,cy+4f,cx-7f,cy-3f,paint);drawLine(cx,cy+4f,cx+7f,cy-3f,paint) }
            }
            2 -> {   // cleaver: blade + handle, with a chop tick
                paint.style=Paint.Style.FILL
                val blade=Path()
                blade.moveTo(cx-16f,cy-12f);blade.lineTo(cx+2f,cy-12f);blade.lineTo(cx+2f,cy+1f);blade.lineTo(cx-16f,cy+4f);blade.close()
                drawPath(blade,paint)
                paint.style=Paint.Style.STROKE
                drawLine(cx+2f,cy-8f,cx+17f,cy-8f,paint)
                drawLine(cx-13f,cy+10f,cx+6f,cy+10f,paint)
            }
            3 -> {   // service bell with a little ring
                paint.style=Paint.Style.FILL
                val dome=Path()
                dome.moveTo(cx-15f,cy+8f);dome.quadTo(cx-15f,cy-10f,cx,cy-10f);dome.quadTo(cx+15f,cy-10f,cx+15f,cy+8f);dome.close()
                drawPath(dome,paint)
                paint.style=Paint.Style.STROKE
                drawLine(cx-19f,cy+9f,cx+19f,cy+9f,paint)
                drawLine(cx,cy-10f,cx,cy-15f,paint)
                drawArc(RectF(cx+8f,cy-17f,cx+20f,cy-7f),-70f,110f,false,paint)
            }
            else -> {   // flame
                paint.style=Paint.Style.FILL
                val fl=Path()
                fl.moveTo(cx,cy-15f);fl.quadTo(cx+13f,cy-4f,cx+11f,cy+5f);fl.quadTo(cx+8f,cy+13f,cx,cy+13f)
                fl.quadTo(cx-11f,cy+13f,cx-11f,cy+3f);fl.quadTo(cx-11f,cy-5f,cx-4f,cy-8f);fl.quadTo(cx-3f,cy-2f,cx+1f,cy-3f);fl.close()
                drawPath(fl,paint)
            }
        }
        paint.strokeCap=Paint.Cap.BUTT;paint.style=Paint.Style.FILL
    }

    private fun Canvas.star(cx:Float,cy:Float,r:Float,fill:Int,stroke:Int) {
        val p=Path()
        for(i in 0 until 10) {
            val a=-(PI/2).toFloat()+i*PI.toFloat()/5f
            val rr=if(i%2==0) r else r*.45f
            val x=cx+cos(a)*rr;val y=cy+sin(a)*rr
            if(i==0) p.moveTo(x,y) else p.lineTo(x,y)
        }
        p.close()
        paint.style=Paint.Style.FILL;paint.color=fill;drawPath(p,paint)
        paint.style=Paint.Style.STROKE;paint.color=stroke;paint.strokeWidth=1.4f;drawPath(p,paint);paint.style=Paint.Style.FILL
    }

    override fun onDraw(canvas:Canvas) {
        if(!active) return
        val now=System.nanoTime()
        val f=advance(now)
        scale=min(height/360f,width/626f)
        w=width/scale
        val cx=w*.5f
        buttons.clear()
        canvas.save();canvas.scale(scale,scale)
        with(canvas) {
            val net=link
            // ---- Power cut dims the view slightly (HUD stays readable) ----
            if(f.power>0.02f) { paint.style=Paint.Style.FILL;paint.color=(0.30f*f.power*255).toInt().coerceIn(0,255) shl 24;drawRect(0f,0f,w,360f,paint) }

            // ---- Top bar ----
            text("KITCHEN CHAOS",20f,19f,13f,white,true)
            val secs=ceil(f.timeLeft).toInt().coerceAtLeast(0)
            val urgent=f.timeLeft<=30f && !f.roundOver
            text(String.format(java.util.Locale.US,"%d:%02d",secs/60,secs%60),150f,19f,15f,if(urgent) 0xffff5a4a.toInt() else accent,true)
            text("SCORE ${f.score}",208f,19f,12f,white,true)
            if(f.combo>1) text("x${f.combo} COMBO",312f,19f,12f,accent,true)
            text("SERVED ${f.served}",392f,19f,11f,grey,true)
            val fpsText=if(gl.failed) "No 3D view" else if(!gl.ready) "Preparing…" else "${gl.fps.roundToInt()} fps"
            text(fpsText,w-326f,19f,10.5f,grey,true)
            key("exit","Exit",w-66f,5f,56f)
            if(net==null) {
                key("join","Join",w-140f,5f,68f)
                key("host","Host",w-214f,5f,68f)
            } else {
                key("leave","Leave",w-140f,5f,68f)
                val label=when {
                    net.host && net.guestCount==0 -> "Hosting — waiting for players  ·  ${net.invite}"
                    net.host -> "Hosting ${net.guestCount+1}/4  ·  ${net.invite}"
                    net.me<0 -> "Joining…"
                    else -> "Player ${net.me+1} of ${MAX_PLAYERS}"
                }
                text(label,cx,19f,11f,if(net.host && net.guestCount==0) accent else grey)
            }

            // ---- Order tickets with patience bars ----
            val orders=f.orders
            if(orders.isNotEmpty()) {
                val tw=106f;val gap=6f
                val total=orders.size*tw+(orders.size-1)*gap
                var x=cx-total/2f
                val top=38f;val th=44f
                for(o in orders) {
                    paint.style=Paint.Style.FILL
                    paint.color=0xdd14161a.toInt();drawRoundRect(RectF(x,top,x+tw,top+th),9f,9f,paint)
                    val fr=o.fraction
                    val barCol=when { fr>.5f -> 0xff5fd06a.toInt(); fr>.25f -> 0xfff2b134.toInt(); else -> 0xffff4a3a.toInt() }
                    paint.style=Paint.Style.STROKE;paint.color=barCol;paint.strokeWidth=if(fr<=.25f) 1.2f+.8f*(.5f+.5f*sin(f.tick*.5f)) else 1.2f
                    drawRoundRect(RectF(x,top,x+tw,top+th),9f,9f,paint);paint.style=Paint.Style.FILL
                    val chip=ITEM_COLORS[o.kind.coerceIn(0,3)]
                    paint.color=chip;drawRoundRect(RectF(x+7f,top+6f,x+29f,top+28f),6f,6f,paint)
                    // plate glyph inside the chip
                    paint.color=0xfff7efe0.toInt();drawCircle(x+18f,top+17f,7f,paint)
                    paint.color=chip;drawCircle(x+18f,top+17f,4.2f,paint)
                    text(foodName(o.kind),x+35f,top+17f,10.5f,white,true)
                    // patience bar
                    val bx0=x+8f;val bx1=x+tw-8f;val by=top+th-9f
                    paint.color=0xff2c2f35.toInt();drawRoundRect(RectF(bx0,by,bx1,by+4f),2f,2f,paint)
                    paint.color=barCol;drawRoundRect(RectF(bx0,by,bx0+(bx1-bx0)*fr,by+4f),2f,2f,paint)
                    x+=tw+gap
                }
            }

            // ---- Event banner ----
            if(f.event!=EV_NONE) {
                val (label,col)=when(f.event) {
                    EV_POWER -> "POWER CUT  ·  lights out for ${ceil(f.eventLeft).toInt()}s" to 0xff8fa8ff.toInt()
                    EV_FIRE -> "FIRE ON THE STOVE  ·  get to the stove and REPAIR  ·  ${ceil(f.eventLeft).toInt()}s" to 0xffff6a3a.toInt()
                    else -> "RAT  ·  DASH into it to scare it off  ·  ${ceil(f.eventLeft).toInt()}s" to 0xffffd24a.toInt()
                }
                val pulse=if(f.event==EV_FIRE) .55f+.45f*sin(f.tick*.42f) else 1f
                pill(cx,104f,188f,24f,0xdb1a0f0c.toInt())
                paint.style=Paint.Style.STROKE;paint.color=col;paint.strokeWidth=1.6f
                paint.alpha=(120+100*pulse).toInt().coerceIn(0,255)
                drawRoundRect(RectF(cx-188f,92f,cx+188f,116f),12f,12f,paint);paint.alpha=255;paint.style=Paint.Style.FILL
                text(label,cx,104f,11.5f,col)
            }

            // ---- Mommy danger edge glow ----
            if(f.mommy.active && !f.roundOver) {
                val d=hypot(f.chef.x-f.mommy.x,f.chef.z-f.mommy.z)
                if(d<3.0f) {
                    val a=((3.0f-d)/3.0f*.55f*(.6f+.4f*sin(f.tick*.5f))).coerceIn(0f,1f)
                    val edge=26f
                    paint.style=Paint.Style.FILL
                    paint.color=(a*255).toInt().shl(24) or 0xc0180f
                    drawRect(0f,0f,w,edge,paint);drawRect(0f,360f-edge,w,360f,paint)
                    drawRect(0f,edge,edge,360f-edge,paint);drawRect(w-edge,edge,w,360f-edge,paint)
                }
            }

            // ---- Hint / note line ----
            val hint=when {
                now<noticeUntil && notice.isNotEmpty() -> notice
                f.tick<f.noteUntil && f.note.isNotEmpty() -> f.note
                f.roundOver -> "Round over"
                net!=null && net.host && f.chefs.count { it.active }==1 -> "Solo practice — wait for friends to Join or keep cooking"
                f.carrying && f.items.firstOrNull { it.id==f.target }?.stage==COOKED -> "Carrying a dish — take it to the SERVING HATCH"
                f.carrying -> "Carrying — face a counter and DROP  ·  put CHOPPED food on the stove"
                f.targetStation==3 -> "FIRE!  REPAIR three times"
                f.target>=0 -> when {
                    f.items.firstOrNull { it.id==f.target }?.onStation==PREP -> "On the cutting board — CHOP"
                    else -> "Highlighted ingredient — PICK UP"
                }
                else -> "Raw on the floor  →  CHOP on the teal board  →  cook on the stove  →  SERVE at the hatch"
            }
            text(hint,cx,341f,11.5f,if(now<noticeUntil || f.tick<f.noteUntil) accent else grey)

            // ---- Left joystick ----
            paint.style=Paint.Style.FILL;paint.color=0x660c0e11
            drawCircle(joyX,joyY,joyR,paint)
            paint.style=Paint.Style.STROKE;paint.color=0x88d8dadf.toInt();paint.strokeWidth=1.6f
            drawCircle(joyX,joyY,joyR-1f,paint)
            paint.style=Paint.Style.FILL
            val jx=joyX+controls.x*36f;val jy=joyY+controls.z*36f
            paint.color=if(stick>=0) white else 0xb8e6e8ec.toInt()
            drawCircle(jx,jy,24f,paint)
            paint.color=0x55000000;paint.style=Paint.Style.STROKE;paint.strokeWidth=1.4f
            drawCircle(jx,jy,24f,paint);paint.style=Paint.Style.FILL
            buttons["stick"]=RectF(joyX-78f,joyY-78f,joyX+78f,joyY+78f)

            // ---- Action button: icon and label change with what it will do ----
            val ax=w-84f;val ay=258f
            val r=46f
            val act=f.action
            val ready=when(act) { "Chop","Serve","Repair" -> true; "Drop" -> true; else -> f.target>=0 }
            val kind=when(act) { "Drop" -> 1; "Chop" -> 2; "Serve" -> 3; "Repair" -> 4; else -> 0 }
            val hot=act=="Serve"||act=="Repair"||act=="Chop"
            paint.style=Paint.Style.FILL
            paint.color=if(ready) (if(hot) accent else white) else 0xcc15171b.toInt()
            drawCircle(ax,ay,r,paint)
            paint.style=Paint.Style.STROKE
            paint.color=if(ready) white else line;paint.strokeWidth=if(ready) 2.5f else 1.6f
            drawCircle(ax,ay,r-1f,paint)
            paint.style=Paint.Style.FILL
            actionIcon(ax,ay-10f,kind,if(ready) ink else grey)
            text(act.uppercase(java.util.Locale.US),ax,ay+25f,11.5f,if(ready) ink else grey)
            buttons["action"]=RectF(ax-r-6f,ay-r-6f,ax+r+6f,ay+r+6f)

            // ---- Dash button with a recharging ring ----
            val dx=w-176f;val dy=302f;val dr=27f
            val cool=f.chef.dashCool
            val dashReady=cool<=0f && !f.roundOver
            paint.style=Paint.Style.FILL;paint.color=if(dashReady) 0xe61a1d22.toInt() else 0x99101317.toInt()
            drawCircle(dx,dy,dr,paint)
            paint.style=Paint.Style.STROKE;paint.strokeWidth=3f
            paint.color=line;drawCircle(dx,dy,dr+4f,paint)
            val sweep=360f*(1f-cool/DASH_COOLDOWN).coerceIn(0f,1f)
            paint.color=if(dashReady) accent else 0xff8f9399.toInt()
            drawArc(RectF(dx-dr-4f,dy-dr-4f,dx+dr+4f,dy+dr+4f),-90f,sweep,false,paint)
            paint.style=Paint.Style.FILL
            text("DASH",dx,dy,10.5f,if(dashReady) white else grey)
            buttons["dash"]=RectF(dx-dr-5f,dy-dr-5f,dx+dr+5f,dy+dr+5f)

            // ---- Result overlay ----
            if(f.roundOver) {
                paint.style=Paint.Style.FILL;paint.color=0xcc08090b.toInt();drawRect(0f,0f,w,360f,paint)
                val px=cx-170f;val py=70f;val pw=340f;val ph=222f
                paint.color=0xf2181b20.toInt();drawRoundRect(RectF(px,py,px+pw,py+ph),18f,18f,paint)
                paint.style=Paint.Style.STROKE;paint.color=line;paint.strokeWidth=1.4f
                drawRoundRect(RectF(px,py,px+pw,py+ph),18f,18f,paint);paint.style=Paint.Style.FILL
                text("ROUND OVER",cx,py+28f,19f,white)
                for(k in 0..2) {
                    val on=k<f.stars
                    star(cx-56f+k*56f,py+76f,22f,if(on) accent else 0xff2a2d33.toInt(),if(on) 0xffffe08a.toInt() else line)
                }
                text("${f.score} points   ·   ${f.served} dish${if(f.served==1) "" else "es"} served",cx,py+118f,13f,white)
                text(when(f.stars) { 3->"Kitchen legend!";2->"Great shift!";1->"Shift done.";else->"No dishes served — try again!" },cx,py+140f,11.5f,grey)
                val hostOrSolo=net==null || net.host
                if(hostOrSolo) {
                    key("again","Play again",cx-132f,py+164f,128f,40f,true)
                    key("exit2","Exit",cx+4f,py+164f,128f,40f)
                } else {
                    text("Waiting for the host to restart…",cx,py+184f,11.5f,grey)
                }
            }
        }
        canvas.restore();postInvalidateOnAnimation()
    }

    override fun onTouchEvent(e:MotionEvent):Boolean {
        val i=e.actionIndex;val id=e.getPointerId(i)
        when(e.actionMasked) {
            MotionEvent.ACTION_DOWN,MotionEvent.ACTION_POINTER_DOWN -> {
                when(buttons.entries.firstOrNull { it.value.contains(e.getX(i)/scale,e.getY(i)/scale) }?.key) {
                    "stick" -> stick=id
                    "action" -> if(frame?.roundOver!=true) { controls=controls.copy(action=controls.action+1);sfx(sTick,.25f,1.6f) }
                    "dash" -> if(frame?.roundOver!=true) controls=controls.copy(dash=controls.dash+1)
                    "exit","exit2" -> activity.finish()
                    "host" -> network(null)
                    "join" -> join()
                    "leave" -> { link?.close();link=null;reset(1) }
                    "again" -> restart()
                }
            }
            MotionEvent.ACTION_CANCEL,MotionEvent.ACTION_UP,MotionEvent.ACTION_POINTER_UP -> {
                if(stick==id || e.actionMasked==MotionEvent.ACTION_CANCEL) {
                    stick=-1;controls=controls.copy(x=0f,z=0f)
                }
            }
        }
        val index=e.findPointerIndex(stick)
        if(index>=0) {
            val dx=(e.getX(index)/scale-joyX)/40f
            val dz=(e.getY(index)/scale-joyY)/40f
            val length=max(1f,hypot(dx,dz))
            controls=controls.copy(x=dx/length,z=dz/length)
        }
        return true
    }
}
