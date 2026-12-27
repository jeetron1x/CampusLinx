package com.campuslinx.unofficial.physics

import kotlin.math.*

// The demonstration feeds the same movement axes and button counters as a player.
// No transforms, collision filters or object states are overridden by the replay.
internal class LabDemo {
    private var use=0
    private var toss=0
    private var dash=0
    fun action(tick:Int,p:Body):Touch {
        val n=tick
        fun walk(x:Float,z:Float):Touch {
            val dx=x-p.x;val dz=z-p.z
            val mag=max(.48f,hypot(dx,dz))
            return Touch(dx/mag,dz/mag,use,toss,dash)
        }
        if(n in listOf(32,141,269,477,589,762,943)) use++
        if(n==316) toss++
        if(n==1116) dash++
        return when(n) {
            in 63..127 -> walk(-4.85f,.07f)
            in 186..222 -> walk(-4.85f,-2.43f)
            in 223..261 -> walk(-2.62f,-2.43f)
            in 376..451 -> walk(1.04f,-1.09f)
            in 530..581 -> walk(1.02f,1.18f)
            in 645..684 -> walk(1f,2.17f)
            in 685..746 -> walk(2.74f,2.08f)
            in 839..928 -> walk(5.18f,1.04f)
            in 1010..1070 -> walk(5.15f,3.42f)
            in 1107..1126 -> Touch(0f,1f,use,toss,dash)
            else -> Touch(use=use,toss=toss,dash=dash)
        }
    }
    fun caption(n:Int)=when {
        n<141 -> "01    Lift and carry"
        n<220 -> "02    Drop and stack"
        n<380 -> "03    Throw at the crate"
        n<630 -> "04    Swing the door"
        n<848 -> "05    Pull the drawer"
        n<1050 -> "06    Swing the lamp"
        else -> "07    Impact and recovery"
    }
}
internal class LabSession(val demo:Boolean=false) {
    val world=PhysicsWorld()
    val script=LabDemo()
    private var accumulator=0.0
    var current=world.snapshot()
        private set
    private var previous:LabFrame?=null
    fun advance(seconds:Double,commands:List<Touch>):LabFrame {
        accumulator+=seconds.coerceIn(0.0,.25)*60
        while(accumulator>=1.0) {
            previous=current
            world.step(if(demo) listOf(script.action(world.tick,world.bodies[0])) else commands)
            current=world.snapshot()
            accumulator-=1.0
        }
        return current.between(previous,accumulator.toFloat())
    }
}
