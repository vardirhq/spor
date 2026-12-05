package no.vardir.spor

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

class ArchiveExportTest {
    @get:Rule val folder = TemporaryFolder()

    private val project = Project(
        name = "Laptop hinge", description = "Left hinge squeaks", createdAt = 1_000, updatedAt = 2_000,
        status = Status.PAUSED.name, nextAction = "Reseat hinge screws", precautions = "Battery disconnected"
    )
    private val photoId = newId()
    private val photoStep = Step(
        id = newId(), projectId = project.id, ordinal = 0, capturedAt = 1_500, title = "Original condition",
        photoName = "$photoId.jpg", partsNote = "4 × M2 screws", reviewed = true
    )
    private val noteStep = Step(id = newId(), projectId = project.id, ordinal = 1, capturedAt = 1_800, notes = "Lid removed")
    private val markers = listOf(
        Marker(stepId = photoStep.id, number = 2, x = 0.75f, y = 0.1f),
        Marker(stepId = photoStep.id, number = 1, x = 0.25f, y = 0.5f, note = "Hinge screw")
    )
    private val snapshot = ProjectSnapshot(project, listOf(RecordedStep(photoStep, markers), RecordedStep(noteStep, emptyList())))

    @Test fun writesManifestAndUnchangedOriginals() {
        val original = folder.newFile("$photoId.jpg").apply { writeBytes(ByteArray(200_000) { (it * 31).toByte() }) }
        val bytes = original.readBytes()

        val entries = unzip(export { File(folder.root, it) })

        assertEquals(listOf(MANIFEST_NAME, "photos/$photoId.jpg"), entries.keys.toList())
        assertArrayEquals(bytes, entries.getValue("photos/$photoId.jpg"))
        assertArrayEquals(bytes, original.readBytes())

        val manifest = JSONObject(entries.getValue(MANIFEST_NAME).toString(Charsets.UTF_8))
        assertEquals("spor", manifest.getString("format"))
        assertEquals(1, manifest.getInt("version"))
        assertEquals(9_000L, manifest.getLong("exportedAt"))
        val archived = manifest.getJSONObject("project")
        assertEquals(project.id, archived.getString("id"))
        assertEquals("Laptop hinge", archived.getString("name"))
        assertEquals("PAUSED", archived.getString("status"))
        assertEquals(2_000L, archived.getLong("updatedAt"))
        assertEquals("Reseat hinge screws", archived.getJSONObject("checkpoint").getString("nextAction"))
        assertEquals("Battery disconnected", archived.getJSONObject("checkpoint").getString("precautions"))

        val steps = manifest.getJSONArray("steps")
        assertEquals(2, steps.length())
        val first = steps.getJSONObject(0)
        assertEquals(photoStep.id, first.getString("id"))
        assertEquals(project.id, first.getString("projectId"))
        assertEquals(1_500L, first.getLong("timestamp"))
        assertEquals("4 × M2 screws", first.getString("partsNote"))
        assertTrue(first.getBoolean("restorationReviewed"))
        assertEquals("Lid removed", steps.getJSONObject(1).getString("notes"))
        assertEquals(1L, steps.getJSONObject(1).getLong("ordinal"))

        val photo = manifest.getJSONArray("photos").let { assertEquals(1, it.length()); it.getJSONObject(0) }
        assertEquals(photoId, photo.getString("id"))
        assertEquals(photoStep.id, photo.getString("stepId"))
        assertEquals("photos/$photoId.jpg", photo.getString("path"))
        assertEquals("image/jpeg", photo.getString("mimeType"))
        assertEquals(bytes.size.toLong(), photo.getLong("byteLength"))
        assertEquals(sha256(bytes), photo.getString("sha256"))

        val annotations = manifest.getJSONArray("annotations")
        assertEquals(2, annotations.length())
        val marker = annotations.getJSONObject(0)
        assertEquals(markers[1].id, marker.getString("id"))
        assertEquals(photoId, marker.getString("photoId"))
        assertEquals("numberedMarker", marker.getString("type"))
        assertEquals(1, marker.getInt("number"))
        assertEquals(0.25f, marker.getDouble("x").toFloat(), 0f)
        assertEquals("Hinge screw", marker.getString("note"))
        assertEquals(0.1f, annotations.getJSONObject(1).getDouble("y").toFloat(), 0f)
    }

    @Test fun missingOriginalStopsTheExport() {
        val error = assertThrows(IOException::class.java) { export { File(folder.root, it) } }
        assertEquals("The photo for step 1 (Original condition) is missing.", error.message)
    }

    @Test fun originalChangedDuringCopyStopsTheExport() {
        val original = folder.newFile("$photoId.jpg").apply { writeBytes(ByteArray(10) { 1 }) }
        // Change the file after the first read, as another writer would, before the copy reads it again.
        val sink = object : OutputStream() {
            var changed = false
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
            override fun write(b: ByteArray, off: Int, len: Int) {
                if (!changed) { original.writeBytes(ByteArray(10) { 2 }); changed = true }
            }
        }
        val error = assertThrows(IOException::class.java) {
            writeArchive(snapshot, { File(folder.root, it) }, sink, exportedAt = 9_000)
        }
        assertEquals("A photo changed during export. Try again.", error.message)
    }

    @Test fun projectWithoutPhotosExportsOnlyTheManifest() {
        val notesOnly = ProjectSnapshot(project, listOf(RecordedStep(noteStep, emptyList())))
        val out = ByteArrayOutputStream()
        writeArchive(notesOnly, { error("No photos expected") }, out, exportedAt = 9_000)
        val manifest = JSONObject(unzip(out.toByteArray()).getValue(MANIFEST_NAME).toString(Charsets.UTF_8))
        assertEquals(0, manifest.getJSONArray("photos").length())
        assertEquals(0, manifest.getJSONArray("annotations").length())
    }

    @Test fun fileNamesAreSafeAndDated() {
        val time = 1_764_892_800_000 // 2025-12-05T00:00:00Z
        val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(time))
        assertEquals("Laptop hinge $date.spor", archiveFileName("Laptop hinge", time))
        assertEquals("Bike rear hub $date.spor", archiveFileName("Bike/rear: hub?", time))
        assertEquals("Spor project $date.spor", archiveFileName("../..", time))
        assertEquals("Æsj ørkesløs $date.spor", archiveFileName("Æsj ørkesløs", time))
    }

    private fun export(photo: (String) -> File): ByteArray =
        ByteArrayOutputStream().also { writeArchive(snapshot, photo, it, exportedAt = 9_000) }.toByteArray()

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val entries = linkedMapOf<String, ByteArray>()
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries[entry.name] = zip.readBytes()
            }
        }
        return entries
    }

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
