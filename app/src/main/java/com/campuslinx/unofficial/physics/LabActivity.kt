package com.campuslinx.unofficial.physics

import android.app.Activity
import android.app.AlertDialog
import android.graphics.*
import android.media.SoundPool
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.util.Log
import android.view.*
import android.widget.EditText
import android.widget.FrameLayout
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.campuslinx.unofficial.R
import kotlin.math.*

class LabActivity:Activity() {
    private lateinit var surface:GLSurfaceView
    private lateinit var hud:LabHud
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window,false)
        WindowInsetsControllerCompat(window,window.decorView).apply {
            systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        val renderer=LabRenderer()
        surface=GLSurfaceView(this).apply { setEGLContextClientVersion(2);preserveEGLContextOnPause=true;setRenderer(renderer) }
        hud=LabHud(this,renderer)
        setContentView(FrameLayout(this).apply {addView(surface);addView(hud)})
    }
    override fun onPause() {hud.pause();surface.onPause();super.onPause()}
    override fun onResume() {super.onResume();surface.onResume();hud.resume()}
    override fun onDestroy() {hud.close();super.onDestroy()}
}
private class LabHud(private val activity:Activity,private val gl:LabRenderer):View(activity) {
    private var session=LabSession()
    private var link:LabLink?=null
    private var controls=Touch()
    private var active=true
    private var last=0L
    private var scale=1f
    private var w=800f
    private var stick=-1
    private var stamp=0
    private var demoStart=0L
    private var startFrames=0L
    private var result=""
    private var message=""
    private var messageUntil=0L
    private val buttons=mutableMapOf<String,RectF>()
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val bold=Typeface.create("sans-serif",Typeface.BOLD)
    private val grey=0xffa8abb0.toInt()
    private val white=0xfff7f6f1.toInt()
    private val line=0xff414347.toInt()
    private val pool=SoundPool.Builder().setMaxStreams(4).build()
    private val click=pool.load(context,R.raw.game_lock,1)
    private val thunk=pool.load(context,R.raw.game_impact,1)
    private val whoosh=pool.load(context,R.raw.game_pass,1)
    fun close(){ link?.close();pool.release() }
    fun pause() {
        active=false;stick=-1;controls=controls.copy(x=0f,z=0f);link?.command=controls
        if(session.demo) reset()
    }
    fun resume() { active=true;last=0L;invalidate() }
    private fun reset(demo:Boolean=false) {
        session=LabSession(demo);last=0;stamp=0;stick=-1;controls=Touch()
        result="";demoStart=0L;message=""
    }
    private fun notice(s:String){message=s;messageUntil=System.nanoTime()+2800000000L}
    private fun network(code:String?) {
        link?.close();reset()
        link=LabLink(code).also {it.start()}
    }
    private fun join() {
        val field=EditText(activity).apply {hint="IP:port/code";isSingleLine=true}
        AlertDialog.Builder(activity).setTitle("Join a trusted Wi-Fi room")
            .setMessage("Only game inputs and positions are shared. Traffic is unencrypted.")
            .setView(field).setPositiveButton("Join"){_,_->network(field.text.toString().trim())}
            .setNegativeButton("Cancel",null).show()
    }
    private fun feedback(note:String) {
        val heavy=note in listOf("Crate broken","Knockdown","Stumble","Dropped")
        if(activity.intent.getBooleanExtra("haptic",true) && !session.demo)
            performHapticFeedback(if(heavy) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.VIRTUAL_KEY)
        val sound=when {heavy->thunk;note in listOf("Thrown","Dash","Lamp swinging")->whoosh;else->click}
        pool.play(sound,.46f,.46f,0,0,if(heavy) .83f else 1.15f)
    }
    private fun advance(now:Long):LabFrame {
        val seconds=if(last==0L) 0.0 else (now-last)/1e9
        last=now
        if(link?.error?.isNotEmpty()==true) {
            val error=link!!.error;link?.close();link=null;reset();notice(error)
        }
        val net=link
        val frame=if(net!=null && !net.host) {
            net.command=controls
            net.display() ?: session.current
        } else {
            val inputs=net?.controls(session.world,controls) ?: listOf(controls)
            val f=if(result.isNotEmpty()) session.current else session.advance(seconds,inputs)
            net?.frame=session.current
            if(session.demo && result.isEmpty()) {
                if(demoStart==0L) {demoStart=now;startFrames=gl.frames}
                if(f.tick>=1200) {
                    val elapsed=(now-demoStart)/1e9
                    val drawn=gl.frames-startFrames
                    result=java.lang.String.format(java.util.Locale.US,"%.1f fps",drawn/elapsed)
                    Log.i("PhysicsLab","Demo complete: $drawn GL frames in $elapsed seconds, $result")
                }
            }
            f
        }
        gl.local=net?.me?.coerceIn(0,3) ?: 0
        gl.frame=frame
        if(frame.events!=stamp) {stamp=frame.events;feedback(frame.note)}
        return frame
    }
    private fun Canvas.text(s:String,x:Float,y:Float,size:Float=12f,c:Int=white,left:Boolean=false) {
        paint.textSize=size;paint.color=c;paint.typeface=bold
        paint.textAlign=if(left) Paint.Align.LEFT else Paint.Align.CENTER
        drawText(s,x,y-(paint.ascent()+paint.descent())/2,paint)
    }
    private fun Canvas.key(id:String,s:String,x:Float,y:Float,width:Float,height:Float=35f,selected:Boolean=false) {
        val r=RectF(x,y,x+width,y+height)
        buttons[id]=r
        paint.color=if(selected) white else 0xed101113.toInt()
        drawRoundRect(r,11f,11f,paint)
        if(!selected) {
            paint.color=line;paint.style=Paint.Style.STROKE;paint.strokeWidth=1f
            drawRoundRect(r,11f,11f,paint);paint.style=Paint.Style.FILL
        }
        text(s,r.centerX(),r.centerY(),if(height>42f) 15f else 12f,if(selected) Color.BLACK else white)
    }
    override fun onDraw(canvas:Canvas) {
        if(!active) return
        val now=System.nanoTime()
        val f=advance(now)
        val id=gl.local
        val demo=session.demo
        scale=min(height/360f,width/626f)
        w=width/scale
        val cx=w*.5f
        buttons.clear()
        canvas.save();canvas.scale(scale,scale)
        with(canvas) {
            text("PHYSICS  /  01",23f,21f,14f,white,true)
            text(if(gl.failed) "Renderer unavailable" else if(!gl.ready) "Preparing" else
                if(demo && result.isNotEmpty()) result else "${gl.fps.roundToInt()} fps",148f,21f,12f,grey,true)
            val net=link
            key("exit","Exit",w-77f,5f,55f)
            if(!demo) {
                if(net==null) {
                    key("demo","20s demo",w-317f,5f,88f)
                    key("host","Host",w-222f,5f,66f)
                    key("join","Join",w-149f,5f,65f)
                } else {
                    key("leave","Leave",w-152f,5f,64f)
                    text(if(net.host) net.invite else if(net.me<0) "Joining…" else "Player ${net.me+1}",cx,21f,13f)
                }
            } else {
                key("reset","Stop",w-151f,5f,66f)
                text(session.script.caption(f.tick),cx,21f,14f)
            }
            val b=f.things.getOrNull(f.targets[id])
            val carrying=b!=null && b.grip and (1 shl id)!=0
            val status=when {
                now<messageUntil && message.isNotEmpty()->message
                result.isNotEmpty()->"Replay complete    /    $result"
                f.tick<f.hintTime -> f.note
                demo -> "Input replay    /    ${min(20,f.tick/60)} s"
                net!=null && net.host && f.things.take(4).count {it.alive}==1 -> "Waiting for a teammate on trusted Wi-Fi"
                carrying && b?.kind==Kind.HEAVY -> "Match your teammate’s movement"
                carrying -> "Aim with the stick, then drop or throw"
                b?.kind==Kind.HEAVY -> "Two players must lift together"
                b==null -> "Move close to an object"
                else -> "Highlighted    /    "+when(b.kind) {
                    Kind.DOOR->"Hinged door";Kind.DRAWER->"Drawer";Kind.FRAGILE->"Breakable crate"
                    Kind.LAMP->"Lamp";else->"Stacking box"
                }
            }
            if(!demo) {
                val x=85f;val y=268f
                paint.color=0xb9000000.toInt();drawCircle(x,y,57f,paint)
                paint.style=Paint.Style.STROKE;paint.color=0x80ffffff.toInt();paint.strokeWidth=1.2f
                drawCircle(x,y,56f,paint);paint.style=Paint.Style.FILL
                paint.color=white;drawCircle(x+controls.x*38,y-controls.z*38,20f,paint)
                buttons["stick"]=RectF(x-61,y-61,x+61,y+61)
                key("use",f.actions[id],w-140f,262f,112f,58f,b!=null)
                key("dash","Dash",w-140f,209f,112f,45f)
                if(carrying && b?.kind!=Kind.HEAVY) key("throw","Throw",w-140f,156f,112f,45f)
                if(net==null) key("reset","Reset",w-135f,65f,99f)
            } else {
                paint.color=line;drawRect(cx-146,348f,cx+146,350f,paint)
                paint.color=white;drawRect(cx-146,348f,cx-146+292f*min(1f,f.tick/1200f),350f,paint)
                if(result.isNotEmpty()) key("reset","Try it",w-143f,271f,116f,48f,true)
            }
            text(status,cx,333f,13f)
        }
        canvas.restore();postInvalidateOnAnimation()
    }
    override fun onTouchEvent(e:MotionEvent):Boolean {
        val i=e.actionIndex;val id=e.getPointerId(i)
        when(e.actionMasked) {
            MotionEvent.ACTION_DOWN,MotionEvent.ACTION_POINTER_DOWN -> {
                when(buttons.entries.firstOrNull { it.value.contains(e.getX(i)/scale,e.getY(i)/scale) }?.key) {
                    "stick"->stick=id
                    "use"->controls=controls.copy(use=controls.use+1)
                    "throw"->controls=controls.copy(toss=controls.toss+1)
                    "dash"->controls=controls.copy(dash=controls.dash+1)
                    "demo"->reset(true)
                    "reset"->reset()
                    "host"->network(null)
                    "join"->join()
                    "leave"->{link?.close();link=null;reset()}
                    "exit"->activity.finish()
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
            val dx=(e.getX(index)/scale-85)/40;val dz=(268-e.getY(index)/scale)/40
            val length=max(1f,hypot(dx,dz))
            controls=controls.copy(x=dx/length,z=dz/length)
        }
        return true
    }
}
