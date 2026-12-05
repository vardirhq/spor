package no.vardir.spor

import org.junit.Assert.*
import org.junit.Test

class ProjectReportTest {
    private val project = Project(
        name = "Laptop hinge", description = " Left hinge squeaks ", createdAt = 1, updatedAt = 2,
        status = Status.PAUSED.name, nextAction = "Reseat hinge screws", precautions = "Battery disconnected", problems = "  "
    )
    private val photoStep = Step(projectId = project.id, ordinal = 0, capturedAt = 3, title = "Original condition",
        photoName = "${newId()}.jpg", reviewed = true)
    private val noteStep = Step(projectId = project.id, ordinal = 1, capturedAt = 4, notes = "Lid removed\n", partsNote = "4 × M2")
    private val markers = listOf(
        Marker(stepId = photoStep.id, number = 2, x = 0.7f, y = 0.1f),
        Marker(stepId = photoStep.id, number = 1, x = 0.2f, y = 0.5f, note = "Hinge screw")
    )

    private fun report(steps: List<RecordedStep>) = projectReport(ProjectSnapshot(project, steps), generatedAt = 5) { "t$it" }

    @Test fun recordsTheProjectCheckpointAndStepsInOrder() {
        val report = report(listOf(RecordedStep(photoStep, markers), RecordedStep(noteStep, emptyList())))
        assertEquals("Laptop hinge", report.name)
        assertEquals("Left hinge squeaks", report.description)
        assertEquals("Paused", report.status)
        assertEquals(listOf("Started" to "t1", "Last changed" to "t2", "Steps" to "2", "Report created" to "t5"), report.facts)
        assertEquals(listOf("Next action" to "Reseat hinge screws", "Precautions" to "Battery disconnected"), report.checkpoint)
        assertEquals(listOf(
            ReportStep(1, "Original condition", "t3", photoStep.photoName, markers.sortedBy { it.number }, "", "", true),
            ReportStep(2, "Note", "t4", null, emptyList(), "Lid removed", "4 × M2", false)
        ), report.steps)
    }

    @Test fun untitledPhotoStepsAreNamedPhoto() {
        val report = report(listOf(RecordedStep(photoStep.copy(title = " "), emptyList())))
        assertEquals("Photo", report.steps.single().title)
    }

    @Test fun pdfFileNamesMatchArchiveNames() {
        assertEquals(archiveFileName("Bike/rear hub", 0).removeSuffix(".spor") + ".pdf", reportFileName("Bike/rear hub", 0))
    }
}
