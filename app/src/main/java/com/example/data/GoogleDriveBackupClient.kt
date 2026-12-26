package com.example.data

import android.util.Log
import com.example.model.AuditSyncStatus
import com.example.model.TaskItem
import com.example.model.TaskStatus
import com.example.util.TaskSorting
import com.example.util.WorkingDayCalendar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

private const val TAG = "GoogleDriveBackup"
const val DRIVE_FOLDER_NAME = "Karya AI"

data class DriveBackupResult(
    val syncStatus: AuditSyncStatus,
    val detailMessage: String
)

class GoogleDriveBackupClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()
) {
    /**
     * Builds a daily date-wise Excel-compatible CSV report sorted:
     * Overdue Pending -> Today Pending -> Upcoming Pending -> Completed.
     */
    fun buildDailyCsvReport(
        allTasks: List<TaskItem>,
        dateIso: String = WorkingDayCalendar.toIsoDate()
    ): String {
        val nowMs = System.currentTimeMillis()
        val pending = TaskSorting.dedupeAndSortPending(
            allTasks.filter { it.taskStatus == TaskStatus.PENDING },
            nowMs
        )
        val completed = allTasks
            .filter { it.taskStatus == TaskStatus.COMPLETED }
            .sortedByDescending { it.completedAtMs ?: it.updatedAtMs }

        val sb = StringBuilder()
        sb.appendLine("Date,Category,Status,Priority,Task Name,Deadline,Type,Note,Completed At")
        pending.forEach { task ->
            val bucket = TaskSorting.bucketFor(task.deadlineEpochMs, nowMs).label
            sb.appendLine(
                listOf(
                    dateIso,
                    task.taskCategory.displayLabel,
                    "Pending",
                    bucket,
                    task.title,
                    task.deadlineLabel,
                    task.taskRecurrence.displayLabel,
                    task.followUpNote,
                    ""
                ).joinToString(",") { escapeCsv(it) }
            )
        }
        val fmt = SimpleDateFormat("yyyy-MM-dd h:mm a", Locale.US)
        completed.forEach { task ->
            val completedStr = task.completedAtMs?.let { fmt.format(Date(it)) }.orEmpty()
            sb.appendLine(
                listOf(
                    dateIso,
                    task.taskCategory.displayLabel,
                    "Completed",
                    "DONE",
                    task.title,
                    task.deadlineLabel,
                    task.taskRecurrence.displayLabel,
                    task.followUpNote,
                    completedStr
                ).joinToString(",") { escapeCsv(it) }
            )
        }
        return sb.toString()
    }

    /**
     * Generates a ready-to-fill Excel-compatible CSV upload template matching the importer columns.
     */
    fun buildSampleUploadTemplateCsv(): String = buildString {
        appendLine("Task Name,Deadline,Type,Note")
        appendLine("Daily Branch Cash Verification,Today 5:00 PM,Repeat,Check vault & register")
        appendLine("Submit Monthly Report,Tomorrow 11:00 AM,Single,Email to regional office")
    }

    /**
     * Sends the daily date-wise report to the user's Google Apps Script Web App URL,
     * which creates/updates a folder named "Karya AI" in Google Drive with
     * `KaryaAI_Tasks_YYYY-MM-DD.csv` showing every Pending and Completed task.
     */
    suspend fun syncDailyReportToDrive(
        allTasks: List<TaskItem>,
        settings: WebhookSettings,
        dateIso: String = WorkingDayCalendar.toIsoDate()
    ): DriveBackupResult {
        val url = settings.webhookUrl.trim()
        if (!settings.isConfigured) {
            return DriveBackupResult(
                syncStatus = AuditSyncStatus.LOCAL_ONLY,
                detailMessage = "Saved locally (add Google Drive Web App URL in Settings to back up daily)"
            )
        }

        val nowMs = System.currentTimeMillis()
        val csvContent = buildDailyCsvReport(allTasks, dateIso)
        val fileName = "KaryaAI_Tasks_$dateIso.csv"

        val taskArray = JSONArray()
        val pending = TaskSorting.dedupeAndSortPending(
            allTasks.filter { it.taskStatus == TaskStatus.PENDING },
            nowMs
        )
        val completed = allTasks
            .filter { it.taskStatus == TaskStatus.COMPLETED }
            .sortedByDescending { it.completedAtMs ?: it.updatedAtMs }

        (pending + completed).forEach { task ->
            taskArray.put(
                JSONObject().apply {
                    put("task_id", task.id)
                    put("category", task.taskCategory.displayLabel)
                    put("title", task.title)
                    put("deadline", task.deadlineLabel)
                    put("priority", if (task.taskStatus == TaskStatus.PENDING) TaskSorting.bucketFor(task.deadlineEpochMs, nowMs).label else "DONE")
                    put("recurrence", task.recurrence)
                    put("status", if (task.taskStatus == TaskStatus.COMPLETED) "Completed" else "Pending")
                    put("note", task.followUpNote)
                    put("completed_at", task.completedAtMs?.toString().orEmpty())
                }
            )
        }

        val payload = JSONObject().apply {
            put("token", settings.secretToken.trim())
            put("action", "daily_drive_sync")
            put("folder_name", DRIVE_FOLDER_NAME)
            put("date", dateIso)
            put("file_name", fileName)
            put("pending_count", pending.size)
            put("completed_count", completed.size)
            put("csv_content", csvContent)
            put("tasks", taskArray)
        }.toString()

        return withContext(Dispatchers.IO) {
            try {
                val requestBody = payload.toRequestBody("application/json; charset=utf-8".toMediaType())
                val request = Request.Builder()
                    .url(url)
                    .post(requestBody)
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        DriveBackupResult(
                            syncStatus = AuditSyncStatus.SYNCED,
                            detailMessage = "Updated '$DRIVE_FOLDER_NAME/$fileName' in Google Drive"
                        )
                    } else {
                        Log.w(TAG, "Drive webhook returned HTTP ${response.code}")
                        DriveBackupResult(
                            syncStatus = AuditSyncStatus.FAILED,
                            detailMessage = "Drive backup HTTP ${response.code}"
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to update daily Google Drive report", e)
                DriveBackupResult(
                    syncStatus = AuditSyncStatus.FAILED,
                    detailMessage = e.localizedMessage ?: "Google Drive network error"
                )
            }
        }
    }

    private fun escapeCsv(value: String): String {
        val cleaned = value.replace("\r", " ").replace("\n", " ")
        return if (cleaned.contains(',') || cleaned.contains('"')) {
            "\"${cleaned.replace("\"", "\"\"")}\""
        } else {
            cleaned
        }
    }
}
