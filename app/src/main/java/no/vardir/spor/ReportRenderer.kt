package no.vardir.spor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import java.io.File
import java.io.OutputStream
import kotlin.math.roundToInt

/**
 * Lays out a [ProjectReport] on A4 pages in Spor's visual style and writes a PDF. Photos are decoded as upright,
 * downscaled copies, so numbered markers line up with their normalized coordinates. Originals are only read.
 */
internal class ReportRenderer(private val photo: (String) -> File) {
    private val pageWidth = 595
    private val pageHeight = 842
    private val margin = 44f
    private val contentWidth = pageWidth - 2 * margin
    private val bottom = pageHeight - 58f
    private val railX = margin + 15f
    private val stepX = margin + 44f
    private val stepWidth = contentWidth - 44f

    // Spor's light theme.
    private val ink = 0xFF18241D.toInt()
    private val muted = 0xFF4B594E.toInt()
    private val primary = 0xFF23533F.toInt()
    private val green = 0xFF18372D.toInt()
    private val lime = 0xFFCDE98D.toInt()
    private val mist = 0xFFD2DFD3.toInt()
    private val primaryContainer = 0xFFDDECCD.toInt()
    private val onPrimaryContainer = 0xFF17382B.toInt()
    private val secondaryContainer = 0xFFF8EAC8.toInt()
    private val onSecondaryContainer = 0xFF4A350F.toInt()
    private val surfaceVariant = 0xFFE8EDE3.toInt()
    private val outlineVariant = 0xFFCED8CD.toInt()
    private val white = 0xFFFFFFFF.toInt()

    private val regular = Typeface.create(Typeface.SANS_SERIF, 400, false)
    private val medium = Typeface.create(Typeface.SANS_SERIF, 500, false)
    private val bold = Typeface.create(Typeface.SANS_SERIF, 700, false)

