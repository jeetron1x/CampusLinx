package com.campuslinx.unofficial.kart

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.opengl.GLES30.*
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import com.campuslinx.unofficial.archive.Mesh
import java.nio.*
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

private const val VS="""#version 300 es
layout(location=0) in vec3 position;
layout(location=1) in vec3 color;
layout(location=2) in vec2 uv;
layout(location=3) in vec2 light;
uniform mat4 vp,model;
uniform float scale;
out vec2 tc;
out vec3 world,rgb;
void main(){
 world=(model*vec4(position*scale,1.)).xyz;
 gl_Position=vp*vec4(world,1.);
 rgb=color*(light.x+light.y);
 tc=uv;
}
"""
private const val FS="""#version 300 es
precision highp float;
in vec2 tc;
in vec3 world,rgb;
uniform int mode,paint;
uniform float night,time;
uniform sampler2D tex,gap;
uniform vec3 sky,eye,tint;
out vec4 frag;
void main(){
 vec3 c=rgb;
 float d=distance(eye,world);
 if(mode==0 && abs(world.x)<255. && abs(world.z)<255.){
   vec2 ys=texture(gap,(world.xz+256.)/512.).rg*127.5-64.;
   if(ys.x<=ys.y && (abs(world.y-ys.x-3.7)<5.5 || abs(world.y-ys.y-3.7)<5.5)) discard;
 }
 if(paint==1){
   vec4 s=texture(tex,tc);
   if(s.a<.36)discard;
   c*=s.rgb;
 }
 if(mode==0)c*=mix(vec3(1.1,1.08,1.04),vec3(.66,.70,.79),night);
 if(mode==2) {
   float x=abs(tc.x);float z=tc.y;
   float grit=fract(52.982*fract(dot(floor(world.xz*28.),vec2(.06711,.00584))));
   c=vec3(.216,.225,.25)+.043*grit+.018*sin(x*17.);
   c*=1.-.22*exp(-pow((x-3.)*1.8,2.));
   if(x>5.94)c=mod(floor(z/2.4),2.)<1.?tint:vec3(.91);
   else if(x>5.72)c=vec3(.98);
   else if(abs(x-2.16)<.064 && mod(z,6.)<2.65)c=vec3(.86);
   if(z<2.45)c=mod(floor((tc.x+7.)/.613)+floor(z/.613),2.)<1.?vec3(.97):vec3(.066);
   c*=mix(1.,.79+.21*cos(z*.32),night);
 }
 if(mode==3){
   if(tc.y>.66 && tc.y<.79)c=tint;
   if(tc.y<.18)c=vec3(.06);
   if(mod(tc.x,4.)<.25)c=vec3(.95,.88,.68);
 }
 float haze=1.-exp(-max(0.,d-26.)*.0066);
 frag=vec4(mix(c,sky,haze),1.);
}
"""
private data class Piece(val tex:Int,val v:Int,val e:Int,val n:Int)
private data class Strip(val v:Int,val n:Int,val mode:Int)
private class Frame(c:Course,s:Float,x:Float=0f,up:Float=0f) {
    val fx=c.value(s,3);val fy=c.value(s,4);val fz=c.value(s,5)
    private val len=hypot(fx,fz).coerceAtLeast(.001f)
    val rx=-fz/len;val rz=fx/len;val bank=c.value(s,7)
    val px=c.value(s,0)+x*rx;val py=c.value(s,1)+x*bank+up;val pz=c.value(s,2)+x*rz
    fun put(dst:FloatArray) {
        val k=1f/sqrt(1+bank*bank)
        dst[0]=-rx*k;dst[1]=-bank*k;dst[2]=-rz*k;dst[3]=0f
        dst[4]=fy*dst[2]-fz*dst[1];dst[5]=fz*dst[0]-fx*dst[2];dst[6]=fx*dst[1]-fy*dst[0];dst[7]=0f
        dst[8]=fx;dst[9]=fy;dst[10]=fz;dst[11]=0f
        dst[12]=px;dst[13]=py;dst[14]=pz;dst[15]=1f
    }
}
internal class KartRenderer(private val assets:AssetManager,private val tracks:List<Course>):GLSurfaceView.Renderer {
    @Volatile var ready=-1
    @Volatile var failed=false
    @Volatile var frame:Grid?=null
    @Volatile var me=0
    @Volatile var far=false
    @Volatile var rear=false
    @Volatile var motion=true
    private val road=mutableListOf<Strip>()
    private val world=mutableListOf<Piece>()
    private val cars=List(4){mutableListOf<Piece>()}
    private val uniforms=mutableMapOf<String,Int>()
    private var mask=0;private var program=0;private var aspect=2f
    private val model=FloatArray(16);private val pv=FloatArray(16);private val proj=FloatArray(16);private val view=FloatArray(16)
    private val mesh=Mesh(24000)
    private fun u(s:String)=uniforms.getOrPut(s){glGetUniformLocation(program,s)}
    private fun shader(type:Int,src:String):Int {
        val id=glCreateShader(type);glShaderSource(id,src);glCompileShader(id)
        val ok=IntArray(1);glGetShaderiv(id,GL_COMPILE_STATUS,ok,0);check(ok[0]==1){glGetShaderInfoLog(id)}
        return id
    }
    override fun onSurfaceCreated(gl:GL10?,config:EGLConfig?) {
        ready=-1;failed=false;world.clear();road.clear();cars.forEach {it.clear()};mask=0;uniforms.clear()
        try {
            program=glCreateProgram()
            glAttachShader(program,shader(GL_VERTEX_SHADER,VS));glAttachShader(program,shader(GL_FRAGMENT_SHADER,FS))
            glLinkProgram(program)
            val status=IntArray(1);glGetProgramiv(program,GL_LINK_STATUS,status,0);check(status[0]==1){glGetProgramInfoLog(program)}
            glUseProgram(program);glEnable(GL_DEPTH_TEST)
            glUniform1i(u("tex"),0);glUniform1i(u("gap"),1)
            glEnableVertexAttribArray(0);glEnableVertexAttribArray(1)
            for(i in cars.indices)load(i+8,cars[i])
        }catch(e:Exception){failed=true;android.util.Log.e("Kart","Startup",e)}
    }
    override fun onSurfaceChanged(gl:GL10?,w:Int,h:Int){aspect=w.toFloat()/h;glViewport(0,0,w,h)}
    private fun buffer(target:Int,bytes:Int,data:Buffer):Int {
        val v=IntArray(1);glGenBuffers(1,v,0);glBindBuffer(target,v[0]);glBufferData(target,bytes,data,GL_STATIC_DRAW)
        return v[0]
    }
    private fun tex():Int {
        val h=IntArray(1);glGenTextures(1,h,0);glBindTexture(GL_TEXTURE_2D,h[0]);return h[0]
    }
    private fun load(index:Int,dest:MutableList<Piece>) {
        val bytes=assets.open("kart/$index.mesh").use {it.readBytes()}
        val data=ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.LITTLE_ENDIAN)
        data.put(bytes);data.flip()
        val textures=mutableMapOf<Int,Int>()
        repeat(data.int) {
            val texture=data.int;val n=data.int;val count=data.int
            val t=if(texture<0)0 else textures.getOrPut(texture) {
                val bitmap=assets.open("kart/${index}_$texture.tex").use {BitmapFactory.decodeStream(it)} ?: error("texture")
                val id=tex();GLUtils.texImage2D(GL_TEXTURE_2D,0,bitmap,0);bitmap.recycle()
                glGenerateMipmap(GL_TEXTURE_2D)
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR_MIPMAP_LINEAR)
                id
            }
            val v=buffer(GL_ARRAY_BUFFER,n*14,data);data.position(data.position()+n*14)
            val e=buffer(GL_ELEMENT_ARRAY_BUFFER,count*2,data);data.position(data.position()+count*2)
            dest.add(Piece(t,v,e,count))
        }
        check(!data.hasRemaining())
    }
    private fun change(c:Course) {
        ready=-1
        val texIds=(world.map {it.tex}+mask).distinct().toIntArray()
        glDeleteTextures(texIds.size,texIds,0)
        val buffers=(world.flatMap {listOf(it.v,it.e)}+road.map {it.v}).toIntArray()
        if(buffers.isNotEmpty())glDeleteBuffers(buffers.size,buffers,0)
        world.clear();road.clear()
        load(c.index,world)
        val bytes=assets.open("kart/${c.index}.gap").use {it.readBytes()}
        val raw=ByteBuffer.allocateDirect(bytes.size);raw.put(bytes);raw.flip()
        glActiveTexture(GL_TEXTURE1);mask=tex()
        glTexImage2D(GL_TEXTURE_2D,0,GL_RG8,512,512,0,GL_RG,GL_UNSIGNED_BYTE,raw)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST)
        glActiveTexture(GL_TEXTURE0)
        for(side in -1..1) {
            val n=(c.length+1)*2
            val b=ByteBuffer.allocateDirect(n*32).order(ByteOrder.nativeOrder()).asFloatBuffer()
            for(i in 0..c.length)for(k in 0..1) {
                val x=if(side==0) k*13.7f-6.85f else 6.82f*side
                val y=if(side==0)0f else k*.87f-.06f
                val f=Frame(c,i.toFloat(),x,y)
                b.put(f.px).put(f.py).put(f.pz)
                b.put(.24f).put(.25f).put(.28f)
                if(side==0)b.put(x).put(i.toFloat()) else b.put(i.toFloat()).put(y)
            }
            b.flip();road.add(Strip(buffer(GL_ARRAY_BUFFER,n*32,b),n,if(side==0)2 else 3))
        }
        ready=c.index
    }
    private fun matrix()=glUniformMatrix4fv(u("model"),1,false,model,0)
    private fun pieces(parts:List<Piece>,kart:Boolean) {
        glUniform1i(u("mode"),if(kart)1 else 0)
        glUniform1f(u("scale"),if(kart)1f/8192 else 1f/48)
        glEnableVertexAttribArray(2);glDisableVertexAttribArray(3);glVertexAttrib2f(3,1f,0f)
        for(piece in parts) {
            glUniform1i(u("paint"),if(piece.tex!=0)1 else 0)
            glBindTexture(GL_TEXTURE_2D,piece.tex)
            glBindBuffer(GL_ARRAY_BUFFER,piece.v);glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,piece.e)
            glVertexAttribPointer(0,3,GL_SHORT,false,14,0)
            glVertexAttribPointer(1,3,GL_UNSIGNED_BYTE,true,14,6)
            glVertexAttribPointer(2,2,GL_HALF_FLOAT,false,14,10)
            glDrawElements(GL_TRIANGLES,piece.n,GL_UNSIGNED_SHORT,0)
        }
    }
    private fun drawMesh() {
        val buf=mesh.buffer
        val n=buf.position()/10
        if(n==0)return
        glUniform1i(u("paint"),0);glUniform1i(u("mode"),1);glUniform1f(u("scale"),1f)
        glBindBuffer(GL_ARRAY_BUFFER,0);glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,0)
        glDisableVertexAttribArray(2);glEnableVertexAttribArray(3)
        buf.position(0);glVertexAttribPointer(0,3,GL_FLOAT,false,40,buf)
        buf.position(3);glVertexAttribPointer(1,3,GL_FLOAT,false,40,buf)
        buf.position(6);glVertexAttribPointer(3,2,GL_FLOAT,false,40,buf)
        glDrawArrays(GL_TRIANGLES,0,n)
    }
    override fun onDrawFrame(gl:GL10?) {
        val f=frame ?:return
        if(failed)return
        try { if(ready!=f.track)change(tracks[f.track]);draw(f) }
        catch(e:Exception){failed=true;android.util.Log.e("Kart","Circuit",e)}
    }
    private fun color(name:String,rgb:Int)=glUniform3f(u(name),(rgb shr 16)/255f,(rgb shr 8 and 255)/255f,(rgb and 255)/255f)
    private fun draw(f:Grid) {
        val c=tracks[f.track];val local=f.cars[me];val pit=f.mode==RaceMode.PIT
        val p=if(local.finish>0)f.cars.firstOrNull {it.human && it.finish==0f} ?: local else local
        val t=if(pit)(System.nanoTime()%100000000000L)/1e9f else f.time
        val s=if(pit) 8f else p.s
        val x=if(pit)0f else p.x
        val sky=intArrayOf(0x251d32,0xd5af7a,0xffe1bd,0x92c7ee,0xb4d8ef,0x242945,0x101125,0x363746)[c.index]
        val tint=intArrayOf(0xff4552,0xffaa38,0xf45168,0xe63926,0xfaba21,0xffab23,0xffcb36,0xdb4232)[c.index]
        glClearColor((sky shr 16)/255f,(sky shr 8 and 255)/255f,(sky and 255)/255f,1f)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        val distance=if(pit) 4.7f else if(far)8.2f else 5.75f
        val dir=if(rear || pit)-1 else 1
        val cam=Frame(c,s-dir*distance,if(pit)2.2f+.61f*sin(t*.66f) else x*.86f,
            if(pit)1.62f else (if(far)4.05f else 2.48f)+p.air*.58f)
        val aim=Frame(c,s+dir*(if(pit)0f else 5.5f),if(pit)1.78f else x*.78f,
            if(pit).79f else 1.07f+p.air*.51f)
        val bob=if(!pit && motion) .079f*sin(t*40)*p.hit-.083f*p.landing else 0f
        Matrix.setLookAtM(view,0,cam.px,cam.py+bob,cam.pz,aim.px,aim.py,aim.pz,0f,1f,0f)
        Matrix.perspectiveM(proj,0,if(pit)36f else 55f+p.speed*.19f,aspect,.082f,645f)
        Matrix.multiplyMM(pv,0,proj,0,view,0)
        glUniformMatrix4fv(u("vp"),1,false,pv,0)
        glUniform3f(u("eye"),cam.px,cam.py,cam.pz)
        color("sky",sky);color("tint",tint)
        glUniform1f(u("night"),if(c.index==0 || c.index>=5)1f else 0f)
        Matrix.setIdentityM(model,0);matrix()
        pieces(world,false)
        glUniform1i(u("paint"),0);glUniform1f(u("scale"),1f)
        for(r in road) {
            glUniform1i(u("mode"),r.mode)
            glBindBuffer(GL_ARRAY_BUFFER,r.v)
            glVertexAttribPointer(0,3,GL_FLOAT,false,32,0)
            glVertexAttribPointer(1,3,GL_FLOAT,false,32,12)
            glVertexAttribPointer(2,2,GL_FLOAT,false,32,24)
            glDrawArrays(GL_TRIANGLE_STRIP,0,r.n)
        }
        for((j,o) in c.props.withIndex()) {
            val delta=c.ahead(s,o.at)*dir
            if(delta !in -10f..117f || o.kind==Prop.CELL && p.collected and (1 shl j)!=0)continue
            Frame(c,o.at,o.x(t)).put(model);matrix()
            mesh.buffer.clear();mesh.prop(o,t);drawMesh()
        }
        if(abs(c.ahead(s,0f))<98f) {
            Frame(c,0f).put(model);matrix();mesh.buffer.clear();mesh.gantry(f.time);drawMesh()
        }
        for(a in f.cars) {
            if(pit && a.id!=me || !pit && abs(c.ahead(s,a.s))>95f || a.finish>0 && a.id!=p.id)continue
            val base=Frame(c,if(pit)s else a.s,if(pit)0f else a.x)
            base.put(model);matrix()
            mesh.buffer.clear();mesh.box(0f,.018f,0f,1.92f,.026f,2.62f,0x1d1c20);drawMesh()
            Matrix.translateM(model,0,0f,if(pit)0f else a.air,0f)
            if(!pit) {
                Matrix.rotateM(model,0,-a.steer*(if(a.drifting)23f else 8f)+a.hit*25*sin(t*22),0f,1f,0f)
                Matrix.rotateM(model,0,a.sideways*.47f,0f,0f,1f)
                Matrix.rotateM(model,0,-a.vy*1.28f,1f,0f,0f)
            }
            matrix();pieces(cars[a.body],true)
            mesh.buffer.clear();mesh.rig(a,t,pit);drawMesh()
        }
    }
}

