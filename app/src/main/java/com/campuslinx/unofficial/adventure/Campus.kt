package com.campuslinx.unofficial.adventure

import kotlin.math.*

data class Point(val x:Float,val y:Float) {
    val u get() = (x-y)*.8660254f
    val v get() = (x+y)*.5f
    operator fun plus(d:Point) = Point(x+d.x,y+d.y)
    operator fun minus(d:Point) = Point(x-d.x,y-d.y)
    operator fun times(k:Float) = Point(x*k,y*k)
    fun length() = hypot(x,y)
}

val plaza = Point(112f,325f)
val south = Point(166f,452f)
val lake = Point(201f,452f)
val gardens = listOf(
    "Sunbridge" to Point(201f,452f),
    "Lantern Court" to Point(269f,566f),
    "Orchard" to Point(296f,488f)
)

fun inWater(p:Point):Boolean {
    val d=p-lake
    return abs(d.y)>3.2f && (d.x/29).pow(2)+(d.y/19).pow(2)<1f
}

// Screen-space velocity, independent of device pixel density and frame rate.
fun accelerate(velocity:Point,stick:Point,seconds:Float):Point {
    val r=stick.length()
    val strength=((r-.12f)/.88f).coerceIn(0f,1f)
    val desired=stick*(strength*strength/r.coerceAtLeast(.01f))
    val k=if(strength==0f) 19f else 10f
    val v=velocity+(desired-velocity)*(1f-exp(-k*seconds))
    return if(strength==0f && v.length()<.012f) Point(0f,0f) else v
}

class Feature(val type:String,val name:String,val levels:Int,val vertices:List<Point>) {
    val minX=vertices.minOf { it.x }
    val minY=vertices.minOf { it.y }
    val maxX=vertices.maxOf { it.x }
    val maxY=vertices.maxOf { it.y }
    val center=Point((minX+maxX)/2,(minY+maxY)/2)
    val height=if(type=="building") (if(levels==0) 3 else levels)*2.5f+1 else 0f
    val title = name.removePrefix("ITER ").replace("Bansuri Guru Auditorium","Auditorium")
        .replace("Administrative Block","Admin").replace("Centre for Data Science","Data Science")
        .replace("S-Block (Sports Complex)","S-Block").replace("Basketball Court","Basketball")
    fun contains(p:Point, margin:Float=0f):Boolean {
        if(p.x<minX-margin || p.y<minY-margin || p.x>maxX+margin || p.y>maxY+margin) return false
        var inside=false
        for(i in 1 until vertices.size) {
            val a=vertices[i-1];val b=vertices[i]
            val dx=b.x-a.x; val dy=b.y-a.y
            if((a.y>p.y)!=(b.y>p.y) && p.x<a.x+(p.y-a.y)*dx/dy) inside=!inside
            if(margin>0f) {
                val t=(((p.x-a.x)*dx+(p.y-a.y)*dy)/(dx*dx+dy*dy).coerceAtLeast(.001f)).coerceIn(0f,1f)
                val ex=p.x-a.x-t*dx; val ey=p.y-a.y-t*dy
                if(ex*ex+ey*ey<=margin*margin) return true
            }
        }
        return inside
    }
}

class Campus(raw:String) {
    val features=raw.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }.map { row ->
        val parts=row.split('|')
        Feature(parts[1],parts[2],parts[3].toInt(),parts[4].split(' ').map {
            Point(it.substringBefore(',').toFloat(),it.substringAfter(',').toFloat())
        })
    }.toList()
    val grounds=features.single { it.type=="boundary" }
    val buildings=features.filter { it.type=="building" }.sortedBy { it.center.v }
    val locations=features.filter { it.name.isNotBlank() && it!=grounds }
    val trees=grounds.vertices.filterIndexed { i,p -> i%2==0 && buildings.none { it.contains(p,4f) } } +
        features.filter { it.type=="garden" }.flatMap { f -> f.vertices.filterIndexed { i,_ -> i%2==0 } }
    val grove=buildList {
        val random=kotlin.random.Random(72)
        val roads=features.filter { it.type=="service" || it.type=="path" }.flatMap { it.vertices.zipWithNext() }
        repeat(650) {
            val a=Point(random.nextInt(90,349).toFloat(),random.nextInt(400,650).toFloat())
            if(!grounds.contains(a) || (a-lake).length()<40 || abs(a.y-452)<7 ||
                (a.y<452 && abs(a.x-147)<5) ||
                gardens.any { (a-it.second).length()<24 } || any { t:Point -> (a-t).length()<8 }) return@repeat
            if(roads.none { (start,end) ->
                val v=end-start;val d=a-start
                val t=((v.x*d.x+v.y*d.y)/(v.x*v.x+v.y*v.y).coerceAtLeast(.1f)).coerceIn(0f,1f)
                (d-v*t).length()<6
            }) add(a)
        }
    }
    fun legal(pos:Point)=grounds.contains(pos) && !inWater(pos) &&
        (pos.y>325f || buildings.none { it.contains(pos,.85f) }) &&
        (pos.y<398f || grove.none { abs(pos.x-it.x)<1.1f && abs(pos.y-it.y)<1.1f }) &&
        trees.none { abs(pos.x-it.x)<1.2f && abs(pos.y-it.y)<1.2f }

    // Game doorways, placed outside the wall on a walkable tile.
    val doors=(buildings+features.filter { it.type=="pitch" && it.title in listOf("Futsal","Basketball") }).associateWith { f ->
        if(f.type=="pitch" && legal(f.center)) f.center else
        if(f.title=="Central Library") Point(104f,313f) else
        f.vertices.zipWithNext().sortedByDescending { (a,b) -> (a.v+b.v)*.5f+(a-b).length()*.5f }
            .firstNotNullOf { (a,b) ->
                val mid=(a+b)*.5f
                listOf(Point(2f,2f),Point(0f,3f),Point(3f,0f),Point(-3f,0f),Point(0f,-3f))
                    .map { mid+it }.firstOrNull(::legal)
            }
    }
    fun move(start:Point,screen:Point,metres:Float):Point {
        val x=screen.x/.8660254f
        val delta=Point(screen.y+x/2,screen.y-x/2)
        val steps=ceil(metres/.4f).toInt().coerceAtLeast(1)
        val d=delta*(metres*screen.length()/(steps*delta.length().coerceAtLeast(.001f)))
        var pos=start
        repeat(steps) {
            val next=pos+d
            val xx=Point(next.x,pos.y); val yy=Point(pos.x,next.y)
            pos=when {
                legal(next) -> next
                legal(xx) && xx!=pos -> xx
                legal(yy) -> yy
                else -> pos
            }
        }
        return pos
    }
}
