package com.campuslinx.unofficial.hostel

import kotlin.math.abs
import kotlin.math.max

// Head anchors are projected on the render thread using the same view and pose as the mesh.
internal data class Marker(val id:Int,val x:Float,val y:Float)
internal data class HeadFrame(val scene:Int,val anchors:List<Marker>)
internal data class TagBox(val id:Int,val x:Float,val y:Float,val headX:Float,val headY:Float)
internal const val CPU_ID=MAX_PLAYERS

internal fun tugCameraZ(f:MatchFrame,aspect:Float):Float {
    // Leave room for tension travel, the pull animation and a tag on each outside shoulder.
    val longest=max(f.sideSize(1),f.sideSize(-1))
    val halfSpan=13.3f+TUG_SPACING*(longest-1)
    return max(14f,halfSpan/(aspect*.49f))
}

// Keep identifiers separate even when contestants share a tile or jump in sync.
// The closest available position wins. Resolve crowded groups in stable player order.
internal fun placeTags(anchors:List<Marker>,width:Float,height:Float,self:Int,lobby:Boolean):List<TagBox> {
    val placed=ArrayList<TagBox>(anchors.size)
    fun place(head:Marker) {
        if(head.x !in 0f..1f || head.y !in 0f..1f) return
        val hx=head.x*width
        val hy=head.y*height
        val start=hx.coerceIn(21f,width-21f)
        val top=if(lobby) 19f else 97f
        val y0=(hy-13f).coerceIn(top,height-18f)
        var best=Float.MAX_VALUE
        var bestX=start
        var bestY=y0
        for(row in 0..6) {
            val y=y0-19f*row
            if(y<top) break
            for(column in 0..28) {
                val delta=((column+1)/2)*(if(column%2==0) 32f else -32f)
                val x=start+delta
                if(x<19f || x>width-19f) continue
                val score=abs(delta)+row*26f
                if(score>=best) continue
                if(lobby && (x<345f && y<312f || x>width-112f && y<72f)) continue
                if(placed.any {abs(it.x-x)<31.5f && abs(it.y-y)<18.5f}) continue
                bestX=x;bestY=y;best=score
                if(score==0f) break
            }
            if(best<=(row+1)*26f) break
        }
        if(best<Float.MAX_VALUE) placed.add(TagBox(head.id,bestX,bestY,hx,hy))
    }
    anchors.firstOrNull {it.id==self}?.let {place(it)}
    for(head in anchors) if(head.id!=self) place(head)
    return placed
}
