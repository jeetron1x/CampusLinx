package com.campuslinx.unofficial.kitchen

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.opengl.GLES20.*
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import android.util.Log
import com.campuslinx.unofficial.archive.Mesh
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

// Kitchen Chaos renderer - the Poppy Playtime pass.
//
// Fixed tilted top-down camera that always shows the whole kitchen; nothing here follows the player.
// Three passes every frame:
//   1. textured pass (checker floor, Backrooms wallpaper walls, Playtime posters, cutting board,
//      Mommy Long Legs from the baked glTF poses) with a two-tone light and a global dim tint that
//      the power-cut event drives,
//   2. coloured pass (stations, props, ingredients/dishes, the Playtime worker chefs, fire, rat,
//      steam and highlight rings) from the shared Mesh batcher,
//   3. blended pass for the soft blob shadows under every character and object.

private const val VERT="""
attribute vec3 pos;
attribute vec3 paint;
attribute vec4 detail;
uniform mat4 vp;
varying vec3 col;
varying vec4 face;
void main(){
 col=paint;face=detail;
 // Negate x and z: the sim's +x is screen-right and +z is toward the camera (bottom of screen).
 gl_Position=vp*vec4(-pos.x,pos.y,-pos.z,1.);
}
"""
private const val FRAG="""
precision highp float;
varying vec3 col;
varying vec4 face;
uniform vec3 uTint;
void main(){
 // Two-tone light from the upper right: one bright tone, one shade tone, no gradients.
 float tone=face.x<.80 ? .70 : 1.06;
 vec3 key=vec3(1.03,.995,.95);
 vec3 rgb=col*(tone*key)+col*face.y;
 gl_FragColor=vec4(rgb*uTint,1.);
}
"""
private const val TEX_VERT="""
attribute vec3 pos;
attribute vec3 nrm;
attribute vec2 uv;
uniform mat4 vp;
varying vec2 vUv;
varying vec3 vN;
void main(){
 vUv=uv;vN=vec3(-nrm.x,nrm.y,nrm.z);
 gl_Position=vp*vec4(-pos.x,pos.y,-pos.z,1.);
}
"""
private const val TEX_FRAG="""
precision highp float;
uniform sampler2D tex;
uniform vec3 uTint;
varying vec2 vUv;
varying vec3 vN;
void main(){
 vec3 c=texture2D(tex,vUv).rgb;
 // Two-tone-ish key light: tops brightest, the camera-facing side a touch softer.
 float l=clamp(.78+.26*max(0.,dot(normalize(vN),normalize(vec3(.40,.80,.45)))),.0,1.15);
 gl_FragColor=vec4(c*l*uTint,1.);
}
"""
private const val SHADE_FRAG="""
precision mediump float;
varying vec4 face;
void main(){
 // face.y carries the blob's opacity (passed through Mesh glow).
 gl_FragColor=vec4(.05,.05,.07,face.y);
}
"""

// ---- Palette (warm diner colours with Playtime toy accents) ----
private const val FLOOR_EDGE=0x5b2f2a
private const val BASE=0x2a2320
private const val WAINSCOT=0xb23430
private const val WAINSCOT_DARK=0x7c221f
private const val WALL_TOP=0xf3e6c6
private const val WALL_DARK=0x5a2a26
private const val CREAM=0xfbeedd
private const val INK=0x2a2622
private const val STEEL=0xc7ccd3
private const val STEEL_DARK=0x5d646d
private const val OVEN=0x24272d
private const val TEAL=0x2f8e8a
private const val TEAL_DARK=0x1e5f5e
private const val WOOD=0xc08a4c
private const val WOOD_DARK=0x8a5c2c
private const val RED=0xc0392f
private const val RED_DARK=0x8a2620
private const val GOLD=0xf2b134
private const val BLUE=0x2d6fb8
private const val BLUE_DARK=0x1d4675
private const val GLOVE=0x2f86e0
private const val GLOVE_DARK=0x1f5da8
private const val SHIRT=0xf2e6cf
private const val SKIN=0xe9c7a3
private const val HAIR=0x3a2a22
private const val BOOT=0x2a2f38
private const val SHADOW=0x000000
private const val STEAM=0xf4f1ea
private const val SMOKE=0x4a4644

// Hat colour per player (four Playtime workers, matching the Physics Lab player order).
internal val CHEF_ACCENTS=intArrayOf(0xf2a93b,0xef6a4c,0x35b5c8,0x7fc65a)
// Plate rim colours for the four dishes.
internal val DISH_COLORS=ITEM_COLORS

// Fixed camera: 52.8 degrees down, room centred a little above the middle of the screen so the
// HUD strip at the bottom never covers the floor.
private const val CAM_X=0f
private const val CAM_Y=12.0f
private const val CAM_Z=9.2f
private const val LOOK_X=0f
private const val LOOK_Y=.6f
private const val LOOK_Z=.55f
private const val BASE_FOV=33.0
private const val REF_ASPECT=2436f/1080f

internal class KitchenRenderer:GLSurfaceView.Renderer {
    @Volatile var frame:KitchenFrame?=null
    @Volatile var local=0
    @Volatile var failed=false
    @Volatile var fps=0f
    @Volatile var frames=0L
    @Volatile var ready=false
    var assets:AssetManager?=null
    private var measured=0L
    private var counted=0
    private val mesh=Mesh(120000)
    private val shade=Mesh(16000)
    private val pv=FloatArray(16)
    private val proj=FloatArray(16)
    private val view=FloatArray(16)
    private var solid=0
    private var shadow=0
    private var texProg=0
    private var uTintSolid=-1
    private var uTintTex=-1
    private var uTex=-1
    private var uTintShadow=-1
    // Texture ids: 0 floor, 1 wall, 2 poster, 3 wood, 4..6 Mommy parts.
    private val texture=IntArray(7)
    private val batch=Array(4) { TexBatch(4096) }
    private var mommy:MommyModel?=null
    private val mommyBatch=TexBatch(9000)
    private val tint=FloatArray(3)
    private val dimTint=FloatArray(3)

