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
class MarkerNotesMigrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule val schemas = MigrationTestHelper(instrumentation, WorkDatabase::class.java)

    @Test fun existingNumbersSurviveAndNotesCanBeEditedAndCleared() = runBlocking {
        val context = instrumentation.targetContext
        val name = "marker-migration-${newId()}.db"
        val original = Marker(id = "marker", stepId = "step", number = 4, x = 0.25f, y = 0.75f)
        try {
            schemas.createDatabase(name, 1).use { db ->
                db.execSQL("""
                    INSERT INTO Project VALUES ('project', 'Repair', '', 1, 1, 'ACTIVE', '', '', '', '', '', '')
                """.trimIndent())
                db.execSQL("""
                    INSERT INTO Step VALUES ('step', 'project', 0, 1, 'Cable', 'Step note', 'photo.jpg', 1)
                """.trimIndent())
                db.execSQL("INSERT INTO Marker VALUES ('marker', 'step', 4, 0.25, 0.75)")
            }
            schemas.runMigrationsAndValidate(name, 2, true, MARKER_NOTES_MIGRATION).close()
            withDatabase(name) { db ->
                    val work = db.work()
                    val entry = work.steps("project").first().single()
                    assertEquals(original, entry.markers.single())
                    assertEquals("Step note", entry.step.notes)
                    assertEquals(true, entry.step.reviewed)
                    work.editMarkerNote(original.id, "  Retaining clip  ")
                    assertEquals(original.copy(note = "Retaining clip"), work.marker(original.id))
                    work.addMarker("step", 0.5f, 0.5f)
                    assertEquals(listOf(4, 5), work.steps("project").first().single().markers.map { it.number }.sorted())
                }
            withDatabase(name) { db ->
                val work = db.work()
                assertEquals("Retaining clip", work.marker(original.id)?.note)
                work.editMarkerNote(original.id, "")
                assertEquals(original, work.marker(original.id))
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    private suspend fun withDatabase(name: String, test: suspend (WorkDatabase) -> Unit) {
        val db = Room.databaseBuilder(instrumentation.targetContext, WorkDatabase::class.java, name)
            .addMigrations(MARKER_NOTES_MIGRATION, PARTS_NOTE_MIGRATION).build()
        try {
            test(db)
        } finally {
            db.close()
        }
    }
}
