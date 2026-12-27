package com.campuslinx.unofficial.archive

import kotlin.math.*

private const val gold=0xffab42
private const val flare=0xffeac0
private const val iron=0x302829

internal fun Mesh.defense(w:Work,t:Float) {
    for(side in -1..1 step 2) for(k in 0..5) {
        val z=.23f+3*k
        for(n in 0..3) {
            val flicker=sin(8f*t+n*2.35f+k)
            box(side*(5.95f+n*.026f),2.51f+n*.075f,z+.081f*flicker,.19f,.34f+.18f*flicker,.14f,
                if(n==0) flare else 0xff7421,1.4f,bend=.41f*flicker)
        }
        if(k%2==1) for(j in 0..7) {
            val x=side*(6.24f+.076f*cos(t*3+j*.91f))
            box(x,3.96f-j*.21f,z+1.39f,.055f,.24f,1.11f-j*.036f,if(j==6) gold else 0xa31516,.13f)
        }
    }
    val battle=w.world.siege
    for(i in 0..2) {
        val x=4f*(i-1)
        val level=w.world.towers[i]
        val ram=battle?.lanes?.get(i) ?: Assault()
        val live=ram.hp>0
        // Keep the line of sight clear above each gun.
        val recoil=if(ram.bolt>0f) max(0f,.21f-(ram.bolt-GATE)*.095f) else 0f
        for(side in -1..1 step 2) {
            box(x+side*1.21f,.045f,12.4f,.052f,.042f,10f,if(live) gold else iron,if(live) .8f else 0f)
            box(x+side*1.35f,1.95f,17.7f,.32f,3.9f,.65f,iron)
            box(x+side*1.35f,2.79f,17.3f,.14f,.49f,.15f,gold,1.2f)
            box(x+side*.65f,1.12f,6.4f,.25f,.22f,.82f,if(level>0) iron else gold,.38f)
        }
        box(x,3.58f,17.7f,3.15f,.54f,.65f,0x5a4337)
        repeat(4){box(x-.99f+.66f*it,4f,17.7f,.38f,.46f,.64f,0x766054)}
        if(level>0) {
            box(x,1.32f,6.4f,1.08f,.54f,.85f,iron)
            repeat(level) {
                val dx=x+(it-(level-1)*.5f)*.52f
                cyl(dx,1.71f,6.64f-recoil,.23f,.69f,0x766257,yaw=1.571f)
                cyl(dx,1.71f,7.21f-recoil,.26f,.11f,gold,.25f,1.571f)
                cyl(dx,1.71f,6.08f-recoil,.25f,.1f,iron,yaw=1.571f)
                box(dx,1.71f,5.94f-recoil,.26f,.09f,.09f,flare,.71f)
            }
        }
        fun bolt(z:Float,manual:Boolean) {
            val u=((z-GATE)/max(.1f,ram.z-GATE)).coerceIn(0f,1f)
            val y=1.8f+.28f*level-u*(.84f+.28f*level)+u*(1f-u)*(if(manual) 6.4f else 3.5f)
            val r=if(manual) .22f else .13f
            box(x,y,z,r,r,r*2f,flare,2f,bend=t*6)
            box(x,y,z-.32f,r*.52f,r*.56f,.52f,gold,1.6f)
        }
        if(ram.bolt>0) bolt(ram.bolt,false)
        battle?.shots?.forEach { if(it.lane==i) bolt(it.z,true) }
        val z=ram.z
        if(live) {
            val heavy=w.strength(i)>=9
            val y=.85f+.04f*sin(z*9f)+ram.hit*.24f
            val metal=if(ram.hit>.26f) 0xff952e else if(heavy) 0x803622 else 0x5b4941
            box(x,.05f,z,1.62f,.035f,1.74f,0x211813)
            box(x,y,z,1.35f,.71f,1.61f,metal,bend=ram.hit*.47f)
            box(x,y+.53f,z+.22f,1.08f,.58f,1.04f,iron)
            box(x,y+.59f,z-.32f,.87f,.13f,.09f,0xff461a,1.6f)
            for(side in -1..1 step 2) {
                box(x+side*.54f,y,z-.79f,.32f,.89f,.26f,iron,bend=.29f)
                for(k in -1..1 step 2) {
                    cyl(x+side*.73f,.44f,z+k*.54f,.39f,.15f,iron)
                    for(j in 0..2) box(x+side*.895f,.44f,z+k*.54f,.048f,.63f,.068f,0xc08042,bend=j*1.0472f-z/.39f)
                }
                if(heavy) box(x+side*.49f,y+.94f,z,.18f,.72f,.24f,gold,bend=-.38f)
            }
            box(x,y,z-.94f,.7f,.49f,.52f,metal)
            repeat(w.strength(i)) { k ->
                box(x+(k-(w.strength(i)-1)*.5f)*.16f,2.41f,z,.128f,.15f,.12f,
                    if(k<ram.hp) gold else iron,if(k<ram.hp) 1.22f else 0f)
            }
        }
        if(ram.hit>0f) repeat(if(live) 9 else 22) { k ->
            val q=.4f-ram.hit
            val a=k*2.4f
            val r=q*(1.75f+k%5)
            box(x+r*sin(a),1f+q*(k%7)-8f*q*q,z-.71f+r*cos(a),.075f,.08f,.23f,
                if(k%3==0) iron else gold,.95f,a,q*11)
        }
    }
    for(side in -1..1 step 2) {
        val x=side*4.7f
        box(x,1.21f,2.3f,1.41f,.38f,.78f,iron)
        for(j in -1..1) box(x+j*.48f,1.45f,2.3f,.3f,.15f,.69f,gold,.5f)
        box(x,1.24f,1.89f,.57f,.08f,.06f,flare,1f)
    }
    ring(Pos(0f,3.6f),1.09f,.45f,gold,.7f,16)
    box(0f,1.36f+.09f*sin(t*3),3.6f,.3f,.3f,.3f,flare,1.3f,t,.78f)
}

