package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.model.ChatMessage
import com.example.model.TaskItem
import com.example.voice.SpeechDictationController

@Composable
fun AssistantPanel(
    messages: List<ChatMessage>,
    pendingTasks: List<TaskItem>,
    isThinking: Boolean,
    isSpeaking: Boolean,
    alwaysExpanded: Boolean,
    onSendMessage: (text: String, speakReplyAfter: Boolean) -> Unit,
    onSpeakText: (String) -> Unit,
    onStopSpeaking: () -> Unit,
    onConfirmTaskComplete: (TaskItem) -> Unit,
    onShowNotice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var inputText by remember { mutableStateOf("") }
    var isListening by remember { mutableStateOf(false) }
    var readRepliesAloud by remember { mutableStateOf(false) }
    var isHistoryExpanded by remember { mutableStateOf(alwaysExpanded) }
    val listState = rememberLazyListState()

    val dictationController = remember(context) {
        SpeechDictationController(
            context = context,
            onTranscript = { spokenText ->
                inputText = spokenText
                onSendMessage(spokenText, true)
                inputText = ""
            },
            onListeningChanged = { listening ->
                isListening = listening
            },
            onError = { errorMsg ->
                onShowNotice(errorMsg)
            }
        )
    }

    DisposableEffect(dictationController) {
        onDispose { dictationController.stopListening() }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            dictationController.startListening()
        } else {
            onShowNotice("Microphone permission denied. You can continue using text chat.")
        }
    }

    LaunchedEffect(messages.size, isThinking, isHistoryExpanded) {
        if (messages.isNotEmpty() && (isHistoryExpanded || alwaysExpanded)) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    val expanded = alwaysExpanded || isHistoryExpanded
    val latestAssistantMessage = messages.lastOrNull { !it.isFromUser } ?: messages.lastOrNull()

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        shadowElevation = 4.dp,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline,
                RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 8.dp)
        ) {
            // Header row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "AI Assistant",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (isThinking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            readRepliesAloud = !readRepliesAloud
                            if (!readRepliesAloud) onStopSpeaking()
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("toggle_auto_read_button")
                    ) {
                        Icon(
                            imageVector = if (readRepliesAloud) {
                                Icons.AutoMirrored.Filled.VolumeUp
                            } else {
                                Icons.Default.StopCircle
                            },
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (readRepliesAloud) "Voice ON" else "Voice OFF",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }

                    if (!alwaysExpanded) {
                        IconButton(
                            onClick = { isHistoryExpanded = !isHistoryExpanded },
                            modifier = Modifier.testTag("toggle_assistant_history_button")
                        ) {
                            Icon(
                                imageVector = if (expanded) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                                contentDescription = if (expanded) "Collapse chat history" else "Expand chat history",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Expanded chat list OR compact latest reply card
            AnimatedVisibility(visible = expanded) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (alwaysExpanded) Modifier.heightIn(min = 240.dp, max = 440.dp)
                            else Modifier.heightIn(min = 140.dp, max = 240.dp)
                        ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(items = messages, key = { it.id }) { msg ->
                        AssistantMessageBubble(
                            message = msg,
                            isSpeaking = isSpeaking,
                            pendingTasks = pendingTasks,
                            onSpeakClick = {
                                if (isSpeaking) onStopSpeaking() else onSpeakText(msg.text)
                            },
                            onConfirmComplete = onConfirmTaskComplete
                        )
                    }
                }
            }

            if (!expanded && latestAssistantMessage != null) {
                Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                    AssistantMessageBubble(
                        message = latestAssistantMessage,
                        isSpeaking = isSpeaking,
                        pendingTasks = pendingTasks,
                        compactMode = true,
                        onSpeakClick = {
                            if (isSpeaking) onStopSpeaking() else onSpeakText(latestAssistantMessage.text)
                        },
                        onConfirmComplete = onConfirmTaskComplete
                    )
                }
            }

            // Quick AI triggers: Add, Read, Update, Delete
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = { onSendMessage("add task", readRepliesAloud) },
                    label = { Text("Add") },
                    modifier = Modifier.testTag("quick_add_task_chip")
                )
                AssistChip(
                    onClick = { onSendMessage("read task", readRepliesAloud) },
                    label = { Text("Read") },
                    modifier = Modifier.testTag("quick_read_tasks_chip")
                )
                AssistChip(
                    onClick = { onSendMessage("task update", readRepliesAloud) },
                    label = { Text("Update") },
                    modifier = Modifier.testTag("quick_task_update_chip")
                )
                AssistChip(
                    onClick = { onSendMessage("delete task", readRepliesAloud) },
                    label = { Text("Delete") },
                    modifier = Modifier.testTag("quick_delete_task_chip")
                )
            }

            // Voice + Text input row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = {
                        if (isListening) {
                            dictationController.stopListening()
                        } else {
                            val hasPerm = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasPerm) {
                                dictationController.startListening()
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                    modifier = Modifier.testTag("mic_dictation_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(
                                if (isListening) MaterialTheme.colorScheme.errorContainer
                                else MaterialTheme.colorScheme.primaryContainer
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isListening) Icons.Default.MicOff else Icons.Default.Mic,
                            contentDescription = if (isListening) "Stop voice input" else "Speak command",
                            tint = if (isListening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = {
                        Text(
                            text = if (isListening) "Listening..." else "Ask AI: add, read, update, delete...",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (inputText.isNotBlank() && !isThinking) {
                                val msg = inputText
                                inputText = ""
                                onSendMessage(msg, readRepliesAloud)
                            }
                        }
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("assistant_chat_input")
                )

                IconButton(
                    onClick = {
                        if (inputText.isNotBlank() && !isThinking) {
                            val msg = inputText
                            inputText = ""
                            onSendMessage(msg, readRepliesAloud)
                        }
                    },
                    enabled = inputText.isNotBlank() && !isThinking,
                    modifier = Modifier.testTag("assistant_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send command",
                        tint = if (inputText.isNotBlank() && !isThinking) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        },
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AssistantMessageBubble(
    message: ChatMessage,
    isSpeaking: Boolean,
    pendingTasks: List<TaskItem>,
    compactMode: Boolean = false,
    onSpeakClick: () -> Unit,
    onConfirmComplete: (TaskItem) -> Unit
) {
    val bgColor = when {
        message.isFromUser -> MaterialTheme.colorScheme.primary
        message.isError -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
    }
    val fgColor = when {
        message.isFromUser -> MaterialTheme.colorScheme.onPrimary
        message.isError -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onSurface
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = fgColor,
                    maxLines = if (compactMode) 3 else Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (!message.isFromUser && !message.isError) {
                    IconButton(
                        onClick = onSpeakClick,
                        modifier = Modifier.testTag("message_read_aloud_button")
                    ) {
                        Icon(
                            imageVector = if (isSpeaking) Icons.Default.StopCircle else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Read reply aloud",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            val confirm = message.confirmation
            if (confirm != null) {
                val liveTask = pendingTasks.firstOrNull { it.id == confirm.taskId }
                if (liveTask != null) {
                    Button(
                        onClick = { onConfirmComplete(liveTask) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("chat_confirm_complete_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Confirm Done & Move to Audit: ${confirm.taskTitle}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
