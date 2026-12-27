package com.campuslinx.unofficial.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.campuslinx.unofficial.ui.components.AppIcons
import com.campuslinx.unofficial.ui.components.CircleIconButton
import com.campuslinx.unofficial.ui.components.IconChip
import com.campuslinx.unofficial.ui.components.NotchedShape
import com.campuslinx.unofficial.ui.components.NotchCorner
import com.campuslinx.unofficial.ui.theme.CL

/**
 * Items in the More sheet, in the order the prompt lists them.
 * "Exam schedule" is intentionally absent: no data source can fill it yet.
 */
enum class MoreItem(val label: String, val icon: ImageVector) {
    Notices("Notices", AppIcons.Bell),
    Portal("Portal · real data", AppIcons.Person),
    Curriculum("Curriculum", AppIcons.Book),
    Regulations("Regulations", AppIcons.Shield),
    Grievance("Grievance cell", AppIcons.Grievance),
    VideoLectures("Video lectures", AppIcons.Play),
    Settings("Settings", AppIcons.Settings),
    Adventure("Adventure", AppIcons.Play),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreSheet(
    onDismiss: () -> Unit,
    onOpen: (MoreItem) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CL.TempleBlue,
        contentColor = CL.Sand,
        scrimColor = CL.Scrim,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .width(44.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(CL.SandFaint),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("More", style = MaterialTheme.typography.headlineMedium, color = CL.Sand)
                    Text(
                        text = "ITER pages, settings and adventures.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CL.SandMuted,
                    )
                }
                CircleIconButton(
                    icon = AppIcons.Close,
                    contentDescription = "Close More sheet",
                    onClick = onDismiss,
                    tint = CL.Sand,
                    background = CL.TempleBlueRaised,
                )
            }
            Spacer(Modifier.height(16.dp))

            // Two-column grid, tiles filled row by row.
            val items = MoreItem.entries
            items.chunked(2).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    rowItems.forEach { item ->
                        MoreTile(
                            item = item,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpen(item) },
                        )
                    }
                    if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
            }

            Text(
                text = "Open Adventure to explore solo or raid with friends.",
                style = MaterialTheme.typography.bodySmall,
                color = CL.SandFaint,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun MoreTile(
    item: MoreItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(104.dp),
        shape = NotchedShape(radius = 18.dp, notch = 10.dp, corner = NotchCorner.TopEnd),
        color = CL.TempleBlueRaised,
        border = BorderStroke(1.dp, CL.Stroke),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            IconChip(icon = item.icon, size = 38.dp)
            Spacer(Modifier.height(10.dp))
            Text(
                text = item.label,
                style = MaterialTheme.typography.titleSmall,
                color = CL.Sand,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Official ITER links used by the More sheet and other screens. */
object OfficialLinks {
    const val NOTICES = "https://www.soa.ac.in/iter-news-and-events"
    const val ITER_HOME = "https://www.soa.ac.in/iter"
    const val PORTAL = "https://soaportals.com/StudentPortalSOA/#/"
    const val CALENDAR = "https://www.soa.ac.in/iter-academic-calendar-current"
    const val CURRICULUM = "https://www.soa.ac.in/academic-curriculum"
    const val REGULATIONS = "https://www.soa.ac.in/btech-academic-regulation"
    const val GRIEVANCE = "https://www.soa.ac.in/grievance-cell"
    const val VIDEOS = "https://www.soa.ac.in/video-lectures-2"

    fun forItem(item: MoreItem): String? = when (item) {
        MoreItem.Curriculum -> CURRICULUM
        MoreItem.Regulations -> REGULATIONS
        MoreItem.Grievance -> GRIEVANCE
        MoreItem.VideoLectures -> VIDEOS
        MoreItem.Notices, MoreItem.Settings, MoreItem.Portal, MoreItem.Adventure -> null
    }
}
