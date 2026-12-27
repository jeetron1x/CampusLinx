package com.campuslinx.unofficial.arena

// Centers of the four painted endpoints of each starting box in stadium/bowl.bin.
// The imported playing surface is pitched one degree about X.
internal object ArenaFloor {
    const val CENTER_X=(.37097f+.85484f)/2f
    const val CENTER_Z=(-.111795f+.135905f)/2f
    const val MARK_Y=(-.005967f-.010292f)/2f
    const val PITCH=1f
    const val RING_Y=MARK_Y+.0006f
    const val FOOT_Y=RING_Y+.00025f
    const val STRIKE_TRAVEL=CENTER_X*2f-.31f
}
