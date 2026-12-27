package com.campuslinx.unofficial.archive

import android.content.res.AssetManager
import android.opengl.GLES20.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

// Shanghai circuit scenery (assets/circuit/circuit.bin): road, kerbs, walls, floodlight masts, start
// gantry, grandstands and the city backdrop, packed as frustum-culled chunks. tools/circuit_shanghai.py
// writes the file, little endian:
//   "CLX1", int chunkCount, int lampCount,
//   lampCount  * 5 floats   (x, y, z, radius, intensity)
//   chunkCount * 4 floats + 4 ints (centre xyz, radius, first vertex, vertex count, first index, index count)
//   every chunk's vertices (10 floats: pos3, tint3, light, 10*material + glow, u, v)
//   every chunk's triangles as uint16 indices local to the chunk.
// The whole scenery is one VBO + one IBO; a chunk is a byte window into them.
internal class CircuitScene {
    private var vbo=0
    private var ibo=0
    private var chunks=0
    private var firstVert=IntArray(0)   // first vertex of each chunk
    private var firstIndex=IntArray(0)  // first index of each chunk
    private var indexCount=IntArray(0)  // index count of each chunk
    private var sphere=FloatArray(0)    // cx, cy, cz, radius per chunk
    private var lamps=FloatArray(0)     // x, y, z, radius, intensity per lamp
    private val planes=FloatArray(24)

    val ok:Boolean get()=vbo!=0 && chunks>0
    val lampCount:Int get()=lamps.size/5
    fun lampX(i:Int)=lamps[i*5]
    fun lampY(i:Int)=lamps[i*5+1]
    fun lampZ(i:Int)=lamps[i*5+2]
    fun lampRadius(i:Int)=lamps[i*5+3]

