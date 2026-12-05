package no.vardir.spor

import android.content.ActivityNotFoundException
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { SporTheme { SporApp() } }
    }
}

@Composable
internal fun SporApp(vm: WorkModel = viewModel()) {
    val projects by vm.projects.collectAsState(initial = null)
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var mode by rememberSaveable { mutableStateOf("timeline") }
    var create by rememberSaveable { mutableStateOf(false) }
    val project = projects?.find { it.id == selected }
    // .spor has no registered MIME type, so any file can be picked; the importer validates it.
    val importSource = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importArchive(uri)
    }
    val back = {
        if (mode == "timeline") selected = null else mode = "timeline"
    }
    BackHandler(selected != null && mode != "camera", onBack = back)
    Scaffold(contentWindowInsets = WindowInsets.safeDrawing, containerColor = MaterialTheme.colorScheme.background) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().fillMaxHeight()) {
                vm.error?.let { Notice(it, isError = true, onDismiss = vm::clearError) }
                vm.notice?.let { Notice(it, isError = false, onDismiss = vm::dismissNotice) }
                if (vm.busy && mode != "camera") LinearProgressIndicator(Modifier.fillMaxWidth())
                when {
                    projects == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    project == null -> ProjectsScreen(
                        projects.orEmpty(), canCreate = !vm.busy, onCreate = { create = true },
                        onImport = {
                            try {
                                importSource.launch(arrayOf("*/*"))
                            } catch (_: ActivityNotFoundException) {
                                vm.fail("This device has no app for opening files.")
                            }
                        },
                        onOpen = { selected = it; mode = "timeline" }
                    )
                    mode == "camera" -> CameraScreen(vm, project) { mode = "timeline" }
                    else -> key(project.id) {
                        WorkLogScreen(vm, project, reverse = mode == "review", onBack = back,
                            onCapture = { mode = "camera" }, onReview = { mode = "review" })
                    }
                }
            }
        }
    }
    if (create) EditDialog("New project", "", "", "Name", "Description", vm,
        canSave = { name, _ -> name.isNotBlank() }, onDismiss = { create = false }, onSave = vm::create)
}

@Composable
internal fun JournalNavigation(
    backLabel: String,
    title: String = "",
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(backLabel)
        }
        Text(title, Modifier.weight(1f).padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleMedium)
        actions()
    }
}

@Composable
internal fun JournalActions(content: @Composable RowScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }
    }
}

@Composable
private fun Notice(message: String, isError: Boolean, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
        color = if (isError) scheme.errorContainer else scheme.secondaryContainer,
        contentColor = if (isError) scheme.onErrorContainer else scheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.medium
    ) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, Modifier.weight(1f).padding(vertical = 10.dp), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)) {
                Text("Dismiss")
            }
        }
    }
}
