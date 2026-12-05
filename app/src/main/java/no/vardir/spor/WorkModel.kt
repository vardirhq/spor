package no.vardir.spor

import android.app.Application
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.DateFormat
import java.util.Date

internal data class DraftResult(val id: String, val failure: String?)

class WorkModel(app: Application) : AndroidViewModel(app) {
    private val db = Room.databaseBuilder(app, WorkDatabase::class.java, "spor.db")
        .addMigrations(MARKER_NOTES_MIGRATION, PARTS_NOTE_MIGRATION)
        .build()
    private val dao = db.work()
    private val captures = CaptureStore(File(app.filesDir, "originals"), dao)
    // Same file system as the originals, so validated photos can be moved into place.
    private val importStaging = File(app.filesDir, "import-staging")
    val projects = dao.projects()
    fun steps(id: String) = dao.steps(id)
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    internal var draftResult by mutableStateOf<DraftResult?>(null)
        private set

    internal fun clearDraftResult(id: String) {
        if (draftResult?.id == id) draftResult = null
    }

    var notice by mutableStateOf<String?>(null)
        private set

    init {
        write {
            // Left behind only if the process stopped mid-import; nothing in it was ever committed.
            importStaging.deleteRecursively()
            reconcileCaptures()
        }
    }

    fun dismissNotice() { notice = null }

    private suspend fun reconcileCaptures() {
        val report = captures.reconcile()
        withContext(Dispatchers.Main) { notice = report.message() }
    }

    fun clearError() { error = null }
    fun fail(message: String) { error = message }

    private fun write(draftId: String? = null, action: suspend () -> Unit) {
        if (busy) return
        if (draftId != null) clearDraftResult(draftId)
        busy = true
        viewModelScope.launch {
            val failure = try {
                withContext(Dispatchers.IO) { action() }
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.message ?: "Could not save your work."
            } finally {
                busy = false
            }
            if (draftId != null) draftResult = DraftResult(draftId, failure)
            else if (failure != null) fail(failure)
        }
    }

    fun create(name: String, description: String, draftId: String) = write(draftId) {
        require(name.isNotBlank()) { "Enter a project name." }
        dao.createProject(Project(id = draftId, name = name.trim(), description = description.trim()))
    }

    fun editProject(id: String, name: String, description: String, draftId: String) = write(draftId) {
        dao.editProject(id, name, description)
    }

    fun note(project: String, title: String, notes: String, draftId: String) = write(draftId) {
        dao.commitStep(Step(id = draftId, projectId = project, title = title, notes = notes))
    }

    fun edit(id: String, title: String, notes: String, partsNote: String, draftId: String) = write(draftId) {
        dao.editStep(id, title, notes, partsNote)
    }

    fun status(id: String, target: Status) = write {
        dao.changeStatus(id, target)
        if (target == Status.ACTIVE) reconcileCaptures()
    }

    fun pause(id: String, checkpoint: Checkpoint, draftId: String) = write(draftId) {
        dao.changeStatus(id, Status.PAUSED, checkpoint)
    }

    fun review(id: String, checked: Boolean) = write { dao.markReviewed(id, checked) }
    fun marker(id: String, x: Float, y: Float) = write { dao.addMarker(id, x, y) }

    fun editMarkerNote(id: String, note: String, draftId: String) = write(draftId) {
        dao.editMarkerNote(id, note)
    }

    /** Writes a project archive to [target], a document the user just created with the system save dialog. */
    fun exportArchive(projectId: String, target: Uri) = exportDocument(projectId, target, "archive") { snapshot, out ->
        writeArchive(snapshot, captures::photo, out)
        "Exported \"${snapshot.project.name}\" with its original photos. Keep the file somewhere other than this phone."
    }

    /** Writes a PDF report of a project to [target]. It is a readable record, not an archive that can be restored. */
    fun exportReport(projectId: String, target: Uri) = exportDocument(projectId, target, "report") { snapshot, out ->
        val time = now()
        val format = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        val blocks = reportBlocks(snapshot, time) { format.format(Date(it)) }
        ReportRenderer(captures::photo, "${snapshot.project.name} · Spor report").write(blocks, out)
        "Created a PDF report of \"${snapshot.project.name}\". It cannot be imported; use Export archive for a restorable copy."
    }

    private fun exportDocument(
        projectId: String,
        target: Uri,
        kind: String,
        produce: (ProjectSnapshot, java.io.OutputStream) -> String
    ) {
        val resolver = getApplication<Application>().contentResolver
        if (busy) {
            runCatching { DocumentsContract.deleteDocument(resolver, target) }
            fail("Another save is in progress. Export the $kind again when it finishes.")
            return
        }
        write {
            val message = try {
                val snapshot = dao.snapshot(projectId)
                val out = checkNotNull(resolver.openOutputStream(target, "wt")) { "Could not open the chosen file." }
                out.use { produce(snapshot, it) }
            } catch (e: Throwable) {
                val removed = runCatching { DocumentsContract.deleteDocument(resolver, target) }.getOrDefault(false)
                if (e is CancellationException) throw e
                throw IOException("Export failed: ${e.message ?: "Could not write the $kind."} " + if (removed)
                    "The incomplete file was removed." else "An incomplete file may remain at the chosen location. Do not use it.", e)
            }
            withContext(Dispatchers.Main) { notice = message }
        }
    }

    /** Restores an archive the user picked with the system file dialog as a new project. */
    fun importArchive(source: Uri) {
        if (busy) {
            fail("Another save is in progress. Import the archive again when it finishes.")
            return
        }
        val resolver = getApplication<Application>().contentResolver
        write {
            val restored = try {
                val input = checkNotNull(resolver.openInputStream(source)) { "Could not open the chosen file." }
                input.use { captures.restore(it, importStaging) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ArchiveException) {
                throw IOException("${e.message} Your existing projects were not changed.", e)
            } catch (e: Exception) {
                throw IOException("Import failed: ${e.message ?: "Could not read the archive."} " +
                    "Your existing projects were not changed.", e)
            }
            val photos = restored.files.size
            withContext(Dispatchers.Main) {
                notice = "Restored \"${restored.project.name}\" as a separate project with ${restored.steps.size} " +
                    (if (restored.steps.size == 1) "step" else "steps") + " and $photos " +
                    (if (photos == 1) "photo." else "photos.")
            }
        }
    }

    fun stagingFile(): File = captures.stagingFile()

    fun photo(name: String): File = captures.photo(name)

    fun savePhoto(projectId: String, staging: File, onSaved: () -> Unit) {
        if (busy) {
            staging.delete()
            fail("Another save is in progress. Please capture again.")
            return
        }
        busy = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { captures.save(projectId, staging) }
                onSaved()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e.message ?: "Could not save photo.")
            } finally {
                staging.delete()
                busy = false
            }
        }
    }
}
