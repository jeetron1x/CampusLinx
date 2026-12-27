package com.campuslinx.unofficial.archive

import com.campuslinx.unofficial.archive.Mission.*
import kotlin.math.*

private const val ink=0x19191c
private const val steel=0x595858
private const val ivory=0xffebc7
private const val brass=0xe68b32
private const val red=0xb52f21
private const val wood=0x794528

private data class Block(val x:Float,val z:Float,val w:Float,val h:Float,val d:Float,val c:Int)

// After Hours material ids, encoded in the vertex "glow" channel as glow + 10*mat and decoded by ROOM_SHADER.
internal const val MAT_PAINT=1   // clearcoat car paint with metallic flake
internal const val MAT_GLASS=2   // dark tinted glass, mirror-like Fresnel
internal const val MAT_CHROME=3  // polished metal
internal const val MAT_RUBBER=4  // matte rubber / plastic trim
internal const val MAT_ROAD=5    // wet asphalt with puddles and reflections
internal const val MAT_GLOSS=6   // glossy painted panels, kerbs, neon trims
internal const val MAT_LEAF=8    // translucent foliage
internal const val MAT_SKY=9     // sky dome box

internal fun Mesh.ring(p:Pos,y:Float,r:Float,color:Int,glow:Float=0f,n:Int=32) {
    repeat(n) {
        val a=it*6.283185f/n
        box(p.x+sin(a)*r,y,p.z+cos(a)*r,6.4f*r/n,.035f,.063f,color,glow,a)
    }
}
// After Hours "night circuit": road, barriers, gantry, trees and skyline built from Track samples.
// rbox encodes a material id for the After Hours shader as glow + 10*mat.
internal fun Mesh.rbox(x:Float,y:Float,z:Float,w:Float,h:Float,d:Float,color:Int,glow:Float=0f,
                      yaw:Float=0f,bend:Float=0f,mat:Int=0) {
    box(x,y,z,w,h,d,color,glow+10f*mat,yaw,bend)
}

