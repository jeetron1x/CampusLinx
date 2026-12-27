package com.campuslinx.unofficial.depot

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
attribute vec3 pose;
uniform mat4 vp,transform;
uniform float blend,scale;
varying vec3 rgb,world;
varying vec2 st;
void main(){
 vec4 p=transform*vec4(mix(position,pose,blend)*scale,1.);
 world=p.xyz;
 gl_Position=vp*p;
 rgb=color;
 st=uv;
}
"""
private const val FS="""
precision highp float;
varying vec3 rgb,world;
varying vec2 st;
uniform sampler2D tex;
uniform int paint;
uniform vec3 eye,forwardDir;
uniform float power,time,scare,subject,red;
void main(){
 vec3 c=rgb;
 if(paint==1){
  vec4 s=texture2D(tex,st);
  if(s.a<.21)discard;
  c*=s.rgb;
 }
 vec3 v=world-eye;
 float d=max(.01,length(v));
 float cone=dot(v/d,forwardDir);
 float beam=smoothstep(.77,.978,cone)*power;
 float glow=.21+.13*max(0.,sin(world.x*1.47)*cos(world.z*1.21));
 float noise=fract(sin(dot(gl_FragCoord.xy,vec2(12.9898,78.233))+time)*43758.54);
 float pool=smoothstep(.52,1.,cos(world.z*1.256))*smoothstep(.5,1.,cos(world.x*1.25));
 vec3 lit=vec3(.76,.8,.74)*glow+vec3(1.,.82,.53)*pool*.22+vec3(1.,.93,.78)*(beam+.1)/(1.+.043*d*d);
 lit+=vec3(.62,.055,.015)*red*(.6+.4*sin(time*6.));
 if(subject>.5)lit+=vec3(.22,.12,.14)+scare*vec3(.53,.38,.38);
 if(paint==0 && c.r>.91 && c.g>.33)lit=max(lit,vec3(.98));
 vec3 fog=vec3(.036,.031,.033);
 float shadow=smoothstep(.41,1.,cone);
 vec3 col=mix(fog,c*lit,exp(-d*.061))*(.52+.48*shadow);
 gl_FragColor=vec4(col+(noise-.5)*.026,1.);
}
"""
private data class Piece(val scene:Int,val texture:Int,val vbo:Int,val indices:Int,val n:Int,val count:Int)
internal class DepotRenderer(private val assets:AssetManager):GLSurfaceView.Renderer {
    @Volatile var frame:TrainFrame?=null
    @Volatile var ready=false
    @Volatile var failed=false
    @Volatile var me=0
    @Volatile var reduced=false
    private val geometry=Mesh(68000)
    private val pieces=mutableListOf<Piece>()
    private val textures=mutableMapOf<Int,Int>()
    private val uniforms=mutableMapOf<String,Int>()
    private val pv=FloatArray(16);private val view=FloatArray(16);private val projection=FloatArray(16)
    private val transform=FloatArray(16)
    private var ratio=2f
    private var program=0
    private fun u(name:String)=uniforms.getOrPut(name){glGetUniformLocation(program,name)}
    private fun shader(type:Int,s:String):Int {
        val id=glCreateShader(type);glShaderSource(id,s);glCompileShader(id)
        val ok=IntArray(1);glGetShaderiv(id,GL_COMPILE_STATUS,ok,0);check(ok[0]==1){glGetShaderInfoLog(id)}
        return id
    }
    override fun onSurfaceCreated(gl:GL10?,config:EGLConfig?) {
        ready=false;failed=false;pieces.clear();uniforms.clear();textures.clear()
        try {
            program=glCreateProgram()
            glAttachShader(program,shader(GL_VERTEX_SHADER,VS));glAttachShader(program,shader(GL_FRAGMENT_SHADER,FS))
            listOf("position","color","uv","pose").forEachIndexed { i,k->glBindAttribLocation(program,i,k) }
            glLinkProgram(program)
            val ok=IntArray(1);glGetProgramiv(program,GL_LINK_STATUS,ok,0)
            check(ok[0]==1){glGetProgramInfoLog(program)}
            glUseProgram(program);glEnable(GL_DEPTH_TEST)
            glEnableVertexAttribArray(0);glEnableVertexAttribArray(1)
            load();ready=true
        } catch(e:Exception) {failed=true;android.util.Log.e("LastTrain","Load",e)}
    }
    override fun onSurfaceChanged(gl:GL10?,w:Int,h:Int) {glViewport(0,0,w,h);ratio=w.toFloat()/h}
    private fun texture(id:Int):Int=textures.getOrPut(id) {
        val name="depot/$id.tex"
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
    private fun load() {
        val bytes=assets.open("depot/last.bin").use {it.readBytes()}
        val raw=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val temp=ByteBuffer.allocateDirect(4*1024*1024)
        fun upload(target:Int,size:Int):Int {
            val name=IntArray(1);glGenBuffers(1,name,0)
            temp.clear();temp.put(bytes,raw.position(),size);temp.flip()
            raw.position(raw.position()+size)
            glBindBuffer(target,name[0]);glBufferData(target,size,temp,GL_STATIC_DRAW)
            return name[0]
        }
        repeat(raw.int) {
            val scene=raw.int;val tex=raw.int;val n=raw.int;val count=raw.int
            val idx=upload(GL_ELEMENT_ARRAY_BUFFER,count*2)
            val vbo=upload(GL_ARRAY_BUFFER,n*(12+6*(if(scene==2)60 else 1)))
            pieces.add(Piece(scene,if(tex<0) 0 else texture(tex),vbo,idx,n,count))
        }
        check(raw.remaining()==0)
    }
    override fun onDrawFrame(gl:GL10?) {
        if(!ready || failed)return
        val f=frame ?:return
        try { draw(f) } catch(e:Exception){failed=true;android.util.Log.e("LastTrain","Draw",e)}
    }
    private fun draw(f:TrainFrame) {
        val self=me;val p=f.crew[self]
        val scare=p.scare>0 && !reduced
        val lobby=f.mode==Mode.LOBBY
        val rail=lobby || f.rail
        val t=if(lobby) (System.nanoTime()%600000000000L)/1e9f else f.time
        val yaw=when { lobby->1.99f+.07f*sin(t*.28f);scare->0f;else->p.yaw }
        val pitch=when {lobby->.045f;scare->0f;else->p.pitch}
        val bx=if(lobby) -5.7f else p.x
        val bz=if(lobby) -9.35f else p.z
        val by=if(scare)1.46f else if(p.fallen>0).51f else 1.5f+if(reduced || lobby)0f else .039f*sin(p.stride*2)
        val dx=sin(yaw)*cos(pitch);val dy=sin(pitch);val dz=-cos(yaw)*cos(pitch)
        Matrix.setLookAtM(view,0,bx,by,bz,bx+dx,by+dy,bz+dz,0f,1f,0f)
        Matrix.perspectiveM(projection,0,if(scare)70f else 64f,ratio,.035f,80f)
        Matrix.multiplyMM(pv,0,projection,0,view,0)
        glClearColor(.012f,.01f,.012f,1f);glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        glUniformMatrix4fv(u("vp"),1,false,pv,0)
        glUniform3f(u("eye"),bx,by,bz);glUniform3f(u("forwardDir"),dx,dy,dz)
        glUniform1f(u("power"),when {scare->.65f;lobby->2.65f;p.pulse>7.6f && !reduced->3.7f;else->1.18f})
        glUniform1f(u("red"),if(scare) .31f else if(f.alarm>0) .88f else if(f.chase) .32f else 0f)
        glUniform1f(u("scare"),if(scare)1f else 0f);glUniform1f(u("time"),t)
        glEnableVertexAttribArray(2);glEnableVertexAttribArray(3)
        glUniform1f(u("scale"),1f/512)
        for(piece in pieces) {
            val creature=piece.scene==2
            if(!creature && (scare || piece.scene!=(if(rail)1 else 0)))continue
            Matrix.setIdentityM(transform,0)
            var a=0;var b=0;var weight=0f
            if(creature) {
                val pos=when {
                    scare->34f+(1.92f-p.scare)*13.35f
                    lobby || f.stun>0 -> t*3.765f%16
                    else -> 16f+t*(if(f.chase)20f else 11f)%18
                }
                a=pos.toInt().coerceIn(0,59)
                b=when(a){15->0;33->16;59->59;else->a+1}
                weight=pos-a
                if(scare) {
                    val dist=.51f+.64f*((p.scare-1.6f)/.32f).coerceIn(0f,1f)
                    Matrix.translateM(transform,0,bx,by,bz-dist)
                } else if(lobby) {
                    Matrix.translateM(transform,0,-.6f,0f,-3.6f)
                    Matrix.rotateM(transform,0,-135f,0f,1f,0f)
                } else {
                    Matrix.translateM(transform,0,f.mx,0f,f.mz)
                    Matrix.rotateM(transform,0,f.angle*57.29578f,0f,1f,0f)
                }
            }
            glUniform1f(u("subject"),if(creature)1f else 0f)
            glUniform1f(u("blend"),weight)
            glUniformMatrix4fv(u("transform"),1,false,transform,0)
            glBindBuffer(GL_ARRAY_BUFFER,piece.vbo);glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,piece.indices)
            glVertexAttribPointer(0,3,GL_SHORT,false,6,piece.n*(12+a*6))
            glVertexAttribPointer(3,3,GL_SHORT,false,6,piece.n*(12+b*6))
            glVertexAttribPointer(1,3,GL_UNSIGNED_BYTE,true,12,0)
            glVertexAttribPointer(2,2,GL_FLOAT,false,12,4)
            glUniform1i(u("paint"),if(piece.texture==0)0 else 1)
            if(piece.texture>0) glBindTexture(GL_TEXTURE_2D,piece.texture)
            glDrawElements(GL_TRIANGLES,piece.count,GL_UNSIGNED_SHORT,0)
        }
        if(scare)return
        Matrix.setIdentityM(transform,0);glUniformMatrix4fv(u("transform"),1,false,transform,0)
        for(name in arrayOf("blend","subject"))glUniform1f(u(name),0f)
        glUniform1i(u("paint"),0);glUniform1f(u("scale"),1f)
        glBindBuffer(GL_ARRAY_BUFFER,0);glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,0)
        glDisableVertexAttribArray(2);glDisableVertexAttribArray(3)
        val buf=geometry.buffer;buf.clear()
        geometry.station(f,rail,self)
        val count=buf.position()/10
        buf.position(0);glVertexAttribPointer(0,3,GL_FLOAT,false,40,buf)
        buf.position(3);glVertexAttribPointer(1,3,GL_FLOAT,false,40,buf)
        glDrawArrays(GL_TRIANGLES,0,count)
    }
}

private fun Mesh.station(f:TrainFrame,rail:Boolean,self:Int) {
    if(rail) {
        box(0f,-.17f,0f,21f,.25f,29f,0x393437)
        for(i in -11..11) {
            box(-3f,0f,i.toFloat(),11.6f,.08f,.984f,if(i%2==0)0x776e5f else 0x70695b)
            box(2.46f,.06f,i.toFloat(),.21f,.03f,.93f,0xffb442)
            box(4.8f,-.025f,i.toFloat(),3.45f,.12f,.26f,0x4a3426)
        }
        for(i in listOf(-1,1)) {
            box(4.8f+i,0f,0f,.136f,.2f,28f,0x817975)
            box(0f,3.8f,11.83f*i,19f,8f,.5f,0x423e36)
            box(i*8.95f,4f,0f,.55f,8f,24f,0x555646)
            box(-3f,5.84f,i*4f,10f,.22f,.19f,0x423429)
        }
        box(0f,7f,0f,20f,.2f,24f,0x242121)
        for(i in -2..2) {
            val z=i*5f
            box(-8.62f,2.9f,z,.55f,6f,.5f,0x44261d)
            box(-2f,5f,z,3.2f,.15f,.22f,0xffda99)
            box(-8.51f,1.26f,z,.21f,.16f,4.9f,0x934727)
            box(-8.39f,2.44f,z,.16f,.1f,.33f,0xff7331)
            for(k in 0..4) box(-8.59f,1.82f,z+k,.12f,3.54f,.06f,0x201e21)
        }
        for((x,z) in crates) {
            box(x,.85f,z,2.25f,1.7f,2.25f,0x70472f)
            for(s in listOf(-1,1)) {
                box(x+s*.75f,.86f,z,.13f,1.8f,2.29f,0x372a24)
                box(x,.86f,z+s*.75f,2.29f,1.81f,.13f,0x372a24)
            }
        }
    } else {
        for(i in -2..2)for(j in -2..2) {
            box(i*5f,2.66f,j*5f,1.45f,.039f,.23f,if((i+j)%3==0)0x433f3c else 0xffdfaa)
        }
    }
    for(i in if(rail)4..6 else 0..3) {
        val s=stops[i];val x=s.x;val z=s.z
        val locked=if(i==3)f.flags and 7!=7 else i==6 && f.flags and 48!=48
        val c=if(f.complete(i))0x50cb77 else if(locked)0x912316 else 0xffaf37
        box(x,.61f,z,.61f,1.26f,.61f,0x38343a)
        box(x,1.27f,z,.72f,.15f,.72f,c)
        box(x,1.42f,z,.47f,.16f,.47f,0x514e41)
        box(x,1.58f,z,.24f,.17f,.24f,c)
        for(k in -1..1) {
            box(x+k*.14f,1.03f,z,.08f,.07f,.63f,c)
            box(x,.61f+k*.145f,z,.62f,.06f,.62f,0x101011)
        }
        if(s.job==Job.LIFT || s.job==Job.BOARD) {
            for(k in listOf(-1,1))box(x+k*.32f,1.93f,z,.05f,1.31f,.06f,0x847366)
            box(x,2.35f,z,.72f,.29f,.12f,0x272123)
            box(x,2.35f,z,.5f,.073f,.16f,c)
        }
        if(s.job==Job.CODE) for(k in 0..8)
            box(x+((k%3)-1)*.156f,.87f-(k/3)*.145f,z,.13f,.11f,.655f,0xffcc8c)
        if(s.job==Job.DIAL) {
            for(k in -5..5) box(x+k*.047f,1.45f+.08f*cos(k*.29f),z,.028f,.053f,.54f,0xffd981)
            box(x+needle(f.time)*.231f,1.44f,z,.04f,.15f,.59f,0xcf231a)
        }
        if(s.job==Job.PUMP) for(k in 0..11) {
            val a=k*.5236f+f.taps*.32f
            box(x+.38f*cos(a),1.51f,z+.38f*sin(a),.09f,.1f,.22f,0xb84222,yaw=-a)
        }
    }
    for(p in f.crew) if(p.active && p.id!=self && f.mode!=Mode.LOBBY) {
        val h=if(p.fallen>0).38f else 1f
        val a=-p.yaw
        box(p.x,h,p.z,.51f,.76f,.36f,0xd28a32,yaw=a)
        box(p.x,h+.59f,p.z,.37f,.43f,.37f,0x453733,yaw=a)
        box(p.x,h+.81f,p.z,.44f,.095f,.43f,0xffce58,yaw=a)
        for(k in listOf(-1,1)) {
            val walk=k*sin(p.stride)*min(1f,hypot(p.vx,p.vz)*.32f)
            box(p.x+k*.15f*cos(a),.33f,p.z-k*.15f*sin(a),.2f,.69f,.2f,0x373331,yaw=a,bend=walk*.6f)
            box(p.x+k*.34f*cos(a),h,p.z-k*.34f*sin(a),.15f,.61f,.2f,0xba7438,yaw=a,bend=-walk*.5f)
        }
        box(p.x,h+.31f,p.z,.54f,.08f,.38f,if(p.fallen>0)0xff5426 else 0xffdd88,yaw=a)
    }
}
