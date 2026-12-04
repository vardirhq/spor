package no.vardir.spor

import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class CaptureStoreTest {
    @Test fun recoversFinalizedPhotoOnceAndPreservesUnlinkedBytes() = runBlocking {
        withStore { store, originals, dao ->
            val project = Project(name = "Computer")
            dao.insertProject(project)
            val id = newId()
            val original = store.photo("$id.jpg")
            writeJpeg(original)
            val bytes = original.readBytes()
            val intent = File(originals, "${project.id}-$id.pending").apply { createNewFile() }
            val unfinished = store.stagingFile().apply { writeText("Incomplete") }
            val unlinked = store.photo("${newId()}.jpg").apply { writeJpeg(this) }

            assertEquals(RecoveryReport(recovered = 1, unfinished = 1, unlinked = 1), store.reconcile())
            assertFalse(intent.exists())
            val entry = dao.steps(project.id).first().single().step
            assertEquals(id, entry.id)
            assertEquals("Original condition", entry.title)
            assertEquals(original.name, entry.photoName)
            assertArrayEquals(bytes, original.readBytes())
            assertTrue(unfinished.exists())
            assertTrue(unlinked.exists())

            // Interruption after the Room commit and before journal cleanup.
            intent.createNewFile()
            dao.changeStatus(project.id, Status.PAUSED, Checkpoint(next = "Reattach cable"))
            assertEquals(RecoveryReport(unfinished = 1, unlinked = 1), store.reconcile())
            assertFalse(intent.exists())
            assertEquals(entry, dao.steps(project.id).first().single().step)
        }
    }

    @Test fun pausedAndInvalidCapturesRemainPrivateUntilRecoverable() = runBlocking {
        withStore { store, originals, dao ->
            val project = Project(name = "Paused repair", status = Status.PAUSED.name)
            dao.insertProject(project)
            val id = newId()
            val original = store.photo("$id.jpg")
            writeJpeg(original)
            val badId = newId()
            val invalid = store.photo("$badId.jpg").apply { writeText("Not a JPEG") }
            File(originals, "${project.id}-$id.pending").createNewFile()
            File(originals, "${project.id}-$badId.pending").createNewFile()

            assertEquals(RecoveryReport(pending = 2), store.reconcile())
            assertTrue(dao.steps(project.id).first().isEmpty())
            dao.changeStatus(project.id, Status.ACTIVE)
            assertEquals(RecoveryReport(recovered = 1, pending = 1), store.reconcile())
            assertEquals(original.name, dao.steps(project.id).first().single().step.photoName)
            assertEquals("Not a JPEG", invalid.readText())
        }
    }

    @Test fun normalSavePublishesImmutableJpegAndRemovesTheIntent() = runBlocking {
        withStore { store, originals, dao ->
            val project = Project(name = "Camera capture")
            dao.insertProject(project)
            val staging = store.stagingFile()
            writeJpeg(staging)
            val bytes = staging.readBytes()

            store.save(project.id, staging)

            val step = dao.steps(project.id).first().single().step
            val file = store.photo(requireNotNull(step.photoName))
            assertArrayEquals(bytes, file.readBytes())
            assertEquals(listOf(file.name), originals.list()?.toList())
            assertEquals(RecoveryReport(), store.reconcile())
        }
    }

    private suspend fun withStore(test: suspend (CaptureStore, File, WorkDao) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val originals = File(context.cacheDir, newId()).apply { check(mkdir()) }
        val db = Room.inMemoryDatabaseBuilder(context, WorkDatabase::class.java).build()
        try {
            val dao = db.work()
            test(CaptureStore(originals, dao), originals, dao)
        } finally {
            db.close()
            originals.deleteRecursively()
        }
    }

    private fun writeJpeg(file: File) {
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        try {
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
        } finally {
            bitmap.recycle()
        }
    }
}
