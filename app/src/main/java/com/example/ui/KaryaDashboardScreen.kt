package com.example.ui

import android.app.Activity
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.Work
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ExcelImportResult
import com.example.data.ExcelTaskImporter
import com.example.data.WallpaperPreferencesRepository
import com.example.data.WallpaperState
import com.example.model.TaskCategory
import com.example.model.TaskItem
import com.example.util.WorkingDayCalendar
import com.example.voice.TtsSpeaker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class KaryaTab(val label: String) {
    OFFICE("Office"),
    PERSONAL("Personal"),
    AUDIT("Audit")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KaryaDashboardScreen(
    viewModel: KaryaViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()

    val tasksState by viewModel.tasksUiState.collectAsStateWithLifecycle()
    val officePendingTasks by viewModel.pendingTasks.collectAsStateWithLifecycle()
    val personalPendingTasks by viewModel.personalPendingTasks.collectAsStateWithLifecycle()
    val completedTasks by viewModel.completedTasks.collectAsStateWithLifecycle()
    val publicHolidays by viewModel.publicHolidays.collectAsStateWithLifecycle()
    val todayNonWorkingReason by viewModel.todayNonWorkingReason.collectAsStateWithLifecycle()
    val nextWorkingDayLabel by viewModel.nextWorkingDayLabel.collectAsStateWithLifecycle()
    val officeHiddenRepeatCount by viewModel.hiddenRepeatTasksCount.collectAsStateWithLifecycle()
    val personalHiddenRepeatCount by viewModel.personalHiddenRepeatTasksCount.collectAsStateWithLifecycle()
    val isBackingUpDrive by viewModel.isBackingUpToDrive.collectAsStateWithLifecycle()
    val webhookSettings by viewModel.webhookSettings.collectAsStateWithLifecycle()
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

    var selectedTab by rememberSaveable { mutableStateOf(KaryaTab.OFFICE) }
    val activeCategory = when (selectedTab) {
        KaryaTab.PERSONAL -> TaskCategory.PERSONAL
        else -> TaskCategory.OFFICE
    }
    var showVoiceAddSheet by remember { mutableStateOf(false) }
    var showPlainTaskList by rememberSaveable { mutableStateOf(false) }
    var showWallpaperDialog by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }
    var pendingImportResult by remember { mutableStateOf<ExcelImportResult?>(null) }

    val wallpaperRepo = remember(context) { WallpaperPreferencesRepository(context) }
    val wallpaperState by wallpaperRepo.stateFlow.collectAsStateWithLifecycle(
        initialValue = WallpaperState()
    )
    var wallpaperBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(wallpaperState.version) {
        wallpaperBitmap = if (wallpaperState.hasWallpaper) {
            wallpaperRepo.loadWallpaperBitmap()
        } else {
            null
        }
    }

    val wallpaperPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = wallpaperRepo.saveWallpaperFromUri(uri)
                res.onSuccess {
                    viewModel.showBanner("Wallpaper updated.")
                }.onFailure { err ->
                    viewModel.showBanner(err.localizedMessage ?: "Failed to load wallpaper.")
                }
            }
        }
    }

    val onWallpaperActionClick: () -> Unit = {
        if (wallpaperState.hasWallpaper) {
            showWallpaperDialog = true
        } else {
            wallpaperPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }
    }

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

    val csvExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val csv = viewModel.buildDailyCsvReportNow()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(csv.toByteArray(Charsets.UTF_8))
                        }
                    }
                    viewModel.showBanner("Daily Excel/CSV report saved.")
                } catch (e: Exception) {
                    viewModel.showBanner(e.localizedMessage ?: "Failed to save CSV report.")
                }
            }
        }
    }

    val templateCsvExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val template = viewModel.buildSampleUploadTemplateCsv()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(template.toByteArray(Charsets.UTF_8))
                        }
                    }
                    viewModel.showBanner("Sample Excel upload template saved.")
                } catch (e: Exception) {
                    viewModel.showBanner(e.localizedMessage ?: "Failed to save template.")
                }
            }
        }
    }

    val templateCsvExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val template = viewModel.buildSampleUploadTemplateCsv()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(template.toByteArray(Charsets.UTF_8))
                        }
                    }
                    viewModel.showBanner("Sample Excel upload template saved.")
                } catch (e: Exception) {
                    viewModel.showBanner(e.localizedMessage ?: "Failed to save template.")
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
                            modifier = Modifier.testTag("open_drive_settings_button")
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
                                    contentDescription = "Google Drive Backup & Holidays Settings",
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
                                KaryaTab.OFFICE -> officePendingTasks.size
                                KaryaTab.PERSONAL -> personalPendingTasks.size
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
                                label = {
                                    Text(
                                        text = tab.label,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                },
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                            )
                        }
                        NavigationBarItem(
                            selected = false,
                            onClick = onWallpaperActionClick,
                            colors = NavigationBarItemDefaults.colors(
                                unselectedIconColor = Color(0xFF7C3AED),
                                unselectedTextColor = Color(0xFF7C3AED)
                            ),
                            icon = {
                                Icon(
                                    imageVector = Icons.Default.Wallpaper,
                                    contentDescription = "Upload or change wallpaper"
                                )
                            },
                            label = {
                                Text(
                                    text = "Wallpaper",
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            },
                            modifier = Modifier.testTag("bottom_wallpaper_button")
                        )
                        NavigationBarItem(
                            selected = false,
                            onClick = { showExitDialog = true },
                            colors = NavigationBarItemDefaults.colors(
                                unselectedIconColor = Color(0xFFDC2626),
                                unselectedTextColor = Color(0xFFDC2626)
                            ),
                            icon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                    contentDescription = "Exit Karya AI safely"
                                )
                            },
                            label = {
                                Text(
                                    text = "Exit",
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            },
                            modifier = Modifier.testTag("bottom_exit_button")
                        )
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
                        NavigationRailItem(
                            selected = false,
                            onClick = onWallpaperActionClick,
                            icon = {
                                Icon(
                                    imageVector = Icons.Default.Wallpaper,
                                    contentDescription = "Upload or change wallpaper",
                                    tint = Color(0xFF7C3AED)
                                )
                            },
                            label = { Text("Wallpaper", color = Color(0xFF7C3AED)) },
                            modifier = Modifier.testTag("rail_wallpaper_button")
                        )
                        NavigationRailItem(
                            selected = false,
                            onClick = { showExitDialog = true },
                            icon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                    contentDescription = "Exit Karya AI safely",
                                    tint = Color(0xFFDC2626)
                                )
                            },
                            label = { Text("Exit", color = Color(0xFFDC2626)) }
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    wallpaperBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    MaterialTheme.colorScheme.background.copy(
                                        alpha = wallpaperState.scrimAlpha
                                    )
                                )
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 920.dp)
                    ) {
                        when (selectedTab) {
                            KaryaTab.OFFICE -> RunningTab(
                                tasksState = tasksState,
                                pendingTasks = officePendingTasks,
                                todayNonWorkingReason = todayNonWorkingReason,
                                nextWorkingDayLabel = nextWorkingDayLabel,
                                hiddenRepeatTasksCount = officeHiddenRepeatCount,
                                isSpeaking = isSpeaking,
                                sectionTitle = "Office Tasks",
                                headerTintColor = Color(0xFFEEF2FF),
                                onAddTaskClick = {
                                    ttsSpeaker.stop()
                                    showVoiceAddSheet = true
                                },
                                onUploadExcelClick = launchExcelPicker,
                                onOpenPlainListClick = { showPlainTaskList = true },
                                onReadAloudPending = {
                                    ttsSpeaker.speak(viewModel.buildPendingBriefingText(TaskCategory.OFFICE))
                                },
                                onStopSpeaking = { ttsSpeaker.stop() },
                                onRequestComplete = { task -> taskToConfirmComplete = task },
                                onEditTaskName = { task -> taskToEdit = task },
                                onDeleteTask = { task -> viewModel.deleteTask(task.id) }
                            )

                            KaryaTab.PERSONAL -> RunningTab(
                                tasksState = tasksState,
                                pendingTasks = personalPendingTasks,
                                todayNonWorkingReason = todayNonWorkingReason,
                                nextWorkingDayLabel = nextWorkingDayLabel,
                                hiddenRepeatTasksCount = personalHiddenRepeatCount,
                                isSpeaking = isSpeaking,
                                sectionTitle = "Personal Tasks",
                                headerTintColor = Color(0xFFCCFBF1),
                                onAddTaskClick = {
                                    ttsSpeaker.stop()
                                    showVoiceAddSheet = true
                                },
                                onUploadExcelClick = launchExcelPicker,
                                onOpenPlainListClick = { showPlainTaskList = true },
                                onReadAloudPending = {
                                    ttsSpeaker.speak(viewModel.buildPendingBriefingText(TaskCategory.PERSONAL))
                                },
                                onStopSpeaking = { ttsSpeaker.stop() },
                                onRequestComplete = { task -> taskToConfirmComplete = task },
                                onEditTaskName = { task -> taskToEdit = task },
                                onDeleteTask = { task -> viewModel.deleteTask(task.id) }
                            )

                            KaryaTab.AUDIT -> AuditHistoryTab(
                                completedTasks = completedTasks,
                                webhookSettings = webhookSettings,
                                onRetrySync = { task -> viewModel.retryDriveBackupForAudit(task) },
                                onRestoreTask = { task -> viewModel.reopenCompletedTask(task) },
                                onOpenWebhookSettings = { showWebhookSheet = true },
                                onDeleteTask = { task -> viewModel.deleteTask(task.id) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPlainTaskList) {
        val listTasks = if (activeCategory == TaskCategory.PERSONAL) {
            personalPendingTasks
        } else {
            officePendingTasks
        }
        PlainTaskListScreen(
            tasks = listTasks,
            sheetTitle = "${activeCategory.displayLabel} List",
            onClose = { showPlainTaskList = false }
        )
    }

    if (showVoiceAddSheet) {
        VoiceAddTaskSheet(
            ttsSpeaker = ttsSpeaker,
            sheetTitle = "Add ${activeCategory.displayLabel}",
            onParseDeadline = { spoken -> viewModel.parseSpokenDeadline(spoken) },
            onSaveTask = { title, deadlineLabel, epochMs, recurrence, onDone ->
                viewModel.addTaskFromVoice(
                    title = title,
                    deadlineLabel = deadlineLabel,
                    deadlineEpochMs = epochMs,
                    recurrence = recurrence,
                    category = activeCategory,
                    onSaved = onDone
                )
            },
            onDismiss = { showVoiceAddSheet = false }
        )
    }

    pendingImportResult?.let { importResult ->
        ExcelImportPreviewDialog(
            importResult = importResult,
            categoryLabel = activeCategory.displayLabel,
            onDismiss = { pendingImportResult = null },
            onConfirmImport = {
                viewModel.importTasksFromExcel(importResult.tasks, category = activeCategory)
                pendingImportResult = null
            }
        )
    }

    taskToEdit?.let { target ->
        EditTaskDialog(
            task = target,
            onDismiss = { taskToEdit = null },
            onConfirmSave = { newTitle, newDeadlineLabel, presetEpochMs, newNote, newRecurrence, newCategory ->
                taskToEdit = null
                viewModel.updateTaskDetails(
                    task = target,
                    newTitle = newTitle,
                    newDeadlineLabel = newDeadlineLabel,
                    presetDeadlineEpochMs = presetEpochMs,
                    newNote = newNote,
                    newRecurrence = newRecurrence,
                    newCategory = newCategory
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

    if (showWallpaperDialog) {
        WallpaperOptionsDialog(
            scrimAlpha = wallpaperState.scrimAlpha,
            onScrimChange = { alpha ->
                scope.launch { wallpaperRepo.updateScrimAlpha(alpha) }
            },
            onUploadNew = {
                showWallpaperDialog = false
                wallpaperPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onRemoveWallpaper = {
                showWallpaperDialog = false
                scope.launch {
                    wallpaperRepo.clearWallpaper()
                    viewModel.showBanner("Wallpaper removed.")
                }
            },
            onDismiss = { showWallpaperDialog = false }
        )
    }

    if (showExitDialog) {
        ExitConfirmDialog(
            onDismiss = { showExitDialog = false },
            onConfirmExit = {
                showExitDialog = false
                ttsSpeaker.shutdown()
                activity?.finishAndRemoveTask()
            }
        )
    }

    if (showWebhookSheet) {
        WebhookSettingsSheet(
            currentSettings = webhookSettings,
            holidays = publicHolidays,
            isBackingUpDrive = isBackingUpDrive,
            onDismiss = { showWebhookSheet = false },
            onSave = { url, token ->
                viewModel.saveDriveWebhookSettings(url, token)
            },
            onBackupDriveNow = { viewModel.backupDailyReportToDrive() },
            onExportDailyCsv = {
                val dateIso = WorkingDayCalendar.toIsoDate()
                csvExportLauncher.launch("KaryaAI_Tasks_$dateIso.csv")
            },
            onExportSampleTemplate = {
                templateCsvExportLauncher.launch("KaryaAI_Upload_Template.csv")
            },
            onAddHoliday = { dateIso, name -> viewModel.addPublicHoliday(dateIso, name) },
            onRemoveHoliday = { dateIso -> viewModel.removePublicHoliday(dateIso) },
            onResetHolidays = { viewModel.resetDefaultHolidays() }
        )
    }
}

private fun tabIcon(tab: KaryaTab, selected: Boolean) = when (tab) {
    KaryaTab.OFFICE -> if (selected) Icons.Filled.Work else Icons.Outlined.WorkOutline
    KaryaTab.PERSONAL -> if (selected) Icons.Filled.Person else Icons.Outlined.PersonOutline
    KaryaTab.AUDIT -> if (selected) Icons.Filled.History else Icons.Outlined.History
}

@Composable
private fun WallpaperOptionsDialog(
    scrimAlpha: Float,
    onScrimChange: (Float) -> Unit,
    onUploadNew: () -> Unit,
    onRemoveWallpaper: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.Wallpaper,
                contentDescription = null,
                tint = Color(0xFF7C3AED)
            )
        },
        title = { Text("App Wallpaper") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Adjust soft tint so task names stay easy to read.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = scrimAlpha,
                    onValueChange = onScrimChange,
                    valueRange = 0f..0.85f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wallpaper_dim_slider")
                )
                OutlinedButton(
                    onClick = onRemoveWallpaper,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("remove_wallpaper_button")
                ) {
                    Text("Remove Wallpaper", color = Color(0xFFDC2626))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
        confirmButton = {
            Button(
                onClick = onUploadNew,
                modifier = Modifier.testTag("change_wallpaper_button")
            ) {
                Text("Upload New")
            }
        }
    )
}
