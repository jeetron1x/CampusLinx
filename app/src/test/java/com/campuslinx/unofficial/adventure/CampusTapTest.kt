package com.campuslinx.unofficial.adventure

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.min

class CampusTapTest {
    private val campus=Campus(java.io.File("src/main/assets/iter.txt").readText())
    @Test fun everyGameHasAVisibleTapTargetInWorldAndOverview() {
        assertEquals(16,campus.doors.size)
        assertTrue(campus.doors.keys.any {it.title=="Basketball"})
        for((f,marker) in campus.doors) {
            assertSame(f.title,f,campus.gameAt(marker.u,marker.v-3f))
            val center=f.center
            val at=sequence {
                yield(center)
                for(x in f.minX.toInt()..f.maxX.toInt()) for(y in f.minY.toInt()..f.maxY.toInt())
                    yield(Point(x.toFloat(),y.toFloat()))
            }.first { f.contains(it) && campus.gameAt(it.u,it.v-f.height)==f }
            for((w,h) in listOf(1032f to 630f,740f to 950f)) {
                val scale=min(w/630,h/504)
                val x=(w-630*scale)*.5f+(at.u-WEST-55)*scale
                val y=(h-504*scale)*.5f+(at.v-f.height-NORTH-25)*scale
                assertTrue(f.title,x in 0f..w && y in 0f..h)
                assertSame(f.title,f,campus.chartGame(x,y,w,h))
            }
        }
    }
    @Test fun sportsBlockRoofAndFrontWallLaunchWithoutWalking() {
        val f=campus.buildings.single { it.title=="S-Block" }
        val front=(f.vertices[0]+f.vertices[1])*.5f
        assertSame(f,campus.gameAt(f.center.u,f.center.v-f.height))
        assertSame(f,campus.gameAt(front.u,front.v-f.height/2))
        assertNull(campus.gameAt(lake.u,lake.v))
        assertNull(campus.chartGame(0f,0f,1000f,700f))
    }
}
