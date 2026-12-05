package no.vardir.spor

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

@Composable
internal fun ColumnScope.WorkLogScreen(
    vm: WorkModel,
    project: Project,
    reverse: Boolean,
    onBack: () -> Unit,
    onCapture: () -> Unit,
    onReview: () -> Unit
) {
    val flow = remember(project.id) { vm.steps(project.id) }
    val entries by flow.collectAsState(initial = null)
    var addNote by rememberSaveable { mutableStateOf(false) }
    var pause by rememberSaveable { mutableStateOf(false) }
    var editProject by rememberSaveable { mutableStateOf(false) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    val status = Status.valueOf(project.status)
    val active = status == Status.ACTIVE
    val editable = active && !vm.busy
    val recorded = entries.orEmpty()
    val exportTarget = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ARCHIVE_MIME)) { uri ->
        if (uri != null) vm.exportArchive(project.id, uri)
    }
    val reportTarget = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) vm.exportReport(project.id, uri)
    }

    JournalNavigation(if (reverse) "Timeline" else "Projects", onBack = onBack) {
        if (!reverse) {
            ProjectMenu(status, enabled = !vm.busy, onEdit = { editProject = true },
                onExport = {
                    try {
                        exportTarget.launch(archiveFileName(project.name))
                    } catch (_: ActivityNotFoundException) {
                        vm.fail("This device has no app for saving files.")
                    }
                },
                onReport = {
                    try {
                        reportTarget.launch(reportFileName(project.name))
                    } catch (_: ActivityNotFoundException) {
                        vm.fail("This device has no app for saving files.")
                    }
                },
                onStatus = { vm.status(project.id, it) })
        }
    }

    LazyColumn(
        Modifier.weight(1f).fillMaxWidth().testTag("work-log"),
        contentPadding = PaddingValues(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        if (reverse) {
            item { ReviewHeader(project.name, recorded.count { it.step.reviewed }, recorded.size) }
        } else {
            item {
                ProjectHeading(project, status, canPause = editable, onPause = { pause = true })
            }
            item { CheckpointCard(project) }
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Timeline", style = MaterialTheme.typography.headlineSmall)
                        if (recorded.isNotEmpty()) {
                            Text(
                                if (recorded.size == 1) "1 step" else "${recorded.size} steps",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                    TextButton(onClick = onReview, enabled = recorded.isNotEmpty()) { Text("Reverse review") }
                }
            }
        }
        if (entries == null) {
            item {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else if (recorded.isEmpty()) {
            item {
                if (reverse) {
                    JournalEmptyState("No recorded steps", "Photos and notes will appear here newest first.")
                } else {
                    JournalEmptyState("No recorded steps", "Capture the original condition or add a note to start the timeline.")
                }
            }
        }
        items(if (reverse) recorded.asReversed() else recorded, key = { it.step.id }) { entry ->
            StepCard(vm, entry, reverse, editable, onEdit = { editId = entry.step.id })
        }
    }

    if (!reverse && active) {
        JournalActions {
            Button(onClick = onCapture, enabled = editable, shape = MaterialTheme.shapes.medium,
                modifier = Modifier.weight(1.5f).heightIn(min = 56.dp)) {
                val color = LocalContentColor.current
                CameraGlyph(color)
                Spacer(Modifier.width(8.dp))
                Text("Capture photo")
            }
            OutlinedButton(onClick = { addNote = true }, enabled = editable, shape = MaterialTheme.shapes.medium,
                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)) {
                Icon(Icons.Default.Create, contentDescription = null, Modifier.size(19.dp))
                Spacer(Modifier.width(7.dp))
                Text("Add note")
            }
        }
    } else if (!reverse && status == Status.PAUSED) {
        JournalActions {
            Button(onClick = { vm.status(project.id, Status.ACTIVE) }, enabled = !vm.busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MaterialTheme.shapes.medium) {
                Text("Resume work")
            }
        }
    }

    if (editProject) EditDialog("Edit project", project.name, project.description, "Name", "Description",
        vm, canSave = { name, _ -> name.isNotBlank() }, onDismiss = { editProject = false }
    ) { name, description, result -> vm.editProject(project.id, name, description, result) }
    if (addNote) EditDialog("Record work", "", "", "Title (optional)", "Notes", vm,
        canSave = { title, notes -> title.isNotBlank() || notes.isNotBlank() }, onDismiss = { addNote = false }
    ) { title, notes, result -> vm.note(project.id, title, notes, result) }
    val edit = recorded.find { it.step.id == editId }?.step
    if (edit != null) EditStepDialog(edit, vm) { editId = null }
    if (pause && active) PauseDialog(project, vm, { pause = false }) { checkpoint, draftId ->
        vm.pause(project.id, checkpoint, draftId)
    }
    LaunchedEffect(status) { if (!active) pause = false }
}

@Composable
private fun ProjectHeading(project: Project, status: Status, canPause: Boolean, onPause: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ProjectStatus(status)
            if (status == Status.ACTIVE) {
                OutlinedButton(onClick = onPause, enabled = canPause, shape = MaterialTheme.shapes.medium) {
                    Text("Pause")
                }
            }
        }
        Text(project.name, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.displaySmall)
        if (project.description.isNotBlank()) {
            Text(project.description, Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ProjectMenu(
    status: Status,
    enabled: Boolean,
    onEdit: () -> Unit,
    onExport: () -> Unit,
    onReport: () -> Unit,
    onStatus: (Status) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, enabled = enabled) {
            Icon(Icons.Default.MoreVert, contentDescription = "Project options")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("Edit project") }, onClick = { expanded = false; onEdit() })
            DropdownMenuItem(text = { Text("Export archive") }, onClick = { expanded = false; onExport() })
            DropdownMenuItem(text = { Text("Create PDF report") }, onClick = { expanded = false; onReport() })
            val transitions = when (status) {
                Status.ACTIVE, Status.PAUSED -> listOf("Complete project" to Status.COMPLETED)
                Status.COMPLETED -> listOf("Reopen project" to Status.ACTIVE, "Archive project" to Status.ARCHIVED)
                Status.ARCHIVED -> listOf("Unarchive project" to Status.COMPLETED)
            }
            transitions.forEach { (label, target) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { expanded = false; onStatus(target) })
            }
        }
    }
}

@Composable
private fun ReviewHeader(projectName: String, reviewed: Int, total: Int) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Reverse review", style = MaterialTheme.typography.displaySmall)
        Text(projectName, style = MaterialTheme.typography.titleMedium, color = scheme.onSurfaceVariant)
        Surface(color = scheme.primaryContainer, contentColor = scheme.onPrimaryContainer,
            shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("$reviewed of $total reviewed", style = MaterialTheme.typography.titleMedium)
                if (total > 0) {
                    LinearProgressIndicator(progress = { reviewed.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                }
                Text("Recorded evidence, newest first. Follow the applicable repair and safety instructions.",
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun CheckpointCard(project: Project) {
    val details = listOf(
        "Next action" to project.nextAction, "Physical state" to project.physicalState,
        "Last action" to project.lastAction, "Problems" to project.problems,
        "Component storage" to project.storage, "Precautions" to project.precautions
    ).filter { (_, value) -> value.isNotBlank() }
    if (details.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = scheme.secondaryContainer, contentColor = scheme.onSecondaryContainer,
        border = BorderStroke(1.dp, scheme.outlineVariant)
    ) {
        Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Text("Last checkpoint", style = MaterialTheme.typography.titleMedium)
            details.forEach { (label, value) ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(label, style = MaterialTheme.typography.labelMedium)
                    Text(value, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}
