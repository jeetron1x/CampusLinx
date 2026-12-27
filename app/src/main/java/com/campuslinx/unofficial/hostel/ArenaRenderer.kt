package com.campuslinx.unofficial.hostel

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.opengl.GLES20.*
import android.opengl.GLUtils
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.campuslinx.unofficial.archive.Mesh
import java.nio.*
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

private const val VS="""
attribute vec3 position;
attribute vec3 color;
attribute vec2 uv;
attribute vec2 light;
uniform mat4 vp;
uniform mat4 transform;
uniform float scale;
varying vec3 rgb;
varying vec2 st;
varying vec3 world;
void main(){
 vec4 pos=transform*vec4(position*scale,1.);
 world=pos.xyz;
 gl_Position=vp*pos;
 rgb=color*(light.x+light.y);
 st=uv;
}
"""
private const val FS="""
precision highp float;
varying vec3 rgb;
varying vec2 st;
varying vec3 world;
uniform sampler2D tex;
uniform int paint,scene;
uniform vec3 eye;
void main(){
 vec3 c=rgb;
 if(paint==1){
   vec4 s=texture2D(tex,st);
   if(s.a<.31) discard;
   c*=s.rgb;
 }
 float d=length(eye-world);
 if(scene==0) c*=.7+.32*max(0.,cos(world.x*.4)*cos(world.z*.4));
 if(scene==3 && world.y>1.9 && world.z>10.) discard;
 if(scene==2 && world.z>2.1 && world.y>0.) discard;
 if(scene==4 && (world.y< -6. || world.y>17.6)) discard;
 vec3 fog=scene==5 || scene==1?vec3(.85,.83,.68):vec3(.14,.16,.18);
 c=mix(c,fog,.43*smoothstep(18.,69.,d));
 gl_FragColor=vec4(c,1.);
}
"""
private data class Batch(val tex:Int,val move:Int,val vertices:Int,val indices:Int,val size:Int)
internal class ArenaRenderer(private val assets:AssetManager):GLSurfaceView.Renderer {
    @Volatile var frame:MatchFrame?=null
    @Volatile var me=0
    @Volatile var ready=-1
    @Volatile var failed=false
    @Volatile var heads=HeadFrame(-1,emptyList())
    @Volatile var pins:List<Marker> = emptyList()
    @Volatile var fps=0
    private val geometry=Mesh(63000)
    private val textures=mutableMapOf<Int,Int>()
    private val uniforms=mutableMapOf<String,Int>()
    private var batches=emptyList<Batch>()
    private val pv=FloatArray(16);private val view=FloatArray(16);private val projection=FloatArray(16)
    private val transform=FloatArray(16)
    private var ratio=2f
    private var program=0
    private var clock=0L
    private var drawn=0
    private fun u(name:String)=uniforms.getOrPut(name){glGetUniformLocation(program,name)}
    private fun shader(type:Int,s:String):Int {
        val id=glCreateShader(type);glShaderSource(id,s);glCompileShader(id)
        val ok=IntArray(1);glGetShaderiv(id,GL_COMPILE_STATUS,ok,0);check(ok[0]==1){glGetShaderInfoLog(id)}
        return id
    }
    override fun onSurfaceCreated(gl:GL10?,config:EGLConfig?) {
        ready=-1;uniforms.clear();textures.clear();batches=emptyList()
        try {
            program=glCreateProgram()
            glAttachShader(program,shader(GL_VERTEX_SHADER,VS));glAttachShader(program,shader(GL_FRAGMENT_SHADER,FS))
            listOf("position","color","uv","light").forEachIndexed { i,k->glBindAttribLocation(program,i,k) }
            glLinkProgram(program)
            val ok=IntArray(1);glGetProgramiv(program,GL_LINK_STATUS,ok,0)
            check(ok[0]==1){glGetProgramInfoLog(program)}
            glUseProgram(program);glEnable(GL_DEPTH_TEST)
            glEnableVertexAttribArray(0);glEnableVertexAttribArray(1)
        } catch(e:Exception) {failed=true;android.util.Log.e("Hostel","Shader",e)}
    }
    override fun onSurfaceChanged(gl:GL10?,w:Int,h:Int) {glViewport(0,0,w,h);ratio=w.toFloat()/h}
    private fun texture(scene:Int,id:Int):Int=textures.getOrPut(id) {
        val name="hostel/${scene}_$id.tex"
        val opts=BitmapFactory.Options().apply {inJustDecodeBounds=true}
        assets.open(name).use { BitmapFactory.decodeStream(it,null,opts) }
        opts.inJustDecodeBounds=false;opts.inSampleSize=1
        while(max(opts.outWidth,opts.outHeight)/opts.inSampleSize>1024) opts.inSampleSize*=2
        val bitmap=assets.open(name).use { BitmapFactory.decodeStream(it,null,opts) } ?: error(name)
        val tex=IntArray(1);glGenTextures(1,tex,0);glBindTexture(GL_TEXTURE_2D,tex[0])
        GLUtils.texImage2D(GL_TEXTURE_2D,0,bitmap,0);bitmap.recycle()
        glGenerateMipmap(GL_TEXTURE_2D);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR_MIPMAP_LINEAR)
        tex[0]
    }
    private fun load(id:Int) {
        ready=-1
        for(part in batches) glDeleteBuffers(2,intArrayOf(part.vertices,part.indices),0)
        glDeleteTextures(textures.size,textures.values.toIntArray(),0);textures.clear()
        val raw=assets.open("hostel/$id.arena").use {it.readBytes()}
        val data=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val scratch=ByteBuffer.allocateDirect(2048*1024)
        fun upload(target:Int,name:Int,n:Int) {
            scratch.clear();scratch.put(raw,data.position(),n);scratch.flip();data.position(data.position()+n)
            glBindBuffer(target,name);glBufferData(target,n,scratch,GL_STATIC_DRAW)
        }
        batches=List(data.int) {
            val tex=data.int;val anim=data.int;val n=data.int;val count=data.int
            val pair=IntArray(2);glGenBuffers(2,pair,0)
            upload(GL_ARRAY_BUFFER,pair[0],n*20);upload(GL_ELEMENT_ARRAY_BUFFER,pair[1],count*2)
            Batch(if(tex<0) -1 else texture(id,tex),anim,pair[0],pair[1],count)
        }
        check(!data.hasRemaining())
        ready=id
    }
    private fun camera(f:MatchFrame,p:Runner) {
        fun at(x:Float,y:Float,z:Float,tx:Float,ty:Float,tz:Float,lens:Float) {
            Matrix.setLookAtM(view,0,x,y,z,tx,ty,tz,0f,1f,0f)
            Matrix.perspectiveM(projection,0,lens,ratio,.074f,166f)
            Matrix.multiplyMM(pv,0,projection,0,view,0)
            glUniform3f(u("eye"),x,y,z)
        }
        when(f.scene) {
            0->if(f.remaining()>1) at(p.x-4.3f,5.7f,p.z+10f,p.x-4.3f,1f,p.z-2.5f,51f)
            else at(p.x+2.4f,3.28f,p.z+5.23f,p.x-3.45f,1.57f,p.z-4.02f,48f)
            1->at(10.6f,4.55f,p.z*.77f+.3f,0f,1.2f,p.z*.77f-1.5f,52f)
            2->{
                val distance=tugCameraZ(f,ratio)
                at(0f,.3f+.375f*distance,distance,0f,.3f,0f,53f)
            }
            3->{
                // Keep north up as the lens moves from the spin overview to a chase view.
                val zoom=((f.t-f.wave*12-1.7f)/1.1f).coerceIn(0f,1f)
                val a=zoom*zoom*(3f-2*zoom)
                val x=p.x*.88f*a;val z=p.z*.81f*a
                at(x,32.5f-24.1f*a,z+8.6f,x,-1.1f,z-1.8f*a,61f)
            }
            4->at(p.x+10.2f,p.y+11.8f,p.z*.68f,p.x-1.3f,p.y+1.45f,p.z*.68f,56f)
            else->at((p.x+1.19f).coerceIn(-14f,14f),3.1f,p.z-5.2f,p.x,1.3f,p.z+5.5f,54f)
        }
        glUniformMatrix4fv(u("vp"),1,false,pv,0)
    }
    private fun marker(i:Int,x:Float,y:Float,z:Float):Marker {
        val pos=FloatArray(4);Matrix.multiplyMV(pos,0,pv,0,floatArrayOf(x,y,z,1f),0)
        if(pos[3]<=.01f) return Marker(i,-1f,-1f)
        return Marker(i,.5f+.5f*pos[0]/pos[3],.5f-.5f*pos[1]/pos[3])
    }
    override fun onDrawFrame(gl:GL10?) {
        if(failed) return
        val f=frame ?: return
        try {
            val id=f.scene
            if(ready!=id) load(id)
            val local=f.players[me]
            val p=if(local.outOfPlay || !local.active) f.players.firstOrNull { it.active && !it.outOfPlay } ?: local else local
            if(id in 2..4) glClearColor(.033f,.042f,.055f,1f) else glClearColor(.5f,.69f,.8f,1f)
            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
            glUniform1i(u("scene"),id);camera(f,p)
            glUniform1f(u("scale"),1f/320)
            glEnableVertexAttribArray(2);glDisableVertexAttribArray(3);glVertexAttrib2f(3,1f,0f)
            for(part in batches) {
                Matrix.setIdentityM(transform,0)
                when(part.move) {
                    1->{
                        Matrix.translateM(transform,0,0f,6.94f,0f)
                        Matrix.rotateM(transform,0,180f-ropeETA(f.t)*360f/2.36f,0f,0f,1f)
                        Matrix.translateM(transform,0,0f,-6.94f,0f)
                    }
                    2->{
                        val a=when(light(f.t)) {
                            0->180f
                            1->180f*(1-((f.t%4.15f)-greenTime((f.t/4.15f).toInt()))/.61f)
                            else->0f
                        }
                        Matrix.translateM(transform,0,0f,0f,22.48f);Matrix.rotateM(transform,0,a,0f,1f,0f)
                        Matrix.translateM(transform,0,0f,0f,-22.48f)
                    }
                    3->Matrix.rotateM(transform,0,-min(2.8f,f.t-f.wave*12)*66.46f,0f,1f,0f)
                }
                glUniformMatrix4fv(u("transform"),1,false,transform,0)
                glUniform1i(u("paint"),if(part.tex>0)1 else 0)
                if(part.tex>0) glBindTexture(GL_TEXTURE_2D,part.tex)
                glBindBuffer(GL_ARRAY_BUFFER,part.vertices);glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,part.indices)
                glVertexAttribPointer(0,3,GL_SHORT,false,20,0)
                glVertexAttribPointer(1,3,GL_UNSIGNED_BYTE,true,20,8)
                glVertexAttribPointer(2,2,GL_FLOAT,false,20,12)
                glDrawElements(GL_TRIANGLES,part.size,GL_UNSIGNED_SHORT,0)
            }
            Matrix.setIdentityM(transform,0)
            glUniformMatrix4fv(u("transform"),1,false,transform,0)
            glUniform1i(u("paint"),0);glUniform1f(u("scale"),1f)
            glBindBuffer(GL_ARRAY_BUFFER,0);glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,0)
            glDisableVertexAttribArray(2);glEnableVertexAttribArray(3)
            val buf=geometry.buffer
            val labels=ArrayList<Marker>(MAX_PLAYERS)
            buf.clear()
            geometry.live(f,me) { player,x,y,z -> labels.add(marker(player,x,y,z)) }
            val size=buf.position()/10
            for(i in listOf(0,1,3)) {
                buf.position(if(i==0) 0 else if(i==1) 3 else 6)
                glVertexAttribPointer(i,if(i==3)2 else 3,GL_FLOAT,false,40,buf)
            }
            glDrawArrays(GL_TRIANGLES,0,size)
            heads=HeadFrame(id,labels)
            pins=if(id==3) List(4){ marker(it,gateX(it),1.53f,gateZ(it)) } else emptyList()
            val now=System.nanoTime();drawn++
            if(now-clock>=1_000_000_000L) { fps=(drawn*1e9f/(now-clock)).roundToInt();clock=now;drawn=0 }
        } catch(e:Exception) {failed=true;android.util.Log.e("Hostel","Scene",e)}
    }
}

