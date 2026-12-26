package com.example.data

import android.content.Context
import android.util.Log
import com.example.data.local.TaskDao
import com.example.data.local.TaskEntity
import com.example.model.AuditSyncStatus
import com.example.model.ImportedTaskDraft
import com.example.model.TaskCategory
import com.example.model.TaskItem
import com.example.model.TaskRecurrence
import com.example.model.TaskStatus
import com.example.util.TaskSorting
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID
import java.util.concurrent.TimeUnit

private const val TAG = "TaskRepository"
private const val META_PREFS_NAME = "karya_local_meta"
private const val KEY_DEMO_SEEDED = "demo_tasks_seeded"

data class CreateTaskOutcome(
    val task: TaskItem,
    val mergedExisting: Boolean
)

data class ImportTasksOutcome(
    val addedTasks: List<TaskItem>,
    val skippedDuplicates: Int
)

class TaskRepository(
    private val taskDao: TaskDao,
    context: Context
) {
    private val prefs = context.applicationContext.getSharedPreferences(
        META_PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun observeTasks(): Flow<List<TaskItem>> =
        taskDao.observeAllTasks().map { entities ->
            entities.map { it.toDomain() }
        }

    suspend fun getAllTasksOnce(): List<TaskItem> =
        taskDao.observeAllTasks().first().map { it.toDomain() }

    suspend fun getTaskById(taskId: String): TaskItem? =
        taskDao.getTaskById(taskId)?.toDomain()

    suspend fun ensureDemoTasksSeeded(): Result<Unit> = try {
        val alreadySeeded = prefs.getBoolean(KEY_DEMO_SEEDED, false)
        if (!alreadySeeded) {
            if (taskDao.countTasks() == 0) {
                val now = System.currentTimeMillis()
                val demoEntities = listOf(
                    TaskEntity(
                        id = UUID.randomUUID().toString(),
                        title = "Daily Branch Audit Checklist",
                        deadlineLabel = "Today, 5:00 PM",
                        deadlineEpochMs = now + TimeUnit.HOURS.toMillis(2),
                        status = TaskStatus.PENDING.wireValue,
                        auditSyncStatus = AuditSyncStatus.NONE.wireValue,
                        createdAtMs = now,
                        updatedAtMs = now,
                        recurrence = TaskRecurrence.REPEAT.wireValue
                    ),
                    TaskEntity(
                        id = UUID.randomUUID().toString(),
                        title = "Follow up on FD renewal call",
                        deadlineLabel = "Today, 6:30 PM",
                        deadlineEpochMs = now + TimeUnit.HOURS.toMillis(4),
                        status = TaskStatus.PENDING.wireValue,
                        auditSyncStatus = AuditSyncStatus.NONE.wireValue,
                        createdAtMs = now + 1L,
                        updatedAtMs = now + 1L,
                        recurrence = TaskRecurrence.SINGLE.wireValue
                    ),
                    TaskEntity(
                        id = UUID.randomUUID().toString(),
                        title = "Review staff tracker",
                        deadlineLabel = "Tomorrow, 11:00 AM",
                        deadlineEpochMs = now + TimeUnit.HOURS.toMillis(18),
                        status = TaskStatus.PENDING.wireValue,
                        auditSyncStatus = AuditSyncStatus.NONE.wireValue,
                        createdAtMs = now + 2L,
                        updatedAtMs = now + 2L,
                        recurrence = TaskRecurrence.REPEAT.wireValue
                    )
                )
                taskDao.insertTasks(demoEntities)
            }
            prefs.edit().putBoolean(KEY_DEMO_SEEDED, true).apply()
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Failed to seed initial local tasks", e)
        Result.failure(e)
    }

    /**
     * Creates a task, OR if a pending task with the same normalized name already exists,
     * updates it cleanly instead of creating a duplicate entry.
     */
    suspend fun createTask(
        title: String,
        deadlineLabel: String,
        deadlineEpochMs: Long,
        recurrence: TaskRecurrence = TaskRecurrence.SINGLE,
        followUpNote: String? = null,
        category: TaskCategory = TaskCategory.OFFICE
    ): Result<CreateTaskOutcome> = try {
        val cleanTitle = title.trim().take(200)
        val cleanDeadline = deadlineLabel.trim().take(120)
        require(cleanTitle.isNotEmpty()) { "Task title must not be blank." }
        require(cleanDeadline.isNotEmpty()) { "Deadline must not be blank." }

        val targetKey = TaskSorting.normalizeName(cleanTitle)
        val existingMatch = getAllTasksOnce().firstOrNull {
            it.taskStatus == TaskStatus.PENDING &&
                it.taskCategory == category &&
                TaskSorting.normalizeName(it.title) == targetKey
        }

        val now = System.currentTimeMillis()
        if (existingMatch != null) {
            val safeNote = followUpNote?.trim()?.take(500).orEmpty().ifBlank { existingMatch.followUpNote }
            taskDao.updateTaskDetails(
                taskId = existingMatch.id,
                title = cleanTitle,
                deadlineLabel = cleanDeadline,
                deadlineEpochMs = deadlineEpochMs.coerceIn(0L, 4102444800000L),
                followUpNote = safeNote,
                recurrence = recurrence.wireValue,
                category = category.wireValue,
                updatedAtMs = now
            )
            val updated = taskDao.getTaskById(existingMatch.id)?.toDomain() ?: existingMatch
            return Result.success(CreateTaskOutcome(task = updated, mergedExisting = true))
        }

        val id = UUID.randomUUID().toString()
        val entity = TaskEntity(
            id = id,
            title = cleanTitle,
            deadlineLabel = cleanDeadline,
            deadlineEpochMs = deadlineEpochMs.coerceIn(0L, 4102444800000L),
            status = TaskStatus.PENDING.wireValue,
            followUpNote = followUpNote?.trim()?.take(500).orEmpty(),
            auditSyncStatus = AuditSyncStatus.NONE.wireValue,
            createdAtMs = now,
            updatedAtMs = now,
            completedAtMs = null,
            recurrence = recurrence.wireValue,
            lastCompletedDate = null,
            category = category.wireValue
        )
        taskDao.insertTask(entity)
        Result.success(CreateTaskOutcome(task = entity.toDomain(), mergedExisting = false))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Failed to create local task", e)
        Result.failure(e)
    }

    /**
     * Imports Excel drafts sorted OVERDUE -> TODAY -> UPCOMING, skipping duplicates
     * both within the uploaded file and against existing pending tasks by name.
     */
    suspend fun importTasks(
        drafts: List<ImportedTaskDraft>,
        category: TaskCategory = TaskCategory.OFFICE
    ): Result<ImportTasksOutcome> = try {
        val (uniqueDrafts, internalDupes) = TaskSorting.dedupeAndSortDrafts(drafts)
        val existingPendingKeys = getAllTasksOnce()
            .filter { it.taskStatus == TaskStatus.PENDING && it.taskCategory == category }
            .map { TaskSorting.normalizeName(it.title) }
            .toSet()

        val newDrafts = mutableListOf<ImportedTaskDraft>()
        var existingDupes = 0
        for (draft in uniqueDrafts) {
            val key = TaskSorting.normalizeName(draft.title)
            if (key in existingPendingKeys) {
                existingDupes++
            } else {
                newDrafts.add(draft)
            }
        }

        val now = System.currentTimeMillis()
        val entities = newDrafts.mapIndexed { idx, draft ->
            TaskEntity(
                id = UUID.randomUUID().toString(),
                title = draft.title.trim().take(200),
                deadlineLabel = draft.deadlineLabel.trim().take(120),
                deadlineEpochMs = draft.deadlineEpochMs.coerceIn(0L, 4102444800000L),
                status = TaskStatus.PENDING.wireValue,
                followUpNote = draft.followUpNote.trim().take(500),
                auditSyncStatus = AuditSyncStatus.NONE.wireValue,
                createdAtMs = now + idx,
                updatedAtMs = now + idx,
                completedAtMs = null,
                recurrence = draft.recurrence.wireValue,
                lastCompletedDate = null,
                category = category.wireValue
            )
        }
        if (entities.isNotEmpty()) {
            taskDao.insertTasks(entities)
        }
        Result.success(
            ImportTasksOutcome(
                addedTasks = entities.map { it.toDomain() },
                skippedDuplicates = internalDupes + existingDupes
            )
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Failed to import local tasks", e)
        Result.failure(e)
    }

    suspend fun rescheduleTask(
        taskId: String,
        deadlineLabel: String,
        deadlineEpochMs: Long,
        followUpNote: String?
    ): Result<Unit> = try {
        require(taskId.isNotBlank()) { "Task ID must not be blank." }
        val cleanDeadline = deadlineLabel.trim().take(120)
        require(cleanDeadline.isNotEmpty()) { "New deadline must not be blank." }

        val cleanNote = followUpNote?.trim()?.take(500)?.takeIf { it.isNotEmpty() }
        taskDao.rescheduleTask(
            taskId = taskId,
            deadlineLabel = cleanDeadline,
            deadlineEpochMs = deadlineEpochMs.coerceIn(0L, 4102444800000L),
            followUpNote = cleanNote,
            updatedAtMs = System.currentTimeMillis()
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Failed to reschedule local task", e)
        Result.failure(e)
    }

    suspend fun updateTaskTitle(
        taskId: String,
        newTitle: String
    ): Result<Unit> = try {
        require(taskId.isNotBlank()) { "Task ID must not be blank." }
        val cleanTitle = newTitle.trim().take(200)
        require(cleanTitle.isNotEmpty()) { "Task name must not be blank." }
        taskDao.updateTaskTitle(
            taskId = taskId,
            title = cleanTitle,
            updatedAtMs = System.currentTimeMillis()
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Failed to update local task title", e)
        Result.failure(e)
    }

    suspend fun updateTaskDetails(
        taskId: String,
        title: String,
        deadlineLabel: String,
        deadlineEpochMs: Long,
        followUpNote: String,
        recurrence: TaskRecurrence,
        category: TaskCategory = TaskCategory.OFFICE
    ): Result<TaskItem?> = try {
        require(taskId.isNotBlank()) { "Task ID must not be blank." }
        val cleanTitle = title.trim().take(200)
        val cleanDeadline = deadlineLabel.trim().take(120)
        require(cleanTitle.isNotEmpty()) { "Task name must not be blank." }
        require(cleanDeadline.isNotEmpty()) { "Deadline must not be blank." }
        taskDao.updateTaskDetails(
            taskId = taskId,
            title = cleanTitle,
            deadlineLabel = cleanDeadline,
            deadlineEpochMs = deadlineEpochMs.coerceIn(0L, 4102444800000L),
            followUpNote = followUpNote.trim().take(500),
            recurrence = recurrence.wireValue,
            category = category.wireValue,
            updatedAtMs = System.currentTimeMillis()
        )
        Result.success(taskDao.getTaskById(taskId)?.toDomain())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Failed to update local task details", e)
        Result.failure(e)
    }

    suspend fun markTaskCompleted(
        taskId: String,
        auditSyncStatus: AuditSyncStatus,
        followUpNote: String? = null
    ): Result<Unit> = try {
        require(taskId.isNotBlank()) { "Task ID must not be blank." }
        val safeSyncStatus = when (auditSyncStatus) {
            AuditSyncStatus.NONE -> AuditSyncStatus.LOCAL_ONLY
            else -> auditSyncStatus
        }
        val now = System.currentTimeMillis()
        val cleanNote = followUpNote?.trim()?.take(500)?.takeIf { it.isNotEmpty() }
        taskDao.markTaskCompleted(
            taskId = taskId,
            status = TaskStatus.COMPLETED.wireValue,
            completedAtMs = now,
            auditSyncStatus = safeSyncStatus.wireValue,
            followUpNote = cleanNote,
            updatedAtMs = now
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Failed to mark local task completed", e)
        Result.failure(e)
    }

    suspend fun markRepeatTaskCompletedForDate(
        task: TaskItem,
        completedDateIso: String,
        auditSyncStatus: AuditSyncStatus,
        followUpNote: String? = null
    ): Result<Unit> = try {
        val now = System.currentTimeMillis()
        val safeSyncStatus = when (auditSyncStatus) {
            AuditSyncStatus.NONE -> AuditSyncStatus.LOCAL_ONLY
            else -> auditSyncStatus
        }
        val auditSnapshot = TaskEntity(
            id = UUID.randomUUID().toString(),
            title = task.title,
            deadlineLabel = "${task.deadlineLabel} · $completedDateIso",
            deadlineEpochMs = task.deadlineEpochMs,
            status = TaskStatus.COMPLETED.wireValue,
            followUpNote = followUpNote?.trim()?.take(500)?.takeIf { it.isNotEmpty() }
                ?: task.followUpNote.ifBlank { "Repeating task completed for $completedDateIso" },
            auditSyncStatus = safeSyncStatus.wireValue,
            createdAtMs = now,
            updatedAtMs = now,
            completedAtMs = now,
            recurrence = TaskRecurrence.REPEAT.wireValue,
            lastCompletedDate = completedDateIso,
            category = task.category
        )
        taskDao.insertTask(auditSnapshot)
        taskDao.markRepeatCompletedForDate(
            taskId = task.id,
            completedDateIso = completedDateIso,
            auditSyncStatus = safeSyncStatus.wireValue,
            updatedAtMs = now
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Failed to mark repeat task completed", e)
        Result.failure(e)
    }

    suspend fun updateAuditSyncStatus(
        taskId: String,
        auditSyncStatus: AuditSyncStatus
    ): Result<Unit> = try {
        require(taskId.isNotBlank()) { "Task ID must not be blank." }
        val safeStatus = when (auditSyncStatus) {
            AuditSyncStatus.SYNCED -> AuditSyncStatus.SYNCED
            AuditSyncStatus.LOCAL_ONLY -> AuditSyncStatus.LOCAL_ONLY
            else -> AuditSyncStatus.FAILED
        }
        taskDao.updateAuditSyncStatus(
            taskId = taskId,
            auditSyncStatus = safeStatus.wireValue,
            updatedAtMs = System.currentTimeMillis()
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Failed to update local audit sync status", e)
        Result.failure(e)
    }

    suspend fun reopenTask(taskId: String): Result<Unit> = try {
        require(taskId.isNotBlank()) { "Task ID must not be blank." }
        taskDao.reopenTask(
            taskId = taskId,
            status = TaskStatus.PENDING.wireValue,
            auditSyncStatus = AuditSyncStatus.NONE.wireValue,
            updatedAtMs = System.currentTimeMillis()
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Failed to reopen local task", e)
        Result.failure(e)
    }

    suspend fun deleteTask(taskId: String): Result<Unit> = try {
        require(taskId.isNotBlank()) { "Task ID must not be blank." }
        taskDao.deleteTaskById(taskId)
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Failed to delete local task", e)
        Result.failure(e)
    }
}
