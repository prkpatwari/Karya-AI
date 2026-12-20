package com.example.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ExcelImportResult
import com.example.data.ExcelTaskImporter
import com.example.model.TaskItem
import com.example.voice.TtsSpeaker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class KaryaTab(val label: String) {
    RUNNING("Running"),
    AUDIT("Audit")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KaryaDashboardScreen(
    viewModel: KaryaViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val tasksState by viewModel.tasksUiState.collectAsStateWithLifecycle()
    val pendingTasks by viewModel.pendingTasks.collectAsStateWithLifecycle()
    val completedTasks by viewModel.completedTasks.collectAsStateWithLifecycle()
    val publicHolidays by viewModel.publicHolidays.collectAsStateWithLifecycle()
    val todayNonWorkingReason by viewModel.todayNonWorkingReason.collectAsStateWithLifecycle()
    val nextWorkingDayLabel by viewModel.nextWorkingDayLabel.collectAsStateWithLifecycle()
    val hiddenRepeatCount by viewModel.hiddenRepeatTasksCount.collectAsStateWithLifecycle()
    val isSyncingAll by viewModel.isSyncingAllToCalendar.collectAsStateWithLifecycle()
    val webhookSettings by viewModel.webhookSettings.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val isThinking by viewModel.isAssistantThinking.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()
    val autoSpeakEvent by viewModel.lastSpokenAutoText.collectAsStateWithLifecycle()
    val openVoiceAddEvent by viewModel.openVoiceAddEvent.collectAsStateWithLifecycle()

    val ttsSpeaker = remember(context) { TtsSpeaker(context) }
    val isSpeaking by ttsSpeaker.isSpeaking.collectAsStateWithLifecycle()

    DisposableEffect(ttsSpeaker) {
        onDispose { ttsSpeaker.shutdown() }
    }

    LaunchedEffect(autoSpeakEvent) {
        autoSpeakEvent?.let { (_, text) ->
            ttsSpeaker.speak(text)
            viewModel.clearAutoSpeakEvent()
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(bannerMessage) {
        bannerMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    var selectedTab by rememberSaveable { mutableStateOf(KaryaTab.RUNNING) }
    var showVoiceAddSheet by remember { mutableStateOf(false) }
    var pendingImportResult by remember { mutableStateOf<ExcelImportResult?>(null) }

    val excelPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val parsed = withContext(Dispatchers.IO) {
                    ExcelTaskImporter.importFromUri(context, uri)
                }
                parsed.onSuccess { result ->
                    pendingImportResult = result
                }.onFailure { err ->
                    viewModel.showBanner(err.localizedMessage ?: "Failed to read Excel file.")
                }
            }
        }
    }

    val launchExcelPicker: () -> Unit = {
        excelPickerLauncher.launch(
            arrayOf(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.ms-excel",
                "text/csv",
                "text/comma-separated-values",
                "*/*"
            )
        )
    }

    LaunchedEffect(openVoiceAddEvent) {
        if (openVoiceAddEvent != null) {
            ttsSpeaker.stop()
            showVoiceAddSheet = true
            viewModel.clearOpenVoiceAddEvent()
        }
    }
    var taskToEdit by remember { mutableStateOf<TaskItem?>(null) }
    var taskToConfirmComplete by remember { mutableStateOf<TaskItem?>(null) }
    var showWebhookSheet by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    title = {
                        Column {
                            Text(
                                text = "Karya AI",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = "Standalone Task & Audit",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showWebhookSheet = true },
                            modifier = Modifier.testTag("open_webhook_settings_button")
                        ) {
                            BadgedBox(
                                badge = {
                                    if (webhookSettings.isConfigured) {
                                        Badge(containerColor = MaterialTheme.colorScheme.secondary)
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = "Google Calendar Sync & Holidays Settings",
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        KaryaTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            val count = when (tab) {
                                KaryaTab.RUNNING -> pendingTasks.size
                                KaryaTab.AUDIT -> completedTasks.size
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = { selectedTab = tab },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (count > 0) {
                                                Badge { Text(count.toString()) }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = tabIcon(tab, selected),
                                            contentDescription = tab.label
                                        )
                                    }
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        KaryaTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 920.dp)
                    ) {
                        when (selectedTab) {
                            KaryaTab.RUNNING -> RunningTab(
                                tasksState = tasksState,
                                pendingTasks = pendingTasks,
                                todayNonWorkingReason = todayNonWorkingReason,
                                nextWorkingDayLabel = nextWorkingDayLabel,
                                hiddenRepeatTasksCount = hiddenRepeatCount,
                                isSyncingAll = isSyncingAll,
                                chatMessages = chatMessages,
                                isThinking = isThinking,
                                isSpeaking = isSpeaking,
                                onAddTaskClick = {
                                    ttsSpeaker.stop()
                                    showVoiceAddSheet = true
                                },
                                onUploadExcelClick = launchExcelPicker,
                                onSyncAllCalendarClick = { viewModel.syncAllTasksToCalendar() },
                                onReadAloudPending = {
                                    ttsSpeaker.speak(viewModel.buildPendingBriefingText())
                                },
                                onStopSpeaking = { ttsSpeaker.stop() },
                                onRequestComplete = { task -> taskToConfirmComplete = task },
                                onConfirmCompleteFromChat = { task -> viewModel.confirmCompleteTask(task) },
                                onEditTaskName = { task -> taskToEdit = task },
                                onRequestReschedule = { task -> taskToEdit = task },
                                onRetrySyncTask = { task -> viewModel.retryCalendarAuditSync(task) },
                                onDeleteTask = { task -> viewModel.deleteTask(task.id) },
                                onSendAssistantMessage = { text, speakAfter ->
                                    viewModel.sendChatMessage(text, speakAfter)
                                },
                                onSpeakText = { text -> ttsSpeaker.speak(text) },
                                onShowNotice = { msg -> viewModel.showBanner(msg) }
                            )

                            KaryaTab.AUDIT -> AuditHistoryTab(
                                completedTasks = completedTasks,
                                webhookSettings = webhookSettings,
                                onRetrySync = { task -> viewModel.retryCalendarAuditSync(task) },
                                onOpenWebhookSettings = { showWebhookSheet = true },
                                onDeleteTask = { task -> viewModel.deleteTask(task.id) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showVoiceAddSheet) {
        VoiceAddTaskSheet(
            ttsSpeaker = ttsSpeaker,
            onParseDeadline = { spoken -> viewModel.parseSpokenDeadline(spoken) },
            onSaveTask = { title, deadlineLabel, epochMs, recurrence, onDone ->
                viewModel.addTaskFromVoice(title, deadlineLabel, epochMs, recurrence, onDone)
            },
            onDismiss = { showVoiceAddSheet = false }
        )
    }

    pendingImportResult?.let { importResult ->
        ExcelImportPreviewDialog(
            importResult = importResult,
            onDismiss = { pendingImportResult = null },
            onConfirmImport = {
                viewModel.importTasksFromExcel(importResult.tasks)
                pendingImportResult = null
            }
        )
    }

    taskToEdit?.let { target ->
        EditTaskDialog(
            task = target,
            onDismiss = { taskToEdit = null },
            onConfirmSave = { newTitle, newDeadlineLabel, presetEpochMs, newNote, newRecurrence ->
                taskToEdit = null
                viewModel.updateTaskDetails(
                    task = target,
                    newTitle = newTitle,
                    newDeadlineLabel = newDeadlineLabel,
                    presetDeadlineEpochMs = presetEpochMs,
                    newNote = newNote,
                    newRecurrence = newRecurrence
                )
            }
        )
    }

    taskToConfirmComplete?.let { target ->
        CompleteConfirmationDialog(
            task = target,
            webhookConfigured = webhookSettings.isConfigured,
            nextWorkingDayLabel = nextWorkingDayLabel,
            onDismiss = { taskToConfirmComplete = null },
            onConfirmComplete = {
                taskToConfirmComplete = null
                viewModel.confirmCompleteTask(target)
            }
        )
    }

    if (showWebhookSheet) {
        WebhookSettingsSheet(
            currentSettings = webhookSettings,
            holidays = publicHolidays,
            isSyncingAll = isSyncingAll,
            onDismiss = { showWebhookSheet = false },
            onSave = { url, token ->
                viewModel.saveWebhookSettings(url, token)
            },
            onSyncAllNow = { viewModel.syncAllTasksToCalendar() },
            onAddHoliday = { dateIso, name -> viewModel.addPublicHoliday(dateIso, name) },
            onRemoveHoliday = { dateIso -> viewModel.removePublicHoliday(dateIso) },
            onResetHolidays = { viewModel.resetDefaultHolidays() }
        )
    }
}

private fun tabIcon(tab: KaryaTab, selected: Boolean) = when (tab) {
    KaryaTab.RUNNING -> if (selected) Icons.Filled.Checklist else Icons.Outlined.Checklist
    KaryaTab.AUDIT -> if (selected) Icons.Filled.History else Icons.Outlined.History
}
