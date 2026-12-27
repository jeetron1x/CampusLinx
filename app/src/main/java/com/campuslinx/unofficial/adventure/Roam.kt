package com.campuslinx.unofficial.adventure

import androidx.compose.animation.core.*
import com.campuslinx.unofficial.archive.Mission
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.campuslinx.unofficial.rememberHaptics
import com.campuslinx.unofficial.ui.theme.CL
import java.time.LocalDate
import kotlin.math.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val night = Color(0xff10292c)
internal val paper = Color(0xffffedbc)
internal val gameShape = RoundedCornerShape(9.dp)
internal val frame = Modifier.plate(14)


@Composable
internal fun Label(s:String, color:Color=paper, size:Int=13) {
    Text(s, color=color, fontFamily=FontFamily.Monospace, fontSize=size.sp,
        fontWeight=FontWeight.Bold, lineHeight=(size+4).sp)
}

@Composable
internal fun Sprite(id:Int, width:Dp, dye:Int=1, modifier:Modifier=Modifier) {
    val image = remember(id,dye) { pixelSprite(id,dye).asImageBitmap() }
    Canvas(modifier.size(width)) {
        drawImage(image, dstSize=IntSize(size.width.roundToInt(),size.height.roundToInt()), filterQuality=FilterQuality.None)
    }
}

@Composable
internal fun Joystick(modifier: Modifier, vector: Offset, move:(Offset)->Unit) {
    val radius = with(LocalDensity.current) { 28.dp.toPx() }
    Canvas(modifier.size(99.dp).semantics { contentDescription="Movement joystick" }
        .pointerInput(radius) {
            fun drag(p:Offset) {
                val delta = p-Offset(size.width/2f,size.height/2f)
                move(delta / max(radius,delta.getDistance()))
            }
            detectDragGestures(onDragStart={ drag(it) },onDragEnd={move(Offset.Zero)},
                onDragCancel={move(Offset.Zero)}) { change,_ -> change.consume();drag(change.position) }
        }) {
        drawCircle(night.copy(alpha=.62f))
        drawCircle(paper,radius=size.width/2-4f,style=Stroke(2.dp.toPx()))
        repeat(4) {
            rotate(it*90f) {
                val p = center-Offset(0f,radius*1.34f)
                for (d in listOf(-1,1)) drawLine(paper,p,p+Offset(d*6.dp.toPx(),6.dp.toPx()),3.dp.toPx())
            }
        }
        val pos = center+vector*radius
        drawCircle(night,21.dp.toPx(),pos)
        drawCircle(CL.Aurora,19.dp.toPx(),pos)
        drawCircle(Color(0xff298d98),15.dp.toPx(),pos)
        drawCircle(Color(0xff8bffe5),6.dp.toPx(),pos-Offset(6.dp.toPx(),6.dp.toPx()))
    }
}

