package com.campuslinx.unofficial.adventure

import android.graphics.*
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.*
import kotlin.random.Random

internal const val WEST=-505f
internal const val NORTH=-34f
internal const val SCALE=3f
internal class CampusArt(val map:Campus) {
    private val bitmap=Bitmap.createBitmap(2310,1710,Bitmap.Config.ARGB_8888)
    private val c=Canvas(bitmap)
    private val p=Paint()
    private val random=Random(491040107)
    private fun pen(color:Int,width:Float=0f):Paint {
        p.color=color or -0x1000000
        p.strokeWidth=width
        p.strokeJoin=Paint.Join.ROUND
        p.style=if(width==0f) Paint.Style.FILL else Paint.Style.STROKE
        return p
    }
    private fun outline(f:Feature,h:Float=0f):Path {
        val path=Path()
        f.vertices.forEachIndexed { i,a ->
            if(i==0) path.moveTo(a.u,a.v-h) else path.lineTo(a.u,a.v-h)
        }
        return path
    }
    private fun spot(u:Float,v:Float,r:Float,color:Int) =
        c.drawOval(u-r,v-r*.6f,u+r,v+r*.6f,pen(color))
    private fun line(a:Point,b:Point,h:Float,color:Int,width:Float) =
        c.drawLine(a.u,a.v-h,b.u,b.v-h,pen(color,width))
    private fun tree(u:Float,v:Float) {
        spot(u+1,v,2.4f,0x487656)
        c.drawRect(u-.48f,v-4,u+.48f,v,pen(0x503a29))
        for((dx,dy) in listOf(-1.2f to 0f,1.3f to 0f,0f to -1.6f)) {
            spot(u+dx,v-4+dy,2.4f,0x144c47)
            spot(u+dx,v-4.75f+dy,2.2f,0x218259)
            spot(u+dx-.35f,v-5.35f+dy,1.75f,0x55ae56)
            spot(u+dx-.6f,v-5.95f+dy,.92f,0x9bce52)
        }
    }
    private fun building(f:Feature) {
        val roof=f.height
        val path=outline(f,roof)
        val cool=f.title.contains("Library") || f.title.startsWith("S-") || f.title=="Auditorium"
        val edges=f.vertices.zipWithNext().sortedBy { it.first.v+it.second.v }
        for((a,b) in edges) {
            val wall=Path().apply {
                moveTo(a.u,a.v);lineTo(b.u,b.v);lineTo(b.u,b.v-roof);lineTo(a.u,a.v-roof);close()
            }
            val lit=(a.u-b.u)*(a.v-b.v)>0
            c.drawPath(wall,pen(if(lit) 0xffdb9a else 0xc58b72))
            c.drawPath(wall,pen(0x573b28,.5f))
            val n=((b-a).length()/3).toInt()
            for(k in 0 until (roof/2.5f).toInt()) {
                val base=k*2.5f
                line(a,b,base+.22f,0x855034,.42f)
                for(i in 0 until n) {
                    val l=a+(b-a)*((i+.16f)/n)
                    val r=a+(b-a)*((i+.79f)/n)
                    line(l,r,base+1.42f,0x153742,1.48f)
                    line(l,r,base+1.05f,if(lit) 0x54b3bc else 0x407587,.54f)
                }
            }
        }
        c.drawPath(path,pen(if(cool) 0x3d7892 else 0xcc6548))
        c.save()
        c.clipPath(path)
        var x=f.vertices.minOf { it.u }-135
        while(x<f.vertices.maxOf { it.u }) {
            c.drawLine(x,f.center.v-roof-66,x+222,f.center.v-roof+62,
                pen(if(cool) 0x5799a8 else 0xe98453,.68f))
            x+=3f
        }
        c.restore()
        c.drawPath(path,pen(0x4b392b,1.95f))
        c.drawPath(path,pen(0xffe3ad,1.05f))
        for((a,b) in edges) if ((b-a).length()>12f) {
            val pt=a+(b-a)*.45f
            c.drawRect(pt.u-2,pt.v-roof-1.5f,pt.u+2,pt.v-roof+1,pen(0x594631))
            c.drawRect(pt.u-2,pt.v-roof-2.5f,pt.u+2,pt.v-roof-.45f,pen(0xe4c099))
        }
    }

