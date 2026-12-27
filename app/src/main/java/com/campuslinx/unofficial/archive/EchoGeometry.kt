package com.campuslinx.unofficial.archive

import kotlin.math.*

internal fun Mesh.roboticsLab(floor:Floor) {
    val black=0x15171a
    val graphite=0x353638
    val white=0xf6f1de
    val gold=0xffaa34
    box(0f,-.11f,9f,13.5f,.2f,18f,black)
    for(i in -6..6) for(j in 0..17) {
        box(i.toFloat(),-.04f,j+.5f,.99f,.08f,.985f,if(abs(i)<3) 0x5f6060 else 0x353537)
    }
    box(0f,4.82f,9f,13.4f,.24f,18.2f,graphite)
    for(b in floor.solids(true)) {
        box(b.x,b.height/2,b.z,b.width,b.height,b.depth,if(b.kind=="bench") white else black)
        if(b.kind=="rack") {
            for(j in -1..1) for(k in 0..7) {
                val x=b.x+j*.95f
                val y=.29f+k*.43f
                for(side in listOf(-1f,1f)) {
                    box(x,y,b.z+side*.52f,.89f,.36f,.05f,graphite)
                    box(x,y,b.z+side*.56f,.62f,.18f,.035f,black)
                    box(x+.33f,y,b.z+side*.57f,.06f,.053f,.05f,gold,1.5f)
                }
            }
        }
    }
    for(i in 0..3) {
        val z=4f+i*3f
        box(0f,4.39f,z,13f,.27f,.51f,black)
        box(0f,4.22f,z,6.8f,.063f,.22f,white,1.2f)
        for(k in 0..i) box(-i*.22f+k*.44f,.016f,z,.22f,.014f,.84f,gold,.45f)
        for(side in listOf(-1f,1f)) {
            box(side*6.31f,2.2f,z,.28f,4.4f,.4f,graphite)
            box(side*6.14f,2.2f,z,.06f,3.5f,.14f,white,.89f)
            box(side*3f,.018f,z,.073f,.01f,2.78f,gold,.71f)
            for(k in 0..11) box(side*3.2f,.017f,z+k*.22f-1.2f,.19f,.01f,.065f,white,.41f)
        }
    }
    box(0f,1.62f,16.1f,1.62f,1.13f,.63f,graphite)
    box(0f,1.62f,15.76f,1.43f,.93f,.08f,black)
    for(i in -4..4) box(.14f*i,1.6f,15.7f,.056f,.09f+.52f*abs(cos(i*1.86f)),.05f,gold,.91f)
    for(i in -5..5) box(i.toFloat(),2.44f,17.73f,.044f,4.1f,.06f,white,.54f)
}

internal fun Mesh.robots(w:Work,t:Float) {
    for(i in 0..3) {
        val p=w.drone(i)
        val y=2.25f+.075f*sin(t*2+i)
        val tint=if(w.scanned(i)) 0xf3edce else 0xff9322
        val shell=0xd5d2c1
        val black=0x212326
        box(p.x,.034f,p.z,.73f,.01f,.46f,0x242423)
        box(p.x,(4.27f+y)/2,p.z,.058f,4.27f-y,.067f,0x454548)
        box(p.x,4.08f,p.z,.62f,.22f,.42f,black)
        box(p.x,y,p.z,.79f,.54f,.58f,shell)
        box(p.x,y-.31f,p.z,.48f,.13f,.41f,black)
        for(side in listOf(-1f,1f)) {
            box(p.x,y,p.z+.29f*side,.72f,.35f,.051f,black)
            box(p.x+.064f*sin(t*3),y+.02f,p.z+.34f*side,.19f,.16f,.05f,tint,1.3f)
            box(p.x+side*.52f,y,p.z,.18f,.33f,.44f,black)
            box(p.x+side*.65f,y,p.z,.12f,.44f,.52f,tint,.34f)
            box(p.x+side*.69f,y+.07f,p.z,.08f,.065f,.94f,black,yaw=t*6f)
        }
        for(k in 0..i) box(p.x-i*.085f+k*.17f,y+.45f,p.z,.066f,.23f,.08f,tint,1f)
        if(!w.scanned(i)) repeat(7) { k ->
            val a=t*2f+k*.8976f
            box(p.x+sin(a)*.34f,y-.48f,p.z+cos(a)*.34f,.22f,.019f,.04f,tint,.63f,a)
        }
    }
}
