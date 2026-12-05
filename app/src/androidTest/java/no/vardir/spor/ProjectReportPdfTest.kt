package no.vardir.spor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.text.DateFormat
import java.util.Date

@RunWith(AndroidJUnit4::class)
class ProjectReportPdfTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun rendersPhotosMarkersMissingPhotosAndLongNotesAcrossPages() = withFolder { root ->
        val photoName = "${newId()}.jpg"
        val original = File(root, photoName)
        writePhoto(original, 1600, 1200, cable = false)
        val bytes = original.readBytes()

        val project = Project(name = "Desk drawer", nextAction = "Refit runner")
        val photoStep = Step(projectId = project.id, ordinal = 0, title = "Original condition", photoName = photoName)
        val missing = Step(projectId = project.id, ordinal = 1, photoName = "${newId()}.jpg")
        val longNotes = Step(projectId = project.id, ordinal = 2, notes = "Removed the runner screw. ".repeat(600),
            partsNote = "Screws in the blue cup. ".repeat(80))
        val snapshot = ProjectSnapshot(project, listOf(
            RecordedStep(photoStep, listOf(Marker(stepId = photoStep.id, number = 1, x = 0.5f, y = 0.5f, note = "Front screw"))),
            RecordedStep(missing, emptyList()),
            RecordedStep(longNotes, emptyList())
        ))
        val pdf = File(root, "report.pdf")
        pdf.outputStream().use { ReportRenderer { File(root, it) }.write(projectReport(snapshot, now()) { it.toString() }, it) }

        assertEquals("%PDF", pdf.readBytes().copyOfRange(0, 4).toString(Charsets.US_ASCII))
        ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                assertTrue("Long notes should continue on later pages", renderer.pageCount >= 3)
                renderer.openPage(0).use { page -> assertEquals(595, page.width); assertEquals(842, page.height) }
            }
        }
        assertArrayEquals(bytes, original.readBytes())
    }

    /** Writes a realistic sample report for CI to publish with the UI previews. */
    @Test fun writesPreviewReport() = withFolder { root ->
        val day = 1_764_928_800_000L
        val project = Project(
            name = "ThinkPad keyboard", description = "Replace the keyboard and reseat the ribbon cable.",
            createdAt = day, updatedAt = day + 7_200_000, status = Status.PAUSED.name,
            nextAction = "Reconnect the keyboard ribbon and lock the latch.",
            storage = "Bottom cover screws in the blue cup, keyboard screws in the magnetic tray.",
            precautions = "Battery disconnected. Do not bend the ribbon cable."
        )
        val photos = List(3) { "${newId()}.jpg" }
        writePhoto(File(root, photos[0]), 1600, 1200, cable = false)
        writePhoto(File(root, photos[1]), 1600, 1200, cable = true)
        val steps = listOf(
            Step(projectId = project.id, ordinal = 0, capturedAt = day, title = "Original condition", photoName = photos[0], reviewed = true),
            Step(projectId = project.id, ordinal = 1, capturedAt = day + 900_000, title = "Bottom cover removed",
                notes = "Seven captive screws. The cover released from the front edge first.", partsNote = "7 × M2 captive, stay in cover"),
            Step(projectId = project.id, ordinal = 2, capturedAt = day + 1_800_000, title = "Ribbon cable", photoName = photos[1],
                notes = "The ribbon cable is under the black retaining clip. Lift the latch before pulling the cable.",
                partsNote = "3 short screws in the blue cup", reviewed = true),
            Step(projectId = project.id, ordinal = 3, capturedAt = day + 2_700_000, photoName = photos[2])
        )
        val markers = listOf(
            Marker(stepId = steps[0].id, number = 1, x = 0.22f, y = 0.3f, note = "Esc key sticks"),
            Marker(stepId = steps[0].id, number = 2, x = 0.7f, y = 0.62f),
            Marker(stepId = steps[2].id, number = 1, x = 0.48f, y = 0.44f, note = "Latch, lift before pulling"),
            Marker(stepId = steps[2].id, number = 2, x = 0.8f, y = 0.72f, note = "Screw 1 of 3")
        )
        val snapshot = ProjectSnapshot(project, steps.map { step -> RecordedStep(step, markers.filter { it.stepId == step.id }) })
        val format = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        val pdf = File(root, "preview.pdf")
        pdf.outputStream().use {
            ReportRenderer { File(root, it) }.write(projectReport(snapshot, day + 10_800_000) { format.format(Date(it)) }, it)
        }

        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val (output, input) = automation.executeShellCommandRw("tee /data/local/tmp/spor-report.pdf")
        ParcelFileDescriptor.AutoCloseOutputStream(input).use { it.write(pdf.readBytes()) }
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
    }

    private fun withFolder(test: (File) -> Unit) {
        val root = File(context.cacheDir, newId()).apply { check(mkdir()) }
        try { test(root) } finally { root.deleteRecursively() }
    }

    /** A stand-in for a workshop photo: a laptop on a desk, optionally with an orange ribbon cable. */
    private fun writePhoto(file: File, width: Int, height: Int, cable: Boolean) {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), 0xFF9C7B5B.toInt(), 0xFF6E5139.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
        paint.color = 0xFF2B2D2F.toInt()
        canvas.drawRoundRect(RectF(width * 0.08f, height * 0.12f, width * 0.92f, height * 0.88f), 40f, 40f, paint)
        paint.color = 0xFF1C1D1F.toInt()
        val keys = RectF(width * 0.13f, height * 0.2f, width * 0.87f, height * 0.62f)
        for (row in 0 until 5) for (column in 0 until 14) {
            val w = keys.width() / 14
            val h = keys.height() / 5
            canvas.drawRoundRect(RectF(keys.left + column * w + 4, keys.top + row * h + 4,
                keys.left + (column + 1) * w - 4, keys.top + (row + 1) * h - 4), 8f, 8f, paint)
        }
        paint.color = 0xFF3A3C3F.toInt()
        canvas.drawRoundRect(RectF(width * 0.38f, height * 0.67f, width * 0.62f, height * 0.83f), 16f, 16f, paint)
        if (cable) {
            paint.color = 0xFFD9822B.toInt()
            canvas.drawRect(width * 0.44f, height * 0.36f, width * 0.53f, height * 0.75f, paint)
            paint.color = 0xFF111111.toInt()
            canvas.drawRect(width * 0.42f, height * 0.4f, width * 0.55f, height * 0.47f, paint)
        }
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it)) }
        bitmap.recycle()
    }
}