    private fun shader(type:Int,source:String):Int {
        val id=glCreateShader(type);glShaderSource(id,source);glCompileShader(id)
        val status=IntArray(1);glGetShaderiv(id,GL_COMPILE_STATUS,status,0)
        check(status[0]==1){glGetShaderInfoLog(id)}
        return id
    }
    private fun program(vs:String,fs:String,attrs:List<String>):Int {
        val p=glCreateProgram()
        glAttachShader(p,shader(GL_VERTEX_SHADER,vs))
        glAttachShader(p,shader(GL_FRAGMENT_SHADER,fs))
        attrs.forEachIndexed { i,s-> glBindAttribLocation(p,i,s) }
        glLinkProgram(p)
        val ok=IntArray(1);glGetProgramiv(p,GL_LINK_STATUS,ok,0)
        check(ok[0]==1){glGetProgramInfoLog(p)}
        return p
    }
    private fun loadTexture(name:String):Int {
        val am=assets ?: error("no assets")
        val bmp=am.open("kitchen/$name").use { BitmapFactory.decodeStream(it) } ?: error("missing $name")
        val ids=IntArray(1);glGenTextures(1,ids,0)
        glBindTexture(GL_TEXTURE_2D,ids[0])
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_REPEAT)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_REPEAT)
        GLUtils.texImage2D(GL_TEXTURE_2D,0,bmp,0)
        bmp.recycle()
        return ids[0]
    }
    override fun onSurfaceCreated(gl:GL10?,config:EGLConfig?) {
        ready=false
        try {
            solid=program(VERT,FRAG,listOf("pos","paint","detail"))
            shadow=program(VERT,SHADE_FRAG,listOf("pos","paint","detail"))
            texProg=program(TEX_VERT,TEX_FRAG,listOf("pos","nrm","uv"))
            uTintSolid=glGetUniformLocation(solid,"uTint")
            uTintShadow=glGetUniformLocation(shadow,"uTint")
            uTintTex=glGetUniformLocation(texProg,"uTint")
            uTex=glGetUniformLocation(texProg,"tex")
            texture[0]=loadTexture("floor.jpg")
            texture[1]=loadTexture("wall.jpg")
            texture[2]=loadTexture("poster.jpg")
            texture[3]=loadTexture("wood.jpg")
            val am=assets
            if(am!=null) {
                for(k in 0..2) texture[4+k]=loadTexture("mommy_$k.jpg")
                mommy=MommyModel.load(am)
            }
            glEnable(GL_DEPTH_TEST)
            glDisable(GL_CULL_FACE)
            glClearColor(.07f,.05f,.05f,1f)
            ready=true
        } catch(e:Exception) { failed=true;Log.e("KitchenChaos","Renderer",e) }
    }
    override fun onSurfaceChanged(gl:GL10?,width:Int,height:Int) {
        glViewport(0,0,width,height)
        val aspect=width.toFloat()/height
        // Keep the same horizontal coverage on narrower screens (16:9 tablets) by widening the
        // vertical lens, so the whole room stays in view on every device.
        val fovV=if(aspect<REF_ASPECT) 2.0*atan(tan(Math.toRadians(BASE_FOV/2))*(REF_ASPECT/aspect).toDouble()) else Math.toRadians(BASE_FOV)
        Matrix.perspectiveM(proj,0,Math.toDegrees(fovV).toFloat(),aspect,.5f,60f)
        // World z is negated in the shader, so the eye sits on +z looking back toward -z.
        Matrix.setLookAtM(view,0,CAM_X,CAM_Y,-CAM_Z,LOOK_X,LOOK_Y,-LOOK_Z,0f,1f,0f)
        Matrix.multiplyMM(pv,0,proj,0,view,0)
    }
    private fun bindTex(buf:FloatBuffer) {
        for(i in 0..2) {
            buf.position(i*3)
            glEnableVertexAttribArray(i)
            glVertexAttribPointer(i,if(i==2) 2 else 3,GL_FLOAT,false,32,buf)
        }
    }
    private fun drawTexBatch(b:TexBatch,tid:Int) {
        val count=b.count()
        if(count==0) return
        glBindTexture(GL_TEXTURE_2D,tid)
        bindTex(b.buffer)
        glDrawArrays(GL_TRIANGLES,0,count)
    }
    /** Draw one part (vertex run) of a multi-texture batch. */
    private fun drawTexRange(b:TexBatch,k:Int,tid:Int) {
        val start=b.partStart[k];val count=b.partCount[k]
        if(count==0) return
        glBindTexture(GL_TEXTURE_2D,tid)
        bindTex(b.buffer)
        glDrawArrays(GL_TRIANGLES,start,count)
    }
    override fun onDrawFrame(gl:GL10?) {
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        if(!ready || failed) return
        frames++
        val now=System.nanoTime()
        counted++
        if(now-measured>=1000000000L) { fps=counted*1e9f/(now-measured);counted=0;measured=now }
        val f=frame ?: return
        val t=f.tick*STEP

        // Power cut: a flickering cold dim (the whole scene is tinted, lights included).
        val p=f.power.coerceIn(0f,1f)
        val flicker=1f-.07f*sin(t*37f)*p
        val k=(1f-.66f*p)*flicker
        dimTint[0]=1f-.28f*p;dimTint[1]=1f-.24f*p;dimTint[2]=1f-.10f*p
        tint[0]=dimTint[0]*k;tint[1]=dimTint[1]*k;tint[2]=dimTint[2]*k

        // ---- 1. Textured pass: floor, walls, posters, cutting board ----
        glUseProgram(texProg)
        glUniformMatrix4fv(glGetUniformLocation(texProg,"vp"),1,false,pv,0)
        glUniform1i(uTex,0)
        glUniform3fv(uTintTex,1,tint,0)
        glActiveTexture(GL_TEXTURE0)
        for(i in 0..3) batch[i].reset()
        texRoom(batch[0],batch[1],batch[2],batch[3])
        for(i in 0..3) drawTexBatch(batch[i],texture[i])
        val m=mommy
        if(m!=null && f.mommy.active) {
            // Mommy is textured, so she is drawn here, after the room textures.
            mommyBatch.reset()
            m.emit(f.mommy,mommyBatch,t)
            glUseProgram(texProg)
            glUniformMatrix4fv(glGetUniformLocation(texProg,"vp"),1,false,pv,0)
            glUniform1i(uTex,0)
            glUniform3fv(uTintTex,1,if(p>0f) tint else floatArrayOf(1.04f,1.02f,.99f),0)
            glActiveTexture(GL_TEXTURE0)
            for(k in 0..2) drawTexRange(mommyBatch,k,texture[4+k])
        }

        // ---- 2. Coloured pass ----
        val buf=mesh.buffer
        buf.clear()
        mesh.room(f)
        mesh.props(f,t)
        mesh.stations(f,t)
        mesh.effects(f,t)
        mesh.chefModels(f)
        val solidCount=buf.position()/10
        glUseProgram(solid)
        glUniformMatrix4fv(glGetUniformLocation(solid,"vp"),1,false,pv,0)
        glUniform3fv(uTintSolid,1,tint,0)
        bindSolid(buf)
        glDrawArrays(GL_TRIANGLES,0,solidCount)

        // ---- 3. Soft blob shadows, blended over the floor ----
        val sb=shade.buffer
        sb.clear()
        shade.blobs(f)
        val shadowCount=sb.position()/10
        glUseProgram(shadow)
        glUniformMatrix4fv(glGetUniformLocation(shadow,"vp"),1,false,pv,0)
        glEnable(GL_BLEND);glBlendFunc(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA);glDepthMask(false)
        bindSolid(sb)
        glDrawArrays(GL_TRIANGLES,0,shadowCount)
        glDepthMask(true);glDisable(GL_BLEND)
    }
    private fun bindSolid(buf:FloatBuffer) {
        for(i in 0..2) {
            buf.position(i*3)
            glEnableVertexAttribArray(i)
            glVertexAttribPointer(i,if(i==2) 4 else 3,GL_FLOAT,false,40,buf)
        }
    }
}


