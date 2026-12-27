package com.campuslinx.unofficial.archive

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES20.*
import android.opengl.GLUtils
import java.io.DataInputStream
import java.nio.ByteBuffer

internal const val CAR_VERT="""
attribute vec3 point;
attribute vec4 normal,tangent;
attribute vec2 uv,uv1;
uniform mat4 pv;
uniform vec4 pose;
uniform vec2 motion;
uniform vec4 axles;
varying vec3 world,face,bitangent,tangentDir,local;
varying vec2 tex,tex1;
void main(){
    vec3 p=point;
    vec3 n=normal.xyz;
    vec3 t=tangent.xyz;
    if(normal.w>.5) {
        vec2 center=p.z>0.?axles.xy:axles.zw;
        float a=motion.x;
        mat2 spin=mat2(cos(a),-sin(a),sin(a),cos(a));
        p.yz=center+spin*(p.yz-center);
        n.yz=spin*n.yz;
        t.yz=spin*t.yz;
    } else p.x+=motion.y*max(p.y-.32,0.);
    local=p;
    mat2 yaw=mat2(cos(pose.z),-sin(pose.z),sin(pose.z),cos(pose.z));
    p.xz=pose.xy+yaw*p.xz;
    n.xz=yaw*n.xz;
    t.xz=yaw*t.xz;
    face=n;
    tangentDir=t;
    bitangent=cross(n,t)*(tangent.w>0.?1.:-1.);
    world=p;
    tex=uv;
    tex1=uv1;
    gl_Position=pv*vec4(p.x,p.y,-p.z,1.);
}"""

// Shading follows the GLB materials: base colour factor and texture, normal map, metallic/roughness
// and occlusion maps, authored alpha for blended glass. Each map can sample the model's first or
// second UV set (mapUv). Lamps come from each car's own lamp materials: textured lamp atlases emit
// by luminance inside their front/rear regions, the BMW's separate emissive meshes emit their
// authored colour, and the McLaren / Centenario colour emission maps emit as painted (with the
// authored emissive strength) in the front and rear lamp zones.
internal const val CAR_FRAG="""
precision highp float;
uniform sampler2D diffuseMap,emissionMap,normalMap,propsMap,occMap;
uniform vec4 base,material,pose,emVec,misc,mapUv;
uniform vec4 lampTune,lampSplit,normalXf,propsXf,glowXf;
uniform vec3 eye;
uniform vec2 lights;
varying vec3 world,face,bitangent,tangentDir,local;
varying vec2 tex,tex1;
void main(){
    vec2 uvA=mix(tex,tex1,mapUv.x);
    vec2 uvN=mix(tex,tex1,mapUv.y);
    vec2 uvE=mix(tex,tex1,mapUv.z);
    vec2 uvP=mix(tex,tex1,mapUv.w);
    vec4 albedo=texture2D(diffuseMap,uvA);
    vec3 pigment=albedo.rgb*pow(base.rgb,vec3(.454545));
    float alpha=material.z>.5?base.a*albedo.a:1.;
    float kind=material.w;
    vec3 gn=normalize(face);
    vec3 T=normalize(tangentDir);
    vec3 B=normalize(bitangent);
    vec3 nt=texture2D(normalMap,uvN*normalXf.xy+normalXf.zw).rgb*2.-1.;
    nt.xy*=misc.w;
    vec3 n=normalize(T*nt.x+B*nt.y+gn*nt.z);
    vec4 props=texture2D(propsMap,uvP*propsXf.xy+propsXf.zw);
    float metal=material.x,rough=material.y;
    if(misc.x>.5){ rough*=props.g; metal*=props.b; }
    float occ=misc.y>.5?props.r:1.;
    vec3 view=normalize(eye-world);
    vec3 reflectDir=reflect(-view,n);
    float edge=pow(1.-clamp(abs(dot(n,view)),0.,1.),3.);
    float roadZ=world.z+pose.w;
    float lampZ=mod(roadZ+12.,24.)-12.;
    float pool=1./(1.+.032*lampZ*lampZ);
    vec3 street=normalize(vec3(5.8*sign(world.x+.01)-world.x,6.4-world.y,-lampZ));
    vec3 key=vec3(1.,.84,.66);
    float coat=(.23+.45*metal)*(1.-.61*rough);
    vec3 env=mix(vec3(.09,.095,.125),vec3(.87,.54,.31),exp(-abs(reflectDir.y)*10.));
    float stripe=abs(abs(reflectDir.x)-.78);
    env+=vec3(.76,.72,.68)*exp(-stripe*39.)*smoothstep(-.25,.4,reflectDir.y);
    float spec=pow(max(0.,dot(reflectDir,street)),mix(94.,13.,rough));
    vec3 col=pigment*(vec3(.69,.72,.81)*occ+.25*n.y+key*pool*(.14+.41*max(0.,dot(street,n))));
    col+=env*(edge*.56+coat*.4)+spec*key*(.24+coat)*pool;
    float head=0.,tail=0.;
    vec3 emit=vec3(0.);
    if(kind>.5 && kind<1.5){
        float lum=max(pigment.r,max(pigment.g,pigment.b));
        if(local.z>lampSplit.x) head=smoothstep(lampTune.x,lampTune.y,lum)*lampSplit.z;
        else if(local.z<lampSplit.y) tail=smoothstep(lampTune.z,lampTune.w,lum)*lampSplit.w;
    } else if(kind>1.5 && kind<2.5){
        float gain=.95+.055*min(emVec.a,10.);
        vec3 e=emVec.rgb*gain*lights.x;
        if(local.z<lampSplit.y) emit+=e*(.72+.62*lights.y); else emit+=e;
    } else if(kind>2.5 && kind<3.5){
        // Authored colour emission map: follow the GLB emissive factor and strength, then scale each
        // model's lamp zones with its own head/tail gains. Parked lamps stay off; rear lamps dim
        // until the brake is pressed.
        vec3 e=texture2D(emissionMap,uvE*glowXf.xy+glowXf.zw).rgb*emVec.rgb*(.7*min(emVec.a,6.));
        if(local.z>lampSplit.x) emit+=e*lampSplit.z*lights.x;
        else if(local.z<lampSplit.y) emit+=e*lampSplit.w*lights.x*(.55+.5*lights.y);
    }
    vec3 red=mix(vec3(.82,.018,.008),vec3(1.7,.26,.085),lights.y);
    col+=vec3(1.,.98,.9)*head*lampSplit.z*lights.x*1.6;
    col+=red*tail*lampSplit.w*lights.x*(1.25+.85*lights.y);
    col+=emit;
    if(alpha<.004) discard;
    gl_FragColor=vec4(col,alpha);
}"""

