package no.vardir.spor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun EditDialog(
    title: String,
    initialTitle: String,
    initialNotes: String,
    titleLabel: String,
    notesLabel: String,
    vm: WorkModel,
    canSave: (String, String) -> Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var name by rememberSaveable { mutableStateOf(initialTitle) }
    var notes by rememberSaveable { mutableStateOf(initialNotes) }
    SaveDialog(title, "Save", vm, canSave(name, notes), onDismiss,
        submit = { result -> onSave(name, notes, result) }
    ) {
        OutlinedTextField(name, { name = it }, label = { Text(titleLabel) }, modifier = Modifier.fillMaxWidth(), enabled = !vm.busy)
        OutlinedTextField(notes, { notes = it }, label = { Text(notesLabel) }, modifier = Modifier.fillMaxWidth(), minLines = 3, enabled = !vm.busy)
    }
}

@Composable
internal fun EditStepDialog(step: Step, vm: WorkModel, onDismiss: () -> Unit) {
    var title by rememberSaveable(step.id) { mutableStateOf(step.title) }
    var notes by rememberSaveable(step.id) { mutableStateOf(step.notes) }
    var partsNote by rememberSaveable(step.id) { mutableStateOf(step.partsNote) }
    val hasContent = step.photoName != null || title.isNotBlank() || notes.isNotBlank() || partsNote.isNotBlank()
    SaveDialog("Edit step", "Save", vm, hasContent, onDismiss,
        submit = { draftId -> vm.edit(step.id, title, notes, partsNote, draftId) }
    ) {
        OutlinedTextField(title, { title = it }, label = { Text("Title") },
            modifier = Modifier.fillMaxWidth(), enabled = !vm.busy)
        OutlinedTextField(notes, { notes = it }, label = { Text("Notes") },
            modifier = Modifier.fillMaxWidth(), minLines = 3, enabled = !vm.busy)
        OutlinedTextField(partsNote, { partsNote = it }, label = { Text("Parts note (optional)") },
            placeholder = { Text("3 short screws in the blue cup") },
            modifier = Modifier.fillMaxWidth(), enabled = !vm.busy)
    }
}

@Composable
internal fun MarkerNoteDialog(marker: Marker, vm: WorkModel, onDismiss: () -> Unit) {
    var note by rememberSaveable(marker.id) { mutableStateOf(marker.note) }
    SaveDialog(
        title = "Marker ${marker.number}",
        saveLabel = "Save",
        vm = vm,
        valid = note.trim() != marker.note,
        onDismiss = onDismiss,
        submit = { draftId -> vm.editMarkerNote(marker.id, note, draftId) }
    ) {
        OutlinedTextField(note, { note = it }, label = { Text("Marker note") },
            modifier = Modifier.fillMaxWidth(), minLines = 3, enabled = !vm.busy)
    }
}

@Composable
internal fun PauseDialog(
    project: Project,
    vm: WorkModel,
    onDismiss: () -> Unit,
    onSave: (Checkpoint, String) -> Unit
) {
    var state by rememberSaveable { mutableStateOf(project.physicalState) }
    var last by rememberSaveable { mutableStateOf(project.lastAction) }
    var next by rememberSaveable { mutableStateOf(project.nextAction) }
    var problems by rememberSaveable { mutableStateOf(project.problems) }
    var storage by rememberSaveable { mutableStateOf(project.storage) }
    var precautions by rememberSaveable { mutableStateOf(project.precautions) }
    SaveDialog("Leave a checkpoint", "Save and pause", vm, true, onDismiss,
        submit = { result -> onSave(Checkpoint(state, last, next, problems, storage, precautions), result) }
    ) {
        OutlinedTextField(next, { next = it }, label = { Text("Next action") }, modifier = Modifier.fillMaxWidth(), enabled = !vm.busy)
        OutlinedTextField(state, { state = it }, label = { Text("Physical state") }, modifier = Modifier.fillMaxWidth(), enabled = !vm.busy)
        OutlinedTextField(last, { last = it }, label = { Text("Last completed action") }, modifier = Modifier.fillMaxWidth(), enabled = !vm.busy)
        OutlinedTextField(problems, { problems = it }, label = { Text("Outstanding problems") }, modifier = Modifier.fillMaxWidth(), enabled = !vm.busy)
        OutlinedTextField(storage, { storage = it }, label = { Text("Component storage") }, modifier = Modifier.fillMaxWidth(), enabled = !vm.busy)
        OutlinedTextField(precautions, { precautions = it }, label = { Text("Precautions") }, modifier = Modifier.fillMaxWidth(), enabled = !vm.busy)
    }
}

@Composable
private fun SaveDialog(
    title: String,
    saveLabel: String,
    vm: WorkModel,
    valid: Boolean,
    onDismiss: () -> Unit,
    submit: (String) -> Unit,
    fields: @Composable ColumnScope.() -> Unit
) {
    val draftId = rememberSaveable { newId() }
    val result = vm.draftResult?.takeIf { it.id == draftId }
    val close = {
        vm.clearDraftResult(draftId)
        onDismiss()
    }
    val saved = result != null && result.failure == null
    LaunchedEffect(saved) { if (saved) close() }
    AlertDialog(
        onDismissRequest = { if (!vm.busy) close() },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                result?.failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                fields()
            }
        },
        confirmButton = {
            TextButton(enabled = valid && !vm.busy && !saved,
                onClick = { submit(draftId) }
            ) { Text(if (vm.busy) "Saving…" else saveLabel) }
        },
        dismissButton = { TextButton(enabled = !vm.busy, onClick = close) { Text("Cancel") } }
    )
}