// ---------- Textured batch: pos3 + normal3 + uv2 ----------
internal class TexBatch(verts:Int) {
    val buffer:FloatBuffer=ByteBuffer.allocateDirect(verts*32).order(ByteOrder.nativeOrder()).asFloatBuffer()
    val partStart=IntArray(3)
    val partCount=IntArray(3)
    fun reset() { buffer.clear();java.util.Arrays.fill(partCount,0) }
    fun count():Int=buffer.position()/8
    fun put(x:Float,y:Float,z:Float,nx:Float,ny:Float,nz:Float,u:Float,v:Float) {
        if(buffer.remaining()<8) return
        buffer.put(x).put(y).put(z).put(nx).put(ny).put(nz).put(u).put(v)
    }
    fun beginPart(k:Int) { partStart[k]=count() }
    fun endPart(k:Int) { partCount[k]=count()-partStart[k] }
    /** Flat quad on the XZ plane (floor / counter tops), normal (0,1,0). */
    fun flat(x0:Float,z0:Float,x1:Float,z1:Float,y:Float,u0:Float,v0:Float,u1:Float,v1:Float) {
        put(x0,y,z0,0f,1f,0f,u0,v0);put(x1,y,z1,0f,1f,0f,u1,v1);put(x1,y,z0,0f,1f,0f,u1,v0)
        put(x0,y,z0,0f,1f,0f,u0,v0);put(x0,y,z1,0f,1f,0f,u0,v1);put(x1,y,z1,0f,1f,0f,u1,v1)
    }
    /** Vertical wall quad; u runs along x from [u0] at x0 to [u1] at x1, v=0 at the top. */
    fun wallZ(x0:Float,x1:Float,z:Float,y0:Float,y1:Float,nz:Float,u0:Float,u1:Float) {
        put(x0,y0,z,0f,0f,nz,u0,1f);put(x1,y0,z,0f,0f,nz,u1,1f);put(x1,y1,z,0f,0f,nz,u1,0f)
        put(x0,y0,z,0f,0f,nz,u0,1f);put(x1,y1,z,0f,0f,nz,u1,0f);put(x0,y1,z,0f,0f,nz,u0,0f)
    }
    /** Vertical wall quad; u runs along z from [u0] at z0 to [u1] at z1. */
    fun wallX(z0:Float,z1:Float,x:Float,y0:Float,y1:Float,nx:Float,u0:Float,u1:Float) {
        put(x,y0,z0,nx,0f,0f,u0,1f);put(x,y0,z1,nx,0f,0f,u1,1f);put(x,y1,z1,nx,0f,0f,u1,0f)
        put(x,y0,z0,nx,0f,0f,u0,1f);put(x,y1,z1,nx,0f,0f,u1,0f);put(x,y1,z0,nx,0f,0f,u0,0f)
    }
    /** Quad: a=top-left, b=top-right, c=bottom-right, d=bottom-left (uv per corner). */
    fun quad(ax:Float,ay:Float,az:Float,bx:Float,by:Float,bz:Float,cx:Float,cy:Float,cz:Float,dx:Float,dy:Float,dz:Float,
             nx:Float,ny:Float,nz:Float,ua:Float,va:Float,ub:Float,vb:Float,uc:Float,vc:Float,ud:Float,vd:Float) {
        put(ax,ay,az,nx,ny,nz,ua,va);put(bx,by,bz,nx,ny,nz,ub,vb);put(cx,cy,cz,nx,ny,nz,uc,vc)
        put(ax,ay,az,nx,ny,nz,ua,va);put(cx,cy,cz,nx,ny,nz,uc,vc);put(dx,dy,dz,nx,ny,nz,ud,vd)
    }
}

// ---------- Mommy Long Legs model (baked poses, expanded to plain triangles at load) ----------
private class MommyPart(val pos:FloatArray,val nrm:FloatArray,val uv:FloatArray)
private class MommyModel(private val poses:Array<Array<MommyPart>>) {
    companion object {
        fun load(am:AssetManager):MommyModel {
            val bytes=am.open("kitchen/mommy.bin").use { it.readBytes() }
            val bb=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            var p=0
            fun int():Int { val v=bb.getInt(p);p+=4;return v }
            fun floats(n:Int):FloatArray { val a=FloatArray(n);for(k in 0 until n) { a[k]=bb.getFloat(p);p+=4 };return a }
            fun shorts(n:Int):ShortArray { val a=ShortArray(n);for(k in 0 until n) { a[k]=bb.getShort(p);p+=2 };return a }
            require(int()==0x4D4D5931) { "bad mommy asset" }
            val poseCount=int()
            val poses=Array(poseCount) {
                val partCount=int()
                Array(partCount) {
                    int()                                       // source texture index (unused: parts are in saved-texture order)
                    val nv=int();val ni=int();int()             // pad
                    val pos=floats(nv*3);val nrm=floats(nv*3);val uv=floats(nv*2)
                    val idx=shorts(ni)
                    // Expand to non-indexed triangles so the batch can just stream vertices.
                    val ep=FloatArray(ni*3);val en=FloatArray(ni*3);val eu=FloatArray(ni*2)
                    for(k in 0 until ni) {
                        val v=idx[k].toInt() and 0xFFFF
                        ep[k*3]=pos[v*3];ep[k*3+1]=pos[v*3+1];ep[k*3+2]=pos[v*3+2]
                        en[k*3]=nrm[v*3];en[k*3+1]=nrm[v*3+1];en[k*3+2]=nrm[v*3+2]
                        eu[k*2]=uv[v*2];eu[k*2+1]=uv[v*2+1]
                    }
                    MommyPart(ep,en,eu)
                }
            }
            return MommyModel(poses)
        }
    }
    /** Append the posed model to [b] (world space), one vertex run per part. */
    fun emit(m:KitchenMommy,b:TexBatch,t:Float) {
        val pose=poses[m.pose.coerceIn(0,poses.size-1)]
        val c=cos(m.yaw);val s=sin(m.yaw)
        // Lunge: tip her forward toward the chef she is diving at.
        val tip=if(m.pose==4) .30f else if(m.pose==3) .12f else 0f
        val ct=cos(tip);val st=sin(tip)
        val bob=if(m.pose==1||m.pose==2) abs(sin(t*9f))*.05f else sin(t*2.1f)*.015f
        for(k in 0 until 3) {
            val part=pose[k]
            b.beginPart(k)
            val nv=part.pos.size/3
            for(i in 0 until nv) {
                val lx=part.pos[i*3];val ly=part.pos[i*3+1];val lz=part.pos[i*3+2]
                // Tip around her feet: forward (+z local) leans down.
                val ry=ly*ct+lz*st;val rz=lz*ct-ly*st
                val wx=m.x+c*lx+s*rz;val wy=ry+bob+.02f;val wz=m.z-s*lx+c*rz
                val nx0=part.nrm[i*3];val ny0=part.nrm[i*3+1];val nz0=part.nrm[i*3+2]
                val rny=ny0*ct+nz0*st;val rnz=nz0*ct-ny0*st
                b.put(wx,wy,wz,c*nx0+s*rnz,rny,-s*nx0+c*rnz,part.uv[i*2],part.uv[i*2+1])
            }
            b.endPart(k)
        }
    }
}

