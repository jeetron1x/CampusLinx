package com.campuslinx.unofficial.physics

import android.opengl.GLES20.*
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.util.Log
import com.campuslinx.unofficial.archive.Mesh
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

private const val VERT="""
attribute vec3 pos;
attribute vec3 paint;
attribute vec4 detail;
uniform mat4 vp;
varying vec3 p,col;
varying vec4 face;
void main(){
 p=pos;col=paint;face=detail;
 gl_Position=vp*vec4(pos.x,pos.y,-pos.z,1.);
}
"""
private const val FRAG="""
precision highp float;
varying vec3 p,col;
varying vec4 face;
uniform vec4 occluders[16];
uniform vec2 lamp;
void main(){
 vec2 uv=p.xz;
 vec2 q=abs(uv);
 vec3 albedo=col;
 float shade=1.;
 if(p.y<.005){
   vec2 grid=abs(fract(uv+.5)-.5);
   float joint=smoothstep(.477,.497,max(grid.x,grid.y));
   albedo*=1.-joint*.26;
   float edge=min(7.5-q.x,4.55-q.y);
   shade*=.66+.34*smoothstep(0.,.65,edge);
   if(edge>.16 && edge<.34) albedo=mix(vec3(.17),vec3(.94,.62,.18),step(.5,fract((p.x+p.z)*1.8)));
   float circle=abs(length(uv-vec2(-4.85,1.05))-1.18);
   if(circle<.028 || abs(q.x-1.68)<.021 && q.y>1.) albedo=vec3(.81);
   for(int i=0;i<16;i++){
     vec4 s=occluders[i];
     vec2 d=abs(uv-s.xy-vec2(.09,-.12))-s.zw;
     float ao=length(max(vec2(0.),d));
     shade*=1.-.5*(1.-smoothstep(.0,.39,ao));
   }
 }
 vec2 delta=uv-lamp;
 float focus=exp(-.34*dot(delta,delta));
 float grain=fract(sin(dot(floor(face.zw*77.),vec2(91.27,25.13)))*3981.);
 vec3 light=vec3(.89,.93,.96)+vec3(.34,.21,.046)*focus;
 float vignette=1.-.13*dot(uv,uv)/74.;
 vec3 rgb=albedo*(light*face.x*shade*vignette*(.98+.035*grain)+face.y);
 gl_FragColor=vec4(rgb,1.);
}
"""
private const val DARK=0x24272a
private const val METAL=0x5a6167
private const val WHITE=0xf0efe9
private const val GOLD=0xffad26
private val colors=intArrayOf(GOLD,0xfc6341,0xe5e6dd,0x91b16f)

internal class LabRenderer:GLSurfaceView.Renderer {
    @Volatile var frame:LabFrame?=null
    @Volatile var local=0
    @Volatile var failed=false
    @Volatile var fps=0f
    @Volatile var frames=0L
    @Volatile var ready=false
    private var measured=0L
    private var counted=0
    private val mesh=Mesh(46000)
    private val pv=FloatArray(16)
    private val shades=FloatArray(64)
    private var program=0
    private fun shader(type:Int,source:String):Int {
        val id=glCreateShader(type);glShaderSource(id,source);glCompileShader(id)
        val status=IntArray(1);glGetShaderiv(id,GL_COMPILE_STATUS,status,0)
        check(status[0]==1){glGetShaderInfoLog(id)}
        return id
    }
    override fun onSurfaceCreated(gl:GL10?,config:EGLConfig?) {
        ready=false
        try {
            program=glCreateProgram()
            glAttachShader(program,shader(GL_VERTEX_SHADER,VERT))
            glAttachShader(program,shader(GL_FRAGMENT_SHADER,FRAG))
            listOf("pos","paint","detail").forEachIndexed { i,s-> glBindAttribLocation(program,i,s) }
            glLinkProgram(program)
            val ok=IntArray(1);glGetProgramiv(program,GL_LINK_STATUS,ok,0)
            check(ok[0]==1){glGetProgramInfoLog(program)}
            glUseProgram(program);glEnable(GL_DEPTH_TEST)
            glClearColor(.026f,.03f,.035f,1f)
            ready=true
        } catch(e:Exception) { failed=true;Log.e("PhysicsLab","Renderer",e) }
    }
    override fun onSurfaceChanged(gl:GL10?,width:Int,height:Int) {
        glViewport(0,0,width,height)
        val aspect=width.toFloat()/height
        val h=max(5.93f,10.2f/aspect)
        val proj=FloatArray(16);val view=FloatArray(16)
        Matrix.orthoM(proj,0,-h*aspect,h*aspect,-h,h,.1f,70f)
        Matrix.setLookAtM(view,0,0f,21.45f,15.5f,0f,.45f,0f,0f,1f,0f)
        Matrix.multiplyMM(pv,0,proj,0,view,0)
    }
    override fun onDrawFrame(gl:GL10?) {
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        if(!ready || failed) return
        val f=frame ?: return
        val me=local.coerceIn(0,3)
        val lamp=f.things.first { it.kind==Kind.LAMP }
        glUniform2f(glGetUniformLocation(program,"lamp"),lamp.x,lamp.z)
        for(i in 0..15) {
            val b=f.things.getOrNull(i)
            val k=i*4
            if(b==null || !b.alive) {shades[k]=99f;continue}
            shades[k]=b.x;shades[k+1]=b.z
            shades[k+2]=when(b.kind) { Kind.DOOR->abs(cos(b.angle));Kind.LAMP->.15f;else->b.w }
            shades[k+3]=if(b.kind==Kind.DOOR) abs(sin(b.angle)) else b.d
        }
        glUniform4fv(glGetUniformLocation(program,"occluders[0]"),16,shades,0)
        glUniformMatrix4fv(glGetUniformLocation(program,"vp"),1,false,pv,0)
        val buf=mesh.buffer
        buf.clear()
        mesh.lab(f,me)
        val size=buf.position()/10
        for(i in 0..2) {
            buf.position(i*3)
            glEnableVertexAttribArray(i);glVertexAttribPointer(i,if(i==2) 4 else 3,GL_FLOAT,false,40,buf)
        }
        glDrawArrays(GL_TRIANGLES,0,size)
        frames++
        val now=System.nanoTime()
        counted++
        if(now-measured>=1000000000L) {
            fps=counted*1e9f/(now-measured);counted=0;measured=now
        }
    }
}

