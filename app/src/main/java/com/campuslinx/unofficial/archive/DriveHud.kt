package com.campuslinx.unofficial.archive

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import kotlin.math.*

private val snow=Color.White
private val dash=Color(0xffffb854)
private val smoke=Color(0x99000000)

@Composable private fun DialText(value:String,sp:Int,mod:Modifier=Modifier,color:Color=snow) {
    Text(value,modifier=mod,color=color,fontSize=sp.sp,fontWeight=FontWeight.SemiBold,
        style=androidx.compose.ui.text.TextStyle(shadow=Shadow(Color.Black,Offset(0f,2f),6f)))
}

@Composable internal fun BoxScope.DriveHud(scene:Scene,me:Explorer,steer:Float,onSteer:(Pos)->Unit) {
    val w=scene.work!!
    val score=w.street?.scores?.get(me.id)
    Box(Modifier.fillMaxWidth().height(103.dp).background(Brush.verticalGradient(listOf(smoke,Color.Transparent))))
    if(score==null) Column(Modifier.align(Alignment.TopStart).padding(start=9.dp,top=6.dp)) {
        val r=w.race
        DialText("AFTER HOURS    /    CIRCUIT",10)
        DialText("P${r.position(me.id,scene.players)}   ·   Lap ${me.displayLap()} / $LAPS",19)
        DialText("Lap %.2f s    ·    %d hits".format(r.currentLapTime(me.id,max(0f,w.timer)),r.hits[me.id]),12)
        if(r.bestLap[me.id]>0f) DialText("Best %.2f s    ·    Last %.2f s".format(r.bestLap[me.id],r.lastLap[me.id]),11)
    } else Column(Modifier.align(Alignment.TopStart).padding(start=9.dp,top=6.dp)) {
        DialText("AFTER HOURS    /    EXPRESSWAY",10)
        Row(verticalAlignment=Alignment.CenterVertically) {
            DialText("◇",18,color=dash)
            DialText("  ${score.points} pts    ${score.combo}×",20)
            DialText("     ${score.passes} passes",12)
        }
        Canvas(Modifier.width(165.dp).height(2.dp)) {
            drawRect(snow.copy(alpha=.32f))
            if(score.combo>0) drawRect(dash,size=size.copy(width=size.width*((score.until-w.timer)/PASS_WINDOW).coerceIn(0f,1f)))
        }
        if(scene.players.size>1) DialText(w.street.ranking(scene.players).joinToString("   ") {
            "P${it.id+1}  ${w.street.scores[it.id].points}" },12)
    }
    if(score!=null) Box(Modifier.align(Alignment.BottomStart).size(114.dp).padding(3.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val r=size.width/2
            drawCircle(smoke)
            val clip=Path().apply { addOval(Rect(center,r)) }
            clipPath(clip) {
                val x=center.x-me.pos.x*r*.058f
                val y=r*1.44f
                for(lane in -2..2) {
                    val lx=x+lane*3.6f*r*.058f
                    drawLine(if(abs(lane)==2) snow.copy(alpha=.6f) else snow.copy(alpha=.18f),
                        Offset(lx,0f),Offset(lx,size.height),if(abs(lane)==2) 3f else 1.5f)
                }
                drawLine(dash,Offset(center.x,0f),Offset(center.x,y),2.dp.toPx())
                trafficAt(w.seed,w.timer,me.travel,85f) { tx,dz,_,model ->
                    val len=max(.07f,fleetLength[model]*.018f)*r
                    drawRoundRect(snow,Offset(x+tx*r*.058f-r*.038f,y-dz*r*.018f-len*.5f),
                        Size(.076f*r,len),CornerRadius(3f))
                }
                scene.players.filter { it.id!=me.id }.forEach {
                    drawCircle(dash,r*.071f,Offset(x+it.pos.x*r*.058f,y-(it.travel-me.travel)*r*.018f))
                }
                val pointer=Path().apply {
                    moveTo(r,y-.23f*r);lineTo(r+.14f*r,y+.12f*r);lineTo(r,y+.06f*r)
                    lineTo(r-.14f*r,y+.12f*r);close()
                }
                drawPath(pointer,Color.Black,style=Stroke(5f))
                drawPath(pointer,snow)
            }
            drawCircle(snow.copy(alpha=.56f),style=Stroke(1.dp.toPx()))
            if(abs(steer)>.01f) drawArc(dash,270f,steer*84f,false,style=Stroke(4.dp.toPx()))
        }
    }
    // The touch origin follows a long drag, so changing direction doesn't require lifting a thumb.
    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(.43f).fillMaxHeight(.69f)
        .semantics { contentDescription="Steer" }.pointerInput(Unit) {
            awaitEachGesture {
                val down=awaitFirstDown()
                var origin=down.position.x
                val radius=52.dp.toPx()
                try {
                    while(true) {
                        val touch=awaitPointerEvent().changes.firstOrNull { it.id==down.id } ?: break
                        if(!touch.pressed) break
                        val x=touch.position.x
                        origin=origin.coerceIn(x-radius,x+radius)
                        val t=(x-origin)/radius
                        onSteer(Pos(sign(t)*((abs(t)-.035f)/.965f).coerceIn(0f,1f),0f))
                        touch.consume()
                    }
                } finally { onSteer(Pos()) }
            }
        })
    Box(Modifier.align(Alignment.BottomEnd).size(119.dp).padding(3.dp),contentAlignment=Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r=size.width/2
            drawCircle(Brush.radialGradient(listOf(Color(0x44000000),smoke)))
            val rev=gearRev(me.pace)
            for(i in 0..64) rotate(138f+i*4.125f) {
                drawLine(if(i>56) Color(0xffff6039) else snow.copy(alpha=if(i/64f<=rev) .98f else .49f),
                    Offset(r*1.95f,r),Offset(r*(if(i%8==0)1.81f else 1.9f),r),if(i%8==0) 2.dp.toPx() else 1f)
            }
            rotate(138f+264f*rev) { drawLine(dash,Offset(r*1.74f,r),Offset(r*2f,r),2.4.dp.toPx()) }
            drawArc(snow.copy(alpha=.54f),138f,264f,false,style=Stroke(1.dp.toPx()))
            if(score!=null) drawArc(dash,54f,72f*score.charge,false,style=Stroke(3.dp.toPx()))
        }
        DialText(if(me.pace<.1f) "N" else gear(me.pace).toString(),13,Modifier.offset(y=(-25).dp))
        DialText(me.speedKmh().toString(),32)
        DialText("KM/H",10,Modifier.offset(y=26.dp))
    }
}

// Either direction reaches the front of the car within one thumb sweep.
internal fun orbitAngle(start:Float,delta:Float,rear:Boolean):Float {
    val base=if(rear) PI.toFloat() else 0f
    return (start+delta*PI.toFloat()/.31f).coerceIn(base-PI.toFloat(),base+PI.toFloat())
}
