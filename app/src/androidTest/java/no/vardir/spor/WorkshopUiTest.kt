package no.vardir.spor

import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class WorkshopUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun logsWorkAndFindsTheCheckpointFromProjects() {
        val project = "ThinkPad keyboard"
        val notes = "The ribbon cable is under the black retaining clip."
        val checkpoint = "Reconnect the keyboard ribbon."

        click("New project")
        field(0, project)
        field(1, "Replace the keyboard and reseat the ribbon cable.")
        click("Save")
        click(project)
        click("Add note")
        field(0, "Ribbon cable")
        field(1, notes)
        click("Save")
        await(notes)
        screenshot("timeline")

        click("Pause")
        field(0, checkpoint)
        click("Save and pause")
        await("Resume work")
        click("Projects")
        await("Next: $checkpoint")
        screenshot("projects")

        click(project)
        await(checkpoint)
        click("Resume work")
        await("Capture photo")
        click("Reverse review")
        await("0 of 1 reviewed")
        click("Restoration step reviewed")
        await("1 of 1 reviewed")
        compose.onNodeWithText("Restoration step reviewed").assertIsOn()
        screenshot("review")
    }

    private fun field(index: Int, value: String) {
        compose.onAllNodes(hasSetTextAction())[index].performTextReplacement(value)
    }

    private fun click(label: String) {
        await(label)
        compose.onNodeWithText(label).performClick()
    }

    private fun await(label: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().size == 1 }
    }

    private fun screenshot(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = requireNotNull(instrumentation.targetContext.getExternalFilesDir("ui-preview"))
        val screenshot = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            File(directory, "$name.png").outputStream().use {
                check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            screenshot.recycle()
        }
    }
}
