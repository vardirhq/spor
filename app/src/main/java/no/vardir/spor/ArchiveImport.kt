package no.vardir.spor

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/** A user-facing reason why an archive was not imported. */
internal class ArchiveException(message: String, cause: Throwable? = null) : IOException(message, cause)

internal data class ArchiveLimits(
    val manifestBytes: Long = 4L shl 20,
    val photos: Int = 2_000,
    val photoBytes: Long = 64L shl 20,
    val totalBytes: Long = 4L shl 30
)

/** A validated archive with fresh IDs, ready to commit. [files] maps each new photo name to its staged file. */
internal class RestoredProject(
    val project: Project,
    val steps: List<Step>,
    val markers: List<Marker>,
    val files: Map<String, File>
)

private const val UUID_PATTERN = "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}"
private val uuid = Regex(UUID_PATTERN)
private val photoEntry = Regex("photos/($UUID_PATTERN)\\.jpg")
private val sha256Hex = Regex("[a-f0-9]{64}")

/**
 * Reads a version 1 archive (docs/archive-v1.md) from [input] into [staging] and validates all of it.
 *
 * Nothing outside [staging] is written. Every check in the importer rules must pass before this returns;
 * otherwise it throws [ArchiveException] and the caller deletes [staging]. [checkImage] must throw if a
 * staged photo is not a decodable JPEG.
 */
internal fun readArchive(
    input: InputStream,
    staging: File,
    checkImage: (File) -> Unit,
    limits: ArchiveLimits = ArchiveLimits(),
    time: Long = now(),
    freshId: () -> String = ::newId
): RestoredProject {
    var manifestBytes: ByteArray? = null
    val staged = linkedMapOf<String, StagedPhoto>()
    var total = 0L
    try {
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                when {
                    entry.isDirectory && name == "photos/" -> Unit
                    name == MANIFEST_NAME -> {
                        if (manifestBytes != null) damaged("$MANIFEST_NAME appears more than once.")
                        val bytes = java.io.ByteArrayOutputStream()
                        total += copyBounded(zip, bytes, limits.manifestBytes, "$MANIFEST_NAME is too large.")
                        manifestBytes = bytes.toByteArray()
                    }
                    else -> {
                        val id = photoEntry.matchEntire(name)?.groupValues?.get(1)
                            ?: damaged("It contains an unexpected file: ${name.take(80)}")
                        if (id in staged) damaged("$name appears more than once.")
                        if (staged.size >= limits.photos) damaged("It contains more than ${limits.photos} photos.")
                        val file = File(staging, "$id.jpg")
                        val digest = MessageDigest.getInstance("SHA-256")
                        val length = FileOutputStream(file).use { out ->
                            val length = copyBounded(zip, DigestOutput(out, digest), limits.photoBytes, "$name is too large.")
                            out.fd.sync()
                            length
                        }
                        staged[id] = StagedPhoto(file, length, digest.digest().toHex())
                        total += length
                    }
                }
                if (total > limits.totalBytes) damaged("It is larger than Spor accepts.")
            }
        }
    } catch (e: ZipException) {
        throw ArchiveException("This file is not a readable Spor archive.", e)
    }
    val bytes = manifestBytes ?: throw ArchiveException("This file is not a Spor archive: it has no $MANIFEST_NAME.")
    val json = try {
        JSONObject(String(bytes, Charsets.UTF_8))
    } catch (e: JSONException) {
        throw ArchiveException("This archive's $MANIFEST_NAME is not valid JSON.", e)
    }
    return parseManifest(json, staged, checkImage, time, freshId)
}

private class StagedPhoto(val file: File, val length: Long, val sha256: String)

private class DigestOutput(private val out: OutputStream, private val digest: MessageDigest) : OutputStream() {
    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
    override fun write(b: ByteArray, off: Int, len: Int) {
        digest.update(b, off, len)
        out.write(b, off, len)
    }
}

