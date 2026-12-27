package com.campuslinx.unofficial.adventure

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*

import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.campuslinx.unofficial.ui.theme.CL
import com.campuslinx.unofficial.rememberHaptics
import java.time.LocalDate
import kotlin.math.*

@Composable
internal fun Encounter(id:Int,j:Journal,today:LocalDate,motion:Boolean,haptic:Boolean,
                       save:(Journal)->Unit,exit:()->Unit) {
    BackHandler { exit() }
    val spirit=spirits[id]
    val haptics=rememberHaptics(haptic)
    val sprite=remember(id) { pixelSprite(id).asImageBitmap() }
    var round by rememberSaveable { mutableIntStateOf(0) }
    var hint by rememberSaveable { mutableStateOf(false) }
    var prize by rememberSaveable { mutableStateOf("") }
    val seed=rememberSaveable { today.toEpochDay().toInt() }
    val question=remember(round,seed,id) { problem(id,round,seed) }
    val phase=if(motion) rememberInfiniteTransition(label="Duel").animateFloat(0f,6.283f,
        infiniteRepeatable(tween(3000,easing=LinearEasing)),label="Hover").value else 0f
    val impact=remember { Animatable(0f) }
    LaunchedEffect(round) {
        if(round>0 && motion) { impact.snapTo(1f);impact.animateTo(0f,tween(600)) }
    }
    val won=round>=3
    val box=Modifier.background(Color(0xf5112a2d),RoundedCornerShape(10.dp))
        .border(2.dp,Color(0xffffefb6),RoundedCornerShape(10.dp))
    Column(Modifier.fillMaxSize().background(Color(0xff10292c)).verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
            Text("Leave",box.clickable { exit() }.padding(14.dp),color=CL.Moon)
            Column(Modifier.weight(1f).padding(start=14.dp)) {
                Text("${spirit.name}  ·  ${spirit.element}",color=CL.Corona,fontWeight=FontWeight.Bold)
                Text("Shield  ${3-round} / 3",color=CL.Moon)
                LinearProgressIndicator(progress={ (3-round)/3f },modifier=Modifier.fillMaxWidth(),color=CL.Aurora)
            }
        }
        Canvas(Modifier.fillMaxWidth().height(215.dp)) {
            val w=size.width;val h=size.height
            drawRect(Brush.verticalGradient(listOf(Color(0xff163d48),Color(0xffce6968),Color(0xffffcb7c))))
            drawCircle(Color(0xffffebaa),h*.2f,Offset(w*.74f,h*.32f))
            drawCircle(Color(0xff183944),h*.18f,Offset(w*.72f,h*.3f))
            repeat(36) { i ->
                val x=w*i/36;val y=h*(.42f+.15f*sin(i*1.6f))
                drawRect(Color(0xff284348),Offset(x,y),Size(w/35,h-y))
                repeat(3) { k->drawRect(CL.Corona,Offset(x+4,y+12+14*k),Size(5f,6f)) }
            }
            drawRect(Color(0xff10292c),Offset(0f,h*.7f),Size(w,h*.3f))
            drawOval(Color(0xffcb8646),Offset(w*.2f,h*.66f),Size(w*.6f,h*.23f))
            drawOval(Color(0xff244947),Offset(w*.22f,h*.68f),Size(w*.56f,h*.19f))
            val side=(h*.63f).toInt()
            val dx=impact.value*sin(impact.value*28)*w*.05f
            drawImage(sprite,dstOffset=IntOffset((w/2-side/2+dx).toInt(),(h*(.12f+.035f*sin(phase))).toInt()),
                dstSize=IntSize(side,side),filterQuality=FilterQuality.None)
            repeat(16) {
                val a=it*PI.toFloat()/8
                val r=h*(.76f-.65f*impact.value)
                drawRect(CL.Corona.copy(alpha=impact.value),center+Offset(cos(a)*r,sin(a)*r),Size(16f,16f))
            }
        }
        Column(Modifier.padding(16.dp).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            if(won) {
                Text(prize,color=CL.Aurora,fontWeight=FontWeight.Bold)
                Text("Collected  ·  ${com.campuslinx.unofficial.arena.signatures[id]}\nFight at Spirit Arena below Central Library.",color=CL.Moon)
                Text("Return to campus",box.fillMaxWidth().clickable { exit() }.padding(16.dp),color=CL.Corona)
            } else {
                Text("Break the shield with three correct answers.",color=CL.Aurora)
                Text(question.question,fontSize=18.sp,fontWeight=FontWeight.Bold,color=CL.Moon)
                question.choices.forEach { answer ->
                    val step=round
                    Text(answer,box.fillMaxWidth().clickable {
                        if(round!=step) return@clickable
                        if(answer==question.answer) {
                            round++;hint=false;haptics.confirm()
                            if(round==3) {
                                val next=j.capture(id,today)
                                prize="${spirit.name} joined you!  +${next.xp-j.xp} XP  +${next.dust-j.dust} dust"
                                save(next)
                            }
                        } else { hint=true;haptics.tick() }
                    }.padding(15.dp),color=CL.Moon,fontFamily=FontFamily.Monospace)
                }
                if(hint) Text("Try again. ${question.explanation}",color=CL.Corona)
            }
        }
    }
}
