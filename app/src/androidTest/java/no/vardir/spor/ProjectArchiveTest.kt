package no.vardir.spor

import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

@RunWith(AndroidJUnit4::class)
class ProjectArchiveTest {
    @Test fun exportsARecordedProjectWithItsOriginals() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val originals = File(context.cacheDir, newId()).apply { check(mkdir()) }
        val db = Room.inMemoryDatabaseBuilder(context, WorkDatabase::class.java).build()
        try {
            val dao = db.work()
            val store = CaptureStore(originals, dao)
            val project = Project(name = "Desk drawer")
            dao.insertProject(project)
            val staging = store.stagingFile()
            val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
            staging.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            bitmap.recycle()
            val bytes = staging.readBytes()
            store.save(project.id, staging)
            val photoStep = dao.recordedSteps(project.id).single().step
            dao.append(Step(projectId = project.id, notes = "Runner removed"))
            dao.addMarker(photoStep.id, 0.5f, 0.25f)
            dao.addMarker(photoStep.id, 0.1f, 0.9f)
            dao.changeStatus(project.id, Status.PAUSED, Checkpoint(next = "Refit runner"))

            val snapshot = dao.snapshot(project.id)
            assertEquals(listOf(0L, 1L), snapshot.steps.map { it.step.ordinal })
            assertEquals("Refit runner", snapshot.project.nextAction)

            val out = ByteArrayOutputStream()
            writeArchive(snapshot, store::photo, out)
            val entries = linkedMapOf<String, ByteArray>()
            ZipInputStream(out.toByteArray().inputStream()).use { zip ->
                while (true) entries[(zip.nextEntry ?: break).name] = zip.readBytes()
            }
            val photoPath = "photos/${photoStep.photoName}"
            assertEquals(listOf(MANIFEST_NAME, photoPath), entries.keys.toList())
            assertArrayEquals(bytes, entries.getValue(photoPath))
            assertArrayEquals(bytes, store.photo(requireNotNull(photoStep.photoName)).readBytes())
            val manifest = JSONObject(entries.getValue(MANIFEST_NAME).toString(Charsets.UTF_8))
            assertEquals("Original condition", manifest.getJSONArray("steps").getJSONObject(0).getString("title"))
            val annotations = manifest.getJSONArray("annotations")
            assertEquals(listOf(1, 2), (0 until annotations.length()).map { annotations.getJSONObject(it).getInt("number") })
            assertEquals(0.25, annotations.getJSONObject(0).getDouble("y"), 0.0)
        } finally {
            db.close()
            originals.deleteRecursively()
        }
    }
}
