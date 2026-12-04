package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ai.ImageAspectOption
import com.example.ai.ImageStudioPreset
import com.example.media.DocumentProcessor
import com.example.media.MediaExportHelper
import com.example.ui.components.OrionMarkdownText
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.ElectricCyan
import com.example.viewmodel.ImageStudioUiState
import com.example.viewmodel.ImageWorkspaceTab
import kotlinx.coroutines.launch

@Composable
fun ImageWorkspaceScreen(
    state: ImageStudioUiState,
    onSelectTab: (ImageWorkspaceTab) -> Unit,
    onSelectPreset: (ImageStudioPreset) -> Unit,
    onSelectAspect: (ImageAspectOption) -> Unit,
    onToggleHighRes: (Boolean) -> Unit,
    onSetSourceBitmap: (android.graphics.Bitmap?, String) -> Unit,
    onGenerate: (String) -> Unit,
    onEdit: (String) -> Unit,
    onUnderstand: (String) -> Unit,
    onUpdateLocalParams: ((com.example.media.LocalPhotoEditParams) -> com.example.media.LocalPhotoEditParams) -> Unit,
    onResetLocalParams: () -> Unit,
    onApplyLocalEdit: () -> Unit,
    onUseCurrentForEdit: () -> Unit,
    onSelectHistory: (com.example.viewmodel.GeneratedImageItem) -> Unit,
    onStatusMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var prompt by remember { mutableStateOf("") }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                DocumentProcessor.loadAttachment(context, uri)
                    .onSuccess { payload -> onSetSourceBitmap(payload.bitmap, payload.fileName) }
                    .onFailure { onStatusMessage(it.localizedMessage ?: "Unable to open image.") }
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "ORION Image Workspace",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Generate art, logos & wallpapers, edit photos offline with zero quota, or analyze visuals.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "AI Engine: ${state.activeProviderLabel} • Local Edit: Unlimited Offline",
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricCyan
                )
            }
        }

        // Workspace Tabs
        item {
            TabRow(
                selectedTabIndex = state.activeTab.ordinal,
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = ElectricBlueBright,
                modifier = Modifier.clip(RoundedCornerShape(14.dp))
            ) {
                ImageWorkspaceTab.entries.forEach { tab ->
                    Tab(
                        selected = state.activeTab == tab,
                        onClick = { onSelectTab(tab) },
                        text = { Text(tab.label, style = MaterialTheme.typography.labelLarge) },
                        modifier = Modifier.testTag("image_tab_${tab.name.lowercase()}")
                    )
                }
            }
        }

        // Source Image Picker for Edit / Understand
        if (state.activeTab != ImageWorkspaceTab.GENERATE) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (state.sourceBitmap != null) state.sourceFileName else "Source Image",
                                style = MaterialTheme.typography.titleSmall
                            )
                            OutlinedButton(
                                onClick = {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier.testTag("pick_source_image_button")
                            ) {
                                Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (state.sourceBitmap != null) "Change Photo" else "Pick Photo")
                            }
                        }

                        state.sourceBitmap?.let { src ->
                            Image(
                                bitmap = src.asImageBitmap(),
                                contentDescription = "Selected source image",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(190.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.Black.copy(alpha = 0.25f))
                            )
                        }
                    }
                }
            }
        }

        // Presets & Aspect Ratio Controls
        if (state.activeTab == ImageWorkspaceTab.GENERATE) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Studio Preset", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ImageStudioPreset.entries) { preset ->
                            FilterChip(
                                selected = state.selectedPreset == preset,
                                onClick = { onSelectPreset(preset) },
                                label = { Text(preset.label) }
                            )
                        }
                    }

                    Text("Aspect Ratio", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ImageAspectOption.entries) { ratio ->
                            FilterChip(
                                selected = state.selectedAspect == ratio,
                                onClick = { onSelectAspect(ratio) },
                                label = { Text(ratio.label) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("High Resolution (2K)", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Sharper output (takes slightly longer)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = state.highRes, onCheckedChange = onToggleHighRes)
                    }
                }
            }
        } else if (state.activeTab == ImageWorkspaceTab.EDIT) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Output Aspect Ratio", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ImageAspectOption.entries) { ratio ->
                            FilterChip(
                                selected = state.selectedAspect == ratio,
                                onClick = { onSelectAspect(ratio) },
                                label = { Text(ratio.label) }
                            )
                        }
                    }
                }
            }
        }

        // Local Unlimited Photo Editor OR AI Prompt Input + Action Button
        if (state.activeTab == ImageWorkspaceTab.LOCAL_EDIT) {
            item {
                LocalPhotoEditorSection(
                    params = state.localParams,
                    hasSourceBitmap = state.sourceBitmap != null,
                    isBusy = state.isLoading,
                    onUpdateParams = onUpdateLocalParams,
                    onReset = onResetLocalParams,
                    onApplyRender = onApplyLocalEdit
                )
            }
        } else {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = prompt,
                        onValueChange = { prompt = it },
                        minLines = 3,
                        maxLines = 5,
                        shape = RoundedCornerShape(16.dp),
                        label = {
                            Text(
                                when (state.activeTab) {
                                    ImageWorkspaceTab.GENERATE -> "Describe the image, logo, thumbnail, or wallpaper..."
                                    ImageWorkspaceTab.EDIT -> "Describe how to transform or edit the image..."
                                    else -> "Ask a question about this image (optional)..."
                                }
                            )
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricBlue,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("image_prompt_input")
                    )

                    Button(
                        onClick = {
                            when (state.activeTab) {
                                ImageWorkspaceTab.GENERATE -> onGenerate(prompt)
                                ImageWorkspaceTab.EDIT -> onEdit(prompt)
                                ImageWorkspaceTab.UNDERSTAND -> onUnderstand(prompt)
                                ImageWorkspaceTab.LOCAL_EDIT -> onApplyLocalEdit()
                            }
                        },
                        enabled = !state.isLoading && (state.activeTab == ImageWorkspaceTab.UNDERSTAND || prompt.isNotBlank()),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = Color.White),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("image_action_button")
                    ) {
                        Icon(
                            imageVector = when (state.activeTab) {
                                ImageWorkspaceTab.GENERATE -> Icons.Default.AutoAwesome
                                ImageWorkspaceTab.EDIT -> Icons.Default.Edit
                                else -> Icons.Default.Visibility
                            },
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = when {
                                state.isLoading -> "Processing with ORION Vision..."
                                state.activeTab == ImageWorkspaceTab.GENERATE -> "Generate ${state.selectedPreset.label}"
                                state.activeTab == ImageWorkspaceTab.EDIT -> "Apply AI Edit"
                                else -> "Analyze Image"
                            },
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }

        // Real Error or Status Feedback
        state.errorMessage?.let { err ->
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        state.statusMessage?.let { msg ->
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ElectricBlue.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = ElectricBlueBright,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        // Preview / Result Output Canvas
        item {
            if (state.activeTab == ImageWorkspaceTab.UNDERSTAND) {
                if (state.isLoading && state.analysisText.isBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = ElectricBlue)
                    }
                } else if (state.analysisText.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("ORION Visual Analysis", style = MaterialTheme.typography.titleMedium, color = ElectricCyan)
                            OrionMarkdownText(
                                markdown = state.analysisText,
                                textColor = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    when {
                        state.isLoading -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(260.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                CircularProgressIndicator(color = ElectricBlue)
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = "Synthesizing image (typically 20–50s)...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        state.currentBitmap != null -> {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Image(
                                    bitmap = state.currentBitmap.asImageBitmap(),
                                    contentDescription = "ORION generated image preview",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.Black.copy(alpha = 0.3f))
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                MediaExportHelper.saveBitmapToGallery(context, state.currentBitmap)
                                                    .onSuccess { name -> onStatusMessage("Saved to Pictures/OrionAI/$name") }
                                                    .onFailure { err -> onStatusMessage("Save failed: ${err.localizedMessage}") }
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                                        modifier = Modifier.weight(1f).testTag("save_image_button")
                                    ) {
                                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Save")
                                    }
                                    OutlinedButton(
                                        onClick = { MediaExportHelper.shareBitmap(context, state.currentBitmap) },
                                        modifier = Modifier.weight(1f).testTag("share_image_button")
                                    ) {
                                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Share")
                                    }
                                    OutlinedButton(
                                        onClick = onUseCurrentForEdit,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Edit")
                                    }
                                }
                            }
                        }
                        else -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = ElectricBlueBright,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = "Your generated artwork appears here",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Try a futuristic logo, cinematic wallpaper, or YouTube thumbnail.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // Session Gallery Strip
        if (state.history.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Recent Creations", style = MaterialTheme.typography.titleSmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(state.history, key = { it.id }) { item ->
                            Image(
                                bitmap = item.bitmap.asImageBitmap(),
                                contentDescription = item.prompt,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectHistory(item) }
                            )
                        }
                    }
                }
            }
        }
    }
}