// Lamp settings measured per model from its own lamp materials: texture luminance percentiles
// weighted by lamp surface area (most of each LightA lamp mesh sits on the grey lens band, with
// small bright LED elements), and the local z where the front lamps end and the rear lamps begin.
// Order matches garageNames: 720S, M4, 911 GT3, Centenario, F8, Mustang GTD.
// [0..3] head lo/hi, tail lo/hi luminance; [4] front lamp z; [5] rear lamp z; [6] head gain; [7] tail gain.
// The M4 uses separate emissive meshes and the 720S / Centenario use colour emission maps, so for
// those the luminance thresholds are unused and the zone split and gains do all the work.
// Centenario: DRLs and headlamps sit at z 1.55..2.13, tail strips at z -2.42..-1.88 and the
// high-mounted stop lamp at z -0.09..-0.03; nothing lies between z 0.25 and 0.9.
internal val carLampTune=arrayOf(
    floatArrayOf(.46f,.50f,.46f,.52f, 1.44f,-1.30f, 4.3f,4.3f),
    floatArrayOf(0f,1f,0f,1f, 0f,0f, 1f,1f),
    floatArrayOf(.36f,.56f,.32f,.52f, 1.44f,-1.58f, 1f,1f),
    floatArrayOf(0f,1f,0f,1f, 0.90f,0.25f, 0.55f,0.9f),
    floatArrayOf(.45f,.60f,.40f,.58f, 0.70f,-1.93f, 1f,1f),
    floatArrayOf(.22f,.34f,.26f,.46f, 0.25f,-0.95f, 1f,1f),
)

// Decodes a model's original embedded images on a worker thread so the swap to a newly picked
// car only has to upload textures. One decoded model is kept ready at a time.
internal object CarTextures {
    private class Pack(val id:Int,val bitmaps:Array<Bitmap?>)
    private val lock=Object()
    private var ready:Pack?=null
    private var pending=-1
    private var next=-1
    private var source:AssetManager?=null
    private val worker=Thread({ loop() },"car-textures").apply { isDaemon=true; start() }
    // GPU texture limit, learned on the GL thread; the decoder only downsamples images above it.
    @Volatile private var limit=8192
    fun setLimit(value:Int) { if(value>0) limit=value }

