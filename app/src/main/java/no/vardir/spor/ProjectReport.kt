package no.vardir.spor

internal const val REPORT_DISCLAIMER =
    "This report shows what was recorded in Spor. It is not repair or safety advice and does not prescribe how to " +
        "reverse the work. Follow the applicable repair and safety instructions."

/** The content of a project report, in reading order. The renderer decides layout and page breaks. */
internal sealed interface ReportBlock {
    data class Title(val text: String) : ReportBlock
    data class Heading(val text: String, val detail: String = "") : ReportBlock
    data class StepHeading(val text: String, val time: String) : ReportBlock
    data class Body(val text: String, val muted: Boolean = false) : ReportBlock
    data class Field(val label: String, val value: String) : ReportBlock
    data class Photo(val name: String, val markers: List<Marker>) : ReportBlock
    data class Notice(val text: String) : ReportBlock
}

internal fun reportBlocks(snapshot: ProjectSnapshot, generatedAt: Long, formatTime: (Long) -> String): List<ReportBlock> {
    val project = snapshot.project
    val blocks = mutableListOf<ReportBlock>(ReportBlock.Title(project.name))
    if (project.description.isNotBlank()) blocks += ReportBlock.Body(project.description)
    blocks += ReportBlock.Field("Status", Status.valueOf(project.status).name.lowercase().replaceFirstChar { it.uppercase() })
    blocks += ReportBlock.Field("Started", formatTime(project.createdAt))
    blocks += ReportBlock.Field("Last changed", formatTime(project.updatedAt))
    blocks += ReportBlock.Field("Report created", formatTime(generatedAt))
    blocks += ReportBlock.Notice(REPORT_DISCLAIMER)

    val checkpoint = listOf(
        "Next action" to project.nextAction, "Physical state" to project.physicalState,
        "Last action" to project.lastAction, "Problems" to project.problems,
        "Component storage" to project.storage, "Precautions" to project.precautions
    ).filter { (_, value) -> value.isNotBlank() }
    if (checkpoint.isNotEmpty()) {
        blocks += ReportBlock.Heading("Last checkpoint")
        checkpoint.forEach { (label, value) -> blocks += ReportBlock.Field(label, value) }
    }

    val steps = snapshot.steps
    blocks += ReportBlock.Heading("Timeline", if (steps.size == 1) "1 step" else "${steps.size} steps")
    if (steps.isEmpty()) blocks += ReportBlock.Body("No recorded steps.", muted = true)
    steps.forEachIndexed { index, entry ->
        val step = entry.step
        val title = step.title.ifBlank { if (step.photoName == null) "Note" else "Photo" }
        blocks += ReportBlock.StepHeading("Step ${index + 1} · $title", formatTime(step.capturedAt))
        val markers = entry.markers.sortedBy { it.number }
        step.photoName?.let { blocks += ReportBlock.Photo(it, markers) }
        markers.filter { it.note.isNotBlank() }.forEach { blocks += ReportBlock.Field("Marker ${it.number}", it.note) }
        if (step.notes.isNotBlank()) blocks += ReportBlock.Body(step.notes)
        if (step.partsNote.isNotBlank()) blocks += ReportBlock.Field("Parts", step.partsNote)
        if (step.reviewed) blocks += ReportBlock.Body("Marked as reviewed in reverse review.", muted = true)
    }
    return blocks
}

/** A file name for the system save dialog, such as "Laptop hinge 2026-12-05.pdf". */
internal fun reportFileName(projectName: String, time: Long = now()): String =
    archiveFileName(projectName, time).removeSuffix(".spor") + ".pdf"