private fun Mesh.road() {
    val len=Track.length
    val slabs=max(1,(len/1.6f).roundToInt())
    val seg=len/slabs
    val half=TRACK_HALF
    // Ground, wet tarmac, painted dashes, barriers and rails.
    rbox(3f,-.46f,-2f,190f,.22f,160f,0x13141a)
    for(i in 0 until slabs) {
        val s=i*seg
        val p=Track.centre(s)
        val yaw=Track.yaw(s)
        rbox(p.x,-.15f,p.z,half*2f,.28f,seg+.08f,if(i%2==0) 0x262a31 else 0x24282f,mat=MAT_ROAD,yaw=yaw)
        if(i%2==0) rbox(p.x,.012f,p.z,.15f,.014f,seg*.42f,ivory,.12f,yaw=yaw,mat=MAT_GLOSS)
        for(side in listOf(-1f,1f)) {
            val q=Track.point(s,side*(half+.26f))
            rbox(q.x,.3f,q.z,.24f,.66f,seg+.06f,if((i/2)%2==0) red else ivory,.1f,yaw=yaw,mat=MAT_GLOSS)
            rbox(q.x,.665f,q.z,.17f,.05f,seg+.06f,brass,1.0f,yaw=yaw,mat=MAT_GLOSS)
        }
        if(i%11==5) for(side in listOf(-1f,1f)) {
            val q=Track.point(s,side*(half+1.3f))
            val head=Track.point(s,side*(half-.5f))
            rbox(q.x,.36f,q.z,.46f,.72f,.46f,ink,yaw=yaw)
            rbox(q.x,3.0f,q.z,.16f,5.4f,.16f,steel,yaw=yaw,mat=MAT_CHROME)
            rbox(head.x,5.9f,head.z,.2f,.16f,2.1f,steel,yaw=yaw+1.5708f,mat=MAT_CHROME)
            rbox(head.x,5.76f,head.z,.5f,.15f,.86f,ivory,3.0f,yaw=yaw)
            rbox(head.x,5.67f,head.z,.64f,.05f,.98f,ink,yaw=yaw)
        }
    }
    // Start/finish line checker and gantry.
    val gy=Track.yaw(0f)
    for(row in 0..1) for(k in -6..5) {
        val q=Track.point(if(row==0) -.27f else .27f,(k+.5f)*.7f)
        rbox(q.x,.017f,q.z,.7f,.02f,.52f,if((k+row)%2==0) ivory else ink,.22f,yaw=gy,mat=MAT_GLOSS)
    }
    val gp=Track.centre(0f)
    for(side in listOf(-1f,1f)) {
        val q=Track.point(0f,side*(half+.68f))
        rbox(q.x,2.85f,q.z,.36f,5.7f,.36f,ink,yaw=gy)
        rbox(q.x,1.5f,q.z,.46f,.36f,.46f,brass,.9f,yaw=gy,mat=MAT_GLOSS)
        rbox(q.x,4.95f,q.z,.46f,.26f,.46f,brass,.9f,yaw=gy,mat=MAT_GLOSS)
    }
    rbox(gp.x,5.5f,gp.z,half*2f+2.1f,.7f,.5f,ink,yaw=gy)
    rbox(gp.x,5.92f,gp.z,half*2f+2.3f,.09f,.62f,brass,1.2f,yaw=gy,mat=MAT_GLOSS)
    for(k in -14..13) {
        val q=Track.point(-.2f,k*.62f)
        rbox(q.x,5.52f,q.z,.09f,.3f,.54f,if(k%2==0) ivory else ink,.9f,yaw=gy,mat=MAT_GLOSS)
    }
    // Start lights: three pairs over the grid side of the beam.
    for(k in -1..1) {
        val q=Track.point(-.48f,k*1.35f)
        rbox(q.x,5.06f,q.z,.86f,.5f,.12f,ink,yaw=gy)
        for(j in 0..1) rbox(q.x+cos(gy)*(j*.42f-.21f),5.06f,q.z-sin(gy)*(j*.42f-.21f),.24f,.24f,.06f,
            if(k<0) red else if(k==0) brass else 0x2f9a55,2.2f,yaw=gy)
    }
    // Striped barricades on the road.
    for((at,l) in raceObstacles) {
        val q=Track.point(at,l);val a=Track.yaw(at)
        rbox(q.x,.47f,q.z,1.62f,.94f,.8f,ink,yaw=a)
        for(j in -2..2) rbox(q.x+cos(a)*j*.29f,.48f,q.z-sin(a)*j*.29f,.155f,.84f,.86f,brass,1f,yaw=a,mat=MAT_GLOSS)
        for(side in listOf(-1f,1f)) rbox(q.x+cos(a)*side*.73f,.99f,q.z-sin(a)*side*.73f,.2f,.14f,.2f,ivory,2f,yaw=a)
    }
    // Grandstand with lit roof signage along the outside of the start straight.
    for((s0,sections) in listOf(-10f to 4,16f to 4)) {
        for(row in 0..4) {
            for(k in 0 until sections) {
                val s=s0+k*(21f/sections)+10.5f/sections
                val q=Track.point(s,half+5.4f+row*1.05f)
                val y=.55f+row*.62f
                rbox(q.x,y,q.z,21f/sections-.12f,.62f,1.12f,if(row%2==0) 0x33343c else 0x2b2c33,yaw=Track.yaw(s))
                rbox(q.x,y+.38f,q.z,21f/sections-.5f,.34f,.62f,if((k+row)%3==0) brass else red,.32f,yaw=Track.yaw(s),mat=MAT_RUBBER)
            }
        }
        for(k in 0..2) {
            val s=s0+k*(21f/3)+3.5f
            val top=Track.point(s,half+5.4f+4.6f)
            rbox(top.x,6.1f,top.z,.3f,5.2f,.3f,ink,yaw=Track.yaw(s))
            val roof=Track.point(s,half+5.4f+2.2f)
            rbox(roof.x,8.5f,roof.z,7.3f,.22f,5.6f,0x26272d,yaw=Track.yaw(s),mat=MAT_CHROME)
            rbox(top.x,8.3f,top.z,.34f,.22f,7.1f,ivory,.9f,yaw=Track.yaw(s),mat=MAT_GLOSS)
        }
        val back=Track.point(s0+10.5f,half+10.3f)
        rbox(back.x,1.6f,back.z,21.4f,3.2f,.34f,0x1e1f26,yaw=Track.yaw(s0+10.5f))
        for(k in 0..2) {
            val s=s0+k*7f+3.5f
            val ad=Track.point(s,half+4.9f)
            rbox(ad.x,7.85f,ad.z,.14f,.95f,6.2f,if(k%2==0) red else brass,.95f,yaw=Track.yaw(s))
            rbox(ad.x,7.85f,ad.z,.18f,.2f,6.4f,ivory,1.7f,yaw=Track.yaw(s))
        }
    }
    // Pit wall and glass-fronted garages on the infield side of the start straight.
    for(k in 0..9) {
        val s=-20f+k*3.2f
        val q=Track.point(s,-(half+1.5f))
        rbox(q.x,.5f,q.z,.4f,1f,3.1f,ivory,.08f,yaw=Track.yaw(s),mat=MAT_GLOSS)
        rbox(q.x,1.03f,q.z,.46f,.07f,3.14f,brass,.9f,yaw=Track.yaw(s),mat=MAT_GLOSS)
    }
    for(k in 0..5) {
        val s=-17f+k*6.4f
        val yaw=Track.yaw(s)
        val q=Track.point(s,-(half+5.7f))
        val door=Track.point(s,-(half+3.78f))
        rbox(q.x,1.75f,q.z,3.8f,3.5f,6f,0x24252c,yaw=yaw)
        rbox(q.x,3.56f,q.z,3.9f,.1f,6.06f,brass,.6f,yaw=yaw,mat=MAT_CHROME)
        rbox(door.x,1.25f,door.z,.1f,2.1f,3.3f,0x2e323c,.12f,yaw=yaw,mat=MAT_GLASS)
        rbox(door.x,2.55f,door.z,.12f,.24f,5.4f,if(k%2==0) red else brass,.95f,yaw=yaw)
    }
    // Dense infield: low park blocks, billboards, light masts and trees well inside the loop.
    for(b in listOf(
        Block(4f,3f,7f,1.6f,5f,0x1c2430),Block(-8f,6f,6f,1.1f,4f,0x1f2a25),
        Block(16f,2f,5f,2.1f,6f,0x232030),Block(-20f,2f,6f,1.4f,5f,0x1c232c),
        Block(-6f,-13f,6f,1.2f,4.5f,0x20242c),Block(15f,-14f,7f,1.8f,4f,0x1e2630),
        Block(30f,-12f,5f,1.5f,4f,0x22212a),Block(-22f,-13f,5f,1.9f,4.2f,0x1b222b)
    )) with(b) {
        rbox(x,h/2-.1f,z,w,h,d,c,mat=MAT_GLOSS)
        rbox(x,h-.05f,z,w+.16f,.16f,d+.16f,brass,.8f,mat=MAT_CHROME)
        for(k in 0..2) rbox(x-w*.3f+k*w*.3f,h-.55f,z+d*.5f+.004f,.9f,.5f,.02f,ivory,.35f)
    }
    for((x,z) in listOf(4f to -2f,-12f to -6f,24f to -2f,0f to 10f)) {
        rbox(x,4.6f,z,.24f,9.2f,.24f,steel,mat=MAT_CHROME)
        rbox(x,9.3f,z,1.9f,.2f,.5f,ink)
        rbox(x,9.03f,z,1.46f,.05f,.42f,0xfff3da,4.4f)
        for(k in -1..1) rbox(x+k*.6f,9.16f,z,.5f,.16f,.46f,ivory,2.6f)
        for(k in 0..2) rbox(x,2.2f+k*2.2f,z,.34f,.2f,.34f,brass,.8f,mat=MAT_CHROME)
    }
    // Park trees: lit from behind by the lamps, leaves use the translucent leaf material.
    val trunk=0x4a3325
    val greens=intArrayOf(0x2f6b3a,0x3c7a42,0x27522f,0x477f3a)
    for((ti,at) in listOf(
        0f to 2.2f,8f to 1f,-3f to 8.4f,-11f to 8.6f,13f to 4.6f,19f to 4.2f,-17f to 4.6f,-24f to 4.4f,
        -2f to -14.8f,2f to -10.5f,11f to -15.5f,19f to -15.5f,27f to -9.5f,33f to -12.5f,
        -10f to -10.5f,-18f to -14.5f,-26f to -10.5f,34f to -5.5f,28f to 4.5f,-28f to -4.5f
    ).withIndex()) {
        val (x,z)=at
        val h=2.6f+(ti*7%5)*.18f
        rbox(x,h*.45f,z,.24f,h*.9f,.24f,trunk)
        rbox(x,h+.35f,z,2.5f,1.05f,2.5f,greens[ti%4],mat=MAT_LEAF,yaw=ti*.4f)
        rbox(x+.25f,h+.95f,z-.2f,1.75f,.8f,1.6f,greens[(ti+1)%4],mat=MAT_LEAF,yaw=-ti*.3f)
        rbox(x-.15f,h+1.4f,z+.15f,1.05f,.6f,1.0f,greens[(ti+2)%4],mat=MAT_LEAF,yaw=ti*.6f)
    }
    // City skyline around the circuit: dark towers with glazed, gently lit floors.
    for(k in 0..35) {
        val a=k*6.283185f/36f+.09f
        val rx=68f+(k*7%13);val rz=57f+(k*5%11)
        val x=2.5f+cos(a)*rx;val z=-2f+sin(a)*rz
        val w=7f+(k*3%5);val h=9f+(k*11%23)
        val yaw=-a+1.5708f
        rbox(x,h/2,z,w,h,w,if(k%3==0) 0x22242c else 0x1b1d25,yaw=yaw,mat=MAT_GLOSS)
        for((j,band) in listOf(3f to .32f,h*.52f to .24f,h-2.4f to .4f).withIndex()) {
            rbox(x,band.first,z,w+.06f,.5f,w+.06f,if((k+j)%3==0) brass else ivory,band.second,yaw=yaw,mat=MAT_GLASS)
        }
        if(k%2==0) rbox(x,h+1.4f,z,.9f,.9f,.9f,ivory,1.9f,yaw=yaw)
        if(k%3==0) rbox(x+w*.3f,h+2.1f,z,.14f,4.2f,.14f,steel,yaw=yaw,mat=MAT_CHROME)
    }
}

