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
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Work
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.DRIVE_FOLDER_NAME
import com.example.data.ExcelImportResult
import com.example.data.WebhookSettings
import com.example.model.PublicHoliday
import com.example.model.TaskCategory
import com.example.model.TaskItem
import com.example.model.TaskRecurrence
import com.example.util.DeadlineBucket
import com.example.util.TaskSorting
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
        newRecurrence: TaskRecurrence,
        newCategory: TaskCategory
    ) -> Unit
) {
    var title by remember(task.id) { mutableStateOf(task.title) }
    var deadlineLabel by remember(task.id) { mutableStateOf(task.deadlineLabel) }
    var presetEpochMs by remember(task.id) { mutableStateOf<Long?>(null) }
    var note by remember(task.id) { mutableStateOf(task.followUpNote) }
    var recurrence by remember(task.id) { mutableStateOf(task.taskRecurrence) }
    var category by remember(task.id) { mutableStateOf(task.taskCategory) }

    val hasChanges = title.trim() != task.title.trim() ||
        deadlineLabel.trim() != task.deadlineLabel.trim() ||
        note.trim() != task.followUpNote.trim() ||
        recurrence != task.taskRecurrence ||
        category != task.taskCategory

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
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Tab / Category",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = category == TaskCategory.OFFICE,
                            onClick = { category = TaskCategory.OFFICE },
                            leadingIcon = {
                                Icon(Icons.Default.Work, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("Office", style = MaterialTheme.typography.labelMedium) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("edit_category_office_chip")
                        )
                        FilterChip(
                            selected = category == TaskCategory.PERSONAL,
                            onClick = { category = TaskCategory.PERSONAL },
                            leadingIcon = {
                                Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("Personal", style = MaterialTheme.typography.labelMedium) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("edit_category_personal_chip")
                        )
                    }
                }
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
                        recurrence,
                        category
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
    categoryLabel: String = "Office Task",
    onDismiss: () -> Unit,
    onConfirmImport: () -> Unit
) {
    val repeatCount = importResult.tasks.count { it.recurrence == TaskRecurrence.REPEAT }
    val singleCount = importResult.tasks.size - repeatCount
    val nowMs = remember(importResult) { System.currentTimeMillis() }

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
                text = "Import to $categoryLabel",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${importResult.fileName}: ${importResult.tasks.size} unique task(s) sorted Overdue → Today → Upcoming ($singleCount single, $repeatCount repeat).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (importResult.duplicateCount > 0 || importResult.skippedRows > 0) {
                    Text(
                        text = buildString {
                            if (importResult.duplicateCount > 0) append("${importResult.duplicateCount} duplicate(s) removed. ")
                            if (importResult.skippedRows > 0) append("${importResult.skippedRows} empty row(s) skipped.")
                        }.trim(),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFB45309)
                    )
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(importResult.tasks) { draft ->
                        val bucket = TaskSorting.bucketFor(draft.deadlineEpochMs, nowMs)
                        val badgeColor = when (bucket) {
                            DeadlineBucket.OVERDUE -> Color(0xFFDC2626)
                            DeadlineBucket.TODAY -> Color(0xFFD97706)
                            DeadlineBucket.UPCOMING -> Color(0xFF4338CA)
                        }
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
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${bucket.label} · ${draft.deadlineLabel} · ${draft.recurrence.displayLabel}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = badgeColor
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
                tint = Color(0xFF059669)
            )
        },
        title = {
            Text(
                text = "Confirm Completion",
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
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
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
                            append("Logs today's completion in Audit History and hides this repeat task until the next working day ($nextWorkingDayLabel).")
                        } else {
                            append("Moves '${task.title}' to Audit History.")
                        }
                        if (webhookConfigured) {
                            append(" Daily Google Drive report ($DRIVE_FOLDER_NAME) will also update.")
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
                    containerColor = Color(0xFF059669),
                    contentColor = Color.White
                ),
                modifier = Modifier.testTag("confirm_complete_task_button")
            ) {
                Text("Mark Done")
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
fun ExitConfirmDialog(
    onDismiss: () -> Unit,
    onConfirmExit: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                contentDescription = null,
                tint = Color(0xFFDC2626)
            )
        },
        title = {
            Text("Exit Karya AI?", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Text(
                text = "All your tasks and audit history are saved safely on this device.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirmExit,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFDC2626),
                    contentColor = Color.White
                ),
                modifier = Modifier.testTag("confirm_exit_app_button")
            ) {
                Text("Exit App")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Stay")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebhookSettingsSheet(
    currentSettings: WebhookSettings,
    holidays: List<PublicHoliday>,
    isBackingUpDrive: Boolean,
    onDismiss: () -> Unit,
    onSave: (url: String, secretToken: String) -> Unit,
    onBackupDriveNow: () -> Unit,
    onExportDailyCsv: () -> Unit,
    onExportSampleTemplate: () -> Unit,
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
                    imageVector = Icons.Default.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Google Drive Backup & Holidays",
                    style = MaterialTheme.typography.titleLarge
                )
            }

            Text(
                text = "Paste your Google Drive Apps Script Web App URL. Karya AI creates a '$DRIVE_FOLDER_NAME' folder in your Drive and updates daily date-wise CSV files listing Completed & Pending tasks.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = webhookUrl,
                onValueChange = { webhookUrl = it },
                label = { Text("Google Drive Web App URL") },
                placeholder = { Text("https://script.google.com/macros/s/.../exec") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("drive_webhook_url_input")
            )

            OutlinedTextField(
                value = secretToken,
                onValueChange = { secretToken = it },
                label = { Text("Secret Token") },
                placeholder = { Text("Your Drive script secret token") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("drive_webhook_token_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onBackupDriveNow,
                    enabled = !isBackingUpDrive,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("backup_drive_now_button")
                ) {
                    if (isBackingUpDrive) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Backup Drive")
                }

                Button(
                    onClick = { onSave(webhookUrl, secretToken) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("save_drive_settings_button")
                ) {
                    Text("Save URL")
                }
            }

            OutlinedButton(
                onClick = onExportDailyCsv,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("export_daily_csv_button")
            ) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Save Today's Excel / CSV Report to Phone")
            }

            OutlinedButton(
                onClick = onExportSampleTemplate,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("export_sample_template_button")
            ) {
                Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Save Sample Excel Upload Template")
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
                text = "Repeating tasks skip Sundays, 2nd & 4th Saturdays, and the public holidays below, and reappear on the next working day.",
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
