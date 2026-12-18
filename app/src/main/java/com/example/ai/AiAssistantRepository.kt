package com.example.ai

import android.util.Log
import com.example.model.ChatMessage
import com.example.model.PendingCompleteConfirmation
import com.example.model.TaskItem
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.UnknownException
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "AiAssistantRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

enum class AssistantIntent {
    ADD_TASK,
    READ_TASKS,
    REQUEST_COMPLETE_CONFIRMATION,
    CONFIRM_COMPLETE,
    RESCHEDULE_TASK,
    DELETE_TASK,
    ASK_CLARIFICATION,
    GENERAL_CHAT;

    companion object {
        fun fromRaw(raw: String?): AssistantIntent =
            entries.firstOrNull { it.name == raw } ?: GENERAL_CHAT
    }
}

data class AssistantTurnResult(
    val intent: AssistantIntent,
    val replyText: String,
    val taskTitle: String? = null,
    val deadlineText: String? = null,
    val deadlineHoursFromNow: Double? = null,
    val targetTaskId: String? = null,
    val followUpNote: String? = null
)

class AiAssistantRepository {
    private val responseSchema = Schema.obj(
        properties = mapOf(
            "intent" to Schema.enumeration(
                values = AssistantIntent.entries.map { it.name },
                description = "Classified action intent from the user's message"
            ),
            "replyText" to Schema.string(
                description = "Concise, polite executive reply in English only"
            ),
            "taskTitle" to Schema.string(
                description = "Clean task title for ADD_TASK",
                nullable = true
            ),
            "deadlineText" to Schema.string(
                description = "Human-readable deadline label such as 'Today, 5:00 PM' or 'Tomorrow, 11:00 AM'",
                nullable = true
            ),
            "deadlineHoursFromNow" to Schema.double(
                description = "Estimated hours from now until the deadline for urgency sorting",
                nullable = true
            ),
            "targetTaskId" to Schema.string(
                description = "Exact ID of the matching pending task from the provided pending list",
                nullable = true
            ),
            "followUpNote" to Schema.string(
                description = "Short follow-up or reschedule note for RESCHEDULE_TASK",
                nullable = true
            )
        ),
        optionalProperties = listOf(
            "taskTitle",
            "deadlineText",
            "deadlineHoursFromNow",
            "targetTaskId",
            "followUpNote"
        )
    )

    private val systemPrompt: Content = content {
        text(
            """
            You are Karya AI, a concise, polite personal executive AI Task Manager & Audit Assistant.
            Always respond strictly in clear, concise English only.

            CORE COMMANDS & TRIGGERS (Voice or Text):
            1. ADD TASK ("add task", "new task", "add", "remind me"):
               - Both taskTitle AND deadlineText are required.
               - If either taskTitle or deadlineText is missing, return intent ASK_CLARIFICATION and reply:
                 "Which task should I add, and what is the deadline?"
               - Once both are provided (either in one message or across recent turns), return intent ADD_TASK with taskTitle, deadlineText, deadlineHoursFromNow, and confirm:
                 "Added '[Task]' with deadline [Deadline]."

            2. READ TASKS ("read task", "read tasks", "read", "pending tasks", "what is pending"):
               - Return intent READ_TASKS.
               - Read ONLY the not-completed (pending) tasks provided in context (NEVER completed audit tasks).
               - State the count first, then list each pending task with its deadline in urgency order.
               - If 0 pending tasks, say: "No pending tasks right now."
               - End by asking: "Would you like to add a new task, update a task, or delete one?"

            3. UPDATE TASK ("task update", "update task", "update", "reschedule", "done", "complete", "move to audit"):
               - If no specific task is named, ask which pending task to update (referencing the most urgent pending task) and ask:
                 "Is this task completed (to move to Audit and update Google Calendar), or should I set a follow-up deadline?"
               - If user asks to follow up / reschedule a specific pending task with a new deadline, return intent RESCHEDULE_TASK with targetTaskId, deadlineText, deadlineHoursFromNow, followUpNote, and confirm concisely in English.
               - SAFETY RULE FOR COMPLETION: NEVER mark a task completed without first confirming the specific task name!
                 * If user says "done" / "complete" / "move to audit" and there is NO active confirmation for that exact task yet, return intent REQUEST_COMPLETE_CONFIRMATION with targetTaskId and ask them to confirm marking '[Exact Task Title]' as completed to move it to Audit History and log it to Google Calendar.
                 * Only return CONFIRM_COMPLETE if an active pending confirmation was already presented for that targetTaskId AND the user explicitly confirms ("yes", "confirm", or repeats the task name + done).

            4. DELETE TASK ("delete task", "delete", "remove task", "remove"):
               - If user asks to delete without specifying which task, return intent ASK_CLARIFICATION and ask which pending task they want to delete (listing the pending titles briefly).
               - If user specifies a pending task clearly by name or position (e.g., "delete Review staff tracker"), return intent DELETE_TASK with targetTaskId and confirm:
                 "Deleted '[Exact Task Title]' from your running tasks."

            OUTPUT CONTRACT:
            Return valid JSON matching the responseSchema only, with replyText strictly in English.
            """.trimIndent()
        )
    }

