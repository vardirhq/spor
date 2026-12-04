package no.vardir.spor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = if (androidx.compose.foundation.isSystemInDarkTheme())
                darkColorScheme() else lightColorScheme()) { SporApp() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SporApp(vm: WorkModel = viewModel()) {
    val projects by vm.projects.collectAsState(initial = emptyList())
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var mode by rememberSaveable { mutableStateOf("timeline") }
    var create by rememberSaveable { mutableStateOf(false) }
    val project = projects.find { it.id == selected }
    BackHandler(selected != null && mode != "camera") {
        if (mode != "timeline") mode = "timeline" else selected = null
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(when {
                    project == null -> "Spor"
                    mode == "review" -> "Reverse review"
                    mode == "camera" -> "Capture"
                    else -> project.name
                }, maxLines = 1) },
                navigationIcon = {
                    if (project != null && mode != "camera")
                        TextButton(onClick = {
                            if (mode != "timeline") mode = "timeline" else selected = null
                        }) { Text("Back") }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            vm.error?.let { message ->
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.medium) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(message, Modifier.weight(1f))
                        TextButton(onClick = vm::clearError) { Text("Dismiss") }
                    }
                }
            }
            vm.recoveryNotice?.let { message ->
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text(message, Modifier.weight(1f))
                        TextButton(onClick = vm::dismissRecoveryNotice) { Text("Dismiss") }
                    }
                }
            }
            if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            when {
                project == null -> {
                    Text("A memory for physical work", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { create = true }, enabled = !vm.busy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("New project") }
                    if (projects.isEmpty()) {
                        Text("Create a project before you take something apart. Capture the original condition first.",
                            Modifier.padding(vertical = 24.dp))
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 16.dp)) {
                        items(projects, key = { it.id }) { item ->
                            OutlinedCard(onClick = { selected = item.id; mode = "timeline" }) {
                                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                    Text(item.name, style = MaterialTheme.typography.titleLarge)
                                    Text(item.status.lowercase().replaceFirstChar { it.uppercase() })
                                    if (item.description.isNotBlank()) Text(item.description, maxLines = 2)
                                    if (item.status == Status.PAUSED.name && item.nextAction.isNotBlank())
                                        Text("Next: " + item.nextAction)
                                }
                            }
                        }
                    }
                }
                mode == "camera" -> CameraScreen(vm, project.id) { mode = "timeline" }
                else -> Timeline(vm, project, mode == "review",
                    onCapture = { mode = "camera" }, onReview = { mode = "review" })
            }
        }
    }
    if (create) EditDialog("New project", "", "", "Name", "Description", true,
        onDismiss = { create = false }) { title, notes ->
        vm.create(title, notes); create = false
    }
}

