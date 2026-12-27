package com.campuslinx.unofficial.archive

import kotlin.math.*

// Palette and fallback geometry for devices without the imported vehicle shader.
// A style changes paint, accent, stripes, wing, scoop, intakes, roof and wheel finish; the body shape is shared.
internal data class CarStyle(
    val name:String,val paint:Int,val accent:Int,val rim:Int,val caliper:Int,
    val stripe:Int,      // 0 none, 1 twin centre stripes, 2 single wide stripe, 3 side blades
    val wing:Int,        // 1 ducktail, 2 swan-neck wing, 3 tall GT wing
    val scoop:Boolean,   // air scoop on the engine cover
    val intake:Boolean,  // side intakes behind the doors
    val roof:Int         // roof panel colour
)

internal val carStyles=listOf(
    CarStyle("Crimson", 0xf47012,0xffebc7,0xc9ced6,0xe6b23c,1,2,true, true, 0x15171c),
    CarStyle("Sterling",0xa7adb2,0x16171b,0x30333b,0xd4261c,0,1,false,true, 0x15171c),
    CarStyle("Solar",   0xf0a51c,0x18191d,0x3a3d46,0xd4261c,2,3,true, true, 0x15171c),
    CarStyle("Cobalt",  0x3056aa,0xffebc7,0xc9ced6,0xe6b23c,1,2,false,false,0x1d49bd),
    CarStyle("Venom",   0xbe1710,0x101212,0x17181c,0xe6b23c,2,3,true, false,0x15171c),
    CarStyle("Midnight",0x30343a,0xf2cd7c,0xd8b56a,0xd4261c,0,2,true, true, 0x15171c)
)
internal val garageNames=listOf("McLaren 720S Spider","BMW M4","Porsche 911 GT3","Lamborghini Centenario Roadster","Ferrari F8 Tributo","Ford Mustang GTD")
internal val CAR_STYLES=carStyles.size

// Expressway stores the remote model index in its unused checkpoint field.
// Own car uses the chosen style; other cars use the style matching their player id.
@Volatile internal var raceCarStyle:Int=0
internal fun styleFor(id:Int,localId:Int):CarStyle=carStyles[(if(id==localId) raceCarStyle else id).mod(CAR_STYLES)]

private const val C_INK=0x0b0c10
private const val C_TRIM=0x16181d
private const val C_TAIL=0xff2f1c
private const val C_HEAD=0xfff4d8
private const val C_DRL=0xe6f2ff

private fun shade(c:Int,f:Float):Int {
    val r=((c shr 16 and 255)*f).toInt().coerceIn(0,255)
    val g=((c shr 8 and 255)*f).toInt().coerceIn(0,255)
    val b=((c and 255)*f).toInt().coerceIn(0,255)
    return (r shl 16) or (g shl 8) or b
}

