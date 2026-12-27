package com.campuslinx.unofficial.archive

import android.app.Activity
import android.media.AudioAttributes
import android.media.SoundPool
import com.campuslinx.unofficial.R
import android.opengl.GLSurfaceView
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.*
import com.campuslinx.unofficial.rememberHaptics
import kotlin.math.*

class ArchiveActivity:ComponentActivity() {
    private var background by mutableStateOf(false)
    private var surface:GLSurfaceView?=null
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val bars=WindowCompat.getInsetsController(window,window.decorView)
        bars.systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val game=remember { Mission.entries.firstOrNull { it.name==intent.getStringExtra("mission") } ?: Mission.ARCHIVE }
            val renderer=remember {
                when(game) {
                    Mission.ARCHIVE -> LibraryRenderer()
                    Mission.BLACKOUT -> WorkshopRenderer(labFloor)
                    Mission.KITCHEN -> WorkshopRenderer(kitchenFloor)
                    Mission.ECHO -> WorkshopRenderer(echoFloor)
                    else -> WorkshopRenderer(game.arena(),assets)
                }
            }
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                AndroidView(factory={ctx ->
                    GLSurfaceView(ctx).apply {
                        setEGLContextClientVersion(2)
                        setEGLConfigChooser(8,8,8,8,16,0)
                        setRenderer(renderer)
                        renderMode=GLSurfaceView.RENDERMODE_WHEN_DIRTY
                        surface=this
                    }
                },modifier=Modifier.fillMaxSize())
                ArchiveApp(game,background,intent.getBooleanExtra("motion",true),
                    intent.getBooleanExtra("haptic",true),intent.getBooleanExtra("trial",false),
                    render={ renderer.shot=it;surface?.requestRender() },
                    exit={ cleared-> if(cleared) setResult(Activity.RESULT_OK,android.content.Intent().putExtra("mission",game.name));finish() })
            }
        }
    }
    override fun onPause() { background=true;surface?.onPause();super.onPause() }
    override fun onResume() { super.onResume();surface?.onResume();background=false }
}

private val white=Color.White
private val grey=Color(0xffc7c7c7)
private val glass=Color(0xd9000000)
private val edge=Color(0x66ffffff)
private val shape=RoundedCornerShape(12.dp)
private fun Modifier.panel()=clip(shape).background(glass).border(1.dp,edge,shape)