    private fun paint(size: Float, color: Int, face: Typeface = regular, tracking: Float = 0f) =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = face
            letterSpacing = tracking
        }

    private val brandPaint = paint(8f, lime, bold, 0.14f)
    private val titlePaint = paint(27f, white, bold, -0.025f)
    private val descriptionPaint = paint(11f, mist)
    private val chipPaint = paint(8.5f, onPrimaryContainer, medium)
    private val factLabelPaint = paint(7.5f, muted, medium, 0.08f)
    private val factPaint = paint(9.5f, ink, medium)
    private val sectionPaint = paint(17f, ink, bold, -0.015f)
    private val countPaint = paint(9f, muted)
    private val cardTitlePaint = paint(11.5f, onSecondaryContainer, bold)
    private val cardLabelPaint = paint(7.5f, onSecondaryContainer, medium, 0.08f)
    private val cardValuePaint = paint(10.5f, onSecondaryContainer)
    private val disclaimerPaint = paint(8.5f, muted)
    private val stepNumberPaint = paint(8.5f, onPrimaryContainer, Typeface.MONOSPACE).apply { textAlign = Paint.Align.CENTER }
    private val stepTitlePaint = paint(13f, ink, bold, -0.01f)
    private val timePaint = paint(8.5f, muted)
    private val bodyPaint = paint(10.5f, ink)
    private val partsLabelPaint = paint(7.5f, muted, medium, 0.08f)
    private val partsPaint = paint(10f, ink)
    private val reviewedPaint = paint(9f, primary, medium)
    private val markerPaint = paint(8.5f, white, bold).apply { textAlign = Paint.Align.CENTER }
    private val missingPaint = paint(9.5f, onSecondaryContainer)
    private val runningPaint = paint(8f, muted)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private lateinit var document: PdfDocument
    private lateinit var canvas: Canvas
    private var page: PdfDocument.Page? = null
    private var pageNumber = 0
    private var y = margin
    private var top = margin
    private var name = ""
    private var railTop: Float? = null
    private val bitmaps = mutableListOf<Bitmap>()

    fun write(report: ProjectReport, out: OutputStream) {
        document = PdfDocument()
        name = report.name
        try {
            newPage()
            header(report)
            if (report.checkpoint.isNotEmpty()) checkpoint(report.checkpoint)
            timeline(report.steps)
            finishPage()
            document.writeTo(out)
        } finally {
            page?.let { runCatching { document.finishPage(it) } }
            document.close()
            // PdfDocument replays finished pages in writeTo, so photos must stay alive until now.
            bitmaps.forEach { it.recycle() }
            bitmaps.clear()
        }
    }

    // Header

    private fun header(report: ProjectReport) {
        val padding = 22f
        val inner = contentWidth - 2 * padding
        val title = layout(report.name, titlePaint, inner, spacing = 1.05f)
        val description = report.description.takeIf { it.isNotEmpty() }?.let { layout(it, descriptionPaint, inner) }
        val chipHeight = 17f
        val height = padding + 10f + 14f + title.height + (description?.let { 6f + it.height } ?: 0f) + 14f + chipHeight + padding
        val band = RectF(margin, y, margin + contentWidth, y + height)
        fill.color = green
        canvas.drawRoundRect(band, 18f, 18f, fill)

        var cursor = y + padding
        drawMark(margin + padding, cursor - 1f, 11f, lime)
        canvas.drawText("SPOR  ·  PROJECT RECORD", margin + padding + 17f, cursor + 8f, brandPaint)
        cursor += 10f + 14f
        draw(title, margin + padding, cursor)
        cursor += title.height
        if (description != null) {
            cursor += 6f
            draw(description, margin + padding, cursor)
            cursor += description.height
        }
        cursor += 14f
        chip(report.status, margin + padding, cursor, chipHeight, primaryContainer, chipPaint)
        y = band.bottom + 16f

        // Key facts in equal columns.
        val column = contentWidth / report.facts.size
        report.facts.forEachIndexed { index, (label, value) ->
            val x = margin + index * column
            canvas.drawText(label.uppercase(), x, y + 8f, factLabelPaint)
            val text = TextUtils.ellipsize(value, factPaint, column - 10f, TextUtils.TruncateAt.END)
            canvas.drawText(text, 0, text.length, x, y + 22f, factPaint)
        }
        y += 34f
        rule(margin, contentWidth)
        y += 12f

        val disclaimer = layout(REPORT_DISCLAIMER, disclaimerPaint, contentWidth - 24f)
        fill.color = surfaceVariant
        canvas.drawRoundRect(RectF(margin, y, margin + contentWidth, y + disclaimer.height + 18f), 10f, 10f, fill)
        draw(disclaimer, margin + 12f, y + 9f)
        y += disclaimer.height + 18f + 22f
    }

    private fun checkpoint(fields: List<Pair<String, String>>) {
        val padding = 16f
        val inner = contentWidth - 2 * padding
        val rows = fields.map { (label, value) -> label.uppercase() to layout(value, cardValuePaint, inner) }
        val height = padding + 15f + 8f + rows.sumOf { (_, value) -> 13.0 + value.height + 9.0 }.toFloat() - 9f + padding
        if (height <= bottom - top) {
            ensure(height)
            fill.color = secondaryContainer
            canvas.drawRoundRect(RectF(margin, y, margin + contentWidth, y + height), 14f, 14f, fill)
            var cursor = y + padding
            canvas.drawText("Last checkpoint", margin + padding, cursor + 11f, cardTitlePaint)
            cursor += 15f + 8f
            rows.forEach { (label, value) ->
                canvas.drawText(label, margin + padding, cursor + 8f, cardLabelPaint)
                cursor += 13f
                draw(value, margin + padding, cursor)
                cursor += value.height + 9f
            }
            y += height + 24f
        } else {
            // Too long for one card: fall back to flowing text.
            ensure(40f)
            canvas.drawText("Last checkpoint", margin, y + 11f, cardTitlePaint)
            y += 23f
            fields.forEach { (label, value) ->
                ensure(30f)
                canvas.drawText(label.uppercase(), margin, y + 8f, cardLabelPaint)
                y += 13f
                text(value, cardValuePaint, margin, contentWidth, after = 9f)
            }
            y += 15f
        }
    }

    // Timeline

    private fun timeline(steps: List<ReportStep>) {
        // Keep the heading with the start of the first step.
        ensure(26f + 40f + MIN_PHOTO_HEIGHT)
        canvas.drawText("Timeline", margin, y + 15f, sectionPaint)
        val count = if (steps.size == 1) "1 step" else "${steps.size} steps"
        canvas.drawText(count, margin + contentWidth - countPaint.measureText(count), y + 15f, countPaint)
        y += 26f
        if (steps.isEmpty()) {
            text("No recorded steps.", timePaint, margin, contentWidth)
            return
        }
        steps.forEach(::step)
    }

    private fun step(step: ReportStep) {
        val title = layout(step.title, stepTitlePaint, stepWidth)
        val bitmap = step.photoName?.let { decode(photo(it)) }
        bitmap?.let { bitmaps += it }
        var photoSize = bitmap?.let { fit(it) }
        val photoMissing = step.photoName != null && bitmap == null
        // Keep the heading with the photo, or with the first lines of text. Rather than leave a large gap,
        // shrink a photo that almost fits to the space that is left.
        val heading = title.height + 20f
        val room = bottom - y - heading - 10f
        val size = photoSize
        if (size != null && size.second > room && y > top && room >= MIN_PHOTO_HEIGHT) {
            photoSize = size.first * room / size.second to room
        } else {
            ensure(heading + (size?.second?.plus(10f) ?: 46f))
        }

        chip(step.number.toString().padStart(2, '0'), margin, y + 1f, 18f, primaryContainer, stepNumberPaint, width = 30f)
        railTop = y + 24f
        draw(title, stepX, y)
        y += title.height + 2f
        canvas.drawText(step.time, stepX, y + 9f, timePaint)
        y += 18f

        if (bitmap != null && photoSize != null) photo(bitmap, photoSize.first, photoSize.second, step.markers)
        if (photoMissing) missingPhoto()
        step.markers.filter { it.note.isNotBlank() }.forEach(::markerNote)
        if (step.notes.isNotEmpty()) text(step.notes, bodyPaint, stepX, stepWidth, after = 8f, spacing = 1.3f)
        if (step.partsNote.isNotEmpty()) parts(step.partsNote)
        if (step.reviewed) reviewed()

        closeRail(y - 4f)
        y += 18f
    }

    private fun fit(bitmap: Bitmap): Pair<Float, Float> {
        var width = stepWidth
        var height = width * bitmap.height / bitmap.width
        val maxHeight = 300f
        if (height > maxHeight) {
            width *= maxHeight / height
            height = maxHeight
        }
        return width to height
    }

    private fun photo(bitmap: Bitmap, width: Float, height: Float, markers: List<Marker>) {
        ensure(height)
        val frame = RectF(stepX, y, stepX + width, y + height)
        canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(frame, 10f, 10f, Path.Direction.CW) })
        canvas.drawBitmap(bitmap, null, frame, Paint(Paint.FILTER_BITMAP_FLAG))
        canvas.restore()
        for (marker in markers) marker(marker.number, frame.left + marker.x * width, frame.top + marker.y * height, 9.5f)
        y += height + 10f
    }

    private fun marker(number: Int, cx: Float, cy: Float, radius: Float) {
        fill.color = green
        canvas.drawCircle(cx, cy, radius, fill)
        stroke.color = white
        stroke.strokeWidth = 1.5f
        canvas.drawCircle(cx, cy, radius, stroke)
        val baseline = cy - (markerPaint.descent() + markerPaint.ascent()) / 2
        canvas.drawText(number.toString(), cx, baseline, markerPaint)
    }

    private fun markerNote(marker: Marker) {
        val note = layout(marker.note, bodyPaint, stepWidth - 24f)
        ensure(minOf(note.height.toFloat(), 30f))
        marker(marker.number, stepX + 8f, y + 7f, 8f)
        text(marker.note, bodyPaint, stepX + 24f, stepWidth - 24f, after = 6f)
    }

    private fun missingPhoto() {
        val message = layout("Photo missing or unreadable. The original was not found in Spor's storage or could not be decoded.",
            missingPaint, stepWidth - 24f)
        val height = message.height + 20f
        ensure(height)
        fill.color = secondaryContainer
        canvas.drawRoundRect(RectF(stepX, y, stepX + stepWidth, y + height), 10f, 10f, fill)
        draw(message, stepX + 12f, y + 10f)
        y += height + 10f
    }

    private fun parts(text: String) {
        val value = layout(text, partsPaint, stepWidth - 24f)
        val height = 10f + 11f + value.height + 10f
        if (height > bottom - top) {
            canvas.drawText("PARTS", stepX, y + 8f, partsLabelPaint)
            y += 13f
            text(text, partsPaint, stepX, stepWidth, after = 8f)
            return
        }
        ensure(height)
        fill.color = surfaceVariant
        canvas.drawRoundRect(RectF(stepX, y, stepX + stepWidth, y + height), 10f, 10f, fill)
        canvas.drawText("PARTS", stepX + 12f, y + 10f + 7f, partsLabelPaint)
        draw(value, stepX + 12f, y + 10f + 11f)
        y += height + 8f
    }

    private fun reviewed() {
        ensure(16f)
        stroke.color = primary
        stroke.strokeWidth = 1.6f
        stroke.strokeCap = Paint.Cap.ROUND
        stroke.strokeJoin = Paint.Join.ROUND
        canvas.drawPath(Path().apply {
            moveTo(stepX + 1f, y + 6.5f); lineTo(stepX + 4f, y + 9.5f); lineTo(stepX + 9.5f, y + 3f)
        }, stroke)
        stroke.strokeCap = Paint.Cap.BUTT
        canvas.drawText("Reviewed in reverse review", stepX + 15f, y + 10f, reviewedPaint)
        y += 18f
    }

    // Drawing helpers

    private fun layout(text: CharSequence, paint: TextPaint, width: Float, spacing: Float = 1.2f): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width.toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, spacing)
            .setIncludePad(false)
            .build()

    private fun draw(layout: Layout, x: Float, top: Float) {
        canvas.save()
        canvas.translate(x, top)
        layout.draw(canvas)
        canvas.restore()
    }

    /** Draws text at the cursor, continuing on new pages. Each page gets only its own lines. */
    private fun text(text: String, paint: TextPaint, x: Float, width: Float, after: Float = 0f, spacing: Float = 1.2f) {
        var rest: CharSequence = text
        while (rest.isNotEmpty()) {
            val layout = layout(rest, paint, width, spacing)
            val room = bottom - y
            if (layout.height <= room) {
                draw(layout, x, y)
                y += layout.height
                break
            }
            var fit = 0
            while (fit < layout.lineCount && layout.getLineBottom(fit) <= room) fit++
            if (fit == 0) {
                if (y <= top) fit = 1 else { newPage(); continue }
            }
            val end = layout.getLineEnd(fit - 1)
            draw(layout(rest.subSequence(0, end), paint, width, spacing), x, y)
            y += layout.getLineBottom(fit - 1)
            rest = rest.subSequence(end, rest.length)
            newPage()
        }
        y += after
    }

    private fun chip(text: String, x: Float, top: Float, height: Float, color: Int, paint: TextPaint, width: Float? = null) {
        val w = width ?: (paint.measureText(text) + 18f)
        fill.color = color
        canvas.drawRoundRect(RectF(x, top, x + w, top + height), 6f, 6f, fill)
        val baseline = top + height / 2 - (paint.descent() + paint.ascent()) / 2
        val textX = if (paint.textAlign == Paint.Align.CENTER) x + w / 2 else x + 9f
        canvas.drawText(text, textX, baseline, paint)
    }

    private fun rule(x: Float, width: Float) {
        stroke.color = outlineVariant
        stroke.strokeWidth = 0.75f
        canvas.drawLine(x, y, x + width, y, stroke)
    }

    /** Spor's notebook mark, as in the app. */
    private fun drawMark(x: Float, top: Float, size: Float, color: Int) {
        val u = size / 24f
        stroke.color = color
        stroke.strokeWidth = 1.8f * u
        canvas.drawRoundRect(RectF(x + 5 * u, top + 3 * u, x + 20 * u, top + 21 * u), 3 * u, 3 * u, stroke)
        for (line in listOf(8f, 12f, 16f)) canvas.drawLine(x + 2 * u, top + line * u, x + 7 * u, top + line * u, stroke)
        canvas.drawLine(x + 10 * u, top + 9 * u, x + 16 * u, top + 9 * u, stroke)
        canvas.drawLine(x + 10 * u, top + 13 * u, x + 14 * u, top + 13 * u, stroke)
    }

    private fun closeRail(end: Float) {
        val start = railTop ?: return
        if (end > start) {
            stroke.color = outlineVariant
            stroke.strokeWidth = 1f
            canvas.drawLine(railX, start, railX, end, stroke)
        }
        railTop = null
    }

    private fun decode(file: File): Bitmap? {
        if (!file.isFile) return null
        return try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                // PdfDocument keeps every page's drawing until writeTo, photos included, so keep them small.
                decoder.memorySizePolicy = ImageDecoder.MEMORY_POLICY_LOW_RAM
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > MAX_PHOTO_PIXELS) {
                    val scale = MAX_PHOTO_PIXELS.toFloat() / longest
                    decoder.setTargetSize(
                        (info.size.width * scale).roundToInt().coerceAtLeast(1),
                        (info.size.height * scale).roundToInt().coerceAtLeast(1)
                    )
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun ensure(space: Float) {
        if (y + space > bottom && y > top) newPage()
    }

    private fun newPage() {
        val continuing = railTop != null
        if (continuing) closeRail(y)
        finishPage()
        pageNumber++
        val next = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        page = next
        canvas = next.canvas
        y = margin
        if (pageNumber > 1) {
            // Running header on continuation pages.
            val label = TextUtils.ellipsize(name, runningPaint, contentWidth * 0.7f, TextUtils.TruncateAt.END)
            canvas.drawText(label, 0, label.length, margin, y + 8f, runningPaint)
            y += 16f
            rule(margin, contentWidth)
            y += 16f
        }
        top = y
        if (continuing) railTop = y
    }

    private fun finishPage() {
        val current = page ?: return
        val baseline = pageHeight - 30f
        drawMark(margin, baseline - 9f, 10f, muted)
        canvas.drawText("Spor project record", margin + 15f, baseline, runningPaint)
        val label = "Page $pageNumber"
        canvas.drawText(label, margin + contentWidth - runningPaint.measureText(label), baseline, runningPaint)
        document.finishPage(current)
        page = null
    }

    private companion object {
        const val MAX_PHOTO_PIXELS = 1000
        const val MIN_PHOTO_HEIGHT = 200f
    }
}
