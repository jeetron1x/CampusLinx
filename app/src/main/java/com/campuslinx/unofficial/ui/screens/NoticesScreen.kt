package com.campuslinx.unofficial.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.campuslinx.unofficial.data.SampleData
import com.campuslinx.unofficial.ui.components.AppIcons
import com.campuslinx.unofficial.ui.components.NotchedCard
import com.campuslinx.unofficial.ui.components.NotchCorner
import com.campuslinx.unofficial.ui.components.OverlayTopBar
import com.campuslinx.unofficial.ui.components.Pill
import com.campuslinx.unofficial.ui.components.PrimaryButton
import com.campuslinx.unofficial.ui.components.SampleChip
import com.campuslinx.unofficial.ui.components.SampleNote
import com.campuslinx.unofficial.ui.theme.CL

@Composable
fun NoticesScreen(
    onBack: () -> Unit,
    onOpenOfficial: () -> Unit,
) {
    BackHandler(onBack = onBack)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CL.NightIndigo)
            .windowInsetsPadding(WindowInsets.statusBars)
            .navigationBarsPadding(),
    ) {
        OverlayTopBar(title = "Notices", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                PrimaryButton(
                    text = "Open official notice board",
                    onClick = onOpenOfficial,
                    icon = AppIcons.External,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                )
            }
            item {
                Text(
                    text = "Offline archive · Open the official board above for current notices and attachments.",
                    style = MaterialTheme.typography.labelSmall,
                    color = CL.SandFaint,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
            items(SampleData.notices, key = { it.title }) { notice ->
                NotchedCard(
                    radius = 16.dp,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Pill(notice.category, CL.Lagoon)
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = notice.date,
                            style = MaterialTheme.typography.labelMedium,
                            color = CL.Marigold,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = notice.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = CL.Sand,
                    )
                }
            }
        }
    }
}
