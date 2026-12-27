package com.campuslinx.unofficial.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campuslinx.unofficial.data.OcrLine
import com.campuslinx.unofficial.data.Prefs
import com.campuslinx.unofficial.data.TimetableParser
import com.campuslinx.unofficial.data.TimetableSlot
import com.campuslinx.unofficial.ui.components.NotchedCard
import com.campuslinx.unofficial.ui.components.OverlayTopBar
import com.campuslinx.unofficial.ui.components.Pill
import com.campuslinx.unofficial.ui.components.PrimaryButton
import com.campuslinx.unofficial.ui.components.SecondaryButton
import com.campuslinx.unofficial.ui.theme.CL
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private sealed interface ImportPhase {
    data object Idle : ImportPhase
    data object Analyzing : ImportPhase
    data class Done(val slots: List<TimetableSlot>, val rawText: String) : ImportPhase
    data class Failed(val message: String) : ImportPhase
}

/**
 * Pick a photo / screenshot of the timetable, read its text on this phone
 * (Google ML Kit bundled text recognition, no network), parse it into classes, let the user
 * check or fix the list, then save it as the timetable Home uses for Today's classes.
 */
@Composable
fun TimetableScreen(
    prefs: Prefs,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved by prefs.timetable.collectAsStateWithLifecycle()

    var phase by remember { mutableStateOf<ImportPhase>(ImportPhase.Idle) }
    var editText by rememberSaveable { mutableStateOf("") }
    var preview by remember { mutableStateOf<List<TimetableSlot>>(emptyList()) }
    var showRaw by rememberSaveable { mutableStateOf(false) }
    var editError by remember { mutableStateOf("") }
    var savedFlash by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    fun analyze(uri: Uri) {
        phase = ImportPhase.Analyzing
        editError = ""
        showRaw = false
        scope.launch {
            try {
                val result = withContext(Dispatchers.Default) {
                    val bitmap = decodeTimetableBitmap(context, uri)
                    val text = recognizeText(bitmap)
                    bitmap.recycle()
                    text
                }
                val lines = ArrayList<OcrLine>()
                for (block in result.textBlocks) {
                    for (line in block.lines) {
                        val box = line.boundingBox ?: continue
                        lines.add(OcrLine(line.text, box.left, box.top, box.right, box.bottom))
                    }
                }
                val slots = TimetableParser.parse(lines)
                preview = slots
                editText = if (slots.isNotEmpty()) TimetableParser.formatLines(slots) else result.text
                phase = ImportPhase.Done(slots, result.text)
            } catch (e: OutOfMemoryError) {
                phase = ImportPhase.Failed("That picture is too large to read on this phone. Try a smaller screenshot or photo.")
            } catch (e: Exception) {
                phase = ImportPhase.Failed("Could not read the timetable from that picture. Try a clearer photo or a screenshot.")
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) analyze(uri)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CL.NightIndigo)
            .windowInsetsPadding(WindowInsets.statusBars)
            .navigationBarsPadding(),
    ) {
        OverlayTopBar(title = "Timetable from photo", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            NotchedCard(containerColor = CL.Dusk) {
                Text("Read on this phone", style = MaterialTheme.typography.titleSmall, color = CL.Sand)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Text in the picture is recognised with Google ML Kit on-device text recognition. The picture is not uploaded anywhere. You can check and fix the classes before saving.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CL.SandMuted,
                )
            }
            Spacer(Modifier.height(12.dp))

            if (saved.isNotEmpty()) {
                NotchedCard(containerColor = CL.Dusk) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Today's classes are using your timetable", style = MaterialTheme.typography.titleSmall, color = CL.Sand)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${saved.size} classes saved on this phone",
                                style = MaterialTheme.typography.bodySmall,
                                color = CL.SandMuted,
                            )
                        }
                        Pill("IMPORTED", CL.Aurora)
                    }
                    Spacer(Modifier.height(10.dp))
                    SecondaryButton(
                        text = "Remove imported timetable",
                        onClick = {
                            prefs.clearTimetable()
                            savedFlash = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(12.dp))
            }

            when (val p = phase) {
                is ImportPhase.Idle -> {
                    PrimaryButton(
                        text = "Choose timetable photo",
                        onClick = { picker.launch("image/*") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    if (savedFlash && saved.isEmpty()) {
                        NotchedCard(containerColor = CL.Aurora.copy(alpha = 0.10f), borderColor = CL.Aurora.copy(alpha = 0.4f)) {
                            Text(
                                text = "Timetable removed. Load a new schedule from the portal or a photo.",
                                style = MaterialTheme.typography.bodySmall,
                                color = CL.Sand,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    NotchedCard(containerColor = CL.Dusk) {
                        Text("For the best result", style = MaterialTheme.typography.titleSmall, color = CL.Sand)
                        Spacer(Modifier.height(6.dp))
                        listOf(
                            "Use a screenshot from your college app / PDF if you have one — it is the clearest.",
                            "Or a straight, well-lit photo with the whole table in the frame.",
                            "Day names (Mon…Sun) and times should be visible.",
                            "Plain lists work too, e.g. “Mon 9:00-10:00 Maths | Room 101”.",
                        ).forEach { tip ->
                            Row(Modifier.padding(vertical = 3.dp)) {
                                Text("•", color = CL.Marigold, style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.width(8.dp))
                                Text(tip, style = MaterialTheme.typography.bodySmall, color = CL.SandMuted)
                            }
                        }
                    }
                }

                is ImportPhase.Analyzing -> {
                    NotchedCard(containerColor = CL.Dusk) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                color = CL.Marigold,
                                strokeWidth = 2.5.dp,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("Reading the timetable…", style = MaterialTheme.typography.titleSmall, color = CL.Sand)
                                Text(
                                    text = "Recognising text on this phone. A few seconds.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CL.SandMuted,
                                )
                            }
                        }
                    }
                }

                is ImportPhase.Failed -> {
                    NotchedCard(containerColor = CL.Flare.copy(alpha = 0.10f), borderColor = CL.Flare.copy(alpha = 0.45f)) {
                        Text(p.message, style = MaterialTheme.typography.bodyMedium, color = CL.Sand)
                    }
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton(
                        text = "Choose another photo",
                        onClick = { picker.launch("image/*") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                is ImportPhase.Done -> {
                    val count = preview.size
                    NotchedCard(
                        containerColor = if (count > 0) CL.Dusk else CL.Corona.copy(alpha = 0.10f),
                        borderColor = if (count > 0) CL.Stroke else CL.Corona.copy(alpha = 0.45f),
                    ) {
                        Text(
                            text = if (count > 0) "$count classes found" else "No classes could be read automatically",
                            style = MaterialTheme.typography.titleSmall,
                            color = CL.Sand,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (count > 0) {
                                "Check the list below. You can edit the lines (one class per line) and tap Update preview."
                            } else {
                                "The text read from the picture is below. Rewrite it as one class per line, for example “Mon 9:00-10:00 Maths | Room 101”, then tap Update preview."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = CL.SandMuted,
                        )
                    }
                    Spacer(Modifier.height(12.dp))

                    if (preview.isNotEmpty()) {
                        preview.groupBy { it.day }.toSortedMap().forEach { (day, slots) ->
                            Text(
                                text = TimetableParser.dayLong(day),
                                style = MaterialTheme.typography.labelMedium,
                                color = CL.Marigold,
                                modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
                            )
                            slots.forEach { s ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 6.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(CL.TempleBlueRaised)
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "%02d:%02d–%02d:%02d".format(s.start.hour, s.start.minute, s.end.hour, s.end.minute),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CL.SandMuted,
                                        modifier = Modifier.width(92.dp),
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(s.subject, style = MaterialTheme.typography.bodyMedium, color = CL.Sand)
                                        if (s.room.isNotBlank()) {
                                            Text(s.room, style = MaterialTheme.typography.labelSmall, color = CL.SandMuted)
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }

                    Text("Edit classes (one per line)", style = MaterialTheme.typography.labelMedium, color = CL.SandMuted)
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(CL.TempleBlueRaised)
                            .border(1.dp, CL.Stroke, RoundedCornerShape(14.dp))
                            .padding(12.dp),
                    ) {
                        BasicTextField(
                            value = editText,
                            onValueChange = {
                                editText = it
                                editError = ""
                            },
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                color = CL.Sand,
                                fontFamily = FontFamily.Monospace,
                            ),
                            cursorBrush = SolidColor(CL.Marigold),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 110.dp),
                        )
                    }
                    if (editError.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(editError, style = MaterialTheme.typography.bodySmall, color = CL.Flare)
                    }
                    Spacer(Modifier.height(10.dp))
                    SecondaryButton(
                        text = "Update preview",
                        onClick = {
                            val parsed = TimetableParser.parseText(editText)
                            preview = parsed
                            if (parsed.isNotEmpty()) {
                                // Normalise the text so the user sees exactly what will be saved.
                                editText = TimetableParser.formatLines(parsed)
                                editError = ""
                            } else {
                                editError = "No classes found in these lines. Use e.g. “Mon 9:00-10:00 Maths | Room 101”."
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton(
                        text = if (preview.isEmpty()) "Save timetable" else "Save to Today's classes (${preview.size})",
                        onClick = {
                            val parsed = TimetableParser.parseText(editText)
                            val final = if (parsed.isNotEmpty()) parsed else preview
                            if (final.isEmpty()) {
                                editError = "No classes to save yet. Add at least one line like “Mon 9:00-10:00 Maths | Room 101”."
                            } else {
                                prefs.saveTimetable(final)
                                onBack()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton(
                        text = "Choose another photo",
                        onClick = { picker.launch("image/*") },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Spacer(Modifier.height(10.dp))
                    SecondaryButton(
                        text = if (showRaw) "Hide text read from the picture" else "Show text read from the picture",
                        onClick = { showRaw = !showRaw },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (showRaw) {
                        Spacer(Modifier.height(8.dp))
                        NotchedCard(containerColor = CL.Dusk) {
                            Text(
                                text = p.rawText.ifBlank { "(no text was recognised)" },
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = CL.SandMuted,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

/** Decodes the picked picture, downscaled to at most ~2200 px on the long side (keeps OCR fast). */
private fun decodeTimetableBitmap(context: android.content.Context, uri: Uri): Bitmap {
    if (Build.VERSION.SDK_INT >= 28) {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val long = maxOf(info.size.width, info.size.height).coerceAtLeast(1)
            var sample = 1
            while (long / sample > 2200) sample *= 2
            if (sample > 1) decoder.setTargetSampleSize(sample)
        }
    }
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    val long = maxOf(bounds.outWidth, bounds.outHeight)
    while (long / sample > 2200) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        ?: throw IllegalStateException("Could not open the picture")
}

private suspend fun recognizeText(bitmap: Bitmap): com.google.mlkit.vision.text.Text =
    suspendCancellableCoroutine { cont ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { result ->
                runCatching { recognizer.close() }
                if (cont.isActive) cont.resume(result)
            }
            .addOnFailureListener { e ->
                runCatching { recognizer.close() }
                if (cont.isActive) cont.resumeWithException(e)
            }
    }
