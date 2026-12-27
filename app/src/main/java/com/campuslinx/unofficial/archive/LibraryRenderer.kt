package com.campuslinx.unofficial.archive

import android.opengl.GLES20.*
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

data class Shot(val scene:Scene,val me:Int,val camera:Int,val pitch:Float,val lamp:Boolean,val motion:Boolean,val lobby:Boolean=false,
    val orbit:Float=0f,val braking:Boolean=false) {
    val interior get()=camera==0 && abs(orbit)<.001f
}

internal abstract class MeshRenderer(private val fragment:String):GLSurfaceView.Renderer {
    @Volatile var shot:Shot?=null
    protected abstract fun Mesh.buildRoom()
    protected abstract fun camera()
    protected open fun prepareModels() {}
    protected open fun drawModels() {}
    protected open fun staticVisible()=true
    // Clip distances for the projection (rebuilt each frame so a renderer can widen them, e.g. the circuit).
    protected open fun nearPlane()=0.055f
    protected open fun farPlane()=110f
    // Vertical field of view in degrees (overridable so a renderer can narrow it, e.g. the circuit chase camera).
    protected open fun fov()=63f
    protected abstract fun Mesh.animate()
    // Optional extra pass drawn after the opaque world with depth writes off (After Hours sky dome).
    protected open fun Mesh.sky() {}
    // Optional simpler fragment shader used automatically when the main one fails to compile on this GPU.
    protected open val fallbackFragment:String?=null
    // Optional full-screen post-process pass (After Hours only): fragment source, and a per-frame hook
    // that fills fx = (time, speed 0..1, god-ray light x, y in 0..1 screen space) and returns whether to run it.
    protected open val postFragment:String?=null
    protected open fun postFx(fx:FloatArray):Boolean=false
    // Static room and per-frame meshes. After Hours needs a full street circuit and up to four detailed cars
    // (~210 boxes + round wheels + cockpit interior per car; 500k floats = 50k vertices).
    private val dynamic=Mesh(500000)
    private val dome=Mesh(600)
    private var program=0
    private var usingFallback=false
    private var postProgram=0
    private var fbo=0
    private var colorTex=0
    private var depthRb=0
    private var fboW=0
    private var fboH=0
    private var winW=0
    private var winH=0
    private var staticId=0
    private var count=0
    private var aspect=1f
    private val proj=FloatArray(16)
    protected val view=FloatArray(16)
    protected val pv=FloatArray(16)
    private val quadBuf=ByteBuffer.allocateDirect(8*4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        put(-1f).put(-1f).put(1f).put(-1f).put(-1f).put(1f).put(1f).put(1f);position(0)
    }
    private val fxBuf=FloatArray(4)
    // Compiles a vertex + fragment pair, binds attribute names to slots 0..n and links; returns 0 on any failure.
    protected fun linkProgram(vertSrc:String,fragSrc:String,attrs:List<String>):Int {
        val v=glCreateShader(GL_VERTEX_SHADER)
        glShaderSource(v,vertSrc)
        glCompileShader(v)
        val f=glCreateShader(GL_FRAGMENT_SHADER)
        glShaderSource(f,fragSrc)
        glCompileShader(f)
        val ok=IntArray(1)
        glGetShaderiv(v,GL_COMPILE_STATUS,ok,0)
        if(ok[0]==0) {
            android.util.Log.e("CampusLinx","vertex shader: "+glGetShaderInfoLog(v))
            glDeleteShader(v);glDeleteShader(f);return 0
        }
        glGetShaderiv(f,GL_COMPILE_STATUS,ok,0)
        if(ok[0]==0) {
            android.util.Log.e("CampusLinx","fragment shader: "+glGetShaderInfoLog(f))
            glDeleteShader(v);glDeleteShader(f);return 0
        }
        val p=glCreateProgram()
        glAttachShader(p,v);glAttachShader(p,f)
        attrs.forEachIndexed { i,name -> glBindAttribLocation(p,i,name) }
        glLinkProgram(p)
        glGetProgramiv(p,GL_LINK_STATUS,ok,0)
        glDeleteShader(v);glDeleteShader(f)
        if(ok[0]==0) {
            android.util.Log.e("CampusLinx","program link: "+glGetProgramInfoLog(p))
            glDeleteProgram(p);return 0
        }
        return p
    }
    private fun buildProgram(src:String)=linkProgram(LibraryRenderer.VERT,src,listOf("pos","tint","data"))
    protected fun uniform(name:String)=glGetUniformLocation(program,name)
    // Re-binds the main room program after a helper (cars, flames, scenery) switched to its own shader.
    protected fun useMainProgram() { glUseProgram(program) }
    private fun deletePostFbo() {
        if(fbo!=0) { glDeleteFramebuffers(1,intArrayOf(fbo),0);fbo=0 }
        if(colorTex!=0) { glDeleteTextures(1,intArrayOf(colorTex),0);colorTex=0 }
        if(depthRb!=0) { glDeleteRenderbuffers(1,intArrayOf(depthRb),0);depthRb=0 }
        fboW=0;fboH=0
    }
    // Off-screen colour texture + depth renderbuffer at the window size. Any failure leaves fbo == 0,
    // in which case renderScene draws straight to the window exactly as before.
    private fun setupPostFbo(w:Int,h:Int) {
        deletePostFbo()
        if(postProgram==0 || w<=0 || h<=0) return
        val ids=IntArray(1)
        glGenTextures(1,ids,0);colorTex=ids[0]
        glBindTexture(GL_TEXTURE_2D,colorTex)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE)
        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA,w,h,0,GL_RGBA,GL_UNSIGNED_BYTE,null)
        glGenRenderbuffers(1,ids,0);depthRb=ids[0]
        glBindRenderbuffer(GL_RENDERBUFFER,depthRb)
        // 16-bit depth is too coarse for layered car bodies: at chase distance one step is several
        // millimetres, so paint panels a few millimetres outside the carbon shell lose the depth test
        // and the body flickers dark. Use a 24-bit depth buffer wherever OES_depth24 is offered.
        val ext=glGetString(GL_EXTENSIONS) ?: ""
        var depth24=false
        if(ext.contains("GL_OES_depth24")) {
            while(glGetError()!=GL_NO_ERROR) {}
            glRenderbufferStorage(GL_RENDERBUFFER,0x81A6,w,h) // GL_DEPTH_COMPONENT24_OES
            depth24=glGetError()==GL_NO_ERROR
        }
        if(!depth24) glRenderbufferStorage(GL_RENDERBUFFER,GL_DEPTH_COMPONENT16,w,h)
        glGenFramebuffers(1,ids,0);fbo=ids[0]
        glBindFramebuffer(GL_FRAMEBUFFER,fbo)
        glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,colorTex,0)
        glFramebufferRenderbuffer(GL_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_RENDERBUFFER,depthRb)
        val complete=glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE
        glBindFramebuffer(GL_FRAMEBUFFER,0)
        glBindRenderbuffer(GL_RENDERBUFFER,0)
        glBindTexture(GL_TEXTURE_2D,0)
        if(complete) { fboW=w;fboH=h }
        else { android.util.Log.w("CampusLinx","post framebuffer incomplete, drawing directly");deletePostFbo() }
    }
    // Full-screen pass: binds the scene texture and draws the post shader over the window.
    private fun drawPost() {
        glUseProgram(postProgram)
        glDisable(GL_DEPTH_TEST)
        glActiveTexture(GL_TEXTURE0)
        glBindTexture(GL_TEXTURE_2D,colorTex)
        glUniform1i(glGetUniformLocation(postProgram,"tex"),0)
        glUniform4f(glGetUniformLocation(postProgram,"fx"),fxBuf[0],fxBuf[1],fxBuf[2],fxBuf[3])
        glEnableVertexAttribArray(0)
        glDisableVertexAttribArray(1)
        glDisableVertexAttribArray(2)
        quadBuf.position(0)
        glVertexAttribPointer(0,2,GL_FLOAT,false,0,quadBuf)
        glDrawArrays(GL_TRIANGLE_STRIP,0,4)
        glEnableVertexAttribArray(1)
        glEnableVertexAttribArray(2)
        glBindTexture(GL_TEXTURE_2D,0)
        glEnable(GL_DEPTH_TEST)
        glUseProgram(program)
    }
    override fun onSurfaceCreated(gl:GL10?,config:EGLConfig?) {
        glClearColor(.025f,.026f,.024f,1f)
        glEnable(GL_DEPTH_TEST)
        program=buildProgram(fragment)
        val fb=fallbackFragment
        if(program==0 && fb!=null) {
            android.util.Log.w("CampusLinx","falling back to the previous room shader")
            program=buildProgram(fb)
            usingFallback=program!=0
        }
        check(program!=0) { "Room shader failed to compile" }
        glUseProgram(program)
        postProgram=postFragment?.let { linkProgram(LibraryRenderer.POST_VERT,it,listOf("pos")) } ?: 0
        val good=IntArray(1)
        val full=Mesh(720000)
        full.buildRoom()
        val bytes=full.buffer.position()*4
        count=bytes/40
        full.buffer.flip()
        glGenBuffers(1,good,0)
        staticId=good[0]
        glBindBuffer(GL_ARRAY_BUFFER,staticId)
        glBufferData(GL_ARRAY_BUFFER,bytes,full.buffer,GL_STATIC_DRAW)
        glBindBuffer(GL_ARRAY_BUFFER,0)
        prepareModels()
        for(i in 0..2) glEnableVertexAttribArray(i)
    }
    override fun onSurfaceChanged(gl:GL10?,width:Int,height:Int) {
        winW=width;winH=height
        aspect=width.toFloat()/height.coerceAtLeast(1)
        glViewport(0,0,width,height)
        // Default far plane is 110 m so the After Hours city skyline, sky dome and far street lamps are never clipped.
        Matrix.perspectiveM(proj,0,fov(),aspect,nearPlane(),farPlane())
        setupPostFbo(width,height)
    }
    private fun draw(b:FloatBuffer?,n:Int) {
        // An empty per-frame mesh (e.g. solo cockpit view, where no other cars are on screen) has a
        // zero-length buffer; positioning into it would throw. Nothing to draw, so skip it.
        if(n<=0) return
        for(i in 0..2) {
            val length=if(i==2)4 else 3
            if(b==null) glVertexAttribPointer(i,length,GL_FLOAT,false,40,i*12)
            else {
                b.position(i*3)
                glVertexAttribPointer(i,length,GL_FLOAT,false,40,b)
            }
        }
        glDrawArrays(GL_TRIANGLES,0,n)
    }
    protected fun renderScene() {
        Matrix.perspectiveM(proj,0,fov(),aspect,nearPlane(),farPlane())
        camera()
        Matrix.multiplyMM(pv,0,proj,0,view,0)
        glUniformMatrix4fv(uniform("pv"),1,false,pv,0)
        // Post pass only when the room shader is the real one (not the fallback), the FBO is complete
        // and the mode asks for it; otherwise the scene goes straight to the window.
        val post=postProgram!=0 && fbo!=0 && !usingFallback && postFx(fxBuf)
        if(post) {
            glBindFramebuffer(GL_FRAMEBUFFER,fbo)
            glViewport(0,0,fboW,fboH)
            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        }
        glBindBuffer(GL_ARRAY_BUFFER,staticId)
        if(staticVisible()) draw(null,count)
        glBindBuffer(GL_ARRAY_BUFFER,0)
        // Sky dome: only where the depth buffer is still at the far plane, and without writing depth.
        with(dome) {
            buffer.clear()
            sky()
            val n=buffer.position()/10
            if(n>0) {
                buffer.flip()
                glDepthMask(false)
                draw(buffer,n)
                glDepthMask(true)
            }
        }
        with(dynamic) {
            buffer.clear()
            animate()
            val n=buffer.position()/10
            buffer.flip()
            if(n>0) draw(buffer,n)
        }
        drawModels()
        glUseProgram(program)
        if(post) {
            glBindFramebuffer(GL_FRAMEBUFFER,0)
            glViewport(0,0,winW,winH)
            drawPost()
        }
    }

}

