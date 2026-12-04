package no.vardir.spor

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkDatabaseTest {
    @Test fun recordsOrderCheckpointAndReviewAcrossReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "test-" + newId()
        val project = Project(name = "Computer")
        val first = Step(projectId = project.id, photoName = newId() + ".jpg")
        val second = Step(projectId = project.id, notes = "Cable removed")
        var db = Room.databaseBuilder(context, WorkDatabase::class.java, name).build()
        try {
            db.work().insertProject(project)
            db.work().append(first)
            db.work().append(second)
            db.work().addMarker(first.id, 0.5f, 0.5f)
            db.work().changeStatus(project.id, Status.PAUSED, Checkpoint(next = "Replace cable"))
            db.close()
            db = Room.databaseBuilder(context, WorkDatabase::class.java, name).build()
            val dao = db.work()
            assertEquals("Replace cable", dao.project(project.id)?.nextAction)
            assertEquals(Status.PAUSED.name, dao.project(project.id)?.status)
            val entries = dao.steps(project.id).first()
            assertEquals(listOf(first.id, second.id), entries.map { it.step.id })
            assertEquals("Original condition", entries.first().step.title)
            assertEquals(1, entries.first().markers.size)
            dao.changeStatus(project.id, Status.ACTIVE)
            dao.markReviewed(second.id, true)
            assertTrue(dao.steps(project.id).first().last().step.reviewed)
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
