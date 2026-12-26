package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.TableRows
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.TaskItem
import com.example.model.UiState
import com.example.util.DeadlineBucket
import com.example.util.TaskSorting

// Eye-catchy high-contrast accent palette for compact action pills & urgency chips
private val ColorIndigo = Color(0xFF4338CA)
private val ColorTeal = Color(0xFF0D9488)
private val ColorViolet = Color(0xFF7C3AED)
private val ColorEmerald = Color(0xFF059669)
private val ColorForestGreen = Color(0xFF15803D)
private val ColorAmber = Color(0xFFD97706)
private val ColorCrimson = Color(0xFFDC2626)
private val ColorCrimsonBg = Color(0xFFFEE2E2)
private val ColorAmberBg = Color(0xFFFEF3C7)
private val ColorIndigoBg = Color(0xFFEEF2FF)
private val ColorEmeraldBg = Color(0xFFD1FAE5)

@Composable
fun RunningTab(
    tasksState: UiState<List<TaskItem>>,
    pendingTasks: List<TaskItem>,
    todayNonWorkingReason: String?,
    nextWorkingDayLabel: String,
    hiddenRepeatTasksCount: Int,
    isSpeaking: Boolean,
    sectionTitle: String = "Office Tasks",
    headerTintColor: Color = ColorIndigoBg,
    onAddTaskClick: () -> Unit,
    onUploadExcelClick: () -> Unit,
    onOpenPlainListClick: () -> Unit,
    onReadAloudPending: () -> Unit,
    onStopSpeaking: () -> Unit,
    onRequestComplete: (TaskItem) -> Unit,
    onEditTaskName: (TaskItem) -> Unit,
    onDeleteTask: (TaskItem) -> Unit,
    modifier: Modifier = Modifier
) {
    RunningTasksColumn(
        tasksState = tasksState,
        pendingTasks = pendingTasks,
        todayNonWorkingReason = todayNonWorkingReason,
        nextWorkingDayLabel = nextWorkingDayLabel,
        hiddenRepeatTasksCount = hiddenRepeatTasksCount,
        isSpeaking = isSpeaking,
        sectionTitle = sectionTitle,
        headerTintColor = headerTintColor,
        onAddTaskClick = onAddTaskClick,
        onUploadExcelClick = onUploadExcelClick,
        onOpenPlainListClick = onOpenPlainListClick,
        onReadAloudPending = onReadAloudPending,
        onStopSpeaking = onStopSpeaking,
        onRequestComplete = onRequestComplete,
        onEditTaskName = onEditTaskName,
        onDeleteTask = onDeleteTask,
        modifier = modifier.fillMaxSize()
    )
}

