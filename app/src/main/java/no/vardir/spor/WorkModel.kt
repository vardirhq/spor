package no.vardir.spor

import android.app.Application
import android.graphics.ImageDecoder
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile

class WorkModel(app: Application) : AndroidViewModel(app) {
    private val db = Room.databaseBuilder(app, WorkDatabase::class.java, "spor.db").build()
    private val dao = db.work()
    private val originals = File(app.filesDir, "originals")
    val projects = dao.projects()
    fun steps(id: String) = dao.steps(id)
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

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
    }
    fun review(id: String, checked: Boolean) = write { dao.markReviewed(id, checked) }
    fun marker(id: String, x: Float, y: Float) = write { dao.addMarker(id, x, y) }

    fun stagingFile(): File {
        check(originals.isDirectory || originals.mkdirs()) { "Cannot open photo storage." }
        return File.createTempFile("capture-", ".jpg.part", originals)
    }

    fun photo(name: String): File {
        require(name.matches(Regex("[a-f0-9-]{36}\\.jpg")))
        return File(originals, name)
    }

    fun savePhoto(projectId: String, staging: File, onSaved: () -> Unit) {
        if (busy) {
            staging.delete()
            fail("Another save is in progress. Please capture again.")
            return
        }
        busy = true
        viewModelScope.launch {
            var destination: File? = null
            try {
                withContext(Dispatchers.IO) {
                    check(staging.length() > 0) { "Camera returned an empty photo." }
                    val preview = ImageDecoder.decodeBitmap(ImageDecoder.createSource(staging)) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        decoder.setTargetSampleSize(maxOf(1, maxOf(info.size.width, info.size.height) / 256))
                    }
                    preview.recycle()
                    RandomAccessFile(staging, "rw").use { it.fd.sync() }
                    val name = newId() + ".jpg"
                    val final = photo(name)
                    check(!final.exists() && staging.renameTo(final)) { "Could not finalize photo." }
                    destination = final
                    dao.append(Step(projectId = projectId, photoName = name))
                }
                onSaved()
            } catch (e: CancellationException) {
                // A commit may have completed; preserve finalized data for reconciliation.
                throw e
            } catch (e: Exception) {
                // Preserve finalized originals even on ambiguous database failure.
                error = (e.message ?: "Could not save photo.") +
                    if (destination != null) " Original retained in private storage." else ""
            } finally {
                staging.delete()
                busy = false
            }
        }
    }
}