// ---------- Textured room surfaces ----------
private fun texRoom(floor:TexBatch,wall:TexBatch,poster:TexBatch,wood:TexBatch) {
    val fx=6.62f;val fz=4.12f
    // Red / cream checker floor, one tile image every 3.3 m.
    floor.flat(-fx,-fz,fx,fz,0f,-fx/3.3f,-fz/3.3f,fx/3.3f,fz/3.3f)
    // Yellow wallpaper on all four inner faces, 12 mm in front of the solid walls.
    val e=.012f
    wall.wallZ(-fx,fx,-fz+e,0f,1.16f,1f,0f,fx*2f/1.6f)
    wall.wallZ(-fx,fx,fz-e,0f,1.16f,-1f,0f,fx*2f/1.6f)
    wall.wallX(-fz,fz,-fx+e,0f,1.16f,1f,0f,fz*2f/1.6f)
    wall.wallX(-fz,fz,fx-e,0f,1.16f,-1f,0f,fz*2f/1.6f)
    // Playtime posters from the 2x2 atlas: 0 PLAYTIME CO., 1 MOMMY IS WATCHING, 2 GRAB PACK, 3 KITCHEN CHAOS.
    posterZ(poster,1,-2.15f,-1.05f,-fz+.024f,.21f,1.03f)       // far wall, left: Mommy is watching
    posterZ(poster,0,4.05f,5.15f,-fz+.024f,.21f,1.03f)         // far wall, right of the hatch: Playtime Co.
    posterX(poster,3,1.75f,.65f,-fx+.024f,.21f,1.03f,1f)       // west wall: Kitchen Chaos
    posterX(poster,2,-1.95f,-.85f,fx-.024f,.21f,1.03f,-1f)     // east wall: Grab Pack
    // Wooden cutting board on top of the prep counter.
    wood.flat(-4.315f,-1.765f,-2.585f,-.735f,1.004f,0f,0f,1.73f/.82f,1.03f/.82f)
}
private fun posterZ(b:TexBatch,idx:Int,xl:Float,xr:Float,z:Float,y0:Float,y1:Float) {
    val u0=(idx%2)*.5f+.008f;val u1=u0+.484f;val v0=(idx/2)*.5f+.011f;val v1=v0+.478f
    b.quad(xl,y1,z, xr,y1,z, xr,y0,z, xl,y0,z, 0f,0f,1f, u0,v0, u1,v0, u1,v1, u0,v1)
}
/** [zl] is the poster's left edge as the camera sees it, [zr] its right edge. */
private fun posterX(b:TexBatch,idx:Int,zl:Float,zr:Float,x:Float,y0:Float,y1:Float,nx:Float) {
    val u0=(idx%2)*.5f+.008f;val u1=u0+.484f;val v0=(idx/2)*.5f+.011f;val v1=v0+.478f
    b.quad(x,y1,zl, x,y1,zr, x,y0,zr, x,y0,zl, nx,0f,0f, u0,v0, u1,v0, u1,v1, u0,v1)
}

// =====================================================================================
// Solid (coloured) scene: architecture, stations, props, effects, chefs, shadows
// =====================================================================================
private val HALF_PI=PI.toFloat()/2f
private val UP=FloatArray(3)   // scratch

/** Soft dark shadow disc on the floor. */
private fun Mesh.blob(x:Float,z:Float,r:Float,alpha:Float,y:Float=.024f) {
    drum(x,y,z,r,0f,.004f,SHADOW,alpha,0f,0,12,HALF_PI)
}

/** Flat glow ring on any horizontal surface (floor or counter top). */
private fun Mesh.ring(x:Float,y:Float,z:Float,r:Float,color:Int,glow:Float,thick:Float=.07f) {
    drum(x,y,z,r,(r-thick).coerceAtLeast(.02f),.007f,color,glow,0f,0,22,HALF_PI)
}

// ---------------------------------------------------------------- architecture
private fun Mesh.room(f:KitchenFrame) {
    val fx=6.62f;val fz=4.12f;val h=1.16f
    // Dark plinth and rim outside the walls (visible as a frame around the room).
    box(0f,-.28f,0f,14.5f,.52f,9.5f,BASE)
    box(0f,-.055f,0f,14.0f,.09f,9.0f,FLOOR_EDGE)
    // Solid wall bodies; the wallpaper planes sit 12 mm in front of their inner faces.
    box(0f,h/2,-fz-.11f,fx*2+.44f,h,.22f,WALL_DARK)
    box(0f,h/2,fz+.11f,fx*2+.44f,h,.22f,WALL_DARK)
    box(-fx-.11f,h/2,0f,.22f,h,fz*2,WALL_DARK)
    box(fx+.11f,h/2,0f,.22f,h,fz*2,WALL_DARK)
    // Cream copings along the top of each wall.
    box(0f,h+.05f,-fz-.11f,fx*2+.54f,.10f,.36f,WALL_TOP)
    box(0f,h+.05f,fz+.11f,fx*2+.54f,.10f,.36f,WALL_TOP)
    box(-fx-.11f,h+.05f,0f,.36f,.10f,fz*2+.54f,WALL_TOP)
    box(fx+.11f,h+.05f,0f,.36f,.10f,fz*2+.54f,WALL_TOP)
    // Red wainscot panelling with a cream rail and dark skirting on every wall.
    val wh=.34f
    for(sz in floatArrayOf(-1f,1f)) {
        box(0f,wh/2,sz*(fz-.05f),fx*2-.3f,wh,.08f,WAINSCOT)
        box(0f,wh+.025f,sz*(fz-.06f),fx*2-.26f,.05f,.11f,WALL_TOP)
        box(0f,.03f,sz*(fz-.065f),fx*2-.26f,.06f,.13f,WAINSCOT_DARK)
    }
    for(sx in floatArrayOf(-1f,1f)) {
        box(sx*(fx-.05f),wh/2,0f,.08f,wh,fz*2-.3f,WAINSCOT)
        box(sx*(fx-.06f),wh+.025f,0f,.11f,.05f,fz*2-.26f,WALL_TOP)
        box(sx*(fx-.065f),.03f,0f,.13f,.06f,fz*2-.26f,WAINSCOT_DARK)
    }
    // Chunky corner posts with red and gold caps.
    for(sx in floatArrayOf(-1f,1f)) for(sz in floatArrayOf(-1f,1f)) {
        val x=sx*(fx+.02f);val z=sz*(fz+.02f)
        box(x,h/2+.04f,z,.36f,h+.26f,.36f,WALL_TOP)
        box(x,h+.065f,z,.46f,.09f,.46f,RED)
        box(x,h+.13f,z,.28f,.07f,.28f,GOLD)
        box(x,.11f,z,.42f,.22f,.42f,WAINSCOT_DARK)
    }
    // Toy pilasters along the far wall.
    for(x in floatArrayOf(-4.95f,1.0f,5.62f)) {
        box(x,h/2,-fz+.055f,.24f,h,.10f,WALL_TOP)
        box(x,h+.04f,-fz+.055f,.32f,.08f,.16f,RED_DARK)
    }
    // Warm ceiling glow strip over the room centre (reads as the two-tone key light).
    box(0f,h+.22f,-fz-.11f,3.2f,.10f,.10f,0xffd489,.35f)
}

