package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.AuditSyncStatus
import com.example.model.TaskCategory
import com.example.model.TaskItem
import com.example.model.TaskRecurrence
import com.example.model.TaskStatus

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val deadlineLabel: String,
    val deadlineEpochMs: Long,
    val status: String = TaskStatus.PENDING.wireValue,
    val followUpNote: String = "",
    val auditSyncStatus: String = AuditSyncStatus.NONE.wireValue,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val completedAtMs: Long? = null,
    val recurrence: String = TaskRecurrence.SINGLE.wireValue,
    val lastCompletedDate: String? = null,
    val category: String = TaskCategory.OFFICE.wireValue
) {
    fun toDomain(): TaskItem = TaskItem(
        id = id,
        title = title,
        deadlineLabel = deadlineLabel,
        deadlineEpochMs = deadlineEpochMs,
        status = status,
        followUpNote = followUpNote,
        auditSyncStatus = auditSyncStatus,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
        completedAtMs = completedAtMs,
        recurrence = recurrence,
        lastCompletedDate = lastCompletedDate,
        category = category
    )
}
