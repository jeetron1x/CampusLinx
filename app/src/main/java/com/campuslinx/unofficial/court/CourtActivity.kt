package com.campuslinx.unofficial.court

import android.app.Activity
import android.opengl.GLSurfaceView
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.*
import com.campuslinx.unofficial.rememberHaptics
import kotlin.math.*

class CourtActivity:ComponentActivity() {
    private var background by mutableStateOf(false)
    private var surface:GLSurfaceView?=null
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window,window.decorView).apply {
            systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val renderer=remember { CourtRenderer() }
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                AndroidView(factory={ ctx ->
                    GLSurfaceView(ctx).apply {
                        setEGLContextClientVersion(2)
                        setEGLConfigChooser(8,8,8,8,16,0)
                        setRenderer(renderer)
                        renderMode=GLSurfaceView.RENDERMODE_WHEN_DIRTY
                        surface=this
                    }
                },modifier=Modifier.fillMaxSize())
                Court(background,intent.getBooleanExtra("trial",false),intent.getBooleanExtra("haptic",true),
                    intent.getBooleanExtra("motion",true),{ renderer.frame=it;surface?.requestRender() }) {
                    if(it) setResult(Activity.RESULT_OK)
                    finish()
                }
            }
        }
    }
    override fun onPause() { background=true;surface?.onPause();super.onPause() }
    override fun onResume() { super.onResume();surface?.onResume();background=false }
}

private val white=Color.White
private val muted=Color(0xffcccccc)
private val edge=Color(0xff555555)
private val shape=RoundedCornerShape(14.dp)
private fun Modifier.card()=clip(shape).background(Color(0xed000000)).border(1.dp,edge,shape)
@Composable private fun Type(text:String,size:Int=14,color:Color=white,mono:Boolean=false) {
    Text(text,color=color,fontSize=size.sp,lineHeight=(size+4).sp,fontWeight=FontWeight.SemiBold,
        fontFamily=if(mono) FontFamily.Monospace else FontFamily.SansSerif)
}
@Composable private fun Button(text:String,primary:Boolean=false,click:()->Unit) {
    Box(Modifier.heightIn(min=46.dp).clip(shape).background(if(primary) white else Color.Black)
        .border(1.dp,edge,shape).clickable(onClick=click).padding(horizontal=18.dp,vertical=10.dp),
        contentAlignment=Alignment.Center) { Type(text,14,if(primary) Color.Black else white) }
}