private fun copyBounded(input: InputStream, out: OutputStream, limit: Long, tooLarge: String): Long {
    val buffer = ByteArray(64 * 1024)
    var length = 0L
    while (true) {
        val read = input.read(buffer)
        if (read < 0) return length
        length += read
        if (length > limit) damaged(tooLarge)
        out.write(buffer, 0, read)
    }
}

private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }

private fun damaged(detail: String): Nothing = throw ArchiveException("This archive cannot be imported. $detail")

/** Reads one JSON object, rejecting fields this version of the format does not define. */
private class Fields(private val obj: JSONObject, private val where: String, vararg allowed: String) {
    init {
        val unknown = obj.keys().asSequence().firstOrNull { it !in allowed }
        if (unknown != null) damaged("$where has an unknown field \"${unknown.take(40)}\".")
    }

    private fun value(key: String): Any = obj.opt(key)?.takeIf { it != JSONObject.NULL } ?: damaged("$where.$key is missing.")
    fun has(key: String) = obj.has(key)
    fun text(key: String) = value(key) as? String ?: damaged("$where.$key must be text.")
    fun id(key: String) = text(key).also { if (!uuid.matches(it)) damaged("$where.$key is not a valid ID.") }
    fun bool(key: String) = value(key) as? Boolean ?: damaged("$where.$key must be true or false.")
    fun whole(key: String): Long {
        val number = value(key) as? Number ?: damaged("$where.$key must be a number.")
        return number.toString().toLongOrNull()?.takeIf { it >= 0 } ?: damaged("$where.$key must be a whole number of at least 0.")
    }
    fun fraction(key: String): Float {
        val number = (value(key) as? Number)?.toDouble() ?: damaged("$where.$key must be a number.")
        if (!number.isFinite() || number < 0.0 || number > 1.0) damaged("$where.$key must be between 0 and 1.")
        return number.toFloat()
    }
    fun obj(key: String) = value(key) as? JSONObject ?: damaged("$where.$key must be an object.")
    fun objects(key: String): List<JSONObject> {
        val array = value(key) as? JSONArray ?: damaged("$where.$key must be a list.")
        return (0 until array.length()).map { array.opt(it) as? JSONObject ?: damaged("$where.$key[$it] must be an object.") }
    }
}

