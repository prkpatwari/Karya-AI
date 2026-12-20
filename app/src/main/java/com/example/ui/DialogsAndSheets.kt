package com.example.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import com.example.data.ExcelImportResult
import com.example.data.WebhookSettings
import com.example.model.PublicHoliday
import com.example.model.TaskItem
import com.example.model.TaskRecurrence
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
private fun RecurrenceSelectorRow(
    selected: TaskRecurrence,
    onSelected: (TaskRecurrence) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "Task Type",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = selected == TaskRecurrence.SINGLE,
                onClick = { onSelected(TaskRecurrence.SINGLE) },
                label = { Text("Single Task", style = MaterialTheme.typography.labelMedium) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("task_type_single_chip")
            )
            FilterChip(
                selected = selected == TaskRecurrence.REPEAT,
                onClick = { onSelected(TaskRecurrence.REPEAT) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Repeat,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text("Repeat", style = MaterialTheme.typography.labelMedium) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("task_type_repeat_chip")
            )
        }
        if (selected == TaskRecurrence.REPEAT) {
            Text(
                text = "Shows on working days only (skips Sundays, 2nd & 4th Saturdays, and public holidays).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
fun AddTaskDialog(
    onDismiss: () -> Unit,
    onConfirmAdd: (
        title: String,
        deadlineLabel: String,
        deadlineEpochMs: Long,
        recurrence: TaskRecurrence,
        note: String?
    ) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var deadlineLabel by remember { mutableStateOf("Today, 5:00 PM") }
    var selectedHours by remember { mutableLongStateOf(2L) }
    var recurrence by remember { mutableStateOf(TaskRecurrence.SINGLE) }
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
                RecurrenceSelectorRow(
                    selected = recurrence,
                    onSelected = { recurrence = it }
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
                    onConfirmAdd(
                        title.trim(),
                        deadlineLabel.trim(),
                        epoch,
                        recurrence,
                        note.trim().ifEmpty { null }
                    )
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
        newNote: String,
        newRecurrence: TaskRecurrence
    ) -> Unit
) {
    var title by remember(task.id) { mutableStateOf(task.title) }
    var deadlineLabel by remember(task.id) { mutableStateOf(task.deadlineLabel) }
    var presetEpochMs by remember(task.id) { mutableStateOf<Long?>(null) }
    var note by remember(task.id) { mutableStateOf(task.followUpNote) }
    var recurrence by remember(task.id) { mutableStateOf(task.taskRecurrence) }

    val hasChanges = title.trim() != task.title.trim() ||
        deadlineLabel.trim() != task.deadlineLabel.trim() ||
        note.trim() != task.followUpNote.trim() ||
        recurrence != task.taskRecurrence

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
                RecurrenceSelectorRow(
                    selected = recurrence,
                    onSelected = { recurrence = it }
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
                        note.trim(),
                        recurrence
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
fun ExcelImportPreviewDialog(
    importResult: ExcelImportResult,
    onDismiss: () -> Unit,
    onConfirmImport: () -> Unit
) {
    val repeatCount = importResult.tasks.count { it.recurrence == TaskRecurrence.REPEAT }
    val singleCount = importResult.tasks.size - repeatCount

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.UploadFile,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = "Import Excel Tasks",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${importResult.fileName}: Found ${importResult.tasks.size} task(s) ($singleCount single, $repeatCount repeat). Your existing tasks will stay in the list.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (importResult.skippedRows > 0) {
                    Text(
                        text = "${importResult.skippedRows} empty row(s) skipped.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(importResult.tasks) { draft ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = draft.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${draft.deadlineLabel} · ${draft.recurrence.displayLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmImport,
                modifier = Modifier.testTag("confirm_excel_import_button")
            ) {
                Text("Add ${importResult.tasks.size} Tasks")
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
    nextWorkingDayLabel: String,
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
                            text = "Deadline: ${task.deadlineLabel} · ${task.taskRecurrence.displayLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        )
                    }
                }
                Text(
                    text = buildString {
                        if (task.isRepeating) {
                            append("This will log today's completion in Audit History and hide this repeating task until the next working day ($nextWorkingDayLabel).")
                        } else {
                            append("This will move '${task.title}' to Audit History.")
                        }
                        if (webhookConfigured) {
                            append(" Google Calendar will also be updated.")
                        } else {
                            append(" Configure a Calendar Webhook URL in Settings anytime to sync with Google Calendar.")
                        }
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
    holidays: List<PublicHoliday>,
    isSyncingAll: Boolean,
    onDismiss: () -> Unit,
    onSave: (url: String, secretToken: String) -> Unit,
    onSyncAllNow: () -> Unit,
    onAddHoliday: (dateIso: String, name: String) -> Unit,
    onRemoveHoliday: (dateIso: String) -> Unit,
    onResetHolidays: () -> Unit
) {
    var webhookUrl by remember(currentSettings) { mutableStateOf(currentSettings.webhookUrl) }
    var secretToken by remember(currentSettings) { mutableStateOf(currentSettings.secretToken) }
    var newHolidayDate by remember { mutableStateOf("") }
    var newHolidayName by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                    text = "Google Calendar Sync & Holidays",
                    style = MaterialTheme.typography.titleLarge
                )
            }

            Text(
                text = "Paste your Google Apps Script Web App URL or n8n Webhook URL. Every task added, uploaded from Excel, updated, deleted, or completed syncs automatically.",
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onSyncAllNow,
                    enabled = !isSyncingAll,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("sync_all_calendar_button")
                ) {
                    if (isSyncingAll) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sync All Now")
                }

                Button(
                    onClick = {
                        onSave(webhookUrl, secretToken)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("save_webhook_settings_button")
                ) {
                    Text("Save URL")
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
            ) {
                Text(
                    text = "Webhook actions: task_created, task_updated, task_deleted, audit_log, bulk_sync\nIncludes: task_id, title, deadline, deadline_iso, recurrence (single/repeat), status, note.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(10.dp)
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.EventBusy,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Public Holidays (${holidays.size})",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                TextButton(
                    onClick = onResetHolidays,
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Reset Defaults")
                }
            }

            Text(
                text = "Repeating tasks are automatically hidden on Sundays, 2nd & 4th Saturdays, and the public holidays below, and reappear on the next working day.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = newHolidayDate,
                    onValueChange = { if (it.length <= 10) newHolidayDate = it },
                    label = { Text("YYYY-MM-DD") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = newHolidayName,
                    onValueChange = { if (it.length <= 50) newHolidayName = it },
                    label = { Text("Holiday Name") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        onAddHoliday(newHolidayDate, newHolidayName)
                        if (newHolidayDate.matches(Regex("""\d{4}-\d{2}-\d{2}"""))) {
                            newHolidayDate = ""
                            newHolidayName = ""
                        }
                    },
                    modifier = Modifier.testTag("add_holiday_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Add public holiday",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                holidays.take(15).forEach { holiday ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = holiday.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = holiday.dateIso,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { onRemoveHoliday(holiday.dateIso) }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Remove ${holiday.name}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                if (holidays.size > 15) {
                    Text(
                        text = "+ ${holidays.size - 15} more configured holidays",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Close")
                }
            }
        }
    }
}