@Composable
private fun Txt(s:String,size:Int=13,col:Color=white,bold:Boolean=false,mono:Boolean=false) {
    Text(s,fontSize=size.sp,lineHeight=(size+4).sp,color=col,fontWeight=if(bold) FontWeight.Bold else FontWeight.Medium,
        fontFamily=if(mono) FontFamily.Monospace else FontFamily.SansSerif)
}
@Composable
private fun Key(label:String,active:Boolean=false,mod:Modifier=Modifier,onClick:()->Unit) {
    Box(mod.heightIn(min=46.dp).clip(shape).background(if(active) white else glass)
        .border(1.dp,if(active) white else edge,shape).clickable(onClick=onClick)
        .padding(horizontal=14.dp,vertical=9.dp),contentAlignment=Alignment.Center) {
        Txt(label,13,if(active) Color.Black else white,true)
    }
}
@Composable
private fun ArchiveApp(game:Mission,background:Boolean,motion:Boolean,haptic:Boolean,trial:Boolean,
                       render:(Shot)->Unit,exit:(Boolean)->Unit) {
    val context=LocalContext.current
    var mode by remember { mutableStateOf("menu") }
    var code by remember { mutableStateOf("") }
    var room by remember { mutableStateOf<LocalRoom?>(null) }
    var express by remember { mutableStateOf(game==Mission.RACE) }
    var local by remember { mutableStateOf(Archive(game,express)) }
    var scene by remember { mutableStateOf(local.snapshot()) }
    var self by remember { mutableIntStateOf(0) }
    val racing=game==Mission.RACE
    // After Hours: restore the player's chosen car before the first frame, and synthesise engine + effects.
    val afterHoursPrefs=remember { context.getSharedPreferences("campuslinx_after_hours",android.content.Context.MODE_PRIVATE) }
    val savedStyle=remember { afterHoursPrefs.getInt("car_v1",0).coerceIn(0,CAR_STYLES-1) }
    var audition by remember { mutableIntStateOf(0) }
    var carPick by remember { mutableIntStateOf(savedStyle) }
    // Drive the renderer from the picker state (not from savedStyle), so a new choice sticks on recomposition.
    if(racing) raceCarStyle=carPick
    // Decode the selected car's original textures in the background while the garage menu is open.
    LaunchedEffect(racing,mode,carPick) { if(racing && mode=="menu") CarTextures.request(context.assets,carPick) }
    val engine=remember { if(racing) RaceAudio(context.assets) else null }
    // Audio edge detection shared across effect restarts: last clock, last hit count, started flag, won flag.
    val raceAudioMemo=remember { FloatArray(4).also { it[0]=-99f } }
    DisposableEffect(engine) {
        engine?.start()
        onDispose { engine?.release() }
    }
    var cam by remember { mutableIntStateOf(if(racing) 1 else if(game.thirdOnly) 2 else 0) }
    var cameraMenu by remember { mutableStateOf(false) }
    var orbit by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var pitch by remember { mutableFloatStateOf(-.06f) }
    var lamp by remember { mutableStateOf(true) }
    var inp by remember { mutableStateOf(Input()) }
    var info by remember { mutableStateOf("") }
    var pbNote by remember { mutableStateOf("") }
    var pbOld by remember { mutableFloatStateOf(0f) }
    var paused by remember { mutableStateOf(false) }
    var lookScale by remember { mutableFloatStateOf(1f) }
    var reduced by remember { mutableStateOf(!motion) }
    var audioOn by remember { mutableStateOf(true) }
    val feedback=rememberHaptics(haptic)
    val fx=remember {
        SoundPool.Builder().setMaxStreams(4).setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    }
    val beat=remember { fx.load(context,R.raw.archive_pulse,1) }
    val scrape=remember { fx.load(context,R.raw.archive_scrape,1) }
    val step=remember { fx.load(context,R.raw.archive_step,1) }
    val foley=remember(fx) { RoomFoley(context,fx,step) }
    DisposableEffect(fx) { onDispose { fx.release() } }
    val me=scene.players.firstOrNull { it.id==self }
    val won=scene.won
    val road=scene.work?.street
    val score=road?.scores?.get(self)
    val earned=score==null || score.passes>0
    val playing=mode=="play"
    val library=game==Mission.ARCHIVE
    val audible=audioOn && !background && !paused && playing && !won
    LaunchedEffect(audible) { if(!audible) fx.autoPause() }
    LaunchedEffect(audible,(scene.clock*2).toInt()) {
        if(library && audible && me!=null) {
            val delta=scene.guard-me.pos
            val near=(1f-delta.length()/11f).coerceIn(0f,1f)
            val pan=((delta.x*cos(inp.yaw)-delta.z*sin(inp.yaw))/delta.length().coerceAtLeast(.1f)).coerceIn(-1f,1f)
            val gain=near*.45f
            if(near>.02f) fx.play(step,gain*(1f-.65f*pan),gain*(1f+.65f*pan),1,0,if(scene.hunting)1f else .73f)
            if(near>.48f || scene.alert==self) fx.play(beat,.34f,.34f,1,0,if(scene.alert==self)1.21f else .92f)
        }
    }
    LaunchedEffect(scene.windup>0f) {
        if(scene.windup>0 && scene.alert==self && !paused) {
            feedback.thud()
            if(audible) fx.play(scrape,.46f,.46f,2,0,1f)
        }
    }
    val net=room
    DisposableEffect(net) { onDispose { net?.close() } }
    fun reset() {
        room=null;mode="menu";local=Archive(game,express);scene=local.snapshot();self=0;inp=Input()
        orbit=0f;dragging=false;cameraMenu=false
        pitch=-.06f;paused=false;info="";pbNote="";pbOld=0f
        // Fresh race: clear the audio edge detectors so countdown beeps and the finish chime play again.
        raceAudioMemo[0]=-99f;raceAudioMemo[1]=0f;raceAudioMemo[2]=0f;raceAudioMemo[3]=0f
        cam=if(racing) 1 else if(game.thirdOnly) 2 else 0
    }
    fun start(host:Boolean) {
        info="Connecting…";room=LocalRoom(host,code.trim(),mission=game,express=express).also { it.start() }
        mode=if(host) "host" else "connecting"
    }
    fun pause() { cameraMenu=false;dragging=false;inp=inp.copy(move=Pos(),run=false,sneak=false);paused=true }
    BackHandler {
        when {
            won -> exit(earned)
            playing -> if(paused) paused=false else pause()
            mode=="menu" -> exit(false)
            else -> reset()
        }
    }
    LaunchedEffect(background) { if(background && playing) { pause(); net?.controls=inp } }
    LaunchedEffect(scene.work?.progress,scene.work?.sequence,scene.work?.hands) {
        if(playing && !library && scene.clock>0f) feedback.confirm()
    }
    LaunchedEffect(scene.mask,scene.gate>0,won) {
        if(scene.mask!=0 || won) feedback.confirm()
    }
    // After Hours personal records: only saved when the race is not a Practice run.
    LaunchedEffect(won) {
        if(won && racing && !trial) {
            if(score!=null) {
                if(score.points>afterHoursPrefs.getInt("expressBest",0)) {
                    afterHoursPrefs.edit().putInt("expressBest",score.points).apply()
                    pbNote="New expressway record"
                }
                return@LaunchedEffect
            }
            val r=scene.work?.race ?: return@LaunchedEffect
            val total=r.finishTime[self]
            val lap=r.bestLap[self]
            if(total>0f) {
                val prefs=context.getSharedPreferences("campuslinx_after_hours",android.content.Context.MODE_PRIVATE)
                val oldTotal=prefs.getFloat("total_v1",0f)
                val oldLap=prefs.getFloat("lap_v1",0f)
                pbOld=oldTotal
                val notes=mutableListOf<String>()
                val edit=prefs.edit()
                if(oldTotal<=0f || total<oldTotal) { notes.add("New personal best!");edit.putFloat("total_v1",total) }
                if(lap>0f && (oldLap<=0f || lap<oldLap)) { notes.add("New best lap!");edit.putFloat("lap_v1",lap) }
                edit.apply()
                pbNote=notes.joinToString("  ·  ")
            }
        }
    }
    LaunchedEffect(mode,background,net) {
        if(background) { engine?.update(false,0f,0f,0f);return@LaunchedEffect }
        var last=withFrameNanos { it }
        var lastClock=raceAudioMemo[0]
        val smoothing=StreetFrames()
        var heard=audition
        var preview=0f
        while(true) {
            val now=withFrameNanos { it }
            val dt=((now-last)/1e9f).coerceIn(0f,.08f);last=now
            if(net!=null && net.error.isNotBlank() && !scene.won && net.frame?.won!=true) {
                info=net.error;mode="error";return@LaunchedEffect
            }
            if(mode=="host" && net!=null) {
                if(net.invite.isNotBlank()) info=net.invite
                scene=net.tick(0f,Input()) ?: scene
            }
            if(mode=="connecting" && net!=null && net.me>0) {
                net.controls=if(express) inp.copy(ping=carPick) else inp
                val live=net.frame
                if(live!=null && live.players.any { it.id==net.me }) {
                    self=net.me;scene=live
                    if(live.clock>0) mode="play" else info="Joined as P${self+1}. Waiting for host…"
                }
            }
            if(mode=="play" && (!paused || net!=null) && !scene.won) {
                val controls=if(express) inp.copy(ping=carPick) else inp
                val next=if(net!=null) net.tick(dt,controls) else local.update(dt,mapOf(0 to controls))
                if(next!=null) {
                    if(audioOn && !paused) foley.tick(scene,next,self)
                    scene=next
                }
            }
            val image=if(mode=="play") {
                val snapshot=if(self!=0 && express) smoothing.sample(scene,now) else if(self==0 || racing) scene else scene.copy(players=scene.players.map {
                    if(it.id==self) it.copy(yaw=inp.yaw) else it
                })
                if(racing && !dragging) {
                    val target=if(cam==3) PI.toFloat() else 0f
                    val delta=target-orbit
                    if(abs(delta)>.00001f)
                        orbit=if(reduced || abs(delta)<.006f) target else target-delta*exp(-14f*dt)
                }
                Shot(snapshot,self,cam,pitch,lamp,!reduced,orbit=orbit,braking=inp.run)
            } else if(!library && (mode=="host" || mode=="connecting") && net!=null) {
                val party=scene.copy(clock=(now%60000000000L)/1e9f)
                Shot(party,0,0,0f,false,!reduced,lobby=true)
            } else Shot(local.snapshot().copy(guard=Pos(1.68f,5.42f),facing=-2.64f,
                clock=(now%60000000000L)/1e9f),0,if(game.thirdOnly || racing) 2 else 0,-.035f,true,!reduced)
            render(image)
            if(racing && engine!=null) {
                // After Hours audio: engine tone from speed/throttle, tyre scrub, countdown beeps, hit thumps, finish chime.
                val w=scene.work
                val car=scene.players.firstOrNull { it.id==self }
                val started=w?.world?.started==true
                val clock=w?.timer ?: 0f
                val going=mode=="play" && !paused && !scene.won && !background && audioOn && started
                val speedRatio=if(car!=null) (car.pace/SPEED_LIMIT).coerceIn(0f,1f) else 0f
                val throttle=if(clock<0f) .22f else if(inp.run) .04f else .32f+.68f*(1f-speedRatio)
                val scrub=if(car!=null) (abs(car.lane)/9f).coerceIn(0f,1f)+(if(inp.run) .35f*speedRatio else 0f) else 0f
                if(audition!=heard) { heard=audition;preview=1.2f }
                preview=max(0f,preview-dt)
                if(preview>0f && mode=="menu" && audioOn)
                    engine.update(true,.18f*sin(preview*2.61f),.88f,0f)
                else engine.update(going,speedRatio,throttle,scrub)
                val wasStarted=raceAudioMemo[2]>.5f
                if(started && !wasStarted) {
                    if(clock<0f) engine.beep(620f,.11f) else engine.beep(990f,.3f)
                } else if(started && wasStarted) {
                    if(clock<0f && lastClock<0f && floor(clock)!=floor(lastClock)) engine.beep(620f,.11f)
                    if(lastClock<0f && clock>=0f) engine.beep(990f,.3f)
                }
                raceAudioMemo[2]=if(started) 1f else 0f
                lastClock=if(started) clock else -99f
                raceAudioMemo[0]=lastClock
                val hits=w?.street?.scores?.get(self)?.hits ?: w?.race?.hits?.getOrNull(self) ?: 0
                if(hits>raceAudioMemo[1].toInt() && going) { engine.thump(.8f);feedback.thud() }
                raceAudioMemo[1]=hits.toFloat()
                val wasWon=raceAudioMemo[3]>.5f
                if(scene.won && !wasWon && audioOn && !paused) engine.chime()
                raceAudioMemo[3]=if(scene.won) 1f else 0f
            }
            if(mode!="play" || paused || scene.won) kotlinx.coroutines.delay(45)
        }
    }
    if(!playing) {
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Black,
            Color(0xef000000),Color(0x77000000),Color(0x18000000))))) {
            if(racing && mode=="menu") {
                Box(Modifier.align(Alignment.BottomEnd).windowInsetsPadding(WindowInsets.displayCutout)
                    .fillMaxWidth(.46f).padding(16.dp).panel().padding(12.dp)) {
                    CarPicker(carPick) { i ->
                        raceCarStyle=i;carPick=i;audition++
                        afterHoursPrefs.edit().putInt("car_v1",i).apply()
                        feedback.click()
                    }
                }
            }
            Column(Modifier.windowInsetsPadding(WindowInsets.displayCutout).fillMaxHeight()
                .fillMaxWidth(if(racing && mode=="menu") .54f else .65f)
                .verticalScroll(rememberScrollState()).padding(horizontal=28.dp,vertical=17.dp),
                verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Txt(if(trial) "PRACTICE   /   UNSAVED" else "ITER    /    "+game.building.uppercase(),11,grey,true,true)
                Txt(when(mode){"menu"->game.title;"host"->"Private room";"join"->"Join a room";"error"->"Room closed";else->"Connecting"},30,white,true)
                when(mode) {
                    "menu" -> {
                        if(racing) {
                            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                Key("Expressway",express) { express=true;reset() }
                                Key("Circuit",!express) { express=false;reset() }
                            }
                            if(express) {
                                Txt("90 SEC   /   CLOSE PASSES   /   1–4 DRIVERS",12,grey,true,true)
                                Txt("Pass traffic up close to score. Chain passes within 4 seconds for up to 8×. Hits break the chain.",14)
                                val best=afterHoursPrefs.getInt("expressBest",0)
                                if(!trial && best>0) Txt("PERSONAL BEST    $best",12,white,true,true)
                            } else {
                                Txt("ONE LAP   /   5.44 KM   /   1–4 DRIVERS",12,grey,true,true)
                                Txt("One lap of the Shanghai International Circuit in daylight. Hold Brake for the tight hairpin. Gold under ${TARGET_GOLD.toInt()} seconds.",14)
                            }
                        } else {
                            Txt(game.brief,15)
                            Txt("Move with the stick   ·   Drag to look   ·   Tap the arrow to turn",12,grey)
                        }
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Key("Play solo",true) { mode="play" }
                            Key("Host") { start(true) }
                            Key("Join") { mode="join" }
                        }
                        Txt(if(racing) "Friends   /   Select the same mode, then share the host code." else "Co-op   /   2–4 players",12,grey)
                        Txt("Trusted local Wi-Fi only. Room traffic is unencrypted.",11,grey)
                        Key("Return to campus") { exit(false) }
                    }
                    "host" -> {
                        Txt("Share this code only with players on your Wi-Fi.")
                        Txt(info,18,white,true,true)
                        val team=scene.work
                        if(team==null) Txt("${scene.players.size} / 4 connected")
                        else Txt(scene.players.joinToString("   ") { "P${it.id+1} "+if(team.ready(it.id)) "✓" else "…" },14,white,true,true)
                        if(scene.players.size>=2 && scene.players.all { team==null || team.ready(it.id) })
                            Key("Start together",true) { mode="play" }
                        else if(team!=null) Txt("Waiting for teammates to join and ready up.",12,grey)
                    }
                    "join" -> {
                        Txt("Enter the code displayed by your host.")
                        BasicTextField(value=code,onValueChange={ v ->code=v.filter { it in "0123456789.:/" }.take(30) },
                            textStyle=TextStyle(color=white,fontSize=17.sp,fontFamily=FontFamily.Monospace),
                            singleLine=true,cursorBrush=SolidColor(white),
                            modifier=Modifier.fillMaxWidth().panel().padding(14.dp).semantics { contentDescription="Room code" })
                        Key("Connect",true) { start(false) }
                    }
                    "connecting" -> {
                        Txt(info,15)
                        if(!library && self>0) Key(if(inp.ready) "Ready ✓" else "Ready up",!inp.ready) {
                            inp=inp.copy(ready=!inp.ready)
                        }
                    }
                    else -> Txt(info,15)
                }
                if(mode!="menu") Key("Back") { reset() }
            }
        }
    } else if(won || paused) {
        Box(Modifier.fillMaxSize().background(Color(0xde000000)),contentAlignment=Alignment.Center) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp),
                horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Txt("${game.title.uppercase()}    /    ${if(net==null) "SOLO" else "CO-OP"}",12,grey,true,true)
                if(won) {
                    Txt(if(express) "Run complete" else game.finish,30,white,true)
                    if(road!=null) {
                        road.ranking(scene.players).forEachIndexed { i,p ->
                            val r=road.scores[p.id]
                            Txt("#${i+1}   P${p.id+1}    ${r.points} pts    ${r.passes} passes    ${r.best}× best    ${r.hits} hits",
                                14,if(p.id==self) white else grey,true,true)
                        }
                        if(pbNote.isNotEmpty()) Txt(pbNote,14,white,true)
                        if(net==null) Key("Run again",true) { reset();mode="play" }
                    } else if(racing) {
                        val w=scene.work!!
                        val race=w.race
                        // Final standings: finishers in order, then the rest by distance covered.
                        val rest=scene.players.map { it.id }.filter { it !in race.order }
                            .sortedByDescending { id -> scene.players.firstOrNull { it.id==id }?.travel ?: 0f }
                        Column(verticalArrangement=Arrangement.spacedBy(4.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                            for((place,id) in (race.order+rest).withIndex()) {
                                val p=scene.players.firstOrNull { it.id==id } ?: continue
                                val time=race.finishTime[id]
                                val detail=if(time>0f) {
                                    val medal=medalFor(time)
                                    "%.2f s%s  ·  best lap %.2f  ·  clean %d/%d  ·  hits %d".format(time,
                                        if(medal!=null) "  "+medal.uppercase() else "",race.bestLap[id],race.cleanLaps[id],LAPS,race.hits[id])
                                } else "lap ${p.displayLap()} / $LAPS  ·  not finished"
                                Txt("${place+1}.  P${id+1}${if(id==self) "  (you)" else ""}  ·  $detail",13,if(id==self) white else grey,id==self,true)
                            }
                        }
                        if(scene.players.size>1) Txt("Winner  ·  P${w.world.winner+1}",18,white,true)
                        else {
                            val medal=medalFor(race.finishTime[self])
                            Txt(if(medal!=null) "$medal medal".uppercase() else "No medal yet",22,white,true)
                            Txt("Gold ${TARGET_GOLD.toInt()} s  ·  Silver ${TARGET_SILVER.toInt()} s  ·  Bronze ${TARGET_BRONZE.toInt()} s",12,grey)
                        }
                        if(pbNote.isNotEmpty()) Txt(pbNote,14,white,true)
                        else if(trial) Txt("Practice run  ·  records are saved outside Practice only",12,grey)
                        if(!trial && pbOld>0f) Txt("Previous best  %.2f s".format(pbOld),12,grey,true,true)
                    } else Txt("${scene.clock.toInt()} seconds  •  ${scene.players.size} players")
                    Txt(if(!earned) "Score a close pass to earn completion." else if(trial) "Practice complete. No progress saved." else "First completion earns 100 XP and 12 stardust.")
                    Key("Return to campus",true) { exit(earned) }
                } else {
                    Txt(if(net==null) "Paused" else "Your team is still playing",22,white,true)
                    Txt(if(racing) "Drag on the left to steer. Swipe across the center to look around, release to return. Camera opens fixed views. Lights toggles the beams." else game.hint,13,grey)
                    if(racing) {
                        var credits by remember { mutableStateOf(false) }
                        Key("Credits") { credits=!credits }
                        if(credits) Txt(remember { context.assets.open("fleet/engine-credits.txt").bufferedReader().use { it.readText() } },11,grey)
                    }
                    if(net!=null && net.invite.isNotBlank()) Txt(net.invite,13,grey,false,true)
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        if(!racing) Key("Look ${(lookScale*100).roundToInt()}%") {lookScale=if(lookScale>=1.5f) .5f else lookScale+.25f}
                        if(motion) Key("Reduced motion",reduced) {reduced=!reduced}
                        Key(if(audioOn) "Sound on" else "Sound off",audioOn) {audioOn=!audioOn}
                    }
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Key("Resume",true) { paused=false }
                        Key(if(net==null)"Restart" else "Leave room") { reset() }
                        Key("Exit") { exit(false) }
                    }
                }
            }
        }
    } else if(me!=null) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout).padding(12.dp)) {
            if(racing) Box(Modifier.fillMaxSize().semantics { contentDescription="Drag to orbit camera" }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down=awaitFirstDown()
                        val start=orbit
                        dragging=true
                        cameraMenu=false
                        try {
                            while(true) {
                                val touch=awaitPointerEvent().changes.firstOrNull { it.id==down.id } ?: break
                                if(!touch.pressed) break
                                orbit=orbitAngle(start,(touch.position.x-down.position.x)/size.width,cam==3)
                                touch.consume()
                            }
                        } finally { dragging=false }
                    }
                })
            else Box(Modifier.fillMaxSize().semantics { contentDescription="Look around" }.pointerInput(lookScale) {
                awaitEachGesture {
                    val finger=awaitFirstDown().id
                    while(true) {
                        val p=awaitPointerEvent().changes.firstOrNull { it.id==finger } ?:break
                        if(!p.pressed)break
                        val d=p.positionChange()
                        inp=inp.copy(yaw=inp.yaw+d.x*3.8f*lookScale/size.width)
                        pitch=(pitch-d.y*1.95f*lookScale/size.height).coerceIn(-1.05f,.94f)
                        p.consume()
                    }
                }
            })
            if(!racing) Canvas(Modifier.align(Alignment.Center).size(6.dp)) {drawCircle(white)}
            val work=scene.work
            val siege=work?.world?.siege
            val goal=work?.goal(me) ?: scene.goal(me.pos)
            val waypoint=remember(me.pos,goal,scene.gate>=1) {
                if(racing || game==Mission.ORBIT) goal else work?.floor?.next(me.pos,goal,scene.gate>=1) ?: Wayfinding.next(me.pos,goal,scene.gate>=1)
            }
            val aim=waypoint-me.pos
            val angle=atan2(aim.x,aim.z)
            if(racing) DriveHud(scene,me,inp.move.x) { inp=inp.copy(move=it) }
            else Column(Modifier.align(Alignment.TopStart).panel().padding(10.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                if(!express) Txt(work?.objective() ?: when {scene.mask!=7 -> "PAGES   ${scene.mask.countOneBits()} / 3";scene.gate==0f -> "POWER PANEL";else -> "EXIT"},12,white,true,true)
                if(net!=null && !express) Txt("P${self+1}  /  ${scene.players.size} online",11,grey)
                if(work?.echo==true) Txt(work.logLine(),12,white,true,true)
                if(game==Mission.ORBIT) Txt(if(work!!.notice>0) "Checkpoint reset" else "Beacon  ${me.checkpoint} / 4",12)
                else if(game==Mission.NIGHT && me.grace>0f) Txt("Safe   ${ceil(me.grace).toInt()} s",12)
                else if(work!=null) Txt(work.status(self),11,grey,true)
                else if(scene.alert==self) Txt("IN PURSUIT",11,white,true)
                else if(scene.hunting) Txt("SEARCHING",11,white,true)
                else if((scene.guard-me.pos).length()<6f) Txt("FOOTSTEPS",11,white,true)
                if(scene.pingTime>0 && scene.ping==self) Txt("Ping sent",11)
            }
            if(racing) Box(Modifier.align(Alignment.TopCenter).panel().padding(10.dp)) {
                val w=work!!
                val mine=w.race.finishTime[self]
                Txt(when {
                    !w.world.started -> if(self==0) "On the grid" else "Waiting for host"
                    w.timer<0f -> "Start in ${ceil(-w.timer).toInt()}"
                    express -> "${ceil(RUN_SECONDS-w.timer).toInt()} s"
                    mine>0f -> "FINISHED  ·  %.2f s".format(mine)
                    w.timer<1f -> "GO!"
                    else -> "%.1f s".format(w.timer)
                },15,white,true,true)
            } else if(siege!=null) {
                Box(Modifier.align(Alignment.TopCenter).panel().clickable { inp=inp.copy(yaw=0f);pitch=-.06f }.padding(10.dp)) {
                    Txt("Face gate",12,white,true)
                }
            } else Row(Modifier.align(Alignment.TopCenter).panel().clickable { inp=inp.copy(yaw=angle);pitch=-.06f }
                .padding(10.dp).semantics { contentDescription="Face objective" },
                verticalAlignment=Alignment.CenterVertically) {
                Canvas(Modifier.size(22.dp)) {
                    rotate((angle-inp.yaw)*57.29578f) {
                        val path=Path().apply {moveTo(center.x,0f);lineTo(size.width*.88f,size.height)
                            lineTo(center.x,size.height*.73f);lineTo(size.width*.12f,size.height);close()}
                        drawPath(path,white)
                    }
                }
                Txt(" ${ceil(aim.length()).toInt()} m"+if(waypoint==goal) "" else "  TURN",12,white,true,true)
            }
            if(!racing && work!=null && siege==null) {
                val target=work.floor.stations.firstOrNull { (it.front-goal).length()<.08f }?.label
                val hint=when {
                    game==Mission.ORBIT && me.altitude>0f -> "AIRBORNE"
                    game==Mission.ORBIT -> "Jump toward beacon ${min(me.checkpoint+1,4)}"
                    game==Mission.FLOOR7 && work.progress==3 && work.sequence<4 ->
                        if(work.phase<1.78f) "PULSE   /   ${ceil((1.78f-work.phase)*10).toInt()/10f} s" else if(work.phase<2.45f) "DODGE" else "STRIKE"
                    game==Mission.RESCUE && work.heavy -> "Push forward against the cart"
                    game==Mission.STAGE && me.ability>BURST_RELOAD-BURST_TIME -> "Sliding"
                    game==Mission.STAGE && me.exposure>.44f -> "Get out of sight"
                    game==Mission.STAGE && work.barNear(me.pos,1.95f) -> "Slide under the beam"
                    game==Mission.NIGHT && (work.phantom-me.pos).length()<3.6f && me.grace<=0f -> "Shadow nearby"
                    else -> target
                }
                if(!hint.isNullOrEmpty() && (scene.pingTime<=0 || scene.ping==self)) Box(Modifier.align(Alignment.TopCenter).offset(y=49.dp).panel().padding(7.dp)) {
                    Txt(hint,11,white,true,true)
                }
            }
            if(!racing && (game!=Mission.STAGE && game!=Mission.FLOOR7 || scene.pingTime>0)) scene.assist(self)?.let { peer ->
                val dest=remember(me.pos,peer.pos,scene.gate>=1) {
                    work?.floor?.next(me.pos,peer.pos,scene.gate>=1) ?: Wayfinding.next(me.pos,peer.pos,scene.gate>=1)
                }-me.pos
                val heading=atan2(dest.x,dest.z)
                val bearing=heading-inp.yaw
                val label=if(peer.recovery>0f) "Help P${peer.id+1}  ·  ${ceil(peer.recovery).toInt()} s"
                    else "Regroup P${peer.id+1}  ·  ${ceil((peer.pos-me.pos).length()).toInt()} m"
                Row(Modifier.align(Alignment.TopCenter).padding(top=50.dp).panel()
                    .clickable { inp=inp.copy(yaw=heading);pitch=-.06f }
                    .heightIn(min=44.dp).padding(horizontal=12.dp)
                    .semantics { contentDescription="Face teammate" },
                    verticalAlignment=Alignment.CenterVertically) {
                    Canvas(Modifier.size(17.dp)) {
                        rotate(bearing*57.29578f) {
                            val top=Offset(center.x,1.dp.toPx())
                            val stroke=2.dp.toPx()
                            drawLine(white,Offset(center.x,size.height),top,stroke)
                            drawLine(white,Offset(0f,center.y),top,stroke)
                            drawLine(white,Offset(size.width,center.y),top,stroke)
                        }
                    }
                    Txt("  $label",12,white,true,true)
                }
            }
            Row(Modifier.align(Alignment.TopEnd),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                if(racing) Key(if(audioOn) "Sound" else "Muted") { audioOn=!audioOn }
                if(racing) {
                    Key("Lights",lamp) { lamp=!lamp }
                    Key("Camera",cameraMenu) { cameraMenu=!cameraMenu }
                } else if(game.cameraSwitch) Key(listOf("POV","Close","Far")[cam]) {
                    cam=if(game.thirdOnly) 3-cam else (cam+1)%3
                }
                if(!racing) Key("Light",lamp) { lamp=!lamp }
                Key("Ⅱ",mod=Modifier.semantics { contentDescription="Pause" }) { pause() }
            }
            if(racing && cameraMenu) {
                Column(Modifier.align(Alignment.TopEnd).padding(top=50.dp,end=50.dp).panel()
                    .padding(6.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    listOf("Cockpit","Close","Wide","Rear view").forEachIndexed { i,name ->
                        Key(name,i==cam,Modifier.width(122.dp)) {
                            cam=i;cameraMenu=false
                            orbit=if(i==3) PI.toFloat() else 0f
                        }
                    }
                }
            }
            if(score!=null && work!=null) {
                val event=when {
                    me.grace>.26f -> "HIT   /   CHAIN LOST"
                    score.combo>0 && score.until-work.timer>3f -> "+${score.gain}   /   ${score.combo}×"
                    score.boosting -> "BOOST"
                    else -> null
                }
                if(event!=null) Box(Modifier.align(Alignment.TopCenter).offset(y=50.dp).panel().padding(8.dp)) {
                    Txt(event,15,white,true,true)
                }
            }
            if(racing && !express && work!=null) {
                // Circuit minimap: 180 samples of the 5.44 km lap trace the Shanghai outline, plus the start line and every car.
                val trace=remember { List(180) { Track.centre(it*Track.length/180f) } }
                val bounds=remember(trace) {
                    floatArrayOf(trace.minOf { it.x },trace.maxOf { it.x },trace.minOf { it.z },trace.maxOf { it.z })
                }
                Canvas(Modifier.align(Alignment.BottomStart).size(114.dp).clip(CircleShape).background(Color(0x99000000))
                    .border(1.dp,edge,CircleShape).padding(15.dp).semantics { contentDescription="Circuit map" }) {
                    val w=size.width;val h=size.height
                    fun at(p:Pos)=Offset((p.x-bounds[0])/(bounds[1]-bounds[0])*w,(p.z-bounds[2])/(bounds[3]-bounds[2])*h)
                    val line=Path()
                    trace.forEachIndexed { i,p -> val o=at(p);if(i==0) line.moveTo(o.x,o.y) else line.lineTo(o.x,o.y) }
                    line.close()
                    drawPath(line,Color(0xccffffff),style=Stroke(5.dp.toPx(),cap=StrokeCap.Round,join=StrokeJoin.Round))
                    drawPath(line,Color(0xff262931),style=Stroke(2.6.dp.toPx(),cap=StrokeCap.Round,join=StrokeJoin.Round))
                    drawLine(Color.White,at(Track.centre(0f)),at(Track.point(0f,Track.half(0f))),2.dp.toPx())
                    for((s,l) in raceObstacles) drawCircle(Color(0xffffb03a),2.1.dp.toPx(),at(Track.point(s,l)))
                    for(p in scene.players) {
                        val col=Color(0xff000000.toInt() or styleFor(p.id,self).paint)
                        val o=at(p.pos)
                        drawCircle(Color.Black,(if(p.id==self) 5.4.dp else 4.4.dp).toPx(),o)
                        drawCircle(col,(if(p.id==self) 4.dp else 3.1.dp).toPx(),o)
                    }
                }
            }
            if(racing && !express && work!=null && work.world.started && work.timer>=0f && work.race.finishTime[self]<=0f && me.wrongWay())
                Box(Modifier.align(Alignment.Center).offset(y=(-56).dp).background(white,shape).padding(horizontal=14.dp,vertical=7.dp)) {
                    Txt("WRONG WAY",16,Color.Black,true,true)
                }
            if(!racing) Stick(Modifier.align(Alignment.BottomStart).padding(start=14.dp,bottom=3.dp),
                label="Walk") { inp=inp.copy(move=it) }
            Column(Modifier.align(Alignment.BottomEnd).padding(end=if(racing) 126.dp else 0.dp),verticalArrangement=Arrangement.spacedBy(8.dp),
                horizontalAlignment=Alignment.End) {
                val label=scene.prompt(self)
                if(siege==null) work?.partner(me,scene.players,scene.gate>=1)?.let { partner ->
                    Key("Pass to P${partner.id+1}") { inp=inp.copy(pass=inp.pass+1);feedback.click() }
                }
                if(label!=null) Key(label,true) { inp=inp.copy(action=inp.action+1);feedback.click() }
                Row(horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                    if(game==Mission.FLOOR7 || game==Mission.STAGE) {
                        val ability=if(game==Mission.STAGE) "Slide" else "Dodge"
                        Key(if(me.ability>0) "${ceil(me.ability*10).toInt()/10f} s" else ability,me.ability<=0,Modifier.width(85.dp)) {
                            if(me.ability<=0) { inp=inp.copy(pass=inp.pass+1);feedback.click() }
                        }
                    }
                    if(net!=null && !racing) Key("Ping") { inp=inp.copy(ping=inp.ping+1) }
                    if(library) Key("Crouch",inp.sneak) { inp=inp.copy(sneak=!inp.sneak,run=false) }
                    else if(!racing) Key("Sprint",inp.run) { inp=inp.copy(run=!inp.run,sneak=false) }
                }
                if(racing && work?.world?.started==true) {
                    if(score!=null) {
                        Canvas(Modifier.width(104.dp).height(4.dp)) {
                            drawRect(edge)
                            drawRect(white,size=size.copy(width=size.width*score.charge))
                        }
                        HoldKey("Boost",score.boosting) { inp=inp.copy(sneak=it) }
                    }
                    HoldKey("Brake",inp.run) { down -> inp=inp.copy(run=down) }
                }
            }
            if(scene.alert==self && scene.windup>0 && me.recovery<=0) {
                Box(Modifier.align(Alignment.Center).offset(y=(-50).dp).background(white,shape).padding(10.dp)) {
                    Txt("DODGE  ←   →",15,Color.Black,true,true)
                }
            }
            if(racing && me.recovery>.26f) Box(Modifier.align(Alignment.TopCenter).offset(y=53.dp).panel().padding(9.dp)) {
                Txt("Returning to track in ${ceil(2f-me.recovery).toInt()} s",12,white,true)
            } else if(!racing && me.recovery>0) Box(Modifier.align(Alignment.Center).panel().padding(16.dp)) {
                Txt("Caught  /  Return in ${ceil(me.recovery).toInt()} s",16,white,true)
            } else if(siege!=null) {
                Row(Modifier.align(Alignment.BottomCenter),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    val cd=siege.shots[self].reload
                    for((i,lane) in siege.lanes.withIndex()) {
                        val live=lane.hp>0
                        val ready=live && cd<=0
                        val color=if(ready) Color.Black else white
                        Column(Modifier.width(93.dp).height(63.dp).clip(shape).background(if(ready) white else Color.Black)
                            .border(1.dp,if(live) white else edge,shape).clickable(enabled=ready) {
                                inp=inp.copy(pass=(inp.pass/4+1)*4+i)
                                feedback.click()
                            }.padding(6.dp),horizontalAlignment=Alignment.CenterHorizontally,
                            verticalArrangement=Arrangement.SpaceEvenly) {
                            Txt(laneNames[i],12,color,true)
                            Txt(if(live) "${lane.hp} HP   ${ceil(lane.z-GATE).toInt()} m" else "Clear",10,color)
                            Canvas(Modifier.fillMaxWidth().height(3.dp)) {
                                drawRect(edge)
                                if(live) drawRect(color,size=size.copy(width=size.width*(1f-cd/FIRE_DELAY)))
                            }
                        }
                    }
                }
            } else if(game==Mission.STAGE) {
                Column(Modifier.align(Alignment.BottomCenter).panel().padding(10.dp)) {
                    Txt(if(me.grace>0) "Hidden" else "Exposure   ${(me.exposure*100).toInt()}%",11,white,true)
                    Canvas(Modifier.width(138.dp).height(4.dp)) {
                        drawRect(edge)
                        drawRect(white,size=size.copy(width=size.width*me.exposure))
                    }
                }
            } else if(scene.clock<7f && net==null && (!racing || work?.world?.started!=true)) Box(Modifier.align(Alignment.BottomCenter).panel().padding(9.dp)) {
                Txt(if(racing) "Left to steer   ·   Drag center to look back" else "Drag to look  •  Follow the arrow",11)
            }
        }
    }
}

