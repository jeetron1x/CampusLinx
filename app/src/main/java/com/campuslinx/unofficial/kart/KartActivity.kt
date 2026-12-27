package com.campuslinx.unofficial.kart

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

class KartActivity:Activity() {
    private lateinit var surface:GLSurfaceView
    private lateinit var hud:KartHud
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window,false)
        WindowInsetsControllerCompat(window,window.decorView).apply {
            systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        val tracks=courses.indices.map { i->Course(assets.open("kart/$i.line").use {it.readBytes()},i) }
        val renderer=KartRenderer(assets,tracks)
        surface=GLSurfaceView(this).apply { setEGLContextClientVersion(3);preserveEGLContextOnPause=true;setRenderer(renderer) }
        hud=KartHud(this,renderer,tracks)
        setContentView(FrameLayout(this).apply {addView(surface);addView(hud)})
    }
    override fun onPause(){ hud.pause();surface.onPause();super.onPause() }
    override fun onResume(){super.onResume();surface.onResume();hud.resume()}
    override fun onDestroy(){hud.release();super.onDestroy()}
    @Deprecated("Game navigation")
    override fun onBackPressed(){hud.back()}
}
private class KartHud(val activity:Activity,val renderer:KartRenderer,val tracks:List<Course>):View(activity) {
    private val world=Rally(tracks)
    private var link:RallyLink?=null
    private var body=0
    private var steer=-1;private var brake=-1;private var drift=-1;private var rear=-1
    private var pad=Touch()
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
    private val pool=SoundPool.Builder().setMaxStreams(7).build()
    private val motors=List(4) { i->context.assets.openFd("kart/$i.wav").use {pool.load(it,1)} }
    private val sfx=listOf(R.raw.game_impact,R.raw.game_pass,R.raw.game_surge,R.raw.game_jet,
        R.raw.kc_bump,R.raw.game_lock,R.raw.kc_star,R.raw.kc_end,R.raw.kc_tick,R.raw.kc_dash).map {pool.load(context,it,1)}
    private var engine=0;private var event=0;private var countIn=4
    private var message="";private var messageEnd=0L
    private fun sound(cue:Int,volume:Float=.4f) {
        if(audio && cue in 1..sfx.size)pool.play(sfx[cue-1],volume,volume,1,0,1f)
    }
    private fun stopEngine(){if(engine!=0)pool.stop(engine);engine=0}
    private fun clearPad() {
        steer=-1;brake=-1;drift=-1;rear=-1;renderer.rear=false
        pad=Touch(use=pad.use,dash=body);link?.command=pad
    }
    init {renderer.motion=activity.intent.getBooleanExtra("motion",true)}
    fun pause(){active=false;clearPad();stopEngine();pool.autoPause();if(world.mode!=RaceMode.PIT && link==null)paused=true}
    fun resume(){active=true;last=0L;pool.autoResume();invalidate()}
    fun release(){link?.close();pool.release()}
    private fun pit() {
        clearPad();paused=false
        if(guest){link?.close();link=null}
        world.pit()
    }
    fun back(){
        if(renderer.frame?.mode==RaceMode.PIT)activity.finish()
        else {clearPad();paused=!paused}
    }
    private fun join(){
        val field=EditText(context).apply {hint="IP:port/code";isSingleLine=true}
        AlertDialog.Builder(activity).setTitle("Join Slipstream")
            .setMessage("Trusted local Wi-Fi only. Game traffic is unencrypted.")
            .setView(field).setNegativeButton("Cancel",null)
            .setPositiveButton("Join") {_,_->link=RallyLink(field.text.toString().trim()).also {it.start()}}.show()
    }
    private fun tick(now:Long):Grid {
        val elapsed=if(last>0)min(.12,(now-last)/1e9) else 0.0
        last=now
        if(link?.error?.isNotEmpty()==true){
            message=link!!.error;messageEnd=now+3000000000L
            link?.close();link=null;pit()
        }
        val room=link
        val prior=renderer.frame
        val ready=prior?.mode==RaceMode.GRID && renderer.ready==prior.track
        pad=pad.copy(dash=body,toss=(if(ready)4 else 0)+(if(brake>=0)1 else 0)+(if(drift>=0)2 else 0))
        val f=if(guest && room!=null) {
            room.command=pad;room.smooth() ?: world.view()
        } else {
            if((renderer.ready==world.track || world.mode==RaceMode.PIT) && (!paused || room!=null)) {
                acc+=elapsed*60
                while(acc>=1) {world.step(List(4){if(it==0)pad else room?.playerInput(it)});acc-=1}
            }
            world.view().also { room?.frame=it;room?.accepting=it.mode==RaceMode.PIT }
        }
        val id=room?.me?.coerceIn(0,3) ?: 0
        val p=f.cars[id]
        if(prior?.mode!=f.mode) {
            if(f.mode!=RaceMode.LIVE){clearPad();paused=false}
            if(f.mode==RaceMode.GRID){event=0;countIn=4}
            if(f.mode==RaceMode.WON && p.human && !activity.intent.getBooleanExtra("trial",false))
                activity.setResult(Activity.RESULT_OK,Intent().putExtra("mission","FORT"))
        }
        renderer.me=id;renderer.frame=f
        if(f.mode==RaceMode.GRID && !paused) {
            val count=ceil(-f.time).toInt()
            if(count!=countIn){sound(9);countIn=count}
        }
        if(f.mode!=RaceMode.PIT && p.event!=event) {
            event=p.event;sound(p.cue)
            if(p.cue==1 && activity.intent.getBooleanExtra("haptic",true))performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
        if(audio && !paused && (f.mode==RaceMode.GRID || f.mode==RaceMode.LIVE) && p.finish==0f) {
            if(engine==0)engine=pool.play(motors[p.body],.14f,.14f,0,-1,.72f)
            if(engine!=0) {
                val rate=.67f+p.speed*.027f+.18f*(p.speed%9f/9f)
                pool.setRate(engine,rate.coerceIn(.5f,2f))
                val volume=if(p.braking).068f else .115f+.003f*p.speed
                pool.setVolume(engine,volume,volume)
            }
        }else stopEngine()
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
    private fun Canvas.pit(f:Grid) {
        val w=widthDp
        ink.shader=LinearGradient(0f,0f,w*.68f,0f,intArrayOf(black,0xd3000000.toInt(),Color.TRANSPARENT),floatArrayOf(0f,.52f,1f),Shader.TileMode.CLAMP)
        drawRect(0f,0f,w,360f,ink);ink.shader=null
        txt("HOSTEL  2      /      TEAM TIME TRIAL",31f,27f,11f,amber,true)
        txt("SLIPSTREAM",29f,62f,36f,white,true)
        txt("Finish two laps before the clock runs out.",31f,94f,13f,white,true)
        fun choose(key:String,title:String,y:Float,enabled:Boolean) {
            panel(30f,y,287f,46f)
            if(enabled){
                button(key+"-","‹",30f,y,45f,46f)
                button(key+"+","›",272f,y,45f,46f)
            }
            txt(title,174f,y+22f,15f)
        }
        choose("map",courses[f.track],117f,!guest)
        choose("kart",bodies[body],172f,true)
        txt("Track ${f.track+1} / 8      ·      ${tuning[body]}",32f,235f,12f,dim,true)
        val room=link
        if(room==null) {
            button("start","Solo race",30f,263f,121f,49f,true)
            button("host","Host",159f,263f,75f,49f)
            button("join","Join",242f,263f,75f,49f)
            txt("1–4 players    /    Local Wi-Fi",32f,333f,11f,white,true)
        }else {
            if(!guest)button("start","Start race",30f,262f,121f,48f,true)
            button("leave","Leave",160f,262f,95f,48f)
            txt("${f.cars.count {it.human}} / 4      ${if(guest)"Waiting for host" else room.invite}",32f,332f,12f,white,true)
        }
        button("audio",if(audio)"Sound" else "Muted",w-179,15f,81f)
        button("exit","Exit",w-89,15f,65f)
    }
    private fun Canvas.race(f:Grid) {
        val w=widthDp;val cx=w/2
        val p=f.cars[renderer.me]
        val route=tracks[f.track]
        panel(21f,13f,171f,55f)
        txt("P${p.id+1}    /    LAP ${(p.s.toInt()/route.length+1).coerceIn(1,2)} OF 2",34f,29f,11f,amber,true)
        txt(courses[f.track],34f,49f,15f,white,true)
        val left=ceil(route.limit-max(0f,f.time)).toInt()
        panel(cx-56,13f,112f,44f)
        txt("${left/60}:${(left%60).toString().padStart(2,'0')}",cx,35f,21f,if(left<=12)red else white)
        button("cam",if(renderer.far)"Near" else "Far",w-215,13f,57f)
        button("rear","Look back",w-150,13f,78f,42f,rear>=0)
        button("pause","II",w-65,13f,44f)
        val progress=widthDp-68
        panel(34f,84f,progress,3f,edge)
        for(a in f.cars.sortedBy {it.id==p.id}) {
            val x=34f+progress*(a.s/route.goal).coerceIn(0f,1f)
            ink.color=if(a.id==p.id)amber else if(a.human)white else 0xff898989.toInt()
            drawCircle(x,85f,if(a.id==p.id)5.8f else 4f,ink)
        }
        if(f.mode==RaceMode.GRID){
            panel(cx-51,102f,102f,78f)
            txt(if(f.time< -3)"GRID" else ceil(-f.time).toInt().toString(),cx,141f,36f)
            panel(cx-173,193f,346f,53f)
            txt("Auto throttle   /   Steer left or right",cx,210f,14f)
            txt("Collect rings together to charge Crew Boost",cx,230f,12f,dim)
        } else if(p.finish>0) {
            panel(cx-153,122f,306f,69f)
            txt("Finished   /   Waiting for crew",cx,145f,17f)
            txt("${f.cars.count {it.finish>0 && it.human}} of ${f.count} across the line",cx,169f,13f,dim)
            return
        } else {
            val text=when {
                p.hit>.24f && p.cue==1->"Impact"
                p.shield>0->"Shield active"
                p.turbo>0->"Boost"
                p.drifting && p.slide>.36f->"Release drift"
                p.air>.25f->"Airborne"
                f.time<.7f->"GO"
                else->""
            }
            if(text.isNotEmpty()){panel(cx-70,100f,140f,31f);txt(text,cx,115f,14f,amber)}
        }
        panel(22f,240f,184f,76f,shade,32f)
        txt("‹",46f,276f,24f);txt("›",182f,276f,24f)
        panel(62f,276f,104f,4f,edge)
        ink.color=white;drawCircle(114f+pad.x*54,278f,21f,ink)
        buttons["steer"]=RectF(11f,208f,222f,350f)
        button("boost","Crew Boost   ${f.charge}/${f.need}",w-180,175f,156f,46f,f.charge>=f.need)
        button("brake","Brake",w-196,238f,80f,79f,brake>=0)
        button("drift","Drift",w-108,238f,84f,79f,drift>=0)
        if(p.drifting)panel(w-108,321f,84f*p.slide,5f,amber)
        panel(22f,102f,112f,45f)
        txt("${(p.speed*3.6f).roundToInt()}",53f,124f,21f)
        txt("KM/H",104f,124f,11f,dim)
        panel(w-95,102f,70f,45f)
        txt("${f.rank(p)} / 4",w-60,124f,16f)
    }
    private fun Canvas.result(f:Grid) {
        val cx=widthDp/2
        drawColor(0x88000000.toInt());panel(cx-179,56f,358f,246f,black)
        val win=f.mode==RaceMode.WON
        txt(when {paused->if(link==null)"Paused" else "Crew still racing";win->"Finish line";else->"Time expired"},cx,92f,25f)
        if(paused) {
            txt("Steer into a drift, then release for speed.",cx,140f,14f,dim)
            button("audio",if(audio)"Sound on" else "Muted",cx-58,167f,116f)
        }else {
            for(a in f.cars) {
                val row=110f+f.rank(a)*24
                txt("${f.rank(a)}    ${a.tag}   ·   ${bodies[a.body]}",cx-145,row,13f,if(a.id==renderer.me)amber else white,true)
                txt(if(a.finish>0)"${(a.finish*10).roundToInt()/10f} s" else "DNF",cx+110,row,13f)
            }
        }
        if(!guest || paused || win)
            button(if(paused)"resume" else if(win)"exit" else "start",if(paused)"Resume" else if(win)"Campus" else "Retry",cx-151,232f,143f,47f,true)
        button("pit",if(guest)"Leave" else "Garage",cx+8,232f,143f,47f)
    }
    override fun onDraw(canvas:Canvas){
        if(!active)return
        val now=System.nanoTime();val f=tick(now)
        scale=min(width/660f,height/360f);widthDp=width/scale
        canvas.save();canvas.scale(scale,scale);buttons.clear()
        with(canvas) {
            when {
                renderer.failed || renderer.ready!=f.track->{
                    drawColor(black)
                    txt(if(renderer.failed)"Course unavailable" else "Loading ${courses[f.track]}…",widthDp/2,178f,18f)
                    button("exit","Exit",widthDp-89,15f,65f)
                }
                paused || f.mode==RaceMode.WON || f.mode==RaceMode.LOST -> result(f)
                f.mode==RaceMode.PIT->pit(f)
                else ->race(f)
            }
            if(now<messageEnd) {panel(widthDp/2-137,308f,274f,39f);txt(message,widthDp/2,327f)}
        }
        canvas.restore();postInvalidateOnAnimation()
    }
    override fun onTouchEvent(e:MotionEvent):Boolean {
        val i=e.actionIndex;val id=e.getPointerId(i)
        when(e.actionMasked){
            MotionEvent.ACTION_CANCEL->clearPad()
            MotionEvent.ACTION_DOWN,MotionEvent.ACTION_POINTER_DOWN->{
                val key=buttons.entries.firstOrNull {it.value.contains(e.getX(i)/scale,e.getY(i)/scale)}?.key
                when(key){
                    "exit"->activity.finish()
                    "start"->{
                        clearPad();link?.accepting=false;world.cars[0].body=body
                        world.start();paused=false
                    }
                    "host"->link=RallyLink().also {it.start()}
                    "join"->join()
                    "leave"->{link?.close();link=null;pit()}
                    "map+","map-"->world.track=(world.track+if(key=="map+")1 else -1).mod(courses.size)
                    "kart+","kart-"->body=(body+if(key=="kart+")1 else -1).mod(bodies.size)
                    "steer"->steer=id
                    "brake"->brake=id
                    "drift"->drift=id
                    "boost"->if(world.mode==RaceMode.LIVE || guest)pad=pad.copy(use=pad.use+1)
                    "cam"->renderer.far=!renderer.far
                    "rear"->{rear=id;renderer.rear=true}
                    "audio"->audio=!audio
                    "pause"->{clearPad();paused=true}
                    "resume"->paused=false
                    "pit"->pit()
                }
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_POINTER_UP->{
                if(id==steer){steer=-1;pad=pad.copy(x=0f)}
                if(id==brake)brake=-1
                if(id==drift)drift=-1
                if(id==rear){rear=-1;renderer.rear=false}
            }
        }
        val k=e.findPointerIndex(steer)
        if(k>=0)pad=pad.copy(x=((e.getX(k)/scale-114)/54).coerceIn(-1f,1f))
        return true
    }
}
