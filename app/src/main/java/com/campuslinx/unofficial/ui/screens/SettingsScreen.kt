package com.campuslinx.unofficial.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.campuslinx.unofficial.R
import com.campuslinx.unofficial.ui.components.AppIcons
import com.campuslinx.unofficial.ui.components.NotchedCard
import com.campuslinx.unofficial.ui.components.OverlayTopBar
import com.campuslinx.unofficial.ui.components.PrimaryButton
import com.campuslinx.unofficial.ui.theme.CL

@Composable
fun SettingsScreen(
    hapticsOn: Boolean,
    wheelBreakOn: Boolean,
    secretsFound: Int,
    onHapticsChange: (Boolean) -> Unit,
    onWheelBreakChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onOpenPortal: () -> Unit,
    onOpenEclipseLab: () -> Unit = {},
    onOpenNightOwl: () -> Unit = {},
) {
    BackHandler(onBack = onBack)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CL.NightIndigo)
            .windowInsetsPadding(WindowInsets.statusBars)
            .navigationBarsPadding(),
    ) {
        OverlayTopBar(title = "Settings", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Motion & touch", style = MaterialTheme.typography.titleLarge, color = CL.Sand)
            NotchedCard(radius = 20.dp, notch = 12.dp, contentPadding = PaddingValues(0.dp)) {
                ToggleRow(
                    title = "Haptic feedback",
                    description = "Light ticks and presses you can feel while using the app.",
                    checked = hapticsOn,
                    onCheckedChange = onHapticsChange,
                )
                Box(
                    Modifier
                        .padding(horizontal = 16.dp)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(CL.Stroke),
                )
                ToggleRow(
                    title = "Wheel break animation",
                    description = "The wheel-break transition when switching bottom tabs.",
                    checked = wheelBreakOn,
                    onCheckedChange = onWheelBreakChange,
                )
            }
            Text(
                text = "Home follows these toggles. " +
                    "If your phone has animations turned off (or haptics are off in system settings), the app switches instantly and stays silent.",
                style = MaterialTheme.typography.bodySmall,
                color = CL.SandFaint,
            )

            Text(
                text = "Characters",
                style = MaterialTheme.typography.titleLarge,
                color = CL.Sand,
                modifier = Modifier.padding(top = 8.dp),
            )
            NotchedCard(radius = 20.dp, notch = 12.dp, contentPadding = PaddingValues(0.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClick = onOpenEclipseLab)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "The Eclipse",
                            style = MaterialTheme.typography.titleSmall,
                            color = CL.Sand,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Play with The Eclipse and four more characters: all seven states, poke, drag, and how they react to made-up attendance and exams.",
                            style = MaterialTheme.typography.bodySmall,
                            color = CL.SandMuted,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Open",
                        style = MaterialTheme.typography.labelLarge,
                        color = CL.Marigold,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Box(
                    Modifier
                        .padding(horizontal = 16.dp)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(CL.Stroke),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClick = onOpenNightOwl)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Night owl visit",
                            style = MaterialTheme.typography.titleSmall,
                            color = CL.Sand,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Open the night owl visit right now. It normally comes by itself between midnight and 4 am, at most once per night.",
                            style = MaterialTheme.typography.bodySmall,
                            color = CL.SandMuted,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Open",
                        style = MaterialTheme.typography.labelLarge,
                        color = CL.Marigold,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            NotchedCard(radius = 20.dp, notch = 12.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Secrets found", style = MaterialTheme.typography.titleSmall, color = CL.Sand, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = if (secretsFound == 0) "There are nine hidden moments in the app. Keep an eye on the sun."
                            else "Keep looking — the sun, the lamp-bearer, the seven horses and the calendar all have more.",
                            style = MaterialTheme.typography.bodySmall,
                            color = CL.SandMuted,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "$secretsFound of 9",
                        style = MaterialTheme.typography.titleMedium,
                        color = CL.Marigold,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(9) { i ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(6.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (i < secretsFound) CL.Marigold else CL.Track),
                        )
                    }
                }
            }

            Text(
                text = "About",
                style = MaterialTheme.typography.titleLarge,
                color = CL.Sand,
                modifier = Modifier.padding(top = 8.dp),
            )
            NotchedCard(radius = 20.dp, notch = 12.dp) {
                Image(
                    painter = painterResource(R.drawable.cl_logo_mark),
                    contentDescription = "CampusLinx logo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(104.dp)
                        .clip(RoundedCornerShape(22.dp)),
                )
                Spacer(Modifier.height(12.dp))
                Text("CampusLinx (Unofficial)", style = MaterialTheme.typography.titleMedium, color = CL.Sand)
                val ctx = androidx.compose.ui.platform.LocalContext.current
                val versionLabel = androidx.compose.runtime.remember(ctx) {
                    runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }
                        .getOrNull()?.takeIf { it.isNotBlank() } ?: "4.1.0"
                }
                Text(
                    text = "CampusLinx $versionLabel · jeetron1x",
                    style = MaterialTheme.typography.bodySmall,
                    color = CL.Marigold,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "An unofficial student app for ITER, SOA University, Bhubaneswar. " +
                        "Not affiliated with or endorsed by SOA University.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CL.SandMuted,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Sign in once in Portal · real data with your own student portal ID, password and captcha. " +
                        "Your profile, attendance, results and class timetable are then saved on this phone and refreshed about every 15–20 minutes while open, " +
                        "so they stay viewable even when the portal is down. Your password is never saved. " +
                        "The Notices tab links to the official ITER board and includes an offline archive.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CL.SandMuted,
                )
            }

            Text(
                text = "Privacy",
                style = MaterialTheme.typography.titleLarge,
                color = CL.Sand,
                modifier = Modifier.padding(top = 8.dp),
            )
            NotchedCard(radius = 20.dp, notch = 12.dp) {
                Text(
                    text = "In Portal · real data, your ID, password and captcha are sent straight to soaportals.com over HTTPS during sign-in. " +
                        "Your password is never saved. The portal session and downloaded records are encrypted on this device. Signing out clears the portal cache. Saved class schedules are kept separately. " +
                        "A timetable photo is read on this phone and is never uploaded; only the parsed classes are saved on this phone. " +
                        "Settings and calendar reminders stay on this phone. Optional co-op uses Firebase anonymous sign-in for nicknames, friends, parties and raids. Local multiplayer uses unencrypted connections on trusted Wi-Fi. Internet QR matches pass game traffic only over TLS/WebSocket through the configured relay host.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CL.SandMuted,
                )
                Spacer(Modifier.height(14.dp))
                PrimaryButton(
                    text = "Open official portal in Chrome",
                    onClick = onOpenPortal,
                    icon = AppIcons.External,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = CL.Sand,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = CL.SandMuted,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = CL.NightIndigo,
                checkedTrackColor = CL.Marigold,
                checkedBorderColor = CL.Marigold,
                uncheckedThumbColor = CL.SandMuted,
                uncheckedTrackColor = CL.TempleBlueDeep,
                uncheckedBorderColor = CL.Stroke,
            ),
        )
    }
}
