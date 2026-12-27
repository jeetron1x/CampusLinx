package com.campuslinx.unofficial.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.campuslinx.unofficial.data.TimetableSlot
import com.campuslinx.unofficial.ui.components.AppIcons
import com.campuslinx.unofficial.ui.components.NotchedCard
import com.campuslinx.unofficial.ui.components.NotchedShape
import com.campuslinx.unofficial.ui.components.NotchCorner
import com.campuslinx.unofficial.ui.components.ScreenHeader
import com.campuslinx.unofficial.ui.components.SecondaryButton
import com.campuslinx.unofficial.ui.theme.CL
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CalendarScreen(
    schedule: List<TimetableSlot>,
    reminders: Map<LocalDate, List<String>>,
    onAddReminder: (LocalDate, String) -> Unit,
    onRemoveReminder: (LocalDate, String) -> Unit,
    onOpenOfficialCalendar: () -> Unit,
) {
    val today = remember { LocalDate.now() }
    // A week behind and two weeks ahead of today.
    val days = remember(today) { (-7L..14L).map { today.plusDays(it) } }
    val todayIndex = days.indexOf(today).coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = todayIndex, initialFirstVisibleItemScrollOffset = 0)
    var dialogDate by remember { mutableStateOf<LocalDate?>(null) }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
            ScreenHeader(
                eyebrow = "Calendar",
                title = "Calendar",
                subtitle = "Weekly timetable and reminders. Long-press a day to add a reminder.",
            )
            Spacer(Modifier.height(10.dp))
            SecondaryButton(
                text = "Official academic calendar",
                onClick = onOpenOfficialCalendar,
                icon = AppIcons.External,
            )
            Spacer(Modifier.height(12.dp))
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(days, key = { it.toString() }) { date ->
                DayCard(
                    date = date,
                    isToday = date == today,
                    classes = schedule.filter { it.dayOfWeek == date.dayOfWeek }.sortedBy { it.start }.map {
                        val room = if (it.room.isBlank()) "" else " · " + it.room
                        "${it.start}–${it.end}   ${it.subject}$room"
                    },
                    reminders = reminders[date].orEmpty(),
                    onLongPress = { dialogDate = date },
                    onRemoveReminder = { text -> onRemoveReminder(date, text) },
                )
            }
        }
    }

    val pending = dialogDate
    if (pending != null) {
        ReminderDialog(
            date = pending,
            onDismiss = { dialogDate = null },
            onSave = { text ->
                onAddReminder(pending, text)
                dialogDate = null
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DayCard(
    date: LocalDate,
    isToday: Boolean,
    classes: List<String>,
    reminders: List<String>,
    onLongPress: () -> Unit,
    onRemoveReminder: (String) -> Unit,
) {
    val shape = NotchedShape(radius = 18.dp, notch = 10.dp, corner = NotchCorner.TopEnd)
    val dateLabel = date.format(FULL_DATE)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(
                onClick = {},
                onLongClickLabel = "Add reminder",
                onLongClick = onLongPress,
            )
            .semantics { contentDescription = "$dateLabel${if (isToday) ", today" else ""}" },
    ) {
        NotchedCard(
            containerColor = if (isToday) CL.TempleBlueRaised else CL.TempleBlue,
            borderColor = if (isToday) CL.Marigold.copy(alpha = 0.75f) else CL.Stroke,
            radius = 18.dp,
            notch = 10.dp,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                // Date badge
                Column(
                    modifier = Modifier.width(50.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = date.format(SHORT_WEEKDAY).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isToday) CL.Marigold else CL.SandFaint,
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isToday) CL.Marigold else CL.TempleBlueDeep),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = date.dayOfMonth.toString(),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (isToday) CL.NightIndigo else CL.Sand,
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = date.format(SHORT_MONTH),
                        style = MaterialTheme.typography.labelSmall,
                        color = CL.SandFaint,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (isToday) "Today · ${date.format(FULL_WEEKDAY)}" else date.format(FULL_WEEKDAY),
                        style = MaterialTheme.typography.titleSmall,
                        color = if (isToday) CL.Marigold else CL.Sand,
                    )
                    Spacer(Modifier.height(2.dp))
                    if (classes.isEmpty() && reminders.isEmpty()) {
                        Text(
                            text = "Long-press to add a reminder",
                            style = MaterialTheme.typography.bodySmall,
                            color = CL.SandFaint,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    classes.forEach { note ->
                        Row(
                            modifier = Modifier.padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = note,
                                style = MaterialTheme.typography.bodyMedium,
                                color = CL.SandMuted,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    reminders.forEach { reminder ->
                        Row(
                            modifier = Modifier.padding(top = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(CL.Marigold),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = reminder,
                                style = MaterialTheme.typography.bodyMedium,
                                color = CL.Sand,
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .combinedClickable(
                                        onClickLabel = "Remove reminder",
                                        role = Role.Button,
                                        onClick = { onRemoveReminder(reminder) },
                                    )
                                    .semantics { contentDescription = "Remove reminder: $reminder" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = AppIcons.Close,
                                    contentDescription = null,
                                    tint = CL.SandMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReminderDialog(
    date: LocalDate,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CL.TempleBlue,
        titleContentColor = CL.Sand,
        textContentColor = CL.SandMuted,
        shape = RoundedCornerShape(24.dp),
        title = {
            Column {
                Text("Add reminder", style = MaterialTheme.typography.titleLarge, color = CL.Sand)
                Text(
                    text = date.format(LONG_DATE),
                    style = MaterialTheme.typography.bodySmall,
                    color = CL.Marigold,
                )
            }
        },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { if (it.length <= 120) text = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                singleLine = true,
                placeholder = { Text("e.g. Submit DBMS assignment", color = CL.SandFaint) },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = CL.Sand,
                    unfocusedTextColor = CL.Sand,
                    cursorColor = CL.Marigold,
                    focusedContainerColor = CL.TempleBlueDeep,
                    unfocusedContainerColor = CL.TempleBlueDeep,
                    focusedBorderColor = CL.Marigold,
                    unfocusedBorderColor = CL.Stroke,
                    focusedPlaceholderColor = CL.SandFaint,
                    unfocusedPlaceholderColor = CL.SandFaint,
                ),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(text) },
                enabled = text.isNotBlank(),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = CL.Marigold,
                    disabledContentColor = CL.SandFaint,
                ),
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = CL.SandMuted),
            ) {
                Text("Cancel")
            }
        },
    )
}

private val FULL_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.US)
private val LONG_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.US)
private val FULL_WEEKDAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE", Locale.US)
private val SHORT_WEEKDAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE", Locale.US)
private val SHORT_MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM", Locale.US)