internal fun Mesh.stageLights(w:Work,t:Float) {
    val open=if(w.progress!=3) 0f else (1-w.world.cooldown/.85f).coerceIn(0f,1f)
    val gap=2.25f*open*open*(3f-2f*open)
    for(i in 0..1) {
        val side=2*i-1
        val width=(6.42f-gap)/16f
        for(k in 0..15) {
            val x=side*(gap+(k+.5f)*width)
            val z=17.68f+.12f*sin(k*2.63f+open*2f)
            box(x,2.35f,z,width+.04f,4.7f,.25f,if(k%2==0) 0x981e22 else 0x5a1015)
            box(x,.29f,z-.13f,width,.076f,.055f,gold,.32f)
        }
        val p=w.floor.stations[i]
        val lift=if(w.marked(i)) 1f-(if(w.lever==i) w.world.cooldown/.85f else 0f) else 0f
        val y=1.25f+lift*1.72f
        box(p.x,(y+4.6f)*.5f,p.z,.064f,4.6f-y,.064f,flare,.43f)
        box(p.x,y,p.z,.52f,.19f,.21f,gold,1.2f)
        val z=curtainBar(i)
        for(k in -1..1 step 2) {
            box(k*6.12f,1.28f,z,.51f,.65f,.51f,iron)
            box(k*5.82f,1.54f,z,.14f,.21f,.21f,gold,1f)
        }
        if(!w.marked(i)) {
            box(0f,1.54f,z,11.8f,.036f,.043f,0xff391c,1.75f)
            for(k in -9..9) box(k*.64f,.046f,z,.3f,.023f,.11f,gold,.55f+.33f*sin(6*t+k))
        }
    }
    if(open>0) box(0f,2.1f,17.9f,gap*1.9f,4.1f,.1f,flare,.69f)
    for(i in 0..2) {
        val p=w.spot(i)
        box(0f,4.62f,p.z,12.6f,.11f,.14f,iron)
        box(p.x,4.25f,p.z,.69f,.58f,.66f,iron)
        box(p.x,3.93f,p.z,.49f,.1f,.52f,flare,1.4f)
        ring(p,.051f,1.28f,flare,1f)
        repeat(29) { j ->
            val y=(j*.71f+t*.62f)%3.95f
            val a=j*2.41f
            val r=(1.25f-y*.25f)*(.5f+j%5*.12f)
            box(p.x+sin(a)*r,y,p.z+cos(a)*r,.022f,.055f,.022f,flare,.78f)
        }
    }
}