// ---------------------------------------------------------------- stations
private fun Mesh.stations(f:KitchenFrame,t:Float) {
    // ---- Floor pads: coloured rings showing which ingredient restocks where ----
    for(k in 0..3) {
        val px=PAD_POS[k][0];val pz=PAD_POS[k][1];val r=PAD_SIZE[k]*.5f+.14f
        val occupied=f.items.any { it.active && it.state==FLOOR && abs(it.x-px)<.30f && abs(it.z-pz)<.30f }
        val pulse=if(occupied) .06f else .40f+.30f*(.5f+.5f*sin(t*6f-k))
        drum(px,.012f,pz,r+.045f,0f,.006f,0x3a2b25,0f,0f,0,20,HALF_PI)
        drum(px,.015f,pz,r-.02f,0f,.004f,0xf7ead4,0f,0f,0,20,HALF_PI)
        drum(px,.019f,pz,r,r-.07f,.006f,ITEM_COLORS[k],pulse,0f,0,22,HALF_PI)
    }

    // ---- 0: prep counter: teal body, cream slab, cutting board (textured above) ----
    run {
        val b=KITCHEN_BLOCKS[PREP]
        val cx=(b.x0+b.x1)/2f;val cz=(b.z0+b.z1)/2f;val w=b.x1-b.x0;val d=b.z1-b.z0
        box(cx,.46f,cz,w-.16f,.88f,d-.16f,TEAL)
        box(cx,.06f,cz,w-.04f,.12f,d-.04f,TEAL_DARK)
        box(cx,.925f,cz,w,.09f,d,CREAM)
        // drawer fronts with gold knobs on the camera-facing side
        for(k in 0..1) {
            val x=cx-.60f+k*1.20f
            box(x,.58f,b.z1-.065f,.98f,.36f,.05f,TEAL_DARK)
            box(x,.58f,b.z1-.035f,.86f,.26f,.03f,TEAL)
            box(x,.58f,b.z1-.012f,.09f,.09f,.04f,GOLD)
        }
        box(cx,.30f,b.z1-.065f,w-.34f,.14f,.05f,TEAL_DARK)
        box(cx,.30f,b.z1-.035f,w-.52f,.06f,.03f,CREAM)
        // knife block and two knives at the back-left corner of the board
        box(b.x0+.24f,1.06f,b.z0+.20f,.26f,.11f,.18f,WOOD_DARK,yaw=-.15f)
        box(b.x0+.20f,1.20f,b.z0+.19f,.04f,.20f,.04f,STEEL,yaw=-.15f)
        box(b.x0+.31f,1.19f,b.z0+.17f,.035f,.17f,.035f,STEEL,yaw=.10f)
        box(b.x0+.34f,1.29f,b.z0+.16f,.05f,.10f,.05f,WOOD_DARK)
        // a folded cloth on the right
        box(b.x1-.34f,.975f,b.z1-.24f,.34f,.03f,.26f,0xf3e3c8,yaw=.2f)
        box(b.x1-.34f,1.0f,b.z1-.24f,.34f,.03f,.26f,RED,yaw=.2f)
    }

    // ---- 1: stove: steel body, black oven door, four burners ----
    run {
        val b=KITCHEN_BLOCKS[STOVE]
        val cx=(b.x0+b.x1)/2f;val cz=(b.z0+b.z1)/2f;val w=b.x1-b.x0;val d=b.z1-b.z0
        box(cx,.48f,cz,w-.10f,.76f,d-.08f,STEEL_DARK)
        box(cx,.06f,cz,w-.02f,.12f,d-.02f,OVEN)
        box(cx,.90f,cz,w,.08f,d,STEEL)
        // oven front (faces the camera)
        box(cx,.78f,b.z1-.045f,w-.08f,.08f,.03f,STEEL)
        box(cx,.44f,b.z1-.025f,w-.34f,.56f,.05f,OVEN)
        box(cx,.50f,b.z1+.006f,w-.62f,.26f,.03f,0x3e4650)
        box(cx,.40f,b.z1+.022f,w-.80f,.05f,.02f,0xffb960,.55f)
        box(cx,.585f,b.z1+.006f,w-.90f,.025f,.02f,0x1a1c20)
        box(cx,.77f,b.z1+.02f,w-.44f,.06f,.07f,STEEL)
        for(k in 0..3) box(cx-.72f+k*.48f,.945f,b.z1-.07f,.11f,.055f,.11f,INK)
        // burners
        val dishes=f.items.filter { it.active && it.state==FLOOR && it.onStation==STOVE }
        val hot=dishes.any { it.stage==COOKING || it.stage==COOKED }
        val burnt=dishes.any { it.stage==BURNT }
        val fire=f.event==EV_FIRE
        val glow=when { fire -> .80f; hot -> .50f+.10f*sin(t*9f); burnt -> .20f; else -> 0f }
        val ringCol=when { fire || hot -> 0xff7a2e; burnt -> 0x8a3a22; else -> OVEN }
        for(k in 0..3) {
            val bx=cx-.78f+k*.52f
            drum(bx,.947f,cz,.19f,0f,.008f,0x15171b,0f,0f,0,20,HALF_PI)
            drum(bx,.952f,cz,.155f,.085f,.006f,ringCol,glow,0f,0,20,HALF_PI)
            if(hot||fire) drum(bx,.956f,cz,.075f,0f,.005f,0xffc266,glow+.25f,0f,0,14,HALF_PI)
        }
        // range hood: chunky steel canopy over the stove with a glowing lamp
        box(cx,1.86f,cz-.05f,w+.10f,.16f,d-.06f,STEEL_DARK)
        box(cx,1.80f,cz-.05f,w-.10f,.10f,d-.30f,STEEL)
        box(cx,1.74f,cz-.05f,w-.70f,.04f,d-.55f,0xffe2a0,.55f)
        for(sx in floatArrayOf(-1f,1f)) box(cx+sx*(w/2-.12f),1.50f,cz-.05f,.12f,.66f,.14f,STEEL_DARK)
    }

    // ---- 2: serving hatch on the far wall: red counter, cream top, frame, lamps, bell ----
    run {
        val b=KITCHEN_BLOCKS[HATCH]
        val cx=(b.x0+b.x1)/2f;val cz=(b.z0+b.z1)/2f;val w=b.x1-b.x0;val d=b.z1-b.z0
        box(cx,.45f,cz,w-.10f,.86f,d-.08f,RED)
        box(cx,.06f,cz,w-.02f,.12f,d-.03f,RED_DARK)
        box(cx,.915f,cz,w,.07f,d+.04f,CREAM)
        // front panelling (camera side)
        box(cx,.50f,b.z1-.055f,w-.34f,.40f,.05f,RED_DARK)
        box(cx,.50f,b.z1-.025f,w-.54f,.26f,.03f,RED)
        box(cx,.715f,b.z1-.04f,w-.30f,.045f,.07f,GOLD)
        // pass-through frame
        for(sx in floatArrayOf(-1f,1f)) {
            val px=cx+sx*(w/2-.12f)
            box(px,1.40f,b.z0+.24f,.15f,.96f,.15f,WALL_TOP)
            box(px,1.885f,b.z0+.24f,.21f,.07f,.21f,GOLD)
        }
        box(cx,1.92f,b.z0+.24f,w+.02f,.16f,.20f,RED)
        box(cx,2.0f,b.z0+.24f,w+.06f,.05f,.24f,GOLD)
        // striped valance under the beam
        for(k in -4..4) box(cx+k*.22f,1.815f,b.z0+.30f,.20f,.09f,.04f,if(k%2==0) CREAM else RED_DARK)
        // heat lamps
        for(sx in floatArrayOf(-.55f,.55f)) {
            drum(cx+sx,1.74f,b.z0+.34f,.20f,.12f,.045f,0xb8832f,.35f,0f,0,16,HALF_PI)
            drum(cx+sx,1.705f,b.z0+.34f,.12f,0f,.02f,0xffe6a6,.95f,0f,0,14,HALF_PI)
        }
        // plate stack (left) and service bell (right) on the counter top
        for(k in 0..2) drum(cx-.74f,.955f+k*.022f,b.z0+.34f,.17f,0f,.012f,if(k==2) 0xffffff else 0xf1e6d4,0f,0f,0,16,HALF_PI)
        drum(cx+.74f,.985f,b.z0+.34f,.115f,0f,.035f,GOLD,.18f,0f,0,16,HALF_PI)
        box(cx+.74f,1.04f,b.z0+.34f,.05f,.045f,.05f,WOOD_DARK)
        // little numbered menu board hanging from the beam
        box(cx,1.52f,b.z0+.16f,.70f,.42f,.05f,0x24272d)
        box(cx,1.60f,b.z0+.19f,.58f,.056f,.02f,0xffe6a6,.45f)
        box(cx-.14f,1.51f,b.z0+.19f,.22f,.056f,.02f,ITEM_COLORS[0],.35f)
        box(cx+.14f,1.51f,b.z0+.19f,.22f,.056f,.02f,ITEM_COLORS[1],.35f)
        box(cx-.14f,1.42f,b.z0+.19f,.22f,.056f,.02f,ITEM_COLORS[2],.35f)
        box(cx+.14f,1.42f,b.z0+.19f,.22f,.056f,.02f,ITEM_COLORS[3],.35f)
    }
}

