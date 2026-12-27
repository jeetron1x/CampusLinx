package com.campuslinx.unofficial.archive

import kotlin.math.*

// Visibility graph shared by the compass and patrol, inflated beyond the player's radius.
// Only the first visible corner changes while moving. The room geometry is static apart
// from the far door, so each target has a cached shortest-path tree.
object Wayfinding {
    private val junctions=buildList {
        for(b in Stacks.blocks.filter { it.kind=="shelf" || it.kind=="desk" || it.kind=="switch" }) {
            for(x in listOf(b.left-.56f,b.right+.56f)) for(z in listOf(b.low-.56f,b.high+.56f)) {
                val p=Pos(x,z)
                if(Stacks.valid(p,false,.36f)) add(p)
            }
        }
        add(Pos(0f,22.25f))
        add(Pos(0f,24.1f))
    }
    private fun clear(p:Pos,q:Pos,open:Boolean)=Stacks.clearance(p,q-p,open,.336f)>=1f
    private val links by lazy { junctions.map { a ->
        junctions.mapIndexedNotNull { i,b ->
            if(a!=b && clear(a,b,true)) i to (b-a).length() else null
        }
    } }
    private fun build(goal:Pos,open:Boolean):FloatArray {
        val dist=FloatArray(junctions.size) { i ->
            val a=junctions[i]
            if(clear(a,goal,open)) (a-goal).length() else Float.POSITIVE_INFINITY
        }
        val used=BooleanArray(dist.size)
        repeat(dist.size) {
            var k=-1
            for(i in dist.indices) if(!used[i] && (k<0 || dist[i]<dist[k])) k=i
            if(!dist[k].isFinite()) return dist
            used[k]=true
            for((i,d) in links[k]) {
                if(!open && junctions[i].z>23) continue
                dist[i]=min(dist[i],dist[k]+d)
            }
        }
        return dist
    }
    private val costs=object:LinkedHashMap<Pair<Pos,Boolean>,FloatArray>(32,.75f,true) {
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<Pair<Pos,Boolean>,FloatArray>)=size>32
    }
    @Synchronized fun next(p:Pos,goal:Pos,open:Boolean):Pos {
        if(clear(p,goal,open)) return goal
        // If the player is pressed flush against a shelf, take a step away first.
        for(b in Stacks.solids(open)) {
            if(!b.touches(p,.34f)) continue
            val edge=Pos(p.x.coerceIn(b.left,b.right),p.z.coerceIn(b.low,b.high))
            val step=p+(p-edge)*1.5f
            if(Stacks.valid(step,open)) return step
        }
        val key=goal to open
        val dist=costs.getOrPut(key) { build(goal,open) }
        var minCost=Float.POSITIVE_INFINITY
        var result=goal
        for(i in junctions.indices) {
            val delta=(p-junctions[i]).length()
            val candidate=delta+dist[i]
            if(delta>.06f && candidate<minCost && clear(p,junctions[i],open)) {
                minCost=candidate
                result=junctions[i]
            }
        }
        return result
    }
}
