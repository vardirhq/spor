package no.vardir.spor

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal const val ARCHIVE_FORMAT = "spor"
internal const val ARCHIVE_VERSION = 1
internal const val ARCHIVE_MIME = "application/octet-stream"
internal const val MANIFEST_NAME = "manifest.json"

data class ProjectSnapshot(val project: Project, val steps: List<RecordedStep>)

private class ArchivePhoto(val id: String, val stepId: String, val file: File, val length: Long, val sha256: String) {
    val path get() = "photos/$id.jpg"
}

/**
 * Writes [snapshot] as a version 1 archive (docs/archive-v1.md) and closes [out].
 *
 * Each original is read twice: first to record its size and SHA-256 in the manifest, then while it is
 * copied unchanged into the archive. The copy must reproduce both values, so a photo that is missing or
 * changes during export stops the export with an error instead of producing an inconsistent archive.
 */
internal fun writeArchive(
    snapshot: ProjectSnapshot,
    photo: (String) -> File,
    out: OutputStream,
    exportedAt: Long = now()
) {
    val photos = snapshot.steps.mapNotNull { entry ->
        val name = entry.step.photoName ?: return@mapNotNull null
        val file = photo(name)
        if (!file.isFile) throw IOException("The photo for ${stepLabel(entry.step)} is missing.")
        val (length, sha256) = file.inputStream().use { digest(it, null) }
        ArchivePhoto(name.removeSuffix(".jpg"), entry.step.id, file, length, sha256)
    }
    val manifest = manifest(snapshot, photos, exportedAt).toString(2).toByteArray(Charsets.UTF_8)
    ZipOutputStream(out).use { zip ->
        zip.putNextEntry(ZipEntry(MANIFEST_NAME).apply { time = exportedAt })
        zip.write(manifest)
        zip.closeEntry()
        // JPEGs are already compressed.
        zip.setLevel(Deflater.NO_COMPRESSION)
        for (item in photos) {
            zip.putNextEntry(ZipEntry(item.path).apply { time = exportedAt })
            val (length, sha256) = item.file.inputStream().use { digest(it, zip) }
            zip.closeEntry()
            if (length != item.length || sha256 != item.sha256) {
                throw IOException("A photo changed during export. Try again.")
            }
        }
    }
}

/** A file name for the system save dialog, such as "Laptop hinge 2026-12-05.spor". */
internal fun archiveFileName(projectName: String, time: Long = now()): String {
    val name = projectName.replace(Regex("[^\\p{L}\\p{N} ._-]+"), " ").replace(Regex("\\s+"), " ")
        .trim(' ', '.').take(60).trimEnd().ifEmpty { "Spor project" }
    val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(time))
    return "$name $date.spor"
}

private fun stepLabel(step: Step) =
    if (step.title.isBlank()) "step ${step.ordinal + 1}" else "step ${step.ordinal + 1} (${step.title})"

private fun digest(input: java.io.InputStream, copy: OutputStream?): Pair<Long, String> {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    var length = 0L
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        digest.update(buffer, 0, read)
        copy?.write(buffer, 0, read)
        length += read
    }
    return length to digest.digest().joinToString("") { "%02x".format(it) }
}

private fun manifest(snapshot: ProjectSnapshot, photos: List<ArchivePhoto>, exportedAt: Long): JSONObject {
    val project = snapshot.project
    val photoIds = photos.associate { it.stepId to it.id }
    return JSONObject()
        .put("format", ARCHIVE_FORMAT)
        .put("version", ARCHIVE_VERSION)
        .put("exportedAt", exportedAt)
        .put("project", JSONObject()
            .put("id", project.id)
            .put("name", project.name)
            .put("description", project.description)
            .put("createdAt", project.createdAt)
            .put("updatedAt", project.updatedAt)
            .put("status", project.status)
            .put("checkpoint", JSONObject()
                .put("physicalState", project.physicalState)
                .put("lastAction", project.lastAction)
                .put("nextAction", project.nextAction)
                .put("problems", project.problems)
                .put("storage", project.storage)
                .put("precautions", project.precautions)))
        .put("steps", JSONArray(snapshot.steps.map { entry ->
            val step = entry.step
            JSONObject()
                .put("id", step.id)
                .put("projectId", step.projectId)
                .put("ordinal", step.ordinal)
                .put("timestamp", step.capturedAt)
                .put("title", step.title)
                .put("notes", step.notes)
                .put("partsNote", step.partsNote)
                .put("restorationReviewed", step.reviewed)
        }))
        .put("photos", JSONArray(photos.map { item ->
            JSONObject()
                .put("id", item.id)
                .put("stepId", item.stepId)
                .put("path", item.path)
                .put("mimeType", "image/jpeg")
                .put("byteLength", item.length)
                .put("sha256", item.sha256)
        }))
        .put("annotations", JSONArray(snapshot.steps.flatMap { entry ->
            val photoId = photoIds[entry.step.id] ?: return@flatMap emptyList()
            entry.markers.sortedBy { it.number }.map { marker ->
                JSONObject()
                    .put("id", marker.id)
                    .put("photoId", photoId)
                    .put("type", "numberedMarker")
                    .put("number", marker.number)
                    .put("x", marker.x.toString().toDouble())
                    .put("y", marker.y.toString().toDouble())
                    .put("note", marker.note)
            }
        }))
}
