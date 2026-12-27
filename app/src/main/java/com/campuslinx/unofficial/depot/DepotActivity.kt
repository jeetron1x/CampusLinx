package com.campuslinx.unofficial.depot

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

class DepotActivity:Activity() {
    private lateinit var surface:GLSurfaceView
    private lateinit var hud:DepotHud
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window,false)
        WindowInsetsControllerCompat(window,window.decorView).apply {
            systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        val renderer=DepotRenderer(assets)
        surface=GLSurfaceView(this).apply { setEGLContextClientVersion(2);preserveEGLContextOnPause=true;setRenderer(renderer) }
        hud=DepotHud(this,renderer)
        setContentView(FrameLayout(this).apply {addView(surface);addView(hud)})
    }
    override fun onPause(){ hud.pause();surface.onPause();super.onPause() }
    override fun onResume(){super.onResume();surface.onResume();hud.resume()}
    override fun onDestroy(){hud.release();super.onDestroy()}
    @Deprecated("Game navigation")
    override fun onBackPressed(){hud.back()}
}
private class DepotHud(val activity:Activity,val renderer:DepotRenderer):View(activity) {
    private val map=Layout(activity.assets.open("depot/maze.txt").bufferedReader().use {it.readLines()})
    private val world=LastTrain(map,kotlin.random.Random.nextInt(100))
    private var link:DepotLink?=null
    private var stick=-1;private var look=-1;private var held=-1;private var sprint=-1
    private var lx=0f;private var ly=0f;private var yaw=0f;private var pitch=0f
    private var pad=Touch();private var digit=0
    private var paused=false;private var active=true;private var audio=true
    private var last=0L;private var acc=0.0
    private var scale=1f;private var widthDp=800f
    private val buttons=linkedMapOf<String,RectF>()
    private val ink=Paint(Paint.ANTI_ALIAS_FLAG)
    private val font=Typeface.create("sans-serif",Typeface.BOLD)
    private val black=Color.BLACK;private val white=Color.WHITE
    private val amber=0xffffbc56.toInt();private val red=0xffff6146.toInt()
    private val shade=0xd0080809.toInt();private val edge=0x64ffffff;private val dim=0xffc4c2bd.toInt()
    private val guest get()=link?.host==false
    private val pool=SoundPool.Builder().setMaxStreams(9).build()
    private val sfx=listOf(R.raw.archive_step,R.raw.game_lock,R.raw.game_pass,R.raw.game_impact,
        R.raw.game_surge,R.raw.archive_scrape,R.raw.depot_scare,R.raw.archive_pulse,R.raw.depot_hum)
        .map {pool.load(context,it,1)}
    private var hum=0;private var beat=0f;private var foot=0;private var event=-1
    private var message="";private var messageEnd=0L
    private val reduced=!activity.intent.getBooleanExtra("motion",true)
    init {renderer.reduced=reduced}
    private fun sound(i:Int,volume:Float,rate:Float=1f,pan:Float=0f) {
        if(audio && i in sfx.indices) pool.play(sfx[i],volume*(1-max(pan,0f)),volume*(1+min(pan,0f)),1,0,rate)
    }
    private fun releaseControls() {
        stick=-1;look=-1;held=-1;sprint=-1
        pad=pad.copy(x=0f,z=0f,toss=pack(yaw,pitch,false,false))
        link?.command=pad
    }
    fun pause(){active=false;releaseControls();pool.autoPause();if(world.mode!=Mode.LOBBY && link==null)paused=true}
    fun resume(){active=true;last=0L;pool.autoResume();invalidate()}
    fun release(){link?.close();pool.release()}
    private fun lobby() {
        releaseControls();paused=false
        if(guest){link?.close();link=null}
        world.reset(false)
    }
    fun back() {
        if(renderer.frame?.mode==Mode.LOBBY)activity.finish()
        else {releaseControls();paused=!paused}
    }
    private fun join() {
        val field=EditText(context).apply { hint="IP:port/code";isSingleLine=true }
        AlertDialog.Builder(activity).setTitle("Join Last Train")
            .setMessage("Trusted local Wi-Fi only. Game traffic is unencrypted.")
            .setView(field).setNegativeButton("Cancel",null)
            .setPositiveButton("Join") {_,_->link=DepotLink(field.text.toString().trim()).also { it.start() }}.show()
    }
    private fun start() {
        yaw=0f;pitch=0f;releaseControls()
        link?.accepting=false;world.reset(true);paused=false
    }
    private fun tick(now:Long):TrainFrame {
        val elapsed=if(last!=0L) min(.12,(now-last)/1e9) else 0.0
        last=now
        if(link?.error?.isNotEmpty()==true) {
            message=link!!.error;messageEnd=now+3000000000L
            link?.close();link=null;lobby()
        }
        val room=link
        pad=pad.copy(toss=pack(yaw,pitch,held>=0,sprint>=0,digit))
        val f=if(guest && room!=null) {
            room.command=pad;room.smooth(yaw,pitch) ?: world.frame()
        } else {
            if(renderer.ready && (!paused || room!=null)) {
                acc+=elapsed*60
                while(acc>=1) {
                    world.step(List(4){if(it==0)pad else room?.playerInput(it)})
                    acc-=1
                }
            }
            world.frame().also {room?.accepting=it.mode==Mode.LOBBY;room?.frame=it}
        }
        val me=room?.me?.coerceIn(0,3) ?: 0
        val p=f.crew[me]
        if(renderer.frame?.mode!=f.mode) {
            paused=false;yaw=0f;pitch=0f;releaseControls()
            if(f.mode==Mode.ESCAPED && p.active && !activity.intent.getBooleanExtra("trial",false))
                activity.setResult(Activity.RESULT_OK,Intent().putExtra("mission","RESCUE"))
        }
        renderer.me=me;renderer.frame=f
        if(audio && hum==0)hum=pool.play(sfx[8],.24f,.24f,0,-1,1f)
        if(!audio && hum!=0){pool.stop(hum);hum=0}
        if(f.mode!=Mode.LOBBY && !paused) {
            if(f.signal!=event) {
                event=f.signal
                sound(f.sound,if(f.sound==6).48f else .38f)
                if(activity.intent.getBooleanExtra("haptic",true))performHapticFeedback(
                    if(f.sound==6)HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.VIRTUAL_KEY)
            }
            val step=(p.stride/3.14f).toInt()
            if(step!=foot){foot=step;sound(0,.18f,.84f)}
            val d=hypot(f.mx-p.x,f.mz-p.z)
            beat-=elapsed.toFloat()
            if(d<9 && beat<0f && f.stun<=0) {
                val pan=sin(atan2(f.mx-p.x,p.z-f.mz)-yaw)
                sound(if(f.chase)7 else 5,.34f*(1f-d/11f),if(f.chase)1.12f else .73f,pan)
                beat=if(f.chase).53f else 1.72f
            }
        }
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
    private fun Canvas.menu(f:TrainFrame) {
        val w=widthDp
        ink.shader=LinearGradient(0f,0f,w*.78f,0f,black,Color.TRANSPARENT,Shader.TileMode.CLAMP)
        drawRect(0f,0f,w,360f,ink);ink.shader=null
        txt("D BLOCK     /     NIGHT SHIFT",36f,38f,12f,amber,true)
        txt("LAST TRAIN",33f,88f,46f,white,true)
        txt("Restore power. Release the train. Get out.",36f,136f,15f,white,true)
        val room=link
        if(room==null) {
            txt("1–4 players   /   Horror · Sudden scares",36f,165f,12f,dim,true)
            button("start","Play solo",36f,197f,153f,48f,true)
            button("host","Host",198f,197f,80f,48f)
            button("join","Join",287f,197f,80f,48f)
        } else {
            txt(if(guest)"Waiting for host" else room.invite,36f,165f,14f,amber,true)
            txt("P${renderer.me+1}     /     ${f.crew.count {it.active}} of 4 players",36f,193f,13f,dim,true)
            if(!guest)button("start","Depart",36f,218f,153f,45f,true)
            button("leave","Leave",198f,218f,95f,45f)
        }
        button("audio",if(audio)"Sound on" else "Muted",36f,285f,110f,38f)
        button("calm",if(renderer.reduced)"Scares reduced" else "Full scares",154f,285f,134f,38f)
        button("exit","Exit",w-91,17f,68f)
    }
    private fun Canvas.game(f:TrainFrame) {
        val w=widthDp;val cx=w/2;val p=f.crew[renderer.me]
        if(p.scare>0) {
            if(renderer.reduced) {drawColor(0xee060505.toInt());txt("Caught",cx,180f,24f,red)}
            return
        }
        button("pause","II",w-65,15f,44f)
        if(p.fallen>0f) {
            panel(cx-130,134f,260f,74f)
            txt("Waiting for rescue",cx,157f,19f)
            txt("${ceil(p.fallen).toInt()} s left",cx,186f,14f,red);return
        }
        val count=if(f.rail)f.flags.shr(4).countOneBits() else (f.flags and 7).countOneBits()
        val objective=if(f.rail)"PLATFORM 7    /    $count OF 2" else "POWER    /    $count OF 3"
        val station=stops.getOrNull(p.hint)
        panel(21f,14f,197f,56f)
        txt(objective,34f,30f,11f,amber,true)
        txt(station?.name ?: "Find a circuit",34f,51f,16f,white,true)
        val danger=f.chase || f.alarm>0f
        if(danger) {
            panel(w-196,16f,122f,40f,0xe38d2b1d.toInt())
            txt(if(f.chase)"PURSUIT" else "ALARM",w-135,36f,13f)
        }
        if(f.crew.count {it.active}>1) {
            var y=85f
            for(a in f.crew) if(a.active && a.id!=renderer.me) {
                val d=hypot(p.x-a.x,p.z-a.z)
                val label=if(a.fallen>0)"Rescue ${ceil(a.fallen).toInt()} s" else "${ceil(d).toInt()} m"
                panel(21f,y-10,109f,21f)
                txt("P${a.id+1}   $label",30f,y,11f,if(a.fallen>0)red else white,true)
                val angle=atan2(a.x-p.x,p.z-a.z)-p.yaw
                if(cos(angle)>.6f && d>.5f && map.sight(p.x,p.z,a.x,a.z,f.rail)) {
                    val x=cx+tan(angle)*289f;val ay=(180f+(p.pitch-.45f/d)*289f).coerceIn(77f,230f)
                    panel(x-17,ay-10,34f,19f);txt("P${a.id+1}",x,ay,11f,if(a.fallen>0)red else white)
                }
                y+=24f
            }
        }
        // Compass points to the next corridor, not through an obstructing wall.
        if(station!=null && p.focus<0) {
            val direct=map.sight(p.x,p.z,station.x,station.z,f.rail) || p.guide<0
            val x=if(direct)station.x else map.cx(p.guide)
            val z=if(direct)station.z else map.cz(p.guide)
            val angle=atan2(x-p.x,p.z-z)-p.yaw
            val distance=ceil(hypot(station.x-p.x,station.z-p.z)).toInt()
            panel(cx-46,17f,92f,38f)
            save();translate(cx-23,36f);rotate(angle*57.296f)
            ink.color=amber;ink.strokeWidth=3f
            drawLine(-7f,0f,0f,-8f,ink);drawLine(7f,0f,0f,-8f,ink);drawLine(0f,-7f,0f,10f,ink)
            restore();txt("$distance m",cx+15,36f)
        }
        val flash=p.pulse
        button("flash",if(flash>0)"${ceil(flash).toInt()} s" else "Flash",w-125,184f,98f,46f,flash==0f && danger)
        button("sprint","Run",w-125,246f,98f,64f,sprint>=0)
        panel(w-122,317f,p.sprint*92f,4f,amber)
        joystick()
        ink.color=white;drawCircle(cx,180f,1.6f,ink)
        if(f.time<f.until && f.sound!=6) {panel(cx-128,74f,256f,32f);txt(f.note,cx,90f,13f,if(f.sound==3)red else white)}
        if(p.focus>=0) {
            val job=stops.getOrNull(p.focus)?.job
            if(job==Job.CODE) {
                panel(cx-135,220f,270f,110f)
                txt("Match   ${f.code}    /    ${f.dial} of 3",cx,241f,15f,amber)
                for(k in 1..3) button("k$k",k.toString(),cx-117+(k-1)*81,263f,72f,54f)
            } else {
                val text=when(job) {
                    Job.FUSE->"Hold to connect"
                    Job.LIFT->"Hold to take lift"
                    Job.BOARD->"Hold to depart"
                    Job.PUMP->"Turn   ${f.taps} / 6"
                    Job.DIAL->"Tap in the band"
                    else->"Hold to revive"
                }
                if(job==Job.DIAL) {
                    panel(cx-105,229f,210f,29f)
                    panel(cx-40,241f,80f,5f,white)
                    panel(cx+needle(f.time)*94-3,234f,6f,18f,amber)
                }
                button("use",text,cx-99,270f,198f,57f,true)
                if(p.action>0)panel(cx-97,330f,p.action*155f,5f,amber)
            }
        } else if(f.time<7) {
            panel(cx-148,283f,296f,46f)
            txt("Drag to look   /   Follow the arrow",cx,297f,13f)
            txt("Face the creature and flash to stun",cx,316f,11f,dim)
        }
    }
    private fun Canvas.dialog(f:TrainFrame) {
        val cx=widthDp/2
        drawColor(0x90000000.toInt());panel(cx-188,76f,376f,212f,black)
        txt(when {paused->if(link!=null)"Game still running" else "Paused"
            f.mode==Mode.ESCAPED->"Last train out"
            else->"Signal lost"},cx,123f,27f)
        txt(when {paused->"Face the creature and flash to stun."
            f.mode==Mode.ESCAPED->"Your crew escaped D Block."
            guest->"Waiting for host"
            else->"Running draws attention. Save your flash."},cx,167f,13f,dim)
        if(paused || !guest || f.mode==Mode.ESCAPED)
            button(if(paused)"resume" else if(f.mode==Mode.ESCAPED)"exit" else "start",
                if(paused)"Resume" else if(f.mode==Mode.ESCAPED)"Campus" else "Retry",cx-157,213f,150f,47f,true)
        button("lobby",if(guest)"Leave" else "Lobby",cx+8,213f,150f,47f)
    }
    override fun onDraw(canvas:Canvas) {
        if(!active)return
        val now=System.nanoTime();val f=tick(now)
        scale=min(width/660f,height/360f);widthDp=width/scale
        canvas.save();canvas.scale(scale,scale);buttons.clear()
        with(canvas) {
            when {
                !renderer.ready || renderer.failed->{drawColor(black);txt(if(renderer.failed)"Station unavailable" else "Entering D Block…",widthDp/2,180f,18f);button("exit","Exit",widthDp-91,17f,68f)}
                paused ->dialog(f)
                f.mode==Mode.LOBBY->menu(f)
                f.mode==Mode.LOST || f.mode==Mode.ESCAPED->dialog(f)
                else->game(f)
            }
            if(now<messageEnd) {panel(widthDp/2-152,312f,304f,36f);txt(message,widthDp/2,330f)}
        }
        canvas.restore();postInvalidateOnAnimation()
    }
    override fun onTouchEvent(e:MotionEvent):Boolean {
        val i=e.actionIndex;val id=e.getPointerId(i)
        when(e.actionMasked) {
            MotionEvent.ACTION_CANCEL->releaseControls()
            MotionEvent.ACTION_DOWN,MotionEvent.ACTION_POINTER_DOWN->{
                val key=buttons.entries.firstOrNull {it.value.contains(e.getX(i)/scale,e.getY(i)/scale)}?.key
                when(key) {
                    "start"->start()
                    "exit"->activity.finish()
                    "pause"->{releaseControls();paused=true}
                    "resume"->paused=false
                    "leave"->{link?.close();link=null;lobby()}
                    "lobby"->lobby()
                    "host"->link=DepotLink().also {it.start()}
                    "join"->join()
                    "audio"->audio=!audio
                    "calm"->renderer.reduced=!renderer.reduced
                    "stick"->stick=id
                    "sprint"->sprint=id
                    "flash"->pad=pad.copy(dash=pad.dash+1)
                    "use","k1","k2","k3"->{
                        digit=key.drop(1).toIntOrNull() ?: 0
                        held=id;pad=pad.copy(use=pad.use+1)
                    }
                    null->{look=id;lx=e.getX(i);ly=e.getY(i)}
                }
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_POINTER_UP->{
                if(stick==id){stick=-1;pad=pad.copy(x=0f,z=0f)}
                if(sprint==id)sprint=-1
                if(held==id)held=-1
                if(look==id)look=-1
            }
        }
        val k=e.findPointerIndex(stick)
        if(k>=0) {
            val x=(e.getX(k)/scale-101)/39;val z=(271-e.getY(k)/scale)/39;val n=max(1f,hypot(x,z))
            pad=pad.copy(x=x/n,z=z/n)
        }
        val j=e.findPointerIndex(look)
        if(j>=0) {
            yaw+=(e.getX(j)-lx)*.0068f/scale
            pitch=(pitch-(e.getY(j)-ly)*.005f/scale).coerceIn(-.95f,.95f)
            lx=e.getX(j);ly=e.getY(j)
        }
        return true
    }
}