internal class LibraryRenderer:MeshRenderer(FRAG) {
    private lateinit var snap:Shot
    override fun Mesh.buildRoom()=hall()
    override fun onDrawFrame(gl:GL10?) {
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        snap=shot ?: return
        if(snap.scene.players.none { it.id==snap.me }) return
        renderScene()
    }
    private var distance=0f
    override fun camera() {
        val scene=snap.scene
        val me=scene.players.find { it.id==snap.me } ?: return
        val t=if(snap.motion) scene.clock else 0f
        val f=forward(me.yaw)
        val eye=1.64f-me.crouch*.44f-(if(me.recovery>0) .55f else 0f)
        val desired=when(snap.camera){1->2.55f;2->4.45f;else->0f}
        val offset=f*(-desired)+Pos(f.z,-f.x)*(desired*.18f)
        val limit=Stacks.clearance(me.pos,offset,scene.gate>=1,.21f)*desired
        distance=if(snap.motion) min(limit,distance+.14f) else limit
        val camera=me.pos+offset*(distance/desired.coerceAtLeast(.01f))
        val bob=if(snap.motion) sin(me.stride*2)*min(.027f,.008f*me.pace) else 0f
        val height=(eye+bob+distance*(.34f-sin(snap.pitch)*.66f)).coerceIn(.58f,5.3f)
        val pitch=snap.pitch-min(1f,distance)*.23f
        Matrix.setLookAtM(view,0,camera.x,height,-camera.z,camera.x+f.x*cos(pitch),height+sin(pitch),
            -camera.z-f.z*cos(pitch),0f,1f,0f)
        glUniform3f(uniform("eye"),camera.x,height,camera.z)
        glUniform3f(uniform("beam"),f.x*cos(pitch),sin(pitch),f.z*cos(pitch))
        val danger=(1f-(me.pos-scene.guard).length()/8f).coerceIn(0f,1f)
        glUniform4f(uniform("state"),t,if(snap.lamp) 1f else 0f,scene.gate,
            if(scene.alert==me.id) 1f+scene.windup else danger*.56f)
        glUniform2f(uniform("keeper"),scene.guard.x,scene.guard.z)
    }
    override fun Mesh.animate() {
        val scene=snap.scene
        val t=if(snap.motion) scene.clock else 0f
        for(p in scene.players) if(p.id!=snap.me || distance>.8f) actor(p,t)
        keeper(scene,t)
        for(i in -1..1) box(i*.32f,.86f,21.19f,.112f,.19f,.076f,
            if(scene.mask and (1 shl (i+1))!=0) 0xffdd7a else 0x8e301f,1.25f)
        for(side in listOf(-1,1)) {
            val slide=scene.gate*scene.gate*(3-2*scene.gate)
            val x=side*(.79f+1.66f*slide)
            box(x,1.9f,23f,1.6f,3.8f,.44f,0x452e20)
            for(h in listOf(.45f,1.48f,2.51f,3.54f)) box(x,h,22.755f,1.45f,.07f,.07f,0xffb343,.55f)
            box(x-side*.69f,1.9f,22.74f,.04f,3.7f,.06f,0xffd478,1f)
        }
        Stacks.pages.forEachIndexed { i,q ->
            if(scene.mask and (1 shl i)==0) {
                val y=1.35f+sin(t*2+i)*.105f
                box(q.x,.075f,q.z,.77f,.11f,.77f,0xbb7e34,.3f)
                box(q.x,y,q.z,.52f,.67f,.046f,0xffdb91,1.06f,t*.94f)
                for(k in 0..3) {
                    val a=t*.94f
                    box(q.x+sin(a)*.028f,y+.16f-k*.096f,q.z+cos(a)*.028f,.31f,.026f,.01f,0x69381a,.1f,a)
                    box(q.x-sin(a)*.028f,y+.16f-k*.096f,q.z-cos(a)*.028f,.31f,.026f,.01f,0x69381a,.1f,a)
                }
                repeat(14) { k ->
                    val a=t+k*2.4f
                    box(q.x+cos(a)*.48f,.17f+(t*.5f+k*.23f)%1.85f,q.z+sin(a)*.48f,.027f,.027f,.027f,0xffbd4b,2f)
                }
            }
        }
        if(snap.motion) repeat(110) { i ->
            box(i*13.3f%19-9.5f+sin(i+t*.45f)*.46f,.34f+(i*1.82f+t*.09f)%4.65f,i*7.23f%23,
                .014f,.014f,.014f,0xffd890,.97f)
        }
    }

