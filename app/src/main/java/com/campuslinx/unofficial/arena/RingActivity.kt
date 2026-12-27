package com.campuslinx.unofficial.arena

import android.app.Activity
import android.graphics.*
import android.media.SoundPool
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.*
import android.widget.FrameLayout
import androidx.core.view.*
import com.campuslinx.unofficial.R
import com.campuslinx.unofficial.adventure.*
import com.campuslinx.unofficial.lobby.RoomUi
import com.campuslinx.unofficial.physics.Touch
import kotlin.math.*

class RingActivity:Activity() {
    private lateinit var gl:GLSurfaceView
    private lateinit var hud:RingHud
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window,false)
        WindowInsetsControllerCompat(window,window.decorView).apply {
            systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        val renderer=RingRenderer(assets)
        gl=GLSurfaceView(this).apply {setEGLContextClientVersion(2);preserveEGLContextOnPause=true;setRenderer(renderer)}
        hud=RingHud(this,renderer)
        setContentView(FrameLayout(this).apply {addView(gl);addView(hud)})
    }
    override fun onPause(){hud.pause();gl.onPause();super.onPause()}
    override fun onResume(){super.onResume();gl.onResume();hud.resume()}
    override fun onDestroy(){hud.shutdown();super.onDestroy()}
    @Deprecated("Game navigation")
    override fun onBackPressed(){hud.back()}
}
private class RingHud(val a:Activity,val renderer:RingRenderer):View(a){
    private val owned=a.intent.getIntArrayExtra("fighters").orEmptyIds()
    private fun IntArray?.orEmptyIds()=this?.filter {it in 0..7}?.toSet() ?: emptySet()
    private val motion=a.intent.getBooleanExtra("motion",true)
    private val haptic=a.intent.getBooleanExtra("haptic",true)
    private var selected=owned.minOrNull()?:0
    private var rival=(selected+3)%8
    private var active=true
    private var running=0f
    private var previous=0L
    private var battle:Battle?=null
    private var frame:RingFrame?=null
    private var link:RingLink?=null
    private var message=""
    private var since=0f
    private var lastImpact=-1
    private var lastPhase=-1
    private var lastCast=-1
    private var sound=true
    private val pool=SoundPool.Builder().setMaxStreams(6).build()
    private val sounds=listOf(R.raw.game_lock,R.raw.game_pass,R.raw.game_surge,R.raw.game_impact,R.raw.game_jet,R.raw.kc_star).map {pool.load(a,it,1)}
    private val ink=Paint(Paint.ANTI_ALIAS_FLAG)
    private val bold=Typeface.create("sans-serif-medium",Typeface.BOLD)
    private val mono=Typeface.create("monospace",Typeface.BOLD)
    private val white=Color.WHITE
    private val gold=0xffffc15b.toInt()
    private val grey=0xffc5c7ce.toInt()
    private val black=0xf208080b.toInt()
    private val sprites=List(8){pixelSprite(it)}
    private var scale=1f
    private var w=760f
    private val keys=linkedMapOf<String,RectF>()
    private var pressed=""
    private val me get()=if(link?.host==false)1 else 0
    fun pause(){active=false;pool.autoPause()}
    fun resume(){active=true;previous=0;pool.autoResume();invalidate()}
    fun shutdown(){link?.close();pool.release()}
    fun back(){if(link!=null || frame!=null)reset() else a.finish()}
    private fun reset(){
        link?.close();link=null;frame=null;battle=null;lastImpact=-1;lastCast=-1;lastPhase=-1
    }
    private fun note(text:String){message=text;since=running+3f}
    private fun play(i:Int,rate:Float=1f,vol:Float=.7f){if(sound)pool.play(sounds[i],vol,vol,1,0,rate)}
    private fun tick(dt:Float){
        running+=dt
        val net=link
        if(net!=null && (net.error.isNotEmpty() || net.host && frame!=null && net.playerInput(1)==null)){
            if(frame?.phase==3)return
            note(if(frame==null)net.error.ifBlank { "Room unavailable" } else "Opponent disconnected  /  Match ended")
            reset();return
        }
        if(net?.host==false){
            if(frame==null)net.command=Touch(use=selected+1)
            val old=frame
            val next=net.frame
            frame=if(old!=null && next!=null && old.phase==next.phase && old.turn==next.turn && next.casting) {
                // Advance cosmetic time locally, without crossing a hit the host has not confirmed.
                val cap=if(next.impact)BEAT else CONTACT-.001f
                next.copy(elapsed=min(cap,max(next.elapsed,min(old.elapsed+dt,next.elapsed+.12f))))
            } else next
        }else {
            val input=net?.playerInput(1)
            if(net!=null && battle==null && input!=null && input.use in 1..8){
                net.accepting=false;battle=Battle(selected,input.use-1)
            }
            battle?.let { game->
                if(net==null) game.ai()
                else if(input!=null)game.choose(1,input.toss,input.dash-1)
                frame=game.step(dt)
                net?.frame=frame
            }
        }
        val f=frame
        if(f!=null){
            if(f.phase==3 && lastPhase!=3)play(if(f.winner==me)5 else 3,.76f)
            lastPhase=f.phase
            val serial=f.turn*4+f.phase
            if(f.casting && lastCast!=serial){
                play(when(f.move){2->0;3->2;else->4},.81f+f.id(f.actor)*.065f);lastCast=serial
            }
            if(f.impact && lastImpact!=serial){
                lastImpact=serial
                play(if(f.block||f.move==2)1 else 3,if(f.move==3).64f else 1.06f)
                if(haptic && f.damage>0)performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            }
        }
        renderer.shot=Stage(f?.left?:selected,f?.right?:rival,f,running,motion)
    }
    private fun Canvas.rect(x:Float,y:Float,b:Float,h:Float,c:Int,r:Float=9f){
        ink.style=Paint.Style.FILL;ink.color=c
        drawRoundRect(x,y,x+b,y+h,r,r,ink)
    }
    private fun Canvas.txt(s:String,x:Float,y:Float,sz:Float,c:Int=white,left:Boolean=false,small:Boolean=false){
        ink.typeface=if(small)mono else bold;ink.style=Paint.Style.FILL;ink.color=c;ink.textSize=sz
        ink.textAlign=if(left)Paint.Align.LEFT else Paint.Align.CENTER
        drawText(s,x,y,ink)
    }
    private fun Canvas.key(id:String,s:String,x:Float,y:Float,b:Float,h:Float,primary:Boolean=false,caption:String="",on:Boolean=true) {
        if(on)keys[id]=RectF(x,y,x+b,y+h)
        val fg=if(!on)0xff838388.toInt() else if(primary)Color.BLACK else white
        rect(x,y,b,h,if(!on)0xee191919.toInt() else if(id==pressed)0xffe09e38.toInt() else if(primary)gold else 0xf51a1a1c.toInt())
        txt(s,x+b/2,y+h/2+(if(caption.isBlank())4f else -2f),if(b<73f)11f else 14f,fg)
        if(caption.isNotBlank())txt(caption,x+b/2,y+h/2+14f,9f,if(primary)Color.BLACK else if(on)grey else fg,small=true)
    }
    private fun Canvas.shade(){
        ink.shader=LinearGradient(0f,0f,0f,360f,intArrayOf(0xeb000000.toInt(),0x00000000,0x00000000,0xf9000000.toInt()),floatArrayOf(0f,.34f,.56f,1f),Shader.TileMode.CLAMP)
        ink.color=white;ink.style=Paint.Style.FILL;drawRect(0f,0f,w,360f,ink);ink.shader=null
    }
    private fun Canvas.menu(){
        val cx=w/2
        txt("LUNELLE   /   01",30f,31f,11f,gold,true,true)
        txt("Spirit Arena",30f,60f,26f,white,true)
        txt("1 V 1",cx,40f,17f,white,false,true)
        key("exit","Exit",w-82,14f,59f,41f)
        key("sound",if(sound)"SFX on" else "Muted",w-151,14f,63f,41f)
        if(link!=null){
            rect(cx-168,227f,336f,118f,black)
            txt(if(link?.host==false)"Connecting to opponent…" else "Waiting for a challenger",cx,257f,17f)
            txt("One fighter each   /   One winner",cx,277f,11f,grey)
            key("back","Cancel",cx-69,290f,138f,43f,true)
            return
        }
        val b=min(64f,(w-60f)/8)
        val left=cx-b*4
        rect(left-9,208f,b*8+18,140f,black,14f)
        txt(spirits[selected].name+"   /   "+signatures[selected],left+5,228f,13f,hues[selected],true)
        txt("${owned.size} / 8",left+b*8-31,228f,11f,grey,small=true)
        for(i in 0..7){
            val x=left+b*i
            val open=i in owned
            rect(x+2,236f,b-4,43f,if(selected==i)gold else 0xff232326.toInt(),6f)
            val icon=RectF(x+b*.5f-17,239f,x+b*.5f+17,275f)
            ink.color=white;ink.alpha=if(open||i==selected)255 else 70
            ink.isFilterBitmap=false
            drawBitmap(sprites[i],null,icon,ink);ink.alpha=255
            if(!open && selected!=i)txt("?",x+b/2,263f,16f)
            keys["pick$i"]=RectF(x,234f,x+b,282f)
        }
        val width=b*8/3
        key("cpu",if(owned.isEmpty())"Train" else "Vs CPU",left+2,289f,width-4,46f,true)
        key("host","Host",left+width+2,289f,width-4,46f,on=owned.isNotEmpty())
        key("join","Join",left+2*width+2,289f,width-4,46f,on=owned.isNotEmpty())
        if(owned.isEmpty()) {
            rect(cx-165,74f,330f,27f,black)
            txt("Training loan   /   Beat a campus boss to play friends",cx,92f,11f,gold)
        }
    }
    private fun Canvas.status(f:RingFrame,i:Int){
        val b=min(w*.35f,238f)
        val x=if(i==0)25f else w-b-25
        val id=f.id(i)
        rect(x,12f,b,58f,black,11f)
        txt(spirits[id].name+(if(i==me)"  ·  YOU" else if(link==null)"  ·  CPU" else ""),x+12,33f,14f,white,true)
        txt("${f.hp(i)} HP",x+b-39,32f,11f,grey,small=true)
        rect(x+12,41f,b-24,7f,0xff3d3d40.toInt())
        if(f.hp(i)>0)rect(x+12,41f,(b-24)*f.hp(i)/hpMax[id],7f,if(f.hp(i)<28)0xffff6545.toInt() else 0xffabdc62.toInt())
        repeat(3){k->rect(x+12+k*22,55f,18f,4f,if(k<f.power(i))gold else 0xff434343.toInt())}
    }
    private fun Canvas.fight(f:RingFrame){
        val cx=w/2
        if(f.casting)drawEffects(f)
        status(f,0);status(f,1)
        key("back","Leave",cx-37,12f,74f,36f)
        txt("TURN ${f.turn}",cx,64f,10f,white,small=true)
        if(f.phase==-1){
            rect(cx-122,235f,244f,43f,black)
            txt("FIRST TO KNOCKOUT",cx,262f,16f,gold,small=true)
        } else if(f.phase==0){
            val locked=f.locked and (1 shl me)!=0
            val width=min((w-48)/4,159f)
            val x=cx-width*2
            rect(x+3,249f,width*4-6,31f,black)
            txt(if(locked)"Move locked   /   Waiting for rival" else "Choose a move   ·   ${ceil(CLOCK-f.elapsed).toInt()}s",cx,268f,12f)
            rect(x+4,276f,(width*4-8)*(1f-f.elapsed/CLOCK).coerceAtLeast(0f),2f,gold)
            for(m in 0..3){
                val ready=cost(m)<=f.power(me) && (m!=2 || f.locked and (4 shl me)==0)
                val caption=when(m){0->"FAST   +1";1->"BREAK WARD   -1";2->if(ready)"BLOCK   +2" else "COOLDOWN";else->"SPECIAL   -3"}
                key("move$m",if(m==3) signatures[f.id(me)] else moves[m],x+m*width+3,285f,width-6,57f,m==3 && ready,caption,ready&&!locked)
            }
        }else if(f.casting){
            val title=if(f.move==3) signatures[f.id(f.actor)] else moves[f.move]
            rect(cx-155,282f,310f,56f,black,12f)
            txt(spirits[f.id(f.actor)].name.uppercase(),cx,301f,10f,hues[f.id(f.actor)],small=true)
            txt(title,cx,325f,20f)
        }else if(f.phase==3){
            victory(f)
            rect(cx-156,220f,312f,121f,black,14f)
            txt(if(f.winner==me)"Victory" else "Defeat",cx,251f,25f,gold)
            txt(spirits[f.id(f.winner)].name+" wins in ${f.turn} turns",cx,271f,12f)
            key("rematch","Roster",cx-139,284f,132f,44f,true)
            key("exit","Campus",cx+7,284f,132f,44f)
        }
    }
    override fun onDraw(c:Canvas){
        if(!active)return
        val time=System.nanoTime()
        scale=min(height/360f,width/570f)
        w=width/scale
        tick(if(previous==0L)0f else ((time-previous)*1e-9f).coerceIn(0f,.1f));previous=time
        c.save();c.translate(0f,(height-360*scale)/2);c.scale(scale,scale)
        keys.clear();c.shade()
        frame?.let { c.fight(it) }?:c.menu()
        if(running<since){
            c.rect(w/2-192,104f,384f,34f,black)
            c.txt(message,w/2,126f,12f,gold)
        }
        c.restore();postInvalidateOnAnimation()
    }
    override fun onTouchEvent(event:MotionEvent):Boolean {
        val hit=keys.entries.firstOrNull {it.value.contains(event.x/scale,(event.y-(height-360*scale)/2)/scale)}?.key.orEmpty()
        when(event.actionMasked){
            MotionEvent.ACTION_DOWN->pressed=hit
            MotionEvent.ACTION_CANCEL->pressed=""
            MotionEvent.ACTION_UP->{
                if(pressed==hit && hit.isNotBlank()){
                    play(0,1.15f,.4f)
                    when(hit){
                        "back"->back()
                        "exit"->a.finish()
                        "rematch"->{reset();rival=(rival+1)%8;if(rival==selected)rival=(rival+1)%8}
                        "sound"->sound=!sound
                        "host"->RoomUi.host(a,"SPIRIT_ARENA",{link=RingLink(relay=it).also { it.start() }},{link?.invite},{frame==null})
                        "join"->RoomUi.join(a,"SPIRIT_ARENA"){link=RingLink(it).also {l->l.start()}}
                        "cpu"->{battle=Battle(selected,rival);play(2)}
                        else->{
                            val i=hit.last().digitToInt()
                            if(hit.startsWith("pick")){
                                if(i in owned){selected=i;rival=(i+3)%8}
                                else note("Defeat ${spirits[i].name} at ${spirits[i].element} to unlock")
                            }else frame?.let {
                                if(me==0)battle?.choose(0,it.turn,i)
                                else link?.command=Touch(use=selected+1,toss=it.turn,dash=i+1)
                            }
                        }
                    }
                }
                pressed=""
            }
        }
        return true
    }
    private fun Canvas.line(x:Float,y:Float,u:Float,v:Float,thick:Float,color:Int,opacity:Float=1f){
        ink.style=Paint.Style.STROKE;ink.strokeWidth=thick;ink.color=color;ink.alpha=(255*opacity.coerceIn(0f,1f)).toInt()
        drawLine(x,y,u,v,ink)
    }
    private fun Canvas.halo(x:Float,y:Float,r:Float,c:Int,opacity:Float,thick:Float=1.5f){
        if(r<=0)return
        ink.style=Paint.Style.STROKE;ink.strokeWidth=thick;ink.color=c;ink.alpha=(opacity.coerceIn(0f,1f)*255).toInt()
        drawCircle(x,y,r,ink)
    }
    private fun Canvas.glow(x:Float,y:Float,r:Float,c:Int,opacity:Float=1f){
        ink.style=Paint.Style.FILL;ink.color=white;ink.alpha=(opacity.coerceIn(0f,1f)*255).toInt()
        ink.shader=RadialGradient(x,y,max(1f,r),intArrayOf(white,c,c and 0xffffff),floatArrayOf(0f,.18f,1f),Shader.TileMode.CLAMP)
        drawCircle(x,y,r,ink);ink.shader=null
    }
    private fun Canvas.victory(f:RingFrame) {
        if(!motion)return
        repeat(95){ i->
            val x=w*(i*61%97)/97f+sin(i*1.7f+running*3f)*16
            val y=(f.elapsed*(76+i%7*19)+i*47)%500f-118f
            line(x,y,x+sin(running*4+i)*6,y+cos(i+running*6)*8,2.6f,if(i%2==0)gold else white,.84f)
        }
    }
    private fun Canvas.drawEffects(f:RingFrame) {
        val eyes=renderer.eyes
        val src=eyes[f.actor];val dst=if(f.move==2)src else eyes[1-f.actor]
        val ax=src.x*w;val ay=src.y*height/scale-(height/scale-360)/2
        val bx=dst.x*w;val by=dst.y*height/scale-(height/scale-360)/2
        val id=f.id(f.actor);val color=hues[id];val t=f.elapsed
        val charge=(t/.38f).coerceIn(0f,1f)
        val hit=((t-CONTACT)/.65f).coerceIn(0f,1f)
        val side=if(f.actor==0)1 else -1
        val special=f.move==3
        if(motion && t<CONTACT){
            if(special){
                val pulse=sin(charge*1.57f)
                // Two rotating bands with opposing trails converge into the cast.
                repeat(2){ band->
                    val radius=54+25*(1-charge)+12*band
                    repeat(28){k->
                        val dir=if(band==0)1 else -1
                        val start=dir*t*8+band*1.74f-k*.15f
                        val end=start+.17f
                        line(ax+cos(start)*radius,ay+sin(start)*radius,
                            ax+cos(end)*radius,ay+sin(end)*radius,3.2f-k*.09f,
                            if(k<4)white else color,(28-k)/29f)
                    }
                }
                glow(ax,ay,116f,color,pulse*.35f)
                repeat(44){i->
                    val q=(t*1.9f+i*.173f)%1
                    val angle=i*2.399f+t*3f
                    val r=119*(1-q)+18f
                    line(ax+r*cos(angle),ay+r*sin(angle),ax+(r-11)*cos(angle),ay+(r-11)*sin(angle),1.7f,color,q)
                }
                halo(ax,ay,80-54*charge,color,.68f)
            }
            if(f.move==2){
                val radius=58*charge
                repeat(6){i->
                    val angle=i*1.0472f+t
                    line(ax+cos(angle)*radius,ay+sin(angle)*radius,ax+cos(angle+1.0472f)*radius,ay+sin(angle+1.0472f)*radius,3f,0xff7cfa9d.toInt())
                }
                halo(ax,ay,radius+6,white,.65f)
            } else if(special) {
                val q=((t-.32f)/.36f).coerceIn(0f,1f)
                when(id){
                    3-> if(q>.22f) {
                        var x=bx;var y=0f
                        repeat(12){i->
                            val u=bx+sin(i*74f+(t*30).toInt())*18*(11-i)/11f;val v=by*(i+1)/12
                            line(x,y,u,v,19f,0xff357aff.toInt(),.22f)
                            line(x,y,u,v,8f,color,.47f);line(x,y,u,v,2.7f,white)
                            if(i%3==1){
                                val dir=if(i%2==0)1f else -1f
                                line(u,v,u+38*dir,v+4,2.4f,white,.91f)
                                line(u+38*dir,v+4,u+27*dir,v+12,2f,white,.75f)
                                line(u+27*dir,v+12,u+77*dir,v+45,1.4f,color,.79f)
                            }
                            x=u;y=v
                        }
                    }
                    2->repeat(8){i->
                        val u=i/8f
                        val x=ax+(bx-ax)*u
                        val y=ay*(1-u)+by*u+50
                        val p=((q-u)*5).coerceIn(0f,1f)
                        line(x,y,x+side*21*p,y-115*p,9f,color,p)
                        line(x-2,y,x+side*20*p,y-119*p,2f,white,p)
                    }
                    5->repeat(7){i->
                        val x=bx+side*(i-3)*18f-side*(1-q)*95
                        val y=by-(1-q)*(180+i*32)
                        line(x,y,x-side*29,y-49,5f,color,.74f);glow(x,y,19f,color)
                    }
                    else->{
                        val arms=when(id){1->3;6->6;else->1}
                        repeat(arms){i->
                            val a=i*6.2832f/arms
                            fun spot(p:Float)=PointF(ax+(bx-ax)*p,ay+(by-ay)*p+sin(p*3.14159f)*
                                when(id){1->sin(a+p*9)*41;6->cos(a+p*3)*79;7->-86f;4->-20f;else->-55f})
                            repeat(13){k->
                                val v=spot(max(0f,q-k*.026f));val u=spot(max(0f,q-(k+1)*.026f))
                                line(u.x,u.y,v.x,v.y,(14-k)*if(arms>1).75f else 1.5f,color,(14-k)/17f)
                            }
                            val z=spot(q)
                            glow(z.x,z.y,if(arms>1)19f else 37f,color)
                            if(id==7){ink.color=0xff151621.toInt();drawCircle(z.x+7,z.y-4,16f,ink)}
                            if(id==4)repeat(5){k->line(z.x,z.y,z.x-side*(49+k*7),z.y+sin(k*3.2f+t*52)*19,4f,color,.85f)}
                        }
                    }
                }
            }else if(t>.35f) {
                repeat(if(f.move==0)4 else 9){i->
                    val y=ay-35+i*10f
                    line(ax-side*100,y,ax-side*18,y-6,2f,if(i%3==0)white else color,charge*.61f)
                }
            }
        }
        if(!f.impact)return
        val shade=if(f.block||f.move==2)0xff90ffa3.toInt() else color
        if(motion){
            val power=if(special)1.5f else 1f
            val flash=(1f-hit*4).coerceAtLeast(0f)
            glow(bx,by,128*power,shade,flash*.88f)
            repeat(3){i->halo(bx,by,(hit*141-i*17)*power,shade,(1-hit)*.87f,3f-i*.9f)}
            repeat(if(special)72 else 30){i->
                val angle=i*2.39996f
                val r=(36+((i*31)%111))*sqrt(hit)*power
                val x=bx+r*cos(angle);val y=by+r*sin(angle)+hit*hit*57
                line(x,y,x+(1-hit)*cos(angle)*18,y+(1-hit)*sin(angle)*18,if(i%4==0)3.1f else 1.45f,
                    if(i%3==0)white else shade,1-hit)
            }
        }
        val label=when { f.move==2 -> "WARD"; f.block -> "BLOCK  −${f.damage}";else -> "−${f.damage}" }
        val yy=max(98f,by-44-(if(motion)sin(hit*2.6f)*29 else 0f))
        ink.setShadowLayer(7f,0f,2f,Color.BLACK)
        txt(label,bx,yy,if(f.move==2||f.block)17f else if(special)34f else 26f,white)
        ink.clearShadowLayer()
    }
}
