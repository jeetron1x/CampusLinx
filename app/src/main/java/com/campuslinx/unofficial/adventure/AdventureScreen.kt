package com.campuslinx.unofficial.adventure

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campuslinx.unofficial.rememberHaptics
import com.campuslinx.unofficial.ui.components.*
import com.campuslinx.unofficial.ui.coop.CoopScreen
import com.campuslinx.unofficial.ui.theme.CL
import com.campuslinx.unofficial.coop.*
import java.time.LocalDate
import kotlinx.coroutines.delay

@Composable
internal fun Note(s: String, color: Color = CL.SandMuted) =
    Text(s, color = color, style = MaterialTheme.typography.bodyMedium)

@Composable
private fun Title(s: String, color: Color = CL.Moon) =
    Text(s, color = color, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().plate(18).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp), content = content)
}

@Composable
internal fun Choices(items: List<String>, selected: Int, choose: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEachIndexed { i, text ->
            val active = i == selected
            Surface(onClick = { choose(i) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                .semantics { this.selected = active }, shape = RoundedCornerShape(14.dp),
                color = if (active) jade else night) {
                Box(contentAlignment = Alignment.Center) {
                    Text(text, color = if (active) CL.Void else CL.Moon, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
fun AdventureScreen(onBack: () -> Unit, hapticsOn: Boolean, animations: Boolean) {
    val context = LocalContext.current
    val store = remember { JournalStore(context) }
    val haptics = rememberHaptics(hapticsOn)
    var saved by remember { mutableStateOf(store.read()) }
    var trial by rememberSaveable { mutableStateOf<String?>(null) }
    var starter by rememberSaveable { mutableIntStateOf(0) }
    val j = remember(trial, saved) { trial?.let(::decode) ?: saved }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var puzzle by rememberSaveable { mutableIntStateOf(-1) }
    var coop by rememberSaveable { mutableStateOf(false) }
    val today by produceState(LocalDate.now(CoopMath.IST)) {
        while (true) { delay(1000); value = LocalDate.now(CoopMath.IST) }
    }
    fun update(next: Journal) {
        if (trial != null) trial = next.encode() else {
            store.write(next)
            saved = next
        }
    }
    fun back() {
        when {
            puzzle >= 0 -> puzzle = -1
            page != 0 -> page = 0
            trial != null -> trial = null
            else -> onBack()
        }
    }
    if (coop) {
        CoopScreen(onBack = { coop = false; saved = store.read() }, hapticsOn = hapticsOn)
        return
    }
    BackHandler { back() }
    val fieldState = rememberSaveableStateHolder()
    if (j != null && page == 0 && puzzle == -1) {
        val key = if (trial == null) "saved" else "trial"
        Box(Modifier.fillMaxSize().background(Color(0xff071719)).statusBarsPadding().navigationBarsPadding()) {
            fieldState.SaveableStateProvider(key) {
                Roam(j,today,animations,hapticsOn,trial!=null,{ page=it },{ update(it) },{ back() },{
                    fieldState.removeState("trial")
                    trial=Journal(species=j.species).encode()
                })
            }
        }
        return
    }
    Column(Modifier.fillMaxSize().background(Color(0xff071719)).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=10.dp),
            horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
            ToolChip(if(j==null) "Exit" else "Back",if(j==null) "Exit" else "World",::back)
            Column(Modifier.weight(1f)) {
                Caption(if(trial==null) "ECLIPSE CHRONICLES" else "PRACTICE  /  UNSAVED",jade,10,true)
                Caption(if(puzzle>=0) "Lanterns" else listOf("Adventure","Quests","Codex","Friends","Island trail")[page],paper,20)
            }
            if(j!=null) {
                Glyph("Star",18.dp)
                Caption(j.dust.toString(),gold,15)
            }
        }
        key(page, puzzle, j == null, trial != null) {
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (j == null) {
                    val preview = Journal(species = starter)
                    Note("CHAPTER  01     /     THE AWAKENING", CL.Corona)
                    Island(preview, 0, animations)
                    Title("Choose a trail companion")
                    Note("Steer with the joystick, explore ITER and answer questions to defeat bosses. Open Trail for island puzzles.")
                    Choices(names.map { it.first() }, starter) { starter = it }
                    Note(listOf("A curious fox who follows the sun.", "A river owl with a gift for navigation.",
                        "A tiny sprout who listens to the forest.")[starter], CL.Aurora)
                    PrimaryButton("Begin adventure", {
                        update(Journal(species = starter))
                        haptics.confirm()
                    }, Modifier.fillMaxWidth())
                    SecondaryButton("Practice without saving", {
                        fieldState.removeState("trial")
                        trial = Journal(species = starter).encode()
                    }, Modifier.fillMaxWidth())
                    Note("Progress stays on this device. Switch companions in the Codex. Co-op is optional.")
                } else if (puzzle >= 0) {
                    key(if (puzzle == realms.size) today else null) {
                        Puzzle(j, puzzle, animations, hapticsOn, today, { update(it) }, { puzzle = -1 })
                    }
                } else {
                    when (page) {
                        4 -> World(j, animations, { puzzle = it }, { page = 2 })
                        1 -> Missions(j, today, { puzzle = realms.size }, { update(it); haptics.confirm() },
                            { page = 3 })
                        2 -> Book(j, animations) { update(it) }
                        3 -> Friends(j, today, trial != null, { update(it) }, { coop = true })
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
        if(j!=null && puzzle<0) Box(Modifier.padding(horizontal=12.dp,vertical=8.dp)) {
            Dock(page,j,today) { page=it;haptics.tabSwitch() }
        }
    }
}

@Composable
private fun Missions(j: Journal, day: LocalDate, daily: () -> Unit, claim: (Journal) -> Unit, friends: () -> Unit) {
    val done = j.earned("daily/$day")
    Panel {
        Note("TODAY   /   $day", CL.Corona)
        Title("Daily constellation")
        Note(if (done) "Reward collected · try another sky tomorrow." else "Restore six lights for 20 XP and 3 stardust.")
        PrimaryButton(if (done) "Replay sky" else "Solve today's sky", daily, Modifier.fillMaxWidth())
    }
    Note("Days start at midnight in India. Weekly quests reset on Sunday. Collect raid progress in Friends.")
    j.quests(day).forEach { q ->
        Panel {
            Title(q.name)
            val paid = j.earned(q.prize.id)
            Note("${q.count.coerceAtMost(q.goal)} / ${q.goal}    ·    ${q.prize.xp} XP    ·    ${q.prize.dust} stardust")
            if (paid) Note("Collected", CL.Aurora)
            else if (q.count >= q.goal) PrimaryButton("Claim ${q.prize.title}", { claim(j.claim(q.prize.id, day)) })
            else if (q.prize.id.startsWith("sky/")) Note("Each day counts once.")
            else if (q.prize.id.startsWith("hunt/")) Note("Challenge bosses on the ITER map.")
            else TextButton(onClick = friends) { Note("Open Friends", CL.Corona) }
        }
    }
}

@Composable
private fun Book(j: Journal, motion: Boolean, save: (Journal) -> Unit) {
    Title("Field guide   ·   ${j.catches.size} / 8")
    var selected by rememberSaveable { mutableIntStateOf(j.catches.keys.minOrNull() ?: 0) }
    Panel {
        spirits.indices.chunked(4).forEach { group ->
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
                group.forEach { i ->
                    Column(Modifier.weight(1f).padding(2.dp).plate(12,selected==i).clickable { selected=i }.padding(vertical=6.dp),
                        horizontalAlignment=Alignment.CenterHorizontally) {
                        Sprite(i,39.dp,modifier=Modifier.graphicsLayer { alpha=if(i in j.catches) 1f else .32f })
                        Caption("0${i+1}",if(i==selected) gold else mist,11,true)
                    }
                }
            }
        }
        val s=spirits[selected]
        Title("${s.name}   ·   ${s.element}",CL.Aurora)
        Note(if(selected in j.catches) "${s.lore} Wins: ${j.catches[selected]}. Equipped move · ${com.campuslinx.unofficial.arena.signatures[selected]}. Fight at Spirit Arena below Central Library." else "Defeat this boss near ${s.element} to reveal its story.")
    }
    val stamps=j.rewards.filter { it.id.startsWith("visit/") }
    Panel {
        Title("Campus stamps   ·   ${stamps.size} / 17")
        Note("Win The Last Archive, solve other room challenges or visit park landmarks. Each new stamp gives 15 XP and 2 stardust.")
        if(stamps.isNotEmpty()) Note(stamps.joinToString("  •  ") { it.title },CL.Aurora)
    }
    Island(j, j.cleared.coerceAtMost(5), motion)
    Title("${names[j.species][j.stage]}   ·   ${j.dust} stardust")
    Choices(names.map { it.first() }, j.species) { save(j.copy(species = it)) }
    Note(names[j.species].joinToString("  →  "))
    Note("All companions share your XP. Evolve at 100 and 300 XP.")
    Panel {
        Title("Traveler & companion colours")
        dyes.forEachIndexed { i, name ->
            val owned = i in j.owned
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Note(name, colors[i]) }
                TextButton(enabled = i != j.dye && (owned || j.dust >= costs[i]), onClick = { save(j.wear(i)) }) {
                    Note(when { i == j.dye -> "Equipped"; owned -> "Equip"; else -> "Buy for ${costs[i]} stardust" },
                        if (owned || j.dust >= costs[i]) CL.Aurora else CL.MoonMuted)
                }
            }
        }
    }
    Panel {
        Title("Relics   ·   ${j.cleared} / 6")
        realms.forEachIndexed { i, r ->
            Note(if (i < j.cleared) "✦   ${r.relic}" else "○   ${r.title}", if (i < j.cleared) CL.Corona else CL.MoonMuted)
        }
    }
    Panel {
        Title("Badges   ·   ${j.badges.count { it.second }} / ${j.badges.size}")
        val goals = listOf("Restore 1 island", "Restore 3 islands", "Restore all 6", "Solve a daily sky", "Credit a raid hit", "Reach 300 XP","Defeat every boss")
        j.badges.forEachIndexed { i, (label, earned) ->
            Note(if (earned) "✦   $label" else "$label  ·  ${goals[i]}", if (earned) CL.Aurora else CL.MoonMuted)
        }
    }
    Title("Latest rewards")
    if (j.rewards.isEmpty()) Note("Solve your first island to start the journal.")
    j.rewards.takeLast(10).reversed().forEach { Note("${it.title}   +${it.xp} XP   +${it.dust} stardust") }
}

@Composable
private fun Friends(j: Journal, day: LocalDate, practice: Boolean, save: (Journal) -> Unit, open: () -> Unit) {
    Title("Weekly Glory")
    Note("Compare confirmed raid hits with accepted friends in your current party. Each hit earns 20 Glory, up to four a day. Ties share a rank.")
    if (practice) {
        Panel { Note("Practice is offline. Begin an adventure to play with friends.") }
        return
    }
    val context = LocalContext.current
    val prefs = remember { CoopPrefs(context) }
    val enabled by prefs.enabled.collectAsStateWithLifecycle()
    val party = prefs.partyId
    val uid = if (enabled) CoopRepo.currentUid() else null
    var refresh by remember { mutableIntStateOf(0) }
    var board by remember(day, refresh) { mutableStateOf<List<Standing>?>(null) }
    var message by remember(day, refresh) { mutableStateOf("Checking the weekly board…") }
    val start = CoopMath.weekStart(day)
    Panel {
        Note("$start   –   ${CoopMath.weekEnd(start)}   IST", CL.Corona)
        if (uid == null || party.isBlank()) {
            Title("Build a party")
            Note("Open co-op, add a friend by code or QR and join the same party. Complete a 25-minute focus session and land your hit.")
        } else {
            LaunchedEffect(day, refresh) {
                try {
                    val result = CoopRepo.weeklyBoard(party, uid, start.atStartOfDay(CoopMath.IST).toInstant())
                    val rows = standings(uid, result.party, result.friends, result.hits, day)
                    board = rows
                    if (rows.isEmpty()) message = "Open co-op to start this week's raid."
                    else {
                        val next = j.credit(result.hits, uid, day)
                        if (next != j) save(next)
                        message = when {
                            next != j -> "+${next.xp - j.xp} XP credited to your journal."
                            rows.size == 1 -> "Invite an accepted friend to this party to compare."
                            else -> "Up to date. This comparison stays on your phone."
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) {
                    board = emptyList()
                    message = "Board unavailable. Check your connection and party membership, then refresh."
                }
            }
            val rows = board.orEmpty()
            rows.forEach { row ->
                val rank = 1 + rows.count { it.glory > row.glory }
                val self = row.player.uid == uid
                Title("#$rank   ${if (self) "You" else row.player.nick}    ·    ${row.glory} Glory", if (self) CL.Aurora else CL.Moon)
            }
            Note(message)
            SecondaryButton("Refresh board", { refresh++ }, enabled = board != null)
        }
        PrimaryButton("Open co-op raid", open, Modifier.fillMaxWidth())
    }
    Note("Visit this tab before Sunday to collect this party’s hits. Each gives 25 XP and 4 stardust once. Solo rewards and academic records never affect Glory.")
}

@Composable
private fun World(j: Journal, motion: Boolean, play: (Int) -> Unit, customize: () -> Unit) {
    val region = j.cleared.coerceAtMost(realms.lastIndex)
    val done = j.cleared == realms.size
    Island(j, region, motion)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Title("${names[j.species][j.stage]}  ·  Lv ${j.level}")
            Note("${j.xp} XP   /   ${j.dust} stardust", CL.Corona)
        }
        TextButton(onClick = customize) { Note("Customize", CL.Aurora) }
    }
    LinearProgressIndicator(progress = { (j.xp % 100) / 100f }, Modifier.fillMaxWidth(),
        color = CL.Aurora, trackColor = CL.Track)
    Note(if (j.stage == 2) "Guardian form unlocked" else
        "${(if (j.stage == 0) 100 else 300) - j.xp} XP to evolve into ${names[j.species][j.stage+1]}")
    Panel {
        Note("THE AWAKENING    /    ${j.cleared} OF 6", CL.Corona)
        Title(if (done) "Dawn returns to the islands" else realms[region].title)
        Note(if (done) "Your six relics shine together. Visit Quests for a new sky every day." else realms[region].clue)
        if (!done) PrimaryButton("Explore region ${region+1}", { play(region) }, Modifier.fillMaxWidth())
    }
    Title("Island trail")
    realms.forEachIndexed { i, realm ->
        val open = i <= j.cleared
        Row(Modifier.fillMaxWidth().clickable(enabled = open) { play(i) }.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Note("0${i+1}    ${realm.title}", if (open) CL.Moon else CL.MoonMuted) }
            Note(when { i < j.cleared -> "Replay"; open -> "Explore"; else -> "Locked" },
                if (open) CL.Aurora else CL.MoonMuted)
        }
    }
}

@Composable
private fun Puzzle(j: Journal, index: Int, motion: Boolean, hapticsOn: Boolean, today: LocalDate,
                   save: (Journal) -> Unit, leave: () -> Unit) {
    val daily = index == realms.size
    val realm = realms.getOrNull(index)
    val initial = Lanterns.apply(Lanterns.FULL, realm?.solution ?: Lanterns.daily(today))
    var board by rememberSaveable { mutableIntStateOf(initial) }
    var hint by rememberSaveable { mutableIntStateOf(-1) }
    var prize by rememberSaveable { mutableStateOf("") }
    val haptics = rememberHaptics(hapticsOn)
    val won = board == Lanterns.FULL
    Title(realm?.title ?: "Daily constellation")
    Island(j, if (daily) 4 else index, motion)
    if (won) {
        Panel {
            Title(if (daily) "Sky restored" else "Island restored", CL.Aurora)
            Note(prize.ifBlank { "Replay complete. You already have this reward." })
            PrimaryButton("Return to ${if (daily) "quests" else "trail"}", leave, Modifier.fillMaxWidth())
        }
    } else {
        Note("Light all six lanterns. Each tap flips that lantern and its immediate neighbours in the line.")
        // Two rows on narrow screens, still numbered as one continuous strand.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val perRow = if (maxWidth < 308.dp) 3 else 6
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                (0..5).chunked(perRow).forEach { group ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        group.forEach { i ->
                            val lit = board and (1 shl i) != 0
                            Surface(onClick = {
                                if (board != Lanterns.FULL) {
                                    board = Lanterns.press(board, i)
                                    hint = -1
                                    if (board == Lanterns.FULL) {
                                        val next = j.solve(index, board, today)
                                        if (next != j) {
                                            val reward = next.rewards.last()
                                            prize = "${reward.title}  ·  +${reward.xp} XP  ·  +${reward.dust} stardust"
                                            save(next)
                                        }
                                        haptics.confirm()
                                    } else haptics.tick()
                                }
                            }, modifier = Modifier.weight(1f).heightIn(min = 76.dp)
                                .semantics { contentDescription = "Lantern ${i+1}, ${if (lit) "lit" else "dark"}" },
                                shape = RoundedCornerShape(14.dp), color = if (lit) CL.Corona else CL.DuskRaised,
                                border = if (hint == i) BorderStroke(3.dp, CL.Aurora) else null) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                    Title(if (lit) "✦" else "○", if (lit) CL.Void else CL.MoonMuted)
                                    Note("${i+1}", if (lit) CL.Void else CL.Moon)
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton("Hint", { hint = Lanterns.hint(board) }, Modifier.weight(1f))
            SecondaryButton("Reset", { board = initial; hint = -1 }, Modifier.weight(1f))
        }
        if (hint >= 0) Note("Try lantern ${hint+1}.", CL.Aurora)
        Note(when {
            daily && j.earned("daily/$today") || !daily && index < j.cleared -> "Replay · reward already collected"
            daily -> "Daily reward · 20 XP and 3 stardust once per day"
            else -> "First clear · ${realm!!.relic}, 50 XP and 6 stardust"
        }, CL.Corona)
    }
}
