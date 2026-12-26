package com.example.model

enum class TaskCategory(val wireValue: String, val displayLabel: String, val tabLabel: String) {
    OFFICE("office", "Office Task", "Office"),
    PERSONAL("personal", "Personal Task", "Personal");

    companion object {
        fun fromRaw(raw: String?): TaskCategory = when (raw?.trim()?.lowercase()) {
            "personal", "home", "private" -> PERSONAL
            else -> OFFICE
        }
    }
}

enum class TaskStatus(val wireValue: String) {
    PENDING("pending"),
    COMPLETED("completed");

    companion object {
        fun fromRaw(raw: String?): TaskStatus =
            entries.firstOrNull { it.wireValue == raw } ?: PENDING
    }
}

enum class TaskRecurrence(val wireValue: String, val displayLabel: String) {
    SINGLE("single", "Single"),
    REPEAT("repeat", "Repeat (Working Days)");

    companion object {
        fun fromRaw(raw: String?): TaskRecurrence = when (raw?.trim()?.lowercase()) {
            "repeat", "daily", "recurring", "working_days", "workdays" -> REPEAT
            else -> SINGLE
        }
    }
}

enum class AuditSyncStatus(val wireValue: String) {
    NONE("none"),
    LOCAL_ONLY("local_only"),
    SYNCED("synced"),
    FAILED("failed");

    companion object {
        fun fromRaw(raw: String?): AuditSyncStatus =
            entries.firstOrNull { it.wireValue == raw } ?: NONE
    }
}

data class TaskItem(
    val id: String = "",
    val title: String = "",
    val deadlineLabel: String = "",
    val deadlineEpochMs: Long = 0L,
    val status: String = TaskStatus.PENDING.wireValue,
    val followUpNote: String = "",
    val auditSyncStatus: String = AuditSyncStatus.NONE.wireValue,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    val completedAtMs: Long? = null,
    val recurrence: String = TaskRecurrence.SINGLE.wireValue,
    val lastCompletedDate: String? = null,
    val category: String = TaskCategory.OFFICE.wireValue
) {
    val taskStatus: TaskStatus
        get() = TaskStatus.fromRaw(status)

    val syncStatus: AuditSyncStatus
        get() = AuditSyncStatus.fromRaw(auditSyncStatus)

    val taskRecurrence: TaskRecurrence
        get() = TaskRecurrence.fromRaw(recurrence)

    val isRepeating: Boolean
        get() = taskRecurrence == TaskRecurrence.REPEAT

    val taskCategory: TaskCategory
        get() = TaskCategory.fromRaw(category)
}

data class PublicHoliday(
    val dateIso: String, // yyyy-MM-dd
    val name: String
)

data class ImportedTaskDraft(
    val title: String,
    val deadlineLabel: String,
    val deadlineEpochMs: Long,
    val recurrence: TaskRecurrence,
    val followUpNote: String = ""
)

data class PendingCompleteConfirmation(
    val taskId: String,
    val taskTitle: String,
    val deadlineLabel: String
)

data class ChatMessage(
    val id: String,
    val isFromUser: Boolean,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val confirmation: PendingCompleteConfirmation? = null,
    val isError: Boolean = false
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
