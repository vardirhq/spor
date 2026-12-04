package no.vardir.spor

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PartsNoteMigrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule val schemas = MigrationTestHelper(instrumentation, WorkDatabase::class.java)

    @Test fun existingStepsKeepTheirDataAndPartsNotesCanBeSavedAndCleared() = runBlocking {
        val context = instrumentation.targetContext
        val name = "parts-migration-${newId()}.db"
        val expected = Step("step", "project", 0, 1, "Cover", "Lift left edge", "photo.jpg", reviewed = true)
        try {
            schemas.createDatabase(name, 2).use { db ->
                db.execSQL("INSERT INTO Project VALUES ('project', 'Repair', '', 1, 1, 'ACTIVE', '', '', '', '', '', '')")
                db.execSQL("INSERT INTO Step VALUES ('step', 'project', 0, 1, 'Cover', 'Lift left edge', 'photo.jpg', 1)")
                db.execSQL("INSERT INTO Marker VALUES ('marker', 'step', 1, 0.25, 0.75, 'Clip')")
            }
            schemas.runMigrationsAndValidate(name, 3, true, PARTS_NOTE_MIGRATION).close()
            val db = Room.databaseBuilder(context, WorkDatabase::class.java, name).build()
            try {
                val work = db.work()
                val entry = work.steps("project").first().single()
                assertEquals(expected, entry.step)
                assertEquals("Clip", entry.markers.single().note)

                work.editStep("step", expected.title, expected.notes, "  3 screws in tray B  ")
                assertEquals(expected.copy(partsNote = "3 screws in tray B"), work.step("step"))
                work.editStep("step", expected.title, expected.notes, " ")
                assertEquals(expected, work.step("step"))
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
