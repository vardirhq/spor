package no.vardir.spor

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MarkerNotesUiTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val project = Project(name = "Cable marker test")
    private val step = Step(projectId = project.id, photoName = "${newId()}.jpg")
    private val photo = File(File(context.filesDir, "originals"), requireNotNull(step.photoName))

    @get:Rule(order = 0) val fixture = object : ExternalResource() {
        override fun before() {
            photo.parentFile?.mkdirs()
            val bitmap = Bitmap.createBitmap(400, 160, Bitmap.Config.ARGB_8888)
            try {
                photo.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            } finally {
                bitmap.recycle()
            }
            withDatabase { db ->
                runBlocking {
                    db.work().insertProject(project)
                    db.work().append(step)
                }
            }
        }

        override fun after() {
            withDatabase { db ->
                db.openHelper.writableDatabase.execSQL("DELETE FROM Project WHERE id = ?", arrayOf(project.id))
            }
            photo.delete()
        }
    }

    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    @Test fun placesNumbersImmediatelyAndAddsNotesLater() {
        // The app checks its photo storage when it starts and keeps editing controls, such as
        // "Add numbered marker", hidden until that finishes. On a slow emulator this can take a while.
        val activity = compose.activity
        val vm = compose.runOnUiThread { ViewModelProvider(activity)[WorkModel::class.java] }
        await("the startup photo check to finish", 30_000) { !vm.busy }
        click(project.name)
        click("Add numbered marker", scroll = true)

        val image = compose.onNodeWithTag("marker-photo").performScrollTo()
        image.performTouchInput { click(Offset(width * 0.3f, height * 0.5f)) }
        compose.onNodeWithText("Marker note").assertDoesNotExist()
        compose.waitUntil(10_000) {
            withDatabase { db -> runBlocking { db.work().nextMarker(step.id) == 2 } }
        }
        image.performTouchInput { click(Offset(width * 0.7f, height * 0.5f)) }
        click("Done adding markers", scroll = true)
        click("Marker 2", scroll = true)
        compose.onNode(hasSetTextAction()).performTextReplacement("Retaining clip")
        click("Save")
        await("Retaining clip")

        compose.onNodeWithTag("work-log").performScrollToNode(hasText("Reverse review"))
        click("Reverse review")
        await("Retaining clip")
        compose.onNodeWithText("Marker 2").assertExists()
        compose.onNodeWithText("Marker 1").assertDoesNotExist()
    }

    private fun <T> withDatabase(action: (WorkDatabase) -> T): T {
        val db = Room.databaseBuilder(context, WorkDatabase::class.java, "spor.db")
            .addMigrations(MARKER_NOTES_MIGRATION, PARTS_NOTE_MIGRATION).build()
        try {
            return action(db)
        } finally {
            db.close()
        }
    }

    private fun click(label: String, scroll: Boolean = false) {
        await(label)
        val target = compose.onNodeWithText(label)
        if (scroll) target.performScrollTo()
        target.performClick()
    }

    private fun await(label: String) = await("\"$label\" to appear once") {
        compose.onAllNodesWithText(label).fetchSemanticsNodes().size == 1
    }

    /** Waits for [condition] and, if it never holds, logs the screen so the failure can be diagnosed. */
    private fun await(what: String, timeout: Long = 10_000, condition: () -> Boolean) {
        try {
            compose.waitUntil(timeout, condition)
        } catch (e: ComposeTimeoutException) {
            compose.onRoot(useUnmergedTree = true).printToLog("MarkerNotesUiTest")
            throw AssertionError("Timed out after $timeout ms waiting for $what. The screen is in logcat under MarkerNotesUiTest.", e)
        }
    }
}
