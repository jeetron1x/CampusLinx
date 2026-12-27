package com.campuslinx.unofficial.futsal

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.opengl.GLES30.*
import android.opengl.GLUtils
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.*
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

private const val vertex="""#version 300 es
precision highp float;
layout(location=0) in vec3 position;
layout(location=1) in vec3 normal;
layout(location=2) in vec2 uv;
layout(location=3) in vec2 weight;
uniform mat4 vp,model;
uniform vec4 motion;
uniform vec3 action;
out vec3 world,n;
out vec2 tex;
mat2 rot(float a) {return mat2(cos(a),sin(a),-sin(a),cos(a));}
void main(){
 vec3 v=position;
 vec3 N=normal;
 if(motion.w>0.){
    float t=motion.x,pace=motion.y,k=motion.z;
    float s=sign(weight.x),wave=sin(t)*s;
    float extension=step(.5,s)*k;
    float knee=smoothstep(.40,.56,.92-v.y);
    float thigh=-wave*pace*.73-extension*1.17-action.x*max(s,0.)*1.45;
    mat2 r=rot(knee*(.22+max(0.,cos(t)*s)*1.1)*pace);
    vec2 leg=r*(v.yz-vec2(.47,0.))+vec2(.47,0.);
    mat2 hip=rot(thigh);
    leg=hip*(leg-vec2(.9,0.))+vec2(.9,0.);
    v.yz=mix(v.yz,leg,abs(weight.x));
    N.yz=mix(N.yz,hip*r*N.yz,abs(weight.x));
    float a=sign(weight.y);
    mat2 arm=rot(a*sin(t)*pace*.63-.22-action.y*1.35);
    vec2 reach=v.yz;
    reach=rot(-.75*pace*smoothstep(.75,1.19,1.95-v.y))*(reach-vec2(1.14,0.))+vec2(1.14,0.);
    v.yz=mix(v.yz,arm*(reach-vec2(1.38,0.))+vec2(1.38,0.),abs(weight.y));
    N.yz=mix(N.yz,arm*N.yz,abs(weight.y));
    float spine=smoothstep(.66,1.4,v.y);
    v.z+=spine*(pace*.18-action.x*.42+k*.13);
    v.y+=abs(cos(t))*.062*pace+action.z*.015-.52*action.x;
    v.y=max(.012,v.y);
 }
 world=(model*vec4(v,1.)).xyz;
 n=normalize(mat3(model)*N);
 tex=uv;
 gl_Position=vp*vec4(world,1.);
}
"""
private const val frag="""#version 300 es
precision highp float;
in vec3 world,n;
in vec2 tex;
uniform sampler2D base;
uniform vec3 tint,eye;
uniform int kind,painted;
out vec4 color;
float stripe(float d){return 1.-smoothstep(.037,.037+max(.01,fwidth(d)),abs(d));}
void main(){
 vec3 dir=eye-world;
 float dist=length(dir);
 vec3 rgb=tint;
 if(painted==1) {
   vec4 albedo=texture(base,tex);
   if(albedo.a<.32) discard;
   rgb*=albedo.rgb;
 }
 if(kind==7){
    vec3 ray=normalize(-dir);
    float elevation=max(0.,ray.y);
    float angle=atan(ray.x,ray.z);
    vec3 sky=mix(vec3(1.,.71,.44),vec3(.16,.25,.37),smoothstep(-.08,.45,elevation));
    float sun=length(ray-normalize(vec3(.2,.15,-1.)));
    sky+=vec3(.7,.39,.14)*exp(-sun*8.)+vec3(1.,.89,.62)*(1.-smoothstep(.037,.039,sun));
    for(int i=0;i<3;i++){
        float a=angle*(12.+float(i)*4.)+float(i)*1.45;
        float seed=fract(sin(floor(a)*38.43+float(i))*879.2);
        float h=.075-.028*float(i)+seed*(.13-.028*float(i));
        float x=fract(a);
        if(ray.y<h && x>.016){
            vec3 wall=mix(vec3(.59,.43,.32),vec3(.125,.14,.16),float(i)*.42);
            wall*=.78+.24*step(.18,x);
            vec2 tile=vec2(a*5.,ray.y*55.);
            float lit=step(.68,fract(sin(dot(floor(tile),vec2(7.2,81.7)))*757.43));
            if(fract(tile.x)>.41 && fract(tile.y)>.5 && ray.y<h-.009)
                wall+=mix(vec3(-.04),vec3(.59,.37,.16),lit);
            sky=wall;
        }
    }
    if(ray.y<-.03) sky=mix(sky,vec3(.08,.115,.12),smoothstep(.03,.45,-ray.y));
    color=vec4(sky,1.); return;
 }
 if(kind==8){
    vec2 q=world.xy;
    if(abs(world.x)<11. && abs(world.z)<15.) q=world.zy;
    vec2 mesh=abs(fract(q*5.)-.5);
    float strand=smoothstep(.437,.49,max(mesh.x,mesh.y));
    color=vec4(.055,.059,.061,.09+.34*strand);return;
 }
 if(kind==1){
   vec2 p=abs(world.xz);
   float grain=fract(sin(dot(floor(world.xz*57.),vec2(7.21,15.08)))*4383.);
   float band=step(1.,mod(world.z/2.58,2.));
   rgb=vec3(.119,.346,.205)*(.93+band*.115+grain*.103);
   float mark=max(stripe(length(p)-2.34),stripe(p.y));
   mark=max(mark,stripe(max(p.x-9.65,p.y-15.5)));
   mark=max(mark,stripe(max(p.x-5.1,10.98-p.y)));
   mark=max(mark,stripe(length(vec2(p.x,p.y-15.5))-4.4)*step(p.y,11.));
   if(length(p)<.13 || length(vec2(p.x,p.y-12.))<.1) mark=1.;
   if(p.x<9.76 && p.y<15.6) rgb=mix(rgb,vec3(.92,.94,.83),mark*.92);
   rgb*=.91+.085*cos(.36*world.z)*cos(.34*world.x);
   rgb+=vec3(.146,.113,.042)*smoothstep(-8.,15.,world.x-world.z*.41);
   rgb*=.79+.21*smoothstep(0.,2.5,min(9.85-p.x,15.7-p.y));
 } else if(kind==3) {
    float d=length(tex-.5)*2.;
    if(d>1.) discard;
    color=vec4(tint,(1.-smoothstep(.48,1.,d))*.66);return;
 } else if(kind==4){
    vec2 d=abs(fract(tex*vec2(26.,15.))-.5);
    if(max(d.x,d.y)<.445) discard;
 } else if(kind==5){
    float r=length(tex-.5);
    if(r>.49 || r<.448) discard;
 } else if(kind==0 || kind==6) {
    vec3 N=normalize(n);
    float face=max(0.,dot(N,normalize(vec3(.48,.81,.45))));
    float rim=pow(1.-max(0.,dot(N,normalize(dir))),3.);
    float shine=pow(max(0.,dot(N,normalize(normalize(dir)+vec3(-.37,.88,.3)))),26.);
    rgb=rgb*(.71+face*.44)+vec3(.16,.15,.12)*rim+shine*.12;
    if(kind==6 && dist<6.) discard;
 }
 color=vec4(mix(rgb,vec3(.51,.55,.53),smoothstep(13.,56.,dist)*.56),1.);
}
"""
internal data class ViewState(val players:List<Athlete>,val ball:BallState,val self:Int,val menu:Boolean,
    val high:Boolean,val clock:Float,val scored:Float,val owner:Int,val charge:Float,val aim:Float)
