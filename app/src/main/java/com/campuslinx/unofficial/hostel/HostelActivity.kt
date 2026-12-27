package com.campuslinx.unofficial.hostel

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.*
import android.media.SoundPool
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.*
import android.widget.EditText
import android.widget.FrameLayout
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.WindowInsetsCompat
import com.campuslinx.unofficial.R
import com.campuslinx.unofficial.physics.Touch
import kotlin.math.*

class HostelActivity:Activity() {
    private lateinit var surface:GLSurfaceView
    private lateinit var hud:TrialsHud
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window,false)
        WindowInsetsControllerCompat(window,window.decorView).apply {
            systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        val renderer=ArenaRenderer(assets)
        surface=GLSurfaceView(this).apply { setEGLContextClientVersion(2);preserveEGLContextOnPause=true;setRenderer(renderer) }
        hud=TrialsHud(this,renderer)
        setContentView(FrameLayout(this).apply {addView(surface);addView(hud)})
    }
    override fun onPause(){ hud.pause();surface.onPause();super.onPause() }
    override fun onResume(){super.onResume();surface.onResume();hud.resume()}
    override fun onDestroy(){hud.release();super.onDestroy()}
    @Deprecated("Game navigation")
    override fun onBackPressed(){hud.back()}
}
private class TrialsHud(val activity:Activity,val renderer:ArenaRenderer):View(activity) {
    private val world=Trials(kotlin.random.Random.nextInt(16))
    private var link:TrialsLink?=null
    private var pad=Touch()
    private var stick=-1
    private var held=-1
    private var paused=false
    private var choosing=false
    private var active=true
    private var last=0L
    private var acc=0.0
    private var event=0
    private var audio=true
    private var scale=1f
    private var widthDp=800f
    private val buttons=linkedMapOf<String,RectF>()
    private val ink=Paint(Paint.ANTI_ALIAS_FLAG)
    private val font=Typeface.create("sans-serif",Typeface.BOLD)
    private val black=Color.BLACK
    private val white=Color.WHITE
    private val shade=0xc9000000.toInt()
    private val edge=0x74ffffff
    private val dim=0xffc4c4c4.toInt()
    private val pool=SoundPool.Builder().setMaxStreams(5).build()
    private val effects=listOf(R.raw.game_pass,R.raw.game_impact,R.raw.game_surge,R.raw.game_lock,R.raw.archive_step)
        .map {pool.load(context,it,1)}
    private var foot=0
    private var notice=""
    private var until=0L
    private val guest get()=link?.host==false
    private fun clearPad(){ stick=-1;held=-1;pad=Touch(use=pad.use);link?.command=pad }
    private fun message(s:String){notice=s;until=System.nanoTime()+3000000000L}
    fun pause(){active=false;clearPad();if(world.phase==Phase.LIVE && link==null) paused=true}
    fun resume(){active=true;last=0;invalidate()}
    fun release(){link?.close();pool.release()}
    private fun lobby(){
        clearPad();paused=false;choosing=false
        if(guest) {link?.close();link=null}
        world.lobby()
    }
    fun back(){
        when {
            choosing->choosing=false
            renderer.frame?.mode==Phase.LOBBY->activity.finish()
            paused->paused=false
            else->{clearPad();paused=true}
        }
    }
    private fun join() {
        val field=EditText(context).apply { hint="IP:port/code";isSingleLine=true }
        AlertDialog.Builder(activity).setTitle("Join Hostel 1")
            .setMessage("Trusted local Wi-Fi only. Game traffic is unencrypted.")
            .setView(field).setNegativeButton("Cancel",null)
            .setPositiveButton("Join") {_,_->link=TrialsLink(field.text.toString().trim()).also {it.start()} }.show()
    }
    private fun tick(now:Long):MatchFrame {
        val elapsed=if(last>0) min(.15,(now-last)/1e9) else 0.0
        last=now
        if(link?.error?.isNotBlank()==true){
            val msg=link!!.error;link?.close();link=null;lobby();message(msg)
        }
        val room=link
        val f=if(guest && room!=null) {
            room.command=pad
            room.smooth() ?: world.snapshot()
        } else {
            val scene=if(world.phase==Phase.LOBBY) 0 else world.round.asset
            if(renderer.ready==scene && (!paused || room!=null)) {
                acc+=elapsed*60
                while(acc>=1) {
                    world.step(List(MAX_PLAYERS){ if(it==0) pad else room?.playerInput(it) })
                    acc-=1
                }
            }
            world.snapshot().also {
                room?.accepting=it.mode==Phase.LOBBY
                room?.frame=it
            }
        }
        if(guest && (f.mode==Phase.READY || f.mode==Phase.LOBBY) && renderer.frame?.mode!=f.mode) {
            clearPad();paused=false
        }
        val me=room?.me?.coerceIn(0,MAX_PLAYERS-1) ?: 0
        renderer.me=me;renderer.frame=f
        if(f.mode==Phase.FINISH && f.winner==me && !activity.intent.getBooleanExtra("trial",false))
            activity.setResult(Activity.RESULT_OK,Intent().putExtra("mission","NIGHT"))
        if(f.mode !in listOf(Phase.LOBBY,Phase.READY,Phase.LIVE) || f.players[me].outOfPlay) clearPad()
        if(event!=f.event) {
            event=f.event
            if(audio && f.cue in 1..4) pool.play(effects[f.cue-1],.52f,.52f,1,0,if(f.cue==3) .83f else 1.14f)
            if(activity.intent.getBooleanExtra("haptic",true)) performHapticFeedback(
                if(f.cue==3) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.VIRTUAL_KEY)
        }
        val step=(f.players[me].stride/3.14f).toInt()
        if(audio && step!=foot && f.mode==Phase.LIVE) pool.play(effects[4],.135f,.135f,0,0,1.11f)
        foot=step
        return f
    }
    private fun Canvas.panel(x:Float,y:Float,w:Float,h:Float,c:Int=shade,r:Float=10f) {
        ink.color=c;drawRoundRect(x,y,x+w,y+h,r,r,ink)
    }
    private fun Canvas.txt(text:String,x:Float,y:Float,sz:Float=13f,color:Int=white,left:Boolean=false) {
        ink.color=color;ink.typeface=font;ink.textSize=sz
        ink.textAlign=if(left) Paint.Align.LEFT else Paint.Align.CENTER
        drawText(text,x,y-(ink.ascent()+ink.descent())/2,ink)
    }
    private fun Canvas.button(id:String,label:String,x:Float,y:Float,w:Float,h:Float=42f,on:Boolean=false) {
        val r=RectF(x,y,x+w,y+h);buttons[id]=r
        panel(x,y,w,h,if(on) white else shade)
        ink.color=edge;ink.style=Paint.Style.STROKE;ink.strokeWidth=1f
        drawRoundRect(r,10f,10f,ink);ink.style=Paint.Style.FILL
        txt(label,r.centerX(),r.centerY(),if(h>52) 16f else 13f,if(on) black else white)
    }
    private fun Canvas.joystick() {
        val x=101f;val y=271f
        ink.color=shade;drawCircle(x,y,57f,ink)
        ink.color=white;drawCircle(x+pad.x*39,y-pad.z*39,20f,ink)
        buttons["stick"]=RectF(x-62,y-62,x+62,y+62)
    }
    private fun Canvas.tags(f:MatchFrame) {
        val frame=renderer.heads
        if(frame.scene!=f.scene) return
        val lobby=f.mode==Phase.LOBBY
        val anchors=frame.anchors.filter { if(it.id==CPU_ID) f.soloTug() else f.players[it.id].playing }
        val boxes=placeTags(anchors,widthDp,height/scale,renderer.me,lobby)
        for(b in boxes) {
            if(abs(b.x-b.headX)<2f && abs(b.y+13f-b.headY)<2f) continue
            ink.strokeWidth=.9f;ink.color=0x99ffffff.toInt()
            drawLine(b.x,b.y+7f,b.headX,b.headY,ink)
        }
        for(b in boxes) {
            val local=b.id==renderer.me
            val player=f.players.getOrNull(b.id)
            val text=player?.tag ?: "CPU"
            val fg=if(local) black else white
            panel(b.x-14.5f,b.y-8f,29f,16f,if(local) white else 0xe6070707.toInt(),5f)
            txt(text,b.x,b.y,10.5f,fg)
            if(f.scene==2) {
                val stripe=if(player?.side==1) 0xff59bc92.toInt() else 0xffff756d.toInt()
                panel(b.x-9f,b.y+6.5f,18f,2.5f,stripe,1f)
            }
        }
    }
    private fun Canvas.tugScore(f:MatchFrame,p:Runner) {
        val cx=widthDp/2
        val playing=p.playing
        val left=if(playing && p.side==1) "YOU" else "GREEN"
        val right=when {
            f.soloTug()->"CPU"
            playing && p.side==-1->"YOU"
            else->"RED"
        }
        panel(cx-134,11f,268f,56f)
        txt("$left   ${f.sideSize(1)}",cx-80,27f,12f,0xff8ddbbc.toInt())
        txt("VS",cx,27f,10f,dim)
        txt("${if(f.soloTug()) 1 else f.sideSize(-1)}   $right",cx+80,27f,12f,0xffff918a.toInt())
        panel(cx-123,43f,246f,5f,edge)
        panel(cx-5-f.tension*28,36f,10f,18f,white)
    }
    private fun Canvas.lobby(f:MatchFrame) {
        val w=widthDp
        ink.shader=LinearGradient(0f,0f,w*.71f,0f,intArrayOf(black,0xca000000.toInt(),Color.TRANSPARENT),
            floatArrayOf(0f,.53f,1f),Shader.TileMode.CLAMP)
        drawRect(0f,0f,w,360f,ink);ink.shader=null
        if(!choosing) tags(f)
        txt("BOYS HOSTEL  1     /     LOBBY",32f,31f,12f,dim,true)
        txt("SQUID GAMES",30f,76f,38f,white,true)
        val net=link
        txt(when { guest -> if(net?.me==-1) "Connecting…" else "Waiting for host"
            net!=null -> net.invite
            else->"Five rounds   /   Solo or 2–15 on Wi-Fi" },32f,112f,14f,white,true)
        if(!guest) {
            button("start","Start tournament",32f,137f,164f,45f,true)
            button("practice","Practice",205f,137f,97f,45f)
        }
        joystick()
        if(net==null) {
            button("host","Host",182f,234f,74f)
            button("join","Join",265f,234f,74f)
            txt("Trusted local Wi-Fi only",182f,295f,11f,dim,true)
        } else {
            txt("${f.players.count { it.active }} / 15    •    You are P${renderer.me+1}",195f,230f,left=true)
            button("leave","Leave room",191f,253f,126f)
        }
        button("exit","Exit",w-88,15f,66f)
        if(choosing) {
            buttons.clear()
            drawColor(0xac000000.toInt())
            val cx=w/2
            panel(cx-175,15f,350f,330f,black)
            txt("Practice a round",cx-150,45f,19f,left=true)
            button("cancel","Back",cx+82,28f,70f,33f)
            for(r in Round.entries) button("r${r.ordinal}","0${r.ordinal+1}     ${r.title}",cx-150,75f+51*r.ordinal,300f,43f)
        }
    }
    private fun Canvas.live(f:MatchFrame) {
        val p=f.players[renderer.me]
        val w=widthDp;val cx=w/2
        tags(f)
        panel(23f,12f,178f,46f)
        txt(if(f.practice) "PRACTICE" else "ROUND  ${f.game.ordinal+1} / 5",36f,25f,10f,dim,true)
        txt(f.game.title,36f,43f,14f,white,true)
        button("pause","II",w-68,12f,45f)
        panel(w-151,12f,73f,42f)
        txt("${max(0,ceil(f.game.limit-f.t).toInt())} s",w-115,33f,15f)
        if(link!=null) {
            panel(23f,61f,154f,29f)
            txt("${p.tag}    /    ${if(p.outOfPlay) "Spectating" else "${f.remaining()} left"}",100f,75f,12f)
        }
        if(f.game==Round.TUG) tugScore(f,p)
        if(f.mode==Phase.READY) {
            panel(cx-202,267f,404f,63f)
            txt(ceil(f.countdown).toInt().toString(),cx-171,299f,33f)
            txt(f.game.tip,cx+21,299f,12f)
            return
        }
        if(p.outOfPlay || !p.active) {
            if(f.game==Round.TUG) return
            panel(cx-124,12f,248f,41f)
            txt("Spectating   /   ${f.remaining()} still in",cx,32f)
            return
        }
        if(p.done) {
            panel(cx-151,14f,302f,37f)
            txt("Qualified   /   Waiting for others",cx,32f)
            return
        }
        fun banner(s:String,c:Int=shade) {
            panel(cx-104,12f,208f,41f,c)
            txt(s,cx,32f,16f)
        }
        when(f.game) {
            Round.LIGHT -> {
                val lamp=light(f.t)
                banner(listOf("RUN","SLOW DOWN","FREEZE")[lamp],listOf(0xff176343,0xff925000,0xffb21d22)[lamp].toInt())
                joystick()
                button("hold","Run",w-155,254f,120f,70f,held>=0)
                panel(cx-70,56f,140f,28f)
                txt("${max(0,ceil(20.5f-p.z).toInt())} m to finish",cx,70f,12f)
            }
            Round.ROPE -> {
                val eta=ropeETA(f.t)
                val gap=p.z in .55f..1.95f
                banner(if(gap) "JUMP GAP" else if(eta<.52f) "JUMP ROPE" else "Sweep   ${ceil(eta*10).toInt()/10f} s")
                button("hold","Run",37f,248f,122f,74f,held>=0)
                button("tap","Jump",w-159,248f,122f,74f,gap || eta<.53f)
            }
            Round.MINGLE -> {
                joystick()
                button("tap",if(p.boost>0) "Wait" else "Dash",w-153,255f,118f,64f)
                if(f.moving()) banner("Spin   /   ${f.wave+1} of 3")
                else {
                    val mx=w-88f;val my=151f
                    ink.color=shade
                    drawCircle(mx,my,63f,ink)
                    for(i in 0..3) {
                        val count=f.occupants(i)+f.players.count { it.active && !it.outOfPlay && it.choice==i }
                        val full=count>=f.number
                        val dx=mx+gateX(i)*2.94f;val dy=my+gateZ(i)*2.94f
                        ink.color=if(full) edge else white
                        drawCircle(dx,dy,13f,ink)
                        txt(if(full) "×" else count.toString(),dx,dy,13f,if(full) white else black)
                        val pin=renderer.pins.firstOrNull { it.id==i } ?: continue
                        val x=pin.x*w;val y=pin.y*360
                        if(x !in 52f..(w-161) || y !in 70f..282f || (x<173 && y>196)) continue
                        panel(x-26,y-13,52f,26f,black)
                        txt(if(full) "Full" else "$count in",x,y)
                    }
                    ink.color=0xffffcd54.toInt()
                    drawCircle(mx+p.x*2.94f,my+p.z*2.94f,4f,ink)
                    panel(cx-156,309f,312f,36f,black)
                    txt("Group of ${f.number}    /    Fill the circle    /    ${ceil(12-(f.t-f.wave*12)).toInt()} s",cx,327f)
                }
            }
            Round.TUG -> {
                button("hold","Brace",35f,250f,121f,70f,held>=0)
                button("tap","Pull",w-156,250f,121f,70f,beat(f.t)<.185f)
                panel(cx-124,260f,248f,61f)
                txt(if(f.t<f.noteUntil) f.note else "Pull in the white band",cx,278f,13f)
                panel(cx-100,301f,200f,3f,edge)
                panel(cx-41f,298f,82f,9f,white)
                val pos=cx+((f.t+.44f)%.88f-.44f)*227f
                panel(pos-3,292f,6f,20f,0xffffac46.toInt())
            }
            Round.CLIMB -> {
                banner("Tile ${p.square+1}   /   42")
                val n=meter(f.t)
                val dest=min(LAST,p.square+n)
                val info=when {
                    p.target!=p.square -> f.note
                    dest in ladders->"Ladder ahead"
                    dest in slides->"Slide ahead"
                    else->"Tap to advance"
                }
                panel(cx-127,279f,254f,68f)
                txt(info,cx,295f)
                for(i in 1..6) {
                    val x=cx+(i-3.5f)*37
                    val lit=i==n && p.target==p.square
                    panel(x-15,309f,30f,28f,if(lit) white else shade,6f)
                    txt(i.toString(),x,323f,14f,if(lit) black else white)
                }
                button("tap",if(p.target==p.square) "Step" else "Moving",w-150,254f,117f,66f,p.square==p.target)
            }
        }
    }
    private fun Canvas.dialog(f:MatchFrame) {
        val cx=widthDp/2
        drawColor(0x79000000)
        panel(cx-188,70f,376f,220f,black,17f)
        val title=when {
            paused->if(link==null) "Paused" else "Team still playing"
            f.mode==Phase.FAILED->"Eliminated"
            f.mode==Phase.FINISH->if(f.winner==renderer.me) "You won" else "P${f.winner+1} wins"
            f.players[renderer.me].outOfPlay->"Eliminated"
            else->"Qualified"
        }
        txt(title,cx,117f,27f)
        txt(when {
            paused->f.game.tip
            f.mode==Phase.FAILED->f.note
            f.mode==Phase.FINISH->"Hostel 1   /   Tournament complete"
            else->"${f.remaining()} qualified"
        },cx,160f,13f,dim)
        if(paused) {
            button("audio",if(audio) "Sound on" else "Muted",cx-56,180f,112f,36f)
            button("resume","Resume",cx-158,233f,149f,41f,true)
        } else if(!guest || f.mode==Phase.FINISH) {
            val label=when {
                f.mode==Phase.FAILED -> if(link!=null && !f.practice) "New tournament" else "Retry round"
                f.practice -> "Replay"
                f.mode==Phase.FINISH -> "Return to campus"
                else -> "Next round"
            }
            button("next",label,cx-158,216f,149f,46f,true)
        } else txt("Waiting for host",cx-83,238f,13f)
        button("lobby",if(guest) "Leave" else "Lobby",cx+9,if(paused) 233f else 216f,149f,if(paused)41f else 46f)
    }
    override fun onDraw(canvas:Canvas) {
        if(!active)return
        val now=System.nanoTime()
        val f=tick(now)
        scale=min(width/660f,height/360f);widthDp=width/scale
        canvas.save();canvas.scale(scale,scale)
        buttons.clear()
        with(canvas) {
            when {
                renderer.failed || renderer.ready!=f.scene -> {
                    drawColor(black)
                    txt(if(renderer.failed) "Arena unavailable" else "Loading ${if(f.scene==0) "lobby" else f.game.title}…",widthDp/2,178f,18f)
                    button("exit","Exit",widthDp-92,16f,66f)
                }
                paused -> dialog(f)
                f.mode==Phase.LOBBY -> lobby(f)
                f.mode==Phase.READY || f.mode==Phase.LIVE -> live(f)
                else -> dialog(f)
            }
            if(now<until) {panel(widthDp/2-137,308f,274f,39f);txt(notice,widthDp/2,327f)}
        }
        canvas.restore();postInvalidateOnAnimation()
    }
    override fun onTouchEvent(e:MotionEvent):Boolean {
        val i=e.actionIndex;val id=e.getPointerId(i)
        when(e.actionMasked){
            MotionEvent.ACTION_CANCEL->clearPad()
            MotionEvent.ACTION_DOWN,MotionEvent.ACTION_POINTER_DOWN->{
                val key=buttons.entries.firstOrNull { it.value.contains(e.getX(i)/scale,e.getY(i)/scale) }?.key
                when(key){
                    "exit"->activity.finish()
                    "start"->{link?.accepting=false;clearPad();world.start(Round.LIGHT,false)}
                    "practice"->{clearPad();choosing=true}
                    "cancel"->choosing=false
                    "host"->link=TrialsLink().also { it.start() }
                    "join"->join()
                    "leave"->{link?.close();link=null;lobby()}
                    "stick"->stick=id
                    "hold"->{held=id;pad=pad.copy(toss=1)}
                    "tap"->pad=pad.copy(use=pad.use+1)
                    "audio"->audio=!audio
                    "pause"->{clearPad();paused=true}
                    "resume"->paused=false
                    "lobby"->lobby()
                    "next"->{
                        clearPad()
                        when {
                            world.phase==Phase.FAILED && link!=null && !world.practice->world.start(Round.LIGHT,false)
                            world.phase==Phase.FAILED || world.practice->world.start(world.round,world.practice)
                            renderer.frame?.mode==Phase.FINISH->activity.finish()
                            else->world.next()
                        }
                    }
                    else->key?.removePrefix("r")?.toIntOrNull()?.takeIf { it in Round.entries.indices }?.let {
                        link?.accepting=false;choosing=false;clearPad();world.start(Round.entries[it],true)
                    }
                }
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_POINTER_UP->{
                if(id==stick){stick=-1;pad=pad.copy(x=0f,z=0f)}
                if(id==held){held=-1;pad=pad.copy(toss=0)}
            }
        }
        val k=e.findPointerIndex(stick)
        if(k>=0) {
            val x=(e.getX(k)/scale-101)/39;val z=(271-e.getY(k)/scale)/39;val n=max(1f,hypot(x,z))
            pad=pad.copy(x=x/n,z=z/n)
        }
        return true
    }
}