    fun request(assets:AssetManager,id:Int) {
        synchronized(lock) {
            if(ready?.id==id || pending==id || next==id) return
            source=assets;next=id;lock.notifyAll()
        }
    }
    fun isPending(id:Int):Boolean=synchronized(lock) { pending==id || next==id }
    fun take(id:Int):Array<Bitmap?>?=synchronized(lock) {
        val pack=ready ?: return null
        if(pack.id!=id) return null
        ready=null
        pack.bitmaps
    }
    // Native resolution; only images larger than the GPU limit are halved.
    fun decode(bytes:ByteArray,width:Int,height:Int,limit:Int):Bitmap? {
        var sample=1
        while(maxOf(width,height)/sample>limit) sample*=2
        val options=BitmapFactory.Options().apply {
            inScaled=false;inPremultiplied=false;inPreferredConfig=Bitmap.Config.ARGB_8888
            inSampleSize=sample
        }
        return BitmapFactory.decodeByteArray(bytes,0,bytes.size,options)
    }
    private fun loop() {
        while(true) {
            val id:Int;val assets:AssetManager
            synchronized(lock) {
                while(next<0) lock.wait()
                id=next;next=-1;pending=id;assets=source!!
            }
            var bitmaps:Array<Bitmap?>?=null
            try {
                val list=mutableListOf<Bitmap?>()
                DataInputStream(assets.open("fleet/${23+id}.mesh").buffered(65536)).use { input ->
                    check(input.readInt()==0x43415233)
                    input.readInt()
                    val count=input.readInt()
                    for(i in 0 until count) {
                        val w=input.readInt();val h=input.readInt()
                        val bytes=ByteArray(input.readInt());input.readFully(bytes)
                        list.add(decode(bytes,w,h,limit))
                    }
                }
                bitmaps=list.toTypedArray()
            } catch(t:Throwable) { bitmaps=null }
            synchronized(lock) {
                if(pending==id) pending=-1
                if(bitmaps!=null) {
                    ready?.bitmaps?.forEach { it?.recycle() }
                    ready=Pack(id,bitmaps)
                }
            }
        }
    }
}

internal class PlayerCars(private val shader:Int,private val assets:AssetManager) {
    private class Batch(val ids:IntArray,val count:Int,
        val albedo:Int,val emission:Int,val normal:Int,val props:Int,val occ:Int,
        val base:FloatArray,val material:FloatArray,val emVec:FloatArray,val misc:FloatArray,
        val nxf:FloatArray,val mxf:FloatArray,val gxf:FloatArray,val mapUv:FloatArray)
    private class Body(val textures:IntArray,val batches:List<Batch>) {
        fun release() {
            glDeleteTextures(textures.size,textures,0)
            for(b in batches) glDeleteBuffers(2,b.ids,0)
        }
    }
    private val bodies=mutableMapOf<Int,Body>()
    private var shown=-1   // model currently on screen for the player's own car
    private fun loc(name:String)=glGetUniformLocation(shader,name)
    private val matrix=loc("pv")
    private val eye=loc("eye")
    private val pose=loc("pose")
    private val motion=loc("motion")
    private val axles=loc("axles")
    private val base=loc("base")
    private val material=loc("material")
    private val emVec=loc("emVec")
    private val misc=loc("misc")
    private val lights=loc("lights")
    private val lampTune=loc("lampTune")
    private val lampSplit=loc("lampSplit")
    private val normalXf=loc("normalXf")
    private val propsXf=loc("propsXf")
    private val glowXf=loc("glowXf")
    private val mapUv=loc("mapUv")
    private val diffuseMap=loc("diffuseMap")
    private val emissionMap=loc("emissionMap")
    private val normalMap=loc("normalMap")
    private val propsMap=loc("propsMap")
    private val occMap=loc("occMap")