private data class Part(val vao:Int,val size:Int,val texture:Int,val mode:Int,val color:FloatArray)

internal class PitchRenderer(private val assets:AssetManager):GLSurfaceView.Renderer {
    @Volatile var frame:ViewState?=null
    @Volatile var loaded=false
    @Volatile var failure=false
    private var program=0
    private var ratio=2f
    private val vp=FloatArray(16)
    private val model=FloatArray(16)
    private val cam=FloatArray(16)
    private val proj=FloatArray(16)
    private val cache=HashMap<String,Int>()
    private val textures=HashMap<String,Int>()
    private val shapes=Array(12){emptyList<Part>()}
    private lateinit var plane:Part
    private lateinit var cube:Part
    private var eyeX=0f
    private var eyeZ=6f
    private var lastView=-1
    private fun u(name:String)=cache.getOrPut(name){ glGetUniformLocation(program,name) }
    private fun buffer(size:Int)=ByteBuffer.allocateDirect(size).order(ByteOrder.LITTLE_ENDIAN)
    private fun shader(type:Int,s:String):Int {
        val a=glCreateShader(type);glShaderSource(a,s);glCompileShader(a)
        val stat=IntArray(1);glGetShaderiv(a,GL_COMPILE_STATUS,stat,0)
        check(stat[0]==1){glGetShaderInfoLog(a)}
        return a
    }
    private fun part(v:ByteBuffer,i:ByteBuffer,texture:Int=-1,mode:Int=2,c:FloatArray=FloatArray(3)):Part {
        val vao=IntArray(1);glGenVertexArrays(1,vao,0);glBindVertexArray(vao[0])
        val buf=IntArray(2);glGenBuffers(2,buf,0)
        glBindBuffer(GL_ARRAY_BUFFER,buf[0]);glBufferData(GL_ARRAY_BUFFER,v.remaining(),v,GL_STATIC_DRAW)
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,buf[1]);glBufferData(GL_ELEMENT_ARRAY_BUFFER,i.remaining(),i,GL_STATIC_DRAW)
        for(j in 0..3) {
            glEnableVertexAttribArray(j)
            glVertexAttribPointer(j,if(j<2) 3 else 2,GL_FLOAT,false,40,intArrayOf(0,12,24,32)[j])
        }
        return Part(vao[0],i.remaining()/2,texture,mode,c)
    }
    private fun primitive(flat:Boolean):Part {
        val v=buffer(8*40)
        for(k in 0..7) {
            val x=k.and(1).toFloat();val z=(k/2).and(1).toFloat()
            v.putFloat(x-.5f).putFloat(k/4-.5f).putFloat(z-.5f)
            v.putFloat(0f).putFloat(1f).putFloat(0f).putFloat(x).putFloat(z).putFloat(0f).putFloat(0f)
        }
        v.flip()
        val i=buffer(72)
        val corners=if(flat) "0132" else "013245760154237602461375"
        for(f in corners.chunked(4)) for(j in listOf(0,1,2,0,2,3)) i.putShort((f[j]-'0').toShort())
        i.flip()
        return part(v,i)
    }
    private fun loadTexture(name:String)=textures.getOrPut(name) {
        val options=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        assets.open(name).use { BitmapFactory.decodeStream(it,null,options) }
        options.inJustDecodeBounds=false
        while(max(options.outWidth,options.outHeight)/options.inSampleSize.coerceAtLeast(1)>1024)
            options.inSampleSize=options.inSampleSize.coerceAtLeast(1)*2
        val bitmap=assets.open(name).use { BitmapFactory.decodeStream(it,null,options) } ?: error(name)
        val tex=IntArray(1);glGenTextures(1,tex,0);glBindTexture(GL_TEXTURE_2D,tex[0])
        GLUtils.texImage2D(GL_TEXTURE_2D,0,bitmap,0);bitmap.recycle()
        glGenerateMipmap(GL_TEXTURE_2D)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR_MIPMAP_LINEAR)
        tex[0]
    }
    private fun load(id:Int):List<Part> {
        val raw=assets.open("futsal/$id.geo").use { it.readBytes() }
        val data=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        fun take(n:Int):ByteBuffer {
            val v=buffer(n);v.put(raw,data.position(),n);v.flip();data.position(data.position()+n);return v
        }
        return List(data.int) {
            val tex=data.int;val mode=data.int;val count=data.int;val len=data.int
            val c=FloatArray(3){data.float}
            part(take(count*40),take(len*2),if(tex<0) -1 else loadTexture("futsal/${id}_$tex.tex"),
                if(id==11 && mode==0) 6 else mode,c)
        }
    }
    override fun onSurfaceCreated(gl:GL10?,config:EGLConfig?) {
        loaded=false;cache.clear();textures.clear()
        try {
            program=glCreateProgram()
            glAttachShader(program,shader(GL_VERTEX_SHADER,vertex));glAttachShader(program,shader(GL_FRAGMENT_SHADER,frag))
            glLinkProgram(program)
            val result=IntArray(1);glGetProgramiv(program,GL_LINK_STATUS,result,0)
            check(result[0]==1){glGetProgramInfoLog(program)}
            glUseProgram(program);glEnable(GL_DEPTH_TEST);glEnable(GL_BLEND)
            glBlendFunc(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA)
            cube=primitive(false);plane=primitive(true)
            for(id in shapes.indices) shapes[id]=load(id)
            loaded=true
        } catch(ex:Exception) { failure=true;android.util.Log.e("Futsal","Pitch setup",ex) }
    }
    override fun onSurfaceChanged(gl:GL10?,w:Int,h:Int) { ratio=w.toFloat()/h;glViewport(0,0,w,h) }
    private fun pose(x:Float,y:Float,z:Float) {
        Matrix.setIdentityM(model,0);Matrix.translateM(model,0,x,y,-z)
    }
    private fun render(p:Part,col:Int=-1,mode:Int=p.mode) {
        glUniformMatrix4fv(u("model"),1,false,model,0)
        glUniform1i(u("kind"),mode)
        glUniform1i(u("painted"),if(p.texture<0) 0 else 1)
        if(p.texture>=0) glBindTexture(GL_TEXTURE_2D,p.texture)
        if(col<0) glUniform3fv(u("tint"),1,p.color,0)
        else glUniform3f(u("tint"),(col shr 16)/255f,((col shr 8) and 255)/255f,(col and 255)/255f)
        glBindVertexArray(p.vao);glDrawElements(GL_TRIANGLES,p.size,GL_UNSIGNED_SHORT,0)
    }
    private fun box(x:Float,y:Float,z:Float,w:Float,h:Float,d:Float,c:Int) {
        pose(x,y,z);Matrix.scaleM(model,0,w,h,d);render(cube,c)
    }
    private fun disc(x:Float,z:Float,w:Float,h:Float,col:Int=0x091a16,mode:Int=3) {
        pose(x,if(mode==5) .047f else .032f,z);Matrix.scaleM(model,0,w,.001f,h);render(plane,col,mode)
    }
    private fun player(p:Athlete,t:Float,celebrate:Boolean) {
        val speed=min(1f,hypot(p.vx,p.vz)*.18f)
        val jump=if(celebrate) abs(sin(t*6+p.id)) else 0f
        pose(p.x,jump*.43f,p.z)
        Matrix.rotateM(model,0,180-p.angle*57.29578f,0f,1f,0f)
        val dive=sin(p.dive*6.684f)
        Matrix.rotateM(model,0,dive*sign(p.vx)*56f,0f,0f,1f)
        glUniform4f(u("motion"),p.stride,speed,sin(p.kick*8.267f),1f)
        glUniform3f(u("action"),sin(p.slide*7.662f),max(jump,dive),sin(t*2+p.id))
        for(part in shapes[p.model]) render(part)
        glUniform4f(u("motion"),0f,0f,0f,0f)
    }
    override fun onDrawFrame(gl:GL10?) {
        glClearColor(.91f,.7f,.48f,1f);glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        if(!loaded) return
        val f=frame ?: return
        val p=f.players[f.self];val b=f.ball
        val high=f.high
        val view=if(f.menu) 0 else if(high) 2 else 1
        val focusX=if(f.menu) -1.06f else if(high) p.x*.41f+b.x*.59f else p.x*.69f+b.x*.31f
        val focusZ=if(f.menu) 0f else p.z*.52f+b.z*.48f
        val k=if(lastView!=view) 1f else .16f
        lastView=view
        eyeX+=(focusX-eyeX)*k
        val targetZ=if(f.menu) 2.38f else (if(high) 11.3f else 5.85f)-min(p.z,b.z)
        eyeZ+=(targetZ-eyeZ)*k
        val ey=if(f.menu) 1.21f else if(high) 14.4f else 4.7f+abs(p.z-b.z)*.29f
        val offset=if(f.menu || high) 0f else 1.48f
        glUniform3f(u("eye"),eyeX+offset,ey,eyeZ)
        Matrix.setLookAtM(cam,0,eyeX+offset,ey,eyeZ,eyeX-.04f,if(f.menu) 1.05f else .56f,
            if(f.menu) 0f else -focusZ-(if(high) 2f else 2.29f),0f,1f,0f)
        Matrix.perspectiveM(proj,0,if(f.menu) 52f else if(high) 59f else 56f,ratio,.09f,100f)
        Matrix.multiplyMM(vp,0,proj,0,cam,0)
        pose(0f,0f,0f)
        glUniformMatrix4fv(u("vp"),1,false,vp,0)
        pose(0f,0f,0f);Matrix.scaleM(model,0,83f,78f,86f)
        render(cube,0xffffff,7)
        pose(0f,0f,0f)
        for(part in shapes[11]) render(part)
        for(s in listOf(-1f,1f)) {
            if(eyeZ*s> -17f) {
                box(0f,4.78f,s*17.2f,22f,.075f,.09f,0x353636)
                box(0f,.94f,s*17.2f,22f,.6f,.12f,0x1b2226)
                for(j in -4..4) {
                    box(j*2.67f,2.4f,s*17.2f,.064f,4.8f,.064f,0x33383a)
                    box(j*2.67f,.94f,s*17.12f,2.56f,.084f,.078f,if(j%2==0) 0xfcaa50 else 0xd5dad0)
                }
                pose(0f,2.38f,s*17.22f);Matrix.rotateM(model,0,90f,1f,0f,0f)
                Matrix.scaleM(model,0,21.7f,.01f,4.75f);render(plane,0xffffff,8)
            }
            box(s*10.25f,4.78f,0f,.085f,.09f,34.4f,0x353636)
            box(s*10.25f,2.67f,0f,.059f,.053f,34.4f,0x353636)
            if(eyeX*s<9.5f){
                pose(s*10.29f,2.38f,0f);Matrix.rotateM(model,0,90f,0f,0f,1f)
                Matrix.scaleM(model,0,4.75f,.01f,34.4f);render(plane,0xffffff,8)
            }
        }
        for(s in listOf(-1f,1f)) {
            val z=s*END
            val behind=(eyeZ*s< -END && !f.menu)
            if(!behind) {
                val depth=1.12f+.32f*f.scored
                pose(0f,BAR*.5f,z+s*depth)
                Matrix.rotateM(model,0,90f,1f,0f,0f)
                Matrix.scaleM(model,0,POST*2,.01f,BAR);render(plane,0xcad5c7,4)
                for(q in listOf(-1,1)) {
                    pose(q*POST,BAR*.5f,z+s*depth*.5f)
                    Matrix.rotateM(model,0,90f,0f,0f,1f)
                    Matrix.scaleM(model,0,BAR,.01f,depth);render(plane,0xcad5c7,4)
                    box(q*POST,BAR*.5f,z,.11f,BAR,.11f,0xfffbed)
                }
                box(0f,BAR,z,POST*2+.11f,.11f,.11f,0xfffbed)
            }
            for(j in -5..5) {
                val c=if(j%2==0) 0x152125 else 0x273737
                box(s*9.75f,.29f,j*2.88f,.18f,.58f,2.85f,c)
                box(s*9.75f,.6f,j*2.88f,.19f,.04f,2.85f,if(j%2==0) 0xffb345 else 0xfff8e1)
                if(j%3==0) {
                    box(s*10.25f,2.35f,j*2.88f,.095f,4.7f,.095f,0x283234)
                    box(s*10.25f,4.72f,j*2.88f,.21f,.23f,2.48f,0xfff3d6)
                }
            }
            if(!behind) for(q in listOf(-1,1)) box(q*5.84f,.31f,z,7.79f,.62f,.13f,0x17252a)
        }
        if(f.charge>=0 && f.owner==p.id) {
            val aim=if(abs(f.aim)<.09f) (if(p.x>0) -.88f else .88f) else (f.aim*1.57f).coerceIn(-1f,1f)
            val tx=1.53f*aim
            for(j in 1..16) {
                val a=j/17f
                disc(p.x+(tx-p.x)*a,p.z+(END-p.z)*a,.19f,.19f,if(a<f.charge) 0xffbc48 else 0xffffff,5)
            }
            box(tx,1.03f,END,.09f,1.85f,.08f,0xffb340)
        }
        for(a in f.players) {
            if(f.menu && a.id!=f.self) continue
            val athlete=if(f.menu) a.copy(x=0f,z=0f,angle=3.54f+.25f*sin(f.clock*.58f)) else a
            disc(athlete.x+.12f,athlete.z,1.26f,.87f)
            if(!f.menu) {
                val teamColor=if(a.side>0) 0xf6f3de else 0xff5931
                val r=if(a.id==f.self) 1.56f else 1.09f
                disc(a.x,a.z,r,r,if(a.id==f.self) 0xffc340 else teamColor,5)
                val h=if(a.id==f.self) 2.35f else 2.21f
                box(a.x,h,a.z,.45f,.065f,.07f,if(a.id==f.self) 0xffc340 else teamColor)
                if(a.id==f.self) box(a.x,h-.084f,a.z,.17f,.075f,.07f,0xffc340)
            }
            player(athlete,f.clock,f.scored*a.side>0)
        }
        val x=if(f.menu) -.41f else b.x;val z=if(f.menu) -.13f else b.z
        disc(x,z,.5f,.41f)
        if(!f.menu) disc(x,z,.67f,.67f,0xfffdec,5)
        pose(x,if(f.menu) BALL else b.y,z)
        Matrix.rotateM(model,0,if(f.menu) f.clock*18f else -b.rotation*57.29578f,1f,0f,.24f)
        for(part in shapes[10]) render(part)
    }
}
