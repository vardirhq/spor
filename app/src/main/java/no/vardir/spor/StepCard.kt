package no.vardir.spor

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Step ${step.ordinal + 1}" + if (step.title.isNotBlank()) ": " + step.title else "",
                style = MaterialTheme.typography.titleMedium)
            Text(DateFormat.getDateTimeInstance().format(Date(step.capturedAt)),
                style = MaterialTheme.typography.labelMedium)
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
                    Box(Modifier.fillMaxWidth().aspectRatio(photo.width.toFloat() / photo.height)) {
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
            if (step.notes.isNotBlank()) Text(step.notes)
            if (reverse) Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(step.reviewed, { vm.review(step.id, it) }, enabled = !vm.busy)
                Text("Restoration step reviewed")
            } else if (editable) TextButton(onClick = onEdit) { Text("Edit notes") }
        }
    }
}
