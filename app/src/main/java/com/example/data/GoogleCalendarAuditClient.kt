package com.example.data

import android.util.Log
import com.example.model.AuditSyncStatus
import com.example.model.TaskItem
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
import java.util.TimeZone
import java.util.concurrent.TimeUnit

private const val TAG = "CalendarAuditClient"

data class CalendarAuditResult(
    val syncStatus: AuditSyncStatus,
    val detailMessage: String
)

enum class CalendarSyncAction(val wireValue: String) {
    TASK_CREATED("task_created"),
    TASK_UPDATED("task_updated"),
    TASK_DELETED("task_deleted"),
    TASK_COMPLETED("audit_log")
}

class GoogleCalendarAuditClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    suspend fun logCompletedTaskToCalendar(
        task: TaskItem,
        settings: WebhookSettings,
        completedAtMillis: Long = task.completedAtMs ?: System.currentTimeMillis()
    ): CalendarAuditResult = syncTaskEvent(
        action = CalendarSyncAction.TASK_COMPLETED,
        task = task,
        settings = settings,
        completedAtMillis = completedAtMillis
    )

    /**
     * Syncs any task lifecycle change (create, update, delete, or complete) to the
     * user's configured Google Apps Script / n8n Webhook URL for Google Calendar.
     */
    suspend fun syncTaskEvent(
        action: CalendarSyncAction,
        task: TaskItem,
        settings: WebhookSettings,
        completedAtMillis: Long? = task.completedAtMs
    ): CalendarAuditResult {
        val url = settings.webhookUrl.trim()
        if (!settings.isConfigured) {
            return CalendarAuditResult(
                syncStatus = AuditSyncStatus.LOCAL_ONLY,
                detailMessage = "Saved locally (configure Google Calendar Webhook in Settings to sync)"
            )
        }

        val displayTitle = if (action == CalendarSyncAction.TASK_COMPLETED) {
            "[COMPLETED] ${task.title}"
        } else {
            task.title
        }

        val payload = JSONObject().apply {
            put("token", settings.secretToken.trim())
            put("action", action.wireValue)
            put("task_id", task.id)
            put("title", displayTitle)
            put("raw_title", task.title)
            put("deadline", task.deadlineLabel)
            put("deadline_iso", formatIsoUtc(task.deadlineEpochMs))
            put("recurrence", task.recurrence)
            put("skip_non_working_days", task.isRepeating)
            put("status", task.status)
            put("note", task.followUpNote)
            if (completedAtMillis != null) {
                put("completed_at", formatIsoUtc(completedAtMillis))
            }
        }.toString()

        return postPayload(url, payload, action.wireValue)
    }

    /**
     * Sends a bulk sync payload containing all current tasks (existing + Excel uploaded)
     * so Google Calendar stays fully aligned in a single request.
     */
    suspend fun syncAllTasksBatch(
        tasks: List<TaskItem>,
        settings: WebhookSettings
    ): CalendarAuditResult {
        val url = settings.webhookUrl.trim()
        if (!settings.isConfigured) {
            return CalendarAuditResult(
                syncStatus = AuditSyncStatus.LOCAL_ONLY,
                detailMessage = "Add a Webhook URL in Settings first to sync all tasks to Google Calendar."
            )
        }

        val taskArray = JSONArray()
        tasks.forEach { task ->
            taskArray.put(
                JSONObject().apply {
                    put("task_id", task.id)
                    put("title", task.title)
                    put("deadline", task.deadlineLabel)
                    put("deadline_iso", formatIsoUtc(task.deadlineEpochMs))
                    put("recurrence", task.recurrence)
                    put("skip_non_working_days", task.isRepeating)
                    put("status", task.status)
                    put("note", task.followUpNote)
                    task.completedAtMs?.let { put("completed_at", formatIsoUtc(it)) }
                }
            )
        }

        val payload = JSONObject().apply {
            put("token", settings.secretToken.trim())
            put("action", "bulk_sync")
            put("count", tasks.size)
            put("tasks", taskArray)
        }.toString()

        return postPayload(url, payload, "bulk_sync")
    }

    private suspend fun postPayload(
        url: String,
        payload: String,
        actionLabel: String
    ): CalendarAuditResult = withContext(Dispatchers.IO) {
        try {
            val requestBody = payload.toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url(url)
                .post(requestBody)
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    CalendarAuditResult(
                        syncStatus = AuditSyncStatus.SYNCED,
                        detailMessage = "Synced to Google Calendar ($actionLabel)"
                    )
                } else {
                    Log.w(TAG, "Webhook returned HTTP ${response.code} for $actionLabel")
                    CalendarAuditResult(
                        syncStatus = AuditSyncStatus.FAILED,
                        detailMessage = "Google Calendar sync HTTP ${response.code}"
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to sync $actionLabel to calendar webhook", e)
            CalendarAuditResult(
                syncStatus = AuditSyncStatus.FAILED,
                detailMessage = e.localizedMessage ?: "Calendar webhook network error"
            )
        }
    }

    private fun formatIsoUtc(epochMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(epochMs))
    }
}
