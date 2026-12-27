package com.campuslinx.unofficial.archive

import kotlin.math.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

// A batched set of oriented surfaces. World units are metres. Vertex order is
// position, albedo, precomputed face light, emissive strength, local grain coordinates.
internal class Mesh(capacity:Int) {
    val buffer=ByteBuffer.allocateDirect(capacity*40).order(ByteOrder.nativeOrder()).asFloatBuffer()
    fun box(x:Float,y:Float,z:Float,w:Float,h:Float,d:Float,color:Int,
            glow:Float=0f,yaw:Float=0f,bend:Float=0f) {
        val r=(color shr 16 and 255)/255f;val g=(color shr 8 and 255)/255f;val b=(color and 255)/255f
        val c=cos(yaw);val s=sin(yaw);val ca=cos(bend);val sa=sin(bend)
        val a=w/2;val l=h/2;val f=d/2
        fun point(i:Int,light:Float) {
            val u=if(i and 1==0) -a else a
            val v=if(i and 2==0) -l else l
            val k=if(i and 4==0) -f else f
            val depth=k*ca+v*sa
            buffer.put(x+c*u+s*depth).put(y+v*ca-k*sa).put(z-s*u+c*depth)
            buffer.put(r).put(g).put(b).put(light).put(glow).put(u+k).put(v+k)
        }
        fun face(i:Int,j:Int,k:Int,m:Int,q:Float) {
            point(i,q);point(j,q);point(k,q);point(i,q);point(k,q);point(m,q)
        }
        face(0,1,3,2,.92f);face(4,5,7,6,.78f)
        face(0,2,6,4,.72f);face(1,3,7,5,.85f)
        face(2,3,7,6,1.12f);face(0,1,5,4,.48f)
    }

    // Round primitive for the After Hours cars (tyres, rims, hubs, exhaust tips). The axis runs along
    // local X and the whole cylinder turns by yaw around Y exactly like box(). Facets are flat shaded;
    // the race shader derives normals from screen derivatives, so a 12-14 sided tube reads as round.
    fun cyl(x:Float,y:Float,z:Float,radius:Float,halfLen:Float,color:Int,glow:Float=0f,yaw:Float=0f,
            mat:Int=0,sides:Int=10,caps:Boolean=true) {
        val r=(color shr 16 and 255)/255f;val g=(color shr 8 and 255)/255f;val b=(color and 255)/255f
        val c=cos(yaw);val s=sin(yaw)
        val gl=glow+10f*mat
        fun put(lx:Float,ly:Float,lz:Float) {
            buffer.put(x+c*lx+s*lz).put(y+ly).put(z-s*lx+c*lz)
            buffer.put(r).put(g).put(b).put(1f).put(gl).put(lx+ly).put(lz)
        }
        val step=6.283185f/sides
        for(i in 0 until sides) {
            val a0=i*step;val a1=(i+1)*step
            val y0=sin(a0)*radius;val z0=cos(a0)*radius
            val y1=sin(a1)*radius;val z1=cos(a1)*radius
            put(-halfLen,y0,z0);put(halfLen,y0,z0);put(halfLen,y1,z1)
            put(-halfLen,y0,z0);put(halfLen,y1,z1);put(-halfLen,y1,z1)
            if(caps) {
                put(-halfLen,0f,0f);put(-halfLen,y1,z1);put(-halfLen,y0,z0)
                put(halfLen,0f,0f);put(halfLen,y0,z0);put(halfLen,y1,z1)
            }
        }
    }

