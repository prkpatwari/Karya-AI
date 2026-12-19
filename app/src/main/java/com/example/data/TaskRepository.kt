package com.example.data

import android.content.Context
import android.util.Log
import com.example.data.local.TaskDao
import com.example.data.local.TaskEntity
import com.example.model.AuditSyncStatus
import com.example.model.TaskItem
import com.example.model.TaskStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import java.util.concurrent.TimeUnit

private const val TAG = "TaskRepository"
private const val META_PREFS_NAME = "karya_local_meta"
private const val KEY_DEMO_SEEDED = "demo_tasks_seeded"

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
                        updatedAtMs = now
                    ),
                    TaskEntity(
                        id = UUID.randomUUID().toString(),
                        title = "Follow up on FD renewal call",
                        deadlineLabel = "Today, 6:30 PM",
                        deadlineEpochMs = now + TimeUnit.HOURS.toMillis(4),
                        status = TaskStatus.PENDING.wireValue,
                        auditSyncStatus = AuditSyncStatus.NONE.wireValue,
                        createdAtMs = now + 1L,
                        updatedAtMs = now + 1L
                    ),
                    TaskEntity(
                        id = UUID.randomUUID().toString(),
                        title = "Review staff tracker",
                        deadlineLabel = "Tomorrow, 11:00 AM",
                        deadlineEpochMs = now + TimeUnit.HOURS.toMillis(18),
                        status = TaskStatus.PENDING.wireValue,
                        auditSyncStatus = AuditSyncStatus.NONE.wireValue,
                        createdAtMs = now + 2L,
                        updatedAtMs = now + 2L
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

    suspend fun createTask(
        title: String,
        deadlineLabel: String,
        deadlineEpochMs: Long,
        followUpNote: String? = null
    ): Result<String> = try {
        val cleanTitle = title.trim().take(200)
        val cleanDeadline = deadlineLabel.trim().take(120)
        require(cleanTitle.isNotEmpty()) { "Task title must not be blank." }
        require(cleanDeadline.isNotEmpty()) { "Deadline must not be blank." }

        val now = System.currentTimeMillis()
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
            completedAtMs = null
        )
        taskDao.insertTask(entity)
        Result.success(id)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Failed to create local task", e)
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
        followUpNote: String
    ): Result<Unit> = try {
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
            updatedAtMs = System.currentTimeMillis()
        )
        Result.success(Unit)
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

    suspend fun updateAuditSyncStatus(
        taskId: String,
        auditSyncStatus: AuditSyncStatus
    ): Result<Unit> = try {
        require(taskId.isNotBlank()) { "Task ID must not be blank." }
        val safeStatus = when (auditSyncStatus) {
            AuditSyncStatus.SYNCED -> AuditSyncStatus.SYNCED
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
