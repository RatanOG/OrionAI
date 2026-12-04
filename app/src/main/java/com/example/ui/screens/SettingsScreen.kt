package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ai.CustomImageEndpointClient
import com.example.data.OrionModels
import com.example.data.UserProfile
import com.example.media.CustomImageProviderConfig
import com.example.media.LocalProviderPrefs
import com.example.ui.components.OrionBrandLogo
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.ElectricCyan
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    userEmail: String,
    userProfile: UserProfile,
    onUpdateProfile: (
        displayName: String?,
        themeMode: String?,
        language: String?,
        defaultModelId: String?,
        memoryEnabled: Boolean?,
        voiceLocale: String?,
        voiceSpeed: Double?,
        voicePitch: Double?,
        videoBackendUrl: String?
    ) -> Unit,
    onTestVoice: (locale: String, speed: Float, pitch: Float) -> Unit,
    onDeleteAllData: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val customImageClient = remember { CustomImageEndpointClient() }
    var displayName by remember(userProfile.displayName) { mutableStateOf(userProfile.displayName) }
    var voiceSpeed by remember(userProfile.voiceSpeed) { mutableFloatStateOf(userProfile.voiceSpeed.toFloat()) }
    var voicePitch by remember(userProfile.voicePitch) { mutableFloatStateOf(userProfile.voicePitch.toFloat()) }
    var backendUrl by remember(userProfile.videoBackendUrl) { mutableStateOf(userProfile.videoBackendUrl) }
    var customImgUrl by remember { mutableStateOf("") }
    var customImgModel by remember { mutableStateOf("") }
    var customImgKey by remember { mutableStateOf("") }
    var customImgEnabled by remember { mutableStateOf(false) }
    var customImgStatus by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val saved = LocalProviderPrefs.getImageProviderConfig(context)
        customImgUrl = saved.endpointUrl
        customImgModel = saved.modelName
        customImgKey = saved.apiKey
        customImgEnabled = saved.enabled
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        // Account Settings
        item {
            SettingsSectionCard(title = "Account") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OrionBrandLogo(size = 44.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(userProfile.displayName, style = MaterialTheme.typography.titleMedium)
                        Text(
                            userEmail.ifBlank { "Google Account" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            onUpdateProfile(displayName, null, null, null, null, null, null, null, null)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("Update Profile") }

                    OutlinedButton(
                        onClick = onSignOut,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sign Out")
                    }
                }
            }
        }

        // Appearance & Language
        item {
            SettingsSectionCard(title = "Theme & Language") {
                Text("Appearance", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("DARK" to "Dark", "LIGHT" to "Light", "SYSTEM" to "System").forEach { (code, label) ->
                        FilterChip(
                            selected = userProfile.themeMode == code,
                            onClick = { onUpdateProfile(null, code, null, null, null, null, null, null, null) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("theme_${code.lowercase()}")
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))
                Text("Response Language", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("AUTO" to "Auto", "EN" to "English", "HI" to "Hindi", "HINGLISH" to "Hinglish").forEach { (code, label) ->
                        FilterChip(
                            selected = userProfile.language == code,
                            onClick = { onUpdateProfile(null, null, code, null, null, null, null, null, null) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        // Default AI Model
        item {
            SettingsSectionCard(title = "Default ORION Model") {
                OrionModels.all.forEach { tier ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tier.displayName, style = MaterialTheme.typography.titleSmall)
                            Text(
                                tier.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilterChip(
                            selected = userProfile.defaultModelId == tier.id,
                            onClick = { onUpdateProfile(null, null, null, tier.id, null, null, null, null, null) },
                            label = { Text(if (userProfile.defaultModelId == tier.id) "Active" else "Select") }
                        )
                    }
                }
            }
        }

        // Voice AI Settings
        item {
            SettingsSectionCard(title = "Voice AI Settings") {
                Text("Voice Accent / Language", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("en-US" to "English (US)", "en-IN" to "Hinglish / IN", "hi-IN" to "Hindi").forEach { (tag, label) ->
                        FilterChip(
                            selected = userProfile.voiceLocale == tag,
                            onClick = { onUpdateProfile(null, null, null, null, null, tag, null, null, null) },
                            label = { Text(label) }
                        )
                    }
                }

                Text(
                    text = "Speaking Speed: ${String.format("%.2fx", voiceSpeed)}",
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = voiceSpeed,
                    onValueChange = { voiceSpeed = it },
                    valueRange = 0.6f..1.8f,
                    onValueChangeFinished = {
                        onUpdateProfile(null, null, null, null, null, null, voiceSpeed.toDouble(), null, null)
                    }
                )

                Text(
                    text = "Voice Pitch: ${String.format("%.2fx", voicePitch)}",
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = voicePitch,
                    onValueChange = { voicePitch = it },
                    valueRange = 0.7f..1.5f,
                    onValueChangeFinished = {
                        onUpdateProfile(null, null, null, null, null, null, null, voicePitch.toDouble(), null)
                    }
                )

                OutlinedButton(
                    onClick = { onTestVoice(userProfile.voiceLocale, voiceSpeed, voicePitch) },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Test ORION Voice")
                }
            }
        }

        // Optional Self-Hosted Unlimited Image Server (Automatic1111 / Forge / OpenAI-compatible)
        item {
            SettingsSectionCard(title = "Self-Hosted Unlimited Image Server") {
                Text(
                    text = "Connect your own Stable Diffusion WebUI / Forge (e.g. http://192.168.1.10:7860) or OpenAI-compatible server (/v1/images/generations) for unlimited zero-quota AI images & Video Studio scene frames. Saved strictly on this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Use Self-Hosted Image Server", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Routes Image Studio & Video scenes to your server instead of cloud quota",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = customImgEnabled,
                        onCheckedChange = { enabled ->
                            customImgEnabled = enabled
                            scope.launch {
                                LocalProviderPrefs.saveImageProviderConfig(
                                    context = context,
                                    endpointUrl = customImgUrl,
                                    apiKey = customImgKey,
                                    modelName = customImgModel,
                                    enabled = enabled
                                )
                            }
                        },
                        modifier = Modifier.testTag("custom_image_server_switch")
                    )
                }
                OutlinedTextField(
                    value = customImgUrl,
                    onValueChange = { customImgUrl = it },
                    label = { Text("Server Endpoint URL") },
                    placeholder = { Text("http://192.168.1.10:7860 or https://host/v1/images/generations") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("custom_image_url_input")
                )
                OutlinedTextField(
                    value = customImgModel,
                    onValueChange = { customImgModel = it },
                    label = { Text("Model Name (optional, for OpenAI-compatible servers)") },
                    placeholder = { Text("flux-schnell or sdxl") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("custom_image_model_input")
                )
                OutlinedTextField(
                    value = customImgKey,
                    onValueChange = { customImgKey = it },
                    label = { Text("Bearer Token / API Key (optional, local only)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("custom_image_key_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            scope.launch {
                                LocalProviderPrefs.saveImageProviderConfig(
                                    context = context,
                                    endpointUrl = customImgUrl,
                                    apiKey = customImgKey,
                                    modelName = customImgModel,
                                    enabled = customImgEnabled
                                )
                                customImgStatus = "Saved locally on device."
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("save_custom_image_server_button")
                    ) {
                        Text("Save Server")
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                customImgStatus = "Testing server connection..."
                                val cfg = CustomImageProviderConfig(
                                    endpointUrl = customImgUrl,
                                    apiKey = customImgKey,
                                    modelName = customImgModel,
                                    enabled = customImgEnabled
                                )
                                customImageClient.testConnection(cfg)
                                    .onSuccess { msg -> customImgStatus = msg }
                                    .onFailure { err -> customImgStatus = "Connection failed: ${err.localizedMessage}" }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("test_custom_image_server_button")
                    ) {
                        Text("Test Connection")
                    }
                }
                customImgStatus?.let { status ->
                    Text(
                        text = status,
                        style = MaterialTheme.typography.bodySmall,
                        color = ElectricCyan
                    )
                }
            }
        }

        // Optional Cloud Veo Backend Configuration
        item {
            SettingsSectionCard(title = "Optional Cloud Veo Video Backend") {
                Text(
                    text = "Connect your separately deployed authorized Cloud Veo backend server. Local Video Studio editing & MP4 rendering work without a backend. API credentials live strictly on your server.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = backendUrl,
                    onValueChange = { backendUrl = it },
                    label = { Text("Cloud Veo Backend URL (optional)") },
                    placeholder = { Text("https://your-orion-veo-backend.run.app") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("video_backend_url_input")
                )
                Button(
                    onClick = { onUpdateProfile(null, null, null, null, null, null, null, null, backendUrl) },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("save_video_backend_button")
                ) {
                    Text("Save Backend Endpoint")
                }
            }
        }

        // Privacy, Memory & Data Deletion
        item {
            SettingsSectionCard(title = "Privacy & Data Controls") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Conversation Memory", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Remember approved preferences across chats",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = userProfile.memoryEnabled,
                        onCheckedChange = { onUpdateProfile(null, null, null, null, it, null, null, null, null) }
                    )
                }

                OutlinedButton(
                    onClick = { showDeleteConfirm = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("delete_all_data_button")
                ) {
                    Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Delete All Chats, Memories & Video Projects")
                }
            }
        }

        // About & Help
        item {
            SettingsSectionCard(title = "About ORION AI & Support") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = ElectricBlueBright)
                    Column {
                        Text("ORION AI v1.0", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Your Intelligence. Beyond Limits.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ElectricBlueBright
                        )
                    }
                }
                Text(
                    text = "Offline Access: Saved conversations remain readable offline via local cache and sync automatically when online.\nSupport: Attach PDFs, DOCX, TXT, or images directly in Chat. Use AI Video Studio for local timeline editing, music mixing, and MP4 exports.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete All Cloud Data?") },
            text = {
                Text("This permanently removes all conversations, messages, memories, custom assistants, saved prompts, and video projects from your account.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteAllData()
                    }
                ) { Text("Delete Everything", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = ElectricBlueBright
            )
            content()
        }
    }
}
