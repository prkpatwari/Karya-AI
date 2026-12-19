package com.example.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.WebhookSettings
import com.example.model.TaskItem
import java.util.concurrent.TimeUnit

private data class DeadlinePreset(
    val label: String,
    val hoursFromNow: Long
)

private val DEADLINE_PRESETS = listOf(
    DeadlinePreset("Today, 5:00 PM", 2),
    DeadlinePreset("Today, 7:00 PM", 4),
    DeadlinePreset("Tomorrow, 11:00 AM", 18),
    DeadlinePreset("In 2 Days", 48)
)

@Composable
fun AddTaskDialog(
    onDismiss: () -> Unit,
    onConfirmAdd: (title: String, deadlineLabel: String, deadlineEpochMs: Long, note: String?) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var deadlineLabel by remember { mutableStateOf("Today, 5:00 PM") }
    var selectedHours by remember { mutableLongStateOf(2L) }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Add New Task",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { if (it.length <= 200) title = it },
                    label = { Text("Task Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_task_title_input")
                )
                OutlinedTextField(
                    value = deadlineLabel,
                    onValueChange = { if (it.length <= 120) deadlineLabel = it },
                    label = { Text("Deadline") },
                    singleLine = true,
                    leadingIcon = {
                        Icon(Icons.Default.Schedule, contentDescription = null)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_task_deadline_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DEADLINE_PRESETS.take(2).forEach { preset ->
                        FilterChip(
                            selected = deadlineLabel == preset.label,
                            onClick = {
                                deadlineLabel = preset.label
                                selectedHours = preset.hoursFromNow
                            },
                            label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DEADLINE_PRESETS.drop(2).forEach { preset ->
                        FilterChip(
                            selected = deadlineLabel == preset.label,
                            onClick = {
                                deadlineLabel = preset.label
                                selectedHours = preset.hoursFromNow
                            },
                            label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { if (it.length <= 500) note = it },
                    label = { Text("Follow-up Note (Optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val epoch = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(selectedHours)
                    onConfirmAdd(title.trim(), deadlineLabel.trim(), epoch, note.trim().ifEmpty { null })
                },
                enabled = title.isNotBlank() && deadlineLabel.isNotBlank(),
                modifier = Modifier.testTag("confirm_add_task_button")
            ) {
                Text("Save Task")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun EditTaskDialog(
    task: TaskItem,
    onDismiss: () -> Unit,
    onConfirmSave: (
        newTitle: String,
        newDeadlineLabel: String,
        presetDeadlineEpochMs: Long?,
        newNote: String
    ) -> Unit
) {
    var title by remember(task.id) { mutableStateOf(task.title) }
    var deadlineLabel by remember(task.id) { mutableStateOf(task.deadlineLabel) }
    var presetEpochMs by remember(task.id) { mutableStateOf<Long?>(null) }
    var note by remember(task.id) { mutableStateOf(task.followUpNote) }

    val hasChanges = title.trim() != task.title.trim() ||
        deadlineLabel.trim() != task.deadlineLabel.trim() ||
        note.trim() != task.followUpNote.trim()

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.Edit,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = "Edit Task",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { if (it.length <= 200) title = it },
                    label = { Text("Task Name") },
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_task_name_input")
                )
                OutlinedTextField(
                    value = deadlineLabel,
                    onValueChange = {
                        if (it.length <= 120) {
                            deadlineLabel = it
                            presetEpochMs = null
                        }
                    },
                    label = { Text("Deadline") },
                    placeholder = { Text("e.g., Today, 6:30 PM or Tomorrow, 11 AM") },
                    singleLine = true,
                    leadingIcon = {
                        Icon(Icons.Default.Schedule, contentDescription = null)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_task_deadline_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DEADLINE_PRESETS.take(2).forEach { preset ->
                        FilterChip(
                            selected = deadlineLabel == preset.label,
                            onClick = {
                                deadlineLabel = preset.label
                                presetEpochMs = System.currentTimeMillis() +
                                    TimeUnit.HOURS.toMillis(preset.hoursFromNow)
                            },
                            label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DEADLINE_PRESETS.drop(2).forEach { preset ->
                        FilterChip(
                            selected = deadlineLabel == preset.label,
                            onClick = {
                                deadlineLabel = preset.label
                                presetEpochMs = System.currentTimeMillis() +
                                    TimeUnit.HOURS.toMillis(preset.hoursFromNow)
                            },
                            label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { if (it.length <= 500) note = it },
                    label = { Text("Follow-up Note (Optional)") },
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_task_note_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirmSave(
                        title.trim(),
                        deadlineLabel.trim(),
                        presetEpochMs,
                        note.trim()
                    )
                },
                enabled = title.isNotBlank() && deadlineLabel.isNotBlank() && hasChanges,
                modifier = Modifier.testTag("confirm_edit_task_button")
            ) {
                Text("Save Changes")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun CompleteConfirmationDialog(
    task: TaskItem,
    webhookConfigured: Boolean,
    onDismiss: () -> Unit,
    onConfirmComplete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary
            )
        },
        title = {
            Text(
                text = "Confirm Task Completion",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = task.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "Deadline: ${task.deadlineLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        )
                    }
                }
                Text(
                    text = if (webhookConfigured) {
                        "This will move '${task.title}' to Audit History and log '[COMPLETED] ${task.title}' to your Google Calendar webhook."
                    } else {
                        "This will move '${task.title}' to Audit History. Configure a Calendar Webhook URL in Settings anytime to sync remotely."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmComplete,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ),
                modifier = Modifier.testTag("confirm_complete_task_button")
            ) {
                Text("Mark Completed")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebhookSettingsSheet(
    currentSettings: WebhookSettings,
    onDismiss: () -> Unit,
    onSave: (url: String, secretToken: String) -> Unit
) {
    var webhookUrl by remember(currentSettings) { mutableStateOf(currentSettings.webhookUrl) }
    var secretToken by remember(currentSettings) { mutableStateOf(currentSettings.secretToken) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CalendarMonth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Google Calendar Audit Webhook",
                    style = MaterialTheme.typography.titleLarge
                )
            }

            Text(
                text = "Paste your Google Apps Script Web App URL or n8n Webhook URL. Completed tasks automatically POST an audit payload.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = webhookUrl,
                onValueChange = { webhookUrl = it },
                label = { Text("Webhook / Web App URL") },
                placeholder = { Text("https://script.google.com/macros/s/.../exec") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("webhook_url_input")
            )

            OutlinedTextField(
                value = secretToken,
                onValueChange = { secretToken = it },
                label = { Text("Secret Token") },
                placeholder = { Text("Your webhook secret token") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("webhook_token_input")
            )

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
            ) {
                Text(
                    text = """Payload POST format:
{ "token": "...", "action": "audit_log", "title": "[COMPLETED] ...", "deadline": "...", "completed_at": "..." }""",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp)
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        onSave(webhookUrl, secretToken)
                        onDismiss()
                    },
                    modifier = Modifier.testTag("save_webhook_settings_button")
                ) {
                    Text("Save Settings")
                }
            }
        }
    }
}