    fun load(assets:AssetManager?,file:String) {
        vbo=0;ibo=0;chunks=0
        if(assets==null) return
        val bytes=try { assets.open(file).use { it.readBytes() } } catch(e:Exception) {
            android.util.Log.w("CampusLinx","circuit scenery unavailable: "+e.message)
            return
        }
        if(bytes.size<12 || bytes[0]!='C'.code.toByte() || bytes[1]!='L'.code.toByte() ||
            bytes[2]!='X'.code.toByte() || bytes[3]!='1'.code.toByte()) {
            android.util.Log.w("CampusLinx","circuit scenery has an unknown format")
            return
        }
        // One direct copy: the vertex data sits in the middle of the file, indices at the end.
        val data=ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.LITTLE_ENDIAN)
        data.put(bytes)
        data.position(4)
        val count=data.int
        val lampN=data.int
        if(count<=0 || lampN<=0 || 12L+20L*lampN+32L*count>bytes.size) return
        lamps=FloatArray(lampN*5)
        for(i in lamps.indices) lamps[i]=data.float
        sphere=FloatArray(count*4);firstVert=IntArray(count);firstIndex=IntArray(count);indexCount=IntArray(count)
        var totalV=0
        var totalI=0
        for(c in 0 until count) {
            for(k in 0..3) sphere[c*4+k]=data.float
            val vo=data.int;val vc=data.int;val io=data.int;val ic=data.int
            if(vo<0 || vc<=0 || io<0 || ic<=0) return
            firstVert[c]=vo;firstIndex[c]=io;indexCount[c]=ic
            totalV=max(totalV,vo+vc);totalI=max(totalI,io+ic)
        }
        val vertStart=data.position()
        if(vertStart+totalV.toLong()*40+totalI.toLong()*2>bytes.size) return
        val ids=IntArray(2)
        glGenBuffers(2,ids,0)
        data.position(vertStart)
        glBindBuffer(GL_ARRAY_BUFFER,ids[0])
        glBufferData(GL_ARRAY_BUFFER,totalV*40,data.slice().order(ByteOrder.LITTLE_ENDIAN),GL_STATIC_DRAW)
        data.position(vertStart+totalV*40)
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,ids[1])
        glBufferData(GL_ELEMENT_ARRAY_BUFFER,totalI*2,data.slice().order(ByteOrder.LITTLE_ENDIAN),GL_STATIC_DRAW)
        val err=glGetError()
        glBindBuffer(GL_ARRAY_BUFFER,0)
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,0)
        if(err!=GL_NO_ERROR) {
            android.util.Log.w("CampusLinx","circuit scenery upload failed: 0x"+Integer.toHexString(err))
            glDeleteBuffers(2,ids,0)
            return
        }
        vbo=ids[0];ibo=ids[1];chunks=count
    }

    // Draws every chunk whose bounding sphere is inside the view frustum. World positions are (x, y, -z)
    // because the scene vertex shader flips z before projecting (same convention as the camera matrices).
    fun draw(pv:FloatArray) {
        if(!ok) return
        val rows=intArrayOf(0,0,1,1,2,2)
        val signs=floatArrayOf(1f,-1f,1f,-1f,1f,-1f)
        for(p in 0..5) {
            // Gribb-Hartmann: plane = row3 + sign*row_r, so the positive side always faces into the view.
            val r=rows[p];val s=signs[p]
            val a=pv[3]+s*pv[r];val b=pv[7]+s*pv[4+r];val c=pv[11]+s*pv[8+r];val d=pv[15]+s*pv[12+r]
            val inv=1f/max(hypot(a,hypot(b,c)),1e-9f)
            planes[p*4]=a*inv;planes[p*4+1]=b*inv;planes[p*4+2]=c*inv;planes[p*4+3]=d*inv
        }
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,ibo)
        var bound=-1
        for(c in 0 until chunks) {
            val cx=sphere[c*4];val cy=sphere[c*4+1];val cz=-sphere[c*4+2];val rad=sphere[c*4+3]
            var inside=true
            for(p in 0..5) {
                if(planes[p*4]*cx+planes[p*4+1]*cy+planes[p*4+2]*cz+planes[p*4+3]<-rad) { inside=false;break }
            }
            if(!inside) continue
            if(bound!=c) {
                glBindBuffer(GL_ARRAY_BUFFER,vbo)
                val base=firstVert[c]*40
                glVertexAttribPointer(0,3,GL_FLOAT,false,40,base)
                glVertexAttribPointer(1,3,GL_FLOAT,false,40,base+12)
                glVertexAttribPointer(2,4,GL_FLOAT,false,40,base+24)
                bound=c
            }
            glDrawElements(GL_TRIANGLES,indexCount[c],GL_UNSIGNED_SHORT,firstIndex[c]*2)
        }
        glBindBuffer(GL_ARRAY_BUFFER,0)
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,0)
    }

    // Writes the up to `max` (at most 8) lamps nearest to (x, z) as (x, y, z, radius) into out for the
    // scene shader; unused slots are zeroed.
    fun nearestLamps(x:Float,z:Float,out:FloatArray,max:Int) {
        val slots=min(max,8)
        val used=BooleanArray(lampCount)
        var filled=0
        for(slot in 0 until slots) {
            var best=-1
            var bestD=Float.MAX_VALUE
            for(i in 0 until lampCount) {
                if(used[i]) continue
                val dx=lamps[i*5]-x;val dz=lamps[i*5+2]-z
                val d=dx*dx+dz*dz
                if(d<bestD) { bestD=d;best=i }
            }
            if(best<0) break
            used[best]=true
            out[slot*4]=lamps[best*5];out[slot*4+1]=lamps[best*5+1];out[slot*4+2]=lamps[best*5+2]
            out[slot*4+3]=lamps[best*5+3]
            filled=slot+1
        }
        for(slot in filled until slots) { out[slot*4]=0f;out[slot*4+1]=0f;out[slot*4+2]=0f;out[slot*4+3]=0f }
    }
}