private fun parseManifest(
    json: JSONObject,
    staged: Map<String, StagedPhoto>,
    checkImage: (File) -> Unit,
    time: Long,
    freshId: () -> String
): RestoredProject {
    // Check the format before anything else so newer archives get a clear message.
    if (json.opt("format") != ARCHIVE_FORMAT) throw ArchiveException("This file is not a Spor archive.")
    val version = (json.opt("version") as? Number)?.toString()?.toLongOrNull()
    if (version != ARCHIVE_VERSION.toLong()) {
        throw ArchiveException(
            if (version != null && version > ARCHIVE_VERSION) "This archive uses format version $version. Update Spor to import it."
            else "This archive has an unsupported format version."
        )
    }
    val root = Fields(json, "manifest", "format", "version", "exportedAt", "project", "steps", "photos", "annotations")
    root.whole("exportedAt")

    val p = Fields(root.obj("project"), "project", "id", "name", "description", "createdAt", "updatedAt", "status", "checkpoint")
    val projectId = p.id("id")
    val name = p.text("name").trim().ifEmpty { damaged("project.name is empty.") }
    val status = p.text("status").takeIf { s -> Status.entries.any { it.name == s } } ?: damaged("project.status is not valid.")
    val c = Fields(p.obj("checkpoint"), "project.checkpoint",
        "physicalState", "lastAction", "nextAction", "problems", "storage", "precautions")
    val newProjectId = freshId()
    val project = Project(
        id = newProjectId, name = name, description = p.text("description"),
        createdAt = p.whole("createdAt"), updatedAt = maxOf(time, p.whole("updatedAt")), status = status,
        physicalState = c.text("physicalState"), lastAction = c.text("lastAction"), nextAction = c.text("nextAction"),
        problems = c.text("problems"), storage = c.text("storage"), precautions = c.text("precautions")
    )

    val stepIds = mutableMapOf<String, String>()
    val ordinals = mutableSetOf<Long>()
    val steps = root.objects("steps").mapIndexed { index, obj ->
        val s = Fields(obj, "steps[$index]", "id", "projectId", "ordinal", "timestamp", "title", "notes",
            "partsNote", "restorationReviewed")
        val id = s.id("id")
        if (id in stepIds) damaged("Step $id appears more than once.")
        if (s.id("projectId") != projectId) damaged("steps[$index] belongs to another project.")
        val ordinal = s.whole("ordinal")
        if (!ordinals.add(ordinal)) damaged("Two steps share position $ordinal.")
        stepIds[id] = freshId()
        Step(
            id = stepIds.getValue(id), projectId = newProjectId, ordinal = ordinal, capturedAt = s.whole("timestamp"),
            title = s.text("title"), notes = s.text("notes"),
            partsNote = if (s.has("partsNote")) s.text("partsNote") else "",
            reviewed = s.bool("restorationReviewed")
        )
    }.associateBy { it.id }.toMutableMap()

    val photos = root.objects("photos")
    if (photos.size > staged.size) damaged("A photo listed in $MANIFEST_NAME is missing from the archive.")
    val photoSteps = mutableMapOf<String, String>()
    val files = linkedMapOf<String, File>()
    photos.forEachIndexed { index, obj ->
        val f = Fields(obj, "photos[$index]", "id", "stepId", "path", "mimeType", "byteLength", "sha256")
        val id = f.id("id")
        if (id in photoSteps) damaged("Photo $id appears more than once.")
        val stepId = stepIds[f.id("stepId")] ?: damaged("photos[$index] belongs to a step that is not in the archive.")
        if (stepId in photoSteps.values) damaged("A step has more than one photo. This version of Spor stores one per step.")
        if (f.text("path") != "photos/$id.jpg") damaged("photos[$index].path does not match its ID.")
        if (f.text("mimeType") != "image/jpeg") damaged("photos[$index] is not a JPEG.")
        val file = staged[id] ?: damaged("photos/$id.jpg is missing from the archive.")
        if (file.length != f.whole("byteLength")) damaged("photos/$id.jpg has the wrong size.")
        val sha256 = f.text("sha256")
        if (!sha256Hex.matches(sha256)) damaged("photos[$index].sha256 is not a SHA-256 digest.")
        if (file.sha256 != sha256) damaged("photos/$id.jpg does not match its recorded SHA-256.")
        try {
            checkImage(file.file)
        } catch (e: Exception) {
            throw ArchiveException("This archive cannot be imported. photos/$id.jpg is not a readable JPEG.", e)
        }
        photoSteps[id] = stepId
        val photoName = "${freshId()}.jpg"
        files[photoName] = file.file
        steps[stepId] = steps.getValue(stepId).copy(photoName = photoName)
    }
    staged.keys.firstOrNull { it !in photoSteps }?.let { damaged("photos/$it.jpg is not listed in $MANIFEST_NAME.") }

    val markerIds = mutableSetOf<String>()
    val numbers = mutableSetOf<Pair<String, Int>>()
    val markers = root.objects("annotations").mapIndexed { index, obj ->
        val a = Fields(obj, "annotations[$index]", "id", "photoId", "type", "number", "x", "y", "note")
        if (!markerIds.add(a.id("id"))) damaged("Annotation ${a.id("id")} appears more than once.")
        val stepId = photoSteps[a.id("photoId")] ?: damaged("annotations[$index] belongs to a photo that is not in the archive.")
        if (a.text("type") != "numberedMarker") damaged("annotations[$index] has a type this version of Spor cannot show.")
        val number = a.whole("number").takeIf { it in 1..Int.MAX_VALUE }?.toInt()
            ?: damaged("annotations[$index].number must be at least 1.")
        if (!numbers.add(stepId to number)) damaged("A photo has two markers numbered $number.")
        Marker(id = freshId(), stepId = stepId, number = number, x = a.fraction("x"), y = a.fraction("y"), note = a.text("note"))
    }

    return RestoredProject(project, steps.values.sortedBy { it.ordinal }, markers, files)
}