@Composable
internal fun Roam(j:Journal, today:LocalDate, motion:Boolean, haptic:Boolean, trial:Boolean,
                  go:(Int)->Unit, save:(Journal)->Unit, leave:()->Unit, practice:()->Unit) {
    val haptics=rememberHaptics(haptic)
    val assets=LocalContext.current.assets
    val context=LocalContext.current
    val launchArchive=androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if(result.resultCode==android.app.Activity.RESULT_OK) {
            Mission.entries.firstOrNull { it.name==result.data?.getStringExtra("mission") }?.let { save(j.missionClear(it)) }
        }
    }
    val launchCourt=androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if(result.resultCode==android.app.Activity.RESULT_OK) save(j.overtimeClear())
    }
    val launchFutsal=androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if(result.resultCode==android.app.Activity.RESULT_OK && !trial) save(j.futsalClear())
    }
    // Kitchen Chaos is its own standalone game (rebuilt from the archive minigame). It keeps wire
    // ID 4 and the same clear reward: a finished round returns RESULT_OK and saves missionClear.
    val launchKitchen=androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if(result.resultCode==android.app.Activity.RESULT_OK) save(j.missionClear(Mission.KITCHEN))
    }
    fun gameTitle(title:String)=if(title=="Basketball") "Spirit Arena" else if(title=="Futsal") "Football" else if(title=="S-Block") "Campus League" else Mission.entries.find { it.building==title }?.title
    fun play(title:String) {
        fun intentFor(activity:Class<*>)=android.content.Intent(context,activity)
            .putExtra("motion",motion).putExtra("haptic",haptic).putExtra("trial",trial)
        if(title=="Basketball") context.startActivity(intentFor(com.campuslinx.unofficial.arena.RingActivity::class.java)
            .putExtra("fighters",j.catches.filterValues {it>0}.keys.toIntArray()))
        else if(title=="Futsal") launchFutsal.launch(intentFor(com.campuslinx.unofficial.futsal.FutsalActivity::class.java))
        else if(title=="S-Block") launchCourt.launch(intentFor(com.campuslinx.unofficial.court.CourtActivity::class.java))
        else if(title==Mission.FORT.building) launchArchive.launch(intentFor(com.campuslinx.unofficial.kart.KartActivity::class.java))
        else if(title==Mission.RESCUE.building) launchArchive.launch(intentFor(com.campuslinx.unofficial.depot.DepotActivity::class.java))
        else if(title==Mission.NIGHT.building) launchArchive.launch(intentFor(com.campuslinx.unofficial.hostel.HostelActivity::class.java))
        else if(title=="Cafeteria") launchKitchen.launch(intentFor(com.campuslinx.unofficial.kitchen.KitchenActivity::class.java))
        else {
            val mission=Mission.entries.first { it.building==title }
            launchArchive.launch(intentFor(com.campuslinx.unofficial.archive.ArchiveActivity::class.java)
                .putExtra("mission",mission.name))
        }
    }
    val state by produceState<Pair<Campus,ImageBitmap>?>(null) {
        value=withContext(Dispatchers.Default) {
            val data=Campus(assets.open("iter.txt").bufferedReader().use { it.readText() })
            data to CampusArt(data).render()
        }
    }
    val (map,bitmap)=state ?: run { Label("Loading ITER…"); return }
    var dusk by rememberSaveable { mutableStateOf(false) }
    var games by rememberSaveable { mutableStateOf(false) }
    var overview by rememberSaveable { mutableStateOf(false) }
    var px by rememberSaveable { mutableFloatStateOf(plaza.x) }
    var py by rememberSaveable { mutableFloatStateOf(plaza.y) }
    var aim by remember { mutableStateOf(Offset.Zero) }
    var velocity by remember { mutableStateOf(Point(0f,0f)) }
    var travel by remember { mutableFloatStateOf(0f) }
    var facing by remember { mutableStateOf(Point(0f,1f)) }
    var moving by remember { mutableStateOf(false) }
    fun halt() { aim=Offset.Zero; velocity=Point(0f,0f);moving=false }
    fun teleport(p:Point) { halt();px=p.x;py=p.y;overview=false;facing=Point(0f,1f) }
    var target by rememberSaveable { mutableIntStateOf(-1) }
    var encounter by rememberSaveable { mutableIntStateOf(-1) }
    val pulse=if (motion) rememberInfiniteTransition(label="Roam")
        .animateFloat(0f,6.283f,infiniteRepeatable(tween(4400,easing=LinearEasing)),label="Breathe").value else 0f
    LaunchedEffect(aim!=Offset.Zero,overview,encounter) {
        if(overview || encounter>=0) {halt();return@LaunchedEffect}
        if (aim==Offset.Zero && velocity.length()==0f) return@LaunchedEffect
        var last=withFrameNanos { it }
        while (true) {
            val now=withFrameNanos { it }
            val dt=min(.05f,(now-last)/1e9f)
            last=now
            velocity=accelerate(velocity,Point(aim.x,aim.y),dt)
            if(velocity.length()==0f && aim==Offset.Zero) { moving=false;break }
            val old=Point(px,py)
            val next=map.move(old,velocity,dt*20f)
            val distance=(next-old).length()
            moving=distance>.001f
            if(moving) { facing=velocity*(1f/velocity.length());travel+=distance }
            px=next.x; py=next.y
        }
    }
    if (encounter>=0) {
        Encounter(encounter,j,today,motion,haptic,save) { encounter=-1;target=-1 }
        return
    }
    val remaining=spirits.indices.filterNot { j.earned("spirit/$today/$it") }
    val nearest=remaining.minByOrNull { spirits[it].distance(px,py) }
    val focus=target.takeIf { it in remaining } ?: nearest
    fun select(i:Int) {
        target=i
        if (spirits[i].within(px,py)) {
            aim=Offset.Zero
            haptics.confirm()
            encounter=i
        } else haptics.tick()
    }
    val position=Point(px,py)
    fun openGame(feature:Feature) {
        if(gameTitle(feature.title)==null) return
        halt()
        haptics.click()
        play(feature.title)
    }
    val launchByTap by rememberUpdatedState<(Feature)->Unit>(::openGame)
    val nearbyGarden=gardens.firstOrNull { (it.second-position).length()<13 }
    val inPark=py>397
    val guide=if(inPark) gardens.filterNot { j.earned("visit/"+it.first) }.minByOrNull { (it.second-position).length() } else null
    if(games) {
        androidx.activity.compose.BackHandler { games=false }
        Column(Modifier.fillMaxSize().background(Color.Black).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("Campus games",color=Color.White,fontSize=22.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
                Text("Back",color=Color.White,modifier=Modifier.clickable { games=false }.padding(14.dp))
            }
            Label(if(trial) "PRACTICE  /  UNSAVED" else "LANDSCAPE  /  SELECT A BUILDING",Color.LightGray,11)
            Row(Modifier.fillMaxWidth().clip(gameShape).border(1.dp,Color.DarkGray,gameShape).clickable {
                haptics.click()
                context.startActivity(android.content.Intent(context,com.campuslinx.unofficial.physics.LabActivity::class.java)
                    .putExtra("haptic",haptic))
            }.padding(16.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                Text("Physics Lab",color=Color.White,fontSize=18.sp,fontWeight=FontWeight.Bold)
                Label("TEST ROOM  /  1–4",Color.LightGray,11)
            }
            for(title in listOf("Basketball","Futsal")+Mission.entries.map { it.building }+"S-Block") {
                val sport=title=="S-Block"
                val clear=when(title) {
                    "Futsal" -> j.earned("futsal/clear")
                    "S-Block" -> j.earned("court/clear")
                    "Central Library" -> j.earned("archive/clear")
                    else -> j.earned("mission/$title")
                }
                Column(Modifier.fillMaxWidth().clip(gameShape).border(1.dp,Color.DarkGray,gameShape)
                    .clickable { haptics.click();games=false;play(title) }.padding(16.dp),
                    verticalArrangement=Arrangement.spacedBy(5.dp)) {
                    // Kitchen Chaos is the one game being rebuilt in full; everything else is still
                    // the earlier prototype, so say so on the card.
                    Label((if(title=="Basketball" || title=="Cafeteria" || title==Mission.NIGHT.building || title==Mission.RESCUE.building || title==Mission.FORT.building) "" else "PROTOTYPE   /   ")+title.uppercase()+if(clear) "   /   CLEARED" else "",Color.LightGray,11)
                    Text(gameTitle(title)!!,color=Color.White,fontSize=20.sp,fontWeight=FontWeight.Bold)
                    Text(if(title=="Basketball") "Lunelle’s court  ·  1v1  ·  ${j.catches.size} / 8 collected" else if(title=="Futsal") "3v3 or 5v5  ·  Solo or co-op" else if(sport) "Overtime  ·  Solo or shared phone" else "Solo or QR lobby",
                        color=Color.LightGray,fontSize=13.sp)
                }
            }
        }
        return
    }
    if(overview) {
        androidx.activity.compose.BackHandler { overview=false }
        var section by rememberSaveable { mutableIntStateOf(0) }
        Column(Modifier.fillMaxSize().background(slate).padding(horizontal=14.dp,vertical=12.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                ToolChip("Back","World") { overview=false }
                Box(Modifier.weight(1f)) { Caption("Campus map",paper,19) }
                ToolChip("Recenter","Map") { teleport(plaza) }
            }
            val chart:@Composable ColumnScope.(Boolean)->Unit={ wide ->
                val sizing=if(wide) Modifier.weight(1f) else Modifier.heightIn(max=230.dp).aspectRatio(1.55f)
                Canvas(Modifier.fillMaxWidth().then(sizing).clip(gameShape).pointerInput(map) {
                    detectTapGestures { touch ->
                        map.chartGame(touch.x,touch.y,size.width.toFloat(),size.height.toFloat())?.let(launchByTap)
                    }
                }) {
                    val z=min(size.width/630,size.height/504)
                    drawRect(Color(0xff234d50))
                    val dx=(size.width-630*z)/2
                    val dy=(size.height-504*z)/2
                    drawContext.transform.translate(dx,dy)
                    drawImage(bitmap,dstOffset=IntOffset((-55*z).roundToInt(),(-25*z).roundToInt()),
                        dstSize=IntSize((770*z).roundToInt(),(570*z).roundToInt()),filterQuality=FilterQuality.None)
                    fun dot(a:Point,color:Color,r:Float) {
                        val at=Offset((a.u-WEST-55)*z,(a.v-NORTH-25)*z)
                        drawCircle(night,r+3,at);drawCircle(color,r,at)
                    }
                    remaining.forEach { dot(Point(spirits[it].x,spirits[it].y),CL.Corona,5.dp.toPx()) }
                    gardens.forEach { dot(it.second,Color.White,4.dp.toPx()) }
                    dot(position,CL.Aurora,7.dp.toPx())
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
                    Caption("● You",jade,11);Caption("● Boss",gold,11);Caption("● Park",paper,11)
                }
            }
            val destinations:@Composable ColumnScope.()->Unit={
                Choices(listOf("Buildings","Bosses","Park"),section) { section=it }
                key(section) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement=Arrangement.spacedBy(9.dp)) {
                        when(section) {
                            0 -> {
                                Caption("Tap a building on the map to play",mist)
                                map.doors.entries.sortedWith(compareBy({ gameTitle(it.key.title)==null },{ it.key.title })).forEach { (building,point) ->
                                    val stamp=j.earned("visit/"+building.title)
                                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                        Box(Modifier.weight(1f)) {
                                            Prompt(building.title,gameTitle(building.title).orEmpty()+if(stamp) "  ·  Stamped" else "",
                                                icon="Door") { openGame(building) }
                                        }
                                        ToolChip("Travel","Map") { teleport(point) }
                                    }
                                }
                            }
                            1 -> {
                                Caption("Track a boss on campus",mist)
                                spirits.forEachIndexed { i,s ->
                                    Prompt(s.name,if(i in remaining) "${s.element}  ·  ${s.distance(px,py).roundToInt()} m" else "Defeated today",i) {
                                        if(i in remaining) {
                                            if(inPark) teleport(plaza)
                                            target=i;overview=false
                                        } else go(2)
                                    }
                                }
                            }
                            2 -> {
                                Caption("South park  ·  Travel to collect stamps",mist)
                                gardens.forEach { (name,point) ->
                                    Prompt(name,if(j.earned("visit/$name")) "Stamped" else "15 XP  ·  2 stardust",icon="South") { teleport(point) }
                                }
                            }
                        }
                        Note("The park, doorways and interiors are fictional. The southern campus is partially mapped. This is a game map.")
                        Note("© OpenStreetMap contributors · ODbL 1.0\nhttps://www.openstreetmap.org/copyright")
                    }
                }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                if(maxWidth>maxHeight && maxWidth>=480.dp) {
                    Row(Modifier.fillMaxSize(),horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                        Column(Modifier.weight(.9f).fillMaxHeight(),verticalArrangement=Arrangement.spacedBy(6.dp)) { chart(true) }
                        Column(Modifier.weight(1f).fillMaxHeight(),verticalArrangement=Arrangement.spacedBy(8.dp)) { destinations() }
                    }
                } else {
                    Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        chart(false)
                        destinations()
                    }
                }
            }
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().background(night)) {
        val w=constraints.maxWidth.toFloat()
        val h=constraints.maxHeight.toFloat()
        val zoom=max(w/145f,h/322f)
        val player=Offset(w/2,h*.46f)
        val left=position.u*zoom-player.x
        val top=position.v*zoom-player.y
        val camera by rememberUpdatedState(Offset(left,top))
        Canvas(Modifier.fillMaxSize().pointerInput(map,zoom) {
            detectTapGestures { touch ->
                val world=(touch+camera)/zoom
                map.gameAt(world.x,world.y)?.let(launchByTap)
            }
        }) {
            drawRect(Color(0xff234d50))
            drawImage(bitmap,dstOffset=IntOffset((WEST*zoom-left).roundToInt(),(NORTH*zoom-top).roundToInt()),
                dstSize=IntSize((770*zoom).roundToInt(),(570*zoom).roundToInt()),filterQuality=FilterQuality.None)
            if(inPark) {
                repeat(26) { i ->
                    val pt=lake+Point((i*17%45-22).toFloat()+sin(pulse+i), (i*7%29-14).toFloat())
                    if(inWater(pt) && abs(pt.y-lake.y)>5) {
                        val start=Offset(pt.u*zoom-left,pt.v*zoom-top)
                        drawLine(Color(0xbbdcfff5),start,start+Offset((2+sin(pulse+i))*zoom,0f),zoom*.38f)
                    }
                }
                val court=gardens[1].second
                for(i in -2..2) for(side in listOf(-13f,13f)) {
                    val p=court+Point(i*9f,side)
                    val a=Offset(p.u*zoom-left,(p.v-6)*zoom-top)
                    val glow=zoom*(6+sin(pulse+i))
                    drawCircle(Brush.radialGradient(listOf(CL.Corona,Color.Transparent),a,glow),glow,a)
                }
            }
            if(dusk) {
                drawRect(Color(0x99072832))
                map.locations.forEach { f ->
                    val pt=Offset(f.center.u*zoom-left,(f.center.v-f.height)*zoom-top)
                    drawCircle(Brush.radialGradient(listOf(Color(0x99ffac54),Color.Transparent),pt,zoom*17),zoom*17,pt)
                }
            }
            drawRect(Brush.verticalGradient(listOf(Color(0x99071e21),Color.Transparent,Color.Transparent,Color(0x99071e21))))
            repeat(32) { i ->
                val x=(i*173%100)*w/100f+sin(i+pulse)*12
                val y=(i*79%99)*h/100f+cos(pulse+i)*18
                drawRect(if(dusk) CL.Corona else Color(0xaffff5bb),Offset(x,y),Size(1.8f.dp.toPx(),1.8f.dp.toPx()))
            }
            val radius=REACH*zoom
            drawOval(Color(0x183effd8),player-Offset(radius*1.225f,radius*.707f),Size(radius*2.45f,radius*1.414f))
            drawOval(Color(0xaafffee4),player-Offset(radius*1.225f,radius*.707f),Size(radius*2.45f,radius*1.414f),style=Stroke(1.dp.toPx()))
            if(moving && motion) repeat(5) { i ->
                val t=(travel*.31f+i*.2f)%1f
                val p=player-Offset(facing.x,facing.y)*zoom*(6+t*9)+Offset(sin(3f*i),-t)*2f*zoom
                drawCircle(paper.copy(alpha=.8f*(1-t)),zoom*(1.1f-t),p)
            }
            drawOval(night.copy(.4f),player-Offset(5*zoom,1.5f*zoom),Size(10*zoom,3*zoom))
        }
        fun at(x:Float,y:Float,dp:Dp) = Modifier.offset {
            IntOffset((x-dp.toPx()/2).roundToInt(),(y-dp.toPx()/2).roundToInt())
        }
        val density=LocalDensity.current.density
        val placed=mutableListOf<Offset>()
        map.locations.sortedBy { (it.center-position).length() }.forEach { f ->
            val middle=Offset(f.center.u*zoom-left,(f.center.v-f.height)*zoom-top)
            val playable=f in map.doors
            val span=if(playable) (10f+f.title.length*3f).coerceAtMost(53f) else 53f
            fun free(at:Offset):Boolean {
                val x=at.x;val y=at.y
                if(x !in span*density..w-span*density || y !in h*.19f..h*.73f) return false
                if(abs(x-player.x)<(span+16)*density && abs(y-player.y+15*density)<25*density) return false
                if(placed.any { abs(it.x-x)<(span+53)*density && abs(it.y-y)<23*density }) return false
                return remaining.none { i ->
                    val a=Point(spirits[i].x,spirits[i].y)
                    abs(a.u*zoom-left-x)<(span+23)*density && abs(a.v*zoom-top-y)<32*density
                }
            }
            val anchor=when {
                f.title=="Basketball" && middle.x in 0f..w && middle.y in h*.2f..h*.70f ->
                    Offset(middle.x.coerceIn(56*density,w-56*density),middle.y+35*density)
                free(middle) -> middle
                playable && middle.x in 0f..w && middle.y in 0f..h ->
                    listOf(Offset(20f,6f),Offset(-20f,-6f),Offset(0f,-17f),Offset(0f,17f))
                        .map { middle+it*density }.firstOrNull {
                            free(it) && map.gameAt((it.x+left)/zoom,(it.y+top)/zoom)==f
                        }
                else -> null
            }
            if(anchor!=null) {
                val x=anchor.x;val y=anchor.y
                placed.add(anchor)
                Box(Modifier.offset { IntOffset(x.roundToInt()-53.dp.roundToPx(),y.roundToInt()-10.dp.roundToPx()) }
                    .width(106.dp),contentAlignment=Alignment.Center) {
                    val tap=if(f in map.doors) Modifier.clickable(onClickLabel="Play ${gameTitle(f.title)}") { openGame(f) } else Modifier
                    Box(Modifier.background(Color(0xd9123033),gameShape).then(tap).padding(horizontal=5.dp,vertical=2.dp)) {
                        Label(if(f.title=="Basketball") "Spirit Arena" else f.title,paper,10)
                    }
                }
            }
        }
        val walking=if (!moving || !motion) 0f else abs(sin(travel*.94f))*.85f
        val walkFrames=remember(j.dye) {
            List(6) { pixelSprite(8,j.dye,it%3-1,it>=3).asImageBitmap() }
        }
        val stride=if(!moving || !motion) 1 else if(sin(travel*.94f)>0) 0 else 2
        Canvas(at(player.x,player.y-15*density-walking*zoom,34.dp).size(34.dp)) {
            rotate(if(motion) velocity.x*8 else 0f) {
                drawImage(walkFrames[stride+if(facing.y<-.2f) 3 else 0],
                    dstSize=IntSize(size.width.roundToInt(),size.height.roundToInt()),filterQuality=FilterQuality.None)
            }
        }
        val follow by animateOffsetAsState(
            Offset(if(facing.x<-.2f) 21f else -21f,-4f-velocity.y*10f),
            animationSpec=if(motion) spring(.76f,85f) else snap(),label="Companion follow")
        Sprite(j.species,17.dp,j.dye,at(player.x+follow.x*density,player.y+(follow.y+3*sin(pulse))*density,17.dp))
        remaining.forEach { i ->
            val s=spirits[i]
            val a=Point(s.x,s.y)
            var x=a.u*zoom-left+sin(pulse+i)*4*density
            val y=a.v*zoom-top+cos(pulse*2+i)*3*density
            if(abs(x-player.x)<40*density && abs(y-player.y+12*density)<43*density)
                x=player.x+if(x<player.x) -52*density else 47*density
            if (x in 0f..w && y in h*.18f..h*.71f && !inPark) {
                val near=s.within(px,py)
                Box(at(x,y,52.dp).size(52.dp).semantics { contentDescription="Boss ${s.name}" }
                    .clickable { select(i) },contentAlignment=Alignment.Center) {
                    Canvas(Modifier.size(30.dp)) {
                        drawOval(night.copy(alpha=.45f),Offset(0f,size.height*.81f),Size(size.width,size.height*.26f))
                    }
                    Sprite(i,30.dp)
                    if(i==focus || near) {
                        Box(Modifier.align(Alignment.TopCenter).offset(y=(-5).dp)
                            .background(night,RoundedCornerShape(6.dp)).padding(horizontal=4.dp,vertical=1.dp)) {
                            Caption(s.name,if(near) jade else gold,9)
                        }
                    }
                }
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            if (guide!=null && nearbyGarden==null || !inPark && focus!=null && !spirits[focus].within(px,py)) {
                val goal=guide?.second ?: spirits[focus!!].let { Point(it.x,it.y) }
                val delta=goal-position
                val vec=Offset(delta.u,delta.v)/hypot(delta.u,delta.v)
                val p=player+vec*23f*zoom
                val side=Offset(-vec.y,vec.x)*3f*zoom
                for (color in listOf(night,paper)) for (d in listOf(-1f,1f))
                    drawLine(color,p,p-vec*3f*zoom+side*d,if(color==night) 3*zoom else 1.5f*zoom)
            }
        }
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(12.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            ProfileBar(j,trial,leave,go)
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                ToolChip("Map","Map") { halt();overview=true }
                ToolChip("Games","Door") { halt();games=true }
                ToolChip(if(inPark) "Campus" else "South",if(inPark) "World" else "South") {
                    teleport(if(inPark) plaza else south)
                }
                ToolChip(if(dusk) "Day" else "Eclipse",if(dusk) "Day" else "Eclipse") { dusk=!dusk }
                if(!trial) ToolChip("Practice","Star",practice)
            }
            if(inPark) Box(Modifier.background(night,gameShape).padding(6.dp)) {
                Caption("SOUTH PARK  /  GAME AREA",jade,10,true)
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.Bottom,horizontalArrangement=Arrangement.spacedBy(18.dp)) {
                Joystick(Modifier,aim) { aim=it }
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    if(inPark) {
                        val spot=nearbyGarden ?: guide
                        val done=spot!=null && j.earned("visit/"+spot.first)
                        Prompt(spot?.first ?: "Park tour complete",when {
                            done -> "Stamped  ·  View map"
                            nearbyGarden!=null -> "Collect stamp"
                            spot!=null -> "Follow arrow · ${(spot.second-position).length().roundToInt()} m"
                            else -> "3 / 3  ·  View map"
                        },icon="South") {
                            if(nearbyGarden!=null && !done) { save(j.visit(nearbyGarden.first)); haptics.confirm() }
                            else { halt();overview=true }
                        }
                    } else if(focus!=null) {
                        val s=spirits[focus]
                        val near=s.within(px,py)
                        Prompt(s.name,if(near) "Challenge" else "Track  ·  ${s.distance(px,py).roundToInt()} m",focus) {
                            if(near) select(focus) else { halt();overview=true }
                        }
                    } else Prompt("All cleared","Open field guide",icon="Codex") { go(2) }
                }
            }
            Box(Modifier.background(night.copy(alpha=.86f),gameShape).clickable { overview=true }.padding(4.dp)) {
                Caption("© OpenStreetMap contributors · ODbL",mist,10)
            }
            Dock(0,j,today,go)
        }
    }
}
