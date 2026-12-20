package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiAssistantRepository
import com.example.ai.AssistantIntent
import com.example.ai.AssistantTurnResult
import com.example.ai.ParsedDeadline
import com.example.data.CalendarSyncAction
import com.example.data.GoogleCalendarAuditClient
import com.example.data.HolidayPreferencesRepository
import com.example.data.TaskRepository
import com.example.data.WebhookPreferencesRepository
import com.example.data.WebhookSettings
import com.example.model.AuditSyncStatus
import com.example.model.ChatMessage
import com.example.model.ImportedTaskDraft
import com.example.model.PendingCompleteConfirmation
import com.example.model.PublicHoliday
import com.example.model.TaskItem
import com.example.model.TaskRecurrence
import com.example.model.TaskStatus
import com.example.model.UiState
import com.example.util.WorkingDayCalendar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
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
    private val holidayPrefsRepository: HolidayPreferencesRepository,
    private val calendarAuditClient: GoogleCalendarAuditClient
) : ViewModel() {

    val publicHolidays: StateFlow<List<PublicHoliday>> = holidayPrefsRepository.holidaysFlow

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

    val todayNonWorkingReason: StateFlow<String?> = publicHolidays
        .map { WorkingDayCalendar.todayNonWorkingReason(it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = WorkingDayCalendar.todayNonWorkingReason(holidayPrefsRepository.holidaysFlow.value)
        )

    val nextWorkingDayLabel: StateFlow<String> = publicHolidays
        .map { WorkingDayCalendar.nextWorkingDayLabel(it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = WorkingDayCalendar.nextWorkingDayLabel(holidayPrefsRepository.holidaysFlow.value)
        )

    /**
     * Pending tasks visible today:
     * - Single tasks are always shown until completed.
     * - Repeat tasks appear ONLY on working days (never on Sundays, 2nd/4th Saturdays,
     *   or Public Holidays) and disappear for the rest of the day once completed today,
     *   reappearing automatically on the next working day.
     */
    val pendingTasks: StateFlow<List<TaskItem>> = combine(
        tasksUiState,
        publicHolidays
    ) { state, holidays ->
        when (state) {
            is UiState.Success -> {
                val isWorkingToday = WorkingDayCalendar.isTodayWorkingDay(holidays)
                val todayIso = WorkingDayCalendar.toIsoDate()
                state.data
                    .filter { task ->
                        task.taskStatus == TaskStatus.PENDING &&
                            (!task.isRepeating || (isWorkingToday && task.lastCompletedDate != todayIso))
                    }
                    .sortedWith(
                        compareBy<TaskItem> { it.deadlineEpochMs }
                            .thenBy { it.createdAtMs }
                    )
            }
            else -> emptyList()
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList()
    )

    val hiddenRepeatTasksCount: StateFlow<Int> = combine(
        tasksUiState,
        publicHolidays
    ) { state, holidays ->
        when (state) {
            is UiState.Success -> {
                val isWorkingToday = WorkingDayCalendar.isTodayWorkingDay(holidays)
                val todayIso = WorkingDayCalendar.toIsoDate()
                state.data.count { task ->
                    task.taskStatus == TaskStatus.PENDING &&
                        task.isRepeating &&
                        (!isWorkingToday || task.lastCompletedDate == todayIso)
                }
            }
            else -> 0
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = 0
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

    private val _isSyncingAllToCalendar = MutableStateFlow(false)
    val isSyncingAllToCalendar: StateFlow<Boolean> = _isSyncingAllToCalendar.asStateFlow()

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
            val firstSuccess = tasksUiState.filterIsInstance<UiState.Success<List<TaskItem>>>().first()
            val holidays = publicHolidays.value
            val isWorkingToday = WorkingDayCalendar.isTodayWorkingDay(holidays)
            val todayIso = WorkingDayCalendar.toIsoDate()
            val initialPending = firstSuccess.data
                .filter { task ->
                    task.taskStatus == TaskStatus.PENDING &&
                        (!task.isRepeating || (isWorkingToday && task.lastCompletedDate != todayIso))
                }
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

    fun addPublicHoliday(dateIso: String, name: String) {
        holidayPrefsRepository.addHoliday(dateIso, name)
            .onSuccess {
                _bannerMessage.value = "Added public holiday: $dateIso"
            }
            .onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Invalid holiday date."
            }
    }

    fun removePublicHoliday(dateIso: String) {
        holidayPrefsRepository.removeHoliday(dateIso)
        _bannerMessage.value = "Removed public holiday $dateIso."
    }

    fun resetDefaultHolidays() {
        holidayPrefsRepository.resetDefaults()
        _bannerMessage.value = "Restored default public holidays."
    }

    private suspend fun syncSingleTaskInBackground(
        action: CalendarSyncAction,
        task: TaskItem
    ): AuditSyncStatus {
        val settings = webhookSettings.value
        val result = calendarAuditClient.syncTaskEvent(action, task, settings)
        if (action != CalendarSyncAction.TASK_DELETED) {
            taskRepository.updateAuditSyncStatus(task.id, result.syncStatus)
        }
        return result.syncStatus
    }

    fun addTaskFromDialog(
        title: String,
        deadlineLabel: String,
        deadlineEpochMs: Long,
        recurrence: TaskRecurrence = TaskRecurrence.SINGLE,
        followUpNote: String? = null
    ) {
        viewModelScope.launch {
            val result = taskRepository.createTask(
                title = title,
                deadlineLabel = deadlineLabel,
                deadlineEpochMs = deadlineEpochMs,
                recurrence = recurrence,
                followUpNote = followUpNote
            )
            result.onSuccess { created ->
                val syncStatus = syncSingleTaskInBackground(CalendarSyncAction.TASK_CREATED, created)
                val syncSuffix = if (syncStatus == AuditSyncStatus.SYNCED) " · Synced to Calendar" else ""
                _bannerMessage.value = "Added '$title' (${recurrence.displayLabel})$syncSuffix."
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
        recurrence: TaskRecurrence,
        onSaved: (Result<String>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = taskRepository.createTask(
                title = title,
                deadlineLabel = deadlineLabel,
                deadlineEpochMs = deadlineEpochMs,
                recurrence = recurrence
            )
            result.onSuccess { created ->
                val syncStatus = syncSingleTaskInBackground(CalendarSyncAction.TASK_CREATED, created)
                val syncSuffix = if (syncStatus == AuditSyncStatus.SYNCED) " & synced to Google Calendar" else ""
                val msg = "Added '$title' (${recurrence.displayLabel}) with deadline $deadlineLabel$syncSuffix."
                _bannerMessage.value = msg
                appendAssistantMessage(msg)
                onSaved(Result.success(created.id))
            }.onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Could not create task."
                onSaved(Result.failure(err))
            }
        }
    }

    fun importTasksFromExcel(drafts: List<ImportedTaskDraft>) {
        if (drafts.isEmpty()) return
        viewModelScope.launch {
            taskRepository.importTasks(drafts)
                .onSuccess { imported ->
                    val settings = webhookSettings.value
                    if (settings.isConfigured) {
                        val allNow = (tasksUiState.value as? UiState.Success)?.data ?: imported
                        val batchResult = calendarAuditClient.syncAllTasksBatch(allNow, settings)
                        imported.forEach { task ->
                            taskRepository.updateAuditSyncStatus(task.id, batchResult.syncStatus)
                        }
                        val statusNote = if (batchResult.syncStatus == AuditSyncStatus.SYNCED) {
                            "and synced all tasks with Google Calendar."
                        } else {
                            "(saved locally; Calendar sync: ${batchResult.detailMessage})."
                        }
                        _bannerMessage.value = "Imported ${imported.size} task(s) from Excel $statusNote"
                    } else {
                        imported.forEach { task ->
                            taskRepository.updateAuditSyncStatus(task.id, AuditSyncStatus.LOCAL_ONLY)
                        }
                        _bannerMessage.value = "Imported ${imported.size} task(s) from Excel alongside your existing tasks."
                    }
                    appendAssistantMessage("Imported ${imported.size} tasks from Excel.")
                }
                .onFailure { err ->
                    _bannerMessage.value = err.localizedMessage ?: "Could not import Excel tasks."
                }
        }
    }

    fun syncAllTasksToCalendar() {
        if (_isSyncingAllToCalendar.value) return
        viewModelScope.launch {
            val settings = webhookSettings.value
            if (!settings.isConfigured) {
                _bannerMessage.value = "Add a Google Calendar Webhook URL in Settings first to sync all tasks."
                return@launch
            }
            val allTasks = (tasksUiState.value as? UiState.Success)?.data.orEmpty()
            if (allTasks.isEmpty()) {
                _bannerMessage.value = "No tasks to sync right now."
                return@launch
            }
            _isSyncingAllToCalendar.value = true
            try {
                val result = calendarAuditClient.syncAllTasksBatch(allTasks, settings)
                allTasks.forEach { task ->
                    taskRepository.updateAuditSyncStatus(task.id, result.syncStatus)
                }
                _bannerMessage.value = if (result.syncStatus == AuditSyncStatus.SYNCED) {
                    "Synced all ${allTasks.size} tasks to Google Calendar."
                } else {
                    "Sync failed: ${result.detailMessage}"
                }
            } finally {
                _isSyncingAllToCalendar.value = false
            }
        }
    }

    fun updateTaskTitle(taskId: String, newTitle: String) {
        viewModelScope.launch {
            val clean = newTitle.trim()
            if (clean.isEmpty()) return@launch
            taskRepository.updateTaskTitle(taskId = taskId, newTitle = clean)
                .onSuccess {
                    taskRepository.getTaskById(taskId)?.let { updated ->
                        syncSingleTaskInBackground(CalendarSyncAction.TASK_UPDATED, updated)
                    }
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
        newNote: String,
        newRecurrence: TaskRecurrence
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
                followUpNote = newNote,
                recurrence = newRecurrence
            ).onSuccess { updated ->
                val syncSuffix = if (updated != null) {
                    val s = syncSingleTaskInBackground(CalendarSyncAction.TASK_UPDATED, updated)
                    if (s == AuditSyncStatus.SYNCED) " · Synced" else ""
                } else ""
                _bannerMessage.value = "Updated '$cleanTitle' ($finalDeadlineLabel)$syncSuffix."
            }.onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Could not update task."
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
            val result = if (task.isRepeating) {
                taskRepository.markRepeatTaskCompletedForDate(
                    task = task,
                    completedDateIso = WorkingDayCalendar.toIsoDate(),
                    auditSyncStatus = auditResult.syncStatus,
                    followUpNote = followUpNote
                )
            } else {
                taskRepository.markTaskCompleted(
                    taskId = task.id,
                    auditSyncStatus = auditResult.syncStatus,
                    followUpNote = followUpNote
                )
            }
            result.onSuccess {
                _pendingConfirmation.value = null
                val nextMsg = if (task.isRepeating) {
                    " It will reappear on ${nextWorkingDayLabel.value}."
                } else ""
                val confirmMsg = if (auditResult.syncStatus == AuditSyncStatus.SYNCED) {
                    "Done! Logged '${task.title}' to Audit & Google Calendar.$nextMsg"
                } else {
                    "Done! Logged '${task.title}' to Audit History.$nextMsg"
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
            val action = if (task.taskStatus == TaskStatus.COMPLETED) {
                CalendarSyncAction.TASK_COMPLETED
            } else {
                CalendarSyncAction.TASK_UPDATED
            }
            val syncResult = calendarAuditClient.syncTaskEvent(action, task, settings)
            taskRepository.updateAuditSyncStatus(
                taskId = task.id,
                auditSyncStatus = syncResult.syncStatus
            ).onSuccess {
                _bannerMessage.value = syncResult.detailMessage
            }.onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Failed updating sync status."
            }
        }
    }

    fun deleteTask(taskId: String) {
        viewModelScope.launch {
            val existing = taskRepository.getTaskById(taskId)
            taskRepository.deleteTask(taskId).onSuccess {
                if (existing != null && webhookSettings.value.isConfigured) {
                    calendarAuditClient.syncTaskEvent(
                        action = CalendarSyncAction.TASK_DELETED,
                        task = existing,
                        settings = webhookSettings.value
                    )
                }
            }.onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Could not delete task."
            }
        }
    }

    fun sendChatMessage(rawInput: String, speakReplyAfter: Boolean = false) {
        val text = rawInput.trim()
        if (text.isEmpty() || _isAssistantThinking.value) return

        val normalized = text.lowercase().replace(Regex("[^a-z ]"), "").replace(Regex("\\s+"), " ").trim()
        if (normalized in setOf("add task", "add a task", "new task", "add", "create task", "create a task")) {
            _chatMessages.value = _chatMessages.value + ChatMessage(
                id = UUID.randomUUID().toString(),
                isFromUser = true,
                text = text
            )
            appendAssistantMessage(
                text = "Opening Voice Add Task. Please say the task name, whether it is single or repeat, and the deadline.",
                speakReplyAfter = false
            )
            _openVoiceAddEvent.value = System.currentTimeMillis()
            return
        }

        _chatMessages.value = _chatMessages.value + ChatMessage(
            id = UUID.randomUUID().toString(),
            isFromUser = true,
            text = text
        )
        _isAssistantThinking.value = true

        viewModelScope.launch {
            try {
                val pendingSnapshot = pendingTasks.value
                val recentSnapshot = _chatMessages.value.takeLast(6)
                val activeConfirm = _pendingConfirmation.value

                val aiResult = aiRepository.processAssistantTurn(
                    userMessage = text,
                    pendingTasks = pendingSnapshot,
                    recentMessages = recentSnapshot,
                    activeConfirmation = activeConfirm
                )

                handleAiTurnResult(
                    aiResult = aiResult,
                    userMessage = text,
                    pending = pendingSnapshot,
                    activeConfirmation = activeConfirm,
                    speakReplyAfter = speakReplyAfter
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI assistant request timed out", e)
                appendAssistantMessage(
                    text = "Karya AI took too long to respond. Please check your connection and try again.",
                    isError = true
                )
            } catch (e: Exception) {
                Log.e(TAG, "AI assistant turn failed: ${e::class.java.name}: ${e.message}", e)
                val causeChain = generateSequence<Throwable>(e) { it.cause }
                    .take(4)
                    .joinToString(" -> ") { t ->
                        "${t::class.java.simpleName}${t.message?.takeIf { m -> m.isNotBlank() }?.let { ": $it" }.orEmpty()}"
                    }
                appendAssistantMessage(
                    text = "AI error: $causeChain",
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
                        "Which task should I add, is it single or repeat, and what is the deadline?",
                        speakReplyAfter = speakReplyAfter
                    )
                } else {
                    val hours = aiResult.deadlineHoursFromNow ?: 4.0
                    val deadlineEpochMs = System.currentTimeMillis() +
                        TimeUnit.MINUTES.toMillis((hours * 60.0).toLong().coerceAtLeast(15L))
                    val recurrence = TaskRecurrence.fromRaw(aiResult.recurrence)
                    taskRepository.createTask(
                        title = title,
                        deadlineLabel = deadline,
                        deadlineEpochMs = deadlineEpochMs,
                        recurrence = recurrence
                    ).onSuccess { created ->
                        syncSingleTaskInBackground(CalendarSyncAction.TASK_CREATED, created)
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
                        taskRepository.getTaskById(matchedTask.id)?.let { updated ->
                            syncSingleTaskInBackground(CalendarSyncAction.TASK_UPDATED, updated)
                        }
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
                            if (webhookSettings.value.isConfigured) {
                                calendarAuditClient.syncTaskEvent(
                                    action = CalendarSyncAction.TASK_DELETED,
                                    task = matchedTask,
                                    settings = webhookSettings.value
                                )
                            }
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