    companion object {
        // Post-process pass: attribute 0 is a clip-space quad (-1..1), uv is 0..1.
        const val POST_VERT="""attribute vec2 pos;
        varying vec2 uv;
        void main(){uv=pos*.5+.5;gl_Position=vec4(pos,0.,1.);}"""
        const val VERT="""uniform mat4 pv;
        attribute vec3 pos,tint;
        attribute vec4 data;
        varying vec3 vP,albedo;
        varying vec4 extra;
        void main(){
            vP=pos;albedo=tint;extra=data;
            gl_Position=pv*vec4(pos.x,pos.y,-pos.z,1.);
        }"""
        const val FRAG="""precision highp float;
        varying vec3 vP,albedo;
        varying vec4 extra;
        uniform vec3 eye,beam;
        uniform vec4 state;
        uniform vec2 keeper;
        void main(){
            vec3 ray=vP-eye;
            float dist=length(ray);
            float zz=mod(vP.z+.5,5.)-2.5;
            float dx=abs(vP.x)-3.;
            float lamps=7./(4.+dx*dx+zz*zz+pow(abs(vP.y-3.5),2.));
            float pool=4./(4.+vP.x*vP.x+zz*zz);
            float cone=smoothstep(.81,.966,dot(ray/max(dist,.001),beam))*state.y;
            float ripple=sin(state.x*4.)*.012+1.;
            float fleck=fract(sin(dot(floor(extra.zw*48.),vec2(37.2,91.21)))*711.71);
            float grain=.93+.044*sin(extra.w*99.+sin(extra.z*19.))+fleck*.065;
            vec3 ambient=vec3(.34,.39,.41)+vec3(.96,.68,.40)*lamps*ripple+vec3(.56,.38,.22)*pool;
            float falloff=smoothstep(.7,4.6,dist);
            ambient+=vec3(.33,.32,.28)*state.z+vec3(1.,.94,.78)*cone*(.18+.88*falloff)/(1.+dist*dist*.021);
            vec3 rgb=albedo*extra.x*grain*ambient+extra.y*albedo;
            float dread=1.-smoothstep(.45,4.8,length(vP.xz-keeper));
            rgb*=1.-dread*.42*(.85+.15*sin(state.x*4.));
            rgb+=dread*dread*vec3(.42,.029,.0)*max(0.,1.-vP.y);
            rgb*=.76+.24*smoothstep(0.,.42,vP.y);
            rgb=mix(rgb,vec3(.19,.15,.11),smoothstep(6.,31.,dist)*.84);
            float rim=1.-smoothstep(.48,1.,dot(ray/max(.001,dist),beam));
            rgb*=1.-rim*.35;
            rgb+=rim*state.w*vec3(.43,.035,.0)*(.5+.5*sin(state.x*8.));
            rgb=rgb/(1.+max(vec3(0.),rgb-.72)*.82);
            gl_FragColor=vec4(rgb,1.);
        }"""
    }
}
