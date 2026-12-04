package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AiMemory
import com.example.data.CustomAssistant
import com.example.data.SavedPrompt
import com.example.data.UserProfile
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.ElectricCyan

@Composable
fun PersonalAssistantScreen(
    userProfile: UserProfile,
    memories: List<AiMemory>,
    assistants: List<CustomAssistant>,
    savedPrompts: List<SavedPrompt>,
    onToggleMemoryConsent: (Boolean) -> Unit,
    onSavePersonalInstructions: (String) -> Unit,
    onAddMemory: (String, String) -> Unit,
    onToggleMemoryItem: (AiMemory) -> Unit,
    onDeleteMemory: (String) -> Unit,
    onCreateAssistant: (name: String, tagline: String, systemPrompt: String, modelId: String, iconKey: String) -> Unit,
    onLaunchAssistantChat: (CustomAssistant) -> Unit,
    onDeleteAssistant: (String) -> Unit,
    onCreateSavedPrompt: (title: String, promptText: String, category: String) -> Unit,
    onUseSavedPrompt: (SavedPrompt) -> Unit,
    onDeleteSavedPrompt: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var instructionsText by remember(userProfile.personalInstructions) {
        mutableStateOf(userProfile.personalInstructions)
    }
    var showAddMemoryDialog by remember { mutableStateOf(false) }
    var showAddAssistantDialog by remember { mutableStateOf(false) }
    var showAddPromptDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Personal AI Hub",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Shape ORION AI with custom assistants, consented memory, instructions & prompt templates.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 1. Personal Instructions Card
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = ElectricBlueBright)
                        Text("Personal Instructions", style = MaterialTheme.typography.titleMedium)
                    }
                    OutlinedTextField(
                        value = instructionsText,
                        onValueChange = { instructionsText = it },
                        minLines = 3,
                        maxLines = 5,
                        placeholder = { Text("e.g., Always explain Android architecture with Kotlin Compose examples. Prefer concise bullet points.") },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("personal_instructions_input")
                    )
                    Button(
                        onClick = { onSavePersonalInstructions(instructionsText) },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("save_instructions_button")
                    ) {
                        Text("Save Personal Instructions")
                    }
                }
            }
        }

        // 2. Consented AI Memory Section
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Memory, contentDescription = null, tint = ElectricCyan)
                            Column {
                                Text("AI Memory (With Consent)", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Allow ORION to remember your approved facts across chats",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = userProfile.memoryEnabled,
                            onCheckedChange = onToggleMemoryConsent,
                            modifier = Modifier.testTag("memory_consent_switch")
                        )
                    }

                    OutlinedButton(
                        onClick = { showAddMemoryDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("add_memory_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Memory Fact")
                    }
                }
            }
        }

        if (memories.isNotEmpty()) {
            items(memories, key = { it.id }) { mem ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(mem.fact, style = MaterialTheme.typography.bodyMedium)
                            Text(mem.category, style = MaterialTheme.typography.labelSmall, color = ElectricBlueBright)
                        }
                        Switch(checked = mem.active, onCheckedChange = { onToggleMemoryItem(mem) })
                        IconButton(onClick = { onDeleteMemory(mem.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete memory", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        // 3. Custom AI Assistants
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.SmartToy, contentDescription = null, tint = ElectricBlueBright)
                    Text("Custom Assistants (${assistants.size})", style = MaterialTheme.typography.titleMedium)
                }
                OutlinedButton(
                    onClick = { showAddAssistantDialog = true },
                    modifier = Modifier.testTag("create_assistant_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Create")
                }
            }
        }

        if (assistants.isEmpty()) {
            item {
                Text(
                    text = "Build custom personas like a UPSC Mentor, Startup Advisor, or Hindi Poetry Coach.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(assistants, key = { it.id }) { assistant ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onLaunchAssistantChat(assistant) }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(assistant.name, style = MaterialTheme.typography.titleSmall)
                            if (assistant.tagline.isNotBlank()) {
                                Text(
                                    assistant.tagline,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(onClick = { onLaunchAssistantChat(assistant) }) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Chat with assistant", tint = ElectricBlueBright)
                        }
                        IconButton(onClick = { onDeleteAssistant(assistant.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete assistant", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        // 4. Saved Prompt Templates
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Bookmark, contentDescription = null, tint = ElectricCyan)
                    Text("Saved Prompts (${savedPrompts.size})", style = MaterialTheme.typography.titleMedium)
                }
                OutlinedButton(
                    onClick = { showAddPromptDialog = true },
                    modifier = Modifier.testTag("create_prompt_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save Prompt")
                }
            }
        }

        items(savedPrompts, key = { it.id }) { item ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onUseSavedPrompt(item) }
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(item.title, style = MaterialTheme.typography.titleSmall)
                        Text(
                            item.promptText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onUseSavedPrompt(item) }) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Use saved prompt", tint = ElectricBlueBright)
                    }
                    IconButton(onClick = { onDeleteSavedPrompt(item.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete prompt", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    if (showAddMemoryDialog) {
        var fact by remember { mutableStateOf("") }
        var category by remember { mutableStateOf("PREFERENCE") }
        AlertDialog(
            onDismissRequest = { showAddMemoryDialog = false },
            title = { Text("Add AI Memory") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = fact,
                        onValueChange = { fact = it },
                        label = { Text("What should ORION remember?") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("PREFERENCE", "WORK", "STUDY", "STYLE").forEach { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat.lowercase().replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (fact.isNotBlank()) onAddMemory(fact, category)
                        showAddMemoryDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAddMemoryDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddAssistantDialog) {
        var name by remember { mutableStateOf("") }
        var tagline by remember { mutableStateOf("") }
        var sysPrompt by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddAssistantDialog = false },
            title = { Text("Create Custom Assistant") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Assistant Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = tagline,
                        onValueChange = { tagline = it },
                        label = { Text("Short Tagline") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = sysPrompt,
                        onValueChange = { sysPrompt = it },
                        label = { Text("Personality & Instructions") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.isNotBlank() && sysPrompt.isNotBlank()) {
                            onCreateAssistant(name, tagline, sysPrompt, "orion_core", "spark")
                        }
                        showAddAssistantDialog = false
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showAddAssistantDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddPromptDialog) {
        var title by remember { mutableStateOf("") }
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddPromptDialog = false },
            title = { Text("Save Prompt Template") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Template Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("Prompt Content") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (title.isNotBlank() && text.isNotBlank()) {
                            onCreateSavedPrompt(title, text, "Custom")
                        }
                        showAddPromptDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAddPromptDialog = false }) { Text("Cancel") }
            }
        )
    }
}