@Composable
private fun RunningTasksColumn(
    tasksState: UiState<List<TaskItem>>,
    pendingTasks: List<TaskItem>,
    todayNonWorkingReason: String?,
    nextWorkingDayLabel: String,
    hiddenRepeatTasksCount: Int,
    isSpeaking: Boolean,
    sectionTitle: String,
    headerTintColor: Color,
    onAddTaskClick: () -> Unit,
    onUploadExcelClick: () -> Unit,
    onOpenPlainListClick: () -> Unit,
    onReadAloudPending: () -> Unit,
    onStopSpeaking: () -> Unit,
    onRequestComplete: (TaskItem) -> Unit,
    onEditTaskName: (TaskItem) -> Unit,
    onDeleteTask: (TaskItem) -> Unit,
    modifier: Modifier = Modifier
) {
    when (tasksState) {
        is UiState.Loading -> {
            Box(modifier = modifier, contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        }

        is UiState.Error -> {
            Box(
                modifier = modifier.padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Unable to load tasks",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = tasksState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
        }

        is UiState.Success -> {
            val nowMs = System.currentTimeMillis()
            var searchQuery by rememberSaveable(sectionTitle) { mutableStateOf("") }
            var selectedFilter by rememberSaveable(sectionTitle) { mutableStateOf("ALL") }

            val allOverdueCount = pendingTasks.count { TaskSorting.bucketFor(it.deadlineEpochMs, nowMs) == DeadlineBucket.OVERDUE }
            val allTodayCount = pendingTasks.count { TaskSorting.bucketFor(it.deadlineEpochMs, nowMs) == DeadlineBucket.TODAY }
            val allUpcomingCount = pendingTasks.count { TaskSorting.bucketFor(it.deadlineEpochMs, nowMs) == DeadlineBucket.UPCOMING }
            val allRepeatCount = pendingTasks.count { it.isRepeating }

            val filteredTasks = remember(pendingTasks, searchQuery, selectedFilter) {
                val q = searchQuery.trim().lowercase()
                pendingTasks.filter { task ->
                    val matchesQuery = q.isEmpty() ||
                        task.title.lowercase().contains(q) ||
                        task.followUpNote.lowercase().contains(q) ||
                        task.deadlineLabel.lowercase().contains(q)
                    val bucket = TaskSorting.bucketFor(task.deadlineEpochMs, nowMs)
                    val matchesFilter = when (selectedFilter) {
                        "OVERDUE" -> bucket == DeadlineBucket.OVERDUE
                        "TODAY" -> bucket == DeadlineBucket.TODAY
                        "UPCOMING" -> bucket == DeadlineBucket.UPCOMING
                        "REPEAT" -> task.isRepeating
                        else -> true
                    }
                    matchesQuery && matchesFilter
                }
            }

            val overdueTasks = filteredTasks.filter { TaskSorting.bucketFor(it.deadlineEpochMs, nowMs) == DeadlineBucket.OVERDUE }
            val todayTasks = filteredTasks.filter { TaskSorting.bucketFor(it.deadlineEpochMs, nowMs) == DeadlineBucket.TODAY }
            val upcomingTasks = filteredTasks.filter { TaskSorting.bucketFor(it.deadlineEpochMs, nowMs) == DeadlineBucket.UPCOMING }

            LazyColumn(
                modifier = modifier,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "running_header") {
                    RunningBriefingHeader(
                        sectionTitle = sectionTitle,
                        headerTintColor = headerTintColor,
                        pendingCount = pendingTasks.size,
                        overdueCount = allOverdueCount,
                        isSpeaking = isSpeaking,
                        onAddTaskClick = onAddTaskClick,
                        onUploadExcelClick = onUploadExcelClick,
                        onOpenPlainListClick = onOpenPlainListClick,
                        onReadAloud = onReadAloudPending,
                        onStopSpeaking = onStopSpeaking
                    )
                }

                if (todayNonWorkingReason != null || hiddenRepeatTasksCount > 0) {
                    item(key = "working_day_banner") {
                        WorkingDayNoticeBanner(
                            nonWorkingReason = todayNonWorkingReason,
                            nextWorkingDayLabel = nextWorkingDayLabel,
                            hiddenRepeatCount = hiddenRepeatTasksCount
                        )
                    }
                }

                if (pendingTasks.isNotEmpty()) {
                    item(key = "search_and_filters") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = {
                                    Text(
                                        text = "Search ${sectionTitle.lowercase()}...",
                                        fontSize = 13.sp
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = "Search tasks",
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Clear search",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("task_search_input")
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = selectedFilter == "ALL",
                                    onClick = { selectedFilter = "ALL" },
                                    label = { Text("All (${pendingTasks.size})", fontSize = 11.sp) },
                                    modifier = Modifier.testTag("filter_chip_all")
                                )
                                FilterChip(
                                    selected = selectedFilter == "OVERDUE",
                                    onClick = { selectedFilter = "OVERDUE" },
                                    label = { Text("Overdue ($allOverdueCount)", fontSize = 11.sp) },
                                    modifier = Modifier.testTag("filter_chip_overdue")
                                )
                                FilterChip(
                                    selected = selectedFilter == "TODAY",
                                    onClick = { selectedFilter = "TODAY" },
                                    label = { Text("Today ($allTodayCount)", fontSize = 11.sp) },
                                    modifier = Modifier.testTag("filter_chip_today")
                                )
                                FilterChip(
                                    selected = selectedFilter == "UPCOMING",
                                    onClick = { selectedFilter = "UPCOMING" },
                                    label = { Text("Next ($allUpcomingCount)", fontSize = 11.sp) },
                                    modifier = Modifier.testTag("filter_chip_upcoming")
                                )
                                FilterChip(
                                    selected = selectedFilter == "REPEAT",
                                    onClick = { selectedFilter = "REPEAT" },
                                    label = { Text("Repeat ($allRepeatCount)", fontSize = 11.sp) },
                                    modifier = Modifier.testTag("filter_chip_repeat")
                                )
                            }
                        }
                    }
                }

                if (pendingTasks.isEmpty()) {
                    item(key = "empty_running") {
                        EmptyRunningCard(
                            sectionTitle = sectionTitle,
                            onAddTaskClick = onAddTaskClick,
                            onUploadExcelClick = onUploadExcelClick
                        )
                    }
                } else if (filteredTasks.isEmpty()) {
                    item(key = "empty_filtered") {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "No matching tasks found.",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                ColorfulCompactPillButton(
                                    label = "Clear Filters",
                                    icon = Icons.Default.Close,
                                    backgroundColor = ColorIndigo,
                                    contentColor = Color.White,
                                    onClick = {
                                        searchQuery = ""
                                        selectedFilter = "ALL"
                                    }
                                )
                            }
                        }
                    }
                } else {
                    if (overdueTasks.isNotEmpty()) {
                        item(key = "section_overdue") {
                            TaskSectionLabel(
                                label = "OVERDUE (${overdueTasks.size})",
                                accentColor = ColorCrimson,
                                bgColor = ColorCrimsonBg
                            )
                        }
                        items(items = overdueTasks, key = { it.id }) { task ->
                            RunningTaskCard(
                                task = task,
                                bucket = DeadlineBucket.OVERDUE,
                                onCompleteClick = { onRequestComplete(task) },
                                onEditNameClick = { onEditTaskName(task) },
                                onDeleteClick = { onDeleteTask(task) }
                            )
                        }
                    }

                    if (todayTasks.isNotEmpty()) {
                        item(key = "section_today") {
                            TaskSectionLabel(
                                label = "TODAY (${todayTasks.size})",
                                accentColor = ColorAmber,
                                bgColor = ColorAmberBg
                            )
                        }
                        items(items = todayTasks, key = { it.id }) { task ->
                            RunningTaskCard(
                                task = task,
                                bucket = DeadlineBucket.TODAY,
                                onCompleteClick = { onRequestComplete(task) },
                                onEditNameClick = { onEditTaskName(task) },
                                onDeleteClick = { onDeleteTask(task) }
                            )
                        }
                    }

                    if (upcomingTasks.isNotEmpty()) {
                        item(key = "section_upcoming") {
                            TaskSectionLabel(
                                label = "UPCOMING (${upcomingTasks.size})",
                                accentColor = ColorIndigo,
                                bgColor = ColorIndigoBg
                            )
                        }
                        items(items = upcomingTasks, key = { it.id }) { task ->
                            RunningTaskCard(
                                task = task,
                                bucket = DeadlineBucket.UPCOMING,
                                onCompleteClick = { onRequestComplete(task) },
                                onEditNameClick = { onEditTaskName(task) },
                                onDeleteClick = { onDeleteTask(task) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskSectionLabel(
    label: String,
    accentColor: Color,
    bgColor: Color
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bgColor
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = accentColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun WorkingDayNoticeBanner(
    nonWorkingReason: String?,
    nextWorkingDayLabel: String,
    hiddenRepeatCount: Int
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("working_day_notice_banner")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.EventBusy,
                contentDescription = null,
                tint = ColorEmerald,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (nonWorkingReason != null) "Today: $nonWorkingReason" else "$hiddenRepeatCount repeat task(s) done today",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    text = if (nonWorkingReason != null) {
                        "Repeat tasks pause today & reappear on $nextWorkingDayLabel."
                    } else {
                        "Will reappear on next working day ($nextWorkingDayLabel)."
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                )
            }
        }
    }
}

@Composable
private fun RunningBriefingHeader(
    sectionTitle: String,
    headerTintColor: Color,
    pendingCount: Int,
    overdueCount: Int,
    isSpeaking: Boolean,
    onAddTaskClick: () -> Unit,
    onUploadExcelClick: () -> Unit,
    onOpenPlainListClick: () -> Unit,
    onReadAloud: () -> Unit,
    onStopSpeaking: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            headerTintColor,
                            MaterialTheme.colorScheme.surface
                        )
                    )
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "$sectionTitle ($pendingCount)",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (overdueCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ColorCrimsonBg
                    ) {
                        Text(
                            text = "$overdueCount Overdue",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = ColorCrimson,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                } else {
                    Text(
                        text = "Sorted: Overdue → Today → Next",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ColorfulCompactPillButton(
                    label = "Add",
                    icon = Icons.Default.Add,
                    backgroundColor = ColorIndigo,
                    contentColor = Color.White,
                    onClick = onAddTaskClick,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("add_task_button")
                )
                ColorfulCompactPillButton(
                    label = if (isSpeaking) "Stop" else "Read",
                    icon = if (isSpeaking) Icons.Default.StopCircle else Icons.AutoMirrored.Filled.VolumeUp,
                    backgroundColor = if (isSpeaking) ColorAmber else ColorTeal,
                    contentColor = Color.White,
                    onClick = if (isSpeaking) onStopSpeaking else onReadAloud,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("read_aloud_pending_button")
                )
                ColorfulCompactPillButton(
                    label = "Excel",
                    icon = Icons.Default.UploadFile,
                    backgroundColor = ColorViolet,
                    contentColor = Color.White,
                    onClick = onUploadExcelClick,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("upload_excel_button")
                )
                ColorfulCompactPillButton(
                    label = "List",
                    icon = Icons.Default.TableRows,
                    backgroundColor = ColorForestGreen,
                    contentColor = Color.White,
                    onClick = onOpenPlainListClick,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("open_plain_list_button")
                )
            }
        }
    }
}

@Composable
private fun ColorfulCompactPillButton(
    label: String,
    icon: ImageVector,
    backgroundColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(backgroundColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = contentColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun RunningTaskCard(
    task: TaskItem,
    bucket: DeadlineBucket,
    onCompleteClick: () -> Unit,
    onEditNameClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val (borderColor, badgeBg, badgeFg) = when (bucket) {
        DeadlineBucket.OVERDUE -> Triple(ColorCrimson.copy(alpha = 0.55f), ColorCrimsonBg, ColorCrimson)
        DeadlineBucket.TODAY -> Triple(ColorAmber.copy(alpha = 0.45f), ColorAmberBg, ColorAmber)
        DeadlineBucket.UPCOMING -> Triple(MaterialTheme.colorScheme.outline, ColorIndigoBg, ColorIndigo)
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .testTag("pending_task_card")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AnimatedTaskNameText(
                        text = task.title,
                        bucket = bucket,
                        baseColor = if (bucket == DeadlineBucket.OVERDUE) ColorCrimson else MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = badgeBg
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Schedule,
                                    contentDescription = null,
                                    tint = badgeFg,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = if (bucket == DeadlineBucket.OVERDUE) {
                                        "OVERDUE · ${task.deadlineLabel}"
                                    } else {
                                        task.deadlineLabel
                                    },
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = badgeFg
                                )
                            }
                        }

                        if (task.isRepeating) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = ColorEmeraldBg
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Repeat,
                                        contentDescription = "Repeating working day task",
                                        tint = ColorEmerald,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Text(
                                        text = "Repeat",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ColorEmerald
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (task.followUpNote.isNotBlank()) {
                    Text(
                        text = "Note: ${task.followUpNote}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }

                CompactActionIconButton(
                    icon = Icons.Default.Edit,
                    contentDescription = "Edit ${task.title}",
                    backgroundColor = ColorAmberBg,
                    iconTint = ColorAmber,
                    onClick = onEditNameClick,
                    modifier = Modifier.testTag("edit_task_name_button")
                )
                CompactActionIconButton(
                    icon = Icons.Default.CheckCircle,
                    contentDescription = "Mark ${task.title} done",
                    backgroundColor = ColorEmeraldBg,
                    iconTint = ColorEmerald,
                    onClick = onCompleteClick,
                    modifier = Modifier.testTag("complete_task_button")
                )
                CompactActionIconButton(
                    icon = Icons.Default.DeleteOutline,
                    contentDescription = "Delete ${task.title}",
                    backgroundColor = ColorCrimsonBg,
                    iconTint = ColorCrimson,
                    onClick = onDeleteClick,
                    modifier = Modifier.testTag("delete_pending_task_button")
                )
            }
        }
    }
}

@Composable
private fun CompactActionIconButton(
    icon: ImageVector,
    contentDescription: String,
    backgroundColor: Color,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(backgroundColor)
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun EmptyRunningCard(
    sectionTitle: String,
    onAddTaskClick: () -> Unit,
    onUploadExcelClick: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.large)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(ColorEmeraldBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.TaskAlt,
                    contentDescription = null,
                    tint = ColorEmerald,
                    modifier = Modifier.size(24.dp)
                )
            }
            Text(
                text = "No pending ${sectionTitle.lowercase()} right now.",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ColorfulCompactPillButton(
                    label = "Add Task",
                    icon = Icons.Default.Add,
                    backgroundColor = ColorIndigo,
                    contentColor = Color.White,
                    onClick = onAddTaskClick
                )
                ColorfulCompactPillButton(
                    label = "Upload Excel",
                    icon = Icons.Default.UploadFile,
                    backgroundColor = ColorViolet,
                    contentColor = Color.White,
                    onClick = onUploadExcelClick
                )
            }
        }
    }
}
