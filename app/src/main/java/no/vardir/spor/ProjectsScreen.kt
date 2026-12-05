package no.vardir.spor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

@Composable
internal fun ColumnScope.ProjectsScreen(
    projects: List<Project>,
    canCreate: Boolean,
    onCreate: () -> Unit,
    onImport: () -> Unit,
    onOpen: (String) -> Unit
) {
    LazyColumn(
        Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(color = JournalGreen, contentColor = Color.White, shape = MaterialTheme.shapes.extraLarge) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 24.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        JournalMark(JournalLime)
                        Text("Spor", color = JournalLime, style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(18.dp))
                    Text("Projects", style = MaterialTheme.typography.displaySmall)
                    if (projects.isNotEmpty()) {
                        val active = projects.count { it.status == Status.ACTIVE.name }
                        val paused = projects.count { it.status == Status.PAUSED.name }
                        Text(
                            "$active active  ·  $paused paused",
                            Modifier.padding(top = 8.dp),
                            color = JournalMist,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
        if (projects.isEmpty()) {
            item {
                JournalEmptyState(
                    "Start a project",
                    "Record the original condition before you take anything apart.",
                    Modifier.padding(top = 16.dp)
                )
            }
        }
        items(projects, key = { it.id }) { project ->
            ProjectRow(project) { onOpen(project.id) }
        }
    }
    JournalActions {
        Button(
            onClick = onCreate, enabled = canCreate, shape = MaterialTheme.shapes.medium,
            modifier = Modifier.weight(1.5f).heightIn(min = 56.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("New project")
        }
        OutlinedButton(
            onClick = onImport, enabled = canCreate, shape = MaterialTheme.shapes.medium,
            modifier = Modifier.weight(1f).heightIn(min = 56.dp)
        ) {
            Text("Import archive", textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun ProjectRow(project: Project, onClick: () -> Unit) {
    val status = Status.valueOf(project.status)
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        color = scheme.surface,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, scheme.outlineVariant)
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(color = scheme.primaryContainer, shape = MaterialTheme.shapes.medium) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    JournalMark(scheme.onPrimaryContainer)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(project.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (project.description.isNotBlank()) {
                    Text(project.description, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (status == Status.PAUSED && project.nextAction.isNotBlank()) {
                    Text("Next: " + project.nextAction, color = scheme.onSurface,
                        style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ProjectStatus(status)
                    Text(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(project.updatedAt)),
                        Modifier.weight(1f), color = scheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                }
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null,
                modifier = Modifier.size(19.dp).align(Alignment.CenterVertically), tint = scheme.primary)
        }
    }
}

@Composable
internal fun ProjectStatus(status: Status) {
    val scheme = MaterialTheme.colorScheme
    val (background, foreground, title) = when (status) {
        Status.ACTIVE -> Triple(scheme.primaryContainer, scheme.onPrimaryContainer, "Active")
        Status.PAUSED -> Triple(scheme.secondaryContainer, scheme.onSecondaryContainer, "Paused")
        Status.COMPLETED -> Triple(scheme.surfaceVariant, scheme.onSurfaceVariant, "Completed")
        Status.ARCHIVED -> Triple(scheme.surfaceVariant, scheme.onSurfaceVariant, "Archived")
    }
    Surface(color = background, contentColor = foreground, shape = MaterialTheme.shapes.small) {
        Text(title, Modifier.padding(horizontal = 9.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun JournalEmptyState(title: String, detail: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier.fillMaxWidth(),
        color = scheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, scheme.outlineVariant)
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(detail, color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
