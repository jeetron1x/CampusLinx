package com.campuslinx.unofficial.archive

import kotlin.math.*

// Each robot follows an overhead rail. Their clocks share one arithmetic sequence,
// except for a single corrupted reading which changes between investigations.
internal val echoFloor=Floor(listOf(Station(0f,16.1f,"Clock dock")),false,echo=true)
internal val railNames=listOf("A","B","C","D")
internal fun Work.drone(i:Int)=Pos(sin(timer*.62f+i*2.2f)*2.27f,4f+i*3f)
internal val Work.interval get()=if(sequence==0) 3 else 5
internal val Work.reference get()=seed+1+sequence
internal val Work.suspect get()=(seed+sequence*3)%4
internal fun Work.reading(i:Int)=reference+interval*(i+1)+if(i==suspect) 1+seed%2 else 0
internal fun Work.scanned(i:Int)=progress and (1 shl i)!=0
internal fun Work.logLine()=railNames.indices.joinToString("  ") { i ->
    railNames[i]+if(scanned(i)) reading(i).toString() else "–"
}
internal fun Work.diagnosis(id:Int)=when {
    notice>0 -> "Wrong unit  ·  rescan"
    hands[id]!=0 -> "Take core to dock"
    hands.any { it!=0 } -> "Escort P${hands.indexOf(1)+1} to dock"
    progress==15 -> "Isolate the outlier"
    else -> "Scan   ${progress.countOneBits()} / 4"
}
internal fun Work.closest(e:Explorer,unread:Boolean):Int=railNames.indices
    .filter { !unread || !scanned(it) }.minByOrNull { (drone(it)-e.pos).length() } ?: -1
internal fun Work.echoGoal(e:Explorer):Pos {
    if(hands.any { it>0 }) return echoFloor.stations[0].front
    val i=closest(e,progress!=15)
    return drone(i)
}
internal fun Work.echoPrompt(e:Explorer):String? {
    if(hands.any { it>0 }) return if(hands[e.id]>0 && near(e,true)==0) "Restore clock" else null
    val i=closest(e,false)
    if((drone(i)-e.pos).length()>1.95f || !floor.visible(e.pos,drone(i),true)) return null
    return when {
        progress==15 -> "Isolate "+railNames[i]
        !scanned(i) -> "Scan "+railNames[i]
        else -> null
    }
}
internal fun Work.investigate(e:Explorer):Work {
    if(hands[e.id]!=0) return carry(e.id,0).copy(progress=0,sequence=sequence+1)
    val i=closest(e,false)
    if(progress!=15) return copy(progress=progress or (1 shl i),notice=0f)
    if(i!=suspect) return copy(progress=0,notice=2f)
    return carry(e.id,1)
}
