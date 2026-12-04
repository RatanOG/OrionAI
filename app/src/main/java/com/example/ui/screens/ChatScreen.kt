package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.ai.AttachmentPayload
import com.example.data.ChatMessage
import com.example.data.CustomAssistant
import com.example.data.OrionModels
import com.example.data.OrionModes
import com.example.data.UiState
import com.example.media.DocumentProcessor
import com.example.media.MediaExportHelper
import com.example.media.VoiceUiState
import com.example.ui.components.OrionBrandLogo
import com.example.ui.components.OrionMarkdownText
import com.example.ui.components.OrionPulsingLoader
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.ElectricCyan
import com.example.viewmodel.ChatComposerState
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(
    composer: ChatComposerState,
    messagesState: UiState<List<ChatMessage>>,
    conversationTitle: String,
    activeAssistant: CustomAssistant?,
    voiceState: VoiceUiState,
    prefillPrompt: String?,
    onConsumePrefill: () -> Unit,
    onSelectMode: (String) -> Unit,
    onOpenModelSelector: () -> Unit,
    onNewChat: () -> Unit,
    onSendMessage: (String) -> Unit,
    onStopGeneration: () -> Unit,
    onRegenerate: () -> Unit,
    onEditMessage: (ChatMessage, String) -> Unit,
    onSetAttachment: (AttachmentPayload?) -> Unit,
    onSpeakText: (String) -> Unit,
    onStopSpeaking: () -> Unit,
    onOpenVoiceSheet: () -> Unit,
    onStartQuickVoiceInput: (onText: (String) -> Unit) -> Unit,
    onExportConversation: (List<ChatMessage>) -> Unit,
    onShareConversation: (List<ChatMessage>) -> Unit,
    onClearError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()

    var inputText by remember { mutableStateOf("") }
    var attachMenuExpanded by remember { mutableStateOf(false) }
    var topMenuExpanded by remember { mutableStateOf(false) }
    var editingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var editBuffer by remember { mutableStateOf("") }
    var attachError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(prefillPrompt) {
        if (!prefillPrompt.isNullOrBlank()) {
            inputText = prefillPrompt
            onConsumePrefill()
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                DocumentProcessor.loadAttachment(context, uri)
                    .onSuccess { onSetAttachment(it); attachError = null }
                    .onFailure { attachError = it.localizedMessage ?: "Failed to load image." }
            }
        }
    }

    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                DocumentProcessor.loadAttachment(context, uri)
                    .onSuccess { onSetAttachment(it); attachError = null }
                    .onFailure { attachError = it.localizedMessage ?: "Failed to load document." }
            }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onStartQuickVoiceInput { spoken ->
                inputText = if (inputText.isBlank()) spoken else "$inputText $spoken"
            }
        } else {
            attachError = "Microphone permission is needed for voice transcription."
        }
    }

    val messages = (messagesState as? UiState.Success)?.data.orEmpty()
    val selectedModel = OrionModels.byId(composer.selectedModelId)
    val selectedMode = OrionModes.byId(composer.selectedModeId)

    LaunchedEffect(messages.size, composer.streamingReply?.length) {
        val totalItems = messages.size + if (composer.isGenerating) 1 else 0
        if (totalItems > 0) {
            listState.animateScrollToItem(totalItems - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
    ) {
        // Top Chat Header
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        OrionBrandLogo(size = 34.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeAssistant?.name ?: conversationTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${selectedModel.displayName} • ${selectedMode.shortLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricBlueBright,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .testTag("chat_model_selector")
                                    .clickable(onClick = onOpenModelSelector)
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onOpenVoiceSheet,
                            modifier = Modifier.testTag("chat_voice_mode_button")
                        ) {
                            Icon(
                                imageVector = if (voiceState.speaking || voiceState.listening) Icons.Default.GraphicEq else Icons.Default.Mic,
                                contentDescription = "Voice Assistant",
                                tint = if (voiceState.speaking || voiceState.listening) ElectricCyan else ElectricBlueBright
                            )
                        }
                        IconButton(
                            onClick = onNewChat,
                            modifier = Modifier.testTag("chat_new_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "New Chat")
                        }
                        Box {
                            IconButton(onClick = { topMenuExpanded = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = "More options")
                            }
                            DropdownMenu(
                                expanded = topMenuExpanded,
                                onDismissRequest = { topMenuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Switch Model") },
                                    onClick = { topMenuExpanded = false; onOpenModelSelector() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Share Conversation") },
                                    onClick = { topMenuExpanded = false; onShareConversation(messages) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Export Markdown (.md)") },
                                    onClick = { topMenuExpanded = false; onExportConversation(messages) }
                                )
                            }
                        }
                    }
                }

                // Intelligence Mode Selector Strip
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(OrionModes.all, key = { it.id }) { mode ->
                        FilterChip(
                            selected = mode.id == composer.selectedModeId,
                            onClick = { onSelectMode(mode.id) },
                            label = { Text(mode.shortLabel, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }
            }
        }

        // Messages Area
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (messages.isEmpty() && !composer.isGenerating) {
                EmptyChatStarter(
                    modeTitle = selectedMode.title,
                    modeDescription = selectedMode.description,
                    starterPrompt = selectedMode.starterPrompt,
                    onPickStarter = { prompt ->
                        inputText = prompt
                        onSendMessage(prompt)
                        inputText = ""
                    }
                )
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(messages, key = { it.id }) { msg ->
                        val isLastAssistant = msg.role == "assistant" && msg.id == messages.lastOrNull()?.id
                        ChatBubbleItem(
                            message = msg,
                            isLastAssistant = isLastAssistant,
                            isSpeaking = voiceState.speaking,
                            onCopy = { clipboard.setText(AnnotatedString(msg.content)) },
                            onShare = { MediaExportHelper.shareText(context, "ORION AI Response", msg.content) },
                            onSpeak = {
                                if (voiceState.speaking) onStopSpeaking() else onSpeakText(msg.content)
                            },
                            onRegenerate = onRegenerate,
                            onEdit = {
                                editingMessage = msg
                                editBuffer = msg.content
                            }
                        )
                    }

                    if (composer.isGenerating) {
                        item(key = "streaming_bubble") {
                            StreamingAssistantBubble(
                                streamingText = composer.streamingReply.orEmpty(),
                                modelLabel = selectedModel.displayName
                            )
                        }
                    }

                    if (composer.followUpSuggestions.isNotEmpty() && !composer.isGenerating) {
                        item(key = "follow_ups") {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Suggested follow-ups",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(composer.followUpSuggestions) { suggestion ->
                                        AssistChip(
                                            onClick = { onSendMessage(suggestion) },
                                            label = { Text(suggestion, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Error Banner with Retry
        val displayedError = composer.errorMessage ?: attachError
        AnimatedVisibility(visible = !displayedError.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = displayedError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f)
                    )
                    if (messages.any { it.role == "user" }) {
                        TextButton(onClick = {
                            attachError = null
                            onClearError()
                            onRegenerate()
                        }) {
                            Text("Retry")
                        }
                    }
                    IconButton(onClick = { attachError = null; onClearError() }) {
                        Icon(Icons.Default.Close, contentDescription = "Dismiss error", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Pending Attachment Pill
        composer.pendingAttachment?.let { att ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (att.bitmap != null) {
                        Image(
                            bitmap = att.bitmap.asImageBitmap(),
                            contentDescription = "Attached image preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Description,
                            contentDescription = null,
                            tint = ElectricBlueBright
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = att.fileName,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${att.attachmentType} ready for ORION analysis",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { onSetAttachment(null) }) {
                        Icon(Icons.Default.Close, contentDescription = "Remove attachment")
                    }
                }
            }
        }

        // Composer Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box {
                    IconButton(
                        onClick = { attachMenuExpanded = true },
                        modifier = Modifier.testTag("chat_attach_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.AttachFile,
                            contentDescription = "Attach file or photo",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = attachMenuExpanded,
                        onDismissRequest = { attachMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Attach Image (Photo Picker)") },
                            leadingIcon = { Icon(Icons.Default.Image, contentDescription = null) },
                            onClick = {
                                attachMenuExpanded = false
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Attach Document (PDF, DOCX, TXT)") },
                            leadingIcon = { Icon(Icons.Default.Description, contentDescription = null) },
                            onClick = {
                                attachMenuExpanded = false
                                documentPicker.launch(
                                    arrayOf(
                                        "application/pdf",
                                        "text/plain",
                                        "text/*",
                                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                                    )
                                )
                            }
                        )
                    }
                }

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = {
                        Text(
                            text = if (voiceState.listening) "Listening..." else "Ask ORION AI anything...",
                            maxLines = 1
                        )
                    },
                    maxLines = 4,
                    shape = RoundedCornerShape(22.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricBlue,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_input_field")
                )

                IconButton(
                    onClick = {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            onStartQuickVoiceInput { spoken ->
                                inputText = if (inputText.isBlank()) spoken else "$inputText $spoken"
                            }
                        } else {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    modifier = Modifier.testTag("chat_mic_button")
                ) {
                    Icon(
                        imageVector = if (voiceState.listening) Icons.Default.GraphicEq else Icons.Default.Mic,
                        contentDescription = "Voice dictation",
                        tint = if (voiceState.listening) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (composer.isGenerating) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("stop_generation_button")
                            .clickable(onClick = onStopGeneration)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Stop,
                                contentDescription = "Stop generation",
                                tint = Color.White
                            )
                        }
                    }
                } else {
                    val canSend = inputText.isNotBlank() || composer.pendingAttachment != null
                    Surface(
                        shape = CircleShape,
                        color = if (canSend) ElectricBlue else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("send_message_button")
                            .clickable(enabled = canSend) {
                                val toSend = inputText
                                inputText = ""
                                onSendMessage(toSend)
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send message",
                                tint = if (canSend) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    editingMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { editingMessage = null },
            title = { Text("Edit Message & Regenerate") },
            text = {
                OutlinedTextField(
                    value = editBuffer,
                    onValueChange = { editBuffer = it },
                    minLines = 2,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (editBuffer.isNotBlank()) {
                            onEditMessage(msg, editBuffer)
                        }
                        editingMessage = null
                    }
                ) { Text("Update & Send") }
            },
            dismissButton = {
                TextButton(onClick = { editingMessage = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun EmptyChatStarter(
    modeTitle: String,
    modeDescription: String,
    starterPrompt: String,
    onPickStarter: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        OrionBrandLogo(size = 64.dp)
        Spacer(Modifier.height(14.dp))
        Text(
            text = "ORION AI • $modeTitle",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = modeDescription,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
        val starters = listOf(
            starterPrompt,
            "Explain quantum entanglement in simple Hinglish with a real-world analogy.",
            "Write a clean Kotlin coroutine retry helper with exponential backoff.",
            "Give me a 7-day high-focus study plan for competitive exams."
        ).distinct()

        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.widthIn(max = 520.dp)
        ) {
            starters.forEach { sample ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPickStarter(sample) }
                ) {
                    Text(
                        text = sample,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatBubbleItem(
    message: ChatMessage,
    isLastAssistant: Boolean,
    isSpeaking: Boolean,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onSpeak: () -> Unit,
    onRegenerate: () -> Unit,
    onEdit: () -> Unit
) {
    val isUser = message.role == "user"
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        if (!isUser) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(bottom = 4.dp, start = 4.dp)
            ) {
                OrionBrandLogo(size = 20.dp)
                Text(
                    text = message.modelLabel.ifBlank { "ORION AI" },
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricBlueBright
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = if (isUser) 20.dp else 6.dp,
                bottomEnd = if (isUser) 6.dp else 20.dp
            ),
            color = if (isUser) ElectricBlue else MaterialTheme.colorScheme.surfaceContainer,
            border = if (isUser) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.widthIn(max = 600.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                if (message.attachmentName.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.2f),
                        modifier = Modifier.padding(bottom = 6.dp)
                    ) {
                        Text(
                            text = "${message.attachmentType}: ${message.attachmentName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isUser) Color.White else ElectricBlueBright,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                if (isUser) {
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White
                    )
                    if (message.edited) {
                        Text(
                            text = "Edited",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.75f),
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                } else {
                    OrionMarkdownText(
                        markdown = message.content,
                        textColor = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Message Action Bar
        Row(
            modifier = Modifier.padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onCopy, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Default.ContentCopy,
                    contentDescription = "Copy message",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
            if (isUser) {
                IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = "Edit message",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else {
                IconButton(onClick = onSpeak, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = if (isSpeaking) Icons.Default.Stop else Icons.Default.VolumeUp,
                        contentDescription = if (isSpeaking) "Stop audio" else "Read aloud",
                        tint = if (isSpeaking) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
                IconButton(onClick = onShare, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Default.Share,
                        contentDescription = "Share response",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
                if (isLastAssistant) {
                    IconButton(onClick = onRegenerate, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = "Regenerate response",
                            tint = ElectricBlueBright,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamingAssistantBubble(
    streamingText: String,
    modelLabel: String
) {
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(bottom = 4.dp, start = 4.dp)
        ) {
            OrionBrandLogo(size = 20.dp)
            Text(
                text = "$modelLabel • Streaming",
                style = MaterialTheme.typography.labelSmall,
                color = ElectricCyan
            )
        }
        Surface(
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.55f)),
            modifier = Modifier.widthIn(max = 600.dp)
        ) {
            Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                if (streamingText.isBlank()) {
                    OrionPulsingLoader(label = "ORION AI is synthesizing...")
                } else {
                    OrionMarkdownText(
                        markdown = "$streamingText ▍",
                        textColor = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
