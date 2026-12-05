package no.vardir.spor

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import java.util.UUID

internal fun newId() = UUID.randomUUID().toString()
internal fun now() = System.currentTimeMillis()

enum class Status {
    ACTIVE, PAUSED, COMPLETED, ARCHIVED;
    fun permits(target: Status): Boolean = when (this) {
        ACTIVE -> target == PAUSED || target == COMPLETED
        PAUSED -> target == ACTIVE || target == COMPLETED
        COMPLETED -> target == ARCHIVED || target == ACTIVE
        ARCHIVED -> target == COMPLETED
    }
}

@Entity
data class Project(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val description: String = "",
    val createdAt: Long = now(),
    val updatedAt: Long = createdAt,
    val status: String = Status.ACTIVE.name,
    val physicalState: String = "",
    val lastAction: String = "",
    val nextAction: String = "",
    val problems: String = "",
    val storage: String = "",
    val precautions: String = ""
)

@Entity(
    foreignKeys = [ForeignKey(entity = Project::class, parentColumns = ["id"],
        childColumns = ["projectId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["projectId", "ordinal"], unique = true)]
)
data class Step(
    @PrimaryKey val id: String = newId(),
    val projectId: String,
    val ordinal: Long = 0,
    val capturedAt: Long = now(),
    val title: String = "",
    val notes: String = "",
    val photoName: String? = null,
    val reviewed: Boolean = false,
    @ColumnInfo(defaultValue = "''") val partsNote: String = ""
)

@Entity(
    foreignKeys = [ForeignKey(entity = Step::class, parentColumns = ["id"],
        childColumns = ["stepId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["stepId", "number"], unique = true)]
)
data class Marker(
    @PrimaryKey val id: String = newId(),
    val stepId: String,
    val number: Int,
    val x: Float,
    val y: Float,
    @ColumnInfo(defaultValue = "''") val note: String = ""
) {
    init { require(x in 0f..1f && y in 0f..1f && number > 0) }
}

data class RecordedStep(
    @Embedded val step: Step,
    @Relation(parentColumn = "id", entityColumn = "stepId")
    val markers: List<Marker>
)

@Dao
abstract class WorkDao {
    @Query("SELECT * FROM Project ORDER BY updatedAt DESC, id")
    abstract fun projects(): Flow<List<Project>>

    @Query("SELECT * FROM Project WHERE id = :id")
    abstract suspend fun project(id: String): Project?

    @Transaction
    @Query("SELECT * FROM Step WHERE projectId = :projectId ORDER BY ordinal, id")
    abstract fun steps(projectId: String): Flow<List<RecordedStep>>

    @Transaction
    @Query("SELECT * FROM Step WHERE projectId = :projectId ORDER BY ordinal, id")
    abstract suspend fun recordedSteps(projectId: String): List<RecordedStep>

    /** A consistent copy of one project for export. */
    @Transaction
    open suspend fun snapshot(projectId: String): ProjectSnapshot =
        ProjectSnapshot(requireNotNull(project(projectId)) { "Project not found." }, recordedSteps(projectId))

    @Query("SELECT * FROM Step WHERE id = :id")
    abstract suspend fun step(id: String): Step?

    @Query("SELECT * FROM Marker WHERE id = :id")
    abstract suspend fun marker(id: String): Marker?

    @Query("UPDATE Marker SET note = :note WHERE id = :id")
    abstract suspend fun updateMarkerNote(id: String, note: String)

    @Query("SELECT photoName FROM Step WHERE photoName IS NOT NULL")
    abstract suspend fun photoNames(): List<String>

    @Query("SELECT COALESCE(MAX(ordinal), -1) + 1 FROM Step WHERE projectId = :projectId")
    abstract suspend fun nextOrdinal(projectId: String): Long

    @Insert abstract suspend fun insertProject(project: Project)
    @Insert abstract suspend fun insertStep(step: Step)
    @Insert abstract suspend fun insertMarker(marker: Marker)
    @Update abstract suspend fun updateProject(project: Project)
    @Update abstract suspend fun updateStep(step: Step)

    @Query("UPDATE Project SET updatedAt = :time WHERE id = :id")
    abstract suspend fun touch(id: String, time: Long)

    @Query("SELECT COALESCE(MAX(number), 0) + 1 FROM Marker WHERE stepId = :stepId")
    abstract suspend fun nextMarker(stepId: String): Int

    @Transaction
    open suspend fun append(step: Step) {
        val project = requireNotNull(project(step.projectId))
        check(project.status == Status.ACTIVE.name) { "Resume this project first." }
        val ordinal = nextOrdinal(step.projectId)
        val title = if (ordinal == 0L && step.photoName != null && step.title.isBlank())
            "Original condition" else step.title
        insertStep(step.copy(ordinal = ordinal, title = title))
        touch(step.projectId, now())
    }

    /** Commits a validated archive as a new project, all or nothing. */
    @Transaction
    open suspend fun restore(project: Project, steps: List<Step>, markers: List<Marker>) {
        insertProject(project)
        steps.forEach { insertStep(it) }
        markers.forEach { insertMarker(it) }
    }

    @Transaction
    open suspend fun createProject(draft: Project) {
        if (project(draft.id) == null) insertProject(draft)
    }

    @Transaction
    open suspend fun commitStep(draft: Step) {
        val existing = step(draft.id)
        if (existing == null) {
            append(draft)
        } else {
            check(existing.projectId == draft.projectId && existing.photoName == draft.photoName) {
                "Pending save conflicts with an existing step."
            }
        }
    }

    @Transaction
    open suspend fun editProject(id: String, name: String, description: String) {
        require(name.isNotBlank()) { "Enter a project name." }
        val project = requireNotNull(project(id))
        updateProject(project.copy(name = name.trim(), description = description.trim(), updatedAt = now()))
    }

    @Transaction
    open suspend fun editStep(id: String, title: String, notes: String, partsNote: String) {
        val step = requireNotNull(step(id))
        updateStep(step.copy(title = title, notes = notes, partsNote = partsNote.trim()))
        touch(step.projectId, now())
    }

    @Transaction
    open suspend fun markReviewed(id: String, reviewed: Boolean) {
        val step = requireNotNull(step(id))
        updateStep(step.copy(reviewed = reviewed))
        touch(step.projectId, now())
    }

    @Transaction
    open suspend fun addMarker(id: String, x: Float, y: Float) {
        val step = requireNotNull(step(id))
        check(step.photoName != null)
        insertMarker(Marker(stepId = id, number = nextMarker(id), x = x, y = y))
        touch(step.projectId, now())
    }

    @Transaction
    open suspend fun editMarkerNote(id: String, note: String) {
        val marker = requireNotNull(marker(id))
        val step = requireNotNull(step(marker.stepId))
        updateMarkerNote(id, note.trim())
        touch(step.projectId, now())
    }

    @Transaction
    open suspend fun changeStatus(id: String, target: Status, checkpoint: Checkpoint? = null) {
        val project = requireNotNull(project(id))
        check(Status.valueOf(project.status).permits(target)) { "Invalid project transition." }
        check(target != Status.PAUSED || checkpoint != null)
        updateProject(project.copy(
            status = target.name, updatedAt = now(),
            physicalState = checkpoint?.state ?: project.physicalState,
            lastAction = checkpoint?.last ?: project.lastAction,
            nextAction = checkpoint?.next ?: project.nextAction,
            problems = checkpoint?.problems ?: project.problems,
            storage = checkpoint?.storage ?: project.storage,
            precautions = checkpoint?.precautions ?: project.precautions
        ))
    }
}

data class Checkpoint(
    val state: String = "", val last: String = "", val next: String = "",
    val problems: String = "", val storage: String = "", val precautions: String = ""
)

internal val MARKER_NOTES_MIGRATION = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Marker ADD COLUMN note TEXT NOT NULL DEFAULT ''")
    }
}

internal val PARTS_NOTE_MIGRATION = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Step ADD COLUMN partsNote TEXT NOT NULL DEFAULT ''")
    }
}

@Database(entities = [Project::class, Step::class, Marker::class], version = 3)
abstract class WorkDatabase : RoomDatabase() {
    abstract fun work(): WorkDao
}
