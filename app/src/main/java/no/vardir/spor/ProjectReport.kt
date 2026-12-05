package no.vardir.spor

internal const val REPORT_DISCLAIMER =
    "This report shows what was recorded in Spor. It is not repair or safety advice and does not prescribe how to " +
        "reverse the work. Follow the applicable repair and safety instructions."

/** What a project report says, independent of layout. */
internal data class ProjectReport(
    val name: String,
    val description: String,
    val status: String,
    val facts: List<Pair<String, String>>,
    val checkpoint: List<Pair<String, String>>,
    val steps: List<ReportStep>
)

internal data class ReportStep(
    val number: Int,
    val title: String,
    val time: String,
    val photoName: String?,
    val markers: List<Marker>,
    val notes: String,
    val partsNote: String,
    val reviewed: Boolean
)

internal fun projectReport(snapshot: ProjectSnapshot, generatedAt: Long, formatTime: (Long) -> String): ProjectReport {
    val project = snapshot.project
    val steps = snapshot.steps.mapIndexed { index, entry ->
        val step = entry.step
        ReportStep(
            number = index + 1,
            title = step.title.ifBlank { if (step.photoName == null) "Note" else "Photo" },
            time = formatTime(step.capturedAt),
            photoName = step.photoName,
            markers = entry.markers.sortedBy { it.number },
            notes = step.notes.trim(),
            partsNote = step.partsNote.trim(),
            reviewed = step.reviewed
        )
    }
    return ProjectReport(
        name = project.name,
        description = project.description.trim(),
        status = Status.valueOf(project.status).name.lowercase().replaceFirstChar { it.uppercase() },
        facts = listOf(
            "Started" to formatTime(project.createdAt),
            "Last changed" to formatTime(project.updatedAt),
            "Steps" to steps.size.toString(),
            "Report created" to formatTime(generatedAt)
        ),
        checkpoint = listOf(
            "Next action" to project.nextAction, "Physical state" to project.physicalState,
            "Last action" to project.lastAction, "Problems" to project.problems,
            "Component storage" to project.storage, "Precautions" to project.precautions
        ).map { (label, value) -> label to value.trim() }.filter { (_, value) -> value.isNotEmpty() },
        steps = steps
    )
}

/** A file name for the system save dialog, such as "Laptop hinge 2026-12-05.pdf". */
internal fun reportFileName(projectName: String, time: Long = now()): String =
    archiveFileName(projectName, time).removeSuffix(".spor") + ".pdf"
