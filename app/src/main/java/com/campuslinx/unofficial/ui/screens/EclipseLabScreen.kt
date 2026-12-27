package com.campuslinx.unofficial.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campuslinx.unofficial.rememberHaptics
import com.campuslinx.unofficial.ui.eclipse.EclipseState
import com.campuslinx.unofficial.ui.eclipse.HeroSprite
import com.campuslinx.unofficial.ui.eclipse.LabHero
import com.campuslinx.unofficial.ui.retro.DrawScope_pixelRect
import com.campuslinx.unofficial.ui.retro.PixelButton
import com.campuslinx.unofficial.ui.retro.PixelIconButton
import com.campuslinx.unofficial.ui.retro.PixelSlider
import com.campuslinx.unofficial.ui.retro.Retro
import com.campuslinx.unofficial.ui.retro.pixelPanel
import com.campuslinx.unofficial.ui.retro.pixelStyle
import kotlin.math.roundToInt

private const val MAX_EXAMS = 6
private const val LOW_ATTENDANCE = 75

/** Chip label + arcade colours for each sprite state. */
private data class StateUi(val state: EclipseState, val label: String, val color: Color, val shade: Color)

private val STATE_UI = listOf(
    StateUi(EclipseState.Idle, "Idle", Retro.Yellow, Retro.YellowLo),
    StateUi(EclipseState.Notice, "Notice", Retro.Blue, Retro.BlueLo),
    StateUi(EclipseState.React, "React", Retro.Pink, Retro.PinkLo),
    StateUi(EclipseState.Dragged, "Drag", Retro.Purple, Retro.PurpleLo),
    StateUi(EclipseState.Laugh, "Celebrate", Retro.Green, Retro.GreenLo),
    StateUi(EclipseState.Hurt, "Hurt", Retro.Red, Retro.RedLo),
    StateUi(EclipseState.Asleep, "Asleep", Retro.Lavender, Retro.LavenderLo),
    StateUi(EclipseState.Defeated, "Defeated", Retro.Orange, Retro.OrangeLo),
)

private fun uiFor(s: EclipseState): StateUi = STATE_UI.first { it.state == s }

/** Short chip labels for the hero switcher. */
private val HERO_LABELS = mapOf(
    LabHero.Eclipse to "ECLIPSE",
    LabHero.Sun to "SUN",
    LabHero.LampBearer to "LAMP",
    LabHero.ChariotWheel to "WHEEL",
    LabHero.SevenHorses to "HORSES",
)