// ---------------------------------------------------------------- highlight rings
private const val DROP_INSET=.42f
private fun dropSpot(f:KitchenFrame,it:KitchenItem):FloatArray {
    val c=f.chef
    val tx=c.x+sin(c.yaw)*DROP_REACH;val tz=c.z+cos(c.yaw)*DROP_REACH
    for(s in 0..1) {
        val b=KITCHEN_BLOCKS[s]
        val m=it.size*.5f
        if(tx>b.x0-m && tx<b.x1+m && tz>b.z0-m && tz<b.z1+m) {
            val inset=min(.42f,(b.x1-b.x0)*.5f-.05f)
            return floatArrayOf(tx.coerceIn(b.x0+inset,b.x1-inset),b.height+.02f,
                tz.coerceIn(b.z0+.02f+inset*.35f,b.z1-inset*.35f))
        }
    }
    return floatArrayOf(tx.coerceIn(-ROOM_HALF_W+.2f,ROOM_HALF_W-.2f),.02f,tz.coerceIn(-ROOM_HALF_D+.2f,ROOM_HALF_D-.2f))
}

private fun Mesh.highlight(f:KitchenFrame,t:Float) {
    // Only the local player's suggestion is highlighted, in their hat colour.
    val accent=CHEF_ACCENTS[f.me.coerceIn(0,CHEF_ACCENTS.size-1)]
    val pulse=.55f+.35f*sin(t*9f)
    when {
        f.action=="Serve" -> {
            // pulsing gold carpet at the hatch where the dish is handed over
            ring(HATCH_SPOT_X,.025f,-2.85f,.70f,GOLD,.45f+.30f*sin(t*8f),.10f)
            ring(HATCH_SPOT_X,.022f,-2.85f,.46f,CREAM,.25f+.20f*sin(t*8f),.06f)
        }
        f.carrying && f.target>=0 -> {
            val it=f.items.firstOrNull { it.id==f.target }
            if(it!=null) {
                val p=dropSpot(f,it)
                val col=if(it.stage==RAW && nearStation(f,PREP)) 0xff5a4a else accent
                ring(p[0],p[1],p[2],it.size*.62f+.10f,col,pulse,.075f)
            }
        }
        f.targetStation==3 -> ring(FIRE_X,.03f,FIRE_Z,.78f,0xff4a2a,.55f+.35f*sin(t*14f),.09f)
        f.target>=0 -> {
            val it=f.items.firstOrNull { it.id==f.target }
            if(it!=null) {
                val r=if(it.onStation>=0) it.size*.62f+.14f else it.size*.62f+.10f
                ring(it.x,it.y+.022f,it.z,r,if(it.onStation==PREP && it.stage==RAW) 0xffd24a else accent,pulse,.08f)
            }
        }
    }
}
private fun nearStation(f:KitchenFrame,station:Int):Boolean {
    val c=f.chef
    val b=KITCHEN_BLOCKS[station]
    val tx=c.x+sin(c.yaw)*DROP_REACH;val tz=c.z+cos(c.yaw)*DROP_REACH
    return tx>b.x0-.2f && tx<b.x1+.2f && tz>b.z0-.2f && tz<b.z1+.2f
}

// ---------------------------------------------------------------- props: ingredients & dishes
private fun Mesh.props(f:KitchenFrame,t:Float) {
    highlight(f,t)
    for(it in f.items) {
        if(!it.active) continue
        item(it,t,f)
    }
    // Loose smoke puff above burnt dishes and the burn-warning pulse on the stove.
    for(it in f.items) {
        if(!it.active) continue
        if(it.stage==BURNT && it.state==FLOOR) burntFx(it,t)
    }
}

private fun Mesh.item(it:KitchenItem,t:Float,f:KitchenFrame) {
    val kind=it.kind.coerceIn(0,3)
    val col=ITEM_COLORS[kind]
    val sh=it.shake.coerceIn(0f,1f)
    val jx=if(sh>0f) sin(t*58f)*sh*.055f else 0f
    val jz=if(sh>0f) cos(t*49f)*sh*.045f else 0f
    // A refused ingredient rattles faster than a chop (which also squashes it).
    val x=it.x+jx;val z=it.z+jz
    val base=it.y
    val sq=it.squash.coerceIn(0f,1f)
    val sy=1f-.30f*sq
    val sw=1f+.20f*sq
    val yw=it.yaw
    val held=it.state==HELD || it.state==LIFT || it.state==LOWER
    val bob=if(held) sin(t*9f)*.012f else 0f
    when(it.stage) {
        RAW -> {
            val onBoard=it.onStation==PREP && it.state==FLOOR
            val lift=if(onBoard) sq*.11f else 0f           // the chop bounce
            val y=base+bob+lift
            // wooden crate
            box(x,y+.05f*sy,z,.36f*sw,.10f*sy,.36f*sw,WOOD,yaw=yw)
            box(x,y+.085f*sy,z,.30f*sw,.045f*sy,.30f*sw,WOOD_DARK,yaw=yw)
            val top=y+.105f*sy
            when(kind) {
                0 -> {  // berries
                    val o=.085f*sw;val r=.062f*sw;val h=.055f*sy
                    drum(x-o,top+h,z-o*1.2f,r,0f,h,col,0f,yw,0,12)
                    drum(x+o,top+h,z-o*.6f,r,0f,h,0xb0263a,0f,yw,0,12)
                    drum(x-o*.4f,top+h,z+o,r,0f,h,col,0f,yw,0,12)
                    drum(x+o*.9f,top+h,z+o,r*.85f,0f,h,0xb0263a,0f,yw,0,12)
                    box(x,y+.20f*sy,z,.05f,.06f,.05f,0x3f8f3a,yaw=yw)
                }
                1 -> {  // cheese wedge
                    box(x,top+.06f*sy,z,.24f*sw,.12f*sy,.20f*sw,GOLD,yaw=yw)
                    box(x-.035f*sw,top+.125f*sy,z+.03f*sw,.06f,.02f,.06f,0xc98a1e,yaw=yw)
                    box(x+.05f*sw,top+.125f*sy,z-.035f*sw,.045f,.02f,.045f,0xc98a1e,yaw=yw)
                }
                2 -> {  // veggies
                    val h=.06f*sy
                    drum(x-.07f*sw,top+h,z-.05f*sw,.07f*sw,0f,h,0x3f9a3c,0f,yw,0,12)
                    drum(x+.07f*sw,top+h,z-.02f*sw,.065f*sw,0f,h,0x58b84e,0f,yw,0,12)
                    drum(x,top+h,z+.08f*sw,.07f*sw,0f,h,0x2f7d30,0f,yw,0,12)
                    box(x+.02f,top+.05f*sy,z-.08f*sw,.16f*sw,.05f*sy,.055f*sw,0xf08a2c,yaw=yw)
                }
                else -> {  // blueberries / blue cake base
                    val h=.06f*sy;val r=.07f*sw
                    drum(x-.06f*sw,top+h,z-.04f*sw,r,0f,h,col,0f,yw,0,12)
                    drum(x+.07f*sw,top+h,z-.05f*sw,r*.9f,0f,h,0x2f6fc0,0f,yw,0,12)
                    drum(x,top+h,z+.07f*sw,r,0f,h,col,0f,yw,0,12)
                    drum(x+.0f,top+h*2+.01f,z+.0f,r*.8f,0f,h*.7f,0x9fd0ff,0f,yw,0,12)
                }
            }
            // Cleaver hovering over a raw ingredient on the cutting board; it falls on every chop.
            if(onBoard) {
                val bladeY=base+.36f-.26f*sq
                box(x+.02f,bladeY,z+.02f,.34f,.16f,.035f,STEEL,yaw=yw+.2f)
                box(x+.21f,bladeY+.01f,z+.09f,.16f,.055f,.055f,WOOD_DARK,yaw=yw+.2f)
            }
        }
        COOKING, COOKED, BURNT -> {
            val y=base+bob
            val burnt=it.stage==BURNT
            val cooking=it.stage==COOKING
            val rim=if(burnt) 0x4b4038 else DISH_COLORS[kind]
            val inner=if(burnt) 0x2c2520 else 0xf7efe0
            // plate
            drum(x,y+.022f,z,.27f*sw,0f,.020f,rim,0f,0f,0,20,HALF_PI)
            drum(x,y+.040f,z,.215f*sw,0f,.010f,inner,0f,0f,0,18,HALF_PI)
            val foodCol=if(burnt) 0x3a2e28 else col
            val foodCol2=if(burnt) 0x241b17 else when(kind) { 0->0x9e2436;1->0xd6911f;2->0x2f7d30;else->0x2559a8 }
            val wob=if(cooking) sin(t*14f+it.id)*.012f else 0f
            val ready=if(it.stage==COOKED) .06f else 0f                 // puffed up when ready
            val fy=y+.055f+wob+ready*sy
            when(kind) {
                0 -> {  // Berry Pie: red dome with berries on top
                    drum(x,fy+.055f,z,.17f*sw,0f,.060f+ready,foodCol,if(burnt) 0f else .05f,0f,0,18)
                    drum(x,fy+.125f+ready,z,.115f*sw,0f,.030f,foodCol2,0f,0f,0,16)
                    if(!burnt) for(k in 0..2) drum(x+cos(k*2.1f)*.07f,fy+.165f+ready,z+sin(k*2.1f)*.07f,.032f,0f,.032f,0xd8354a,0f,0f,0,10)
                }
                1 -> {  // Cheese Melt: flat yellow mound
                    drum(x,fy+.035f,z,.17f*sw,0f,.040f+ready*.6f,foodCol,if(burnt) 0f else .05f,0f,0,18)
                    if(!burnt) for(k in 0..3) {
                        val a=k*HALF_PI+.6f
                        box(x+cos(a)*.10f,fy+.07f,z+sin(a)*.10f,.09f,.045f,.09f,0xffd35a,yaw=a)
                    }
                }
                2 -> {  // Veggie Stew: green pot with veg chunks
                    drum(x,fy+.070f,z,.165f*sw,0f,.065f+ready*.5f,foodCol,if(burnt) 0f else .05f,0f,0,18)
                    if(!burnt) for(k in 0..3) {
                        val a=k*1.7f+.4f
                        box(x+cos(a)*.075f,fy+.135f+ready*.5f,z+sin(a)*.075f,.07f,.045f,.07f,if(k%2==0) 0xf08a2c else 0x8fd06a,yaw=a)
                    }
                }
                else -> {  // Blue Cake: tall blue cylinder, white frosting, cherry
                    drum(x,fy+.085f,z,.15f*sw,0f,.085f+ready*.6f,foodCol,if(burnt) 0f else .05f,0f,0,18)
                    drum(x,fy+.180f+ready*.6f,z,.155f*sw,0f,.024f,if(burnt) 0x6b5a50 else 0xffffff,0f,0f,0,18)
                    if(!burnt) drum(x,fy+.225f+ready*.6f,z,.04f,0f,.035f,0xd8354a,0f,0f,0,10)
                }
            }
            // cooking bubbles / ready sparkle / burn warning handled in effects()
        }
    }
}

