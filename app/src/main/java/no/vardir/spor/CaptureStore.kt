package no.vardir.spor

import android.graphics.ImageDecoder
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile

internal class CaptureStore(private val originals: File, private val dao: WorkDao) {
    fun stagingFile(): File {
        check(originals.isDirectory || originals.mkdirs()) { "Cannot open photo storage." }
        return File.createTempFile("capture-", ".jpg.part", originals)
    }

    fun photo(name: String): File {
        require(photoName.matches(name))
        return File(originals, name)
    }

    suspend fun save(projectId: String, staging: File) {
        validatePhoto(staging)
        RandomAccessFile(staging, "rw").use { it.fd.sync() }

        val id = newId()
        val destination = photo("$id.jpg")
        val intent = File(originals, "$projectId-$id.pending")
        check(intent.createNewFile()) { "Could not record pending capture." }
        if (destination.exists() || !staging.renameTo(destination)) {
            intent.delete()
            error("Could not finalize photo.")
        }
        try {
            commit(intent, id, projectId, destination)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw IOException("Could not add the photo to the timeline. Spor retained the original for recovery.", e)
        }
    }

    /**
     * Imports an archive as a new, independent project. The archive is staged and fully validated under
     * [stagingRoot], which must be on the same file system as the originals. Only then are its photos moved
     * into the originals under fresh names and the project committed in one transaction.
     */
    suspend fun restore(input: InputStream, stagingRoot: File): RestoredProject {
        val staging = File(stagingRoot, newId())
        check(staging.mkdirs()) { "Could not prepare the import." }
        try {
            val restored = readArchive(input, staging, ::validatePhoto)
            check(originals.isDirectory || originals.mkdirs()) { "Cannot open photo storage." }
            val moved = mutableListOf<File>()
            try {
                for ((name, file) in restored.files) {
                    val destination = photo(name)
                    if (destination.exists() || !file.renameTo(destination)) error("Could not store an imported photo.")
                    moved += destination
                }
                dao.restore(restored.project, restored.steps, restored.markers)
            } catch (e: Throwable) {
                // These copies were never part of a committed project. Existing originals are untouched.
                moved.forEach { it.delete() }
                throw e
            }
            return restored
        } finally {
            staging.deleteRecursively()
        }
    }

    suspend fun reconcile(): RecoveryReport {
        if (!originals.exists()) return RecoveryReport()
        val files = checkNotNull(originals.listFiles()) { "Could not inspect photo storage." }
        val pendingPhotos = mutableSetOf<String>()
        var recovered = 0
        var pending = 0
        val intents = files.mapNotNull { file ->
            val match = pendingName.matchEntire(file.name) ?: return@mapNotNull null
            val (projectId, id) = match.destructured
            CaptureIntent(file, id, projectId, photo("$id.jpg"))
        }
        for (intent in intents.sortedWith(compareBy({ it.original.lastModified() }, { it.id }))) {
            if (!intent.original.exists()) {
                // Process stopped before the rename. Preserve any unfinished staging bytes.
                intent.file.delete()
                continue
            }
            pendingPhotos += intent.original.name
            if (dao.step(intent.id) != null) {
                commit(intent.file, intent.id, intent.projectId, intent.original)
                continue
            }
            if (dao.project(intent.projectId)?.status != Status.ACTIVE.name) {
                pending++
                continue
            }
            try {
                validatePhoto(intent.original)
            } catch (_: IOException) {
                pending++
                continue
            }
            commit(intent.file, intent.id, intent.projectId, intent.original)
            recovered++
        }
        val referenced = dao.photoNames().toSet()
        return RecoveryReport(
            recovered = recovered,
            pending = pending,
            unfinished = files.count { it.name.startsWith("capture-") && it.name.endsWith(".jpg.part") },
            unlinked = files.count { photoName.matches(it.name) && it.name !in pendingPhotos && it.name !in referenced }
        )
    }

    private suspend fun commit(intent: File, id: String, projectId: String, original: File) {
        dao.commitStep(Step(
            id = id, projectId = projectId, photoName = original.name, capturedAt = original.lastModified()
        ))
        // A leftover intent is safe to retry. Never delete the original here.
        intent.delete()
    }

    private fun validatePhoto(file: File) {
        if (file.length() == 0L) throw IOException("Camera returned an empty photo.")
        val preview = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            if (info.mimeType != "image/jpeg") throw IOException("Camera did not return a JPEG.")
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val dimension = maxOf(info.size.width, info.size.height)
            decoder.setTargetSampleSize(1 + (dimension - 1) / 256)
        }
        preview.recycle()
    }

    private data class CaptureIntent(val file: File, val id: String, val projectId: String, val original: File)

    private companion object {
        const val UUID = "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}"
        val photoName = Regex("$UUID\\.jpg")
        val pendingName = Regex("($UUID)-($UUID)\\.pending")
    }
}

internal data class RecoveryReport(
    val recovered: Int = 0,
    val pending: Int = 0,
    val unfinished: Int = 0,
    val unlinked: Int = 0
) {
    fun message(): String? = listOfNotNull(
        "Recovered photos added to timelines: $recovered.".takeIf { recovered > 0 },
        "Pending captures kept in private storage: $pending. Recovery retries when Spor reopens or a project resumes."
            .takeIf { pending > 0 },
        "Unfinished captures kept in private storage: $unfinished.".takeIf { unfinished > 0 },
        "Photos without a timeline entry or project link kept in private storage: $unlinked.".takeIf { unlinked > 0 }
    ).takeIf { it.isNotEmpty() }?.joinToString(" ")
}