private fun Mesh.lab(f:LabFrame,me:Int) {
    box(0f,-.19f,0f,15.4f,.378f,9.6f,0x96999c)
    box(0f,-.38f,0f,15.55f,.1f,9.74f,0x35373b)
    for(side in listOf(-1f,1f)) {
        box(side*7.59f,.46f,0f,.18f,1f,9.45f,0x51565a)
        box(side*7.59f,1f,0f,.22f,.085f,9.45f,0xc5c8c9)
        for(k in -2..2) box(side*7.46f,.47f,k*2f,.17f,1.08f,.2f,DARK)
        box(0f,.09f,side*4.65f,15.2f,.18f,.19f,DARK)
    }
    for(k in -6..6) {
        box(k*1.16f,.81f,4.71f,1.14f,1.65f,.23f,if(k%2==0) 0x53575b else 0x616569)
        box(k*1.16f,1.65f,4.71f,1.15f,.09f,.3f,0x93999d)
        if(k%3==0) {
            box(k*1.16f,1.4f,4.53f,1.7f,.21f,.24f,DARK)
            box(k*1.16f,1.37f,4.39f,1.56f,.09f,.08f,WHITE,.65f)
        }
    }
    for(k in -2..2) box(-2.62f,.016f,1.1f+k*.51f,.072f,.028f,.29f,WHITE)
    for(i in 0..12) {
        val a=i*.12f
        box(cos(a)*2,.018f,sin(a)*2,.14f,.018f,.055f,0xe3ded0,yaw=-a+1.57f)
    }
    for((i,b) in f.things.withIndex()) if(b.alive) with(b) {
        val active=i==f.targets[me]
        val accent=if(active) GOLD else WHITE
        if(active && !player) for(a in 0..19) {
            val theta=a*.314159f
            val r=max(w,d)+.29f
            box(x+r*sin(theta),.037f,z+r*cos(theta),.16f,.028f,.061f,GOLD,.34f,theta)
        }
        when(kind) {
            Kind.PLAYER -> worker(b,i,f,me)
            Kind.BOX,Kind.FRAGILE,Kind.HEAVY -> {
                val fragile=kind==Kind.FRAGILE
                val heavy=kind==Kind.HEAVY
                val c=when {fragile->0xbf6244;heavy->0x383b3e;else->0xc4c4c0}
                val trim=if(fragile) 0x682e24 else if(heavy) 0xe19b30 else 0x52575e
                box(x,y+height/2,z,2*w-.03f,height-.035f,2*d-.03f,c)
                for(side in listOf(-1,1)) {
                    box(x,y+height*.5f,z+side*(d-.02f),2*w,.11f,.046f,trim)
                    box(x+side*w*.69f,y+height*.5f,z,.082f,height+.015f,d*2+.012f,trim)
                    if(heavy) box(x+side*(w+.035f),y+.61f,z,.1f,.16f,.6f,DARK)
                }
                box(x,y+height+.016f,z,w*.83f,.022f,d*.85f,if(fragile) 0xffd4b2 else accent,.12f)
                if(fragile) for(k in listOf(-1,1)) box(x,y+height+.045f,z,.13f,.05f,1.43f,trim,yaw=k*.7854f)
                if(heavy) for(k in -1..1) box(x+.17f*k,y+height+.05f,z,.084f,.042f,.32f,DARK,yaw=.32f)
                if(grip!=0) box(x,y+height+.052f,z,.14f,.073f,.14f,GOLD,.35f)
            }
            Kind.CHIP -> box(x,y+.09f,z,.18f,.16f,.17f,if(i%2==0) 0xae4b2d else 0xf7a15e,yaw=angle)
            Kind.WALL -> {
                box(x,height/2,z,w*2,height,d*2,METAL)
                box(x,height,z,w*2+.035f,.095f,d*2+.035f,0xaaaeb0)
                for(side in listOf(-1f,1f)) box(x+side*(w-.062f),height*.5f,z,.13f,height,d*2+.055f,DARK)
            }
            Kind.DOOR -> {
                box(x,1f,z,2f,2.03f,.16f,0x333b42,yaw=-angle)
                box(x,1.87f,z,2.04f,.17f,.22f,accent,yaw=-angle)
                box(0f,1f,0f,.22f,2.25f,.22f,DARK)
                for(k in -2..2) box(x+k*.31f*cos(angle),.87f,z+k*.31f*sin(angle),.185f,1.41f,.17f,0x53616b,yaw=-angle)
                box(x*1.76f,1.07f,z*1.76f,.17f,.31f,.39f,GOLD,.26f,-angle)
            }
            Kind.DRAWER -> {
                box(x,y,z,w*2,.11f,d*2,DARK)
                for(s in listOf(-1,1)) box(x+s*(w-.04f),y+.22f,z,.08f,.46f,d*2,WHITE)
                box(x,y+.22f,z-d,w*2,.48f,.09f,accent)
                box(x,y+.27f,z-d-.095f,.61f,.09f,.14f,DARK)
            }
            Kind.LAMP -> {
                box(5.28f,3.39f,1.94f,.52f,.13f,.5f,DARK)
                for(j in 1..16) box(5.28f+(x-5.28f)*j/16,3.36f+(y-3.15f)*j/16,z,.064f,.13f,.064f,DARK)
                box(x,y+.25f,z,.78f,.32f,.67f,if(active) GOLD else DARK)
                box(x,y+.062f,z,.69f,.085f,.58f,0xffda87,1.2f)
                box(x,y+.422f,z,.56f,.044f,.45f,0xf7b742,.2f)
                box(x,y+.46f,z,.24f,.074f,.19f,DARK)
                box(x,y+.21f,z-.338f,.59f,.106f,.04f,0xffdc77,.8f)
            }
        }
    }
}
private fun Mesh.worker(p:Body,i:Int,f:LabFrame,me:Int) {
    val a=p.angle;val c=cos(a);val s=sin(a)
    val run=min(1f,hypot(p.vx,p.vz)/4f)
    val step=sin(p.stride)*run
    val lean=min(.36f,hypot(p.vx,p.vz)*.033f)
    val down=if(p.stun>0) min(1f,p.stun*3f) else 0f
    val lift=if(f.things.any { it.grip and (1 shl i)!=0 }) 1f else 0f
    val breath=sin(f.tick*.052f+i)*.014f+abs(step)*.047f
    val coat=colors[i]
    fun part(dx:Float,y:Float,dz:Float,w:Float,h:Float,d:Float,color:Int,bend:Float=0f) {
        val forward=dz+max(0f,y-.58f)*lean
        val tilt=down*1.26f
        val offset=forward*cos(tilt)-y*sin(tilt)
        box(p.x+c*dx+s*offset, max(.11f,y*cos(tilt)+forward*sin(tilt)+down*.14f),
            p.z-s*dx+c*offset,w,h,d,color,0f,a,bend-tilt)
    }
    if(i==me) for(k in 0..19) {
        val r=k*.314159f
        box(p.x+.566f*sin(r),.039f,p.z+.566f*cos(r),.18f,.021f,.056f,WHITE,.38f,r)
    }
    for(side in listOf(-1,1)) {
        val stride=step*side
        part(side*.15f,.349f+.082f*abs(stride),stride*.135f,.235f,.48f,.26f,DARK,-stride*.62f)
        part(side*.15f,.13f+max(0f,stride)*.14f,.076f+stride*.22f,.25f,.21f,.37f,0x17191b)
        part(side*.371f,.855f+.18f*lift,.065f-stride*.21f*(1-lift)+lift*.24f,.203f,.46f,.22f,coat,stride*.59f-lift*1.12f)
        part(side*.38f,.68f+lift*.56f,.11f-stride*.27f*(1-lift)+lift*.45f,.23f,.22f,.24f,WHITE)
    }
    part(0f,.83f+breath,0f,.57f,.62f,.44f,coat,lean)
    part(0f,.76f+breath,0f,.59f,.1f,.465f,WHITE)
    part(0f,1.285f+breath,0f,.54f,.43f,.48f,DARK)
    part(0f,1.32f+breath,.219f,.45f,.155f,.105f,0xdce4e6)
    part(0f,1.52f+breath,.045f,.65f,.14f,.64f,coat)
    part(0f,1.63f+breath,0f,.53f,.12f,.51f,coat)
    part(0f,1.68f+breath,0f,.116f,.06f,.47f,WHITE)
}
