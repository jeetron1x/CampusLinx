package com.campuslinx.unofficial.archive

import kotlin.math.*

private val commuterPaint=intArrayOf(0xc2b8a4,0x454851,0x922e21,0xd08b2f,0x435063,0x908981)

private fun Mesh.commuter(x:Float,z:Float,style:Int) {
    val color=commuterPaint[style]
    val tall=style%3==0
    val h=if(tall) 1.6f else 1.31f
    rbox(x,.024f,z,2.02f,.014f,4.5f,0x0a0a0c)
    rbox(x,.47f,z,1.84f,.54f,4.26f,color,mat=MAT_PAINT)
    rbox(x,.8f,z,1.78f,.22f,4.1f,color,mat=MAT_PAINT)
    rbox(x,(h+.84f)/2,z-.33f,1.62f,h-.84f,if(tall) 2.94f else 1.91f,0x13171f,mat=MAT_GLASS)
    rbox(x,h,z-.33f,1.62f,.08f,if(tall) 2.86f else 1.9f,color,mat=MAT_PAINT)
    rbox(x,h*.5f+.44f,z+(if(tall) 1.4f else .94f),1.6f,.09f,.93f,0x292c33,bend=if(tall) .89f else .55f,mat=MAT_GLASS)
    if(!tall) rbox(x,1.077f,z-1.56f,1.59f,.087f,.78f,0x292c33,bend=-.62f,mat=MAT_GLASS)
    if(style==2 || style==4) {
        rbox(x,.99f,z-1.99f,1.81f,.062f,.24f,0x252526)
        for(side in -1..1 step 2) rbox(x+side*.56f,.9f,z-1.99f,.061f,.18f,.12f,0x1a1a1d)
    }
    rbox(x,.67f,z-2.134f,1.79f,.21f,.048f,0x1e1e23)
    rbox(x,.32f,z-2.15f,1.76f,.13f,.12f,0x171719)
    rbox(x,.53f,z-2.14f,.4f,.13f,.03f,0xffedcf,.44f)
    for(side in -1..1 step 2) {
        val sx=x+side*.84f
        rbox(sx*1.15f,.96f,z+.58f,.23f,.12f,.17f,color,mat=MAT_PAINT)
        rbox(sx,.97f,z,.04f,.55f,.14f,color)
        for(end in -1..1 step 2) {
            if(z<36f) {
                cyl(sx,.315f,z+end*1.37f,.318f,.11f,0x0c0c0f,mat=MAT_RUBBER)
                cyl(sx+side*.11f,.315f,z+end*1.37f,.19f,.016f,0x787775,mat=MAT_CHROME)
            } else rbox(sx,.29f,z+end*1.37f,.21f,.57f,.65f,0x101014)
        }
        rbox(x+side*.62f,.69f,z-2.17f,.0f,.083f,.07f,0xff1909,1.9f)
        rbox(x+side*.61f,.016f,z-2.59f,.17f,.009f,.88f,0x58201a,.055f)
        rbox(x+side*.62f,.68f,z+2.14f,.45f,.1f,.08f,0xfff1df,2f)
    }
}

internal fun Mesh.expressway(scene:Scene,me:Explorer,cockpit:Boolean,imported:Boolean) {
    val w=scene.work!!
    val offset=me.travel
    rbox(0f,-.13f,0f,16f,.26f,232f,0x333439,mat=MAT_ROAD)
    for(side in -1..1 step 2) {
        rbox(side*7.15f,.012f,0f,.13f,.015f,232f,0xeaa353,.43f)
        rbox(side*7.8f,.42f,0f,.56f,.84f,232f,0x777474)
        rbox(side*7.8f,.93f,0f,.5f,.13f,232f,0xa49f96,mat=MAT_CHROME)
    }
    for(k in -14..15) {
        val z=k*8f-offset%8f
        for(line in -1..1) rbox(line*3.6f,.009f,z,.115f,.017f,3.4f,0xf9f1dc,.42f)
        for(side in -1..1 step 2) {
            rbox(side*7.49f,.57f,z,.065f,.145f,.38f,0xff9239,1.5f)
            rbox(side*7.79f,1.1f,z,.16f,.56f,.18f,0x595961)
        }
    }
    for(k in -5..6) {
        val n=(offset/24f).toInt()+k
        val z=k*24f-offset%24f
        val tunnel=n.mod(16) in 10..13
        for(side in -1..1 step 2) {
            val x=side*7.81f
            rbox(x,3.4f,z,.18f,6.8f,.22f,0x5e6063)
            rbox(side*6.64f,6.75f,z,2.54f,.22f,.31f,0x575759)
            rbox(side*5.8f,6.61f,z,1.21f,.1f,.38f,0xffdfaa,2f)
            if(tunnel) {
                rbox(side*8.12f,4f,z,.58f,8f,24f,0x524f4b)
                rbox(x,2f,z,.12f,.09f,24f,0xff9b40,1.6f)
                rbox(side*5f,7.12f,z,.17f,.11f,22f,0xffecd2,1.65f)
            } else {
                for(i in 0..1) {
                    val index=(n*43+side*7+i*31).mod(19)
                    val h=6f+index*1.42f
                    val bx=side*(17f+index%5*3.8f)
                    val bz=z+i*12f
                    rbox(bx,h*.5f-2f,bz,9f,h+4f,10f,0x1b1d29,mat=7)
                    rbox(bx,h+.14f,bz,9.12f,.24f,10.15f,0x373339)
                    if(index%2==0) {
                        rbox(bx,h-.74f,bz,9.1f,.092f,10.1f,0xd9743b,.72f)
                        rbox(bx,h+.63f,bz,6f,1.35f,7f,0x22222b)
                    }
                    if(index>11) {
                        rbox(bx,h+1f,bz,.1f,2f,.1f,0x24232b)
                        rbox(bx,h+2f,bz,.16f,.19f,.16f,0xff2a11,2f)
                    }
                }
            }
        }
        if(tunnel) rbox(0f,7.48f,z,16f,.58f,24f,0x595551)
        if(n.mod(6)==2 && !tunnel) {
            rbox(0f,5.84f,z,18f,.85f,.38f,0x292a30)
            for(lane in 0..3) {
                val x=(lane-1.5f)*3.6f
                rbox(x,5.7f,z-.25f,1.8f,1.35f,.16f,0x111218)
                for(i in 0..3) for(side in -1..1 step 2)
                    rbox(x+side*i*.125f,5.52f+i*.11f,z-.35f,.16f,.145f,.04f,0xffbe6a,1.8f)
            }
        }
    }
    trafficAt(w.seed,w.timer,offset,104f) { x,z,_,style -> if(imported) {
        rbox(x,.023f,z,fleetWidth[style]*.98f,.01f,fleetLength[style],0x0a0a0c)
    } else commuter(x,z,style%6) }
    for(p in scene.players) {
        val dz=p.travel-offset
        if(dz !in -104f..104f) continue
        if(p.id!=me.id && abs(dz)<4.7f && abs(p.pos.x-me.pos.x)<2.05f) continue
        val car=p.copy(pos=Pos(p.pos.x,dz))
        val style=styleFor(p.id,me.id)
        if(p.id==me.id && cockpit) kartInterior(car,style) else {
            if(!imported) kart(car,style)
            if(p.id!=me.id) rbox(car.pos.x,2.02f,dz,.62f,.095f,.16f,0xffefcf,1.6f)
            // Boost exhaust fire is drawn by BoostFlames on the imported cars in drawModels().
        }
    }
}