/** Smoke puffs over a burnt plate and a pulsing red warning ring. */
private fun Mesh.burntFx(it:KitchenItem,t:Float) {
    val base=it.y
    for(k in 0..2) {
        val ph=(t*1.1f+k*.33f)%1f
        val y=base+.20f+ph*.55f
        val rr=.06f+.05f*(1f-ph)
        box(it.x+sin(t*1.7f+k*2f)*.09f*ph, y, it.z+cos(t*1.3f+k)*.07f*ph, rr,rr,rr,SMOKE,glow=.55f*(1f-ph),yaw=t*.8f+k)
    }
    val pulse=.5f+.5f*sin(t*11f)
    ring(it.x,base+.056f,it.z,.32f+.05f*pulse,0xff3b2a,.45f+.45f*pulse,.05f)
}

// ---------------------------------------------------------------- effects: steam, fire, rat
private fun Mesh.effects(f:KitchenFrame,t:Float) {
    // Steam / smoke rising from dishes on the stove.
    for(it in f.items) {
        if(!it.active || it.state!=FLOOR || it.onStation!=STOVE) continue
        if(it.stage==COOKING || it.stage==COOKED || it.stage==BURNT) {
            val strong=when(it.stage) { COOKED->1f; COOKING->.85f; else->.45f }
            val puffs=if(it.stage==BURNT) 2 else 4
            val col=if(it.stage==BURNT) SMOKE else STEAM
            for(k in 0 until puffs) {
                val ph=((t*.95f+k.toFloat()/puffs)%1f+1f)%1f
                val s=.07f+.08f*ph
                box(it.x+sin(t*2.3f+k*1.9f)*.08f*ph, it.y+.26f+ph*.62f, it.z+cos(t*1.9f+k*1.3f)*.06f*ph,
                    s,s,s,col,glow=.52f*(1f-ph)*strong,yaw=t*1.2f+k)
            }
        }
    }
    // Stove fire: flames, ember ring, smoke column, red warning beacon.
    if(f.event==EV_FIRE) {
        for(k in 0..5) {
            val a=t*11f+k*1.3f
            val fx=FIRE_X+sin(a*.7f+k)*.30f
            val fz=FIRE_Z+cos(a*.9f+k*1.7f)*.22f
            val hgt=.24f+.22f*(.5f+.5f*sin(t*13f+k*1.9f))
            val col=when(k%3) { 0->0xff5a1e; 1->0xffa32c; else->0xffe06a }
            box(fx,1.04f+hgt*.5f+(k%2)*.10f,fz,.27f-.03f*k*.4f,hgt,.24f,col,glow=.75f,yaw=t*2.4f+k)
        }
        ring(FIRE_X,1.015f,FIRE_Z,.86f+.05f*sin(t*15f),0xff6a2a,.55f+.30f*sin(t*12f),.11f)
        for(k in 0..4) {
            val ph=((t*.55f+k*.2f)%1f+1f)%1f
            val s=.12f+.16f*ph
            box(FIRE_X+sin(t*1.3f+k)*.16f*ph,1.32f+ph*1.25f,FIRE_Z+cos(t*1.1f+k*2f)*.10f*ph,s,s,s,0x3b3634,
                glow=.50f*(1f-ph),yaw=t+k)
        }
        val pulse=.5f+.5f*sin(t*13f)
        box(FIRE_X,2.42f+.06f*sin(t*13f),FIRE_Z,.17f+.06f*pulse,.17f+.06f*pulse,.17f+.06f*pulse,0xff3a22,
            glow=.6f+pulse*.6f,yaw=t*3f)
    }
    // Rat (grey body, pink ears, nose and long tail), hopping as it runs.
    val r=f.rat
    if(r!=null) {
        val c=cos(r.yaw);val s=sin(r.yaw)
        val hop=abs(sin(r.run*7f))*.04f
        fun ratPart(lx:Float,y:Float,lz:Float,w:Float,h:Float,d:Float,col:Int,glow:Float=0f) {
            box(r.x+c*lx+s*lz,.04f+hop+y,r.z-s*lx+c*lz,w,h,d,col,glow,r.yaw)
        }
        ratPart(0f,.10f,0f,.28f,.20f,.42f,0x6e6e78)            // body
        ratPart(0f,.15f,.25f,.20f,.18f,.20f,0x86868f)          // head
        ratPart(0f,.10f,.36f,.085f,.065f,.08f,0xe89aa8)        // nose
        ratPart(0f,.225f,.02f,.22f,.03f,.36f,0x55555f)         // darker back stripe
        for(sx in floatArrayOf(-1f,1f)) {
            ratPart(sx*.085f,.285f,.20f,.10f,.10f,.035f,0xd98c9a)   // ears
            ratPart(sx*.10f,.19f,.345f,.035f,.035f,.03f,0x15151a)   // eyes
        }
        for(k in 0..4) {
            val wob=sin(r.run*10f-k*.9f)*.055f
            ratPart(wob,.115f-.02f*k,-.25f-.075f*k,.05f,.045f,.09f,0xe89aa8)
        }
    }
}