/**
 * Character play screen for The Eclipse and the other four heroes, drawn with the
 * pixel-art sprite pack (8 rows x 16 frames, 144 px cells, nearest-neighbour) and an 8-bit
 * arcade look (pixel font, stepped panels, chunky buttons).
 *
 * Everything here is local play and labelled as such: the attendance and "exams left" numbers
 * are made up for the screen and are not real data. Nothing is saved to the portal or sent anywhere.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EclipseLabScreen(
    hapticsOn: Boolean,
    animationsOn: Boolean,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val haptics = rememberHaptics(hapticsOn)

    var heroName by rememberSaveable { mutableStateOf(LabHero.Eclipse.name) }
    val hero = LabHero.valueOf(heroName)
    var selectedName by rememberSaveable { mutableStateOf(EclipseState.Idle.name) }
    val selected = EclipseState.valueOf(selectedName)
    var cue by remember { mutableStateOf<EclipseState?>(null) }
    var cueId by remember { mutableIntStateOf(0) }
    var playAttendance by rememberSaveable { mutableIntStateOf(56) }
    var examsLeft by rememberSaveable { mutableIntStateOf(4) }
    var playOpen by rememberSaveable { mutableStateOf(false) }

    /** Switch hero: back to Idle, greet with the hero's Notice animation once. */
    fun pickHero(h: LabHero) {
        if (h == hero) return
        haptics.click()
        heroName = h.name
        selectedName = EclipseState.Idle.name
        cue = EclipseState.Notice
        cueId++
    }

    /** Resting state = selected chip; cue replays it from frame 0 (needed for one-shot states). */
    fun fire(s: EclipseState) {
        selectedName = s.name
        cue = s
        cueId++
    }

    fun setExams(n: Int) {
        val v = n.coerceIn(0, MAX_EXAMS)
        if (v == examsLeft) return
        val prev = examsLeft
        examsLeft = v
        when {
            v == 0 -> {
                // Out of health: the boss is defeated (sun comes back) and stays there.
                haptics.thud()
                fire(EclipseState.Defeated)
            }
            prev == 0 -> {
                // New exam added: the boss is back on its feet.
                haptics.tick()
                fire(EclipseState.Idle)
            }
            v < prev -> {
                // An exam was finished: the boss flinches.
                haptics.tick()
                cue = EclipseState.Hurt
                cueId++
            }
            else -> haptics.tick()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Retro.Night),
    ) {
        RetroBackdrop(Modifier.fillMaxSize())

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .navigationBarsPadding(),
        ) {
            // ---- Arcade header ----
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PixelIconButton(
                    label = "<",
                    color = Retro.Yellow,
                    shade = Retro.YellowLo,
                    onClick = onBack,
                    modifier = Modifier.size(width = 46.dp, height = 42.dp),
                )
                Spacer(Modifier.width(12.dp))
                val titleSize = if (hero == LabHero.Eclipse) 13.sp else 10.sp
                Text(hero.label, style = pixelStyle(titleSize, Retro.White, shadow = true), maxLines = 1)
            }

            // ---- Boss health (exams left) + mood tag ----
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("EXAMS LEFT", style = pixelStyle(6.5.sp, Retro.Muted))
                Spacer(Modifier.width(8.dp))
                PixelHearts(examsLeft)
                Spacer(Modifier.weight(1f))
                MoodTag(selected)
            }

            // ---- Taunt bubble: its own slot ABOVE the character, so it never covers face or crown ----
            val taunt = tauntFor(hero, playAttendance, examsLeft, selected)
            var lastTaunt by remember(hero) { mutableStateOf("") }
            if (taunt != null) lastTaunt = taunt
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(76.dp)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = taunt != null,
                    enter = fadeIn() + slideInVertically { -it / 3 },
                    exit = fadeOut() + slideOutVertically { -it / 3 },
                ) {
                    TauntBubble(text = lastTaunt, speaker = speakerFor(hero), angry = playAttendance < LOW_ATTENDANCE && examsLeft > 0)
                }
            }

            // ---- Sprite: square area as large as the screen allows in both directions ----
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                val side = minOf(maxWidth, maxHeight)
                Box(
                    modifier = Modifier
                        .size(side)
                        .drawBehind {
                            // 8-bit frame: ink shadow, ink outline, purple ring, ink line, deep-night fill.
                            val sh = 5.dp.toPx()
                            val b = 2.5.dp.toPx()
                            val cut = 16.dp.toPx()
                            val w = size.width - sh
                            val h = size.height - sh
                            DrawScope_pixelRect(this, Retro.Ink, sh * 0.6f, sh, w, h, cut)
                            DrawScope_pixelRect(this, Retro.Ink, 0f, 0f, w, h, cut)
                            DrawScope_pixelRect(this, Retro.Purple, b, b, w - 2 * b, h - 2 * b, cut - b)
                            DrawScope_pixelRect(this, Retro.Ink, 2 * b, 2 * b, w - 4 * b, h - 4 * b, cut - 2 * b)
                            DrawScope_pixelRect(this, Retro.NightDeep, 3 * b, 3 * b, w - 6 * b, h - 6 * b, cut - 3 * b)
                            // a few pixel stars on the backdrop, kept away from the centre
                            val s = 2.5.dp.toPx()
                            val stars = floatArrayOf(0.12f, 0.14f, 0.88f, 0.16f, 0.90f, 0.80f, 0.10f, 0.78f, 0.20f, 0.88f, 0.82f, 0.90f)
                            for (i in stars.indices step 2) {
                                val sx = w * stars[i]
                                val sy = h * stars[i + 1]
                                drawRect(Retro.White.copy(alpha = 0.55f), Offset(sx, sy), Size(s, s))
                                drawRect(Retro.Yellow.copy(alpha = 0.5f), Offset(sx - s, sy + s), Size(s, s))
                                drawRect(Retro.Yellow.copy(alpha = 0.5f), Offset(sx + s, sy + s), Size(s, s))
                            }
                        },
                ) {
                    HeroSprite(
                        hero = hero,
                        mood = selected,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp),
                        cue = cue,
                        cueId = cueId,
                        haptics = haptics,
                    )
                }
            }

            // ---- Note row ----
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "PLAY MODE - NOT REAL DATA",
                    style = pixelStyle(6.5.sp, Retro.Muted, lineHeight = 10.sp),
                    modifier = Modifier.weight(1f),
                )
                Text("PIXEL SPRITE", style = pixelStyle(6.5.sp, Retro.Teal))
            }

            // ---- Hero switcher: the five characters ----
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                LabHero.entries.forEach { h ->
                    PixelButton(
                        text = HERO_LABELS[h] ?: h.label,
                        color = Retro.Teal,
                        shade = Retro.BlueLo,
                        selected = hero == h,
                        fontSize = 6.5.sp,
                        onClick = { pickHero(h) },
                        modifier = Modifier.height(32.dp),
                    )
                }
            }

            // ---- State buttons: flat bordered arcade buttons (second reference sheet) ----
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                STATE_UI.forEach { ui ->
                    val s = ui.state
                    PixelButton(
                        text = ui.label,
                        color = ui.color,
                        shade = ui.shade,
                        selected = selected == s,
                        fontSize = 8.sp,
                        onClick = {
                            haptics.tick()
                            fire(s)
                        },
                    )
                }
            }

            // ---- Play controls (collapsible, in-flow so it never covers the character) ----
            Box(Modifier.padding(horizontal = 14.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pixelPanel(Retro.Panel, cut = 10.dp, border = 3.dp, shadow = 4.dp)
                        .padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 4.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { playOpen = !playOpen }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("PLAY", style = pixelStyle(8.sp, Retro.Yellow, shadow = true))
                        Spacer(Modifier.width(7.dp))
                        Text("CONTROLS", style = pixelStyle(8.sp, Retro.White, shadow = true))
                        Spacer(Modifier.weight(1f))
                        Text(if (playOpen) "HIDE" else "SHOW", style = pixelStyle(7.sp, Retro.Teal))
                    }
                    if (playOpen) {
                        // Play attendance: label | pixel slider | value
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("ATTEND", style = pixelStyle(7.sp, Retro.Muted))
                            PixelSlider(
                                value = ((playAttendance - 30) / 70f).coerceIn(0f, 1f),
                                onChange = { p ->
                                    val next = (30 + p * 70f).roundToInt().coerceIn(30, 100)
                                    if (next != playAttendance) {
                                        playAttendance = next
                                        haptics.tick()
                                    }
                                },
                                track = Retro.Teal,
                                thumb = Retro.Yellow,
                                thumbShade = Retro.YellowLo,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 10.dp),
                            )
                            Text(
                                text = "$playAttendance%",
                                style = pixelStyle(
                                    8.sp,
                                    if (playAttendance < LOW_ATTENDANCE) Retro.Red else Retro.Teal,
                                    shadow = true,
                                    align = TextAlign.End,
                                ),
                                modifier = Modifier.width(60.dp),
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        // Exams left stepper (boss health)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "EXAMS LEFT",
                                style = pixelStyle(7.sp, Retro.Muted),
                                modifier = Modifier.weight(1f),
                            )
                            PixelIconButton(
                                label = "-",
                                color = Retro.Blue,
                                shade = Retro.BlueLo,
                                onClick = { setExams(examsLeft - 1) },
                                enabled = examsLeft > 0,
                                modifier = Modifier.size(42.dp),
                                fontSize = 11.sp,
                            )
                            Text(
                                text = "$examsLeft/$MAX_EXAMS",
                                style = pixelStyle(9.sp, if (examsLeft == 0) Retro.Red else Retro.Yellow, shadow = true, align = TextAlign.Center),
                                modifier = Modifier.width(62.dp),
                            )
                            PixelIconButton(
                                label = "+",
                                color = Retro.Green,
                                shade = Retro.GreenLo,
                                onClick = { setExams(examsLeft + 1) },
                                enabled = examsLeft < MAX_EXAMS,
                                modifier = Modifier.size(42.dp),
                                fontSize = 11.sp,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "LOW ATTENDANCE = TAUNT. 0 EXAMS = DEFEATED.",
                                style = pixelStyle(5.5.sp, Retro.Muted, lineHeight = 9.sp),
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            PixelButton(
                                text = "RESET",
                                color = Retro.Yellow,
                                shade = Retro.YellowLo,
                                fontSize = 7.sp,
                                onClick = {
                                    haptics.click()
                                    playAttendance = 56
                                    examsLeft = 4
                                    fire(EclipseState.Idle)
                                },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** Static pixel night sky: faint grid + twinkling-free pixel stars (no flashing). */
@Composable
private fun RetroBackdrop(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val step = 8.dp.toPx()
        val line = 1.dp.toPx()
        // faint pixel grid
        var y = 0f
        while (y < size.height) {
            drawRect(Retro.PanelLine.copy(alpha = 0.10f), Offset(0f, y), Size(size.width, line))
            y += step
        }
        var x = 0f
        while (x < size.width) {
            drawRect(Retro.PanelLine.copy(alpha = 0.07f), Offset(x, 0f), Size(line, size.height))
            x += step
        }
        // deterministic pixel stars, spaced out and kept small
        val stars = floatArrayOf(
            0.06f, 0.05f, 0.93f, 0.06f, 0.18f, 0.11f, 0.80f, 0.10f, 0.52f, 0.035f,
            0.31f, 0.13f, 0.68f, 0.125f, 0.05f, 0.31f, 0.95f, 0.36f, 0.04f, 0.55f,
            0.96f, 0.58f, 0.03f, 0.72f, 0.95f, 0.74f, 0.10f, 0.83f, 0.89f, 0.86f,
            0.33f, 0.92f, 0.64f, 0.94f, 0.44f, 0.88f, 0.22f, 0.68f, 0.78f, 0.66f,
        )
        val px = 2.dp.toPx()
        for (i in stars.indices step 2) {
            val sx = size.width * stars[i]
            val sy = size.height * stars[i + 1]
            val c = when ((i / 2) % 3) { 0 -> Retro.White; 1 -> Retro.Yellow; else -> Retro.Lavender }
            drawRect(c.copy(alpha = 0.55f), Offset(sx, sy), Size(px, px))
            if ((i / 2) % 4 == 0) {
                drawRect(c.copy(alpha = 0.30f), Offset(sx - px, sy), Size(px, px))
                drawRect(c.copy(alpha = 0.30f), Offset(sx + px, sy), Size(px, px))
                drawRect(c.copy(alpha = 0.30f), Offset(sx, sy - px), Size(px, px))
                drawRect(c.copy(alpha = 0.30f), Offset(sx, sy + px), Size(px, px))
            }
        }
    }
}

private fun speakerFor(hero: LabHero): String = when (hero) {
    LabHero.Eclipse -> "THE ECLIPSE"
    LabHero.Sun -> "THE SUN"
    LabHero.LampBearer -> "LAMP-BEARER"
    LabHero.ChariotWheel -> "CHARIOT WHEEL"
    LabHero.SevenHorses -> "SEVEN HORSES"
}

/** The hero's line for the current play numbers; null means no bubble. */
private fun tauntFor(hero: LabHero, attendance: Int, examsLeft: Int, mood: EclipseState): String? {
    if (examsLeft == 0 || mood == EclipseState.Defeated) return "Defeated... for now. There is always next semester."
    if (hero != LabHero.Eclipse && attendance >= LOW_ATTENDANCE && examsLeft > 1) return null
    return when (hero) {
        LabHero.Eclipse -> when {
            attendance < 60 -> "$attendance% attendance? You are burning daylight, student."
            attendance < LOW_ATTENDANCE -> "$attendance%. One more leave and you are a shadow of yourself."
            examsLeft <= 1 -> "One exam left. Do not blink."
            else -> null
        }
        LabHero.Sun -> when {
            attendance < 60 -> "$attendance% attendance? Even the sun cannot see you in class."
            attendance < LOW_ATTENDANCE -> "$attendance%. Step into the light, student."
            else -> "One exam left. Keep the light on."
        }
        LabHero.LampBearer -> when {
            attendance < 60 -> "$attendance% attendance? Your lamp is running low."
            attendance < LOW_ATTENDANCE -> "$attendance%. Do not let your lamp go out, student."
            else -> "One exam left. Carry your lantern to the hall."
        }
        LabHero.ChariotWheel -> when {
            attendance < 60 -> "$attendance%? A rolling wheel still needs a driver."
            attendance < LOW_ATTENDANCE -> "$attendance%. The wheel slows when you skip class."
            else -> "One exam left. Keep the wheel turning."
        }
        LabHero.SevenHorses -> when {
            attendance < 60 -> "$attendance%? Seven horses cannot pull you to class."
            attendance < LOW_ATTENDANCE -> "$attendance%. Keep pace with the chariot, student."
            else -> "One exam left. Do not break stride."
        }
    }
}

@Composable
private fun TauntBubble(text: String, speaker: String, angry: Boolean) {
    val accent = if (angry) Retro.Red else Retro.Yellow
    Column(
        modifier = Modifier
            .pixelPanel(Retro.Panel, cut = 8.dp, border = 3.dp, shadow = 4.dp)
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(speaker, style = pixelStyle(6.5.sp, accent))
        Spacer(Modifier.height(5.dp))
        Text(
            text = text.uppercase(),
            style = pixelStyle(8.sp, Retro.White, lineHeight = 12.sp, align = TextAlign.Center, shadow = true),
            textAlign = TextAlign.Center,
            maxLines = 3,
        )
    }
}

// 7 x 6 pixel heart (1 = filled block).
private val HEART = arrayOf(
    "0110110",
    "1111111",
    "1111111",
    "0111110",
    "0011100",
    "0001000",
)

/** Boss health: one pixel heart per exam left. Full hearts are hot pink, spent hearts are hollow. */
@Composable
private fun PixelHearts(examsLeft: Int) {
    Canvas(modifier = Modifier.width(134.dp).height(18.dp)) {
        val step = size.width / MAX_EXAMS
        val cell = 2.3.dp.toPx()
        val hw = 7 * cell
        val hh = 6 * cell
        for (i in 0 until MAX_EXAMS) {
            val ox = step * i + (step - hw) / 2f
            val oy = (size.height - hh) / 2f
            val on = i < examsLeft
            for (r in 0 until 6) for (c in 0 until 7) {
                if (HEART[r][c] == '1') {
                    val color = when {
                        !on -> Retro.PanelLight
                        r == 5 -> Retro.PinkLo
                        r == 1 && c == 1 -> Retro.White
                        r == 1 && c == 2 -> Retro.White
                        else -> Retro.Pink
                    }
                    drawRect(color, Offset(ox + c * cell, oy + r * cell), Size(cell + 0.6f, cell + 0.6f))
                }
            }
        }
    }
}

/** Small pixel tag showing the resting state the screen has selected. */
@Composable
private fun MoodTag(s: EclipseState) {
    val ui = uiFor(s)
    Box(
        modifier = Modifier
            .pixelPanel(Retro.Panel, cut = 5.dp, border = 2.dp, shadow = 0.dp)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Text(ui.label, style = pixelStyle(7.sp, ui.color, shadow = true))
    }
}