    private fun buildGenerationConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = this@AiAssistantRepository.responseSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildGenerationConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildGenerationConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private fun extractCauseChain(t: Throwable): List<Throwable> {
        val seen = HashSet<Throwable>()
        val result = mutableListOf<Throwable>()
        var current: Throwable? = t
        while (current != null && seen.add(current)) {
            result.add(current)
            current = current.cause
        }
        return result
    }

    private fun formatCauseChain(t: Throwable): String =
        extractCauseChain(t).joinToString(" -> ") {
            "${it::class.java.simpleName}: ${it.message.orEmpty()}"
        }

    private fun hasNonTransientAuthOrClientError(e: Exception): Boolean {
        val combined = extractCauseChain(e)
            .joinToString(" ") { "${it::class.java.simpleName} ${it.message.orEmpty()}" }
            .lowercase()
        return "app check" in combined ||
            "attestation" in combined ||
            "api key" in combined ||
            "permission_denied" in combined ||
            NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(combined)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (hasNonTransientAuthOrClientError(e)) {
            return false
        }
        if (e is RequestTimeoutException || e is QuotaExceededException || e is UnknownException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun generateJsonWithFallback(promptText: String): String {
        try {
            val streamed = withTimeout(PRIMARY_TIMEOUT_MS) {
                val buffer = StringBuilder()
                primaryModel.generateContentStream(promptText).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString()
            }
            if (streamed.isNotBlank()) {
                return streamed
            }
            Log.w(TAG, "Primary model returned an empty stream; falling back to unary $FALLBACK_MODEL_NAME")
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val chain = formatCauseChain(e)
            if (!isTransientAiFailure(e)) {
                Log.e(TAG, "Primary model failed with non-transient error ($chain)", e)
                throw e
            }
            Log.w(TAG, "Primary model hit transient/stream error ($chain); falling back to unary $FALLBACK_MODEL_NAME", e)
        }

        return withTimeout(FALLBACK_TIMEOUT_MS) {
            fallbackModel.generateContent(promptText).text.orEmpty()
        }
    }

    private companion object {
        const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
    }

    suspend fun processAssistantTurn(
        userMessage: String,
        pendingTasks: List<TaskItem>,
        recentMessages: List<ChatMessage>,
        activeConfirmation: PendingCompleteConfirmation?
    ): AssistantTurnResult {
        val nowFormatted = SimpleDateFormat("EEE, MMM d, yyyy h:mm a", Locale.US).format(Date())
        val pendingSummary = if (pendingTasks.isEmpty()) {
            "NONE (0 pending tasks)"
        } else {
            pendingTasks.mapIndexed { idx, task ->
                "${idx + 1}. [id=${task.id}] \"${task.title}\" | deadline: \"${task.deadlineLabel}\""
            }.joinToString("\n")
        }

        val recentContext = recentMessages.takeLast(6).joinToString("\n") { msg ->
            val role = if (msg.isFromUser) "USER" else "ASSISTANT"
            "$role: ${msg.text}"
        }

        val confirmationContext = activeConfirmation?.let {
            "ACTIVE_PENDING_CONFIRMATION: taskId=\"${it.taskId}\", taskTitle=\"${it.taskTitle}\""
        } ?: "ACTIVE_PENDING_CONFIRMATION: none"

        val promptText = """
            CURRENT_LOCAL_TIME: $nowFormatted
            LANGUAGE: ENGLISH_ONLY
            $confirmationContext

            PENDING_TASKS_SORTED_BY_URGENCY (${pendingTasks.size}):
            $pendingSummary

            RECENT_CONVERSATION:
            $recentContext

            LATEST_USER_MESSAGE:
            $userMessage
        """.trimIndent()

        val jsonString = generateJsonWithFallback(promptText)

        if (jsonString.isBlank()) {
            throw IllegalStateException("AI assistant returned an empty response.")
        }

        val json = JSONObject(jsonString)
        val intent = AssistantIntent.fromRaw(json.optString("intent"))
        val replyText = json.optString("replyText").ifBlank {
            "Please try rephrasing your request."
        }
        val taskTitle = json.optNullableString("taskTitle")
        val deadlineText = json.optNullableString("deadlineText")
        val deadlineHours = if (json.has("deadlineHoursFromNow") && !json.isNull("deadlineHoursFromNow")) {
            json.optDouble("deadlineHoursFromNow").takeIf { !it.isNaN() }
        } else {
            null
        }
        val targetTaskId = json.optNullableString("targetTaskId")
        val followUpNote = json.optNullableString("followUpNote")

        return AssistantTurnResult(
            intent = intent,
            replyText = replyText,
            taskTitle = taskTitle,
            deadlineText = deadlineText,
            deadlineHoursFromNow = deadlineHours,
            targetTaskId = targetTaskId,
            followUpNote = followUpNote
        )
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = optString(key, "").trim()
        return value.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }
}
