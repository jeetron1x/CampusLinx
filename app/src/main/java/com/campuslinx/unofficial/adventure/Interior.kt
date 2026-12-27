package com.campuslinx.unofficial.adventure

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.semantics.*
import com.campuslinx.unofficial.rememberHaptics
import com.campuslinx.unofficial.ui.theme.CL
import kotlin.math.*

internal enum class Hall(val station:String) {
    LIBRARY("Archives"), CAFE("Counter"), LAB("Terminal"), THEATRE("Stage"),
    LOUNGE("Study desk"), OFFICE("Front desk"), COURT("Scoreboard"), CLASS("Lectern")
}
internal fun hallFor(name:String)=when {
    name.contains("Library") -> Hall.LIBRARY
    name.contains("Hostel") -> Hall.LOUNGE
    name=="Cafeteria" -> Hall.CAFE
    name=="Admin" -> Hall.OFFICE
    name=="Auditorium" -> Hall.THEATRE
    name=="S-Block" -> Hall.COURT
    name in listOf("Data Science","F-Block","D-block") -> Hall.LAB
    else -> Hall.CLASS
}

internal fun roomStep(p:Point,d:Point):Point {
    fun legal(a:Point)=a.x in 6f..94f && a.y in 26f..108f &&
        !((a.x in 7f..37f || a.x in 63f..93f) && (a.y in 36f..54f || a.y in 66f..84f))
    val x=Point(p.x+d.x,p.y).takeIf(::legal) ?: p
    return Point(x.x,x.y+d.y).takeIf(::legal) ?: x
}

