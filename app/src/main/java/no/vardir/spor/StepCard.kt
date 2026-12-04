package no.vardir.spor

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.DateFormat
import java.util.Date

private sealed interface PhotoPreview {
    data object Loading : PhotoPreview
    data object Unavailable : PhotoPreview
    data class Ready(val bitmap: Bitmap) : PhotoPreview
}

@Composable
fun StepCard(vm: WorkModel, entry: RecordedStep, reverse: Boolean,
             editable: Boolean, onEdit: () -> Unit) {
    val step = entry.step
    var annotating by remember(step.id) { mutableStateOf(false) }
    var editingMarker by rememberSaveable(step.id) { mutableStateOf<String?>(null) }
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    Row(
        Modifier.fillMaxWidth().drawBehind {
            val rail = 16.dp.toPx()
            drawLine(scheme.outlineVariant, Offset(rail, 0f), Offset(rail, size.height + 13.dp.toPx()), 1.dp.toPx())
        },
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            Modifier.widthIn(min = 32.dp).padding(top = 15.dp),
            color = scheme.primaryContainer, contentColor = scheme.onPrimaryContainer,
            shape = MaterialTheme.shapes.small
        ) {
            Text(
                (step.ordinal + 1).toString().padStart(2, '0'),
                Modifier.padding(horizontal = 5.dp, vertical = 5.dp),
                style = MaterialTheme.typography.labelSmall,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
        Surface(Modifier.weight(1f), shape = shape, color = scheme.surface,
            border = BorderStroke(1.dp, scheme.outlineVariant)) {
            Column(Modifier.padding(horizontal = 15.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(step.title.ifBlank { if (step.photoName == null) "Note" else "Photo" },
                    style = MaterialTheme.typography.titleMedium)
                Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(step.capturedAt)),
                    style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                step.photoName?.let { name ->
                    var preview by remember(name) { mutableStateOf<PhotoPreview>(PhotoPreview.Loading) }
                    LaunchedEffect(vm, name) {
                        preview = withContext(Dispatchers.IO) {
                            try {
                                val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(vm.photo(name))) { decoder, info, _ ->
                                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                                    val dimension = maxOf(info.size.width, info.size.height)
                                    decoder.setTargetSampleSize(1 + (dimension - 1) / 1280)
                                }
                                PhotoPreview.Ready(bitmap)
                            } catch (_: IOException) {
                                PhotoPreview.Unavailable
                            } catch (_: IllegalArgumentException) {
                                PhotoPreview.Unavailable
                            }
                        }
                    }
                    val state = preview
                    if (state == PhotoPreview.Loading) {
                        Text("Loading photo…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (state == PhotoPreview.Unavailable) {
                        Text("Original photo is missing or unreadable.", color = MaterialTheme.colorScheme.error)
                    } else if (state is PhotoPreview.Ready) {
                        val photo = state.bitmap
                        Box(Modifier.fillMaxWidth().aspectRatio(photo.width.toFloat() / photo.height)
                            .clip(MaterialTheme.shapes.medium).testTag("marker-photo")) {
                            Image(photo.asImageBitmap(), "Recorded original photo",
                                Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
                            Canvas(Modifier.matchParentSize().pointerInput(annotating, editable, reverse) {
                                if (annotating && editable && !reverse) detectTapGestures { point ->
                                    if (size.width > 0 && size.height > 0)
                                        vm.marker(step.id, (point.x / size.width).coerceIn(0f, 1f),
                                            (point.y / size.height).coerceIn(0f, 1f))
                                }
                            }) {
                                val radius = 14.dp.toPx()
                                entry.markers.forEach { marker ->
                                    val center = Offset(marker.x * size.width, marker.y * size.height)
                                    drawCircle(Color.Black, radius + 2.dp.toPx(), center)
                                    drawCircle(Color(0xFFFFC857), radius, center)
                                    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                        color = android.graphics.Color.BLACK
                                        textSize = 13.dp.toPx()
                                        textAlign = android.graphics.Paint.Align.CENTER
                                        isFakeBoldText = true
                                    }
                                    drawContext.canvas.nativeCanvas.drawText(marker.number.toString(),
                                        center.x, center.y - (paint.ascent() + paint.descent()) / 2, paint)
                                }
                            }
                        }
                        if (!reverse && editable) TextButton(onClick = { annotating = !annotating }) {
                            Text(if (annotating) "Done adding markers" else "Add numbered marker")
                        }
                        if (annotating && editable && !reverse) Text("Tap the photo to place a marker.")
                    }
                }
                if (!annotating || reverse) {
                    val markers = if (reverse) entry.markers.filter { it.note.isNotBlank() } else entry.markers
                    if (markers.isNotEmpty()) {
                        MarkerNotes(markers.sortedBy { it.number }, reverse, vm.busy) { editingMarker = it }
                    }
                }
                if (step.notes.isNotBlank()) Text(step.notes, style = MaterialTheme.typography.bodyLarge)
                if (step.partsNote.isNotBlank()) {
                    Surface(color = scheme.surfaceContainerLow, shape = MaterialTheme.shapes.small) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
                            Text("Parts", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                            Text(step.partsNote, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if (reverse) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .toggleable(step.reviewed, enabled = !vm.busy, role = Role.Checkbox) { vm.review(step.id, it) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Checkbox(step.reviewed, onCheckedChange = null, enabled = !vm.busy, modifier = Modifier.padding(start = 4.dp))
                        Text("Restoration step reviewed", style = MaterialTheme.typography.labelLarge)
                    }
                } else if (editable) {
                    TextButton(onClick = onEdit) { Text("Edit step") }
                }
            }
        }
    }
    if (!reverse) {
        entry.markers.find { it.id == editingMarker }?.let { marker ->
            MarkerNoteDialog(marker, vm) { editingMarker = null }
        }
    }
}

@Composable
private fun MarkerNotes(markers: List<Marker>, readOnly: Boolean, busy: Boolean, onEdit: (String) -> Unit) {
    Text("Marker notes", style = MaterialTheme.typography.labelLarge)
    markers.forEach { marker ->
        val scheme = MaterialTheme.colorScheme
        val label = "Marker ${marker.number}"
        val details: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.Center) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                Text(marker.note.ifBlank { "Add note" }, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (readOnly) {
            Surface(color = scheme.surfaceContainerLow, shape = MaterialTheme.shapes.small, content = details)
        } else {
            Surface(
                onClick = { onEdit(marker.id) },
                enabled = !busy,
                color = scheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.small,
                content = details
            )
        }
    }
}
