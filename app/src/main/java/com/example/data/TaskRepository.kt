package com.example.data

import android.content.Context
import com.example.R
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.model.AuditSyncStatus
import com.example.model.TaskItem
import com.example.model.TaskStatus
import com.example.model.UserMeta
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

class TaskRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireAuthenticatedUid(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user operation." }
        return uid
    }

    fun observeTasks(userId: String): Flow<List<TaskItem>> = flow {
        val uid = requireAuthenticatedUid(userId)
        val path = "users/$uid/tasks"
        emitAll(
            db.collection("users").document(uid).collection("tasks")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        TaskItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeUserMeta(userId: String): Flow<UserMeta?> = flow {
        val uid = requireAuthenticatedUid(userId)
        val path = "users/$uid/meta/profile"
        emitAll(
            db.collection("users").document(uid).collection("meta").document("profile")
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserMeta::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureDemoTasksSeeded(userId: String): Result<Unit> {
        val metaPath = "users/$userId/meta/profile"
        return try {
            val uid = requireAuthenticatedUid(userId)
            val metaRef = db.collection("users").document(uid).collection("meta").document("profile")
            val metaSnapshot = metaRef.get().await()
            if (metaSnapshot.exists()) {
                return Result.success(Unit)
            }

            val tasksCol = db.collection("users").document(uid).collection("tasks")
            val existingTasks = tasksCol.limit(1).get().await()

            val batch = db.batch()
            batch.set(
                metaRef,
                mapOf(
                    "userId" to uid,
                    "demoSeeded" to true,
                    "preferredLanguage" to "EN",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            if (existingTasks.isEmpty) {
                val now = System.currentTimeMillis()
                val demoTasks = listOf(
                    Triple(
                        "Daily Branch Audit Checklist",
                        "Today, 5:00 PM",
                        now + TimeUnit.HOURS.toMillis(2)
                    ),
                    Triple(
                        "Follow up on FD renewal call",
                        "Today, 6:30 PM",
                        now + TimeUnit.HOURS.toMillis(4)
                    ),
                    Triple(
                        "Review staff tracker",
                        "Tomorrow, 11:00 AM",
                        now + TimeUnit.HOURS.toMillis(18)
                    )
                )
                demoTasks.forEach { (title, deadlineLabel, deadlineEpochMs) ->
                    val docRef = tasksCol.document()
                    batch.set(
                        docRef,
                        mapOf(
                            "userId" to uid,
                            "title" to title,
                            "deadlineLabel" to deadlineLabel,
                            "deadlineEpochMs" to deadlineEpochMs.coerceIn(0L, 4102444800000L),
                            "status" to TaskStatus.PENDING.wireValue,
                            "auditSyncStatus" to AuditSyncStatus.NONE.wireValue,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, metaPath)
            Result.failure(e)
        }
    }

    suspend fun createTask(
        userId: String,
        title: String,
        deadlineLabel: String,
        deadlineEpochMs: Long,
        followUpNote: String? = null
    ): Result<String> {
        var docPath = "users/$userId/tasks"
        return try {
            val uid = requireAuthenticatedUid(userId)
            val cleanTitle = title.trim().take(200)
            val cleanDeadline = deadlineLabel.trim().take(120)
            require(cleanTitle.isNotEmpty()) { "Task title must not be blank." }
            require(cleanDeadline.isNotEmpty()) { "Deadline must not be blank." }

            val docRef = db.collection("users").document(uid).collection("tasks").document()
            docPath = docRef.path
            val cleanNote = followUpNote?.trim()?.take(500)?.takeIf { it.isNotEmpty() }

            @Suppress("UNCHECKED_CAST")
            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "deadlineLabel" to cleanDeadline,
                "deadlineEpochMs" to deadlineEpochMs.coerceIn(0L, 4102444800000L),
                "status" to TaskStatus.PENDING.wireValue,
                "followUpNote" to cleanNote,
                "auditSyncStatus" to AuditSyncStatus.NONE.wireValue,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun rescheduleTask(
        userId: String,
        taskId: String,
        deadlineLabel: String,
        deadlineEpochMs: Long,
        followUpNote: String?
    ): Result<Unit> {
        val docPath = "users/$userId/tasks/$taskId"
        return try {
            val uid = requireAuthenticatedUid(userId)
            require(taskId.isNotBlank()) { "Task ID must not be blank." }
            val cleanDeadline = deadlineLabel.trim().take(120)
            require(cleanDeadline.isNotEmpty()) { "New deadline must not be blank." }

            val updates = mutableMapOf<String, Any>(
                "deadlineLabel" to cleanDeadline,
                "deadlineEpochMs" to deadlineEpochMs.coerceIn(0L, 4102444800000L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val cleanNote = followUpNote?.trim()?.take(500)
            if (!cleanNote.isNullOrEmpty()) {
                updates["followUpNote"] = cleanNote
            }

            db.collection("users").document(uid)
                .collection("tasks").document(taskId)
                .update(updates)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun markTaskCompleted(
        userId: String,
        taskId: String,
        auditSyncStatus: AuditSyncStatus,
        followUpNote: String? = null
    ): Result<Unit> {
        val docPath = "users/$userId/tasks/$taskId"
        return try {
            val uid = requireAuthenticatedUid(userId)
            require(taskId.isNotBlank()) { "Task ID must not be blank." }
            val safeSyncStatus = when (auditSyncStatus) {
                AuditSyncStatus.NONE -> AuditSyncStatus.LOCAL_ONLY
                else -> auditSyncStatus
            }

            val updates = mutableMapOf<String, Any>(
                "status" to TaskStatus.COMPLETED.wireValue,
                "completedAt" to FieldValue.serverTimestamp(),
                "auditSyncStatus" to safeSyncStatus.wireValue,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val cleanNote = followUpNote?.trim()?.take(500)
            if (!cleanNote.isNullOrEmpty()) {
                updates["followUpNote"] = cleanNote
            }

            db.collection("users").document(uid)
                .collection("tasks").document(taskId)
                .update(updates)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateAuditSyncStatus(
        userId: String,
        taskId: String,
        auditSyncStatus: AuditSyncStatus
    ): Result<Unit> {
        val docPath = "users/$userId/tasks/$taskId"
        return try {
            val uid = requireAuthenticatedUid(userId)
            require(taskId.isNotBlank()) { "Task ID must not be blank." }
            val safeStatus = when (auditSyncStatus) {
                AuditSyncStatus.SYNCED -> AuditSyncStatus.SYNCED
                else -> AuditSyncStatus.FAILED
            }

            db.collection("users").document(uid)
                .collection("tasks").document(taskId)
                .update(
                    mapOf(
                        "auditSyncStatus" to safeStatus.wireValue,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteTask(userId: String, taskId: String): Result<Unit> {
        val docPath = "users/$userId/tasks/$taskId"
        return try {
            val uid = requireAuthenticatedUid(userId)
            require(taskId.isNotBlank()) { "Task ID must not be blank." }
            db.collection("users").document(uid)
                .collection("tasks").document(taskId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