internal fun Mesh.live(f:MatchFrame,self:Int,head:(Int,Float,Float,Float)->Unit) {
    val id=f.scene
    if(id==0) {
        for(i in -3..3) for(j in -2..2) box(i*7.6f,21.18f,j*7.6f,5.6f,.15f,.33f,0xfff1c2,1.1f)
        for(i in 0 until (17-f.remaining())) {
            val x=-12f+8f*(i%4)
            val z=if(i<8) -10f+i%3*1.3f else 8f+i%3*1.4f
            runner(x,0f,z,i*.77f,0f,f.t+i,false,false)
        }
    }
    if(id==5) {
        box(0f,.029f,20.5f,29.95f,.05f,.45f,0xed4034)
        box(0f,.039f,-19f,29.95f,.05f,.23f,0xf9eacb)
        for(i in 0 until max(0,15-f.remaining())) {
            val run=if(light(f.t)==0) 1f else 0f
            val distance=runSeconds(f.t)
            val z=min(20.9f,-20.6f-i%3*1.17f+distance*(2.65f+i%6*.58f))
            runner((i-6.5f)*1.9f,0f,z,3.14159f,distance*14+i,f.t+i,false,false,run)
        }
    }
    if(id==1) {
        for(s in listOf(-1,1)) for(edge in listOf(.77f,9.85f)) box(0f,.268f,s*edge,1f,.042f,.16f,0xffc245,.26f)
    }
    if(id==2) {
        val shift=-f.tension*.47f
        for(i in -6..6) {
            box(i*4f,-4f,-12f,3.97f,37f,.3f,0x20242c)
            box(i*4f,2f,-11.8f,.06f,20f,.1f,0x525058)
            box(i*4f,5f,-11.6f,2.7f,.08f,.13f,0xffe5a1,.4f)
        }
        box(shift,1.05f,0f,43f,.096f,.096f,0xb49862)
        box(shift,1.22f,0f,.17f,.52f,.17f,0xe33930,.36f)
        for(side in listOf(-1,1)) {
            box(side*6.64f,.04f,0f,.21f,.11f,6.72f,0xffbc31,.31f)
        }
        if(f.soloTug()) {
            runner(tugX(-1,0,f.tension),0f,0f,-1.57f,0f,f.t,false,true,
                pull=.18f+.2f*sin(f.t*7.14f),opponent=true,tagId=CPU_ID,head=head)
        }
    }
    if(id==3 && !f.moving()) for(i in 0..3) {
        val x=gateX(i);val z=gateZ(i)
        val full=f.occupants(i)+f.players.count {it.active && !it.outOfPlay && it.choice==i}>=f.number
        for(j in 0..21) box(x+1.63f*sin(j*.286f),-1.34f,z+1.63f*cos(j*.286f),.47f,.059f,.127f,if(full) 0x553331 else 0xffdc80,.52f,j*.286f)
        val n=f.occupants(i)
        for(j in 0 until n) runner(x+(if(x==0f)1f else 0f)*(j-(n-1)*.5f)*.67f,-1.42f,
            z+(if(z==0f)1f else 0f)*(j-(n-1)*.5f)*.67f,atan2(-x,z),0f,f.t+j,false,false)
    }
    if(id==4) for(i in 0..LAST) {
        val c=when(i){ in ladders -> 0xffbf34;in slides->0xf54729;LAST->0xfffbd1;else->continue }
        box(boardX(i),boardY(i)+.04f,boardZ(i),1.36f,.08f,1.36f,c,.38f)
        val dest=ladders[i] ?: slides[i] ?: continue
        for(k in 0..9) {
            val q=k/10f
            box(boardX(i)*(1-q)+boardX(dest)*q,boardY(i)*(1-q)+boardY(dest)*q+.15f,boardZ(i)*(1-q)+boardZ(dest)*q,.17f,.2f,.38f,c,.4f)
        }
    }
    for(a in f.players) if(a.playing) {
        if(id==3 && a.id==self) for(k in 0..15) {
            val angle=.392699f*k
            box(a.x+.58f*cos(angle),a.y+.06f,a.z+.58f*sin(angle),.095f,.035f,.24f,0xffdb6c,.39f,-angle)
        }
        val lane=when {
            a.id==self->0f
            id==4->((a.id%3)-1)*.43f
            id==1->((a.id%3)-1)*.16f
            else->0f
        }
        val lift=if(id==1) max(0f,a.y-.26f) else 0f
        val speed=when(id) {1->abs(a.vz);4->if(a.target!=a.square) 5f else 0f;else->hypot(a.vx,a.vz)}
        runner(a.x+lane,a.y,a.z,a.face,a.stride,f.t,a.id==self,id==2,min(1f,speed*.23f),
            pull=a.hit,air=lift,opponent=id==2 && a.side<0,win=f.mode==Phase.FINISH || f.mode==Phase.CLEARED,
            tagId=a.id,head=head)
    }
}
private fun Mesh.runner(x:Float,y:Float,z:Float,a:Float,step:Float,t:Float,me:Boolean,tug:Boolean,
    pace:Float=0f,pull:Float=0f,air:Float=0f,opponent:Boolean=false,win:Boolean=false,
    tagId:Int=-1,head:((Int,Float,Float,Float)->Unit)?=null) {
    val c=cos(a);val s=sin(a)
    val jump=if(win) abs(sin(t*5))* .38f else 0f
    val coat=if(opponent) 0xb53941 else if(me) 0x14725d else 0x255047
    val bob=abs(sin(step))*pace*.056f+.018f*sin(t*3)
    val lean=if(tug) -.18f-pull else pace*.14f
    fun part(dx:Float,h:Float,dz:Float,w:Float,tall:Float,d:Float,color:Int,pitch:Float=0f) {
        val f=dz+lean*max(0f,h-.6f)
        box(x+dx*c+s*f,y+h+bob+jump,z+dx*s-c*f,w,tall,d,color,.08f,-a,pitch)
    }
    box(x,y-air+.024f,z,.54f,.026f,.49f,0x373333,yaw=-a)
    for(side in listOf(-1,1)) {
        val k=side*(if(tug) .75f else sin(step)*pace+.7f*air)
        part(side*.126f,.46f,k*.16f,.219f,.72f,.232f,coat,k*.61f)
        part(side*.126f,.12f+max(0f,k)*.14f,.065f+k*.35f,.21f,.15f,.33f,0xe0ddcc)
        val arm=if(tug) .31f else -k*.18f
        part(side*.342f,if(win) 1.49f else 1.085f,arm,.175f,.58f,.2f,coat,if(tug) 1.42f else -k*.65f)
        part(side*.342f,if(win) 1.78f else if(tug) 1.05f else .81f,arm*1.9f,.165f,.19f,.17f,0xc68d68)
    }
    part(0f,1.077f,0f,.531f,.67f,.36f,coat,lean)
    part(0f,1.19f,-.19f,.32f,.19f,.026f,0xf2f0e4)
    for(i in -1..1) part(i*.084f,1.19f,-.21f,.037f,.109f,.02f,0x333333)
    for(i in listOf(-1,1)) {
        part(i*.245f,1.085f,-.179f,.038f,.52f,.02f,0xe1efdf)
        part(i*.089f,1.574f,.205f,.052f,.045f,.02f,0x371e19)
    }
    part(0f,1.588f,0f,.399f,.399f,.39f,0xcd9678)
    part(0f,1.77f,-.029f,.453f,.19f,.435f,0x231e21)
    part(0f,1.645f,-.16f,.43f,.231f,.171f,0x231e21)
    val tilt=lean*(1.77f-.6f)
    head?.invoke(tagId,x+s*tilt,y+1.91f+bob+jump,z-c*tilt)
}