    // Hollow drum / ring with its axis along local Z (steering wheel rim), tilted around X and turned
    // by yaw around Y. inner = 0 gives a solid disc.
    fun drum(x:Float,y:Float,z:Float,radius:Float,inner:Float,halfLen:Float,color:Int,glow:Float=0f,
             yaw:Float=0f,mat:Int=0,sides:Int=16,tilt:Float=0f) {
        val r=(color shr 16 and 255)/255f;val g=(color shr 8 and 255)/255f;val b=(color and 255)/255f
        val c=cos(yaw);val s=sin(yaw);val ct=cos(tilt);val st=sin(tilt)
        val gl=glow+10f*mat
        fun put(lx:Float,ly:Float,lz:Float) {
            val ty=ly*ct-lz*st;val tz=ly*st+lz*ct
            buffer.put(x+c*lx+s*tz).put(y+ty).put(z-s*lx+c*tz)
            buffer.put(r).put(g).put(b).put(1f).put(gl).put(lx+ly).put(lz)
        }
        val ri=inner.coerceIn(0f,radius*.92f)
        val ro=radius
        val step=6.283185f/sides
        for(i in 0 until sides) {
            val a0=i*step;val a1=(i+1)*step
            val x0=cos(a0);val y0=sin(a0);val x1=cos(a1);val y1=sin(a1)
            // outer wall
            put(x0*ro,y0*ro,-halfLen);put(x0*ro,y0*ro,halfLen);put(x1*ro,y1*ro,halfLen)
            put(x0*ro,y0*ro,-halfLen);put(x1*ro,y1*ro,halfLen);put(x1*ro,y1*ro,-halfLen)
            // inner wall
            put(x0*ri,y0*ri,-halfLen);put(x1*ri,y1*ri,halfLen);put(x0*ri,y0*ri,halfLen)
            put(x0*ri,y0*ri,-halfLen);put(x1*ri,y1*ri,-halfLen);put(x1*ri,y1*ri,halfLen)
            // front (+Z) and back (-Z) faces
            put(x0*ri,y0*ri,halfLen);put(x1*ri,y1*ri,halfLen);put(x1*ro,y1*ro,halfLen)
            put(x0*ri,y0*ri,halfLen);put(x1*ro,y1*ro,halfLen);put(x0*ro,y0*ro,halfLen)
            put(x0*ri,y0*ri,-halfLen);put(x1*ro,y1*ro,-halfLen);put(x1*ri,y1*ri,-halfLen)
            put(x0*ri,y0*ri,-halfLen);put(x0*ro,y0*ro,-halfLen);put(x1*ro,y1*ro,-halfLen)
        }
    }