@Composable
internal fun Interior(title:String,j:Journal,motion:Boolean,haptic:Boolean,pulse:Float,
                      save:(Journal)->Unit,exit:()->Unit) {
    val hall=hallFor(title)
    val haptics=rememberHaptics(haptic)
    var x by rememberSaveable { mutableFloatStateOf(50f) }
    var y by rememberSaveable { mutableFloatStateOf(97f) }
    var stick by remember { mutableStateOf(Offset.Zero) }
    var quiz by rememberSaveable { mutableStateOf(false) }
    var feedback by rememberSaveable { mutableStateOf("") }
    var step by remember { mutableFloatStateOf(0f) }
    val station=(x in 32f..68f && y<=42f)
    val collected=j.earned("visit/$title")
    val question=remember(title) { problem(hall.ordinal,0,title.hashCode().mod(10000)) }
    BackHandler { if(quiz) quiz=false else exit() }
    LaunchedEffect(stick!=Offset.Zero,quiz) {
        if(quiz || stick==Offset.Zero) return@LaunchedEffect
        var last=withFrameNanos { it }
        var v=Point(0f,0f)
        while(true) {
            val now=withFrameNanos { it }
            val dt=min(.04f,(now-last)/1e9f);last=now
            v=accelerate(v,Point(stick.x,stick.y),dt)
            val old=Point(x,y)
            val next=roomStep(old,v*(dt*56f))
            x=next.x;y=next.y;step+=(next-old).length()
        }
    }
    val avatar=remember(j.dye) { List(6) { pixelSprite(8,j.dye,it%3-1,it>=3).asImageBitmap() } }
    Column(Modifier.fillMaxSize().background(night).padding(14.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Box(frame.clickable { exit() }.padding(14.dp)) { Label("Exit") }
            Column(Modifier.weight(1f)) {
                Label(title,CL.Aurora,17)
                Label("Game interior  /  ${hall.station}",paper,11)
            }
        }
        if(quiz) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(14.dp)) {
                Label(hall.station,CL.Corona,20)
                if(collected) Label("Room stamp collected  ·  +15 XP  +2 dust",CL.Aurora)
                else {
                    Label(question.question,paper,17)
                    question.choices.forEach { answer ->
                        Box(frame.fillMaxWidth().clickable {
                            if(answer==question.answer) {
                                haptics.confirm();save(j.visit(title))
                            } else feedback=question.explanation
                        }.padding(16.dp)) { Label(answer) }
                    }
                    if(feedback.isNotEmpty()) Label(feedback,CL.Corona)
                }
                Box(frame.clickable { quiz=false }.padding(16.dp)) { Label("Back to room") }
            }
            return@Column
        }
        Canvas(Modifier.fillMaxWidth().weight(1f).semantics { contentDescription="Walkable $title" }) {
            val scale=min(size.width/100f,size.height/116f)
            translate((size.width-100*scale)/2,(size.height-116*scale)/2) {
                scale(scale,scale,Offset.Zero) {
                    fun r(x:Number,y:Number,w:Number,h:Number,color:Long) =
                        drawRect(Color(color),Offset(x.toFloat(),y.toFloat()),Size(w.toFloat(),h.toFloat()))
                    r(0,0,100,116,0xff524030)
                    r(1,1,98,113,0xffe1b075)
                    val wood=if(hall==Hall.LIBRARY || hall==Hall.THEATRE) 0xff8b5437 else 0xffb77848
                    for(row in 0..14) for(col in 0..7) {
                        r(2+col*12,21+row*6,11.7,5.8,if((row+col)%2==0) wood else wood+0x060704)
                    }
                    r(2,1,96,19,0xff33615a);r(2,18,96,2,0xff173934)
                    for(i in listOf(7,73)) {
                        r(i,3,20,12,0xff173934);r(i+1,4,18,10,0xff8adad9)
                        r(i+1,4,18,4,0xff54aab4);r(i+9,3,1,12,0xfff9e4ac)
                        r(i,9,20,1,0xfff9e4ac);r(i-1,15,22,1,0xffffd78d)
                    }
                    r(39,21,22,90,0xff163e3e);r(40,21,20,90,0xff237768)
                    for(i in listOf(41,58)) r(i,22,1,88,0xffeac373)
                    r(31,4,38,12,0xffc88344);r(32,5,36,10,0xff153936)
                    for(i in 0..4) r(35+i*4,7+i%2,3,1,0xffd9ebd1)
                    r(35,11,24,1,0xffd9ebd1)
                    for(i in listOf(8,64)) for(k in listOf(34,64)) {
                        r(i,k+3,28,16,0xff533c2b)
                        r(i,k,28,15,0xffdfad6d)
                        when(hall) {
                            Hall.LIBRARY -> for(a in 0..2) {
                                r(i+1,k+1+a*5,26,4,0xff553c29)
                                for(b in 0..10) r(i+2+b*2.2,k+1+a*5,1.8,3.6,
                                    listOf(0xff51b8a6,0xffdc6949,0xffffc658,0xff87c56d)[(a+b)%4])
                            }
                            Hall.THEATRE -> for(a in 0..3) for(b in 0..1) {
                                r(i+1+a*7,k+b*8,5,7,0xff803423);r(i+1+a*7,k+b*8,5,3,0xffe35134)
                            }
                            Hall.CAFE -> for(a in 0..2) {
                                drawCircle(paper,3f,Offset(i+5f+9*a,k+7f))
                                drawCircle(CL.Corona,1.9f,Offset(i+5f+9*a,k+7f))
                                r(i+3+a*9,k+12,4,3,0xfff07039)
                            }
                            Hall.LAB -> for(a in 0..1) {
                                r(i+2+a*13,k+2,11,8,0xff142d32);r(i+3+a*13,k+3,9,5,0xff33839c)
                                r(i+3+a*13,k+11,9,2,0xfff4dcaf)
                            }
                            Hall.COURT -> {
                                r(i,k,28,15,0xff2c8675)
                                drawCircle(paper,5f,Offset(i+14f,k+7f),style=Stroke(.55f))
                                r(i+13,k,1,15,0xfffae1ad)
                            }
                            else -> {
                                r(i+3,k+2,10,8,0xffffeac4);r(i+8,k+2,.5,8,0xffbd7849)
                                r(i+18,k+4,6,8,0xff2d7573);r(i+19,k+5,4,1,0xffffd373)
                            }
                        }
                    }
                    r(35,17,30,8,0xff512f1f);r(34,16,32,5,0xffefb862)
                    val t=10f+sin(pulse*2)
                    drawCircle(CL.Corona.copy(.22f),8f,Offset(50f,t))
                    rotate(45f,Offset(50f,t)) { r(47,t-3,6,6,if(collected) 0xff48e6c1 else 0xffffbf39) }
                    r(42,110,16,6,0xff152b2a)
                    for(i in 0..2) r(46+i*3,111+i%2,2,1,0xffffc355)
                    val stride=if(stick==Offset.Zero || !motion) 1 else if(sin(step*.6f)>0) 0 else 2
                    drawOval(Color(0x66102323),Offset(x-7,y-2),Size(14f,4f))
                    translate(x-8,y-15) {
                        drawImage(avatar[stride+if(stick.y<-.15f) 3 else 0],dstSize=IntSize(16,16),filterQuality=FilterQuality.None)
                    }
                }
            }
        }
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
            Joystick(Modifier,stick) { stick=it }
            Column(frame.weight(1f).clickable(enabled=station) { stick=Offset.Zero;quiz=true }.padding(12.dp)) {
                Label(hall.station,CL.Corona)
                Label(when { collected -> "Stamp collected";station -> "Start challenge";else -> "Walk up the carpet to the diamond." })
            }
        }
    }
}
