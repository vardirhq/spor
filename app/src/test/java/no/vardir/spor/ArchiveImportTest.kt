package no.vardir.spor

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class ArchiveImportTest {
    @get:Rule val folder = TemporaryFolder()

    private val project = Project(
        name = "Laptop hinge", description = "Left hinge squeaks", createdAt = 1_000, updatedAt = 2_000,
        status = Status.PAUSED.name, nextAction = "Reseat hinge screws", storage = "Screws in tray A"
    )
    private val photoId = newId()
    private val photoStep = Step(
        projectId = project.id, ordinal = 0, capturedAt = 1_500, title = "Original condition",
        photoName = "$photoId.jpg", partsNote = "4 × M2 screws", reviewed = true
    )
    private val noteStep = Step(projectId = project.id, ordinal = 1, capturedAt = 1_800, notes = "Lid removed")
    private val markers = listOf(
        Marker(stepId = photoStep.id, number = 1, x = 0.25f, y = 0.5f, note = "Hinge screw"),
        Marker(stepId = photoStep.id, number = 2, x = 0.75f, y = 0.1f)
    )
    private val photoBytes = ByteArray(50_000) { (it * 7).toByte() }

    /** A valid exported archive, as a map of entries that tests can change before zipping again. */
    private fun entries(): LinkedHashMap<String, ByteArray> {
        val originals = folder.newFolder()
        File(originals, "$photoId.jpg").writeBytes(photoBytes)
        val snapshot = ProjectSnapshot(project, listOf(RecordedStep(photoStep, markers), RecordedStep(noteStep, emptyList())))
        val out = ByteArrayOutputStream()
        writeArchive(snapshot, { File(originals, it) }, out, exportedAt = 9_000)
        val entries = linkedMapOf<String, ByteArray>()
        ZipInputStream(out.toByteArray().inputStream()).use { zip ->
            while (true) entries[(zip.nextEntry ?: break).name] = zip.readBytes()
        }
        return entries
    }

    private fun zip(entries: Map<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, bytes) -> zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
        }
    }.toByteArray()

    private fun withManifest(change: (JSONObject) -> Unit): ByteArray {
        val entries = entries()
        val manifest = JSONObject(entries.getValue(MANIFEST_NAME).toString(Charsets.UTF_8)).also(change)
        entries[MANIFEST_NAME] = manifest.toString().toByteArray()
        return zip(entries)
    }

    private lateinit var staging: File

    private fun read(bytes: ByteArray, limits: ArchiveLimits = ArchiveLimits(), checkImage: (File) -> Unit = {}): RestoredProject {
        staging = folder.newFolder()
        return readArchive(bytes.inputStream(), staging, checkImage, limits, time = 50_000)
    }

    private fun rejects(bytes: ByteArray, message: String, limits: ArchiveLimits = ArchiveLimits(), checkImage: (File) -> Unit = {}) {
        val error = assertThrows(ArchiveException::class.java) { read(bytes, limits, checkImage) }
        assertTrue("\"${error.message}\" should contain \"$message\"", error.message!!.contains(message))
    }

    @Test fun restoresAnExportAsAnIndependentCopy() {
        val restored = read(zip(entries()))

        val copy = restored.project
        assertNotEquals(project.id, copy.id)
        assertEquals(project.copy(id = copy.id, updatedAt = 50_000), copy)

        assertEquals(2, restored.steps.size)
        val (first, second) = restored.steps
        assertTrue(restored.steps.none { it.id == photoStep.id || it.id == noteStep.id })
        assertTrue(restored.steps.all { it.projectId == copy.id })
        assertEquals(photoStep.copy(id = first.id, projectId = copy.id, photoName = first.photoName), first)
        assertEquals(noteStep.copy(id = second.id, projectId = copy.id), second)

        val photoName = requireNotNull(first.photoName)
        assertNotEquals("$photoId.jpg", photoName)
        assertEquals(setOf(photoName), restored.files.keys)
        assertArrayEquals(photoBytes, restored.files.getValue(photoName).readBytes())
        assertTrue(restored.files.getValue(photoName).startsWith(staging))

        assertEquals(listOf(1, 2), restored.markers.map { it.number })
        assertTrue(restored.markers.all { it.stepId == first.id })
        assertTrue(restored.markers.none { m -> markers.any { it.id == m.id } })
        assertEquals(markers.map { Triple(it.x, it.y, it.note) }, restored.markers.map { Triple(it.x, it.y, it.note) })
    }

    @Test fun acceptsEntriesInAnyOrderAndAPhotosFolder() {
        val entries = entries()
        val reordered = linkedMapOf("photos/" to ByteArray(0))
        entries.filterKeys { it != MANIFEST_NAME }.forEach { (k, v) -> reordered[k] = v }
        reordered[MANIFEST_NAME] = entries.getValue(MANIFEST_NAME)
        assertEquals(1, read(zip(reordered)).files.size)
    }

    @Test fun rejectsFilesThatAreNotSporArchives() {
        rejects("not a zip".toByteArray(), "has no manifest.json")
        rejects(zip(mapOf("notes.txt" to ByteArray(1))), "unexpected file: notes.txt")
        rejects(zip(entries().apply { put(MANIFEST_NAME, "{".toByteArray()) }), "not valid JSON")
        rejects(withManifest { it.put("format", "other") }, "not a Spor archive")
    }

    @Test fun explainsNewerFormatVersions() {
        rejects(withManifest { it.put("version", 2) }, "format version 2. Update Spor")
        rejects(withManifest { it.put("version", 0) }, "unsupported format version")
        rejects(withManifest { it.put("version", "1") }, "unsupported format version")
    }

    @Test fun rejectsUnsafeAndUnexpectedPaths() {
        val bytes = photoBytes
        for (name in listOf("../evil.jpg", "/abs.jpg", "photos/../$photoId.jpg", "photos/x/$photoId.jpg", "photos/$photoId.JPG",
            "photos/${photoId.uppercase()}.jpg", "other/")) {
            rejects(zip(entries().apply { put(name, bytes) }), "unexpected file")
        }
    }

    @Test fun rejectsMissingExtraAndAlteredPhotos() {
        rejects(zip(entries().apply { remove("photos/$photoId.jpg") }), "missing from the archive")
        rejects(zip(entries().apply { put("photos/${newId()}.jpg", photoBytes) }), "is not listed in manifest.json")
        rejects(zip(entries().apply { put("photos/$photoId.jpg", photoBytes.copyOf().also { it[0] = 1 }) }), "does not match its recorded SHA-256")
        rejects(zip(entries().apply { put("photos/$photoId.jpg", photoBytes + 0) }), "has the wrong size")
        rejects(zip(entries()), "is not a readable JPEG", checkImage = { throw java.io.IOException("bad") })
    }

    @Test fun rejectsInvalidRelationsAndDuplicates() {
        rejects(withManifest { it.getJSONArray("steps").getJSONObject(1).put("projectId", newId()) }, "belongs to another project")
        rejects(withManifest { it.getJSONArray("photos").getJSONObject(0).put("stepId", newId()) }, "step that is not in the archive")
        rejects(withManifest { it.getJSONArray("annotations").getJSONObject(0).put("photoId", newId()) }, "photo that is not in the archive")
        rejects(withManifest { m ->
            val steps = m.getJSONArray("steps"); steps.getJSONObject(1).put("id", steps.getJSONObject(0).getString("id"))
        }, "appears more than once")
        rejects(withManifest { it.getJSONArray("steps").getJSONObject(1).put("ordinal", 0) }, "share position 0")
        rejects(withManifest { it.getJSONArray("annotations").getJSONObject(1).put("number", 1) }, "two markers numbered 1")
        rejects(withManifest { m ->
            val notes = m.getJSONArray("annotations"); notes.getJSONObject(1).put("id", notes.getJSONObject(0).getString("id"))
        }, "appears more than once")
        rejects(withManifest { it.getJSONArray("photos").getJSONObject(0).put("path", "photos/${newId()}.jpg") }, "path does not match")
    }

    @Test fun rejectsInvalidValues() {
        rejects(withManifest { it.getJSONObject("project").put("id", "not-an-id") }, "project.id is not a valid ID")
        rejects(withManifest { it.getJSONObject("project").put("name", "  ") }, "project.name is empty")
        rejects(withManifest { it.getJSONObject("project").put("status", "DELETED") }, "project.status is not valid")
        rejects(withManifest { it.getJSONObject("project").remove("checkpoint") }, "project.checkpoint is missing")
        rejects(withManifest { it.getJSONArray("steps").getJSONObject(0).put("ordinal", -1) }, "whole number of at least 0")
        rejects(withManifest { it.getJSONArray("steps").getJSONObject(0).put("timestamp", 1.5) }, "whole number of at least 0")
        rejects(withManifest { it.getJSONArray("steps").getJSONObject(0).put("title", 3) }, "must be text")
        rejects(withManifest { it.getJSONArray("annotations").getJSONObject(0).put("x", 1.5) }, "between 0 and 1")
        rejects(withManifest { it.getJSONArray("annotations").getJSONObject(0).put("number", 0) }, "at least 1")
        rejects(withManifest { it.getJSONArray("annotations").getJSONObject(0).put("type", "arrow") }, "type this version of Spor cannot show")
        rejects(withManifest { it.getJSONArray("photos").getJSONObject(0).put("mimeType", "image/png") }, "is not a JPEG")
        rejects(withManifest { it.getJSONArray("steps").getJSONObject(0).put("warnings", "Hot") }, "unknown field \"warnings\"")
    }

    @Test fun treatsAMissingPartsNoteAsEmpty() {
        val restored = read(withManifest { it.getJSONArray("steps").getJSONObject(0).remove("partsNote") })
        assertEquals("", restored.steps.first().partsNote)
    }

    @Test fun enforcesSizeAndCountLimits() {
        val archive = zip(entries())
        rejects(archive, "manifest.json is too large", ArchiveLimits(manifestBytes = 100))
        rejects(archive, "is too large", ArchiveLimits(photoBytes = 1_000))
        rejects(archive, "more than 0 photos", ArchiveLimits(photos = 0))
        rejects(archive, "larger than Spor accepts", ArchiveLimits(totalBytes = 10_000))
    }
}
