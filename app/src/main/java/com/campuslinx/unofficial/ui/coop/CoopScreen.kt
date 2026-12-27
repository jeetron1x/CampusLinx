package com.campuslinx.unofficial.ui.coop

import android.app.Activity
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campuslinx.unofficial.coop.CodeInfo
import com.campuslinx.unofficial.coop.CoopMath
import com.campuslinx.unofficial.coop.CoopPrefs
import com.campuslinx.unofficial.coop.CoopQr
import com.campuslinx.unofficial.coop.CoopRepo
import com.campuslinx.unofficial.coop.FocusSession
import com.campuslinx.unofficial.coop.Friendship
import com.campuslinx.unofficial.coop.Party
import com.campuslinx.unofficial.coop.Player
import com.campuslinx.unofficial.coop.RaidHitDoc
import com.campuslinx.unofficial.rememberHaptics
import com.campuslinx.unofficial.ui.components.AppIcons
import com.campuslinx.unofficial.ui.components.NotchedCard
import com.campuslinx.unofficial.ui.components.OverlayTopBar
import com.campuslinx.unofficial.ui.components.Pill
import com.campuslinx.unofficial.ui.components.PrimaryButton
import com.campuslinx.unofficial.ui.components.SecondaryButton
import com.campuslinx.unofficial.ui.theme.CL
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** The five party colour slots (0..4). Slot == party member position in RaidStage. */
private val COOP_COLOURS = listOf(
    CL.Corona,
    CL.Flare,
    CL.Aurora,
    Color(0xFF78CBDE),
    Color(0xFFFF8664),
)

private fun colourOf(slot: Int): Color = COOP_COLOURS[slot.coerceIn(0, COOP_COLOURS.size - 1)]

/**
 * TEST-APP ONLY: co-op friends, QR friend parties and the weekly raid.
 * Off until the user turns it on. Only nickname + colour slots ever go to Firebase.
 */
@Composable
fun CoopScreen(onBack: () -> Unit, hapticsOn: Boolean = true) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val prefs = remember { CoopPrefs(context) }
    val enabled by prefs.enabled.collectAsStateWithLifecycle()
    var notice by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CL.NightIndigo)
            .windowInsetsPadding(WindowInsets.statusBars)
            .navigationBarsPadding(),
    ) {
        OverlayTopBar(title = "Co-op raid", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val n = notice
            if (n != null) NoticeBanner(n, onDismiss = { notice = null })
            if (!enabled) {
                CoopIntro(prefs, onNotice = { notice = it })
            } else {
                CoopBody(prefs, hapticsOn = hapticsOn, onNotice = { notice = it })
            }
        }
    }
}

@Composable
private fun NoticeBanner(text: String, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CL.CoronaSoft)
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = CL.Sand,
            modifier = Modifier.weight(1f),
        )
        TextAction("OK", CL.Corona, onClick = onDismiss)
    }
}

// ---------------------------------------------------------------------------------------------
// Small building blocks
// ---------------------------------------------------------------------------------------------

@Composable
private fun ColourDot(colour: Int, size: Dp = 14.dp, selected: Boolean = false) {
    Box(
        modifier = Modifier
            .size(size + if (selected) 6.dp else 0.dp)
            .clip(CircleShape)
            .then(if (selected) Modifier.border(2.dp, CL.Sand, CircleShape) else Modifier)
            .padding(if (selected) 3.dp else 0.dp)
            .clip(CircleShape)
            .background(colourOf(colour)),
    )
}

@Composable
private fun ColourSwatch(index: Int, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        ColourDot(index, 30.dp, selected = selected)
    }
}

@Composable
private fun TextAction(
    text: String,
    color: Color,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) color else color.copy(alpha = 0.4f),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
private fun CoopTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    uppercase: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(if (uppercase) it.uppercase() else it) },
        singleLine = true,
        enabled = enabled,
        placeholder = { Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = CL.SandFaint) },
        textStyle = MaterialTheme.typography.bodyMedium,
        keyboardOptions = KeyboardOptions(
            capitalization = if (uppercase) KeyboardCapitalization.Characters else KeyboardCapitalization.Sentences,
            imeAction = ImeAction.Done,
        ),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = CL.Sand,
            unfocusedTextColor = CL.Sand,
            disabledTextColor = CL.SandMuted,
            focusedContainerColor = CL.DuskDeep,
            unfocusedContainerColor = CL.DuskDeep,
            disabledContainerColor = CL.DuskDeep,
            cursorColor = CL.Corona,
            focusedBorderColor = CL.Corona,
            unfocusedBorderColor = CL.Stroke,
            disabledBorderColor = CL.Stroke,
        ),
        modifier = modifier,
    )
}

@Composable
private fun QrImage(text: String, size: Dp) {
    val bmp = remember(text) { CoopQr.bitmap(text) }
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = "QR code",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White),
        )
    }
}

@Composable
private fun Hairline() {
    Box(
        Modifier
            .padding(vertical = 10.dp)
            .fillMaxWidth()
            .height(1.dp)
            .background(CL.Stroke),
    )
}

// ---------------------------------------------------------------------------------------------
// Turning co-op on (off by default)
// ---------------------------------------------------------------------------------------------

