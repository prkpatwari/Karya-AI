package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.ChatMessage
import com.example.model.TaskItem
import com.example.model.UiState
import java.util.concurrent.TimeUnit

@Composable
fun RunningTab(
    tasksState: UiState<List<TaskItem>>,
    pendingTasks: List<TaskItem>,
    chatMessages: List<ChatMessage>,
    isThinking: Boolean,
    isSpeaking: Boolean,
    onAddTaskClick: () -> Unit,
    onReadAloudPending: () -> Unit,
    onStopSpeaking: () -> Unit,
    onRequestComplete: (TaskItem) -> Unit,
    onConfirmCompleteFromChat: (TaskItem) -> Unit,
    onEditTaskName: (TaskItem) -> Unit,
    onRequestReschedule: (TaskItem) -> Unit,
    onDeleteTask: (TaskItem) -> Unit,
    onSendAssistantMessage: (text: String, speakReplyAfter: Boolean) -> Unit,
    onSpeakText: (String) -> Unit,
    onShowNotice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth >= 680.dp

        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                RunningTasksColumn(
                    tasksState = tasksState,
                    pendingTasks = pendingTasks,
                    isSpeaking = isSpeaking,
                    onAddTaskClick = onAddTaskClick,
                    onReadAloudPending = onReadAloudPending,
                    onStopSpeaking = onStopSpeaking,
                    onRequestComplete = onRequestComplete,
                    onEditTaskName = onEditTaskName,
                    onRequestReschedule = onRequestReschedule,
                    onDeleteTask = onDeleteTask,
                    modifier = Modifier
                        .weight(1.1f)
                        .fillMaxHeight()
                )
                AssistantPanel(
                    messages = chatMessages,
                    pendingTasks = pendingTasks,
                    isThinking = isThinking,
                    isSpeaking = isSpeaking,
                    alwaysExpanded = true,
                    onSendMessage = onSendAssistantMessage,
                    onAddTaskClick = onAddTaskClick,
                    onSpeakText = onSpeakText,
                    onStopSpeaking = onStopSpeaking,
                    onConfirmTaskComplete = onConfirmCompleteFromChat,
                    onShowNotice = onShowNotice,
                    modifier = Modifier
                        .weight(0.9f)
                        .align(Alignment.Bottom)
                )
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                RunningTasksColumn(
                    tasksState = tasksState,
                    pendingTasks = pendingTasks,
                    isSpeaking = isSpeaking,
                    onAddTaskClick = onAddTaskClick,
                    onReadAloudPending = onReadAloudPending,
                    onStopSpeaking = onStopSpeaking,
                    onRequestComplete = onRequestComplete,
                    onEditTaskName = onEditTaskName,
                    onRequestReschedule = onRequestReschedule,
                    onDeleteTask = onDeleteTask,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
                AssistantPanel(
                    messages = chatMessages,
                    pendingTasks = pendingTasks,
                    isThinking = isThinking,
                    isSpeaking = isSpeaking,
                    alwaysExpanded = false,
                    onSendMessage = onSendAssistantMessage,
                    onAddTaskClick = onAddTaskClick,
                    onSpeakText = onSpeakText,
                    onStopSpeaking = onStopSpeaking,
                    onConfirmTaskComplete = onConfirmCompleteFromChat,
                    onShowNotice = onShowNotice
                )
            }
        }
    }
}

@Composable
private fun RunningTasksColumn(
    tasksState: UiState<List<TaskItem>>,
    pendingTasks: List<TaskItem>,
    isSpeaking: Boolean,
    onAddTaskClick: () -> Unit,
    onReadAloudPending: () -> Unit,
    onStopSpeaking: () -> Unit,
    onRequestComplete: (TaskItem) -> Unit,
    onEditTaskName: (TaskItem) -> Unit,
    onRequestReschedule: (TaskItem) -> Unit,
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
                            text = "Unable to sync tasks",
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
            LazyColumn(
                modifier = modifier,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "running_header") {
                    RunningBriefingHeader(
                        pendingCount = pendingTasks.size,
                        isSpeaking = isSpeaking,
                        onAddTaskClick = onAddTaskClick,
                        onReadAloud = onReadAloudPending,
                        onStopSpeaking = onStopSpeaking
                    )
                }

                if (pendingTasks.isEmpty()) {
                    item(key = "empty_running") {
                        EmptyRunningCard(onAddTaskClick = onAddTaskClick)
                    }
                } else {
                    items(items = pendingTasks, key = { it.id }) { task ->
                        RunningTaskCard(
                            task = task,
                            onCompleteClick = { onRequestComplete(task) },
                            onEditNameClick = { onEditTaskName(task) },
                            onRescheduleClick = { onRequestReschedule(task) },
                            onDeleteClick = { onDeleteTask(task) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RunningBriefingHeader(
    pendingCount: Int,
    isSpeaking: Boolean,
    onAddTaskClick: () -> Unit,
    onReadAloud: () -> Unit,
    onStopSpeaking: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.large)
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            MaterialTheme.colorScheme.surface
                        )
                    )
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Running Tasks ($pendingCount)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Not completed · sorted by urgency",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onAddTaskClick,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("add_task_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Task", style = MaterialTheme.typography.labelLarge)
                }

                Button(
                    onClick = if (isSpeaking) onStopSpeaking else onReadAloud,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isSpeaking) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("read_aloud_pending_button")
                ) {
                    Icon(
                        imageVector = if (isSpeaking) Icons.Default.StopCircle else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = if (isSpeaking) "Stop reading aloud" else "Read pending tasks aloud",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isSpeaking) "Stop" else "Read Tasks",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun RunningTaskCard(
    task: TaskItem,
    onCompleteClick: () -> Unit,
    onEditNameClick: () -> Unit,
    onRescheduleClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val now = System.currentTimeMillis()
    val millisRemaining = task.deadlineEpochMs - now
    val isOverdueOrImmediate = millisRemaining <= TimeUnit.HOURS.toMillis(3)

    val urgencyBg = if (isOverdueOrImmediate) {
        MaterialTheme.colorScheme.tertiaryContainer
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val urgencyFg = if (isOverdueOrImmediate) {
        MaterialTheme.colorScheme.onTertiaryContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
            .testTag("pending_task_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = urgencyBg
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                                tint = urgencyFg,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = task.deadlineLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = urgencyFg
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.Top) {
                    IconButton(
                        onClick = onEditNameClick,
                        modifier = Modifier.testTag("edit_task_name_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Edit task name for ${task.title}",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onDeleteClick,
                        modifier = Modifier.testTag("delete_pending_task_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Delete ${task.title}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (task.followUpNote.isNotBlank()) {
                Text(
                    text = "Note: ${task.followUpNote}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onRescheduleClick,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("reschedule_task_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.EditCalendar,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Update", style = MaterialTheme.typography.labelLarge)
                }

                Button(
                    onClick = onCompleteClick,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("complete_task_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Done -> Audit", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun EmptyRunningCard(
    onAddTaskClick: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.large)
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.TaskAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(26.dp)
                )
            }
            Text(
                text = "No pending tasks right now.",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            OutlinedButton(
                onClick = onAddTaskClick,
                modifier = Modifier.height(48.dp)
            ) {
                Text("Add a New Task")
            }
        }
    }
}