private fun Mesh.rig(p:Driver,t:Float,pit:Boolean) {
    val hood=when(p.body){1->0xe0aa1a;2->0xcf2a25;3->0xf8f4ec;else->0xffac19}
    val lean=if(pit)0f else p.steer*.092f
    val driver=if(p.body==1)-.38f else -.18f
    val bounce=if(pit)0f else .014f*sin(p.s*2.8f)-p.landing*.09f
    box(0f,.29f,0f,1.22f,.14f,1.68f,0x242326)
    for(side in listOf(-1,1))for(axle in listOf(-1,1)) {
        val x=side*(if(p.body==1).685f else .815f)
        val z=if(axle==1).77f else -.84f
        val yaw=if(!pit && axle>0) -p.steer*.31f else 0f
        val r=if(axle>0).32f else .375f
        cyl(x,r,z,r,.189f,0x17171a,yaw=yaw,sides=16)
        cyl(x+side*.195f*cos(yaw),r,z-side*.195f*sin(yaw),r*.61f,.02f,0x989792,yaw=yaw,sides=14)
        cyl(x+side*.219f*cos(yaw),r,z-side*.219f*sin(yaw),r*.38f,.02f,0x343337,yaw=yaw)
        for(i in 0..7) {
            val a=i*.7854f-p.s/r
            box(x+r*.991f*sin(a)*sin(yaw),r+r*.991f*cos(a),z+r*.991f*sin(a)*cos(yaw),.32f,.025f,.092f,0x302f31,yaw=yaw,bend=a)
        }
    }
    box(lean*.5f,.775f+bounce,driver,.52f,.53f,.43f,0x282b2f)
    for(j in listOf(-1,1)) {
        box(j*.247f,.835f+bounce,driver+.13f,.17f,.42f,.18f,hood,bend=1.19f)
        box(j*.253f,.87f,driver+.36f,.16f,.155f,.18f,0x29282a)
        if(!pit) {
            box(j*.424f,.51f,-1.15f,.23f,.07f,.08f,if(p.braking)0xff2112 else 0x9b180c,.44f)
            if(p.turbo>0f || p.slide>.24f) {
                val len=if(p.turbo>0).79f+.22f*sin(t*42) else .22f
                box(j*.39f,.29f,-1.19f-len*.5f,.138f,.12f,len,0xff9919,1f)
                box(j*.39f,.28f,-1.18f-len*.25f,.16f,.14f,len*.57f,0xffeda5,1f)
            }
        }
    }
    val y=1.185f+bounce
    for(k in -4..4) {
        val r=sqrt(1-(k*.2f).pow(2))*.355f
        box(lean,y+k*.064f,driver,r*1.82f,.07f,r*1.91f,if(k==-3)0x212121 else hood)
    }
    box(lean,y,driver+.18f,.65f,.21f,.36f,0x16191e)
    box(lean,y+.061f,driver+.365f,.52f,.026f,.01f,0x9cabad)
    box(lean,y+.283f,driver,.105f,.027f,.401f,0x282831)
    if(!pit && p.shield>0) for(k in 0..11) {
        val a=t*4+k*.5236f
        box(cos(a)*1.39f,.5f+.17f*sin(a*2),sin(a)*1.39f,.044f,.055f,.39f,0xffdf77,.65f,-a)
    }
}
private fun Mesh.gantry(t:Float) {
    for(side in listOf(-1,1)) {
        box(side*6.62f,2.65f,0f,.32f,5.3f,.53f,0x35353a)
        box(side*6.62f,1.47f,0f,.47f,1.45f,.57f,0xffa720)
    }
    box(0f,5.01f,0f,13.8f,1.17f,.51f,0x242328)
    for(i in -12..12) if(abs(i)>3)for(row in 0..1)
        box(i*.52f,4.77f+row*.49f,0f,.52f,.49f,.56f,if((i+row)%2==0)0xfbf8e8 else 0x101012)
    for(i in -1..1)drum(i*.88f,5.01f,0f,.311f,0f,.35f,if(t>=0f)0x38df85 else if(t>i-2)0xf93212 else 0x383638,.39f)
}
private fun Mesh.prop(p:Feature,t:Float) {
    when(p.kind) {
        Prop.CELL->{
            val y=1.15f+.18f*sin(t*3+p.phase)
            drum(0f,y,0f,.674f,.42f,.107f,0xffb51a,.58f,t*2.4f)
            box(0f,y,0f,.33f,.33f,.33f,0xffeea0,.66f,t*2.4f,t)
        }
        Prop.PAD,Prop.RAMP->{
            val ramp=p.kind==Prop.RAMP
            for(k in 0..9) {
                val y=if(ramp)k*.076f else .032f
                box(0f,y*.5f,-3.8f+k*.4f,3.8f,y+.05f,.412f,if(ramp)0xe97212 else 0x26a561,.18f)
                if(k%4==1) for(j in listOf(-1,1))
                    box(j*.69f,y+.057f,-3.8f+k*.4f,1.65f,.038f,.25f,0xffffff,.46f,j*.42f)
            }
        }
        Prop.BLOCK,Prop.GATE->{
            box(0f,.59f,0f,p.width*2,1.14f,.76f,0xbf2613)
            for(k in -2..2)box(k*p.width*.385f,.66f,0f,p.width*.19f,.48f,.8f,0xffffff)
            for(j in listOf(-1,1))box(j*p.width*.88f,1.23f,0f,.18f,.23f,.29f,0xffad21,.66f)
        }
        Prop.ROLLER->{
            cyl(0f,.94f,0f,.96f,1.14f,0x29282b,sides=16)
            for(i in 0..9) {
                val a=i*.6283f+t*3
                box(0f,.94f+cos(a)*.938f,sin(a)*.938f,2.26f,.12f,.18f,0xff8625,bend=a)
            }
        }
    }
}
