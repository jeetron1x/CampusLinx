package com.campuslinx.unofficial.futsal

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.*
import android.media.SoundPool
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.os.SystemClock
import android.view.*
import android.widget.EditText
import android.widget.FrameLayout
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.campuslinx.unofficial.R
import kotlin.math.*

class FutsalActivity:Activity() {
    private lateinit var surface:GLSurfaceView
    private lateinit var hud:MatchOverlay
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window,false)
        WindowInsetsControllerCompat(window,window.decorView).apply {
            systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        val renderer=PitchRenderer(assets)
        surface=GLSurfaceView(this).apply {
            setEGLContextClientVersion(3)
            preserveEGLContextOnPause=true
            setRenderer(renderer)
        }
        hud=MatchOverlay(this,renderer)
        setContentView(FrameLayout(this).apply { addView(surface);addView(hud) })
    }
    override fun onPause() { hud.interrupt();surface.onPause();super.onPause() }
    override fun onResume() { super.onResume();surface.onResume() }
    override fun onDestroy() { hud.shutdown();super.onDestroy() }
    @Deprecated("Game back control")
    override fun onBackPressed() { hud.back() }
}

private enum class Screen { MENU,CONNECT,PLAY,PAUSE,RESULT }
private class MatchOverlay(val activity:FutsalActivity,val renderer:PitchRenderer):View(activity) {
    private var screen=Screen.MENU
    private var game=Match()
    private var room:FutsalRoom?=null
    private var guest=false
    private var hero=0
    private var count=3
    private var high=false
    private var audio=true
    private var won=false
    private var pad=Pad()
    private var previous=0L
    private var t=0f
    private var scale=1f
    private var w=800f
    private var stick=-1
    private var sprint=-1
    private var shooting=-1
    private var charge=0f
    private var latch=0
    private var msg=""
    private var messageTime=0f
    private val buttons=mutableMapOf<String,RectF>()
    private val ink=Paint(Paint.ANTI_ALIAS_FLAG)
    private val bold=Typeface.create("sans-serif",Typeface.BOLD)
    private val normal=Typeface.create("sans-serif-medium",Typeface.NORMAL)
    private val black=Color.BLACK
    private val white=Color.WHITE
    private val dim=0xffc5c7c8.toInt()
    private val glass=0xc9000000.toInt()
    private val line=0x79ffffff
    private val pool=SoundPool.Builder().setMaxStreams(5).build()
    private val sounds=intArrayOf(0,R.raw.game_impact,R.raw.archive_step,R.raw.game_pass,R.raw.game_lock,R.raw.game_surge)
        .map { if(it==0) 0 else pool.load(context,it,1) }
    private var lastSound=0
    private var step=0
    private fun clearInput() { pad=Pad(action=latch);stick=-1;sprint=-1;shooting=-1;charge=0f;room?.input=pad }
    fun shutdown() { room?.close();pool.release() }
    fun interrupt() {
        previous=0;clearInput()
        if(screen==Screen.PLAY) screen=Screen.PAUSE
    }
    private fun leave() {
        room?.close();room=null;guest=false;screen=Screen.MENU;clearInput()
        game=Match(count,hero)
    }
    private fun exit() {
        if(won && !activity.intent.getBooleanExtra("trial",false)) activity.setResult(Activity.RESULT_OK)
        activity.finish()
    }
    fun back() {
        when(screen) {
            Screen.MENU->exit()
            Screen.PLAY->interrupt()
            Screen.PAUSE->screen=Screen.PLAY
            else->leave()
        }
    }
    private fun toast(s:String) { msg=s;messageTime=2f }
    private fun start() {
        latch=0;clearInput();lastSound=0
        game=Match(count,hero)
        room?.state=game
        screen=Screen.PLAY;previous=0
    }
    private fun connect(code:String?) {
        guest=code!=null
        room=FutsalRoom(!guest,code.orEmpty()).also { it.start() }
        screen=Screen.CONNECT
    }
    private fun join() {
        val field=EditText(context).apply { hint="IP:port/code";isSingleLine=true;maxLines=1 }
        AlertDialog.Builder(activity).setTitle("Join teammate on Wi-Fi").setView(field)
            .setPositiveButton("Join") { _,_->connect(field.text.toString().trim()) }
            .setNegativeButton("Cancel",null).show()
    }
    private fun advance(dt:Float) {
        val link=room
        if(link!=null && link.error.isNotBlank()) {
            toast(link.error)
            if(!guest && screen==Screen.PLAY) { link.close();room=null }
            else if(screen!=Screen.RESULT) leave()
        }
        if(screen==Screen.CONNECT && guest && room?.state!=null) screen=Screen.PLAY
        if((screen==Screen.PLAY || screen==Screen.PAUSE && room!=null) && renderer.loaded) {
            if(shooting>=0) charge=min(1f,charge+dt*1.52f)
            if(guest) {
                room?.input=pad;room?.state?.let { game=it }
            } else synchronized(game) { game.update(dt,pad,room?.input) }
            if(game.sound!=lastSound) {
                lastSound=game.sound
                if(audio && game.effect in 1..5) {
                    val level=if(game.effect==4) .83f else .53f
                    pool.play(sounds[game.effect],level,level,1,0,if(game.effect==1) 1.35f else .9f)
                }
                if(game.effect==5) toast("SAVE")
                if(game.flash>0) toast("OFF THE FRAME")
            }
            val stride=(game.team[self].stride/3.14159f).toInt()
            if(stride!=step && audio && game.stoppage<=0 && screen==Screen.PLAY) pool.play(sounds[2],.14f,.14f,0,0,1.28f)
            step=stride
            if(game.end) {
                screen=Screen.RESULT
                if(game.home>game.away) won=true
                clearInput()
            }
        }
        val menu=screen==Screen.MENU || screen==Screen.CONNECT
        renderer.frame=ViewState(game.team.map { it.copy() },game.ball.copy(),self,menu,high,t,
            if(game.stoppage>0) game.lastGoal*min(1f,game.stoppage) else 0f,game.owner,
            if(shooting>=0) charge else -1f,pad.x)
    }
    private val self get()=game.human[if(guest) 1 else 0]
    private fun Canvas.rect(x:Float,y:Float,width:Float,height:Float,fill:Int=glass,r:Float=10f,stroke:Boolean=false) {
        ink.color=fill;ink.style=if(stroke) Paint.Style.STROKE else Paint.Style.FILL;ink.strokeWidth=1f
        drawRoundRect(x,y,x+width,y+height,r,r,ink);ink.style=Paint.Style.FILL
    }
    private fun Canvas.label(s:String,x:Float,y:Float,size:Float=13f,c:Int=white,strong:Boolean=true,left:Boolean=false) {
        ink.textSize=size;ink.typeface=if(strong) bold else normal;ink.color=c
        ink.textAlign=if(left) Paint.Align.LEFT else Paint.Align.CENTER
        drawText(s,x,y-(ink.ascent()+ink.descent())/2,ink)
    }
    private fun Canvas.btn(key:String,s:String,x:Float,y:Float,width:Float,h:Float=41f,on:Boolean=false) {
        buttons[key]=RectF(x,y,x+width,y+h)
        rect(x,y,width,h,if(on) white else glass)
        rect(x,y,width,h,line,10f,true)
        label(s,x+width/2,y+h/2,13f,if(on) black else white)
    }
    private fun Canvas.circleKey(key:String,s:String,x:Float,y:Float,r:Float,on:Boolean=false) {
        buttons[key]=RectF(x-r,y-r,x+r,y+r)
        ink.color=if(on) white else glass;drawCircle(x,y,r,ink)
        ink.color=line;ink.style=Paint.Style.STROKE;ink.strokeWidth=1.3f;drawCircle(x,y,r-1,ink)
        ink.style=Paint.Style.FILL
        label(s,x,y,13f,if(on) black else white)
    }
    private fun Canvas.menu() {
        val x=37f
        ink.shader=LinearGradient(0f,0f,w*.67f,0f,intArrayOf(black,0xee000000.toInt(),Color.TRANSPARENT),floatArrayOf(0f,.53f,1f),Shader.TileMode.CLAMP)
        drawRect(0f,0f,w,360f,ink);ink.shader=null
        label("ITER    /    CAMPUS  SPORTS",x,29f,11f,dim,left=true)
        label("FUTSAL",x,68f,47f,left=true)
        label("Two minutes   /   First to five   /   Golden goal",x,105f,12f,dim,false,true)
        btn("three","3 v 3",x,125f,86f,on=count==3)
        btn("five","5 v 5",x+95f,125f,86f,on=count==5)
        label("STARTING PLAYER",x,188f,10f,dim,left=true)
        btn("prev","‹",x,203f,42f)
        label(rosterNames[hero],x+136f,223f,16f)
        btn("next","›",x+231f,203f,42f)
        btn("solo","Play solo",x,263f,105f,46f,true)
        btn("host","Host",x+114f,263f,75f,46f)
        btn("join","Join",x+198f,263f,75f,46f)
        label("Co-op with a friend on trusted Wi-Fi",x,333f,12f,dim,false,true)
        btn("back","Exit",w-82f,16f,62f)
    }
    private fun Canvas.match() {
        val p=game.team[self]
        val cx=w/2
        val secs=ceil(game.remaining).toInt()
        rect(cx-104,13f,208f,39f,black)
        label("HOME  ${game.home}",cx-65,32f,12f)
        label(if(game.golden) "GOLD" else "${secs/60}:${(secs%60).toString().padStart(2,'0')}",cx,32f,15f)
        label("${game.away}  AWAY",cx+65,32f,12f)
        rect(28f,13f,149f,42f)
        label(rosterNames[p.model],40f,29f,13f,left=true)
        rect(40f,41f,122f,3f,line,1f)
        rect(40f,41f,122f*p.energy,3f,white,1f)
        btn("cam",if(high) "Wide" else "Follow",w-163f,13f,78f,39f)
        btn("pause","II",w-78f,13f,49f,39f)
        val has=game.owner==self
        val mate=game.owner in 0 until game.count && !has
        if(game.stoppage>0) {
            rect(cx-119f,124f,238f,75f,black)
            label(if(game.lastGoal>0) "HOME GOAL" else "AWAY GOAL",cx,161f,26f)
        } else if(game.waiting || messageTime>0 || game.remaining>114 || game.golden) {
            val text=when {
                game.waiting -> if(guest) "Waiting for kickoff" else "Move, pass or shoot to kick off"
                messageTime>0 -> msg
                game.golden -> "Next goal wins"
                has -> "Attack ↑    •    Hold Shoot for power"
                else -> "White rings are your team"
            }
            rect(cx-128f,58f,256f,28f);label(text,cx,72f,12f)
        }
        circleKey("stick","",108f,269f,65f)
        ink.color=white;drawCircle(108f+pad.x*43,269f-pad.z*43,22f,ink)
        circleKey("sprint","Sprint",w-65,194f,34f,sprint>=0)
        circleKey("pass",if(has) "Pass" else "Switch",w-156,292f,36f)
        circleKey("shot",if(has) "Shoot" else if(p.cooldown>0) "%.1f".format(p.cooldown) else "Tackle",w-66,289f,44f,has)
        if(shooting>=0) {
            rect(cx-62f,221f,124f,9f,black)
            rect(cx-60f,223f,120f*charge,5f,white)
        }
        if(!high) {
            val top=283f
            rect(cx-56,top,112f,69f,0x99000000.toInt(),7f)
            rect(cx-50,top+6,100f,57f,line,1f,true)
            ink.color=line;drawLine(cx,top+6,cx,top+63,ink)
            for(a in game.team) {
                ink.color=if(a.id==self) 0xffffc446.toInt() else if(a.side>0) white else 0xffff674b.toInt()
                drawCircle(cx+a.z*3.1f,top+34+a.x*2.75f,if(a.id==self) 3.6f else 2.45f,ink)
            }
            ink.color=white;drawCircle(cx+game.ball.z*3.1f,top+34+game.ball.x*2.75f,2.1f,ink)
        }
        if(game.ball.z<p.z-3.8f && !high || mate && game.count==3) {
            val s=if(game.ball.z<p.z-3.8f) "↓   Ball behind" else "Support your teammate"
            rect(cx-81,241f,162f,26f);label(s,cx,254f,11f)
        }
    }
    override fun onDraw(canvas:Canvas) {
        val now=SystemClock.elapsedRealtimeNanos()
        val dt=if(previous==0L) 0f else ((now-previous)*1e-9f).coerceIn(0f,.1f)
        t+=dt;previous=now;messageTime-=dt
        advance(dt)
        scale=min(width/620f,height/360f);w=width/scale
        canvas.save();canvas.scale(scale,scale)
        buttons.clear()
        val x=w/2
        with(canvas) {
            if(!renderer.loaded) {
                drawColor(black);label(if(renderer.failure) "Could not load pitch" else "Loading pitch…",x,176f,18f)
                btn("exit","Exit",x-42,223f,84f)
            } else if(screen==Screen.MENU) {
                menu()
                if(messageTime>0) { rect(x-128,8f,256f,39f,black);label(msg,x,28f) }
            } else if(screen==Screen.PLAY) match()
            else {
                drawColor(0xa9000000.toInt())
                rect(x-190,54f,380f,254f,black,18f)
                when(screen) {
                    Screen.CONNECT -> {
                        label(if(guest) "Joining" else "Team up",x,91f,24f)
                        label(if(guest) "Waiting for host" else room?.invite.orEmpty(),x,141f,18f)
                        label("Trusted Wi-Fi only   /   Unencrypted game traffic",x,181f,12f,dim)
                        if(!guest && room?.connected==true) btn("start","Start together",x-139,228f,147f,on=true)
                        else label(if(guest) "Connecting…" else "Waiting for teammate",x-65,248f)
                        btn("menu","Cancel",x+21,228f,118f)
                    }
                    Screen.PAUSE -> {
                        label(if(room==null) "Paused" else "Team is still playing",x,91f,23f)
                        label("Aim with the stick. Hold Shoot, then release.",x,134f,13f,dim)
                        label("Switch players or tackle to win the ball.",x,156f,13f,dim)
                        btn("sound",if(audio) "Sound on" else "Muted",x-60,179f,120f)
                        btn("resume","Resume",x-135,239f,127f,on=true)
                        btn("menu","End match",x+7,239f,128f)
                    }
                    else -> {
                        label(if(game.home>game.away) "Victory" else "Full time",x,99f,23f)
                        label("${game.home}   –   ${game.away}",x,158f,44f)
                        btn("menu","Play again",x-136,225f,130f,on=true)
                        btn("exit","Campus",x+6,225f,130f)
                    }
                }
            }
        }
        canvas.restore();postInvalidateOnAnimation()
    }
    private fun action(type:Int) {
        latch=(latch/4+1)*4+type
        pad=pad.copy(action=latch,charge=charge)
        if(activity.intent.getBooleanExtra("haptic",true)) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }
    override fun onTouchEvent(event:MotionEvent):Boolean {
        val i=event.actionIndex
        val id=event.getPointerId(i)
        val x=event.getX(i)/scale;val y=event.getY(i)/scale
        when(event.actionMasked) {
            MotionEvent.ACTION_CANCEL -> clearInput()
            MotionEvent.ACTION_DOWN,MotionEvent.ACTION_POINTER_DOWN -> {
                val key=buttons.entries.firstOrNull { it.value.contains(x,y) }?.key
                when(key) {
                    "exit","back"->exit()
                    "three","five","next","prev"-> {
                        if(key=="three") count=3
                        if(key=="five") count=5
                        if(key=="next") hero=(hero+1)%10
                        if(key=="prev") hero=(hero+9)%10
                        game=Match(count,hero)
                    }
                    "solo","start"->start()
                    "host"->connect(null)
                    "join"->join()
                    "menu"->leave()
                    "pause"->interrupt()
                    "resume"->screen=Screen.PLAY
                    "sound"->audio=!audio
                    "cam"->high=!high
                    "stick"->stick=id
                    "sprint"->{sprint=id;pad=pad.copy(run=true)}
                    "pass"->action(2)
                    "shot"->if(game.owner==self) { shooting=id;charge=0f } else action(1)
                }
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_POINTER_UP -> {
                if(id==stick) { stick=-1;pad=pad.copy(x=0f,z=0f) }
                if(id==sprint) { sprint=-1;pad=pad.copy(run=false) }
                if(id==shooting) { shooting=-1;if(game.owner==self) action(1);charge=0f }
            }
        }
        val j=event.findPointerIndex(stick)
        if(j>=0) {
            val dx=(event.getX(j)/scale-108)/42
            val dz=(269-event.getY(j)/scale)/42
            val n=max(1f,hypot(dx,dz))
            pad=pad.copy(x=dx/n,z=dz/n)
        }
        return true
    }
}
