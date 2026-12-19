package com.example.model

enum class TaskStatus(val wireValue: String) {
    PENDING("pending"),
    COMPLETED("completed");

    companion object {
        fun fromRaw(raw: String?): TaskStatus =
            entries.firstOrNull { it.wireValue == raw } ?: PENDING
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
    val completedAtMs: Long? = null
) {
    val taskStatus: TaskStatus
        get() = TaskStatus.fromRaw(status)

    val syncStatus: AuditSyncStatus
        get() = AuditSyncStatus.fromRaw(auditSyncStatus)
}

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