internal fun Mesh.district(floor:Floor) {
    val m=floor.level!!
    if(m==RACE) { road();return }
    val industrial=m==SYSTEM || m==RESCUE
    val exterior=m==ORBIT || m==FORT || m==RESCUE
    val color=when(m) {
        SYSTEM -> 0x515552
        RESCUE -> 0x756655
        NIGHT -> 0x565046
        ANOMALY -> 0xb1997c
        STAGE -> 0x411114
        FORT -> 0x65463c
        FLOOR7 -> 0x423f3c
        else -> 0x292830
    }
    if(m!=ORBIT) for(z in 0..17) {
        if(m==RESCUE && z in 7..10) continue
        for(i in -3..3) {
            val floorColor=when(m) {
                STAGE,ANOMALY -> wood
                NIGHT -> if(i==0) 0x71261d else 0x52402b
                FORT -> 0x554d44
                else -> 0x484549
            }
            box(i*1.9f,-.089f,z+.5f,1.882f,.17f,.986f,floorColor+((i+z).mod(3))*0x040403)
        }
    }
    if(exterior && m!=ORBIT) {
        // The follow camera can hang back past the spawn edge.
        box(0f,-.1f,-2f,13f,.17f,4.2f,0x393535)
        box(0f,.014f,.06f,13f,.02f,.1f,brass,.48f)
    }
    if(!exterior) box(0f,4.87f,9f,14f,.18f,18f,ink)
    for(b in floor.solids(true)) {
        val x=b.x;val z=b.z
        if(b.kind=="chasm") continue
        if(b.kind=="wall") {
            if(m==ORBIT || (exterior && z<0)) continue
            val h=if(exterior) 1.14f else 4.8f
            box(x,h/2,z,b.width,h,b.depth,color)
            for(y in listOf(.18f,h-.22f)) box(x,y,z,b.width+.075f,.14f,b.depth+.075f,ink)
        } else if(b.kind=="bench") {
            val height=when(m) { RESCUE -> .18f; STAGE -> .12f; else -> 1f }
            box(x,height/2,z,1.58f,height,.92f,if(industrial) steel else wood)
            box(x,height,z,1.7f,.105f,1f,if(industrial) brass else 0xb9804d)
        } else {
            box(x,b.height*.5f,z,b.width,b.height,b.depth,if(b.kind=="curtain") red else color)
            for(y in listOf(.25f,b.height-.24f)) box(x,y,z,b.width+.045f,.12f,b.depth+.045f,if(industrial) brass else ink)
        }
    }
    for(side in listOf(-1f,1f)) for(k in 0..5) {
        val x=side*6.34f;val z=1.5f+3*k
        if(exterior && m!=FORT) {
            val h=3f+(k*13%7)
            box(side*10f,h*.5f-1f,z,3.4f,h,2.96f,color)
            for(j in 0..3) box(side*8.2f,j*1.42f,z,.06f,.48f,1.63f,ivory,.25f)
        }
        when(m) {
            SYSTEM -> {
                box(x,2.33f,z,.31f,4.66f,.68f,ink)
                for(y in listOf(.33f,1.22f,3.66f)) box(x,y,z,.39f,.085f,3.03f,brass,.92f)
                box(x*.54f,4.58f,z,3f,.064f,.3f,ivory,.78f)
            }
            RESCUE -> {
                box(x,1.93f,z,.25f,4f,.26f,steel)
                for(y in 0..4) box(x,1.16f+y*.47f,z,.32f,.17f,.31f,brass)
            }
            ANOMALY,NIGHT -> {
                box(x,1.4f,z,.19f,2.78f,1.78f,ink)
                box(x*.983f,1.35f,z,.12f,2.58f,1.56f,wood)
                box(x*.964f,1.16f,z+.57f,.13f,.12f,.12f,brass)
                box(x*.97f,3.12f,z,.32f,.29f,.82f,ivory,.62f)
                if(m==ANOMALY) box(x*.6f,4.7f,z,3.2f,.11f,.52f,ivory,.81f)
            }
            FLOOR7 -> {
                for(j in 0..5) box(x, .42f+j*.77f,z,.21f,.72f,2.97f,if((j+k)%2==0) steel else color)
                box(x*.96f,1.55f,z,.22f,1.1f,.19f,wood)
                box(x*.96f,2.28f,z,.29f,.53f,.32f,brass,1.6f)
            }
            STAGE -> {
                for(j in 0..8) box(x+side*.085f*sin(j*3f),2.38f,z-1.34f+j*.34f,.35f,4.66f,.31f,
                    if(j%2==0) 0x751326 else 0x46111b)
                box(side*3.1f,4.55f,z,6.4f,.12f,.1f,steel)
            }
            FORT -> {
                // Broken stonework, buttresses and braziers frame the three gatehouses.
                val h=if(k%2==1) 4.1f else 3.25f
                for(j in 0..6) for(a in -1..1) {
                    val shade=0x453b35+0x060605*((a+j*5+k).mod(4))
                    box(side*6.74f,h*(j+.5f)/7,z+a-.24f+.48f*(j%2),.55f,h/7-.021f,.977f,shade)
                }
                for(a in -1..1) box(side*6.74f,h+.21f,z+a,.65f,.45f,.54f,0x77655c)
                box(x,2f,z-1.27f,.41f,4f,.51f,0x60534d)
                box(x,4.08f,z-1.27f,.59f,.23f,.65f,0x847060)
                box(x*.94f,1.91f,z-1.27f,.24f,.65f,.21f,wood,bend=.24f)
                box(x*.94f,2.27f,z-1.27f,.39f,.18f,.39f,ink)
            }
            ORBIT -> {
                box(x,-.15f,z,.13f,.22f,2.96f,brass,.71f)
                box(x,-2.1f,z,.2f,5.4f,.2f,steel)
                for(j in 0..12) box(side*(1+j*.86f),((j*3+k*7)%17)-6f,20f+k*.6f,.06f,.06f,.06f,ivory,1.8f)
            }
            else -> Unit
        }
    }
    when(m) {
        RESCUE -> {
            for(s in listOf(-1f,1f)) {
                box(s*.76f,.011f,4.4f,.086f,.05f,5.1f,brass)
                box(s*2f,2.64f,6.6f,.25f,5.28f,.25f,brass)
                box(0f,-.13f,9f+s*1.8f,13f,.25f,.42f,steel)
            }
            box(0f,5.25f,6.6f,4.7f,.31f,.36f,brass)
            box(0f,-4f,9f,14f,.2f,4f,ink)
            for(i in 0..15) box(-6f+i*.81f,-.19f,7.12f,.29f,.48f,.22f,steel,bend=.54f)
            ring(Pos(-3.8f,2.8f),.18f,.85f,ivory,.9f)
        }
        NIGHT -> for(i in 4..6) {
            val p=floor.stations[i]
            box(p.x,1.49f,p.z,1.58f,2.94f,.9f,wood)
            for(j in -1..1) box(p.x+.48f*j,1.48f,p.z-.46f,.041f,2.86f,.023f,ink)
            for(j in 0..4) box(p.x,2f+j*.12f,p.z-.475f,.92f,.045f,.02f,ink)
        }
        FORT -> {
            for(k in 0..31) box(0f,1f+k*.54f,25f,52f,.56f,.19f,
                0xfa8547-k*0x070302,.64f)
            for(k in -13..13) {
                val h=3.6f+2f*sin(k*1.45f)+1.22f*cos(k*2.2f)
                box(k*1.24f,h*.5f,20f,1.63f,h,1f,0x58362d)
            }
            for(x in -1..1) {
            box(x*4f,.005f,12f,2.25f,.02f,11f,0x775a38)
            box(x*4f,1.66f,17.82f,2.53f,3.31f,.28f,ink)
            }
        }
        FLOOR7 -> for(i in 0..19) {
            val a=i*PI.toFloat()/19
            box(1.89f*cos(a),1.16f+2.48f*sin(a),16.9f,.56f,.49f,.75f,steel)
        }
        else -> Unit
    }
}