@Composable
private fun CoopIntro(prefs: CoopPrefs, onNotice: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var nick by rememberSaveable { mutableStateOf("") }
    var colour by rememberSaveable { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }

    Text("Friends, parties and the weekly raid", style = MaterialTheme.typography.titleLarge, color = CL.Sand)
    Text(
        text = "Co-op is off. Nothing is sent anywhere until you turn it on below. " +
            "When it is on, your phone signs in to Firebase anonymously (no email, no phone number).",
        style = MaterialTheme.typography.bodySmall,
        color = CL.SandMuted,
    )

    NotchedCard(radius = 22.dp, contentPadding = PaddingValues(16.dp)) {
        Text("Your co-op name", style = MaterialTheme.typography.titleSmall, color = CL.Sand, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        CoopTextField(
            value = nick,
            onValueChange = { nick = it.take(20) },
            placeholder = "Nickname (1-20 characters)",
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Text("Your colour", style = MaterialTheme.typography.titleSmall, color = CL.Sand, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            COOP_COLOURS.indices.forEach { i ->
                ColourSwatch(i, selected = colour == i, onClick = { if (!busy) colour = i })
            }
        }
    }

    NotchedCard(radius = 18.dp, containerColor = CL.DuskDeep, contentPadding = PaddingValues(16.dp)) {
        Text("What goes to Firebase", style = MaterialTheme.typography.titleSmall, color = CL.Sand, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Only this co-op data:\n" +
                "- your nickname and colour\n" +
                "- your random 8-character friend code\n" +
                "- which party you are in, when you start a focus session, and your raid hits\n\n" +
                "Never sent: your portal ID, portal password, portal session, marks or attendance. " +
                "Your phone never tells Firebase who you are.",
            style = MaterialTheme.typography.bodySmall,
            color = CL.SandMuted,
        )
    }

    PrimaryButton(
        text = if (busy) "Turning on co-op..." else "Turn on co-op",
        onClick = {
            val name = CoopPrefs.sanitizeNick(nick)
            if (name.isEmpty()) {
                onNotice("Pick a nickname first (1-20 characters).")
            } else {
                busy = true
                scope.launch {
                    runCatching {
                        val uid = CoopRepo.ensureSignedIn()
                        val code = CoopRepo.newProfileCode(uid, "", name, colour)
                        prefs.nickname = name
                        prefs.colour = colour
                        prefs.code = code
                        prefs.setEnabled(true)
                        code
                    }.onSuccess { code -> onNotice("Co-op is on. Your friend code is $code.") }
                        .onFailure { onNotice("Could not turn on co-op: ${friendlyError(it)}") }
                    busy = false
                }
            }
        },
        enabled = !busy,
        modifier = Modifier.fillMaxWidth(),
    )
}

// ---------------------------------------------------------------------------------------------
// Main co-op body (co-op is on)
// ---------------------------------------------------------------------------------------------

@Composable
private fun CoopBody(
    prefs: CoopPrefs,
    hapticsOn: Boolean,
    onNotice: (String?) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics(hapticsOn)

    var uid by remember { mutableStateOf(CoopRepo.currentUid()) }
    val nick = remember { prefs.nickname }
    val colour = remember { prefs.colour.coerceIn(0, 4) }
    var code by remember { mutableStateOf(prefs.code) }
    var partyId by remember { mutableStateOf(prefs.partyId) }
    var busy by remember { mutableStateOf(false) }

    // A clock that ticks every second (invite countdown, focus timer, week countdown).
    val nowMillis by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(1000)
            value = System.currentTimeMillis()
        }
    }

    LaunchedEffect(Unit) {
        if (uid == null) {
            runCatching { CoopRepo.ensureSignedIn() }
                .onSuccess { uid = it }
                .onFailure { onNotice("Could not reach Firebase. Check your internet and try again. (${friendlyError(it)})") }
        }
    }

    // Live friendships: requests I sent, requests I got, and accepted friends.
    val friendships by remember(uid) {
        val u = uid
        if (u == null) flowOf(emptyList<Friendship>()) else CoopRepo.watchFriendships(u)
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    // Live party + hits of that party.
    var party by remember(partyId) { mutableStateOf<Party?>(null) }
    var partyLoaded by remember(partyId) { mutableStateOf(false) }
    var hits by remember(partyId) { mutableStateOf(listOf<RaidHitDoc>()) }

    LaunchedEffect(partyId) {
        val id = partyId
        if (id.isBlank()) {
            party = null
            partyLoaded = false
            hits = emptyList()
            return@LaunchedEffect
        }
        launch { CoopRepo.watchParty(id).collect { p -> partyLoaded = true; party = p } }
        launch { CoopRepo.watchHits(id).collect { h -> hits = h } }
    }

    // Party gone: closed by the creator, or I was removed.
    LaunchedEffect(partyLoaded, party, partyId) {
        if (partyId.isNotBlank() && partyLoaded && party == null) {
            prefs.partyId = ""
            prefs.partyWeek = ""
            partyId = ""
            onNotice("You are no longer in that party.")
        }
    }

    // ---- Friends: lookup / scan / send ----
    var lookupText by remember { mutableStateOf("") }
    var lookupBusy by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<CodeInfo?>(null) }
    var joinText by remember { mutableStateOf("") }

    fun doFriendLookup(raw: String) {
        val u = uid ?: return
        val c = CoopMath.normalizeCode(raw)
        if (!CoopMath.isCode(c)) {
            onNotice("That does not look like a friend code (8 letters and numbers).")
            return
        }
        scope.launch {
            lookupBusy = true
            runCatching { CoopRepo.lookupCode(c) }
                .onSuccess { info ->
                    when {
                        info == null -> {
                            found = null
                            onNotice("No one is using that code. It may have been replaced by a newer one.")
                        }
                        info.uid == u -> {
                            found = null
                            onNotice("That is your own code. Share it with a friend.")
                        }
                        else -> {
                            found = info
                            onNotice(null)
                        }
                    }
                }
                .onFailure {
                    found = null
                    onNotice("Lookup failed: ${friendlyError(it)}")
                }
            lookupBusy = false
        }
    }

    fun doSendRequest(target: CodeInfo) {
        val u = uid ?: return
        val existing = friendships.firstOrNull { f -> u in f.members && target.uid in f.members }
        if (existing != null) {
            found = null
            onNotice(
                when {
                    existing.accepted -> "You and ${target.nick} are already friends."
                    existing.isOutgoing(u) -> "You already sent ${target.nick} a request. Waiting for them to accept."
                    else -> "${target.nick} already sent you a request. Accept it below."
                },
            )
            return
        }
        scope.launch {
            busy = true
            runCatching { CoopRepo.sendRequest(u, nick, colour, target) }
                .onSuccess {
                    found = null
                    lookupText = ""
                    onNotice("Request sent to ${target.nick}. Nothing happens until they accept.")
                }
                .onFailure { onNotice("Could not send the request: ${friendlyError(it)}") }
            busy = false
        }
    }

    // ---- Party actions ----
    fun createParty() {
        val u = uid ?: return
        scope.launch {
            busy = true
            val (ws, we) = CoopMath.weekRange()
            runCatching { CoopRepo.createParty(u, nick, colour, ws, we) }
                .onSuccess { id ->
                    prefs.partyId = id
                    prefs.partyWeek = ws
                    partyId = id
                    onNotice("Party created. Make an invite to bring friends in.")
                }
                .onFailure { onNotice("Could not create the party: ${friendlyError(it)}") }
            busy = false
        }
    }

    fun joinWithCode(raw: String) {
        val u = uid ?: return
        val c = CoopMath.normalizeCode(raw)
        if (!CoopMath.isCode(c)) {
            onNotice("That does not look like a party invite code (8 letters and numbers).")
            return
        }
        scope.launch {
            busy = true
            var denied = false
            var failed = false
            val partyKey = runCatching { CoopRepo.lookupInvite(c) }
                .onFailure { err ->
                    failed = true
                    denied = err is com.google.firebase.firestore.FirebaseFirestoreException &&
                        err.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
                }
                .getOrNull()
            if (partyKey == null) {
                onNotice(
                    when {
                        denied -> "That invite has expired (invites last 10 minutes). Ask for a new one."
                        failed -> "Could not check the invite. Check your internet and try again."
                        else -> "That invite does not exist. Ask for a new one."
                    },
                )
            } else {
                runCatching { CoopRepo.joinParty(partyKey, u, nick, colour) }
                    .onSuccess {
                        prefs.partyId = partyKey
                        joinText = ""
                        partyId = partyKey
                        onNotice("You joined the party.")
                    }
                    .onFailure {
                        onNotice("Could not join: the invite expired, the party is full (5 members) or it was closed.")
                    }
            }
            busy = false
        }
    }

    // ---- Codes ----------------------------------------------------------------
    if (uid == null) {
        Text("Connecting to Firebase...", style = MaterialTheme.typography.bodyMedium, color = CL.SandMuted)
        return
    }
    val me = uid!!

    // ---- Profile card -----------------------------------------------------------
    ProfileCard(
        nick = nick,
        colour = colour,
        code = code,
        busy = busy,
        onRegenerate = {
            scope.launch {
                busy = true
                runCatching { CoopRepo.newProfileCode(me, code, nick, colour) }
                    .onSuccess {
                        code = it
                        prefs.code = it
                        onNotice("New code made. Your old code no longer works.")
                    }
                    .onFailure { onNotice("Could not make a new code: ${friendlyError(it)}") }
                busy = false
            }
        },
    )

    // ---- Add a friend -------------------------------------------------------------
    val f = found
    NotchedCard(radius = 22.dp, contentPadding = PaddingValues(16.dp)) {
        Text("Add a friend", style = MaterialTheme.typography.titleMedium, color = CL.Sand, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Type their 8-character code or scan their QR. A lookup only shows their nickname and colour.",
            style = MaterialTheme.typography.bodySmall,
            color = CL.SandMuted,
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoopTextField(
                value = lookupText,
                onValueChange = { lookupText = it.uppercase().take(12) },
                placeholder = "Friend code",
                enabled = !lookupBusy,
                uppercase = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            SecondaryButton(
                text = if (lookupBusy) "..." else "Look up",
                onClick = { doFriendLookup(lookupText) },
                enabled = !lookupBusy && lookupText.isNotBlank(),
            )
        }
        Spacer(Modifier.height(8.dp))
        SecondaryButton(
            text = "Scan a friend QR",
            icon = AppIcons.Person,
            onClick = {
                launchQrScan(
                    context = context,
                    onText = { text ->
                        val c = CoopQr.parseFriend(text)
                        if (c == null) onNotice("That QR is not a CampusLinx friend code.")
                        else {
                            lookupText = c
                            doFriendLookup(c)
                        }
                    },
                    onError = { onNotice(it) },
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )
        if (f != null) {
            Spacer(Modifier.height(12.dp))
            NotchedCard(radius = 18.dp, containerColor = CL.DuskRaised, borderColor = CL.CoronaSoft, contentPadding = PaddingValues(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ColourDot(f.colour, 22.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Found ${f.nick}", style = MaterialTheme.typography.titleSmall, color = CL.Sand, fontWeight = FontWeight.SemiBold)
                        Text("Send a request? They have to accept it.", style = MaterialTheme.typography.bodySmall, color = CL.SandMuted)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton(
                        text = "Send request",
                        onClick = { doSendRequest(f) },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                    )
                    SecondaryButton(
                        text = "Cancel",
                        onClick = { found = null },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    // ---- Requests + friends ---------------------------------------------------------
    val incoming = friendships.filter { it.isIncoming(me) }
    val outgoing = friendships.filter { it.isOutgoing(me) && !it.accepted }
    val friends = friendships.filter { it.accepted }

    if (incoming.isNotEmpty()) {
        NotchedCard(radius = 22.dp, contentPadding = PaddingValues(16.dp)) {
            Text("Friend requests", style = MaterialTheme.typography.titleMedium, color = CL.Sand, fontWeight = FontWeight.SemiBold)
            incoming.forEach { fr ->
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ColourDot(fr.fromColour, 20.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(fr.fromNick, style = MaterialTheme.typography.titleSmall, color = CL.Sand, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("wants to be friends", style = MaterialTheme.typography.bodySmall, color = CL.SandMuted)
                    }
                    TextAction("Decline", CL.SandMuted, enabled = !busy) {
                        scope.launch {
                            busy = true
                            runCatching { CoopRepo.deleteFriendship(fr.id) }
                                .onFailure { onNotice("Could not decline: ${friendlyError(it)}") }
                            busy = false
                        }
                    }
                    TextAction("Accept", CL.Corona, enabled = !busy) {
                        scope.launch {
                            busy = true
                            runCatching { CoopRepo.acceptRequest(fr.id, nick, colour) }
                                .onSuccess {
                                    haptics.confirm()
                                    onNotice("You and ${fr.fromNick} are now friends.")
                                }
                                .onFailure { onNotice("Could not accept: ${friendlyError(it)}") }
                            busy = false
                        }
                    }
                }
            }
        }
    }

    if (outgoing.isNotEmpty() || friends.isNotEmpty()) {
        NotchedCard(radius = 22.dp, contentPadding = PaddingValues(16.dp)) {
            Text("Friends", style = MaterialTheme.typography.titleMedium, color = CL.Sand, fontWeight = FontWeight.SemiBold)
            if (friends.isEmpty() && outgoing.isNotEmpty()) {
                Text("No friends yet.", style = MaterialTheme.typography.bodySmall, color = CL.SandMuted)
            }
            friends.forEach { fr ->
                var confirmBlock by remember(fr.id) { mutableStateOf(false) }
                val otherNick = fr.otherNick(me)
                Spacer(Modifier.height(8.dp))
                if (confirmBlock) {
                    Text(
                        text = "Block $otherNick? They will be removed from your friends and cannot send you a request again. If you share a party, the creator can still remove them.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CL.SandMuted,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextAction("Cancel", CL.SandMuted) { confirmBlock = false }
                        TextAction("Block", CL.Flare, enabled = !busy) {
                            scope.launch {
                                busy = true
                                runCatching { CoopRepo.blockUser(me, fr.otherUid(me), fr.id) }
                                    .onSuccess {
                                        confirmBlock = false
                                        onNotice("$otherNick is blocked and removed from your friends.")
                                    }
                                    .onFailure { onNotice("Could not block: ${friendlyError(it)}") }
                                busy = false
                            }
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ColourDot(fr.otherColour(me), 20.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = otherNick,
                            style = MaterialTheme.typography.titleSmall,
                            color = CL.Sand,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TextAction("Block", CL.SandMuted, enabled = !busy) { confirmBlock = true }
                        TextAction("Remove", CL.Flare, enabled = !busy) {
                            scope.launch {
                                busy = true
                                runCatching { CoopRepo.deleteFriendship(fr.id) }
                                    .onSuccess { onNotice("$otherNick is no longer your friend.") }
                                    .onFailure { onNotice("Could not remove: ${friendlyError(it)}") }
                                busy = false
                            }
                        }
                    }
                }
            }
            outgoing.forEach { fr ->
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ColourDot(fr.toColour ?: 0, 18.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "${fr.otherNick(me)} - waiting for them to accept",
                        style = MaterialTheme.typography.bodySmall,
                        color = CL.SandMuted,
                        modifier = Modifier.weight(1f),
                    )
                    TextAction("Cancel", CL.SandMuted, enabled = !busy) {
                        scope.launch {
                            busy = true
                            runCatching { CoopRepo.deleteFriendship(fr.id) }
                            busy = false
                        }
                    }
                }
            }
        }
    }

    // ---- Party ------------------------------------------------------------------------
    val p = party
    if (partyId.isBlank()) {
        NotchedCard(radius = 22.dp, contentPadding = PaddingValues(16.dp)) {
            Text("Party", style = MaterialTheme.typography.titleMedium, color = CL.Sand, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "A party has up to 5 friends. Each week the Eclipse has 8 hits of health for every member. " +
                    "You need an invite (or to create a party) to start.",
                style = MaterialTheme.typography.bodySmall,
                color = CL.SandMuted,
            )
            Spacer(Modifier.height(10.dp))
            PrimaryButton(
                text = "Create a party",
                onClick = { createParty() },
                icon = AppIcons.Plus,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CoopTextField(
                    value = joinText,
                    onValueChange = { joinText = it.uppercase().take(12) },
                    placeholder = "Invite code",
                    enabled = !busy,
                    uppercase = true,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                SecondaryButton(
                    text = "Join",
                    onClick = { joinWithCode(joinText) },
                    enabled = !busy && joinText.isNotBlank(),
                )
            }
            Spacer(Modifier.height(8.dp))
            SecondaryButton(
                text = "Scan invite QR",
                icon = AppIcons.Person,
                enabled = !busy,
                onClick = {
                    launchQrScan(
                        context = context,
                        onText = { text ->
                            val c = CoopQr.parseInvite(text)
                            if (c == null) onNotice("That QR is not a CampusLinx party invite.")
                            else {
                                joinText = c
                                joinWithCode(c)
                            }
                        },
                        onError = { onNotice(it) },
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    } else if (p == null) {
        Text("Opening your party...", style = MaterialTheme.typography.bodyMedium, color = CL.SandMuted)
    } else {
        key(p.id, p.weekStart) {
            PartyView(
                party = p,
                myUid = me,
                hits = hits,
                prefs = prefs,
                hapticsOn = hapticsOn,
                busy = busy,
                nowMillis = nowMillis,
                onInvite = {
                    scope.launch {
                        busy = true
                        runCatching { CoopRepo.makeInvite(p.id, p.inviteCode) }
                            .onSuccess { haptics.click(); onNotice(null) }
                            .onFailure { onNotice("Could not make an invite: ${friendlyError(it)}") }
                        busy = false
                    }
                },
                onKick = { target ->
                    scope.launch {
                        busy = true
                        runCatching { CoopRepo.kickMember(p.id, target.uid) }
                            .onSuccess { onNotice("${target.nick} was removed from the party.") }
                            .onFailure { onNotice("Could not remove ${target.nick}: ${friendlyError(it)}") }
                        busy = false
                    }
                },
                onLeave = {
                    scope.launch {
                        busy = true
                        runCatching { CoopRepo.leaveParty(p.id, me) }
                            .onSuccess {
                                prefs.partyId = ""
                                prefs.partyWeek = ""
                                partyId = ""
                                onNotice("You left the party.")
                            }
                            .onFailure { onNotice("Could not leave: ${friendlyError(it)}") }
                        busy = false
                    }
                },
                onClose = {
                    scope.launch {
                        busy = true
                        runCatching { CoopRepo.deleteParty(p.id, p.inviteCode) }
                            .onSuccess {
                                prefs.partyId = ""
                                prefs.partyWeek = ""
                                partyId = ""
                                onNotice("The party was closed for everyone.")
                            }
                            .onFailure { onNotice("Could not close the party: ${friendlyError(it)}") }
                        busy = false
                    }
                },
                onNotice = { onNotice(it) },
            )
        }
    }

    // ---- Delete my data / turn co-op off -------------------------------------------------
    var confirmDelete by remember { mutableStateOf(false) }
    NotchedCard(radius = 18.dp, containerColor = CL.DuskDeep, contentPadding = PaddingValues(16.dp)) {
        Text("Turn off co-op", style = MaterialTheme.typography.titleSmall, color = CL.Sand, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Deletes your friend code, friend requests, friendships, block list, your place in the party " +
                "(the whole party if you created it) and your focus session, then forgets your co-op name on this phone. " +
                "Raid hits already landed stay on the party board. This cannot be undone.",
            style = MaterialTheme.typography.bodySmall,
            color = CL.SandMuted,
        )
        Spacer(Modifier.height(8.dp))
        if (!confirmDelete) {
            SecondaryButton(
                text = "Turn off co-op and delete my data",
                onClick = { confirmDelete = true },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Text("Delete everything listed above?", style = MaterialTheme.typography.titleSmall, color = CL.Flare, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(
                    text = "Keep my data",
                    onClick = { confirmDelete = false },
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                )
                PrimaryButton(
                    text = "Yes, delete",
                    onClick = {
                        scope.launch {
                            busy = true
                            // Local data is always forgotten. If the server part could not finish
                            // (for example no internet), say so instead of claiming it is all gone.
                            val allRemoved = runCatching { CoopRepo.deleteMyData(me, code, partyId, prefs.activeSession()) }
                                .getOrDefault(false)
                            prefs.clearAll()
                            busy = false
                            confirmDelete = false
                            onNotice(
                                if (allRemoved) "Co-op is off and your co-op data was deleted."
                                else "Co-op is off on this phone, but some co-op data could not be removed from the server. Check your internet connection and try again.",
                            )
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Profile card (friend code + QR)
// ---------------------------------------------------------------------------------------------

@Composable
private fun ProfileCard(nick: String, colour: Int, code: String, busy: Boolean, onRegenerate: () -> Unit) {
    NotchedCard(radius = 22.dp, contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ColourDot(colour, 16.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                text = nick,
                style = MaterialTheme.typography.titleMedium,
                color = CL.Sand,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Pill("You", CL.Corona)
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Your friend code", style = MaterialTheme.typography.labelMedium, color = CL.SandMuted)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = code,
                    style = MaterialTheme.typography.headlineSmall,
                    color = CL.Corona,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.5.sp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Show the QR or read the code out. A lookup shows only your nickname and colour, and nothing is added until you accept.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CL.SandMuted,
                )
            }
            Spacer(Modifier.width(12.dp))
            QrImage(CoopQr.friendText(code), 104.dp)
        }
        Spacer(Modifier.height(12.dp))
        SecondaryButton(
            text = if (busy) "Working..." else "New code (the old one stops working)",
            onClick = onRegenerate,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Party view: members, invite, raid
// ---------------------------------------------------------------------------------------------

@Composable
private fun PartyView(
    party: Party,
    myUid: String,
    hits: List<RaidHitDoc>,
    prefs: CoopPrefs,
    hapticsOn: Boolean,
    busy: Boolean,
    nowMillis: Long,
    onInvite: () -> Unit,
    onKick: (Player) -> Unit,
    onLeave: () -> Unit,
    onClose: () -> Unit,
    onNotice: (String) -> Unit,
) {
    var confirmClose by remember(party.id) { mutableStateOf(false) }
    val iAmCreator = party.isCreator(myUid)
    val full = party.players.size >= CoopMath.MAX_MEMBERS

    NotchedCard(radius = 22.dp, contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Party", style = MaterialTheme.typography.titleMedium, color = CL.Sand, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Pill("${party.players.size} / ${CoopMath.MAX_MEMBERS}", if (full) CL.Aurora else CL.Corona)
        }
        Spacer(Modifier.height(6.dp))
        party.players.forEach { player ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ColourDot(player.colour, 18.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = player.nick,
                    style = MaterialTheme.typography.bodyLarge,
                    color = CL.Sand,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                when {
                    player.uid == myUid && iAmCreator -> Pill("You - creator", CL.Corona)
                    player.uid == myUid -> Pill("You", CL.Sand)
                    else -> if (iAmCreator) {
                        TextAction("Remove", CL.Flare, enabled = !busy) { onKick(player) }
                    }
                }
            }
        }

        Hairline()

        if (iAmCreator) {
            val inv = party.inviteCode
            val exp = party.inviteExpiresAtMillis ?: 0L
            val left = exp - nowMillis
            if (full) {
                Text("Your party is full (5 of 5). Land the weekly hits together!", style = MaterialTheme.typography.bodySmall, color = CL.SandMuted)
            } else if (inv != null && left > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Invite friends", style = MaterialTheme.typography.titleSmall, color = CL.Sand, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(2.dp))
                        Text(inv, style = MaterialTheme.typography.titleLarge, color = CL.Corona, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Expires in ${CoopMath.formatClock(left)} (invites last 10 minutes)",
                            style = MaterialTheme.typography.bodySmall,
                            color = CL.SandMuted,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    QrImage(CoopQr.inviteText(inv), 100.dp)
                }
            } else {
                Text(
                    text = "Make an invite when your friend is ready: the QR and code work for 10 minutes, then stop.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CL.SandMuted,
                )
            }
            if (!full) {
                Spacer(Modifier.height(10.dp))
                PrimaryButton(
                    text = if (inv != null && left > 0) "New invite (the old one stops working)" else "Make invite QR (10 min)",
                    onClick = onInvite,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            Text(
                text = "Only the creator can invite or remove members. You can leave at any time.",
                style = MaterialTheme.typography.bodySmall,
                color = CL.SandMuted,
            )
        }
    }

    // ---- Weekly raid ----------------------------------------------------------------
    RaidSection(
        party = party,
        myUid = myUid,
        hits = hits,
        prefs = prefs,
        hapticsOn = hapticsOn,
        nowMillis = nowMillis,
        onNotice = onNotice,
    )

    // ---- Leave / close ----------------------------------------------------------------
    if (iAmCreator) {
        if (!confirmClose) {
            SecondaryButton(
                text = "Close party (for everyone)",
                onClick = { confirmClose = true },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Text(
                text = "Close the party for all ${party.players.size} members? Everyone is removed and this week's raid with it.",
                style = MaterialTheme.typography.bodySmall,
                color = CL.SandMuted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(text = "Keep the party", onClick = { confirmClose = false }, enabled = !busy, modifier = Modifier.weight(1f))
                PrimaryButton(text = "Yes, close it", onClick = { confirmClose = false; onClose() }, enabled = !busy, modifier = Modifier.weight(1f))
            }
        }
    } else {
        SecondaryButton(
            text = "Leave party",
            onClick = onLeave,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Weekly raid: stage + boss health + focus session
// ---------------------------------------------------------------------------------------------

@Composable
private fun RaidSection(
    party: Party,
    myUid: String,
    hits: List<RaidHitDoc>,
    prefs: CoopPrefs,
    hapticsOn: Boolean,
    nowMillis: Long,
    onNotice: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics(hapticsOn)
    val members = party.players.size
    val me = party.players.firstOrNull { it.uid == myUid }

    val inWeek = remember(hits, party.weekStart, party.weekEnd) {
        hits.filter { it.day >= party.weekStart && it.day <= party.weekEnd }
            .sortedWith(compareBy({ it.atMillis }, { it.id }))
    }

    // ---- One unseen hit at a time; on (re)open replay at most 5 missed hits -----------------
    var queue by remember { mutableStateOf(listOf<RaidHitDoc>()) }
    var playing by remember { mutableStateOf<RaidHitDoc?>(null) }
    var seeded by remember { mutableStateOf(false) }

    LaunchedEffect(inWeek) {
        val seen = prefs.seenHits()
        val unseen = inWeek.filter { h -> h.id !in seen && h.id != playing?.id && queue.none { it.id == h.id } }
        if (!seeded) {
            seeded = true
            val first = unseen.take(CoopMath.replayLimit(unseen.size))
            unseen.drop(first.size).forEach { prefs.markHitSeen(it.id) }
            if (first.isNotEmpty()) queue = queue + first
        } else if (unseen.isNotEmpty()) {
            queue = queue + unseen
        }
    }
    LaunchedEffect(queue, playing) {
        if (playing == null && queue.isNotEmpty()) {
            playing = queue.first()
            queue = queue.drop(1)
        }
    }

    fun memberIndex(h: RaidHitDoc): Int {
        val i = party.players.indexOfFirst { it.uid == h.uid }
        return if (i >= 0) i else h.slot.coerceIn(0, (members - 1).coerceAtLeast(0))
    }

    // Health only drops as each hit finishes animating: hits still playing or waiting in the
    // queue are not counted yet, so several hits landing together tick the boss down one by one.
    val pendingIds = buildSet {
        playing?.let { add(it.id) }
        queue.forEach { add(it.id) }
    }
    val confirmed = inWeek.count { it.id !in pendingIds }
    val total = CoopMath.bossHealth(members)
    val left = CoopMath.hitsLeft(members, confirmed)
    val healthLeft = CoopMath.healthLeft(members, confirmed)
    val defeated = left <= 0

    // ---- Week end: the Eclipse laughs and a new week starts ----------------------------------
    val weekMsLeft = millisUntilWeekEnd(party.weekEnd, nowMillis)
    val weekOver = party.weekEnd.isNotBlank() && weekMsLeft <= 0L

    LaunchedEffect(party.id, party.weekStart, weekOver) {
        if (!weekOver) return@LaunchedEffect
        val (ws, we) = CoopMath.weekRange()
        if (ws <= party.weekStart) return@LaunchedEffect
        repeat(5) {
            val ok = runCatching { CoopRepo.rolloverWeek(party.id, ws, we) }.isSuccess
            if (ok) {
                haptics.longPress()
                onNotice("The week ended and the Eclipse got away. A new week begins: he is back at full health.")
                return@LaunchedEffect
            }
            delay(2500)
        }
    }

    // ---- Win unlocks the party skin (kept on this phone for this party + week) ---------------
    val skinKey = "${party.id}|${party.weekStart}"
    LaunchedEffect(defeated) {
        if (defeated && prefs.skinUnlocked != skinKey) {
            prefs.skinUnlocked = skinKey
            haptics.confirm()
            onNotice("The Eclipse is shattered! Party skin unlocked for this week.")
        }
    }

    // Running focus session of this party (kept in CoopPrefs so it survives leaving the screen).
    var session by remember { mutableStateOf(prefs.activeSession()?.takeIf { it.partyId == party.id }) }
    val focusMember = if (session != null) party.players.indexOfFirst { it.uid == myUid } else -1
    val focusProgress = session?.let { CoopMath.focusProgress(it.startedAtMillis, nowMillis) } ?: 0f

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        NotchedCard(radius = 22.dp, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Weekly raid", style = MaterialTheme.typography.titleMedium, color = CL.Sand, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Pill(if (defeated) "Defeated" else "Week in progress", if (defeated) CL.Aurora else CL.Corona)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = when {
                    weekOver -> "The week has ended. The Eclipse laughs and slips away - a new week is starting."
                    else -> "Week ${party.weekStart} to ${party.weekEnd} - ends in ${formatLeft(weekMsLeft)}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = CL.SandMuted,
            )

            Spacer(Modifier.height(10.dp))
            NotchedCard(radius = 18.dp, containerColor = CL.DuskDeep, borderColor = CL.Stroke, contentPadding = PaddingValues(6.dp)) {
                RaidStage(
                    members = members,
                    healthLeft = healthLeft,
                    hit = playing?.let { RaidHit(id = it.id, member = memberIndex(it)) },
                    onHitFinished = { id ->
                        if (playing?.id == id) {
                            prefs.markHitSeen(id)
                            playing = null
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    focusMember = focusMember,
                    focusProgress = focusProgress,
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Boss health", style = MaterialTheme.typography.titleSmall, color = CL.Sand, modifier = Modifier.weight(1f))
                Text(
                    text = if (defeated) "Defeated" else "$left of $total ${if (total == 1) "hit" else "hits"} left",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (defeated) CL.Aurora else CL.Corona,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(CL.Track),
            ) {
                if (healthLeft > 0f) {
                    Box(
                        Modifier
                            .fillMaxWidth(healthLeft.coerceIn(0f, 1f))
                            .height(8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(CL.Corona),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = when {
                    defeated -> "The Eclipse shattered into the sun. Party skin unlocked for this week. A new boss comes next week."
                    healthLeft > 0.5f -> "The Eclipse is laughing. Finish a 25-minute focus session to land a hit; 8 hits per member beat him."
                    else -> "The Eclipse has stopped laughing. Keep landing hits."
                },
                style = MaterialTheme.typography.bodySmall,
                color = CL.SandMuted,
            )
            if (defeated) {
                Spacer(Modifier.height(8.dp))
                Pill("Party skin unlocked", CL.Aurora)
            }
        }

        FocusCard(
            party = party,
            myUid = myUid,
            me = me,
            inWeek = inWeek,
            prefs = prefs,
            hapticsOn = hapticsOn,
            nowMillis = nowMillis,
            bossDefeated = defeated,
            session = session,
            onSessionChange = { session = it },
            onNotice = onNotice,
        )
    }
}

@Composable
private fun FocusCard(
    party: Party,
    myUid: String,
    me: Player?,
    inWeek: List<RaidHitDoc>,
    prefs: CoopPrefs,
    hapticsOn: Boolean,
    nowMillis: Long,
    bossDefeated: Boolean,
    session: FocusSession?,
    onSessionChange: (FocusSession?) -> Unit,
    onNotice: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics(hapticsOn)
    var busy by remember { mutableStateOf(false) }
    var staleSession by remember(party.id) { mutableStateOf<FocusSession?>(null) }

    val today = CoopMath.istDay(Instant.ofEpochMilli(nowMillis))
    val myTodayCount = inWeek.count { it.uid == myUid && it.day == today }
    val myWeekCount = inWeek.count { it.uid == myUid }

    NotchedCard(radius = 22.dp, contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Your focus session", style = MaterialTheme.typography.titleMedium, color = CL.Sand, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Pill("$myTodayCount / ${CoopMath.MAX_HITS_PER_DAY} today", if (myTodayCount >= CoopMath.MAX_HITS_PER_DAY) CL.Aurora else CL.Corona)
        }
        Spacer(Modifier.height(4.dp))

        val s = session
        if (s == null) {
            Text(
                text = "One finished 25-minute focus session = one hit. You can land up to ${CoopMath.MAX_HITS_PER_DAY} hits a day. " +
                    "You have landed $myWeekCount ${if (myWeekCount == 1) "hit" else "hits"} this week. The timer keeps running if you leave the app.",
                style = MaterialTheme.typography.bodySmall,
                color = CL.SandMuted,
            )
            Spacer(Modifier.height(10.dp))
            val nextN = CoopMath.nextHitNumber(myTodayCount)
            when {
                me == null -> Text("You are not a member of this party any more.", style = MaterialTheme.typography.bodySmall, color = CL.Flare)
                nextN == null -> Text(
                    text = "That is all ${CoopMath.MAX_HITS_PER_DAY} of your hits for today. Rest up and come back tomorrow!",
                    style = MaterialTheme.typography.bodySmall,
                    color = CL.Aurora,
                )
                bossDefeated -> Text(
                    text = "You already beat this week's Eclipse. A new one arrives on Sunday.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CL.Aurora,
                )
                else -> PrimaryButton(
                    text = "Start 25-minute focus",
                    icon = AppIcons.Play,
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            val hitId = CoopMath.hitId(myUid, today, nextN)
                            val result = runCatching { CoopRepo.startSession(hitId, myUid, today, nextN, party.id) }
                            val started = result.getOrNull()
                            // If the server already has this session (e.g. an earlier start's
                            // read-back failed or the phone was closed mid-call), carry on with it.
                            val other = if (started == null) CoopRepo.getMySession(hitId, myUid) else null
                            val recovery = other?.takeIf { it.partyId == party.id }
                            val stale = other?.takeIf { it.partyId != party.id }
                            val fresh = when {
                                started != null -> FocusSession(hitId = hitId, startedAtMillis = started, partyId = party.id, day = today, n = nextN)
                                recovery != null -> recovery
                                else -> null
                            }
                            if (fresh != null) {
                                staleSession = null
                                prefs.setActiveSession(fresh)
                                onSessionChange(fresh)
                                haptics.click()
                                onNotice(
                                    if (recovery != null) "You already started this focus session. Carrying on with it."
                                    else "Focus session started. Your hit unlocks in 25:00.",
                                )
                            } else if (stale != null) {
                                staleSession = stale
                                onNotice("You have an unused focus session from a previous party. Discard it below to start a new one here.")
                            } else {
                                val msg = friendlyError(result.exceptionOrNull())
                                onNotice(
                                    if (msg.contains("refused")) {
                                        if (CoopMath.hitId(myUid, today, nextN - 1) in inWeek.map { it.id } || nextN == 0)
                                            "A session for this hit already exists. Finish it or cancel it (it unlocks at the 25:00 mark)."
                                        else "Could not start: land your previous hit for today first."
                                    } else "Could not start the focus session: $msg",
                                )
                            }
                            busy = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            val stale = staleSession
            if (stale != null) {
                Spacer(Modifier.height(8.dp))
                SecondaryButton(
                    text = "Discard unused session from previous party",
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            runCatching { CoopRepo.cancelSession(stale.hitId) }
                                .onSuccess {
                                    staleSession = null
                                    if (prefs.activeSession()?.hitId == stale.hitId) prefs.setActiveSession(null)
                                    onNotice("Old session discarded. You can start a new focus session now.")
                                }
                                .onFailure { onNotice("Could not discard the old session: ${friendlyError(it)}") }
                            busy = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            val remaining = CoopMath.focusRemainingMillis(s.startedAtMillis, nowMillis)
            val progress = CoopMath.focusProgress(s.startedAtMillis, nowMillis)
            val done = remaining <= 0L
            val ticks = CoopMath.focusTicks(s.startedAtMillis, nowMillis)
            var lastTicks by remember(s.hitId) { mutableIntStateOf(ticks) }

            // Tick haptics every 5 minutes of focus.
            LaunchedEffect(ticks) {
                if (ticks > lastTicks) haptics.click()
                lastTicks = ticks
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (done) "Focus complete!" else CoopMath.formatClock(remaining),
                        style = MaterialTheme.typography.headlineSmall,
                        color = if (done) CL.Aurora else CL.Sand,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = when {
                            done -> "Your hit is ready to land."
                            else -> "25 minutes of focus. The ring around your character fills as you go and ticks every 5 minutes ($ticks of 5 done)."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = CL.SandMuted,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Pill("${(progress.coerceIn(0f, 1f) * 100).toInt()}%", if (done) CL.Aurora else CL.Corona)
            }
            Spacer(Modifier.height(10.dp))

            if (done) {
                PrimaryButton(
                    text = if (busy) "Landing..." else "Land the hit",
                    icon = AppIcons.Check,
                    enabled = !busy && me != null,
                    onClick = {
                        val player = me ?: return@PrimaryButton
                        scope.launch {
                            busy = true
                            runCatching { CoopRepo.commitHit(party.id, s.hitId, myUid, s.day, s.n, player.colour) }
                                .onSuccess {
                                    prefs.setActiveSession(null)
                                    onSessionChange(null)
                                    haptics.confirm()
                                    onNotice("Hit landed!")
                                }
                                .onFailure { e ->
                                    val msg = friendlyError(e)
                                    onNotice(
                                        if (msg.contains("refused")) {
                                            "The server did not accept this hit (already landed, or the week changed)."
                                        } else "Could not land the hit: $msg",
                                    )
                                }
                            busy = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(8.dp))
            SecondaryButton(
                text = if (done) "Discard this hit" else "Cancel this session",
                enabled = !busy,
                onClick = {
                    scope.launch {
                        busy = true
                        runCatching { CoopRepo.cancelSession(s.hitId) }
                        prefs.setActiveSession(null)
                        onSessionChange(null)
                        onNotice(
                            if (done) "Hit discarded. You can start again." else "Session cancelled. Nothing was landed.",
                        )
                        busy = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Helpers
// ---------------------------------------------------------------------------------------------

/** Milliseconds from [nowMillis] until the end of [weekEnd] (the next day at 00:00 IST). */
private fun millisUntilWeekEnd(weekEnd: String, nowMillis: Long): Long = runCatching {
    LocalDate.parse(weekEnd).plusDays(1).atStartOfDay(CoopMath.IST).toInstant().toEpochMilli() - nowMillis
}.getOrDefault(0L).coerceAtLeast(0L)

private fun formatLeft(ms: Long): String {
    if (ms <= 0L) return "0m"
    val totalMinutes = ms / 60_000L
    val days = totalMinutes / (24 * 60)
    val hours = (totalMinutes % (24 * 60)) / 60
    val minutes = totalMinutes % 60
    return when {
        days > 0 -> "${days}d ${hours}h"
        hours > 0 -> "${hours}h ${minutes}m"
        else -> "${minutes}m"
    }
}

/** Turns a Firebase / network exception into a short line a student can understand. */
private fun friendlyError(t: Throwable?): String {
    val msg = (t?.message ?: t?.javaClass?.simpleName ?: "unknown error").replace('\n', ' ').trim()
    val upper = msg.uppercase()
    return when {
        "PERMISSION_DENIED" in upper || "PERMISSION DENIED" in upper -> "the server refused it (permission denied)"
        "UNAVAILABLE" in upper || "NETWORK" in upper || "TIMEOUT" in upper || "OFFLINE" in upper -> "no connection to Firebase, try again"
        "NOT_FOUND" in upper -> "it no longer exists"
        "ALREADY_EXISTS" in upper -> "it already exists"
        "RESOURCE_EXHAUSTED" in upper -> "too many requests, wait a minute"
        msg.length > 120 -> msg.take(120)
        else -> msg
    }
}

/** Opens the Google code scanner (no camera permission needed). Returns the QR text. */
private fun launchQrScan(context: Context, onText: (String) -> Unit, onError: (String) -> Unit) {
    try {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .enableAutoZoom()
            .build()
        val scanner = (context as? Activity)?.let { GmsBarcodeScanning.getClient(it, options) }
            ?: GmsBarcodeScanning.getClient(context, options)
        scanner.startScan()
            .addOnSuccessListener { barcode ->
                val raw = barcode.rawValue
                if (raw.isNullOrBlank()) onError("That QR code was empty. Try again.") else onText(raw)
            }
            .addOnCanceledListener { }
            .addOnFailureListener { e -> onError("Scanner not available: ${friendlyError(e)}") }
    } catch (e: Exception) {
        onError("Scanner not available: ${friendlyError(e)}")
    }
}
