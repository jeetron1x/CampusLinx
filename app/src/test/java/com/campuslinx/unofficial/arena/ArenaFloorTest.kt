package com.campuslinx.unofficial.arena

import java.io.DataInputStream
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class ArenaFloorTest {
    @Test fun bothFightersStartOnTheCenterOfTheirPaintedBox() {
        val marks=mutableListOf<FloatArray>()
        DataInputStream(File("src/main/assets/stadium/bowl.bin").inputStream().buffered()).use { src ->
            while(src.available()>0) {
                val texture=src.readInt()
                val count=src.readInt()
                if(texture==26)repeat(count) {
                    val xyzuv=FloatArray(5){Float.fromBits(Integer.reverseBytes(src.readInt()))}
                    if(abs(xyzuv[2])<.17f)marks.add(xyzuv)
                } else assertEquals(count*20,src.skipBytes(count*20))
            }
        }
        for(side in listOf(-1,1)){
            val box=marks.filter { it[0]*side>0 && abs(it[0])<1f }
            fun midpoint(k:Int)=(box.minOf {it[k]}+box.maxOf {it[k]})*.5f
            assertEquals(side*ArenaFloor.CENTER_X,midpoint(0),.0001f)
            assertEquals(ArenaFloor.CENTER_Z,midpoint(2),.0001f)
            for(p in box){
                val ground=ArenaFloor.MARK_Y-tan(ArenaFloor.PITCH*PI/180)*(p[2]-ArenaFloor.CENTER_Z)
                assertEquals(ground,p[1].toDouble(),.0001)
            }
            assertTrue(ArenaFloor.FOOT_Y-midpoint(1) in 0f..0.001f)
        }
    }
}