@Composable private fun Court(background:Boolean,trial:Boolean,haptic:Boolean,motion:Boolean,
                               render:(CourtFrame)->Unit,exit:(Boolean)->Unit) {
    var mode by remember { mutableStateOf("menu") }
    var game by remember { mutableStateOf(Round(false)) }
    var made by remember { mutableStateOf(emptyList<Boolean>()) }
    var shot by remember { mutableStateOf<Throw?>(null) }
    var hold by remember { mutableStateOf(false) }
    var power by remember { mutableFloatStateOf(0f) }
    var aim by remember { mutableFloatStateOf(0f) }
    var result by remember { mutableStateOf("") }
    val feedback=rememberHaptics(haptic)
    fun reset(duo:Boolean) {
        game=Round(duo);made=emptyList();shot=null;power=0f;aim=0f;hold=false;result="";mode="play"
    }
    fun pause() { hold=false;power=0f;aim=game.spot.offset;mode="pause" }
    fun leave()=exit(game.won)
    BackHandler {
        when(mode) {
            "play" -> pause()
            "pause" -> mode="play"
            else -> leave()
        }
    }
    LaunchedEffect(background) { if(background && mode=="play") pause() }
    LaunchedEffect(mode,background,hold,shot,made) {
        if(background) return@LaunchedEffect
        val s=game.spot
        if(!hold && shot==null) {
            render(CourtFrame(s,motion=motion))
            return@LaunchedEffect
        }
        if(mode!="play") return@LaunchedEffect
        var last=withFrameNanos { it }
        var elapsed=0f
        while(true) {
            val now=withFrameNanos { it }
            val dt=((now-last)/1e9f).coerceIn(0f,.066f)
            last=now
            val flight=shot
            if(flight!=null) {
                val rim=flight.rim;val board=flight.board;val score=flight.scored
                flight.step(dt)
                if(!score && flight.scored) feedback.confirm()
                else if(!rim && flight.rim || !board && flight.board) feedback.thud()
                if(flight.scored || flight.bounced || flight.age>1.78f) result=flight.feedback
                render(CourtFrame(s,Ball(flight.x,flight.y,flight.z),flight.age,
                    if(flight.scored && motion) flight.age-flight.scoredAt else 0f,motion=motion))
                if(flight.done) {
                    val player=game.player
                    game.record(flight);made=game.results
                    shot=null;power=0f;aim=game.spot.offset
                    if(game.finished) mode="end" else if(game.player!=player) mode="pass"
                    return@LaunchedEffect
                }
            } else if(hold) {
                elapsed+=dt*.64f
                val next=1f-abs(elapsed%2f-1f)
                if(abs(next-s.target)<.055f && abs(power-s.target)>=.055f) feedback.tick()
                power=next
                render(CourtFrame(s,lift=next,motion=motion))
            } else return@LaunchedEffect
        }
    }
    if(mode!="play") {
        Box(Modifier.fillMaxSize().background(Color(0x69000000)).windowInsetsPadding(WindowInsets.displayCutout)
            .padding(16.dp),contentAlignment=Alignment.CenterStart) {
            Column(Modifier.widthIn(max=382.dp).card().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Type("CAMPUS LEAGUE   /   "+if(trial) "PRACTICE   ·   UNSAVED" else "S-BLOCK",11,muted,true)
                when(mode) {
                    "menu" -> {
                        Type("Overtime",32)
                        Type("Sink 5 of 8 shots. Hold Shoot and release when the power bar reaches the white zone.")
                        Type("From shot 3, slide your thumb sideways while holding to center your aim. In duo, share one phone and swap every two shots.",12,muted)
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Button("Play solo",true) { reset(false) }
                            Button("Duo") { reset(true) }
                        }
                    }
                    "pause" -> {
                        Type("Time out",28)
                        Type("Center the aim marker. Release in the white zone.",13,muted)
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Button("Resume",true) { mode="play" }
                            Button("Restart") { reset(game.duo) }
                        }
                    }
                    "pass" -> {
                        Type("Pass to player ${game.player}",24)
                        Type("Team score   ${game.score} / 5    ·    ${8-made.size} shots left",13,muted)
                        Button("Ready",true) { mode="play" }
                    }
                    "end" -> {
                        Type(if(game.won) "Challenge cleared" else "Final buzzer",26)
                        Type("${game.score} baskets in 8 shots")
                        if(game.duo) {
                            val p1=made.indices.count { it/2%2==0 && made[it] }
                            Type("Player 1    $p1 / 4       Player 2    ${game.score-p1} / 4",12,muted)
                        }
                        Type(when { trial -> "Practice complete. No progress saved."
                            game.won -> "First clear earns 80 XP and 10 stardust, plus the S-Block stamp."
                            else -> "Make 5 baskets to clear the challenge." },13,muted)
                        if(!game.won || trial) Button("Try again",true) { reset(game.duo) }
                    }
                }
                Button("Return to campus",game.won) { leave() }
            }
        }
        return
    }
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout).padding(14.dp)) {
        Column(Modifier.align(Alignment.TopStart).card().padding(12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
            Type(if(game.duo) "P${game.player}   /   TEAM" else "OVERTIME",11,muted,true)
            Type("${made.count { it }} / 5",24)
            Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                repeat(8) { i ->
                    Box(Modifier.size(10.dp).border(1.dp,if(i==made.size) white else edge,CircleShape)
                        .background(if(made.getOrNull(i)==true) white else Color.Transparent,CircleShape),
                        contentAlignment=Alignment.Center) {
                        if(made.getOrNull(i)==false) Type("×",8,muted)
                    }
                }
            }
        }
        Box(Modifier.align(Alignment.TopEnd)) { Button("Pause") { pause() } }
        Column(Modifier.align(Alignment.BottomStart).width(226.dp).card().padding(13.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Type("SHOT  ${made.size+1} / 8     ${(game.spot.distance*10).roundToInt()/10f} m",12,muted,true)
            if(made.size>=2) {
                Type(when { aim>.085f -> "Aim   ←   Slide left";aim<-.085f -> "Aim   →   Slide right";else -> "Aim   ·   Centered" },12)
                Canvas(Modifier.fillMaxWidth().height(14.dp)) {
                    drawLine(edge,Offset(0f,center.y),Offset(size.width,center.y),2.dp.toPx())
                    drawRect(white,Offset(size.width*.44f,0f),Size(size.width*.12f,size.height))
                    drawCircle(if(abs(aim)<.083f) Color.Black else white,4.dp.toPx(),Offset(size.width*(.5f+aim*.7f),center.y))
                }
            }
            Type(if(hold) "Release in white" else "Power",12)
            Canvas(Modifier.fillMaxWidth().height(17.dp)) {
                drawRect(edge,Offset(0f,size.height*.23f),Size(size.width,size.height*.54f))
                drawRect(white,Offset((game.spot.target-.055f)*size.width,0f),Size(size.width*.11f,size.height))
                val x=power*size.width
                drawLine(Color.Black,Offset(x,0f),Offset(x,size.height),6.dp.toPx())
                drawLine(white,Offset(x,0f),Offset(x,size.height),2.dp.toPx())
            }
        }
        if(result.isNotEmpty()) Box(Modifier.align(Alignment.TopCenter).card().padding(horizontal=20.dp,vertical=9.dp)) {
            Type(result,15)
        }
        if(shot==null) Box(Modifier.align(Alignment.BottomEnd).size(112.dp).clip(CircleShape)
            .background(if(hold) Color.Black else white).border(2.dp,white,CircleShape)
            .semantics { contentDescription="Hold to shoot" }
            .pointerInput(made.size) {
                awaitEachGesture {
                    val down=awaitFirstDown()
                    down.consume()
                    val start=down.position.x
                    hold=true;power=0f;result=""
                    try {
                        while(true) {
                            val e=awaitPointerEvent().changes.firstOrNull { it.id==down.id } ?: break
                            if(e.isConsumed || !hold) break
                            if(made.size>=2) aim=(game.spot.offset+(e.position.x-start)/size.width*.83f).coerceIn(-.65f,.65f)
                            e.consume()
                            if(!e.pressed) {
                                shot=Throw(game.spot,power,aim);feedback.click()
                                break
                            }
                        }
                    } finally { hold=false }
                }
            },contentAlignment=Alignment.Center) { Type(if(hold) "Release" else "Shoot",16,if(hold) white else Color.Black) }
    }
}
