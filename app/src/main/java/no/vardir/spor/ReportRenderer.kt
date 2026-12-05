package no.vardir.spor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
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
 * Lays out report blocks on A4 pages and writes a PDF. Photos are decoded as upright, downscaled copies,
 * so numbered markers line up with their normalized coordinates. Originals are only read.
 */
internal class ReportRenderer(private val photo: (String) -> File, private val footer: String) {
    private val pageWidth = 595
    private val pageHeight = 842
    private val margin = 48f
    private val contentWidth = pageWidth - 2 * margin
    private val bottom = pageHeight - margin - 16f

    private val ink = 0xFF18241D.toInt()
    private val muted = 0xFF4B594E.toInt()
    private val green = 0xFF23533F.toInt()
    private val rule = 0xFFCED8CD.toInt()

    private fun paint(size: Float, color: Int = ink, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    private val titlePaint = paint(22f, bold = true)
    private val headingPaint = paint(15f, green, bold = true)
    private val stepPaint = paint(12.5f, bold = true)
    private val bodyPaint = paint(10.5f)
    private val mutedPaint = paint(9.5f, muted)
    private val labelPaint = paint(8.5f, muted, bold = true)
    private val noticePaint = paint(9.5f, 0xFF4A350F.toInt())
    private val markerPaint = paint(9f, 0xFFFFFFFF.toInt(), bold = true).apply { textAlign = Paint.Align.CENTER }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private lateinit var document: PdfDocument
    private var page: PdfDocument.Page? = null
    private lateinit var canvas: Canvas
    private var pageNumber = 0
    private var y = margin
    private val pageBitmaps = mutableListOf<Bitmap>()

    fun write(blocks: List<ReportBlock>, out: OutputStream) {
        document = PdfDocument()
        try {
            newPage()
            blocks.forEach(::draw)
            finishPage()
            document.writeTo(out)
        } finally {
            // Only now are the recorded pages written, so the photos can be released.
            page?.let { runCatching { document.finishPage(it) } }
            document.close()
            pageBitmaps.forEach { it.recycle() }
            pageBitmaps.clear()
        }
    }

    private fun draw(block: ReportBlock) {
        when (block) {
            is ReportBlock.Title -> text(block.text, titlePaint, after = 8f)
            is ReportBlock.Heading -> {
                ensure(72f)
                y += 16f
                text(block.text, headingPaint, after = 2f)
                if (block.detail.isNotEmpty()) text(block.detail, mutedPaint)
                y += 6f
            }
            is ReportBlock.StepHeading -> {
                ensure(96f)
                y += 10f
                stroke.color = rule
                stroke.strokeWidth = 0.75f
                canvas.drawLine(margin, y, margin + contentWidth, y, stroke)
                y += 10f
                text(block.text, stepPaint, after = 1f)
                text(block.time, mutedPaint, after = 6f)
            }
            is ReportBlock.Body -> text(block.text, if (block.muted) mutedPaint else bodyPaint, after = 6f)
            is ReportBlock.Field -> {
                ensure(30f)
                text(block.label.uppercase(), labelPaint, after = 1f)
                text(block.value, bodyPaint, after = 6f)
            }
            is ReportBlock.Notice -> notice(block.text)
            is ReportBlock.Photo -> photo(block)
        }
    }

    private fun layout(text: CharSequence, paint: TextPaint, width: Float): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width.toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.15f)
            .build()

    /** Draws text at the cursor, continuing on new pages. Each page gets only its own lines. */
    private fun text(text: String, paint: TextPaint, after: Float = 0f) {
        var rest: CharSequence = text
        while (rest.isNotEmpty()) {
            val layout = layout(rest, paint, contentWidth)
            val room = bottom - y
            if (layout.height <= room) {
                drawLayout(layout, margin)
                y += layout.height
                break
            }
            var fit = 0
            while (fit < layout.lineCount && layout.getLineBottom(fit) <= room) fit++
            if (fit == 0) {
                if (y <= margin) fit = 1 else { newPage(); continue }
            }
            val end = layout.getLineEnd(fit - 1)
            drawLayout(layout(rest.subSequence(0, end), paint, contentWidth), margin)
            rest = rest.subSequence(end, rest.length)
            newPage()
        }
        y += after
    }

    private fun drawLayout(layout: Layout, x: Float) {
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun notice(text: String) {
        val padding = 10f
        val layout = layout(text, noticePaint, contentWidth - 2 * padding)
        val height = layout.height + 2 * padding
        ensure(height)
        fill.color = 0xFFF8EAC8.toInt()
        canvas.drawRoundRect(RectF(margin, y, margin + contentWidth, y + height), 6f, 6f, fill)
        y += padding
        drawLayout(layout, margin + padding)
        y += layout.height + padding + 8f
    }

    private fun photo(block: ReportBlock.Photo) {
        val bitmap = decode(photo(block.name))
        if (bitmap == null) {
            notice("Photo missing or unreadable. The original was not found in Spor's storage or could not be decoded.")
            return
        }
        pageBitmaps += bitmap
        var width = contentWidth
        var height = width * bitmap.height / bitmap.width
        val maxHeight = 360f
        if (height > maxHeight) {
            width *= maxHeight / height
            height = maxHeight
        }
        ensure(height)
        val frame = RectF(margin, y, margin + width, y + height)
        canvas.drawBitmap(bitmap, null, frame, Paint(Paint.FILTER_BITMAP_FLAG))
        stroke.color = rule
        stroke.strokeWidth = 0.75f
        canvas.drawRect(frame, stroke)
        for (marker in block.markers) {
            val cx = frame.left + marker.x * width
            val cy = frame.top + marker.y * height
            fill.color = green
            canvas.drawCircle(cx, cy, 9f, fill)
            stroke.color = 0xFFFFFFFF.toInt()
            stroke.strokeWidth = 1.5f
            canvas.drawCircle(cx, cy, 9f, stroke)
            val baseline = cy - (markerPaint.descent() + markerPaint.ascent()) / 2
            canvas.drawText(marker.number.toString(), cx, baseline, markerPaint)
        }
        y += height + 8f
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
        if (y + space > bottom && y > margin) newPage()
    }

    private fun newPage() {
        finishPage()
        pageNumber++
        val next = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        page = next
        canvas = next.canvas
        y = margin
    }

    private fun finishPage() {
        val current = page ?: return
        val label = "Page $pageNumber"
        val name = TextUtils.ellipsize(footer, mutedPaint, contentWidth - mutedPaint.measureText(label) - 24f,
            TextUtils.TruncateAt.END)
        canvas.drawText(name, 0, name.length, margin, pageHeight - margin + 8f, mutedPaint)
        canvas.drawText(label, margin + contentWidth - mutedPaint.measureText(label), pageHeight - margin + 8f, mutedPaint)
        document.finishPage(current)
        page = null
        // Finished pages are only recorded: PdfDocument replays them in writeTo, so photos stay alive until then.
    }

    private companion object {
        const val MAX_PHOTO_PIXELS = 1000
    }
}