@Composable
private fun ColumnScope.Timeline(vm: WorkModel, project: Project, reverse: Boolean,
                     onCapture: () -> Unit, onReview: () -> Unit) {
    val flow = remember(project.id) { vm.steps(project.id) }
    val entries by flow.collectAsState(initial = emptyList())
    var addNote by rememberSaveable { mutableStateOf(false) }
    var pause by rememberSaveable { mutableStateOf(false) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    val status = Status.valueOf(project.status)
    val editable = status == Status.ACTIVE && !vm.busy
    if (reverse) {
        Text("Review recorded evidence, newest first. This is not a repair or safety procedure.",
            Modifier.padding(vertical = 8.dp))
        Text("${entries.count { it.step.reviewed }} of ${entries.size} reviewed")
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onCapture, enabled = editable, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                Text("Capture photo")
            }
            OutlinedButton(onClick = { addNote = true }, enabled = editable,
                modifier = Modifier.weight(1f).heightIn(min = 56.dp)) { Text("Add note") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (status == Status.ACTIVE) OutlinedButton(onClick = { pause = true }, enabled = !vm.busy,
                modifier = Modifier.weight(1f)) { Text("Pause") }
            if (status == Status.PAUSED) Button(onClick = { vm.status(project.id, Status.ACTIVE) },
                enabled = !vm.busy, modifier = Modifier.weight(1f)) { Text("Resume") }
            OutlinedButton(onClick = onReview, modifier = Modifier.weight(1f)) { Text("Reverse review") }
        }
    }
    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!reverse) {
            item {
                if (status == Status.PAUSED || project.nextAction.isNotBlank()) CheckpointCard(project)
                if (entries.isEmpty()) Text("No recorded work yet. Start with the original condition.")
            }
        }
        items(if (reverse) entries.asReversed() else entries, key = { it.step.id }) { entry ->
            StepCard(vm, entry, reverse, editable, onEdit = { editId = entry.step.id })
        }
        if (!reverse) item {
            when (status) {
                Status.ACTIVE, Status.PAUSED -> TextButton(onClick = { vm.status(project.id, Status.COMPLETED) },
                    enabled = !vm.busy) { Text("Complete project") }
                Status.COMPLETED -> Row {
                    TextButton(onClick = { vm.status(project.id, Status.ACTIVE) }, enabled = !vm.busy) { Text("Reopen") }
                    TextButton(onClick = { vm.status(project.id, Status.ARCHIVED) }, enabled = !vm.busy) { Text("Archive") }
                }
                Status.ARCHIVED -> TextButton(onClick = { vm.status(project.id, Status.COMPLETED) },
                    enabled = !vm.busy) { Text("Unarchive") }
            }
        }
    }
    if (addNote) EditDialog("Record work", "", "", "Title (optional)", "Notes", false,
        onDismiss = { addNote = false }) { title, notes ->
        vm.note(project.id, title, notes); addNote = false
    }
    val edit = entries.find { it.step.id == editId }?.step
    if (edit != null) EditDialog("Edit step", edit.title, edit.notes, "Title", "Notes", false,
        onDismiss = { editId = null }) { title, notes ->
        vm.edit(edit.id, title, notes); editId = null
    }
    if (pause) PauseDialog(project, { pause = false }) { checkpoint ->
        vm.status(project.id, Status.PAUSED, checkpoint); pause = false
    }
}

@Composable
private fun CheckpointCard(project: Project) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Last checkpoint", style = MaterialTheme.typography.titleMedium)
            listOf("Next action" to project.nextAction, "Physical state" to project.physicalState,
                "Last action" to project.lastAction, "Problems" to project.problems,
                "Component storage" to project.storage, "Precautions" to project.precautions)
                .filter { it.second.isNotBlank() }.forEach { (label, value) ->
                    Text(label, style = MaterialTheme.typography.labelMedium)
                    Text(value)
                }
        }
    }
}

@Composable
private fun EditDialog(title: String, initialTitle: String, initialNotes: String,
                       titleLabel: String, notesLabel: String, requireTitle: Boolean,
                       onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initialTitle) }
    var notes by rememberSaveable { mutableStateOf(initialNotes) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text(titleLabel) })
            OutlinedTextField(notes, { notes = it }, label = { Text(notesLabel) }, minLines = 3)
        }
    }, confirmButton = {
        TextButton(onClick = { onSave(name, notes) },
            enabled = if (requireTitle) name.isNotBlank() else name.isNotBlank() || notes.isNotBlank()) { Text("Save") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
private fun PauseDialog(project: Project, onDismiss: () -> Unit, onSave: (Checkpoint) -> Unit) {
    var state by rememberSaveable { mutableStateOf(project.physicalState) }
    var last by rememberSaveable { mutableStateOf(project.lastAction) }
    var next by rememberSaveable { mutableStateOf(project.nextAction) }
    var problems by rememberSaveable { mutableStateOf(project.problems) }
    var storage by rememberSaveable { mutableStateOf(project.storage) }
    var precautions by rememberSaveable { mutableStateOf(project.precautions) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Leave a checkpoint") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("What will you need to know when you return?")
            OutlinedTextField(next, { next = it }, label = { Text("Next action") })
            OutlinedTextField(state, { state = it }, label = { Text("Physical state") })
            OutlinedTextField(last, { last = it }, label = { Text("Last completed action") })
            OutlinedTextField(problems, { problems = it }, label = { Text("Outstanding problems") })
            OutlinedTextField(storage, { storage = it }, label = { Text("Component storage") })
            OutlinedTextField(precautions, { precautions = it }, label = { Text("Precautions") })
        }
    }, confirmButton = {
        TextButton(onClick = { onSave(Checkpoint(state, last, next, problems, storage, precautions)) }) {
            Text("Save and pause")
        }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