    fun hall() {
        val rand=Random(42)
        val oak=0x82462a;val dark=0x382420;val brass=0xcd9142
        val books=intArrayOf(0x703128,0x1d5051,0x944724,0x456051,0x9c7646,0x3a3634,0x993f2a,0x335574)
        box(0f,-.09f,13f,21f,.15f,27f,0x231b19)
        for(i in -16..16) for(k in 0..6) {
            box(i*.63f,-.032f,k*4.2f+if(i%2==0) 2f else 0f,.618f,.06f,4.18f,0x905c39+rand.nextInt(12)*0x020201)
        }
        box(0f,5.95f,13f,21f,.2f,27f,0x382c26)
        box(0f,.005f,12.8f,3.45f,.012f,23.8f,0x802f23)
        for(side in listOf(1f,-1f)) {
            for(x in listOf(1.34f,1.52f,1.65f)) box(x*side,.016f,12.8f,.032f,.01f,23.7f,brass)
            for(i in 1..23) box(1.44f*side,.023f,i+.4f,.104f,.009f,.104f,0xe9b456,yaw=.78f)
        }
        for(a in Stacks.blocks) {
            val x=a.x;val z=a.z
            fun slab(y:Float,w:Float,h:Float,d:Float,color:Int)=box(x,y,z,w,h,d,color)
            if(a.kind!="wall") {
                slab(.015f,a.width+.26f,.02f,a.depth+.26f,0x422c23)
                slab(.026f,a.width+.1f,.02f,a.depth+.1f,0x241b18)
            }
            when(a.kind) {
                "wall" -> {
                    slab(2.95f,a.width,5.9f,a.depth,0x506057)
                    slab(.64f,a.width+.1f,1.28f,a.depth+.1f,oak)
                    for(y in listOf(.1f,1.26f,3.9f,5.6f)) slab(y,a.width+.22f,.13f,a.depth+.22f,dark)
                    slab(1.36f,a.width+.19f,.036f,a.depth+.19f,brass)
                }
                "post" -> {
                    slab(3f,.7f,6f,.7f,0xb8804f)
                    for(y in listOf(.24f,4.8f,5.5f)) slab(y,.89f,.33f,.89f,dark)
                }
                "shelf" -> {
                    slab(1.7f,.13f,3.4f,a.depth,dark)
                    for(y in listOf(.13f,3.32f)) slab(y,1.14f,.24f,a.depth+.09f,oak)
                    for(side in listOf(-1f,1f)) {
                        val end=z+side*(a.depth/2-.05f)
                        box(x,1.7f,end,1.04f,3.4f,.1f,oak)
                        box(x,1.66f,end+side*.058f,.86f,2.94f,.024f,dark)
                        box(x,1.65f,end+side*.075f,.73f,2.77f,.026f,0x68341f)
                        box(x,2.24f,end+side*.1f,.6f,.38f,.04f,brass)
                        box(x,2.24f,end+side*.124f,.54f,.31f,.02f,dark)
                        repeat((a.z/5).roundToInt()) { j ->
                            box(x-.16f+j*.1f,2.24f,end+side*.14f,.037f,.18f,.018f,0xffcb65,.54f)
                        }
                    }
                    for(k in 0..6) {
                        val y=.28f+k*.49f
                        slab(y,1.04f,.062f,a.depth,0xa96334)
                        if(k==6) continue
                        for(side in listOf(-1f,1f)) {
                            var at=-a.depth*.5f+.12f
                            while(at<a.depth*.5f-.23f) {
                                val bw=rand.nextFloat()*.11f+.108f
                                val bh=rand.nextFloat()*.129f+.28f
                                val xx=x+.268f*side
                                val zz=z+at+bw/2
                                box(xx,y+.03f+bh/2,zz,.398f,bh,bw-.012f,books[rand.nextInt(books.size)])
                                if(rand.nextInt(3)==0) box(x+.47f*side,y+.10f,zz,.012f,.025f,bw-.018f,brass)
                                at+=bw
                            }
                        }
                    }
                }
                "desk" -> {
                    slab(.98f,a.width,.19f,a.depth,oak)
                    slab(.83f,a.width-.04f,.12f,a.depth-.1f,dark)
                    for(s in listOf(-1f,1f)) for(t in listOf(-1f,1f)) box(x+s*1.1f,.46f,z+t*.39f,.15f,.9f,.15f,oak)
                    repeat(4){ k -> box(x+.54f,1.12f+k*.066f,z,.49f,.06f,.34f,books[k],yaw=.09f*k) }
                    box(x-.6f,1.33f,z,.05f,.56f,.05f,brass)
                    box(x-.6f,1.61f,z,.52f,.15f,.29f,0x25523a)
                    box(x-.6f,1.52f,z,.44f,.04f,.24f,0xffda89,1.6f)
                }
                "switch" -> {
                    slab(.65f,1.26f,1.3f,.5f,0x26443e)
                    slab(1.33f,1.31f,.08f,.57f,brass)
                    for(i in -1..1) box(i*.32f,.83f,z-.275f,.13f,.5f,.05f,0x151e1b)
                }
            }
        }
        // Transom windows, deep casings and structural roof trusses.
        for(s in listOf(-1f,1f)) for(z in listOf(4.8f,10.6f,15.5f,20.3f)) {
            box(9.96f*s,2.6f,z,.14f,2.38f,2.7f,0xffd797,.85f)
            for(n in -2..2) box(9.84f*s,2.6f,z+n*.65f,.15f,2.43f,.055f,dark)
            for(n in -2..2) box(9.84f*s,2.6f+n*.58f,z,.15f,.064f,2.69f,dark)
        }
        for(z in listOf(2f,7f,12f,17f,22f)) {
            box(0f,5.32f,z,20f,.46f,.42f,oak)
            for(s in listOf(-1f,1f)) {
                box(3.03f*s,4.44f,z,.36f,1.56f,.38f,dark)
                box(3.03f*s,3.65f,z,.64f,.17f,.67f,brass)
                box(3.03f*s,4.05f,z,.5f,.58f,.47f,0xffca77,1.7f)
                box(3.03f*s,4.4f,z,.57f,.14f,.59f,brass)
            }
            box(0f,4.95f,z,.04f,.9f,.04f,brass)
            box(0f,4.49f,z,1.6f,.12f,.6f,0x402b20)
            box(0f,4.39f,z,1.4f,.11f,.46f,0xffda90,1.8f)
        }
        for(x in listOf(-3.1f,3.1f,-6.7f,6.7f)) box(x,5.64f,13f,.28f,.38f,26f,dark)
        for(side in listOf(-1f,1f)) box(side*1.7f,1.88f,22.63f,.26f,3.76f,.25f,brass)
        box(0f,4.68f,23f,3.36f,2.3f,.5f,0x433627)
        box(0f,2f,25.93f,3.4f,4f,.2f,0xffdc91,1.45f)
    }

