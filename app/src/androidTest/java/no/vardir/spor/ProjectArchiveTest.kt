package no.vardir.spor

import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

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

    @Test fun restoresAnExportAsASeparateProjectAndKeepsTheOriginal() = runBlocking {
        withStore { store, originals, dao ->
            val project = recordedProject(store, dao)
            val archive = ByteArrayOutputStream().also { writeArchive(dao.snapshot(project.id), store::photo, it) }.toByteArray()
            val before = originals.listFiles()!!.associate { it.name to it.readBytes().toList() }

            val restored = store.restore(archive.inputStream(), File(originals.parentFile, "staging-" + newId()))

            val projects = dao.projects().first()
            assertEquals(2, projects.size)
            val copy = projects.single { it.id == restored.project.id }
            assertEquals("Desk drawer", copy.name)
            assertEquals("Refit runner", copy.nextAction)
            val original = dao.snapshot(project.id)
            val restoredSnapshot = dao.snapshot(copy.id)
            assertEquals(original.steps.map { it.step.title to it.step.notes }, restoredSnapshot.steps.map { it.step.title to it.step.notes })
            assertEquals(original.steps.map { e -> e.markers.map { it.number to it.x } }.flatten().sortedBy { it.first },
                restoredSnapshot.steps.map { e -> e.markers.map { it.number to it.x } }.flatten().sortedBy { it.first })
            val oldPhoto = requireNotNull(original.steps.first().step.photoName)
            val newPhoto = requireNotNull(restoredSnapshot.steps.first().step.photoName)
            assertNotEquals(oldPhoto, newPhoto)
            assertArrayEquals(store.photo(oldPhoto).readBytes(), store.photo(newPhoto).readBytes())
            before.forEach { (name, bytes) -> assertEquals(bytes, File(originals, name).readBytes().toList()) }
            assertEquals(RecoveryReport(), store.reconcile())
        }
    }

    @Test fun rejectedImportChangesNothing() = runBlocking {
        withStore { store, originals, dao ->
            val project = recordedProject(store, dao)
            val good = ByteArrayOutputStream().also { writeArchive(dao.snapshot(project.id), store::photo, it) }.toByteArray()
            // Same archive with one photo byte changed, so its SHA-256 no longer matches.
            val bad = ByteArrayOutputStream()
            ZipOutputStream(bad).use { out ->
                ZipInputStream(good.inputStream()).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val bytes = zip.readBytes()
                        if (entry.name.startsWith("photos/")) bytes[bytes.size / 2] = (bytes[bytes.size / 2] + 1).toByte()
                        out.putNextEntry(ZipEntry(entry.name)); out.write(bytes); out.closeEntry()
                    }
                }
            }
            val files = originals.list()!!.toSet()
            val staging = File(originals.parentFile, "staging-" + newId())

            assertThrows(ArchiveException::class.java) {
                runBlocking { store.restore(bad.toByteArray().inputStream(), staging) }
            }

            assertEquals(listOf(project.id), dao.projects().first().map { it.id })
            assertEquals(files, originals.list()!!.toSet())
            assertTrue(staging.list().isNullOrEmpty())
            staging.deleteRecursively()
        }
    }

    private suspend fun recordedProject(store: CaptureStore, dao: WorkDao): Project {
        val project = Project(name = "Desk drawer")
        dao.insertProject(project)
        val staging = store.stagingFile()
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        staging.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
        bitmap.recycle()
        store.save(project.id, staging)
        staging.delete()
        val photoStep = dao.recordedSteps(project.id).single().step
        dao.append(Step(projectId = project.id, notes = "Runner removed"))
        dao.addMarker(photoStep.id, 0.5f, 0.25f)
        dao.changeStatus(project.id, Status.PAUSED, Checkpoint(next = "Refit runner"))
        return project
    }

    private suspend fun withStore(test: suspend (CaptureStore, File, WorkDao) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, newId()).apply { check(mkdir()) }
        val originals = File(root, "originals").apply { check(mkdir()) }
        val db = Room.inMemoryDatabaseBuilder(context, WorkDatabase::class.java).build()
        try {
            test(CaptureStore(originals, db.work()), originals, db.work())
        } finally {
            db.close()
            root.deleteRecursively()
        }
    }
}