// One car in world space. Local frame: +Z forward, +X right, +Y up; origin on the ground under the driver.
internal fun Mesh.kart(e:Explorer,st:CarStyle) {
    val roll=e.vertical
    val a=e.yaw+roll*.05f
    val cs=cos(a);val sn=sin(a)
    val paint=st.paint;val accent=st.accent;val trim=C_TRIM
    val low=shade(paint,.56f)
    val spin=e.stride
    val px=e.pos.x;val pz=e.pos.z

    // Upper body leans sideways with the slide; wheels, floor and diffuser stay planted.
    fun part(x:Float,y:Float,z:Float,w:Float,h:Float,d:Float,c:Int,mat:Int=MAT_PAINT,glow:Float=0f,
             turn:Float=0f,angle:Float=0f,lean:Boolean=true) {
        val up=lean && y>.46f
        val lx=x+(if(up) roll*.5f else 0f)
        val ly=y-(if(up) abs(roll)*.05f else 0f)
        rbox(px+cs*lx+sn*z,ly,pz-sn*lx+cs*z,w,h,d,c,glow,a+turn,angle,mat)
    }
    fun band(x:Float,y:Float,z:Float,r:Float,hl:Float,c:Int,mat:Int=MAT_CHROME,glow:Float=0f,
             sides:Int=12,caps:Boolean=true) {
        cyl(px+cs*x+sn*z,y,pz-sn*x+cs*z,r,hl,c,glow,a,mat,sides,caps)
    }

    // ---- Wheels: round tyre, rim barrel and face, hub, five spokes rotating with travel, brake caliper ----
    for(side in listOf(-1f,1f)) for(front in listOf(true,false)) {
        val z=if(front) 1.37f else -1.37f
        val w0=side*.88f
        band(w0,.335f,z,.335f,.135f,0x0a0b0e,MAT_RUBBER,sides=14)
        band(w0+side*.126f,.335f,z,.238f,.016f,shade(st.rim,.5f),MAT_CHROME,sides=12)
        band(w0+side*.142f,.335f,z,.212f,.012f,st.rim,MAT_CHROME,sides=12)
        band(w0+side*.15f,.335f,z,.062f,.022f,st.rim,MAT_CHROME,sides=8)
        for(k in 0..4) {
            val ang=spin+k*1.25664f
            part(w0+side*.155f,.335f+cos(ang)*.116f,z+sin(ang)*.116f,.028f,.24f,.05f,st.rim,mat=MAT_CHROME,angle=ang,lean=false)
        }
        part(w0+side*.12f,.335f+.13f,z+(if(front) .1f else -.1f),.06f,.125f,.13f,st.caliper,mat=MAT_GLOSS,lean=false)
    }

    // ---- Floor, side skirts, splitter, diffuser ----
    part(0f,.145f,0f,1.76f,.07f,3.96f,C_INK,mat=MAT_RUBBER,lean=false)
    for(side in listOf(-1f,1f)) {
        part(side*.9f,.185f,0f,.07f,.1f,2.0f,trim,mat=MAT_RUBBER,lean=false)
        part(side*.925f,.15f,0f,.04f,.035f,1.86f,accent,mat=MAT_GLOSS,glow=.15f,lean=false)
    }
    part(0f,.13f,1.88f,1.86f,.045f,.44f,trim,mat=MAT_RUBBER,lean=false)
    part(0f,.155f,2.085f,1.42f,.032f,.09f,accent,mat=MAT_GLOSS,glow=.15f,lean=false)
    for(side in listOf(-1f,1f)) part(side*.945f,.2f,1.97f,.045f,.17f,.4f,trim,mat=MAT_RUBBER,lean=false)
    part(0f,.25f,-1.9f,1.72f,.26f,.36f,trim,mat=MAT_RUBBER,lean=false)
    for(k in -2..2) part(k*.33f,.2f,-2.07f,.045f,.2f,.3f,trim,mat=MAT_RUBBER,lean=false)

    // ---- Nose, bumper, intakes, hood and stripes ----
    part(0f,.44f,1.5f,1.8f,.32f,.94f,paint)
    part(0f,.3f,1.74f,1.74f,.15f,.5f,paint)
    part(0f,.575f,1.58f,1.66f,.11f,.78f,paint,angle=-.115f)
    part(0f,.615f,1.33f,1.56f,.06f,.9f,paint,angle=-.085f)
    part(0f,.2f,2.03f,1.3f,.05f,.12f,trim,mat=MAT_RUBBER,lean=false)
    part(0f,.34f,1.96f,.56f,.15f,.05f,C_INK,mat=MAT_RUBBER)
    for(side in listOf(-1f,1f)) {
        part(side*.64f,.37f,1.945f,.44f,.23f,.07f,C_INK,mat=MAT_RUBBER)
        for(k in 0..1) part(side*.64f,.325f+k*.085f,1.978f,.42f,.026f,.05f,trim,mat=MAT_RUBBER)
        part(side*.87f,.44f,1.86f,.09f,.13f,.36f,paint)
        part(side*.9f,.565f,1.82f,.1f,.035f,.3f,accent,mat=MAT_GLOSS,glow=.12f,angle=-.12f)
        part(side*.38f,.66f,1.12f,.03f,.022f,.88f,low,mat=MAT_GLOSS,angle=-.085f)
        for(k in 0..2) part(side*.6f,.685f-k*.012f,1.36f-k*.09f,.2f,.02f,.06f,trim,mat=MAT_RUBBER,angle=-.085f)
        // Swept headlight pods: dark housing, LED blade, projector, bumper DRL.
        part(side*.63f,.575f,1.9f,.42f,.1f,.2f,C_INK,mat=MAT_RUBBER,turn=-side*.28f)
        part(side*.6f,.59f,1.925f,.36f,.045f,.09f,C_HEAD,mat=MAT_RUBBER,glow=3.0f,turn=-side*.28f)
        part(side*.72f,.608f,1.87f,.2f,.03f,.14f,C_DRL,mat=MAT_RUBBER,glow=2.2f,turn=-side*.3f)
        part(side*.5f,.475f,1.985f,.13f,.045f,.05f,accent,mat=MAT_GLOSS,glow=.8f,lean=false)
    }
    if(st.stripe==1) for(side in listOf(-1f,1f)) {
        part(side*.21f,.655f,1.28f,.19f,.022f,.86f,accent,mat=MAT_GLOSS,angle=-.085f)
        part(side*.21f,.57f,1.8f,.19f,.022f,.34f,accent,mat=MAT_GLOSS,angle=-.115f)
    } else if(st.stripe==2) {
        part(0f,.66f,1.28f,.34f,.024f,.86f,accent,mat=MAT_GLOSS,angle=-.085f)
        part(0f,.575f,1.8f,.34f,.024f,.34f,accent,mat=MAT_GLOSS,angle=-.115f)
    }

    // ---- Fenders, wheel-arch lips and mid body ----
    for(side in listOf(-1f,1f)) {
        part(side*.86f,.51f,1.42f,.22f,.26f,.78f,paint)                 // front fender top
        part(side*.88f,.6f,1.05f,.2f,.07f,.6f,paint,angle=-.085f)       // fender crease to hood
        part(side*.9f,.51f,-1.32f,.24f,.36f,1.12f,paint)                // rear haunch
        part(side*.88f,.86f,-1.05f,.2f,.07f,.9f,paint,angle=.08f)       // rear shoulder
        part(side*.86f,.46f,-.1f,.18f,.3f,1.75f,paint)                  // door
        part(side*.955f,.52f,-.12f,.016f,.05f,1.3f,low,mat=MAT_GLOSS)   // door crease
        part(side*.945f,.7f,-.5f,.03f,.035f,.22f,accent,mat=MAT_CHROME) // door handle
        for(zc in listOf(1.37f,-1.37f)) {
            part(side*.915f,.745f,zc,.13f,.05f,.46f,paint)              // arch lip top
            part(side*.915f,.615f,zc+.335f,.13f,.05f,.34f,paint,angle=.95f)
            part(side*.915f,.615f,zc-.335f,.13f,.05f,.34f,paint,angle=-.95f)
        }
        if(st.intake) {
            part(side*.965f,.55f,-.78f,.07f,.3f,.46f,C_INK,mat=MAT_RUBBER)
            for(k in 0..1) part(side*.975f,.5f+k*.1f,-.78f,.06f,.028f,.44f,trim,mat=MAT_RUBBER)
        } else {
            part(side*.955f,.56f,-.78f,.05f,.2f,.5f,low,mat=MAT_GLOSS)
        }
        if(st.stripe==3) part(side*.945f,.3f,.1f,.03f,.08f,2.0f,accent,mat=MAT_GLOSS,glow=.1f,lean=false)
        // Mirror: stalk plus housing with a small accent cap.
        part(side*1.0f,.82f,.62f,.16f,.07f,.11f,paint,turn=side*.2f)
        part(side*.93f,.79f,.62f,.07f,.03f,.06f,trim,mat=MAT_RUBBER)
        part(side*1.04f,.83f,.66f,.05f,.03f,.06f,accent,mat=MAT_GLOSS,glow=.1f,turn=side*.2f)
    }
    part(0f,.45f,-.04f,1.78f,.42f,2.1f,paint)                            // door / sill core

    // ---- Greenhouse: raked windscreen, side glass, roof, rear quarter glass ----
    part(0f,.79f,.62f,1.4f,.4f,.1f,0x0d1218,mat=MAT_GLASS,angle=-.62f)   // windscreen
    for(side in listOf(-1f,1f)) {
        part(side*.72f,.8f,.6f,.07f,.44f,.12f,paint,angle=-.6f)          // A-pillar
        part(side*.68f,.9f,.08f,.05f,.3f,1.18f,0x0d1218,mat=MAT_GLASS)   // side glass
        part(side*.72f,.77f,-.56f,.06f,.26f,.5f,0x0d1218,mat=MAT_GLASS,angle=.36f) // quarter glass
        part(side*.74f,1.03f,.36f,.06f,.05f,.9f,st.roof,mat=MAT_PAINT)   // roof rail
        part(side*.71f,.72f,.02f,.05f,.08f,.14f,low,mat=MAT_PAINT)       // B-pillar base
    }
    part(0f,1.055f,-.04f,1.34f,.07f,.96f,st.roof,mat=MAT_GLASS)          // roof panel
    part(0f,.97f,-.1f,1.3f,.04f,.8f,shade(paint,.8f),mat=MAT_PAINT)      // roof inner
    if(st.stripe==1) for(side in listOf(-1f,1f)) part(side*.21f,1.095f,-.04f,.19f,.02f,.96f,accent,mat=MAT_GLOSS)
    else if(st.stripe==2) part(0f,1.095f,-.04f,.34f,.022f,.96f,accent,mat=MAT_GLOSS)
    part(0f,1.1f,-.52f,.09f,.09f,.3f,trim,mat=MAT_RUBBER)                // shark fin

    // ---- Engine cover and louvres ----
    part(0f,.985f,-.74f,1.18f,.06f,.72f,0x10151c,mat=MAT_GLASS,angle=.32f)
    for(k in 0..3) part(0f,.9f+k*.038f,-.98f-k*.125f,.86f,.035f,.075f,trim,mat=MAT_RUBBER,angle=.32f)
    for(side in listOf(-1f,1f)) part(side*.5f,.9f,-.5f,.16f,.06f,.6f,shade(paint,.72f),mat=MAT_PAINT,angle=.28f)
    if(st.scoop) {
        part(0f,1.1f,-.22f,.34f,.12f,.56f,paint,turn=0f)
        part(0f,1.13f,-.02f,.28f,.07f,.1f,C_INK,mat=MAT_RUBBER)
        part(0f,1.11f,-.5f,.3f,.05f,.12f,trim,mat=MAT_RUBBER)
    }

    // ---- Rear deck, wing, tail lamps, grille, exhausts ----
    part(0f,.61f,-1.52f,1.8f,.14f,.74f,paint)
    part(0f,.69f,-1.82f,1.62f,.05f,.3f,shade(paint,.8f),mat=MAT_PAINT,angle=.1f)
    when(st.wing) {
        1 -> {
            part(0f,.8f,-1.94f,1.6f,.06f,.22f,paint,angle=.16f)
            part(0f,.835f,-2.04f,1.6f,.035f,.06f,accent,mat=MAT_GLOSS,glow=.12f,angle=.16f)
        }
        else -> {
            val top=if(st.wing==3) 1.19f else 1.06f
            val span=if(st.wing==3) 1.94f else 1.78f
            val plane=if(st.wing==3) trim else paint
            for(side in listOf(-1f,1f)) {
                part(side*.46f,(top+.66f)/2f,-1.8f,.065f,top-.66f,.2f,trim,mat=MAT_CHROME,angle=-.3f)   // swan-neck upright
                part(side*.46f,top+.02f,-1.9f,.075f,.08f,.32f,trim,mat=MAT_RUBBER)                      // upright top hook
                part(side*(span/2f),top+.06f,-1.9f,.045f,.24f,.52f,accent,mat=MAT_GLOSS,glow=.12f)      // endplate
                part(side*(span/2f-.03f),top+.04f,-1.88f,.02f,.16f,.4f,trim,mat=MAT_RUBBER)
            }
            part(0f,top,-1.88f,span,.055f,.44f,plane,mat=MAT_PAINT,angle=-.08f)
            part(0f,top+.055f,-2.075f,span,.04f,.08f,accent,mat=MAT_GLOSS,glow=.2f,angle=.25f)          // gurney flap
            part(0f,top-.01f,-1.86f,.3f,.02f,.3f,accent,mat=MAT_GLOSS,glow=.9f)                         // third brake light
        }
    }
    // Full-width tail light bar, bright lamp blocks and reverse light.
    part(0f,.71f,-2.085f,1.62f,.055f,.05f,C_TAIL,mat=MAT_RUBBER,glow=2.4f,lean=false)
    for(side in listOf(-1f,1f)) {
        part(side*.62f,.7f,-2.095f,.34f,.115f,.055f,C_TAIL,mat=MAT_RUBBER,glow=3.2f,lean=false)
        for(k in 0..1) part(side*(.55f+k*.11f),.7f,-2.12f,.05f,.09f,.035f,shade(C_TAIL,.7f),mat=MAT_RUBBER,glow=1.4f,lean=false)
        part(side*.24f,.74f,-2.1f,.2f,.035f,.04f,C_TAIL,mat=MAT_RUBBER,glow=2.0f,lean=false)
        part(side*.2f,.6f,-2.105f,.16f,.04f,.04f,0xfff0d0,mat=MAT_RUBBER,glow=1.2f,lean=false)
        part(side*.66f,.62f,-2.09f,.3f,.035f,.05f,trim,mat=MAT_RUBBER,lean=false)
    }
    // Rear grille slats between the lamps.
    for(k in 0..3) part(0f,.62f+k*.042f,-2.1f,.52f,.022f,.04f,trim,mat=MAT_RUBBER,lean=false)
    // Quad exhaust tips with dark cores.
    for(side in listOf(-1f,1f)) for(k in 0..1) {
        val ex=side*(.28f+k*.2f)
        band(ex,.34f,-2.07f,.062f,.1f,0x9a9fa8,MAT_CHROME,sides=10,glow=.08f)
        band(ex,.34f,-2.125f,.046f,.03f,0x07080a,MAT_RUBBER,sides=10)
    }
}

