package com.campuslinx.unofficial.court

import kotlin.math.*

internal data class Spot(val x:Float,val depth:Float,val target:Float,val offset:Float) {
    val distance=hypot(x,depth)
    val rightX=depth/distance
    val rightZ=x/distance
}

internal val spots=listOf(
    Spot(0f,4.6f,.50f,0f),Spot(0f,5.1f,.57f,0f),
    Spot(-2.4f,4.6f,.60f,.22f),Spot(2.4f,4.6f,.60f,-.22f),
    Spot(-3.4f,4.9f,.68f,-.33f),Spot(3.4f,4.9f,.68f,.33f),
    Spot(-1.3f,6.5f,.76f,.42f),Spot(0f,7.1f,.83f,-.45f)
)

internal const val RIM_Y=3.05f
internal const val RIM_Z=8f
internal const val BOARD_Z=8.4f
internal const val RING=.245f
internal const val BALL=.119f
internal const val GOAL=5
private const val G=9.81f

internal data class Ball(val x:Float,val y:Float,val z:Float)
internal class Throw(val spot:Spot,val power:Float,val aim:Float) {
    // The release is slightly in front of the eye. Aim is lateral displacement
    // in the shooter's own frame. Power changes range, not the height of the rim.
    private val flight=.99f+.039f*spot.distance
    private val range=spot.distance-.46f+(power-spot.target)*1.85f
    var x=spot.x-.46f*spot.rightZ
        private set
    var y=2.06f
        private set
    var z=RIM_Z-spot.depth+.46f*spot.rightX
        private set
    private var vx=(aim*spot.rightX-range*spot.rightZ)/flight
    private var vz=(aim*spot.rightZ+range*spot.rightX)/flight
    private var vy=(RIM_Y-y)/flight+G*flight*.5f
    var age=0f
        private set
    var rim=false
        private set
    var board=false
        private set
    var scoredAt=-1f
        private set
    val scored get()=scoredAt>=0f
    var bounced=false
        private set
    val done get()=age>2.32f || (scored && age-scoredAt>.82f)
    val feedback get()=when {
        scored && board -> "Bank shot"
        scored && rim -> "Rim roll"
        scored -> "Swish"
        rim -> "Rim out"
        board -> "Off the glass"
        abs(aim)>.13f -> if(aim>0f) "Wide right" else "Wide left"
        power<spot.target -> "Short"
        else -> "Long"
    }
    fun step(seconds:Float) {
        var left=seconds
        while(left>0f && !done) {
            val dt=min(left,1f/240)
            left-=dt
            age+=dt
            val lastY=y
            x+=vx*dt;z+=vz*dt
            y+=vy*dt-G*dt*dt*.5f
            vy-=G*dt
            if(z+BALL>=BOARD_Z && vz>0 && abs(x)<.98f && y in 2.81f..4.09f) {
                board=true;z=BOARD_Z-BALL;vz*=-.71f;vx*=.91f;vy*=.94f
            }
            val r=hypot(x,z-RIM_Z)
            if(!scored && lastY>=RIM_Y && y<RIM_Y && r<RING-BALL-.012f) scoredAt=age
            // Resolve a sphere against the closest point on a tubular rim.
            val gap=hypot(r-RING,y-RIM_Y)
            if(gap<BALL+.012f && gap>.00001f && r>.00001f) {
                val nx=x/r*(r-RING)/gap
                val ny=(y-RIM_Y)/gap
                val nz=(z-RIM_Z)/r*(r-RING)/gap
                val overlap=BALL+.012f-gap
                x+=nx*overlap;y+=ny*overlap;z+=nz*overlap
                val normal=vx*nx+vy*ny+vz*nz
                if(normal<0f) {
                    rim=true
                    vx-=1.60f*normal*nx;vy-=1.60f*normal*ny;vz-=1.60f*normal*nz
                }
            }
            if(scored && y<RIM_Y && y>RIM_Y-.46f) {
                val drag=exp(-dt*17f)
                vx*=drag;vz*=drag
            }
            if(y<BALL && vy<0) {
                bounced=true;y=BALL;vy*=-.68f;vx*=.82f;vz*=.82f
            }
        }
    }
}

internal class Round(val duo:Boolean) {
    var results=emptyList<Boolean>()
        private set
    val finished get()=results.size==spots.size
    val won get()=finished && results.count { it }>=GOAL
    val spot get()=spots[results.size.coerceAtMost(spots.lastIndex)]
    val player get()=if(duo) results.size/2%2+1 else 1
    val score get()=results.count { it }
    fun record(shot:Throw) {
        require(!finished && spot==shot.spot && shot.done)
        results=results+shot.scored
    }
}
