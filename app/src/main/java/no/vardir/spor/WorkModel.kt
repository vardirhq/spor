package no.vardir.spor

import android.app.Application
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class WorkModel(app: Application) : AndroidViewModel(app) {
    private val db = Room.databaseBuilder(app, WorkDatabase::class.java, "spor.db").build()
    private val dao = db.work()
    private val captures = CaptureStore(File(app.filesDir, "originals"), dao)
    val projects = dao.projects()
    fun steps(id: String) = dao.steps(id)
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    var recoveryNotice by mutableStateOf<String?>(null)
        private set

    init { write { reconcileCaptures() } }

    fun dismissRecoveryNotice() { recoveryNotice = null }

    private suspend fun reconcileCaptures() {
        val report = captures.reconcile()
        withContext(Dispatchers.Main) { recoveryNotice = report.message() }
    }

    fun clearError() { error = null }
    fun fail(message: String) { error = message }

    private fun write(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try { withContext(Dispatchers.IO) { action() } }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "Could not save your work." }
            finally { busy = false }
        }
    }

    fun create(name: String, description: String) = write {
        require(name.isNotBlank())
        dao.insertProject(Project(name = name.trim(), description = description.trim()))
    }
    fun note(project: String, title: String, notes: String) = write {
        dao.append(Step(projectId = project, title = title, notes = notes))
    }
    fun edit(id: String, title: String, notes: String) = write { dao.editStep(id, title, notes) }
    fun status(id: String, target: Status, checkpoint: Checkpoint? = null) = write {
        dao.changeStatus(id, target, checkpoint)
        if (target == Status.ACTIVE) reconcileCaptures()
    }
    fun review(id: String, checked: Boolean) = write { dao.markReviewed(id, checked) }
    fun marker(id: String, x: Float, y: Float) = write { dao.addMarker(id, x, y) }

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