// Cockpit view. The cockpit camera sits at local (y .97, z .16) with a 63 degree vertical field of view,
// so every part here is placed to land where a driver would see it: dash top in the lower third, lit
// instrument binnacle just below the horizon behind a round steering wheel, roof edge and mirror only
// at the very top, bonnet visible past the dash and door mirrors at the outer edges. Trim carries a
// little self-illumination so the cabin stays readable under the night sky between floodlights.
internal fun Mesh.kartInterior(e:Explorer,st:CarStyle) {
    val a=e.yaw
    val cs=cos(a);val sn=sin(a)
    val px=e.pos.x;val pz=e.pos.z
    val soft=0x3a4150      // leatherette dash top / door caps
    val mid=0x2c313d       // dash face, hub, console
    val trim=0x252932      // wheel rim, pillars, header
    fun part(x:Float,y:Float,z:Float,w:Float,h:Float,d:Float,c:Int,mat:Int=MAT_RUBBER,glow:Float=0f,
             turn:Float=0f,angle:Float=0f) {
        rbox(px+cs*x+sn*z,y,pz-sn*x+cs*z,w,h,d,c,glow,a+turn,angle,mat)
    }
    // ---- Dashboard: body, padded top, accent stitch line and raised binnacle plinth ----
    part(0f,.79f,.66f,1.5f,.14f,.5f,mid,glow=.12f)                       // main dash mass
    part(0f,.875f,.65f,1.46f,.03f,.5f,soft,glow=.2f,angle=.05f)          // padded top surface
    part(0f,.866f,.415f,1.46f,.014f,.025f,st.accent,MAT_GLOSS,glow=.45f) // stitched accent lip facing the driver
    part(0f,.888f,.64f,1.32f,.05f,.36f,mid,glow=.12f)                    // binnacle plinth
    for(side in listOf(-1f,1f)) {
        part(side*.6f,.885f,.44f,.04f,.012f,.36f,0x4a5263,glow=.15f)     // defrost vent slats
        part(side*.45f,.9f,.62f,.16f,.012f,.05f,0x343a47,glow=.15f)      // speaker grilles
    }
    // ---- Instrument binnacle: cowl, lit screen, white speed / rev bars, amber warning strip ----
    part(0f,.94f,.615f,.38f,.03f,.3f,trim,glow=.1f,angle=.12f)           // hood over the dials
    part(0f,.908f,.63f,.34f,.085f,.02f,0x0a2434,MAT_GLOSS,glow=.95f)     // screen glass
    part(0f,.908f,.618f,.36f,.1f,.006f,0x12161d,glow=.08f)               // bezel
    part(0f,.908f,.612f,.32f,.07f,.008f,0x0a2434,MAT_GLOSS,glow=.95f)    // screen face
    part(-.105f,.928f,.605f,.092f,.016f,.012f,0xffe8be,glow=2.1f)         // speed bar 1
    part(-.105f,.905f,.605f,.05f,.014f,.012f,0xffb347,glow=1.7f)          // shift-light strip (left)
    part(.105f,.928f,.605f,.092f,.016f,.012f,0xffe8be,glow=2.1f)          // rev bar
    part(.105f,.905f,.605f,.06f,.014f,.012f,0xffe8be,glow=1.5f)           // temperature bar
    part(-.14f,.877f,.605f,.02f,.012f,.012f,0x42f08a,glow=1.6f)           // ready / status led
    part(.14f,.877f,.605f,.02f,.012f,.012f,0xff5a4a,glow=1.4f)            // oil / brake led
    part(0f,.925f,.605f,.05f,.036f,.012f,0xffe6a6,glow=1.7f)              // centre gear / speed digits block
    part(0f,.902f,.603f,.044f,.012f,.012f,0xffefde,glow=1.1f)
    part(-.031f,.905f,.603f,.006f,.058f,.014f,0x061018,glow=0f)           // bezel dividers
    part(.031f,.905f,.603f,.006f,.058f,.014f,0x061018,glow=0f)
    // ---- Steering wheel: ring rim (drum), hub, three spokes, accent top marker, column ----
    val cy=.79f;val cz=.49f;val rr=.155f
    val tilt=.36f
    drum(px+cs*0f+sn*cz,cy,pz-sn*0f+cs*cz,rr,.112f,.024f,0x30353f,glow=.22f,yaw=a,mat=MAT_RUBBER,sides=18,tilt=tilt)
    part(0f,cy,cz-.03f,.125f,.085f,.05f,mid,glow=.14f)                   // hub
    part(0f,cy,cz-.058f,.05f,.05f,.012f,0x59616f,MAT_CHROME,glow=.12f)   // horn cap
    part(-.09f,cy,cz-.018f,.085f,.036f,.03f,trim,glow=.12f)              // left spoke
    part(.09f,cy,cz-.018f,.085f,.036f,.03f,trim,glow=.12f)               // right spoke
    part(0f,cy-.09f,cz-.008f,.034f,.075f,.03f,trim,glow=.12f)            // lower spoke
    part(0f,cy+.132f*cos(tilt)+(rr-.112f)*.2f,cz+.132f*sin(tilt)-.03f,.034f,.034f,.02f,st.caliper,glow=1.3f) // centre marker
    part(-.07f,cy+.03f,cz-.036f,.022f,.022f,.012f,st.accent,MAT_GLOSS,glow=.8f)  // thumb buttons
    part(.07f,cy+.03f,cz-.036f,.022f,.022f,.012f,st.accent,MAT_GLOSS,glow=.8f)
    part(0f,cy-.02f,cz+.1f,.06f,.06f,.16f,trim,glow=.08f,angle=-tilt)    // steering column
    // Column stalks either side of the wheel.
    for(side in listOf(-1f,1f)) {
        part(side*.2f,.82f,.46f,.03f,.03f,.15f,trim,glow=.1f,turn=side*.25f)
        part(side*.255f,.832f,.41f,.036f,.036f,.09f,soft,glow=.14f)
    }
    // ---- Centre tunnel and console seen at the bottom between the seats ----
    part(0f,.6f,.34f,.26f,.22f,.6f,mid,glow=.1f)
    part(0f,.715f,.3f,.16f,.04f,.22f,soft,glow=.16f)
    for(k in 0..2) part(0f,.74f,.24f-k*.07f,.11f,.03f,.035f,0x4a5263,glow=.2f)
    part(0f,.725f,.1f,.12f,.05f,.16f,st.accent,MAT_GLOSS,glow=.4f)
    // ---- A-pillars, roof header, visors, headliner edge ----
    for(side in listOf(-1f,1f)) {
        part(side*.66f,1.14f,.62f,.065f,.82f,.11f,soft,glow=.14f,angle=-.6f)      // A-pillar
        part(side*.3f,1.465f,.44f,.28f,.028f,.12f,soft,glow=.12f)               // sun visor
        part(side*.72f,.86f,-.2f,.06f,.06f,1.3f,trim,glow=.08f)
    }
    part(0f,1.472f,.43f,1.42f,.03f,.12f,trim,glow=.1f)                          // header rail at the top edge
    part(0f,1.465f,.38f,.9f,.045f,.06f,0x1a1d24,glow=.06f)                      // headliner lip
    // ---- Rear-view mirror hanging from the header (small, top centre) ----
    part(0f,1.435f,.42f,.05f,.035f,.035f,trim,glow=.08f)                        // stalk
    part(0f,1.405f,.435f,.2f,.048f,.036f,trim,glow=.14f)                        // housing
    part(0f,1.405f,.414f,.18f,.036f,.01f,0x33445e,MAT_GLASS,glow=.25f)          // glass
    // ---- Cowl, bonnet and wipers seen through the windscreen past the dash ----
    part(0f,.895f,.9f,1.46f,.05f,.1f,mid,glow=.1f)
    part(0f,.845f,1.0f,1.5f,.045f,.36f,st.paint,mat=MAT_PAINT,angle=-.05f)
    for(side in listOf(-1f,1f)) {
        part(side*.72f,.9f,1.06f,.07f,.05f,.16f,st.paint,mat=MAT_PAINT)
        part(side*.34f,.918f,.925f,.42f,.012f,.02f,0x15181e,glow=.04f,turn=-side*.1f) // wiper blades
    }
    if(st.stripe==1) for(side in listOf(-1f,1f)) part(side*.2f,.872f,.98f,.18f,.012f,.4f,st.accent,MAT_GLOSS,glow=.3f,angle=-.05f)
    else if(st.stripe==2) part(0f,.872f,.98f,.32f,.012f,.4f,st.accent,MAT_GLOSS,glow=.3f,angle=-.05f)
    // ---- Door mirrors outside the glass at the frame edges ----
    for(side in listOf(-1f,1f)) {
        part(side*1.0f,.86f,.62f,.17f,.08f,.12f,st.paint,mat=MAT_PAINT,turn=side*.2f)
        part(side*1.0f,.86f,.555f,.14f,.06f,.014f,0x2c3e58,mat=MAT_GLASS,glow=.25f,turn=side*.2f)
    }
}
