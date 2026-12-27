package com.campuslinx.unofficial.adventure

import kotlin.math.*

/** Same coordinates as CampusArt. Resolve the last painted face first. */
internal fun Campus.gameAt(u:Float,v:Float):Feature? {
    // The small markers are painted over all buildings.
    doors.entries.minByOrNull { (_,p) -> hypot(p.u-u,p.v-3-v) }?.let { (f,p) ->
        if(abs(p.u-u)<=3f && v in p.v-6f..p.v+1f) return f
    }
    val half=(u/.8660254f)*.5f
    for(f in buildings.asReversed()) {
        val roof=v+f.height
        if(f.contains(Point(roof+half,roof-half),.32f)) return f
        for(i in 1 until f.vertices.size) {
            val a=f.vertices[i-1]
            val b=f.vertices[i]
            if(u<min(a.u,b.u) || u>max(a.u,b.u)) continue
            val span=b.u-a.u
            if(abs(span)<.001f) continue
            val base=a.v+(b.v-a.v)*(u-a.u)/span
            if(v in base-f.height..base) return f
        }
    }
    return doors.keys.firstOrNull { it.type=="pitch" && it.contains(Point(v+half,v-half),.35f) }
}

internal fun Campus.chartGame(x:Float,y:Float,width:Float,height:Float):Feature? {
    val scale=min(width/630f,height/504f)
    if(scale<=0) return null
    val u=(x-(width-630*scale)/2)/scale+WEST+55f
    val v=(y-(height-504*scale)/2)/scale+NORTH+25f
    return gameAt(u,v)
}
