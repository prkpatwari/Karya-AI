package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY deadlineEpochMs ASC, createdAtMs ASC")
    fun observeAllTasks(): Flow<List<TaskEntity>>

    @Query("SELECT COUNT(*) FROM tasks")
    suspend fun countTasks(): Int

    @Query("SELECT * FROM tasks WHERE id = :taskId LIMIT 1")
    suspend fun getTaskById(taskId: String): TaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: TaskEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTasks(tasks: List<TaskEntity>)

    @Query(
        """
        UPDATE tasks
        SET deadlineLabel = :deadlineLabel,
            deadlineEpochMs = :deadlineEpochMs,
            followUpNote = COALESCE(:followUpNote, followUpNote),
            updatedAtMs = :updatedAtMs
        WHERE id = :taskId
        """
    )
    suspend fun rescheduleTask(
        taskId: String,
        deadlineLabel: String,
        deadlineEpochMs: Long,
        followUpNote: String?,
        updatedAtMs: Long
    )

    @Query(
        """
        UPDATE tasks
        SET title = :title,
            updatedAtMs = :updatedAtMs
        WHERE id = :taskId
        """
    )
    suspend fun updateTaskTitle(
        taskId: String,
        title: String,
        updatedAtMs: Long
    )

    @Query(
        """
        UPDATE tasks
        SET title = :title,
            deadlineLabel = :deadlineLabel,
            deadlineEpochMs = :deadlineEpochMs,
            followUpNote = :followUpNote,
            recurrence = :recurrence,
            category = :category,
            updatedAtMs = :updatedAtMs
        WHERE id = :taskId
        """
    )
    suspend fun updateTaskDetails(
        taskId: String,
        title: String,
        deadlineLabel: String,
        deadlineEpochMs: Long,
        followUpNote: String,
        recurrence: String,
        category: String,
        updatedAtMs: Long
    )

    @Query(
        """
        UPDATE tasks
        SET status = :status,
            completedAtMs = :completedAtMs,
            auditSyncStatus = :auditSyncStatus,
            followUpNote = COALESCE(:followUpNote, followUpNote),
            updatedAtMs = :updatedAtMs
        WHERE id = :taskId
        """
    )
    suspend fun markTaskCompleted(
        taskId: String,
        status: String,
        completedAtMs: Long,
        auditSyncStatus: String,
        followUpNote: String?,
        updatedAtMs: Long
    )

    @Query(
        """
        UPDATE tasks
        SET lastCompletedDate = :completedDateIso,
            auditSyncStatus = :auditSyncStatus,
            updatedAtMs = :updatedAtMs
        WHERE id = :taskId
        """
    )
    suspend fun markRepeatCompletedForDate(
        taskId: String,
        completedDateIso: String,
        auditSyncStatus: String,
        updatedAtMs: Long
    )

    @Query(
        """
        UPDATE tasks
        SET auditSyncStatus = :auditSyncStatus,
            updatedAtMs = :updatedAtMs
        WHERE id = :taskId
        """
    )
    suspend fun updateAuditSyncStatus(
        taskId: String,
        auditSyncStatus: String,
        updatedAtMs: Long
    )

    @Query(
        """
        UPDATE tasks
        SET status = :status,
            completedAtMs = NULL,
            auditSyncStatus = :auditSyncStatus,
            updatedAtMs = :updatedAtMs
        WHERE id = :taskId
        """
    )
    suspend fun reopenTask(
        taskId: String,
        status: String,
        auditSyncStatus: String,
        updatedAtMs: Long
    )

    @Query("DELETE FROM tasks WHERE id = :taskId")
    suspend fun deleteTaskById(taskId: String)
}