// Momentary control for racing: Brake stays on only while the finger is down.
@Composable
private fun HoldKey(label:String,active:Boolean,mod:Modifier=Modifier,onHold:(Boolean)->Unit) {
    Box(mod.heightIn(min=58.dp).widthIn(min=104.dp).clip(shape).background(if(active) white else glass)
        .border(1.dp,if(active) white else edge,shape)
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown()
                onHold(true)
                try {
                    while(true) {
                        val event=awaitPointerEvent()
                        if(event.changes.none { it.pressed }) break
                    }
                } finally { onHold(false) }
            }
        }
        .padding(horizontal=16.dp,vertical=10.dp).semantics { contentDescription=label },
        contentAlignment=Alignment.Center) {
        Txt(label,13,if(active) Color.Black else white,true)
    }
}

@Composable
private fun Stick(modifier:Modifier,label:String="Walk",diameter:Dp=112.dp,travel:Float=.31f,dead:Float=.11f,
                  move:(Pos)->Unit) {
    var deflection by remember { mutableStateOf(Pos()) }
    Canvas(modifier.size(diameter).semantics { contentDescription=label }
        .pointerInput(label,diameter,travel,dead) {
            awaitEachGesture {
                val down=awaitFirstDown()
                fun apply(p:Offset) {
                    val x=p.x-size.width/2f;val y=size.height/2f-p.y
                    val d=Pos(x,y).limit(size.width*travel)*(1f/(size.width*travel))
                    deflection=d;move(if(d.length()<dead) Pos() else d)
                }
                try {
                    apply(down.position)
                    while(true) {
                        val change=awaitPointerEvent().changes.firstOrNull { it.id==down.id } ?:break
                        if(!change.pressed)break
                        change.consume();apply(change.position)
                    }
                } finally { deflection=Pos();move(Pos()) }
            }
        }) {
        drawCircle(Color(0x88000000))
        drawCircle(edge,style=Stroke(1.5.dp.toPx()))
        repeat(4) { rotate(it*90f) { drawLine(white,Offset(center.x,5.dp.toPx()),Offset(center.x,11.dp.toPx()),2.dp.toPx()) } }
        val knob=center+Offset(deflection.x,-deflection.z)*size.width*travel
        drawCircle(white,size.width*.174f,knob)
        drawCircle(Color.Black,size.width*.13f,knob,style=Stroke(1.dp.toPx()))
    }
}

@Composable
private fun CarPicker(selected:Int,onPick:(Int)->Unit) {
    val engines=listOf("Twin-turbo V8","Inline-six","Flat-six","V12","Twin-turbo V8","Supercharged V8")
    val labels=listOf("720S Spider","M4","911 GT3","Centenario","F8 Tributo","Mustang GTD")
    Column(verticalArrangement=Arrangement.spacedBy(7.dp)) {
        Txt("GARAGE   /   ${garageNames[selected]}",13,white,true)
        repeat(3) { row ->
            Row(horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                repeat(2) { col ->
                    val i=row*2+col
                    val pick=selected==i
                    Column(Modifier.weight(1f).clip(shape).background(if(pick) white else Color.Black)
                        .border(1.dp,if(pick) white else edge,shape)
                        .clickable { onPick(i) }.semantics { contentDescription="Car "+garageNames[i] }
                        .padding(horizontal=10.dp,vertical=8.dp)) {
                        Txt(labels[i],13,if(pick) Color.Black else white,true)
                        Txt(engines[i],10,if(pick) Color.DarkGray else grey)
                    }
                }
            }
        }
    }
}