    fun keeper(scene:Scene,t:Float) {
        val g=scene.guard
        val yaw=scene.facing
        val c=cos(yaw);val s=sin(yaw)
        val charge=if(scene.burst>0f) 1f else 0f
        val warning=if(scene.windup>0f) 1f else 0f
        val stalk=if(scene.hunting) 1f else 0f
        val phase=t*(3.75f+stalk*2.2f)
        val tilt=.095f*sin(phase*.56f)
        val shiver=.014f*sin(t*21)+.008f*sin(t*39)
        val height=.068f*sin(phase)+.12f*warning-.34f*charge
        val black=0x0c1010;val ash=0x242623;val bone=0xe2d5b9
        fun part(x:Float,y:Float,z:Float,w:Float,h:Float,d:Float,color:Int,
                 angle:Float=0f,light:Float=0f,turn:Float=0f) {
            box(g.x+c*x+s*z,y,g.z-s*x+c*z,w,h,d,color,light,yaw+turn,angle)
        }
        part(0f,.05f,0f,.84f,.015f,.79f,0x120e0b)
        for(i in -4..4) {
            val k=i*.105f
            val length=1.56f+.15f*sin(i*31f)+.10f*sin(phase+i)
            part(k,1.69f+height-length/2,-.12f-abs(k)*.24f,.122f,length,.42f,
                if(i%2==0) black else ash,.11f*sin(phase+i)+.18f+charge*.45f)
        }
        part(0f,1.71f+height,0f,.68f,.94f,.42f,black,.21f)
        part(0f,1.99f+height,.06f,1.04f,.32f,.49f,ash,.1f)
        for(side in listOf(-1f,1f)) {
            val stride=sin(phase)*side
            part(side*.185f,.43f,-.08f+stride*.24f,.135f,.88f,.17f,black,-.35f*stride)
            // Long jointed arms lift before the dash and extend along the committed line.
            val a=.27f*stride+.68f*warning+1.35f*charge
            val elbowY=1.99f+height-.84f*cos(a)
            val elbowZ=.09f+.84f*sin(a)
            val b=a+.37f+.13f*side
            val wristY=elbowY-.76f*cos(b);val wristZ=elbowZ+.76f*sin(b)
            part(side*.53f,1.99f+height-.42f*cos(a),.09f+.42f*sin(a),.203f,.92f,.216f,black,-a)
            part(side*.53f,elbowY-.38f*cos(b),elbowZ+.38f*sin(b),.134f,.82f,.14f,0x665747,-b)
            for(i in -1..1) {
                part(side*.53f+i*.054f,wristY-.16f*cos(b),wristZ+.16f*sin(b),.032f,
                    .38f-.07f*abs(i),.038f,bone,-b,.085f)
            }
            for(i in 0..4) {
                part(side*.13f,1.93f+height-i*.105f,.268f-i*.019f,.235f,.027f,.036f,0x817058,
                    turn=side*.24f)
            }
        }
        val hx=tilt+shiver
        val hy=2.38f+height+.035f*sin(phase*.5f)
        part(hx,hy,.16f,.57f,.69f,.51f,black)
        part(hx,hy+.36f,.13f,.4f,.13f,.38f,ash)
        part(hx,hy,.427f,.415f,.52f,.074f,bone,light=.25f)
        part(hx,hy-.29f,.432f,.268f,.205f,.08f,bone,light=.2f)
        for(side in listOf(-1f,1f)) {
            val y=hy+.043f+side*tilt*.35f
            part(hx+side*.116f,y,.475f,.142f,.146f,.04f,black)
            part(hx+side*.116f,y,.501f,.036f+.038f*warning,.069f,.025f,0xff280b,light=3f)
            part(hx+side*.118f,y-.118f,.474f,.017f,.121f,.012f,black)
            // Broken crown of crooked catalogue keys.
            for(k in 0..3) {
                part(hx+side*(.22f+k*.078f),hy+.29f+k*.119f,.14f-k*.052f,
                    .085f,.19f,.085f,ash,.28f)
                if(k==1 || k==3) part(hx+side*(.22f+k*.078f),hy+.45f+k*.119f,.14f-k*.052f,
                    .04f,.26f,.046f,0xa79061)
            }
        }
        for(i in -2..2) part(hx+.044f*i,hy-.243f,.48f,.021f,.16f-.025f*abs(i)+charge*.09f,.022f,black)
        for(i in 0..4) part(hx-.023f*(i%2),hy+.24f-i*.062f,.475f,.018f,.074f,.012f,black)
        repeat(15) { i ->
            val a=i*2.4f+t
            part(cos(a)*.65f,.15f+(i*.28f+t*.32f)%2.55f,sin(a)*.54f,.035f,.105f,.02f,
                if(i%5==0) 0xba350e else black,a,if(i%5==0) .86f else 0f)
        }
    }

