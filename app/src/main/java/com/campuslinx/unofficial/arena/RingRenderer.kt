package com.campuslinx.unofficial.arena

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.opengl.GLES20.*
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import com.campuslinx.unofficial.adventure.pixelSprite
import java.io.DataInputStream
import java.nio.*
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

private const val VERT="""
attribute vec3 pos;
attribute vec3 rgb;
attribute vec2 uv;
uniform mat4 pv,model;
uniform mediump float tick;
uniform mediump int kind;
varying mediump vec3 col;
varying mediump vec2 tc;
varying mediump vec3 world;
void main(){
    vec3 p=pos;
    if(kind==1){
        float ears=smoothstep(.22,.34,p.y);
        p.x+=.012*ears*sin(tick*5.0+p.x*8.0);
        p.y+=.010*sin(tick*3.8)*smoothstep(.0,.2,p.y);
        p.z+=.008*cos(tick*4.0+p.x*9.)*ears;
    }
    world=(model*vec4(p,1.)).xyz;
    gl_Position=pv*vec4(world,1.);
    col=rgb;tc=uv;
}
"""
private const val FRAG="""
precision mediump float;
varying mediump vec3 col,world;
varying mediump vec2 tc;
uniform sampler2D tex;
uniform mediump int kind;
uniform mediump float tick,hit,fade;
uniform vec3 tint;
void main(){
    if(kind==0){
        vec4 c=texture2D(tex,tc);
        if(c.a<.25)discard;
        float d=length(world.xz);
        vec3 base=pow(c.rgb,vec3(.88))*vec3(.94,.96,1.);
        base*=.92+.12*cos(world.x*3.0+tick);
        base+=vec3(.10,.065,.02)*exp(-d*d);
        base+=tint*fade*.36*exp(-5.*abs(d-.613))*(.60+.40*cos(d*39.-tick*10.));
        base=mix(base,vec3(.18,.23,.32),smoothstep(1.6,10.,d)*.57);
        gl_FragColor=vec4(base*(1.-.46*fade)+tint*hit*.20,1.);
    }else if(kind==1){
        vec3 c=col*(.98+.13*sin(world.y*9.+tick));
        c=mix(c,vec3(1.,.95,.75),hit);
        gl_FragColor=vec4(c+tint*.07,1.);
    }else{
        float r=length(tc);
        float a=atan(tc.y,tc.x)+tick;
        float inner=1.-smoothstep(.2,.92,r);
        float ring=1.-smoothstep(.007,.035,abs(r-.84));
        float band=step(.25,sin(a*12.))*(1.-smoothstep(.01,.018,abs(r-.92)));
        gl_FragColor=vec4(tint*(ring+band), .6*inner+.9*ring+.65*band);
    }
}
"""
internal data class Stage(val a:Int,val b:Int,val battle:RingFrame?,val time:Float,val motion:Boolean)
internal data class Aim(val x:Float,val y:Float)
private fun buffer(data:FloatArray)=ByteBuffer.allocateDirect(data.size*4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {put(data);rewind()}
private data class Mesh(val buf:FloatBuffer,val count:Int,val texture:Int=0)
private fun statue(id:Int):Mesh {
    val img=pixelSprite(id)
    val list=ArrayList<Float>()
    val step=.021f
    for(y in 0 until img.height)for(x in 0 until img.width){
        val color=img.getPixel(x,y)
        if(color==0)continue
        val r=(color shr 16 and 255)/255f;val g=(color shr 8 and 255)/255f;val b=(color and 255)/255f
        val depth=step*(.9f+2.6f*(1f-abs(x-7)/8f)+if(color and 0xffffff==0x192526) -.30f else .18f)
        fun pt(i:Int,v:Float) {
            list.add((x-7.5f+(i and 1))*step)
            list.add((img.height-y-1+((i shr 1) and 1))*step)
            list.add(if(i<4)depth else -depth)
            list.add(r*v);list.add(g*v);list.add(b*v)
        }
        fun face(a:Int,b:Int,c:Int,d:Int,v:Float){pt(a,v);pt(b,v);pt(c,v);pt(c,v);pt(d,v);pt(a,v)}
        face(0,1,3,2,1.05f);face(4,6,7,5,.65f)
        face(2,3,7,6,1.27f);face(0,4,5,1,.44f)
        face(0,2,6,4,.80f);face(1,5,7,3,.61f)
    }
    img.recycle()
    return Mesh(buffer(list.toFloatArray()),list.size/6)
}

internal class RingRenderer(val assets:AssetManager):GLSurfaceView.Renderer {
    @Volatile var shot=Stage(0,7,null,0f,true)
    @Volatile var eyes=listOf(Aim(.3f,.5f),Aim(.7f,.5f))
    private var shader=0
    private val stadium=ArrayList<Mesh>()
    private val actors=List(8){statue(it)}
    private val view=FloatArray(16);private val proj=FloatArray(16)
    private val pv=FloatArray(16);private val model=FloatArray(16)
    private var aspect=2f
    private val ids=HashMap<String,Int>()
    private fun loc(name:String)=ids.getOrPut(name){glGetUniformLocation(shader,name)}
    private val aura=Mesh(buffer(floatArrayOf(-1f,0f,-1f,-1f,-1f,1f,0f,-1f,1f,-1f,
        1f,0f,1f,1f,1f,1f,0f,1f,1f,1f,-1f,0f,1f,-1f,1f,-1f,0f,-1f,-1f,-1f)),6)
    private fun compile(type:Int,src:String)=glCreateShader(type).also {
        glShaderSource(it,src);glCompileShader(it)
        val ok=IntArray(1);glGetShaderiv(it,GL_COMPILE_STATUS,ok,0);check(ok[0]==1){glGetShaderInfoLog(it)}
    }
    override fun onSurfaceCreated(gl:GL10?,config:EGLConfig?) {
        ids.clear();stadium.clear()
        shader=glCreateProgram();glAttachShader(shader,compile(GL_VERTEX_SHADER,VERT));glAttachShader(shader,compile(GL_FRAGMENT_SHADER,FRAG))
        for((i,n) in listOf("pos","rgb","uv").withIndex())glBindAttribLocation(shader,i,n)
        glLinkProgram(shader)
        val ok=IntArray(1);glGetProgramiv(shader,GL_LINK_STATUS,ok,0);check(ok[0]==1){glGetProgramInfoLog(shader)}
        glUseProgram(shader);glEnable(GL_DEPTH_TEST);glDepthFunc(GL_LEQUAL)
        val textures=IntArray(29);glGenTextures(29,textures,0)
        for(i in textures.indices) {
            glBindTexture(GL_TEXTURE_2D,textures[i])
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR)
            val img=assets.open("stadium/$i.png").use { BitmapFactory.decodeStream(it) }
            GLUtils.texImage2D(GL_TEXTURE_2D,0,img,0);img.recycle()
        }
        DataInputStream(assets.open("stadium/bowl.bin").buffered()).use { src->
            repeat(30){
                val texture=textures[src.readInt()]
                val count=src.readInt()
                val data=ByteArray(count*20);src.readFully(data)
                val bb=ByteBuffer.allocateDirect(data.size).order(ByteOrder.LITTLE_ENDIAN)
                bb.put(data);bb.rewind()
                stadium+=Mesh(bb.asFloatBuffer(),count,texture)
            }
        }
    }
    override fun onSurfaceChanged(gl:GL10?,w:Int,h:Int){glViewport(0,0,w,h);aspect=w.toFloat()/h}
    private fun draw(m:Mesh,kind:Int) {
        glUniformMatrix4fv(loc("model"),1,false,model,0)
        glUniform1i(loc("kind"),kind)
        val stride=if(kind==1)24 else 20
        val extra=if(kind==1)1 else 2
        glDisableVertexAttribArray(3-extra);glEnableVertexAttribArray(0);glEnableVertexAttribArray(extra)
        m.buf.position(0);glVertexAttribPointer(0,3,GL_FLOAT,false,stride,m.buf)
        m.buf.position(3);glVertexAttribPointer(extra,if(kind==1)3 else 2,GL_FLOAT,false,stride,m.buf)
        if(kind==0)glBindTexture(GL_TEXTURE_2D,m.texture)
        glDrawArrays(GL_TRIANGLES,0,m.count)
    }
    private fun tint(id:Int){
        val c=hues[id]
        glUniform3f(loc("tint"),(c shr 16 and 255)/255f,(c shr 8 and 255)/255f,(c and 255)/255f)
    }
    override fun onDrawFrame(gl:GL10?) {
        val s=shot;val f=s.battle;val t=if(s.motion)s.time else 0f
        val wind=if(f?.casting==true && s.motion)sin((f.elapsed/BEAT).coerceIn(0f,1f)*PI.toFloat()) else 0f
        val impact=if(f?.impact==true && s.motion)max(0f,1-(f.elapsed-CONTACT)*4) else 0f
        val intro=if(f?.phase==-1 && s.motion) max(0f,1-f.elapsed/1.45f) else 0f
        val ending=if(f?.phase==3)min(1f,f.elapsed*1.25f) else 0f
        val side=if(f?.actor==1)1 else -1
        val magic=if(f?.move==3)wind else 0f
        val angle=if(f==null).10f*sin(.57f*t) else intro*1.12f+.07f*sin(t*.69f)+side*(.18f*wind-.36f*magic)
        val dist=(1.35f+.15f*intro-.09f*wind+.18f*magic+.04f*sin(t*.47f))*max(1f,2.08f/aspect)
        val cx=if(f==null)0f else side*.13f*wind+(if(f.winner==0)-1 else 1)*.34f*ending
        val elevation=if(f==null).019f else .126f+.065f*magic+.041f*wind
        val shake=impact*(.017f+.014f*magic)
        Matrix.setLookAtM(view,0,dist*sin(angle)+cx,.51f+intro*.84f-.14f*wind+sin(t*103)*shake,dist*cos(angle),cx+shake*cos(t*115),elevation,0f,0f,1f,0f)
        Matrix.perspectiveM(proj,0,41f+intro*12f-5f*ending,aspect,.024f,35f)
        Matrix.multiplyMM(pv,0,proj,0,view,0)
        glClearColor(.12f,.18f,.27f,1f);glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        glUseProgram(shader);glUniformMatrix4fv(loc("pv"),1,false,pv,0)
        glUniform1f(loc("tick"),t%125.66371f);glUniform1f(loc("fade"),if(f==null).52f else wind)
        tint(if(side<0)s.a else s.b);glUniform1f(loc("hit"),impact)
        Matrix.setIdentityM(model,0)
        for(m in stadium)draw(m,0)
        val points=ArrayList<Aim>(2)
        for(i in 0..1) {
            val sign=if(i==0)-1 else 1;val id=if(i==0)s.a else s.b
            val cast=f!=null && f.casting && f.actor==i
            val hit=if(f!=null && f.actor!=i && f.damage>0)impact else 0f
            val u=f?.elapsed?:0f
            val lunge=if(cast && f!!.move<2 && s.motion)
                exp(-((u-.69f)/.18f).pow(2f))*ArenaFloor.STRIKE_TRAVEL-.045f*sin(u*5f)*wind else 0f
            val x=sign*(ArenaFloor.CENTER_X-lunge+hit*.082f)
            val z=ArenaFloor.CENTER_Z
            val vanish=if(f?.phase==3 && f.winner!=i)ending else 0f
            val size=(1f-vanish)*(1f-intro.pow(3))
            val y=ArenaFloor.FOOT_Y+max(0f,lunge)*.119f+hit*.081f+intro*intro*.44f+
                (if(cast && f!!.move==3) wind*.137f else 0f)
            tint(id)
            Matrix.setIdentityM(model,0);Matrix.translateM(model,0,x,ArenaFloor.RING_Y,z)
            Matrix.rotateM(model,0,ArenaFloor.PITCH,1f,0f,0f)
            val r=.217f*(1f+.04f*sin(t*4+i)+if(cast) .18f*wind else 0f)*size
            Matrix.scaleM(model,0,r,1f,r)
            glEnable(GL_BLEND);glBlendFunc(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA)
            glDepthMask(false);draw(aura,2);glDepthMask(true);glDisable(GL_BLEND)
            Matrix.setIdentityM(model,0);Matrix.translateM(model,0,x,y,z)
            Matrix.rotateM(model,0,ArenaFloor.PITCH,1f,0f,0f)
            Matrix.rotateM(model,0,-sign*(40f+wind*11f-13f*magic)+4f*sin(t*2f)+intro*255f,0f,1f,0f)
            Matrix.rotateM(model,0,sign*(-hit*29f+lunge*24f),0f,0f,1f)
            val stretch=if(t==0f)0f else sin(t*5f+i)*.038f+hit*.15f
            Matrix.scaleM(model,0,size*(1+stretch),size*(1-stretch),size)
            glUniform1f(loc("hit"),hit)
            if(size>.005f)draw(actors[id],1)
            val result=FloatArray(4)
            Matrix.multiplyMV(result,0,pv,0,floatArrayOf(x,y+.17f,z,1f),0)
            points+=Aim((result[0]/result[3]+1f)*.5f,(1f-result[1]/result[3])*.5f)
        }
        eyes=points
    }
}
