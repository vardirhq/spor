package no.vardir.spor

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ProjectReportPdfTest {
    @Test fun rendersPhotosMarkersMissingPhotosAndLongNotesAcrossPages() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, newId()).apply { check(mkdir()) }
        try {
            val photoName = "${newId()}.jpg"
            val original = File(root, photoName)
            val bitmap = Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF336699.toInt()) }
            original.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            bitmap.recycle()
            val bytes = original.readBytes()

            val project = Project(name = "Desk drawer", nextAction = "Refit runner")
            val photoStep = Step(projectId = project.id, ordinal = 0, title = "Original condition", photoName = photoName)
            val missing = Step(projectId = project.id, ordinal = 1, photoName = "${newId()}.jpg")
            val longNotes = Step(projectId = project.id, ordinal = 2, notes = "Removed the runner screw. ".repeat(600))
            val snapshot = ProjectSnapshot(project, listOf(
                RecordedStep(photoStep, listOf(Marker(stepId = photoStep.id, number = 1, x = 0.5f, y = 0.5f, note = "Front screw"))),
                RecordedStep(missing, emptyList()),
                RecordedStep(longNotes, emptyList())
            ))
            val pdf = File(root, "report.pdf")
            pdf.outputStream().use {
                ReportRenderer({ File(root, it) }, "Desk drawer · Spor report").write(reportBlocks(snapshot, now()) { it.toString() }, it)
            }

            assertEquals("%PDF", pdf.readBytes().copyOfRange(0, 4).toString(Charsets.US_ASCII))
            ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { renderer ->
                    assertTrue("Long notes should continue on later pages", renderer.pageCount >= 3)
                    renderer.openPage(0).use { page -> assertEquals(595, page.width); assertEquals(842, page.height) }
                }
            }
            assertArrayEquals(bytes, original.readBytes())
        } finally {
            root.deleteRecursively()
        }
    }
}
