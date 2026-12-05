package no.vardir.spor

import org.junit.Assert.*
import org.junit.Test

class ProjectReportTest {
    private val project = Project(
        name = "Laptop hinge", description = "Left hinge squeaks", createdAt = 1, updatedAt = 2,
        status = Status.PAUSED.name, nextAction = "Reseat hinge screws", precautions = "Battery disconnected"
    )
    private val photoStep = Step(projectId = project.id, ordinal = 0, capturedAt = 3, title = "Original condition",
        photoName = "${newId()}.jpg", reviewed = true)
    private val noteStep = Step(projectId = project.id, ordinal = 1, capturedAt = 4, notes = "Lid removed", partsNote = "4 × M2")
    private val markers = listOf(
        Marker(stepId = photoStep.id, number = 2, x = 0.7f, y = 0.1f),
        Marker(stepId = photoStep.id, number = 1, x = 0.2f, y = 0.5f, note = "Hinge screw")
    )

    private fun blocks(steps: List<RecordedStep>) = reportBlocks(ProjectSnapshot(project, steps), generatedAt = 5) { "t$it" }

    @Test fun recordsTheProjectCheckpointAndStepsInOrder() {
        val blocks = blocks(listOf(RecordedStep(photoStep, markers), RecordedStep(noteStep, emptyList())))
        assertEquals(listOf(
            ReportBlock.Title("Laptop hinge"),
            ReportBlock.Body("Left hinge squeaks"),
            ReportBlock.Field("Status", "Paused"),
            ReportBlock.Field("Started", "t1"),
            ReportBlock.Field("Last changed", "t2"),
            ReportBlock.Field("Report created", "t5"),
            ReportBlock.Notice(REPORT_DISCLAIMER),
            ReportBlock.Heading("Last checkpoint"),
            ReportBlock.Field("Next action", "Reseat hinge screws"),
            ReportBlock.Field("Precautions", "Battery disconnected"),
            ReportBlock.Heading("Timeline", "2 steps"),
            ReportBlock.StepHeading("Step 1 · Original condition", "t3"),
            ReportBlock.Photo(requireNotNull(photoStep.photoName), markers.sortedBy { it.number }),
            ReportBlock.Field("Marker 1", "Hinge screw"),
            ReportBlock.Body("Marked as reviewed in reverse review.", muted = true),
            ReportBlock.StepHeading("Step 2 · Note", "t4"),
            ReportBlock.Body("Lid removed"),
            ReportBlock.Field("Parts", "4 × M2")
        ), blocks)
    }

    @Test fun saysWhenThereAreNoSteps() {
        val blocks = blocks(emptyList())
        assertEquals(ReportBlock.Heading("Timeline", "0 steps"), blocks[blocks.size - 2])
        assertEquals(ReportBlock.Body("No recorded steps.", muted = true), blocks.last())
    }

    @Test fun pdfFileNamesMatchArchiveNames() {
        assertEquals(archiveFileName("Bike/rear hub", 0).removeSuffix(".spor") + ".pdf", reportFileName("Bike/rear hub", 0))
    }
}
