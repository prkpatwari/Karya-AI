package com.example.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.TaskItem
import com.example.util.DeadlineBucket
import com.example.util.TaskSorting

private val ExcelHeaderGreen = Color(0xFF166534)
private val ExcelRowAlt = Color(0xFFF3F6F4)
private val ExcelGridBorder = Color(0xFFCBD5E1)
private val ExcelOverdueRed = Color(0xFFB91C1C)
private val ExcelTodayAmber = Color(0xFFB45309)
private val ExcelUpcomingIndigo = Color(0xFF3730A3)

/**
 * Full-screen, read-only, non-interactive sequential task list styled like a plain Excel sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlainTaskListScreen(
    tasks: List<TaskItem>,
    sheetTitle: String = "Task List",
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val nowMs = System.currentTimeMillis()
    val sortedTasks = TaskSorting.dedupeAndSortPending(tasks, nowMs)
    val overdueCount = sortedTasks.count { TaskSorting.bucketFor(it.deadlineEpochMs, nowMs) == DeadlineBucket.OVERDUE }
    val todayCount = sortedTasks.count { TaskSorting.bucketFor(it.deadlineEpochMs, nowMs) == DeadlineBucket.TODAY }
    val upcomingCount = sortedTasks.size - overdueCount - todayCount

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = Color.White,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = ExcelHeaderGreen,
                        titleContentColor = Color.White,
                        navigationIconContentColor = Color.White,
                        actionIconContentColor = Color.White
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("close_plain_list_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back"
                            )
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = sheetTitle,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${sortedTasks.size} tasks · Plain sheet view",
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    },
                    actions = {
                        if (sortedTasks.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    val body = buildString {
                                        appendLine("$sheetTitle (${sortedTasks.size})")
                                        appendLine()
                                        sortedTasks.forEachIndexed { idx, task ->
                                            val bucket = TaskSorting.bucketFor(task.deadlineEpochMs, nowMs).label
                                            val type = if (task.isRepeating) "Repeat" else "Single"
                                            append("${idx + 1}. ${task.title} — ${task.deadlineLabel} [$bucket | $type]")
                                            if (task.followUpNote.isNotBlank()) {
                                                append(" (${task.followUpNote})")
                                            }
                                            appendLine()
                                        }
                                    }.trim()
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, sheetTitle)
                                        putExtra(Intent.EXTRA_TEXT, body)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Share $sheetTitle"))
                                },
                                modifier = Modifier.testTag("share_plain_list_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = "Share task list"
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                Surface(
                    color = Color(0xFFF1F5F9),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        HorizontalDivider(thickness = 1.dp, color = ExcelGridBorder)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Total: ${sortedTasks.size}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF0F172A)
                            )
                            Text(
                                text = "Overdue: $overdueCount  |  Today: $todayCount  |  Upcoming: $upcomingCount",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFF334155)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            if (sortedTasks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .background(Color.White),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No pending tasks to display.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF475569)
                    )
                }
            } else {
                val horizontalScroll = rememberScrollState()
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .background(Color.White)
                        .testTag("plain_task_list_sheet")
                ) {
                    val serialCol = 42.dp
                    val deadlineCol = 132.dp
                    val statusCol = 88.dp
                    val typeCol = 72.dp
                    val noteCol = 160.dp
                    val fixedWithoutTask = serialCol + deadlineCol + statusCol + typeCol + noteCol
                    val taskCol = if (maxWidth > fixedWithoutTask + 210.dp) {
                        maxWidth - fixedWithoutTask
                    } else {
                        210.dp
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .horizontalScroll(horizontalScroll)
                    ) {
                        // Excel-style column header row
                        ExcelHeaderRow(
                            serialCol = serialCol,
                            taskCol = taskCol,
                            deadlineCol = deadlineCol,
                            statusCol = statusCol,
                            typeCol = typeCol,
                            noteCol = noteCol
                        )

                        // Sequential read-only task rows
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxHeight()
                                .border(0.5.dp, ExcelGridBorder)
                        ) {
                            itemsIndexed(
                                items = sortedTasks,
                                key = { _, task -> task.id }
                            ) { index, task ->
                                val bucket = TaskSorting.bucketFor(task.deadlineEpochMs, nowMs)
                                ExcelDataRow(
                                    serialNumber = index + 1,
                                    task = task,
                                    bucket = bucket,
                                    isEvenRow = index % 2 == 1,
                                    serialCol = serialCol,
                                    taskCol = taskCol,
                                    deadlineCol = deadlineCol,
                                    statusCol = statusCol,
                                    typeCol = typeCol,
                                    noteCol = noteCol
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExcelHeaderRow(
    serialCol: Dp,
    taskCol: Dp,
    deadlineCol: Dp,
    statusCol: Dp,
    typeCol: Dp,
    noteCol: Dp
) {
    Row(
        modifier = Modifier
            .height(36.dp)
            .background(Color(0xFFE2E8F0))
            .border(0.5.dp, ExcelGridBorder),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ExcelHeaderCell("#", serialCol, TextAlign.Center)
        VerticalDivider(color = ExcelGridBorder, thickness = 0.8.dp)
        ExcelHeaderCell("Task Name", taskCol, TextAlign.Start)
        VerticalDivider(color = ExcelGridBorder, thickness = 0.8.dp)
        ExcelHeaderCell("Deadline", deadlineCol, TextAlign.Start)
        VerticalDivider(color = ExcelGridBorder, thickness = 0.8.dp)
        ExcelHeaderCell("Status", statusCol, TextAlign.Center)
        VerticalDivider(color = ExcelGridBorder, thickness = 0.8.dp)
        ExcelHeaderCell("Type", typeCol, TextAlign.Center)
        VerticalDivider(color = ExcelGridBorder, thickness = 0.8.dp)
        ExcelHeaderCell("Note", noteCol, TextAlign.Start)
    }
}

@Composable
private fun ExcelHeaderCell(
    text: String,
    width: Dp,
    textAlign: TextAlign
) {
    Text(
        text = text,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        color = Color(0xFF0F172A),
        textAlign = textAlign,
        maxLines = 1,
        modifier = Modifier
            .width(width)
            .padding(horizontal = 8.dp)
    )
}

@Composable
private fun ExcelDataRow(
    serialNumber: Int,
    task: TaskItem,
    bucket: DeadlineBucket,
    isEvenRow: Boolean,
    serialCol: Dp,
    taskCol: Dp,
    deadlineCol: Dp,
    statusCol: Dp,
    typeCol: Dp,
    noteCol: Dp
) {
    val rowBg = if (isEvenRow) ExcelRowAlt else Color.White
    val statusColor = when (bucket) {
        DeadlineBucket.OVERDUE -> ExcelOverdueRed
        DeadlineBucket.TODAY -> ExcelTodayAmber
        DeadlineBucket.UPCOMING -> ExcelUpcomingIndigo
    }

    Column {
        Row(
            modifier = Modifier
                .height(IntrinsicSize.Min)
                .background(rowBg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = serialNumber.toString(),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF475569),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .width(serialCol)
                    .padding(horizontal = 4.dp, vertical = 9.dp)
            )
            VerticalDivider(color = ExcelGridBorder, thickness = 0.8.dp, modifier = Modifier.fillMaxHeight())
            AnimatedTaskNameText(
                text = task.title,
                bucket = bucket,
                baseColor = if (bucket == DeadlineBucket.OVERDUE) ExcelOverdueRed else Color(0xFF0F172A),
                fontSize = 13.sp,
                modifier = Modifier
                    .width(taskCol)
                    .padding(horizontal = 8.dp, vertical = 9.dp)
            )
            VerticalDivider(color = ExcelGridBorder, thickness = 0.8.dp, modifier = Modifier.fillMaxHeight())
            Text(
                text = task.deadlineLabel,
                fontSize = 12.sp,
                color = Color(0xFF1E293B),
                modifier = Modifier
                    .width(deadlineCol)
                    .padding(horizontal = 8.dp, vertical = 9.dp)
            )
            VerticalDivider(color = ExcelGridBorder, thickness = 0.8.dp, modifier = Modifier.fillMaxHeight())
            Text(
                text = bucket.label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = statusColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier
                    .width(statusCol)
                    .padding(horizontal = 6.dp, vertical = 9.dp)
            )
            VerticalDivider(color = ExcelGridBorder, thickness = 0.8.dp, modifier = Modifier.fillMaxHeight())
            Text(
                text = if (task.isRepeating) "Repeat" else "Single",
                fontSize = 12.sp,
                color = Color(0xFF334155),
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier
                    .width(typeCol)
                    .padding(horizontal = 6.dp, vertical = 9.dp)
            )
            VerticalDivider(color = ExcelGridBorder, thickness = 0.8.dp, modifier = Modifier.fillMaxHeight())
            Text(
                text = task.followUpNote,
                fontSize = 12.sp,
                color = Color(0xFF475569),
                modifier = Modifier
                    .width(noteCol)
                    .padding(horizontal = 8.dp, vertical = 9.dp)
            )
        }
        HorizontalDivider(color = ExcelGridBorder, thickness = 0.8.dp)
    }
}
