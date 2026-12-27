package com.campuslinx.unofficial.adventure

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

internal val jade=Color(0xff63ebbd)
internal val gold=Color(0xffffc862)
internal val slate=Color(0xff0c2225)
internal val mist=Color(0xffafcac5)
internal val trim=Color(0xff38635e)

internal fun Modifier.plate(radius:Int=15,selected:Boolean=false):Modifier {
    val shape=RoundedCornerShape(radius.dp)
    return shadow(4.dp,shape).clip(shape)
        .background(Brush.verticalGradient(if(selected) listOf(Color(0xff215950),Color(0xff10332f))
            else listOf(Color(0xff153337),Color(0xff0b2023))))
        .border(1.dp,if(selected) jade else trim,shape)
}

@Composable
internal fun Caption(s:String,color:Color=paper,sp:Int=13,mono:Boolean=false) {
    Text(s,color=color,fontSize=sp.sp,lineHeight=(sp+4).sp,
        fontFamily=if(mono) FontFamily.Monospace else FontFamily.SansSerif,
        fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
}

// Tiny custom HUD icons. Digits select light, midtone or shadow.
private val glyphs=mapOf(
    "World" to "....1111.../..11222211./.1223112221/12211112222/12111112221/12211122211/12221122221/12222112221/.122211221./..1122211../....111....",
    "Trail" to "......11.../.....1111../....111111./...11122121/..111222222/.1121223222/11222233222/22322333322/23233333332/33333333333/...........",
    "Quests" to "..11111111./.1222222211/.1211112211/.1222222211/.1211122233/.12222222../.12111122../.12222222../112222222../111111111../.3333333...",
    "Codex" to ".........../.1111.1111./12222122221/12112121121/12222122221/12112121121/12222122221/12222122221/11111111111/33331113333/...........",
    "Friends" to "..111..111./.1222112221/.1222112221/..111..111./.........../.11111.111./12222212221/12222212221/13333313331/.........../...........",
    "Map" to "...1...111./.1111111221/12213221221/12213221121/12113211121/12211121221/12213221221/12213221221/11113221111/...11111.../...........",
    "South" to ".....1...../....111..../...11211.../..1122211../.112222211./....121..../..1122211../.112222211./11222222211/....333..../....333....",
    "Eclipse" to "....1111.../..1122...../.1122....1./.122....111/122......1./122......../1222......./.1222....11/.112222211./..1111111../...........",
    "Day" to ".....1...../.1...1...1./..1.....1../....111..../...12221.../11.12221.11/...12221.../....111..../..1.....1../.1...1...1./.....1.....",
    "Door" to "..1111111../.122222221./.123333321./.123333321./.123333321./.123331321./.123333321./.123333321./.123333321./11111111111/33333333333",
    "Star" to ".....1...../.....1...../....121..../....121..../..1122211../11222122211/..1122211../....121..../....121..../.....1...../.....1.....",
    "Exit" to ".........../.11.....11./.111...111./..111.111../...11111.../....111..../...11111.../..111.111../.111...111./.11.....11./..........."
)
@Composable
internal fun Glyph(name:String,size:Dp=20.dp,tint:Color=gold) {
    val rows=remember(name) { glyphs.getValue(name).split('/') }
    Canvas(Modifier.size(size)) {
        val unit=this.size.width/11f
        rows.forEachIndexed { y,row -> row.forEachIndexed { x,c ->
            if(c!='.') drawRect(when(c){ '1'->tint;'2'->tint.copy(alpha=.66f);else->tint.copy(alpha=.32f) },
                Offset(x*unit,y*unit),Size(unit+.25f,unit+.25f))
        } }
    }
}

@Composable
internal fun Dock(page:Int,j:Journal,day:java.time.LocalDate,go:(Int)->Unit) {
    val reward=remember(j,day) { j.quests(day).any { it.count>=it.goal && !j.earned(it.prize.id) } }
    Row(Modifier.fillMaxWidth().plate(19).padding(4.dp)) {
        listOf("World","Trail","Quests","Codex","Friends").forEachIndexed { i,title ->
            val idx=listOf(0,4,1,2,3)[i]
            val active=page==idx
            val col=if(active) jade else mist
            Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                .background(if(active) Color(0xff1d4b44) else Color.Transparent)
                .clickable { go(idx) }.semantics { selected=active }.padding(vertical=7.dp),
                horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(3.dp)) {
                Box {
                    Glyph(title,20.dp,if(active) jade else gold)
                    if(idx==1 && reward) Box(Modifier.align(Alignment.TopEnd).offset(5.dp).size(7.dp).background(gold,CircleShape))
                }
                Caption(title,col,11)
            }
        }
    }
}

@Composable
internal fun ProfileBar(j:Journal,trial:Boolean,leave:()->Unit,go:(Int)->Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)) {
        Row(Modifier.weight(1f).plate(18).clickable { go(2) }.padding(7.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
            Box(Modifier.size(40.dp).background(Color(0xff315852),CircleShape).border(1.dp,gold,CircleShape),
                contentAlignment=Alignment.Center) { Sprite(8,30.dp,j.dye) }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                Caption(if(trial) "PRACTICE" else "ITER  /  Lv ${j.level}",paper,13)
                Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(Color(0xff071816))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth((j.xp%100)/100f).background(jade))
                }
            }
            Caption("${j.xp} XP",jade,11)
        }
        Row(Modifier.plate(16).clickable { go(2) }.height(48.dp).padding(horizontal=9.dp)
            .semantics { contentDescription="${j.dust} stardust" },verticalAlignment=Alignment.CenterVertically) {
            Glyph("Star",17.dp)
            Caption(" ${j.dust}",gold)
        }
        Box(Modifier.size(48.dp).plate(16).clickable { leave() }.semantics { contentDescription="Exit map" },
            contentAlignment=Alignment.Center) { Glyph("Exit",18.dp,paper) }
    }
}

@Composable
internal fun ToolChip(text:String,icon:String,action:()->Unit) {
    Row(Modifier.plate(13).clickable { action() }.heightIn(min=42.dp).padding(horizontal=9.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) {
        Glyph(icon,14.dp,if(icon=="South" || icon=="World") jade else gold)
        Caption(text,paper,11)
    }
}

@Composable
internal fun Prompt(heading:String, detail:String, id:Int?=null, icon:String="Star",action:()->Unit) {
    Row(Modifier.fillMaxWidth().plate().clickable { action() }.padding(horizontal=10.dp,vertical=9.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
        Box(Modifier.size(33.dp).background(Color(0xff224643),RoundedCornerShape(10.dp)),contentAlignment=Alignment.Center) {
            if(id==null) Glyph(icon,19.dp) else Sprite(id,27.dp)
        }
        Column(Modifier.weight(1f)) { Caption(heading,paper,14);Caption(detail,jade,11) }
        Caption("›",gold,20)
    }
}
