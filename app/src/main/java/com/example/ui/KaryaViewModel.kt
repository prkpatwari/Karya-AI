package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiAssistantRepository
import com.example.ai.AssistantIntent
import com.example.ai.AssistantTurnResult
import com.example.ai.ParsedDeadline
import com.example.data.GoogleCalendarAuditClient
import com.example.data.TaskRepository
import com.example.data.WebhookPreferencesRepository
import com.example.data.WebhookSettings
import com.example.model.AuditSyncStatus
import com.example.model.ChatMessage
import com.example.model.PendingCompleteConfirmation
import com.example.model.TaskItem
import com.example.model.TaskStatus
import com.example.model.UiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.TimeUnit

private const val TAG = "KaryaViewModel"
private const val STOP_TIMEOUT_MILLIS = 5000L

class KaryaViewModel(
    private val taskRepository: TaskRepository,
    private val aiRepository: AiAssistantRepository,
    private val webhookPrefsRepository: WebhookPreferencesRepository,
    private val calendarAuditClient: GoogleCalendarAuditClient
) : ViewModel() {

    val tasksUiState: StateFlow<UiState<List<TaskItem>>> = taskRepository.observeTasks()
        .map<List<TaskItem>, UiState<List<TaskItem>>> { UiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing local tasks", error)
            emit(UiState.Error(error.message ?: "Failed to load tasks"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val pendingTasks: StateFlow<List<TaskItem>> = tasksUiState
        .map { state ->
            when (state) {
                is UiState.Success -> state.data
                    .filter { it.taskStatus == TaskStatus.PENDING }
                    .sortedWith(
                        compareBy<TaskItem> { it.deadlineEpochMs }
                            .thenBy { it.createdAtMs }
                    )
                else -> emptyList()
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList()
        )

    val completedTasks: StateFlow<List<TaskItem>> = tasksUiState
        .map { state ->
            when (state) {
                is UiState.Success -> state.data
                    .filter { it.taskStatus == TaskStatus.COMPLETED }
                    .sortedByDescending { it.completedAtMs ?: it.updatedAtMs }
                else -> emptyList()
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList()
        )

    val webhookSettings: StateFlow<WebhookSettings> = webhookPrefsRepository.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = WebhookSettings()
        )

    private val _chatMessages = MutableStateFlow<List<ChatMessage>>(
        listOf(
            ChatMessage(
                id = "welcome_1",
                isFromUser = false,
                text = "Loading your pending tasks..."
            )
        )
    )
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _isAssistantThinking = MutableStateFlow(false)
    val isAssistantThinking: StateFlow<Boolean> = _isAssistantThinking.asStateFlow()

    private val _pendingConfirmation = MutableStateFlow<PendingCompleteConfirmation?>(null)
    val pendingConfirmation: StateFlow<PendingCompleteConfirmation?> = _pendingConfirmation.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    private val _lastSpokenAutoText = MutableStateFlow<Pair<String, String>?>(null)
    val lastSpokenAutoText: StateFlow<Pair<String, String>?> = _lastSpokenAutoText.asStateFlow()

    private val _openVoiceAddEvent = MutableStateFlow<Long?>(null)
    val openVoiceAddEvent: StateFlow<Long?> = _openVoiceAddEvent.asStateFlow()

    init {
        viewModelScope.launch {
            taskRepository.ensureDemoTasksSeeded().onFailure { err ->
                Log.w(TAG, "Initial demo seeding check failed", err)
            }
            // Wait for initial task snapshot and greet with default briefing of uncompleted tasks
            val firstSuccess = tasksUiState.filterIsInstance<UiState.Success<List<TaskItem>>>().first()
            val initialPending = firstSuccess.data
                .filter { it.taskStatus == TaskStatus.PENDING }
                .sortedWith(
                    compareBy<TaskItem> { it.deadlineEpochMs }
                        .thenBy { it.createdAtMs }
                )
            if (_chatMessages.value.size == 1 && _chatMessages.value.first().id == "welcome_1") {
                _chatMessages.value = listOf(
                    ChatMessage(
                        id = "welcome_1",
                        isFromUser = false,
                        text = buildDefaultBriefingText(initialPending)
                    )
                )
            }
        }
    }

    fun clearBanner() {
        _bannerMessage.value = null
    }

    fun showBanner(message: String) {
        _bannerMessage.value = message
    }

    fun clearAutoSpeakEvent() {
        _lastSpokenAutoText.value = null
    }

    fun clearOpenVoiceAddEvent() {
        _openVoiceAddEvent.value = null
    }

    fun saveWebhookSettings(url: String, secretToken: String) {
        viewModelScope.launch {
            webhookPrefsRepository.saveSettings(url, secretToken)
            _bannerMessage.value = "Calendar webhook settings saved."
        }
    }

    fun addTaskFromDialog(
        title: String,
        deadlineLabel: String,
        deadlineEpochMs: Long,
        followUpNote: String? = null
    ) {
        viewModelScope.launch {
            val result = taskRepository.createTask(
                title = title,
                deadlineLabel = deadlineLabel,
                deadlineEpochMs = deadlineEpochMs,
                followUpNote = followUpNote
            )
            result.onSuccess {
                _bannerMessage.value = "Added '$title' with deadline $deadlineLabel."
            }.onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Could not create task."
            }
        }
    }

    suspend fun parseSpokenDeadline(spokenText: String): ParsedDeadline =
        aiRepository.parseDeadlineFromSpeech(spokenText)

    fun addTaskFromVoice(
        title: String,
        deadlineLabel: String,
        deadlineEpochMs: Long,
        onSaved: (Result<String>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = taskRepository.createTask(
                title = title,
                deadlineLabel = deadlineLabel,
                deadlineEpochMs = deadlineEpochMs
            )
            result.onSuccess {
                val msg = "Added '$title' with deadline $deadlineLabel."
                _bannerMessage.value = msg
                appendAssistantMessage(msg)
            }.onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Could not create task."
            }
            onSaved(result)
        }
    }

    fun updateTaskTitle(taskId: String, newTitle: String) {
        viewModelScope.launch {
            val clean = newTitle.trim()
            if (clean.isEmpty()) return@launch
            taskRepository.updateTaskTitle(taskId = taskId, newTitle = clean)
                .onSuccess {
                    _bannerMessage.value = "Updated task name to '$clean'."
                }
                .onFailure { err ->
                    _bannerMessage.value = err.localizedMessage ?: "Could not update task name."
                }
        }
    }

    fun updateTaskDetails(
        task: TaskItem,
        newTitle: String,
        newDeadlineLabel: String,
        presetDeadlineEpochMs: Long?,
        newNote: String
    ) {
        viewModelScope.launch {
            val cleanTitle = newTitle.trim()
            val cleanDeadline = newDeadlineLabel.trim()
            if (cleanTitle.isEmpty() || cleanDeadline.isEmpty()) return@launch

            val deadlineChanged = cleanDeadline != task.deadlineLabel.trim()
            val finalDeadlineLabel: String
            val finalEpochMs: Long
            when {
                presetDeadlineEpochMs != null -> {
                    finalDeadlineLabel = cleanDeadline
                    finalEpochMs = presetDeadlineEpochMs
                }
                deadlineChanged -> {
                    val parsed = aiRepository.parseDeadlineFromSpeech(cleanDeadline)
                    finalDeadlineLabel = parsed.deadlineLabel
                    finalEpochMs = parsed.deadlineEpochMs
                }
                else -> {
                    finalDeadlineLabel = task.deadlineLabel
                    finalEpochMs = task.deadlineEpochMs
                }
            }

            taskRepository.updateTaskDetails(
                taskId = task.id,
                title = cleanTitle,
                deadlineLabel = finalDeadlineLabel,
                deadlineEpochMs = finalEpochMs,
                followUpNote = newNote
            ).onSuccess {
                _bannerMessage.value = "Updated '$cleanTitle' ($finalDeadlineLabel)."
            }.onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Could not update task."
            }
        }
    }

    fun rescheduleTaskFromDialog(
        taskId: String,
        deadlineLabel: String,
        deadlineEpochMs: Long,
        followUpNote: String?,
        newTitle: String? = null
    ) {
        viewModelScope.launch {
            if (!newTitle.isNullOrBlank()) {
                taskRepository.updateTaskTitle(taskId, newTitle.trim())
            }
            taskRepository.rescheduleTask(
                taskId = taskId,
                deadlineLabel = deadlineLabel,
                deadlineEpochMs = deadlineEpochMs,
                followUpNote = followUpNote
            ).onSuccess {
                _bannerMessage.value = "Updated task deadline to $deadlineLabel."
            }.onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Could not reschedule task."
            }
        }
    }

    fun confirmCompleteTask(
        task: TaskItem,
        followUpNote: String? = null,
        speakReplyAfter: Boolean = false
    ) {
        viewModelScope.launch {
            val settings = webhookSettings.value
            val auditResult = calendarAuditClient.logCompletedTaskToCalendar(task, settings)
            val result = taskRepository.markTaskCompleted(
                taskId = task.id,
                auditSyncStatus = auditResult.syncStatus,
                followUpNote = followUpNote
            )
            result.onSuccess {
                _pendingConfirmation.value = null
                val confirmMsg = if (auditResult.syncStatus == AuditSyncStatus.SYNCED) {
                    "Done! Moved '${task.title}' to Audit and updated Google Calendar."
                } else {
                    "Done! Moved '${task.title}' to Audit History."
                }
                _bannerMessage.value = confirmMsg
                appendAssistantMessage(confirmMsg, speakReplyAfter = speakReplyAfter)
            }.onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Could not complete task."
            }
        }
    }

    fun retryCalendarAuditSync(task: TaskItem) {
        viewModelScope.launch {
            val settings = webhookSettings.value
            if (!settings.isConfigured) {
                _bannerMessage.value = "Add a Webhook URL in Settings first to sync to Google Calendar."
                return@launch
            }
            val auditResult = calendarAuditClient.logCompletedTaskToCalendar(task, settings)
            taskRepository.updateAuditSyncStatus(
                taskId = task.id,
                auditSyncStatus = auditResult.syncStatus
            ).onSuccess {
                _bannerMessage.value = auditResult.detailMessage
            }.onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Failed updating sync status."
            }
        }
    }

    fun deleteTask(taskId: String) {
        viewModelScope.launch {
            taskRepository.deleteTask(taskId).onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Could not delete task."
            }
        }
    }

    fun sendChatMessage(rawInput: String, speakReplyAfter: Boolean = false) {
        val text = rawInput.trim()
        if (text.isEmpty() || _isAssistantThinking.value) return

        val normalized = text.lowercase().replace(Regex("[^a-z\\s]"), "").trim()
        if (normalized in setOf("add task", "add a task", "new task", "add", "create task", "create a task")) {
            _openVoiceAddEvent.value = System.currentTimeMillis()
            return
        }

        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            isFromUser = true,
            text = text
        )
        _chatMessages.value = _chatMessages.value + userMsg
        _isAssistantThinking.value = true

        viewModelScope.launch {
            try {
                val activePending = pendingTasks.value
                val currentConfirm = _pendingConfirmation.value

                val aiResult = aiRepository.processAssistantTurn(
                    userMessage = text,
                    pendingTasks = activePending,
                    recentMessages = _chatMessages.value,
                    activeConfirmation = currentConfirm
                )

                handleAiTurnResult(
                    aiResult = aiResult,
                    userMessage = text,
                    pending = activePending,
                    activeConfirmation = currentConfirm,
                    speakReplyAfter = speakReplyAfter
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI assistant timed out", e)
                appendAssistantMessage(
                    text = "Assistant request timed out. Please try again.",
                    isError = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val rootCauseMsg = generateSequence<Throwable>(e) { it.cause }
                    .mapNotNull { it.localizedMessage?.takeIf(String::isNotBlank) }
                    .lastOrNull()
                val causeChain = generateSequence<Throwable>(e) { it.cause }
                    .joinToString(" -> ") { "${it::class.java.simpleName}: ${it.message.orEmpty()}" }
                Log.e(TAG, "AI assistant failed ($causeChain)", e)
                val displayError = when {
                    !rootCauseMsg.isNullOrBlank() && rootCauseMsg != e.localizedMessage ->
                        "AI request failed: $rootCauseMsg"
                    !e.localizedMessage.isNullOrBlank() -> e.localizedMessage!!
                    else -> "Unable to reach Karya AI right now."
                }
                appendAssistantMessage(
                    text = displayError,
                    isError = true
                )
            } finally {
                _isAssistantThinking.value = false
            }
        }
    }

    private suspend fun handleAiTurnResult(
        aiResult: AssistantTurnResult,
        userMessage: String,
        pending: List<TaskItem>,
        activeConfirmation: PendingCompleteConfirmation?,
        speakReplyAfter: Boolean
    ) {
        when (aiResult.intent) {
            AssistantIntent.ADD_TASK -> {
                val title = aiResult.taskTitle
                val deadline = aiResult.deadlineText
                if (title.isNullOrBlank() || deadline.isNullOrBlank()) {
                    appendAssistantMessage(
                        "Which task should I add, and what is the deadline?",
                        speakReplyAfter = speakReplyAfter
                    )
                } else {
                    val hours = aiResult.deadlineHoursFromNow ?: 4.0
                    val deadlineEpochMs = System.currentTimeMillis() +
                        TimeUnit.MINUTES.toMillis((hours * 60.0).toLong().coerceAtLeast(15L))
                    taskRepository.createTask(
                        title = title,
                        deadlineLabel = deadline,
                        deadlineEpochMs = deadlineEpochMs
                    ).onSuccess {
                        appendAssistantMessage(aiResult.replyText, speakReplyAfter = speakReplyAfter)
                    }.onFailure { err ->
                        appendAssistantMessage(
                            err.localizedMessage ?: "Failed to save task.",
                            isError = true
                        )
                    }
                }
            }

            AssistantIntent.READ_TASKS -> {
                _pendingConfirmation.value = null
                appendAssistantMessage(
                    buildDefaultBriefingText(pending),
                    speakReplyAfter = speakReplyAfter
                )
            }

            AssistantIntent.REQUEST_COMPLETE_CONFIRMATION -> {
                val matchedTask = findMatchingTask(aiResult.targetTaskId, pending)
                if (matchedTask == null) {
                    val msg = if (pending.isEmpty()) {
                        "No pending tasks right now."
                    } else {
                        aiResult.replyText
                    }
                    appendAssistantMessage(msg, speakReplyAfter = speakReplyAfter)
                } else {
                    val confirmObj = PendingCompleteConfirmation(
                        taskId = matchedTask.id,
                        taskTitle = matchedTask.title,
                        deadlineLabel = matchedTask.deadlineLabel
                    )
                    _pendingConfirmation.value = confirmObj
                    appendAssistantMessage(
                        text = aiResult.replyText,
                        confirmation = confirmObj,
                        speakReplyAfter = speakReplyAfter
                    )
                }
            }

            AssistantIntent.CONFIRM_COMPLETE -> {
                val matchedTask = findMatchingTask(
                    aiResult.targetTaskId ?: activeConfirmation?.taskId,
                    pending
                )
                if (matchedTask == null) {
                    _pendingConfirmation.value = null
                    appendAssistantMessage(aiResult.replyText, speakReplyAfter = speakReplyAfter)
                } else {
                    val hasPriorTurnConfirm = activeConfirmation?.taskId == matchedTask.id
                    val userExplicitlyNamedTask = userMessage.contains(
                        matchedTask.title.take(12),
                        ignoreCase = true
                    )
                    if (hasPriorTurnConfirm || userExplicitlyNamedTask) {
                        confirmCompleteTask(matchedTask, aiResult.followUpNote, speakReplyAfter)
                    } else {
                        val confirmObj = PendingCompleteConfirmation(
                            taskId = matchedTask.id,
                            taskTitle = matchedTask.title,
                            deadlineLabel = matchedTask.deadlineLabel
                        )
                        _pendingConfirmation.value = confirmObj
                        appendAssistantMessage(
                            text = "Confirm completing '${matchedTask.title}' to move it to Audit and update Google Calendar?",
                            confirmation = confirmObj,
                            speakReplyAfter = speakReplyAfter
                        )
                    }
                }
            }

            AssistantIntent.RESCHEDULE_TASK -> {
                val matchedTask = findMatchingTask(aiResult.targetTaskId, pending)
                val newDeadline = aiResult.deadlineText
                if (matchedTask == null || newDeadline.isNullOrBlank()) {
                    appendAssistantMessage(aiResult.replyText, speakReplyAfter = speakReplyAfter)
                } else {
                    val hours = aiResult.deadlineHoursFromNow ?: 24.0
                    val deadlineEpochMs = System.currentTimeMillis() +
                        TimeUnit.MINUTES.toMillis((hours * 60.0).toLong().coerceAtLeast(15L))
                    taskRepository.rescheduleTask(
                        taskId = matchedTask.id,
                        deadlineLabel = newDeadline,
                        deadlineEpochMs = deadlineEpochMs,
                        followUpNote = aiResult.followUpNote ?: "Follow-up rescheduled via Karya AI"
                    ).onSuccess {
                        _pendingConfirmation.value = null
                        appendAssistantMessage(aiResult.replyText, speakReplyAfter = speakReplyAfter)
                    }.onFailure { err ->
                        appendAssistantMessage(
                            err.localizedMessage ?: "Failed to reschedule task.",
                            isError = true
                        )
                    }
                }
            }

            AssistantIntent.DELETE_TASK -> {
                val targetId = aiResult.targetTaskId
                val matchedTask = if (!targetId.isNullOrBlank()) {
                    pending.firstOrNull { it.id == targetId }
                } else {
                    null
                }
                if (matchedTask == null) {
                    val msg = if (pending.isEmpty()) {
                        "No pending tasks right now to delete."
                    } else {
                        "Which pending task would you like to delete?"
                    }
                    appendAssistantMessage(msg, speakReplyAfter = speakReplyAfter)
                } else {
                    taskRepository.deleteTask(matchedTask.id)
                        .onSuccess {
                            if (_pendingConfirmation.value?.taskId == matchedTask.id) {
                                _pendingConfirmation.value = null
                            }
                            appendAssistantMessage(aiResult.replyText, speakReplyAfter = speakReplyAfter)
                        }
                        .onFailure { err ->
                            appendAssistantMessage(
                                err.localizedMessage ?: "Failed to delete task.",
                                isError = true
                            )
                        }
                }
            }

            AssistantIntent.ASK_CLARIFICATION,
            AssistantIntent.GENERAL_CHAT -> {
                appendAssistantMessage(aiResult.replyText, speakReplyAfter = speakReplyAfter)
            }
        }
    }

    fun buildPendingBriefingText(): String = buildDefaultBriefingText(pendingTasks.value)

    private fun buildDefaultBriefingText(pending: List<TaskItem>): String {
        if (pending.isEmpty()) {
            return "No pending tasks right now."
        }
        val count = pending.size
        val noun = if (count == 1) "task" else "tasks"
        val items = pending.mapIndexed { idx, task ->
            "${idx + 1}. ${task.title} (${task.deadlineLabel})"
        }.joinToString(", ")
        return "You have $count pending $noun not yet completed: $items."
    }

    private fun findMatchingTask(targetId: String?, pending: List<TaskItem>): TaskItem? {
        if (!targetId.isNullOrBlank()) {
            pending.firstOrNull { it.id == targetId }?.let { return it }
        }
        return pending.firstOrNull()
    }

    private fun appendAssistantMessage(
        text: String,
        confirmation: PendingCompleteConfirmation? = null,
        isError: Boolean = false,
        speakReplyAfter: Boolean = false
    ) {
        val msgId = UUID.randomUUID().toString()
        _chatMessages.value = _chatMessages.value + ChatMessage(
            id = msgId,
            isFromUser = false,
            text = text,
            confirmation = confirmation,
            isError = isError
        )
        if (speakReplyAfter && !isError) {
            _lastSpokenAutoText.value = msgId to text
        }
    }
}
