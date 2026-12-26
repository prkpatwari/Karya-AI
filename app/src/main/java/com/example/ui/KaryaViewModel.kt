package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiAssistantRepository
import com.example.ai.AssistantIntent
import com.example.ai.AssistantTurnResult
import com.example.ai.ParsedDeadline
import com.example.data.DRIVE_FOLDER_NAME
import com.example.data.GoogleDriveBackupClient
import com.example.data.HolidayPreferencesRepository
import com.example.data.TaskRepository
import com.example.data.WebhookPreferencesRepository
import com.example.data.WebhookSettings
import com.example.model.AuditSyncStatus
import com.example.model.ChatMessage
import com.example.model.ImportedTaskDraft
import com.example.model.PendingCompleteConfirmation
import com.example.model.PublicHoliday
import com.example.model.TaskCategory
import com.example.model.TaskItem
import com.example.model.TaskRecurrence
import com.example.model.TaskStatus
import com.example.model.UiState
import com.example.util.TaskSorting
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
    private val driveBackupClient: GoogleDriveBackupClient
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
     * - Deduplicated by normalized task name (each name appears only once).
     * - Strictly sorted: OVERDUE first -> TODAY -> UPCOMING.
     * - Single pending tasks (including overdue) stay visible until completed or deleted.
     * - Repeat tasks appear on working days only (skipping Sundays, 2nd/4th Saturdays,
     *   and public holidays) and reappear on the next working day after completion.
     */
    private fun filterPendingForCategory(
        state: UiState<List<TaskItem>>,
        holidays: List<PublicHoliday>,
        category: TaskCategory
    ): List<TaskItem> = when (state) {
        is UiState.Success -> {
            val isWorkingToday = WorkingDayCalendar.isTodayWorkingDay(holidays)
            val todayIso = WorkingDayCalendar.toIsoDate()
            val visible = state.data.filter { task ->
                task.taskStatus == TaskStatus.PENDING &&
                    task.taskCategory == category &&
                    (!task.isRepeating || (isWorkingToday && task.lastCompletedDate != todayIso))
            }
            TaskSorting.dedupeAndSortPending(visible)
        }
        else -> emptyList()
    }

    private fun countHiddenRepeatsForCategory(
        state: UiState<List<TaskItem>>,
        holidays: List<PublicHoliday>,
        category: TaskCategory
    ): Int = when (state) {
        is UiState.Success -> {
            val isWorkingToday = WorkingDayCalendar.isTodayWorkingDay(holidays)
            val todayIso = WorkingDayCalendar.toIsoDate()
            state.data.count { task ->
                task.taskStatus == TaskStatus.PENDING &&
                    task.taskCategory == category &&
                    task.isRepeating &&
                    (!isWorkingToday || task.lastCompletedDate == todayIso)
            }
        }
        else -> 0
    }

    val pendingTasks: StateFlow<List<TaskItem>> = combine(
        tasksUiState,
        publicHolidays
    ) { state, holidays ->
        filterPendingForCategory(state, holidays, TaskCategory.OFFICE)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList()
    )

    val personalPendingTasks: StateFlow<List<TaskItem>> = combine(
        tasksUiState,
        publicHolidays
    ) { state, holidays ->
        filterPendingForCategory(state, holidays, TaskCategory.PERSONAL)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList()
    )

    val hiddenRepeatTasksCount: StateFlow<Int> = combine(
        tasksUiState,
        publicHolidays
    ) { state, holidays ->
        countHiddenRepeatsForCategory(state, holidays, TaskCategory.OFFICE)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = 0
    )

    val personalHiddenRepeatTasksCount: StateFlow<Int> = combine(
        tasksUiState,
        publicHolidays
    ) { state, holidays ->
        countHiddenRepeatsForCategory(state, holidays, TaskCategory.PERSONAL)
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

    private val _isBackingUpToDrive = MutableStateFlow(false)
    val isBackingUpToDrive: StateFlow<Boolean> = _isBackingUpToDrive.asStateFlow()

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
            val initialPending = TaskSorting.dedupeAndSortPending(
                firstSuccess.data.filter { task ->
                    task.taskStatus == TaskStatus.PENDING &&
                        (!task.isRepeating || (isWorkingToday && task.lastCompletedDate != todayIso))
                }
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

    fun saveDriveWebhookSettings(url: String, secretToken: String) {
        viewModelScope.launch {
            webhookPrefsRepository.saveSettings(url, secretToken)
            _bannerMessage.value = "Google Drive backup settings saved."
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

    suspend fun buildDailyCsvReportNow(): String {
        val allTasks = taskRepository.getAllTasksOnce()
        return driveBackupClient.buildDailyCsvReport(allTasks)
    }

    fun buildSampleUploadTemplateCsv(): String =
        driveBackupClient.buildSampleUploadTemplateCsv()

    private suspend fun backupDailySnapshotIfConfigured(): AuditSyncStatus {
        val settings = webhookSettings.value
        if (!settings.isConfigured) return AuditSyncStatus.LOCAL_ONLY
        val allTasks = taskRepository.getAllTasksOnce()
        return driveBackupClient.syncDailyReportToDrive(allTasks, settings).syncStatus
    }

    fun backupDailyReportToDrive() {
        if (_isBackingUpToDrive.value) return
        viewModelScope.launch {
            val settings = webhookSettings.value
            if (!settings.isConfigured) {
                _bannerMessage.value = "Add your Google Drive Web App URL in Settings first."
                return@launch
            }
            val allTasks = taskRepository.getAllTasksOnce()
            _isBackingUpToDrive.value = true
            try {
                val result = driveBackupClient.syncDailyReportToDrive(allTasks, settings)
                if (result.syncStatus == AuditSyncStatus.SYNCED) {
                    allTasks.filter { it.taskStatus == TaskStatus.COMPLETED }.forEach { task ->
                        taskRepository.updateAuditSyncStatus(task.id, AuditSyncStatus.SYNCED)
                    }
                }
                _bannerMessage.value = result.detailMessage
            } finally {
                _isBackingUpToDrive.value = false
            }
        }
    }

    fun addTaskFromDialog(
        title: String,
        deadlineLabel: String,
        deadlineEpochMs: Long,
        recurrence: TaskRecurrence = TaskRecurrence.SINGLE,
        followUpNote: String? = null,
        category: TaskCategory = TaskCategory.OFFICE
    ) {
        viewModelScope.launch {
            taskRepository.createTask(
                title = title,
                deadlineLabel = deadlineLabel,
                deadlineEpochMs = deadlineEpochMs,
                recurrence = recurrence,
                followUpNote = followUpNote,
                category = category
            ).onSuccess { outcome ->
                backupDailySnapshotIfConfigured()
                val msg = if (outcome.mergedExisting) {
                    "Updated existing '$title' in ${category.displayLabel} (duplicate prevented)."
                } else {
                    "Added '$title' to ${category.displayLabel} (${recurrence.displayLabel})."
                }
                _bannerMessage.value = msg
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
        category: TaskCategory = TaskCategory.OFFICE,
        onSaved: (Result<String>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = taskRepository.createTask(
                title = title,
                deadlineLabel = deadlineLabel,
                deadlineEpochMs = deadlineEpochMs,
                recurrence = recurrence,
                category = category
            )
            result.onSuccess { outcome ->
                backupDailySnapshotIfConfigured()
                val msg = if (outcome.mergedExisting) {
                    "Updated existing '$title' in ${category.displayLabel} with deadline $deadlineLabel."
                } else {
                    "Added '$title' to ${category.displayLabel} (${recurrence.displayLabel}) with deadline $deadlineLabel."
                }
                _bannerMessage.value = msg
                appendAssistantMessage(msg)
                onSaved(Result.success(outcome.task.id))
            }.onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Could not create task."
                onSaved(Result.failure(err))
            }
        }
    }

    fun importTasksFromExcel(
        drafts: List<ImportedTaskDraft>,
        category: TaskCategory = TaskCategory.OFFICE
    ) {
        if (drafts.isEmpty()) return
        viewModelScope.launch {
            taskRepository.importTasks(drafts, category)
                .onSuccess { outcome ->
                    val driveStatus = backupDailySnapshotIfConfigured()
                    val dupNote = if (outcome.skippedDuplicates > 0) {
                        " (${outcome.skippedDuplicates} duplicate skipped)"
                    } else ""
                    val driveNote = if (driveStatus == AuditSyncStatus.SYNCED) {
                        " · Updated '$DRIVE_FOLDER_NAME' Drive folder"
                    } else ""
                    val msg = "Imported ${outcome.addedTasks.size} ${category.displayLabel}(s)$dupNote$driveNote."
                    _bannerMessage.value = msg
                    appendAssistantMessage(msg)
                }
                .onFailure { err ->
                    _bannerMessage.value = err.localizedMessage ?: "Could not import Excel tasks."
                }
        }
    }

    fun updateTaskTitle(taskId: String, newTitle: String) {
        viewModelScope.launch {
            val clean = newTitle.trim()
            if (clean.isEmpty()) return@launch
            taskRepository.updateTaskTitle(taskId = taskId, newTitle = clean)
                .onSuccess {
                    backupDailySnapshotIfConfigured()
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
        newRecurrence: TaskRecurrence,
        newCategory: TaskCategory = task.taskCategory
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
                recurrence = newRecurrence,
                category = newCategory
            ).onSuccess {
                backupDailySnapshotIfConfigured()
                val movedMsg = if (newCategory != task.taskCategory) {
                    " · Moved to ${newCategory.displayLabel}"
                } else ""
                _bannerMessage.value = "Updated '$cleanTitle' ($finalDeadlineLabel)$movedMsg."
            }.onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Could not update task."
            }
        }
    }

    fun reopenCompletedTask(task: TaskItem) {
        viewModelScope.launch {
            taskRepository.reopenTask(task.id)
                .onSuccess {
                    backupDailySnapshotIfConfigured()
                    _bannerMessage.value = "Restored '${task.title}' to ${task.taskCategory.displayLabel}."
                }
                .onFailure { err ->
                    _bannerMessage.value = err.localizedMessage ?: "Could not restore task."
                }
        }
    }

    fun confirmCompleteTask(
        task: TaskItem,
        followUpNote: String? = null,
        speakReplyAfter: Boolean = false
    ) {
        viewModelScope.launch {
            val initialSync = if (webhookSettings.value.isConfigured) AuditSyncStatus.NONE else AuditSyncStatus.LOCAL_ONLY
            val result = if (task.isRepeating) {
                taskRepository.markRepeatTaskCompletedForDate(
                    task = task,
                    completedDateIso = WorkingDayCalendar.toIsoDate(),
                    auditSyncStatus = initialSync,
                    followUpNote = followUpNote
                )
            } else {
                taskRepository.markTaskCompleted(
                    taskId = task.id,
                    auditSyncStatus = initialSync,
                    followUpNote = followUpNote
                )
            }
            result.onSuccess {
                val driveStatus = backupDailySnapshotIfConfigured()
                if (!task.isRepeating && webhookSettings.value.isConfigured) {
                    taskRepository.updateAuditSyncStatus(task.id, driveStatus)
                }
                _pendingConfirmation.value = null
                val nextMsg = if (task.isRepeating) {
                    " It will reappear on ${nextWorkingDayLabel.value}."
                } else ""
                val driveMsg = if (driveStatus == AuditSyncStatus.SYNCED) {
                    " & updated Google Drive ($DRIVE_FOLDER_NAME)."
                } else "."
                val confirmMsg = "Done! Logged '${task.title}' to Audit$driveMsg$nextMsg"
                _bannerMessage.value = confirmMsg
                appendAssistantMessage(confirmMsg, speakReplyAfter = speakReplyAfter)
            }.onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Could not complete task."
            }
        }
    }

    fun retryDriveBackupForAudit(task: TaskItem) {
        viewModelScope.launch {
            val settings = webhookSettings.value
            if (!settings.isConfigured) {
                _bannerMessage.value = "Add your Google Drive Web App URL in Settings first."
                return@launch
            }
            val allTasks = taskRepository.getAllTasksOnce()
            val result = driveBackupClient.syncDailyReportToDrive(allTasks, settings)
            taskRepository.updateAuditSyncStatus(task.id, result.syncStatus)
            _bannerMessage.value = result.detailMessage
        }
    }

    fun deleteTask(taskId: String) {
        viewModelScope.launch {
            taskRepository.deleteTask(taskId).onSuccess {
                backupDailySnapshotIfConfigured()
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
                    ).onSuccess {
                        backupDailySnapshotIfConfigured()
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
                            text = "Confirm completing '${matchedTask.title}' to move it to Audit History?",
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
                        backupDailySnapshotIfConfigured()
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
                            backupDailySnapshotIfConfigured()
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

    fun buildPendingBriefingText(category: TaskCategory = TaskCategory.OFFICE): String {
        val list = if (category == TaskCategory.PERSONAL) personalPendingTasks.value else pendingTasks.value
        return buildDefaultBriefingText(list, category)
    }

    private fun buildDefaultBriefingText(
        pending: List<TaskItem>,
        category: TaskCategory = TaskCategory.OFFICE
    ): String {
        if (pending.isEmpty()) {
            return "No pending ${category.displayLabel.lowercase()}s right now."
        }
        val count = pending.size
        val noun = if (count == 1) "task" else "tasks"
        val items = pending.mapIndexed { idx, task ->
            "${idx + 1}. ${task.title} (${task.deadlineLabel})"
        }.joinToString(", ")
        return "You have $count pending ${category.tabLabel} $noun not yet completed: $items."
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
