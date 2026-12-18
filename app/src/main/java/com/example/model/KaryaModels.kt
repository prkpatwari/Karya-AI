package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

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

@Keep
@IgnoreExtraProperties
data class TaskItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val deadlineLabel: String = "",
    val deadlineEpochMs: Long = 0L,
    val status: String = TaskStatus.PENDING.wireValue,
    val followUpNote: String = "",
    val auditSyncStatus: String = AuditSyncStatus.NONE.wireValue,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    val completedAt: Timestamp? = null
) {
    val taskStatus: TaskStatus
        get() = TaskStatus.fromRaw(status)

    val syncStatus: AuditSyncStatus
        get() = AuditSyncStatus.fromRaw(auditSyncStatus)
}

@Keep
@IgnoreExtraProperties
data class UserMeta(
    @DocumentId val id: String = "",
    val userId: String = "",
    val demoSeeded: Boolean = false,
    val preferredLanguage: String = "EN",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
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