// ---------------------------------------------------------------- chefs (Playtime workers)
private fun Mesh.chefModels(f:KitchenFrame) {
    val t=f.tick*STEP
    for(i in f.chefs.indices) {
        val p=f.chefs[i]
        val accent=CHEF_ACCENTS[i.coerceIn(0,CHEF_ACCENTS.size-1)]
        val c=cos(p.yaw);val s=sin(p.yaw)
        val gait=p.gait
        val stride=sin(p.legPhase)*gait
        val lean=p.lean*.30f
        val carry=p.carry>=0
        val den=if(p.deny>0f) p.deny/.42f else 0f
        val jx=if(den>0f) sin(t*62f+i)*den*.05f else 0f
        val jz=if(den>0f) cos(t*55f+i)*den*.04f else 0f
        val stum=if(p.stumble>0f) (p.stumble/STUMBLE_TIME).coerceIn(0f,1f) else 0f
        val wob=sin(stum*PI.toFloat())
        val bob=abs(cos(p.legPhase))*.05f*gait + .012f*sin(p.time*2.3f+i)
        val dim=if(p.active) 0f else 0f
        fun part(lx:Float,y:Float,lz:Float,w:Float,h:Float,d:Float,col:Int,glow:Float=0f,angle:Float=0f) {
            // Lean the upper body forward with speed/dash and wobble on a stumble.
            val h2=y.coerceAtLeast(0f)
            val fz=lz+lean*h2 + wob*.30f*h2
            box(p.x+jx+c*lx+s*fz, y+bob-wob*.05f, p.z+jz-s*lx+c*fz, w,h,d,col,glow,p.yaw,angle+wob*.25f)
        }
        // legs and boots
        for(side in floatArrayOf(-1f,1f)) {
            val a=stride*side
            part(side*.125f,.42f,a*.20f,.17f,.44f,.19f,BLUE,angle=-a*.35f)
            part(side*.125f,.10f,a*.38f+.05f,.18f,.18f,.28f,BOOT)
            part(side*.125f,.30f+.03f*abs(a),a*.30f+.03f,.18f,.06f,.21f,BOOT)
        }
        // overalls: trousers seat, shirt, bib, straps, pocket
        part(0f,.60f,0f,.48f,.26f,.32f,BLUE)
        part(0f,.80f,0f,.46f,.30f,.30f,SHIRT)
        part(0f,.74f,.150f,.36f,.34f,.07f,BLUE)
        part(0f,.74f,-.150f,.38f,.28f,.06f,BLUE)
        part(0f,.74f,.192f,.15f,.13f,.02f,BLUE_DARK)
        for(side in floatArrayOf(-1f,1f)) part(side*.13f,.90f,.13f,.075f,.16f,.05f,BLUE)
        // gold button / name tag on the bib
        part(0f,.86f,.186f,.07f,.045f,.02f,GOLD)
        // arms
        for(side in floatArrayOf(-1f,1f)) {
            if(carry) {
                part(side*.30f,.83f,.16f,.15f,.32f,.16f,SHIRT,angle=1.05f)
                part(side*.21f,.72f,.38f,.17f,.15f,.19f,GLOVE)
                part(side*.21f,.64f,.38f,.19f,.05f,.21f,GLOVE_DARK)
            } else {
                val sw=stride*side
                part(side*.31f,.82f,sw*.10f,.15f,.34f,.17f,SHIRT,angle=sw*.45f)
                part(side*.32f,.55f,sw*.26f+.04f,.14f,.26f,.15f,SHIRT,angle=-sw*.25f)
                part(side*.32f,.39f,sw*.34f+.06f,.17f,.15f,.18f,GLOVE)
                part(side*.32f,.31f,sw*.34f+.06f,.19f,.05f,.20f,GLOVE_DARK)
            }
        }
        // head
        part(0f,.99f,0f,.16f,.10f,.16f,SKIN)                    // neck
        part(0f,1.17f,.02f,.36f,.32f,.33f,SKIN)                 // face
        part(0f,1.29f,-.03f,.38f,.11f,.34f,HAIR)                // hair
        for(side in floatArrayOf(-1f,1f)) {
            part(side*.175f,1.22f,0f,.035f,.15f,.24f,HAIR)      // sideburns
            part(side*.085f,1.185f,.19f,.055f,.075f,.025f,INK)  // eyes
            part(side*.085f,1.225f,.186f,.05f,.02f,.02f,HAIR)   // brows
            part(side*.17f,1.13f,.10f,.04f,.08f,.08f,0xdcb088)  // ears
            part(side*.075f,1.085f,.186f,.05f,.03f,.02f,0xe58b7a) // cheeks
        }
        part(0f,1.07f,.19f,.12f,.03f,.025f,0x8a3a2a)            // smile
        // cap in the player's colour: band, crown and brim
        part(0f,1.335f,0f,.385f,.085f,.385f,accent)
        part(0f,1.40f,-.01f,.26f,.07f,.26f,accent)
        part(0f,1.315f,.215f,.27f,.045f,.16f,accent)
        part(0f,1.385f,0f,.10f,.04f,.10f,GOLD)                  // little gold button on top
        // exhausted / disconnected marker: grey "z" blocks drifting up
        if(!p.active) {
            for(k in 0..2) {
                val ph=((t*.6f+k*.33f)%1f+1f)%1f
                box(p.x+.25f+k*.06f,1.45f+ph*.45f,p.z, .07f,.07f,.07f,0xb9c0c8,glow=.4f*(1f-ph))
            }
        }
    }
}

// ---------------------------------------------------------------- soft blob shadows
private fun Mesh.blobs(f:KitchenFrame) {
    for(b in KITCHEN_BLOCKS) {
        val cx=(b.x0+b.x1)/2f;val cz=(b.z0+b.z1)/2f
        val hw=(b.x1-b.x0)*.28f;val hd=(b.z1-b.z0)*.30f
        // four overlapping faint discs read as one soft slab shadow under the counter
        blob(cx+hw,cz+hd,.62f,.16f)
        blob(cx-hw,cz+hd,.62f,.16f)
        blob(cx+hw,cz-hd,.62f,.16f)
        blob(cx-hw,cz-hd,.62f,.16f)
    }
    for(p in f.chefs) blob(p.x,p.z,.38f,if(p.active) .34f else .18f)
    for(it in f.items) {
        if(!it.active) continue
        if(it.state==FLOOR) blob(it.x,it.z,it.size*.52f,if(it.onStation>=0) .20f else .26f,y=it.y+.024f)
    }
    if(f.mommy.active) blob(f.mommy.x,f.mommy.z,.72f,.36f)
    f.rat?.let { blob(it.x,it.z,.24f,.28f) }
}