internal fun Mesh.liveDistrict(s:Scene,me:Explorer,visible:Boolean,motion:Boolean,imported:Boolean=false) {
    val w=s.work!!
    val t=if(motion) w.timer else 0f
    val sites=w.floor.stations
    if(w.mission==RACE) {
        // Sky dome is drawn separately (WorkshopRenderer.Mesh.sky) with depth writes off.
        // Own car: chosen style in chase view, cockpit interior in cockpit view. Others: style by player id.
        for(p in s.players) {
            val st=styleFor(p.id,me.id)
            if(p.id==me.id && !visible) kartInterior(p,st) else if(!imported) kart(p,st)
        }
        return
    }
    for(p in s.players) if(p.id!=me.id || visible) actor(p,t)
    if(w.mission!=ORBIT && w.world.siege==null) {
        val goal=w.goal(me)
        val d=goal-me.pos
        val n=d.length()
        if(n>1.55f && w.floor.visible(me.pos,goal,true,r=.18f)) {
            val dir=d*(1f/n)
            val yaw=atan2(dir.x,dir.z)
            for(i in 0..2) {
                val progress=(t*.8f+i/3f)%1f
                val at=me.pos+dir*(.8f+progress*min(n-.85f,3f))
                for(side in -1..1 step 2)
                    box(at.x+side*dir.z*.075f,.058f,at.z-side*dir.x*.075f,.055f,.022f,.211f,ivory,
                        .32f+.46f*sin(progress*3.14f),yaw-side*.83f)
            }
        }
    }
    when(w.mission) {
        SYSTEM -> {
            for((i,p) in sites.withIndex()) {
                val open=w.openVent(i)
                box(p.x,2.12f,p.z,1.32f,2.23f,.8f,ink)
                for(k in 0..5) box(p.x,1.3f+k*.32f,p.z-.41f,1.18f,.19f,.09f,
                    if(w.marked(i)) ivory else if(open) brass else steel,if(open) .7f else .05f,bend=if(open) .92f else 0f)
                box(p.x,3.73f,p.z,.59f,1.29f,.52f,steel)
            }
            val x=w.discharge()
            for(k in 0..8) box(x+sin(t*9+k)*.11f,.24f+k*.52f,7.7f,.115f,.56f,2.85f,red,1.6f)
            box(x,.03f,7.7f,.8f,.05f,2.9f,brass,.8f)
        }
        RESCUE -> {
            if(w.heavy) {
                val z=w.world.counter
                box(0f,.62f,z,1.61f,1.17f,.98f,brass)
                for(i in -3..3) box(i*.21f,.6f,z-.51f,.084f,1.02f,.035f,ink)
                for(side in listOf(-1f,1f)) box(side*.73f,.15f,z,.2f,.31f,1.06f,ink)
            }
            val drop=if(w.heavy) ((6.4f-w.world.counter)/3f).coerceIn(0f,1f) else 0f
            repeat(12) { j ->
                val angle=drop*1.35f
                val d=(j+.5f)*.33f
                box(0f,d*sin(angle)-.05f,7f+d*cos(angle),2.16f,.1f,.315f,if(j%2==0) steel else brass,bend=-angle)
            }
            for(i in 0..1) if(!w.marked(i) && i+1 !in w.hands) actor(Explorer(i+2,sites[i].pos,3.14f,recovery=1f),t)
            for(p in s.players) if(w.hands[p.id]!=0) {
                box(p.pos.x,1.41f,p.pos.z,1.46f,.38f,.39f,0x5c693e,yaw=p.yaw)
                box(p.pos.x+.71f*cos(p.yaw),1.51f,p.pos.z-.71f*sin(p.yaw),.36f,.4f,.41f,ivory)
            }
        }
        ORBIT -> {
            if(me.altitude>0f) {
                val fall=(me.vertical+sqrt(me.vertical*me.vertical+20f*me.altitude))*.1f
                val dir=forward(me.yaw)
                val at=me.pos+(dir*me.travel+Pos(dir.z,-dir.x)*me.lane).limit()*(me.pace*fall)
                val landing=platformAt(at,w.timer+fall)
                ring(at,.093f,.32f,if(landing<0) red else ivory,1.25f,16)
            }
            for(i in 0..4) {
                val p=platform(i,w.timer)
                val width=halfWidth(i)*2
                box(p.x,-.25f,p.z,width,.5f,2.6f,steel)
                box(p.x,-.55f,p.z,width-.16f,.13f,2.36f,brass,1f)
                for(side in listOf(-1f,1f)) box(p.x,.01f,p.z+side*1.23f,width,.021f,.08f,ivory,.4f)
                if(i>me.checkpoint) {
                    ring(p,.046f,.66f,brass,.83f,18)
                    box(p.x,.88f+.12f*sin(t*3),p.z,.29f,.39f,.29f,ivory,.68f,t,bend=t)
                }
            }
        }
        ANOMALY -> for((i,p) in sites.withIndex()) {
            box(p.x,1.87f,p.z,1.63f,1.8f,.41f,ink)
            val count=w.bars(i)
            repeat(count) { j ->
                box(p.x+(j-(count-1)*.5f)*.257f,1.89f,p.z-.23f,.114f,.84f,.08f,ivory,.8f)
            }
            box(p.x,1.15f,p.z-.24f,1.31f,.065f,.07f,if(w.marked(i)) ivory else brass,.7f)
        }
        STAGE -> stageLights(w,t)
        NIGHT -> {
            for(i in 0..2) {
                val p=sites[i]
                box(p.x,1.73f,p.z,1.11f,1.32f,.42f,ink)
                for(j in 0..11) {
                    val a=j*.5236f
                    box(p.x+sin(a)*.43f,1.73f+cos(a)*.43f,p.z-.24f,.054f,.052f,.045f,ivory,.82f)
                }
                box(p.x+.13f,1.73f,p.z-.25f,.26f,.045f,.036f,ivory,.91f)
                for(j in 0..7) {
                    val a=if(w.marked(i)) t else .733f
                    box(p.x+sin(a)*j*.047f,1.73f+cos(a)*j*.047f,p.z-.27f,.051f,.052f,.034f,brass,1f)
                }
            }
            val p=w.phantom
            for(i in 0..12) {
                val a=i*2.4f+t*1.2f
                val y=(i*.41f+t*1.3f)%2.35f
                box(p.x+sin(a)*.54f,y,p.z+cos(a)*.46f,.11f,.08f+y*.19f,.09f,0x100f11,yaw=a,bend=sin(a)*.34f)
            }
            for(i in 0..6) box(p.x+.08f*sin(t*5+i),.32f+i*.37f,p.z,.91f-i*.066f,.62f,.49f,0x0b0909)
            for(side in listOf(-1f,1f)) {
                box(p.x+side*.38f,1.32f,p.z,.15f,1.54f,.18f,ink,bend=.23f)
                box(p.x+side*.112f,2.5f,p.z,.062f,.066f,.58f,ivory,1.7f)
            }
            actor(Explorer(3,Pos(0f,17.5f),3.14f),t)
        }
        FORT -> defense(w,t)
        FLOOR7 -> {
            for(i in 0..1) if(!w.marked(i)) box(sites[i].x,1.61f,sites[i].z,.45f,.59f,.41f,brass,.83f,t,t*.6f)
            if(w.sequence<4) {
                val down=if(w.progress==3 && w.phase>=1.78f)
                    .8f*min((w.phase-1.78f)*5f,(4.5f-w.phase)*3.5f).coerceIn(0f,1f) else 0f
                if(w.progress==3 && w.phase in 1.78f..2.45f && motion) {
                    val q=(w.phase-1.78f)/.67f
                    for(k in 0..21) {
                        val a=k*2.4f
                        val r=1f+q*(2.5f+k%4*.25f)
                        box(sin(a)*r,.1f+q*(1f-q)*(2f+k%5),10.5f+cos(a)*r,.15f,.15f,.15f,
                            if(k%3==0) brass else steel,.35f,a,t*6)
                    }
                }
                val h=2.36f-down
                box(0f,h,10.5f,1.63f,1.6f,1.26f,steel)
                box(0f,h+1.12f,10.5f,1f,.9f,.87f,ink)
                for(side in listOf(-1f,1f)) {
                    box(side*.25f,h+1.22f,10f,.23f,.092f,.15f,red,2f)
                    box(side*.47f,.78f,10.5f,.57f,1.52f,.68f,steel)
                    box(side*1.13f,h+.4f+sin(t*3)*.16f,10.5f,.56f,1.82f,.72f,ink,bend=.92f-1.6f*down)
                }
                if(w.progress==3 && w.phase<2f) {
                    ring(guardian,.04f,3.65f,red,1.4f)
                    if(w.phase<1.78f) ring(guardian,.06f,3.65f-w.phase*1.47f,brass,.8f)
                }
                if(w.progress==3 && w.phase in 1.78f..2.45f) {
                    ring(guardian,.14f,w.shockRadius,0xff5322,1.65f,42)
                    ring(guardian,.24f,w.shockRadius-.14f,ivory,1f,42)
                }
            } else box(0f,1.81f,16.85f,2.7f,3.47f,.21f,brass,1.4f)
        }
        else -> Unit
    }
}
