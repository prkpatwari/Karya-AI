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

class GoogleCalendarAuditClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    /**
     * Sends an audit payload to the user's configured Apps Script / n8n Webhook URL.
     * Payload format:
     * {
     *   "token": SECRET_TOKEN,
     *   "action": "audit_log",
     *   "title": "[COMPLETED] " + task.title,
     *   "deadline": task.deadlineLabel,
     *   "completed_at": ISO-8601 timestamp
     * }
     */
    suspend fun logCompletedTaskToCalendar(
        task: TaskItem,
        settings: WebhookSettings,
        completedAtMillis: Long = task.completedAt?.toDate()?.time ?: System.currentTimeMillis()
    ): CalendarAuditResult {
        val url = settings.webhookUrl.trim()
        if (!settings.isConfigured) {
            return CalendarAuditResult(
                syncStatus = AuditSyncStatus.LOCAL_ONLY,
                detailMessage = "Saved to Audit History (no webhook URL configured)"
            )
        }

        val completedIso = formatIsoUtc(completedAtMillis)
        val payload = JSONObject().apply {
            put("token", settings.secretToken.trim())
            put("action", "audit_log")
            put("title", "[COMPLETED] ${task.title}")
            put("deadline", task.deadlineLabel)
            put("completed_at", completedIso)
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
                        CalendarAuditResult(
                            syncStatus = AuditSyncStatus.SYNCED,
                            detailMessage = "Synced to Google Calendar audit webhook"
                        )
                    } else {
                        Log.w(TAG, "Webhook returned HTTP ${response.code}")
                        CalendarAuditResult(
                            syncStatus = AuditSyncStatus.FAILED,
                            detailMessage = "Webhook HTTP ${response.code}"
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to post audit log to calendar webhook", e)
                CalendarAuditResult(
                    syncStatus = AuditSyncStatus.FAILED,
                    detailMessage = e.localizedMessage ?: "Webhook network error"
                )
            }
        }
    }

    private fun formatIsoUtc(epochMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(epochMs))
    }
}
