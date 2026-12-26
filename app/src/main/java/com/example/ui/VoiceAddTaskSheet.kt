package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.ai.ParsedDeadline
import com.example.model.TaskRecurrence
import com.example.voice.SpeechDictationController
import com.example.voice.TtsSpeaker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

private enum class VoiceAddStep {
    TASK_NAME,
    TASK_TYPE,
    DEADLINE,
    PARSING_DEADLINE,
    SAVING,
    SAVED
}

private data class QuickDeadlineOption(
    val label: String,
    val hoursFromNow: Long
)

private val QUICK_DEADLINES = listOf(
    QuickDeadlineOption("Today, 5:00 PM", 2),
    QuickDeadlineOption("Today, 7:00 PM", 4),
    QuickDeadlineOption("Tomorrow, 11:00 AM", 18),
    QuickDeadlineOption("In 2 Days", 48)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceAddTaskSheet(
    ttsSpeaker: TtsSpeaker,
    sheetTitle: String = "Voice Add Task",
    onParseDeadline: suspend (String) -> ParsedDeadline,
    onSaveTask: (
        title: String,
        deadlineLabel: String,
        deadlineEpochMs: Long,
        recurrence: TaskRecurrence,
        onDone: (Result<String>) -> Unit
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var step by remember { mutableStateOf(VoiceAddStep.TASK_NAME) }
    var taskTitle by remember { mutableStateOf("") }
    var taskRecurrence by remember { mutableStateOf(TaskRecurrence.SINGLE) }
    var deadlineText by remember { mutableStateOf("") }
    var savedDeadlineLabel by remember { mutableStateOf("") }
    var partialSpeech by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf("What is the task name?") }
    var errorNotice by remember { mutableStateOf<String?>(null) }
    var showSystemVoiceFallback by remember { mutableStateOf(false) }
    var isListening by remember { mutableStateOf(false) }
    var isAssistantSpeaking by remember { mutableStateOf(false) }
    var micPermissionChecked by remember { mutableStateOf(false) }

    val latestSaveWithDeadline = remember { mutableStateOf<(String) -> Unit>({}) }
    val latestOnTranscript = remember { mutableStateOf<(String) -> Unit>({}) }

    val systemVoiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()?.trim().orEmpty()
            if (spoken.isNotEmpty()) {
                latestOnTranscript.value(spoken)
            }
        }
    }

    fun launchSystemVoicePrompt(promptText: String) {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
            putExtra(RecognizerIntent.EXTRA_PROMPT, promptText)
        }
        try {
            systemVoiceLauncher.launch(intent)
        } catch (_: Exception) {
            errorNotice = "No voice recognition app found on this device. Please type below."
        }
    }

    val dictationController = remember(context) {
        SpeechDictationController(
            context = context,
            onTranscript = { spoken ->
                partialSpeech = ""
                errorNotice = null
                showSystemVoiceFallback = false
                latestOnTranscript.value(spoken)
            },
            onPartialTranscript = { partial ->
                partialSpeech = partial
            },
            onListeningChanged = { listening ->
                isListening = listening
            },
            onError = { errMsg ->
                partialSpeech = ""
                errorNotice = errMsg
                showSystemVoiceFallback = true
            }
        )
    }

    fun stopAllVoice() {
        ttsSpeaker.stop()
        isAssistantSpeaking = false
        dictationController.stopListening()
    }

    fun startListeningIfAllowed() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            errorNotice = "Microphone permission is needed to record your voice."
            return
        }
        if (!dictationController.isAvailable) {
            errorNotice = "Inline voice recognizer is unavailable. Tap 'System Voice' or type below."
            showSystemVoiceFallback = true
            return
        }
        errorNotice = null
        partialSpeech = ""
        dictationController.startListening()
    }

    fun askAndListen(prompt: String) {
        dictationController.stopListening()
        errorNotice = null
        partialSpeech = ""
        statusText = prompt
        isAssistantSpeaking = true
        ttsSpeaker.speak(prompt) {
            isAssistantSpeaking = false
            if (step == VoiceAddStep.TASK_NAME || step == VoiceAddStep.TASK_TYPE || step == VoiceAddStep.DEADLINE) {
                startListeningIfAllowed()
            }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        micPermissionChecked = true
        if (granted) {
            errorNotice = null
            askAndListen("What is the task name?")
        } else {
            errorNotice = "Microphone permission denied. You can type the task and deadline below."
        }
    }

    fun finalizeSave(title: String, deadlineLabel: String, deadlineEpochMs: Long) {
        step = VoiceAddStep.SAVING
        statusText = "Saving '$title'..."
        onSaveTask(title, deadlineLabel, deadlineEpochMs, taskRecurrence) { result ->
            result.onSuccess {
                savedDeadlineLabel = deadlineLabel
                step = VoiceAddStep.SAVED
                val typeText = if (taskRecurrence == TaskRecurrence.REPEAT) {
                    "repeating on working days"
                } else {
                    "single task"
                }
                val confirmPrompt = "Added $title as a $typeText with deadline $deadlineLabel."
                statusText = confirmPrompt
                isAssistantSpeaking = true
                ttsSpeaker.speak(confirmPrompt) {
                    isAssistantSpeaking = false
                }
            }.onFailure { err ->
                step = VoiceAddStep.DEADLINE
                errorNotice = err.localizedMessage ?: "Failed to save task. Please try again."
                statusText = "Could not save task. Please retry."
            }
        }
    }

    fun saveWithDeadlineText(rawDeadline: String) {
        val cleanTitle = taskTitle.trim().take(200)
        val cleanDeadline = rawDeadline.trim().take(120)
        if (cleanTitle.isEmpty()) {
            step = VoiceAddStep.TASK_NAME
            askAndListen("What is the task name?")
        } else if (cleanDeadline.isNotEmpty()) {
            dictationController.stopListening()
            ttsSpeaker.stop()
            isAssistantSpeaking = false
            errorNotice = null
            step = VoiceAddStep.PARSING_DEADLINE
            statusText = "Recording deadline for '$cleanTitle'..."
            scope.launch {
                val parsed = onParseDeadline(cleanDeadline)
                deadlineText = parsed.deadlineLabel
                finalizeSave(cleanTitle, parsed.deadlineLabel, parsed.deadlineEpochMs)
            }
        }
    }

    SideEffect {
        latestSaveWithDeadline.value = { raw -> saveWithDeadlineText(raw) }
        latestOnTranscript.value = { spoken ->
            when (step) {
                VoiceAddStep.TASK_NAME -> {
                    val cleaned = spoken.trim().take(200)
                    if (cleaned.isNotEmpty()) {
                        taskTitle = cleaned
                        step = VoiceAddStep.TASK_TYPE
                    }
                }

                VoiceAddStep.TASK_TYPE -> {
                    val lower = spoken.trim().lowercase()
                    when {
                        "repeat" in lower || "daily" in lower || "recurr" in lower ||
                            "every day" in lower || "working" in lower -> {
                            taskRecurrence = TaskRecurrence.REPEAT
                            step = VoiceAddStep.DEADLINE
                        }
                        "single" in lower || "once" in lower || "one time" in lower ||
                            "onetime" in lower || lower == "no" -> {
                            taskRecurrence = TaskRecurrence.SINGLE
                            step = VoiceAddStep.DEADLINE
                        }
                        else -> {
                            errorNotice = "Please say 'repeat' or 'single', or tap a button below."
                        }
                    }
                }

                VoiceAddStep.DEADLINE -> {
                    val cleaned = spoken.trim().take(120)
                    if (cleaned.isNotEmpty()) {
                        deadlineText = cleaned
                        latestSaveWithDeadline.value(cleaned)
                    }
                }

                else -> Unit
            }
        }
    }

    // Request mic permission immediately on open if missing; otherwise start Step 1 voice prompt cleanly.
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            micPermissionChecked = true
            askAndListen("What is the task name?")
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Automatically speak task-type & deadline prompts sequentially.
    LaunchedEffect(step) {
        when (step) {
            VoiceAddStep.TASK_TYPE -> {
                val prompt = "Got it, ${taskTitle.trim()}. Is this a single task or a repeat task?"
                askAndListen(prompt)
            }

            VoiceAddStep.DEADLINE -> {
                val modeLabel = if (taskRecurrence == TaskRecurrence.REPEAT) "repeating task" else "single task"
                val prompt = "Saved as a $modeLabel. What is the deadline?"
                askAndListen(prompt)
            }

            VoiceAddStep.SAVED -> {
                delay(4000L)
                stopAllVoice()
                onDismiss()
            }

            else -> Unit
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            stopAllVoice()
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            stopAllVoice()
            onDismiss()
        },
        sheetState = sheetState,
        modifier = Modifier.testTag("voice_add_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = sheetTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Speak task name, repeat or single, then deadline",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = {
                        stopAllVoice()
                        onDismiss()
                    },
                    modifier = Modifier.testTag("voice_add_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close voice add task",
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            StepProgressRow(currentStep = step)

            VoiceStatusOrb(
                step = step,
                isListening = isListening,
                isSpeaking = isAssistantSpeaking,
                onMicClick = {
                    when (step) {
                        VoiceAddStep.TASK_NAME, VoiceAddStep.TASK_TYPE, VoiceAddStep.DEADLINE -> {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (!granted) {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else if (isListening) {
                                dictationController.stopListening()
                            } else {
                                ttsSpeaker.stop()
                                isAssistantSpeaking = false
                                startListeningIfAllowed()
                            }
                        }

                        else -> Unit
                    }
                }
            )

            Text(
                text = when {
                    step == VoiceAddStep.SAVED -> "Task saved with deadline"
                    !micPermissionChecked -> "Allow microphone to speak your task"
                    isListening && partialSpeech.isNotBlank() -> "\"$partialSpeech\""
                    isListening -> when (step) {
                        VoiceAddStep.TASK_NAME -> "Listening for task name..."
                        VoiceAddStep.TASK_TYPE -> "Say 'Single' or 'Repeat'..."
                        else -> "Listening for deadline..."
                    }
                    else -> statusText
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = when {
                    step == VoiceAddStep.SAVED -> MaterialTheme.colorScheme.secondary
                    isListening -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                },
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            if (taskTitle.isNotBlank() && step != VoiceAddStep.TASK_NAME) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = if (step == VoiceAddStep.TASK_TYPE) {
                                        "RECORDED TASK"
                                    } else {
                                        "RECORDED TASK · ${taskRecurrence.displayLabel.uppercase()}"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = taskTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            if (step == VoiceAddStep.TASK_TYPE || step == VoiceAddStep.DEADLINE) {
                                IconButton(
                                    onClick = {
                                        stopAllVoice()
                                        statusText = "Edit spelling of task name"
                                        step = VoiceAddStep.TASK_NAME
                                    },
                                    modifier = Modifier.testTag("voice_add_edit_title_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "Edit task name spelling",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                        if (step == VoiceAddStep.SAVED && savedDeadlineLabel.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Deadline: $savedDeadlineLabel",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                }
            }

            if (errorNotice != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = errorNotice.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        if (showSystemVoiceFallback && (step == VoiceAddStep.TASK_NAME || step == VoiceAddStep.TASK_TYPE || step == VoiceAddStep.DEADLINE)) {
                            TextButton(
                                onClick = {
                                    stopAllVoice()
                                    val prompt = when (step) {
                                        VoiceAddStep.TASK_NAME -> "Speak your task name"
                                        VoiceAddStep.TASK_TYPE -> "Say single or repeat"
                                        else -> "Speak deadline for ${taskTitle.trim()}"
                                    }
                                    launchSystemVoicePrompt(prompt)
                                },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("voice_add_system_mic_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Mic,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Use System Voice Input")
                            }
                        }
                    }
                }
            }

            when (step) {
                VoiceAddStep.TASK_NAME -> {
                    OutlinedTextField(
                        value = taskTitle,
                        onValueChange = { if (it.length <= 200) taskTitle = it },
                        label = { Text("Task Name (voice recorded or type)") },
                        placeholder = { Text("e.g., Call client about renewal") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(
                            onNext = {
                                if (taskTitle.isNotBlank()) {
                                    stopAllVoice()
                                    step = VoiceAddStep.TASK_TYPE
                                }
                            }
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("voice_add_title_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    askAndListen("What is the task name?")
                                } else {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("voice_add_repeat_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isListening) "Listening..." else "Speak Task")
                        }

                        Button(
                            onClick = {
                                stopAllVoice()
                                step = VoiceAddStep.TASK_TYPE
                            },
                            enabled = taskTitle.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("voice_add_next_button")
                        ) {
                            Text("Next: Type")
                        }
                    }
                }

                VoiceAddStep.TASK_TYPE -> {
                    Text(
                        text = "Repeating tasks appear on working days only (skips Sundays, 2nd & 4th Saturdays, and public holidays).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                stopAllVoice()
                                taskRecurrence = TaskRecurrence.SINGLE
                                step = VoiceAddStep.DEADLINE
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("voice_add_single_button")
                        ) {
                            Text("Single Task")
                        }

                        Button(
                            onClick = {
                                stopAllVoice()
                                taskRecurrence = TaskRecurrence.REPEAT
                                step = VoiceAddStep.DEADLINE
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("voice_add_repeat_type_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Repeat,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Repeat")
                        }
                    }

                    TextButton(
                        onClick = {
                            askAndListen("Is ${taskTitle.trim()} a single task or a repeat task?")
                        },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isListening) "Listening..." else "Speak Single or Repeat")
                    }
                }

                VoiceAddStep.DEADLINE -> {
                    OutlinedTextField(
                        value = deadlineText,
                        onValueChange = { if (it.length <= 120) deadlineText = it },
                        label = { Text("Deadline (voice recorded or type)") },
                        placeholder = { Text("e.g., Today 5 PM, Tomorrow 11 AM") },
                        singleLine = true,
                        leadingIcon = {
                            Icon(Icons.Default.Schedule, contentDescription = null)
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (deadlineText.isNotBlank()) {
                                    saveWithDeadlineText(deadlineText)
                                }
                            }
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("voice_add_deadline_input")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QUICK_DEADLINES.forEach { preset ->
                            FilterChip(
                                selected = deadlineText == preset.label,
                                onClick = {
                                    stopAllVoice()
                                    val epoch = System.currentTimeMillis() +
                                        TimeUnit.HOURS.toMillis(preset.hoursFromNow)
                                    deadlineText = preset.label
                                    finalizeSave(taskTitle.trim(), preset.label, epoch)
                                },
                                label = { Text(preset.label) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                askAndListen("What is the deadline for ${taskTitle.trim()}?")
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("voice_add_repeat_deadline_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isListening) "Listening..." else "Speak Deadline")
                        }

                        Button(
                            onClick = { saveWithDeadlineText(deadlineText) },
                            enabled = deadlineText.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("voice_add_save_button")
                        ) {
                            Text("Save Task")
                        }
                    }

                    TextButton(
                        onClick = {
                            stopAllVoice()
                            statusText = "Edit spelling of task name"
                            step = VoiceAddStep.TASK_NAME
                        },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("voice_add_change_title_button")
                    ) {
                        Text("Edit Task Name")
                    }
                }

                VoiceAddStep.PARSING_DEADLINE,
                VoiceAddStep.SAVING -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(vertical = 8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp
                        )
                        Text(
                            text = if (step == VoiceAddStep.PARSING_DEADLINE) {
                                "Recording deadline time..."
                            } else {
                                "Saving task to your list..."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                VoiceAddStep.SAVED -> {
                    Button(
                        onClick = {
                            stopAllVoice()
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("voice_add_done_button")
                    ) {
                        Text("Done")
                    }
                }
            }
        }
    }
}

@Composable
private fun StepProgressRow(currentStep: VoiceAddStep) {
    val taskDone = currentStep != VoiceAddStep.TASK_NAME
    val typeDone = currentStep != VoiceAddStep.TASK_NAME && currentStep != VoiceAddStep.TASK_TYPE
    val deadlineDone = currentStep == VoiceAddStep.SAVED
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        StepPill(
            label = "1. Task",
            active = currentStep == VoiceAddStep.TASK_NAME,
            done = taskDone,
            modifier = Modifier.weight(1f)
        )
        StepPill(
            label = "2. Type",
            active = currentStep == VoiceAddStep.TASK_TYPE,
            done = typeDone,
            modifier = Modifier.weight(1f)
        )
        StepPill(
            label = "3. Deadline",
            active = currentStep == VoiceAddStep.DEADLINE ||
                currentStep == VoiceAddStep.PARSING_DEADLINE ||
                currentStep == VoiceAddStep.SAVING,
            done = deadlineDone,
            modifier = Modifier.weight(1f)
        )
        StepPill(
            label = "4. Saved",
            active = currentStep == VoiceAddStep.SAVED,
            done = currentStep == VoiceAddStep.SAVED,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun StepPill(
    label: String,
    active: Boolean,
    done: Boolean,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(
        targetValue = when {
            done -> MaterialTheme.colorScheme.secondaryContainer
            active -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceVariant
        },
        label = "stepPillBg"
    )
    val fg by animateColorAsState(
        targetValue = when {
            done -> MaterialTheme.colorScheme.onSecondaryContainer
            active -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "stepPillFg"
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .padding(vertical = 7.dp, horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (active || done) FontWeight.SemiBold else FontWeight.Normal,
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
private fun VoiceStatusOrb(
    step: VoiceAddStep,
    isListening: Boolean,
    isSpeaking: Boolean,
    onMicClick: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "voicePulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isListening) 1.18f else 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    val ringColor = when {
        step == VoiceAddStep.SAVED -> MaterialTheme.colorScheme.secondaryContainer
        isListening -> MaterialTheme.colorScheme.primaryContainer
        isSpeaking -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }

    val coreColor = when {
        step == VoiceAddStep.SAVED -> MaterialTheme.colorScheme.secondary
        isListening -> MaterialTheme.colorScheme.primary
        isSpeaking -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.9f)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(104.dp)
    ) {
        if (isListening || isSpeaking) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .scale(pulseScale)
                    .clip(CircleShape)
                    .background(ringColor)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(CircleShape)
                    .background(ringColor)
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
            )
        }

        val interactive = step == VoiceAddStep.TASK_NAME ||
            step == VoiceAddStep.TASK_TYPE ||
            step == VoiceAddStep.DEADLINE
        IconButton(
            onClick = onMicClick,
            enabled = interactive,
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(coreColor)
                .testTag("voice_add_mic_button")
        ) {
            when {
                step == VoiceAddStep.SAVED -> Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Task saved",
                    tint = MaterialTheme.colorScheme.onSecondary,
                    modifier = Modifier.size(30.dp)
                )

                step == VoiceAddStep.PARSING_DEADLINE || step == VoiceAddStep.SAVING ->
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(26.dp)
                    )

                isSpeaking -> Icon(
                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = "Assistant speaking",
                    tint = MaterialTheme.colorScheme.onTertiary,
                    modifier = Modifier.size(28.dp)
                )

                else -> Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = if (isListening) "Stop listening" else "Tap to speak",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}
