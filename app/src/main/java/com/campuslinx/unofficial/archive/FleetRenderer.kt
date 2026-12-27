package com.campuslinx.unofficial.archive

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.opengl.GLES20.*
import android.opengl.GLUtils
import java.io.DataInputStream
import java.nio.ByteBuffer
import kotlin.math.*

internal const val FLEET_VERT="""
attribute vec3 point;
attribute vec4 normal;
attribute vec2 uv,pivot;
uniform mat4 pv;
uniform vec4 pose;
uniform vec2 motion;
varying vec3 world,face;
varying vec2 tex;
varying float kind;
void main(){
    vec3 p=point;
    vec3 n=normal.xyz;
    if(pivot.x>.01){
        float a=motion.x;
        mat2 spin=mat2(cos(a),-sin(a),sin(a),cos(a));
        p.yz=pivot+spin*(p.yz-pivot);
        n.yz=spin*n.yz;
    } else p.x+=motion.y*max(p.y-.32,0.);
    mat2 yaw=mat2(cos(pose.z),-sin(pose.z),sin(pose.z),cos(pose.z));
    p.xz=pose.xy+yaw*p.xz;
    n.xz=yaw*n.xz;
    face=n;
    kind=normal.w;
    world=p;
    tex=uv;
    gl_Position=pv*vec4(p.x,p.y,-p.z,1.);
}"""

internal const val FLEET_FRAG="""
precision highp float;
uniform sampler2D atlas;
uniform vec4 pose;
uniform vec3 paint,eye;
varying vec3 world,face;
varying vec2 tex;
varying float kind;
void main(){
    vec3 n=normalize(face);
    vec3 V=normalize(eye-world);
    vec3 r=reflect(-V,n);
    vec3 c=texture2D(atlas,tex).rgb;
    float gloss=.17;
    float lit=0.;
    if(kind<24.5){
        if(c.r>.49 && c.r>c.g*1.68 && c.r>c.b*1.55) lit=.75;
    } else if(kind<25.5) { c=paint;gloss=.66; }
    else if(kind<26.5) { c=vec3(.047,.054,.073);gloss=.67; }
    else if(kind<27.5) { c=vec3(1.,.042,.016);lit=1.08; }
    else if(kind<28.5) { c=vec3(.16,.16,.175);gloss=.27; }
    else if(kind<29.5) { c=vec3(.55,.51,.48);gloss=.64; }
    else if(kind<30.5) { c=vec3(.12,.119,.13);gloss=.26; }
    else if(kind<31.5) { c=vec3(.91,.29,.045); }
    else { c=vec3(.062,.065,.073);gloss=.085; }
    float pool=mod(world.z+pose.w+12.,24.)-12.;
    float warm=1./(1.+.046*pool*pool);
    float up=clamp(n.y*.5+.5,0.,1.);
    vec3 key=normalize(vec3(4.*sign(world.x+.1)-world.x,6.5,-pool));
    vec3 sun=vec3(1.,.75,.5);
    float rim=pow(1.-clamp(abs(dot(n,V)),0.,1.),3.);
    vec3 env=mix(vec3(.065,.076,.12),vec3(.88,.48,.26),exp(-abs(r.y)*8.));
    float streak=pow(max(dot(r,key),0.),28.);
    vec3 light=vec3(.43,.46,.54)+up*.46+sun*(.24+max(dot(key,n),0.))*(.27+.81*warm);
    vec3 col=c*(light+lit)+gloss*(env*(.25+rim)+sun*streak*1.7+vec3(.34)*rim);
    col*=.68+.32*smoothstep(0.,.36,world.y);
    col=mix(col,vec3(.45,.24,.16),smoothstep(28.,109.,distance(eye,world))*.88);
    gl_FragColor=vec4(col,1.);
}"""

// The GL context owns the atlas and indexed buffers. No vehicle geometry is rebuilt per frame.
internal class FleetRenderer(private val program:Int,assets:AssetManager,private val cars:PlayerCars) {
    private data class Model(val vbo:Int,val ibo:Int,val count:Int)
    private val texture=IntArray(1)
    private val matrix=glGetUniformLocation(program,"pv")
    private val eye=glGetUniformLocation(program,"eye")
    private val pose=glGetUniformLocation(program,"pose")
    private val motion=glGetUniformLocation(program,"motion")
    private val paint=glGetUniformLocation(program,"paint")
    private val models=List(23) { i ->
        DataInputStream(assets.open("fleet/$i.mesh").buffered()).use { input ->
            val vertices=input.readInt()
            val count=input.readInt()
            require(vertices in 1..65535 && count in 3..150000)
            val ids=IntArray(2)
            glGenBuffers(2,ids,0)
            fun upload(target:Int,id:Int,size:Int) {
                val data=ByteArray(size)
                input.readFully(data)
                glBindBuffer(target,id)
                glBufferData(target,size,ByteBuffer.wrap(data),GL_STATIC_DRAW)
                glBindBuffer(target,0)
            }
            upload(GL_ARRAY_BUFFER,ids[0],vertices*28)
            upload(GL_ELEMENT_ARRAY_BUFFER,ids[1],count*2)
            Model(ids[0],ids[1],count)
        }
    }
    init {
        glGenTextures(1,texture,0)
        glActiveTexture(GL_TEXTURE0)
        glBindTexture(GL_TEXTURE_2D,texture[0])
        val bmp=assets.open("fleet/traffic.jpg").use { BitmapFactory.decodeStream(it) }
        GLUtils.texImage2D(GL_TEXTURE_2D,0,bmp,0)
        bmp.recycle()
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR_MIPMAP_LINEAR)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR)
        glGenerateMipmap(GL_TEXTURE_2D)
        glBindTexture(GL_TEXTURE_2D,0)
    }
    private fun vehicle(id:Int,x:Float,z:Float,yaw:Float,roll:Float,spin:Float,road:Float) {
        val model=models[id]
        glUniform4f(pose,x,z,yaw,road)
        glUniform2f(motion,spin,roll)
        glBindBuffer(GL_ARRAY_BUFFER,model.vbo)
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,model.ibo)
        glVertexAttribPointer(0,3,GL_FLOAT,false,28,0)
        glVertexAttribPointer(1,4,GL_BYTE,false,28,12)
        glVertexAttribPointer(2,2,GL_UNSIGNED_SHORT,true,28,16)
        glVertexAttribPointer(3,2,GL_FLOAT,false,28,20)
        glDrawElements(GL_TRIANGLES,model.count,GL_UNSIGNED_SHORT,0)
    }
    fun render(snap:Shot,me:Explorer,pv:FloatArray,view:FloatArray) {
        glUseProgram(program)
        glActiveTexture(GL_TEXTURE0)
        glBindTexture(GL_TEXTURE_2D,texture[0])
        glEnableVertexAttribArray(3)
        glUniformMatrix4fv(matrix,1,false,pv,0)
        fun camera(i:Int)=-(view[i]*view[12]+view[i+1]*view[13]+view[i+2]*view[14])
        glUniform3f(eye,camera(0),camera(4),-camera(8))
        val w=snap.scene.work!!
        val express=w.street!=null
        if(express) trafficAt(w.seed,w.timer,me.travel,104f) { x,z,v,style ->
            vehicle(style,x,z,0f,0f,max(w.timer,0f)*v/.34f,me.travel)
        }
        glDisableVertexAttribArray(3)
        glBindBuffer(GL_ARRAY_BUFFER,0)
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,0)
        glBindTexture(GL_TEXTURE_2D,0)
        cars.draw(snap,me,pv,view)
    }
}