    private fun park() {
        // These features belong to the game layer only. The original map stays unchanged.
        fun patch(a:Point,w:Float,d:Float,color:Int,stroke:Float=0f) {
            val path=Path()
            listOf(Point(-w,-d),Point(w,-d),Point(w,d),Point(-w,d)).forEachIndexed { i,v ->
                val b=a+v
                if(i==0) path.moveTo(b.u,b.v) else path.lineTo(b.u,b.v)
            }
            path.close();c.drawPath(path,pen(color,stroke))
        }
        fun pool(rx:Float,ry:Float,col:Int) {
            val path=Path()
            for(i in 0..64) {
                val t=PI*i/32
                val a=lake+Point(rx*cos(t).toFloat(),ry*sin(t).toFloat())
                if(i==0) path.moveTo(a.u,a.v) else path.lineTo(a.u,a.v)
            }
            c.drawPath(path,pen(col))
        }
        line(Point(126f,452f),Point(270f,452f),0f,0xffdd94,6f)
        line(Point(147f,452f),Point(147f,391f),0f,0xf3d088,4f)
        pool(33f,23f,0x509656);pool(31f,21f,0xffe0a0)
        pool(29f,19f,0x70edd5);pool(27f,17f,0x25b5bc);pool(22f,13f,0x168aa3)
        repeat(66) {
            val a=lake+Point(random.nextInt(-26,27).toFloat(),random.nextInt(-18,19).toFloat())
            if(inWater(a)) {
                if(it%3==0) {
                    spot(a.u,a.v,1.4f,0x408e45);spot(a.u,a.v-.3f,1f,0x86d452)
                    spot(a.u,a.v-.85f,.6f,0xffedbc)
                } else c.drawRect(a.u,a.v,a.u+2,a.v+.35f,pen(0x9aeedc))
            }
        }
        patch(lake,32f,3.9f,0x633e28)
        for(i in -15..15) patch(lake+Point(i*2f,0f),.88f,3.45f,if(i%2==0) 0xe6a554 else 0xf5c073)
        for(side in listOf(-4f,4f)) {
            for(i in -5..5) {
                val b=lake+Point(i*6f,side)
                c.drawRect(b.u-.6f,b.v-3.6f,b.u+.6f,b.v,pen(0x703c29))
                spot(b.u,b.v-3.6f,.9f,0xffcd6c)
            }
            line(lake+Point(-30f,side),lake+Point(30f,side),2.5f,0x994229,1f)
        }
        val court=gardens[1].second
        patch(court,21f,16f,0x397961);patch(court,19f,14f,0xf7da8e)
        patch(court,17f,12f,0xb86939);patch(court,15f,10f,0xe4b771)
        patch(court,9f,9f,0xffedb7,1f)
        spot(court.u,court.v,8f,0x723c29);spot(court.u,court.v-.8f,7f,0xffd676)
        spot(court.u,court.v-1,5.5f,0xce7139)
        for(i in -2..2) for(side in listOf(-13f,13f)) {
            val a=court+Point(i*9f,side)
            c.drawRect(a.u-.55f,a.v-6,a.u+.55f,a.v,pen(0x4c382a))
            c.drawRect(a.u-1.4f,a.v-8,a.u+1.4f,a.v-5,pen(0xf36122))
            spot(a.u,a.v-8f,1.9f,0x483f2a)
            spot(a.u,a.v-6.3f,.95f,0xffed76)
        }
        val orchard=gardens[2].second
        for(side in listOf(-13f,13f)) {
            patch(orchard+Point(side,0f),7f,17f,0x497e43)
            for(i in -2..2) {
                val a=orchard+Point(side,i*7f)
                patch(a,6f,2.6f,if(i%2==0) 0xf6aa41 else 0xf07038)
                repeat(12) {
                    val b=a+Point(random.nextFloat()*10-5,random.nextFloat()*4-2)
                    spot(b.u,b.v,.6f,0xffedab)
                }
            }
        }
        map.grove.sortedBy { it.v }.forEachIndexed { i,a ->
            tree(a.u,a.v)
            if(i%4==0) for(k in -1..1) spot(a.u+k*1.6f,a.v-4-k%2,.82f,0xff9937)
        }
    }
    fun render():androidx.compose.ui.graphics.ImageBitmap {
        bitmap.eraseColor(0xff234d50.toInt())
        c.scale(SCALE,SCALE)
        c.translate(-WEST,-NORTH)
        for(i in -150..250) c.drawLine(i*5f,-40f,i*5f-1000f,540f,pen(0x2e5959,.45f))
        val boundary=outline(map.grounds)
        c.drawPath(boundary,pen(0x132e41,6f))
        c.drawPath(boundary,pen(0xefcb84,2f))
        c.save()
        c.clipPath(boundary)
        c.drawColor(0xff83c672.toInt())
        repeat(29000) {
            val x=random.nextFloat()*665-460
            val y=random.nextFloat()*505
            if(it%7==0) spot(x,y,random.nextFloat()*7,if(it%2==0) 0x8acc6c else 0x77be73)
            else c.drawRect(x,y,x+1.05f,y+.55f,pen(if(it%17==0) 0xffdb85 else 0x61af67))
        }
        for(f in map.features) when(f.type) {
            "garden" -> {
                c.drawPath(outline(f),pen(0x5caa64))
                c.drawPath(outline(f),pen(0xdce17f,1f))
            }
            "pitch" -> {
                val path=outline(f)
                c.drawPath(path,pen(if(f.name=="Futsal") 0x25947a else 0xc66a47))
                c.drawPath(path,pen(0xfff2c9,.55f))
                val z=f.center
                c.drawOval(z.u-4,z.v-2.3f,z.u+4,z.v+2.3f,pen(0xfff2c9,.45f))
                val a=f.vertices.first();val b=f.vertices[1]
                val mid=(a+b)*.5f
                line(mid,z*2f-mid,0f,0xfff2c9,.45f)
            }
        }
        val roads=map.features.filter { it.type=="path" || it.type=="service" }
        for(pass in 0..2) for(f in roads) {
            val major=f.type=="service"
            val roadWidth=if(major) 5.1f else 2.6f
            val color=when(pass){0->0x477357;1->0xfce0a0;else->if(major) 0xc79e7b else 0xedc27e}
            c.drawPath(outline(f),pen(color,roadWidth-pass*.78f))
        }
        park()
        for(f in map.buildings) {
            val shade=outline(f)
            shade.offset(f.height*.56f,2.3f)
            c.drawPath(shade,pen(0x507965))
        }
        map.trees.sortedBy { it.v }.forEach { tree(it.u,it.v) }
        c.restore()
        map.buildings.forEach(::building)
        map.doors.values.forEach { a ->
            spot(a.u,a.v,3.5f,0x27413b)
            c.drawRect(a.u-2.5f,a.v-5,a.u+2.5f,a.v,pen(0x153237))
            c.drawRect(a.u-1.6f,a.v-4.5f,a.u+1.6f,a.v,pen(0xffdc89))
            c.drawRect(a.u-3,a.v-6,a.u+3,a.v-4.5f,pen(0x229079))
        }
        return bitmap.asImageBitmap()
    }
}