    fun actor(e:Explorer,clock:Float) {
        val air=(abs(e.altitude)*2f).coerceAtMost(1f)
        val slide=if(e.ability>0f) e.crouch else 0f
        val yaw=e.yaw+e.lane.coerceIn(-1f,1f)*.36f
        val c=cos(yaw);val s=sin(yaw)
        val gait=min(1f,e.pace/2.8f)
        val sprint=((e.pace-3f)/2.4f).coerceIn(0f,1f)
        val bend=sin(e.stride)*(.51f+.21f*sprint)*gait*(1f-air)+air*.52f
        val lean=.13f*sprint+.08f*air-.78f*slide
        val down=e.crouch*.42f+slide*.16f+if(e.recovery>0) .52f else 0f
        val bob=abs(cos(e.stride))*.046f*gait*(1f-air)+.009f*sin(clock*2.8f)
        val coat=listOf(0xb3552a,0x407361,0x485b72,0xa49060)[e.id]
        fun part(x:Float,y:Float,z:Float,w:Float,h:Float,d:Float,col:Int,angle:Float=0f,light:Float=0f) {
            val rise=max(0f,y-.78f)
            val forward=z+lean*rise+slide*(.75f-y).coerceAtLeast(0f)
            val across=x+e.lane*.08f*rise
            box(e.pos.x+c*across+s*forward,y+bob+e.altitude,e.pos.z-s*across+c*forward,w,h,d,col,light,yaw,angle+if(y>.86f) lean else 0f)
        }
        if(e.altitude>=0f) box(e.pos.x,.042f,e.pos.z,.58f,.01f,.44f,0x291f1a,yaw=yaw)
        val hip=.84f-down
        for(side in listOf(-1f,1f)) {
            val a=-slide*1.1f+side*bend*(1f-slide)*(if(e.travel<-.08f) -1f else 1f)
            val tall=hip*.43f
            part(side*.128f,hip-tall*.43f,-sin(a)*tall*.5f,.2f,tall+.07f,.215f,0x364044,a+.13f)
            part(side*.128f,hip*.3f,-sin(a)*tall*1.42f,.18f,tall+.05f,.19f,0x293133,a-.14f)
            part(side*.128f,.095f+max(0f,sin(a))*.12f,.058f-sin(a)*tall*1.9f,.2f,.16f,.32f,0x241c17)
            part(side*.32f,hip+.36f,sin(a)*.14f,.176f,.39f,.21f,coat,-a)
            part(side*.32f,hip+.09f,.1f+sin(a)*.39f,.157f,.31f,.18f,0x292e29,-a-.35f)
        }
        part(0f,hip+.22f,0f,.51f,.66f,.34f,coat)
        part(0f,hip+.05f,0f,.53f,.082f,.36f,0x332822)
        part(0f,hip+.57f,0f,.58f,.14f,.42f,0xe5ad4d)
        part(0f,hip+.8f,0f,.425f,.43f,.43f,coat)
        part(0f,hip+1.04f,0f,.32f,.072f,.34f,coat)
        part(0f,hip+.79f,.20f,.33f,.245f,.054f,0x1a2424)
        part(0f,hip+.82f,.24f,.26f,.052f,.024f,0xffcd7d,light=2f)
        run {
            part(0f,hip+.29f,-.216f,.422f,.5f,.21f,0x3b4136)
            part(0f,hip+.23f,-.34f,.35f,.23f,.09f,0x855338)
            part(0f,hip+.27f,-.396f,.08f,.083f,.02f,0xefbe63)
            part(-.18f,hip+.46f,-.365f,.13f,.26f,.08f,0xffbb45,light=.7f)
        }
    }
}