    private fun solid(r:Int,g:Int,b:Int,a:Int)=byteArrayOf(r.toByte(),g.toByte(),b.toByte(),a.toByte())
    private fun putTexture(unit:Int,id:Int,rgba:ByteArray) {
        glActiveTexture(GL_TEXTURE0+unit)
        glBindTexture(GL_TEXTURE_2D,id)
        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA,1,1,0,GL_RGBA,GL_UNSIGNED_BYTE,ByteBuffer.wrap(rgba))
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR)
    }

    private fun load(id:Int):Body {
        val batches=mutableListOf<Batch>()
        val limit=IntArray(1);glGetIntegerv(GL_MAX_TEXTURE_SIZE,limit,0)
        val maxSize=limit[0].coerceAtLeast(64)
        CarTextures.setLimit(maxSize)
        val pre=CarTextures.take(id)
        DataInputStream(assets.open("fleet/${23+id}.mesh").buffered(65536)).use { input ->
            check(input.readInt()==0x43415233)
            var remaining=input.readInt()
            val maps=input.readInt()
            val textures=IntArray(4+maps)
            glGenTextures(textures.size,textures,0)
            // Defaults for materials without that slot: white, black, flat normal, neutral props.
            putTexture(0,textures[0],solid(255,255,255,255))
            putTexture(0,textures[1],solid(0,0,0,255))
            putTexture(0,textures[2],solid(128,128,255,255))
            putTexture(0,textures[3],solid(255,255,255,255))
            for(i in 0 until maps) {
                val w=input.readInt();val h=input.readInt()
                val bytes=ByteArray(input.readInt());input.readFully(bytes)
                val cached=pre?.getOrNull(i)?.takeIf { !it.isRecycled && maxOf(it.width,it.height)<=maxSize }
                val bmp=cached ?: CarTextures.decode(bytes,w,h,maxSize)
                glActiveTexture(GL_TEXTURE0)
                glBindTexture(GL_TEXTURE_2D,textures[4+i])
                if(bmp!=null) {
                    GLUtils.texImage2D(GL_TEXTURE_2D,0,bmp,0)
                    if(pre==null || pre.getOrNull(i)!==bmp) bmp.recycle()
                } else {
                    glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA,1,1,0,GL_RGBA,GL_UNSIGNED_BYTE,ByteBuffer.wrap(solid(255,255,255,255)))
                }
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR_MIPMAP_LINEAR)
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR)
                glGenerateMipmap(GL_TEXTURE_2D)
            }
            pre?.forEach { it?.recycle() }
            fun slot(s:Int,missing:Int)=if(s<0) textures[missing] else textures[4+s]
            fun upload(target:Int,buffer:Int,len:Int) {
                val bytes=ByteArray(len)
                input.readFully(bytes)
                glBindBuffer(target,buffer)
                glBufferData(target,len,ByteBuffer.wrap(bytes),GL_STATIC_DRAW)
            }
            while(true) {
                val count=input.readInt()
                if(count==0) break
                val indices=input.readInt()
                val albedo=slot(input.readInt(),0)
                val glow=slot(input.readInt(),1)
                val normal=slot(input.readInt(),2)
                val props=slot(input.readInt(),3)
                val occ=slot(input.readInt(),3)
                val role=input.readInt()
                val transparent=input.readInt()
                val flags=input.readInt()
                val rgba=FloatArray(4) { input.readFloat() }
                val em=FloatArray(4) { input.readFloat() }
                val met=input.readFloat();val rough=input.readFloat();val nscale=input.readFloat();val cut=input.readFloat()
                val nxf=FloatArray(4) { input.readFloat() }
                val mxf=FloatArray(4) { input.readFloat() }
                val gxf=FloatArray(4) { input.readFloat() }
                val material=floatArrayOf(met,rough,transparent.toFloat(),role.toFloat())
                val misc=floatArrayOf((flags and 1).toFloat(),((flags shr 1) and 1).toFloat(),cut,nscale)
                // Which maps sample the second UV set (base, normal, emissive, metal/rough/occlusion).
                val uvSel=floatArrayOf(if(flags and 4!=0) 1f else 0f,if(flags and 8!=0) 1f else 0f,
                    if(flags and 16!=0) 1f else 0f,if(flags and 32!=0) 1f else 0f)
                val ids=IntArray(2)
                glGenBuffers(2,ids,0)
                upload(GL_ARRAY_BUFFER,ids[0],count*36)
                upload(GL_ELEMENT_ARRAY_BUFFER,ids[1],indices*2)
                batches.add(Batch(ids,indices,albedo,glow,normal,props,occ,rgba,material,em,misc,nxf,mxf,gxf,uvSel))
                remaining-=indices/3
            }
            check(remaining==0)
            // Opaque parts must be drawn first and write depth; glass and other blended parts draw
            // over them afterwards. GLB material order can interleave the two (the Centenario lists
            // its glass and interior before its body and lamps), so sort instead of trusting the file.
            return Body(textures,batches.sortedBy { it.material[2] > .5f })
        }
    }

    fun draw(snap:Shot,me:Explorer,pv:FloatArray,view:FloatArray) {
        val express=snap.scene.work!!.street!=null
        fun model(p:Explorer)=when { p.id==me.id -> raceCarStyle;express -> p.checkpoint;else -> p.id }
        // While a freshly picked car is still being decoded, keep showing the previous one.
        var own=raceCarStyle
        if(!bodies.containsKey(own) && CarTextures.isPending(own) && bodies.containsKey(shown)) own=shown
        shown=own
        val used=snap.scene.players.map { if(it.id==me.id) own else model(it) }.toSet()
        for(i in bodies.keys.toList()) if(i !in used) bodies.remove(i)?.release()
        glUseProgram(shader)
        glEnableVertexAttribArray(3)
        glEnableVertexAttribArray(4)
        glUniform1i(diffuseMap,0)
        glUniform1i(emissionMap,1)
        glUniform1i(normalMap,2)
        glUniform1i(propsMap,3)
        glUniform1i(occMap,4)
        glUniformMatrix4fv(matrix,1,false,pv,0)
        fun camera(i:Int)=-(view[i]*view[12]+view[i+1]*view[13]+view[i+2]*view[14])
        glUniform3f(eye,camera(0),camera(4),-camera(8))
        for(p in snap.scene.players.sortedBy { if(it.id==me.id) 0 else 1 }) {
            if(p.id==me.id && snap.interior) continue
            val z=if(express) p.travel-me.travel else p.pos.z
            if(express && (z !in -104f..104f || p.id!=me.id && kotlin.math.abs(z)<4.7f && kotlin.math.abs(p.pos.x-me.pos.x)<2.05f)) continue
            val id=if(p.id==me.id) own else model(p)
            val body=bodies.getOrPut(id) { load(id) }
            glUniform4f(pose,p.pos.x,z,p.yaw,if(express) me.travel else 0f)
            glUniform2f(motion,p.stride,p.vertical.coerceIn(-.08f,.08f))
            glUniform4fv(axles,1,fleetAxles,id*4)
            glUniform4fv(lampTune,1,carLampTune[id],0)
            glUniform4fv(lampSplit,1,carLampTune[id],4)
            glUniform2f(lights,if(snap.lamp || p.id!=me.id) 1f else 0f,if(p.id==me.id && snap.braking) 1f else 0f)
            var glass=false
            for(b in body.batches) {
                // Blended batches never write depth; opaque batches always do.
                val blend=b.material[2]>.5f
                if(blend!=glass) {
                    glass=blend
                    if(glass) {
                        glEnable(GL_BLEND)
                        glBlendFunc(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA)
                        glDepthMask(false)
                        glDepthFunc(GL_LEQUAL)
                    } else {
                        glDisable(GL_BLEND)
                        glDepthMask(true)
                        glDepthFunc(GL_LESS)
                    }
                }
                glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_2D,b.albedo)
                glActiveTexture(GL_TEXTURE1);glBindTexture(GL_TEXTURE_2D,b.emission)
                glActiveTexture(GL_TEXTURE2);glBindTexture(GL_TEXTURE_2D,b.normal)
                glActiveTexture(GL_TEXTURE3);glBindTexture(GL_TEXTURE_2D,b.props)
                glActiveTexture(GL_TEXTURE4);glBindTexture(GL_TEXTURE_2D,b.occ)
                glUniform4fv(base,1,b.base,0)
                glUniform4fv(material,1,b.material,0)
                glUniform4fv(emVec,1,b.emVec,0)
                glUniform4fv(misc,1,b.misc,0)
                glUniform4fv(normalXf,1,b.nxf,0)
                glUniform4fv(propsXf,1,b.mxf,0)
                glUniform4fv(glowXf,1,b.gxf,0)
                glUniform4fv(mapUv,1,b.mapUv,0)
                glBindBuffer(GL_ARRAY_BUFFER,b.ids[0])
                glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,b.ids[1])
                glVertexAttribPointer(0,3,GL_FLOAT,false,36,0)
                glVertexAttribPointer(1,4,GL_BYTE,false,36,12)
                glVertexAttribPointer(2,2,GL_FLOAT,false,36,20)
                glVertexAttribPointer(3,4,GL_BYTE,false,36,16)
                glVertexAttribPointer(4,2,GL_FLOAT,false,36,28)
                glDrawElements(GL_TRIANGLES,b.count,GL_UNSIGNED_SHORT,0)
            }
            if(glass) {
                glDisable(GL_BLEND)
                glDepthMask(true)
                glDepthFunc(GL_LESS)
            }
        }
        glDisableVertexAttribArray(4)
        glDisableVertexAttribArray(3)
        glBindBuffer(GL_ARRAY_BUFFER,0)
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,0)
        for(u in 0..4) { glActiveTexture(GL_TEXTURE0+u);glBindTexture(GL_TEXTURE_2D,0) }
        glActiveTexture(GL_TEXTURE0)
    }
}
