package com.example.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.VideoJob
import com.example.data.VideoScene
import com.example.data.VideoStudioCatalog
import com.example.media.MediaExportHelper
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ObsidianVoid
import com.example.video.DeviceVideoCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun VideoTimelineEditorSection(
    job: VideoJob,
    scenes: List<VideoScene>,
    selectedSceneId: String?,
    allow1080p: Boolean,
    isBusy: Boolean,
    isSpeaking: Boolean,
    onSelectScene: (String) -> Unit,
    onAddPhotoScene: (Uri) -> Unit,
    onUpdateTrim: (VideoScene, Long, Long) -> Unit,
    onUpdateDuration: (VideoScene, Long) -> Unit,
    onUpdateTransition: (VideoScene, String) -> Unit,
    onUpdateOverlay: (VideoScene, String, String, String) -> Unit,
    onSplitScene: (VideoScene) -> Unit,
    onMoveScene: (String, Int) -> Unit,
    onDeleteScene: (String) -> Unit,
    onRetryScene: (VideoScene) -> Unit,
    onResumeJob: () -> Unit,
    onUpdateProjectSettings: (
        musicMood: String?,
        musicVolume: Float?,
        subtitlesEnabled: Boolean?,
        resolution: String?,
        aspectRatio: String?,
        fastPreset: Boolean?
    ) -> Unit,
    onRenderMp4: () -> Unit,
    onNarrateScript: (String, String) -> Unit,
    onStopNarration: () -> Unit,
    onStatusMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val orderedScenes = remember(scenes) { scenes.sortedBy { it.sceneNumber } }
    val selectedScene = remember(orderedScenes, selectedSceneId) {
        orderedScenes.firstOrNull { it.id == selectedSceneId } ?: orderedScenes.firstOrNull()
    }

    var previewModeMp4 by remember(job.id, job.outputVideoPath) {
        mutableStateOf(job.outputVideoPath.isNotBlank() && File(job.outputVideoPath).exists())
    }
    var isTimelinePlaying by remember(job.id) { mutableStateOf(false) }
    var playIndex by remember(job.id) { mutableIntStateOf(0) }

    val addPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onAddPhotoScene(uri)
    }

    // Live storyboard preview playback across trimmed scene durations
    LaunchedEffect(isTimelinePlaying, orderedScenes) {
        if (!isTimelinePlaying || orderedScenes.isEmpty()) return@LaunchedEffect
        var idx = orderedScenes.indexOfFirst { it.id == selectedScene?.id }.coerceAtLeast(0)
        while (isTimelinePlaying && idx < orderedScenes.size) {
            playIndex = idx
            val current = orderedScenes[idx]
            onSelectScene(current.id)
            delay(current.effectiveDurationSeconds() * 1000L)
            idx++
        }
        isTimelinePlaying = false
    }

    val totalDurationSec = remember(orderedScenes) {
        orderedScenes.sumOf { it.effectiveDurationSeconds() }
    }
    val hasMp4 = remember(job.outputVideoPath) {
        job.outputVideoPath.isNotBlank() && File(job.outputVideoPath).exists()
    }
    val hasUnfinishedAiScenes = remember(orderedScenes) {
        orderedScenes.any { it.status == "PENDING" || it.status == "FAILED" }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. Preview Stage (Interactive Storyboard Preview OR Real MP4 VideoView)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.4f)),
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = job.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${orderedScenes.size} scenes • ${totalDurationSec}s total • ${job.resolution} (${job.aspectRatio})",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricCyan
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = !previewModeMp4,
                            onClick = { previewModeMp4 = false },
                            label = { Text("Timeline") }
                        )
                        if (hasMp4) {
                            FilterChip(
                                selected = previewModeMp4,
                                onClick = {
                                    isTimelinePlaying = false
                                    previewModeMp4 = true
                                },
                                label = { Text("MP4") }
                            )
                        }
                    }
                }

                val previewAspect = when (job.aspectRatio) {
                    "9:16" -> 0.72f
                    "1:1" -> 1f
                    else -> 16f / 9f
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(previewAspect)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ObsidianVoid),
                    contentAlignment = Alignment.Center
                ) {
                    if (previewModeMp4 && hasMp4) {
                        AndroidView(
                            factory = { ctx ->
                                VideoView(ctx).apply {
                                    val controller = MediaController(ctx)
                                    controller.setAnchorView(this)
                                    setMediaController(controller)
                                    setVideoPath(job.outputVideoPath)
                                    setOnPreparedListener { mp ->
                                        mp.isLooping = true
                                        start()
                                    }
                                }
                            },
                            update = { view ->
                                if (view.tag != job.outputVideoPath) {
                                    view.tag = job.outputVideoPath
                                    view.setVideoPath(job.outputVideoPath)
                                    view.start()
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (selectedScene != null) {
                        ScenePreviewCanvas(
                            scene = selectedScene,
                            subtitlesEnabled = job.subtitlesEnabled
                        )
                    } else {
                        Text(
                            text = "Add or generate scenes to preview",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                    }
                }

                // Playback & Export Action Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!previewModeMp4) {
                        OutlinedButton(
                            onClick = { isTimelinePlaying = !isTimelinePlaying },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("timeline_play_toggle")
                        ) {
                            Icon(
                                if (isTimelinePlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (isTimelinePlaying) "Pause" else "Preview")
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            if (isSpeaking) {
                                onStopNarration()
                            } else {
                                val fullScript = orderedScenes.joinToString(". ") { it.narrationText }
                                val locale = when (job.voiceLanguage) {
                                    "HI" -> "hi-IN"
                                    "HINGLISH" -> "en-IN"
                                    else -> "en-US"
                                }
                                if (fullScript.isNotBlank()) onNarrateScript(fullScript, locale)
                            }
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            if (isSpeaking) Icons.Default.Stop else Icons.Default.VolumeUp,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (isSpeaking) "Stop" else "Voice")
                    }

                    Spacer(Modifier.weight(1f))

                    Button(
                        onClick = onRenderMp4,
                        enabled = !isBusy && orderedScenes.any { it.localFramePath.isNotBlank() },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("export_mp4_button")
                    ) {
                        Icon(Icons.Default.MovieCreation, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export MP4")
                    }
                }

                if (hasMp4) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val res = MediaExportHelper.saveVideoToGallery(
                                        context,
                                        File(job.outputVideoPath),
                                        job.title
                                    )
                                    onStatusMessage(
                                        res.fold(
                                            onSuccess = { "Saved $it to Movies/OrionAI" },
                                            onFailure = { "Save failed: ${it.localizedMessage}" }
                                        )
                                    )
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).testTag("save_video_gallery_button")
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save to Movies")
                        }
                        OutlinedButton(
                            onClick = {
                                MediaExportHelper.shareVideoFile(context, File(job.outputVideoPath), job.title)
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).testTag("share_video_button")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share MP4")
                        }
                    }
                }
            }
        }

        // 2. Visual Horizontal Timeline Strip (Select, Add Photo, Resume Failed)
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
                    Text("Timeline Track", style = MaterialTheme.typography.titleSmall, color = ElectricBlueBright)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (hasUnfinishedAiScenes) {
                            OutlinedButton(
                                onClick = onResumeJob,
                                enabled = !isBusy,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Resume")
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                addPhotoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("add_photo_scene_button")
                        ) {
                            Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add Scene")
                        }
                    }
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().testTag("timeline_strip")
                ) {
                    itemsIndexed(orderedScenes, key = { _, s -> s.id }) { idx, scene ->
                        val isSelected = scene.id == selectedScene?.id
                        TimelineClipTile(
                            scene = scene,
                            isSelected = isSelected,
                            onClick = { onSelectScene(scene.id) }
                        )
                    }
                }
            }
        }

        // 3. Selected Scene Inspector: Reorder, Split, Trim, Transitions, Text Overlay & Delete
        if (selectedScene != null) {
            val sceneIndex = orderedScenes.indexOfFirst { it.id == selectedScene.id }
            SceneInspectorCard(
                scene = selectedScene,
                canMoveLeft = sceneIndex > 0,
                canMoveRight = sceneIndex in 0 until orderedScenes.lastIndex,
                canDelete = orderedScenes.size > 1,
                isBusy = isBusy,
                onMoveLeft = { onMoveScene(selectedScene.id, -1) },
                onMoveRight = { onMoveScene(selectedScene.id, 1) },
                onSplit = { onSplitScene(selectedScene) },
                onDelete = { onDeleteScene(selectedScene.id) },
                onRetry = { onRetryScene(selectedScene) },
                onUpdateTrim = { start, end -> onUpdateTrim(selectedScene, start, end) },
                onUpdateDuration = { dur -> onUpdateDuration(selectedScene, dur) },
                onUpdateTransition = { tr -> onUpdateTransition(selectedScene, tr) },
                onUpdateOverlay = { ov, pos, sub -> onUpdateOverlay(selectedScene, ov, pos, sub) }
            )
        }

        // 4. Background Music, Subtitles & Export Resolution Panel
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            var volumeSlider by remember(job.id, job.musicVolume) { mutableFloatStateOf(job.musicVolume.toFloat()) }

            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = ElectricCyan)
                    Text("Audio Mix & Export Quality", style = MaterialTheme.typography.titleSmall, color = ElectricBlueBright)
                }

                Text("Background Music Track (Embedded AAC)", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(VideoStudioCatalog.musicMoods) { _, (code, label) ->
                        FilterChip(
                            selected = job.musicMood == code,
                            onClick = { onUpdateProjectSettings(code, null, null, null, null, null) },
                            label = { Text(label) }
                        )
                    }
                }

                if (job.musicMood != "NONE") {
                    Text(
                        text = "Music Volume: ${(volumeSlider * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Slider(
                        value = volumeSlider,
                        onValueChange = { volumeSlider = it },
                        valueRange = 0.05f..1.0f,
                        onValueChangeFinished = {
                            onUpdateProjectSettings(null, volumeSlider, null, null, null, null)
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Burn Subtitles into MP4", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = job.subtitlesEnabled,
                        onCheckedChange = { onUpdateProjectSettings(null, null, it, null, null, null) }
                    )
                }

                Text("Export Resolution", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("480p", "720p", "1080p").forEach { res ->
                        val enabled = res != "1080p" || allow1080p
                        FilterChip(
                            selected = job.resolution == res,
                            enabled = enabled,
                            onClick = {
                                onUpdateProjectSettings(
                                    null,
                                    null,
                                    null,
                                    res,
                                    null,
                                    res == "480p"
                                )
                            },
                            label = {
                                Text(if (res == "1080p" && !allow1080p) "1080p (N/A)" else res)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScenePreviewCanvas(
    scene: VideoScene,
    subtitlesEnabled: Boolean
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, scene.localFramePath) {
        value = withContext(Dispatchers.IO) {
            if (scene.localFramePath.isNotBlank() && File(scene.localFramePath).exists()) {
                DeviceVideoCapabilities.decodeSampledBitmapFromFile(scene.localFramePath, 960, 960, preferRgb565 = true)
            } else null
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = scene.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                modifier = Modifier.align(Alignment.Center).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Scene ${scene.sceneNumber} (${scene.status})",
                    style = MaterialTheme.typography.titleSmall,
                    color = ElectricCyan
                )
                if (scene.errorMessage.isNotBlank()) {
                    Text(
                        text = scene.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        // Live Text Overlay preview matching MP4 export position
        val overlay = scene.overlayText.trim()
        if (overlay.isNotEmpty()) {
            val align = when (scene.overlayPosition) {
                "CENTER" -> Alignment.Center
                "BOTTOM" -> Alignment.BottomCenter
                else -> Alignment.TopCenter
            }
            val pad = if (scene.overlayPosition == "BOTTOM") {
                Modifier.padding(bottom = 52.dp, start = 16.dp, end = 16.dp)
            } else {
                Modifier.padding(16.dp)
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xBF0C2254),
                border = BorderStroke(1.dp, ElectricBlue),
                modifier = Modifier.align(align).then(pad)
            ) {
                Text(
                    text = overlay,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }

        // Live Subtitle preview
        if (subtitlesEnabled) {
            val caption = scene.subtitleText.ifBlank { scene.narrationText }.trim()
            if (caption.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xB8050A16),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TimelineClipTile(
    scene: VideoScene,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val thumb by produceState<Bitmap?>(initialValue = null, scene.localFramePath) {
        value = withContext(Dispatchers.IO) {
            if (scene.localFramePath.isNotBlank() && File(scene.localFramePath).exists()) {
                DeviceVideoCapabilities.decodeSampledBitmapFromFile(scene.localFramePath, 240, 240, preferRgb565 = true)
            } else null
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) ElectricBlue.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) ElectricBlue else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .width(116.dp)
            .testTag("timeline_scene_${scene.sceneNumber}")
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(ObsidianVoid),
                contentAlignment = Alignment.Center
            ) {
                if (thumb != null) {
                    Image(
                        bitmap = thumb!!.asImageBitmap(),
                        contentDescription = scene.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = scene.status,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (scene.status == "FAILED") MaterialTheme.colorScheme.error else ElectricCyan
                    )
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xCC050914),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp)
                ) {
                    Text(
                        text = "${scene.effectiveDurationSeconds()}s",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
            Text(
                text = "#${scene.sceneNumber} ${scene.title}",
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = scene.transitionType.replace('_', ' '),
                style = MaterialTheme.typography.labelSmall,
                color = ElectricBlueBright,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SceneInspectorCard(
    scene: VideoScene,
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    canDelete: Boolean,
    isBusy: Boolean,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onSplit: () -> Unit,
    onDelete: () -> Unit,
    onRetry: () -> Unit,
    onUpdateTrim: (Long, Long) -> Unit,
    onUpdateDuration: (Long) -> Unit,
    onUpdateTransition: (String) -> Unit,
    onUpdateOverlay: (String, String, String) -> Unit
) {
    var overlayText by remember(scene.id, scene.overlayText) { mutableStateOf(scene.overlayText) }
    var overlayPos by remember(scene.id, scene.overlayPosition) { mutableStateOf(scene.overlayPosition) }
    var subtitleText by remember(scene.id, scene.subtitleText) { mutableStateOf(scene.subtitleText) }
    val maxDur = scene.durationSeconds.coerceAtLeast(2L).toFloat()
    var trimRange by remember(scene.id, scene.trimStartSec, scene.trimEndSec, scene.durationSeconds) {
        mutableStateOf(
            scene.trimStartSec.coerceIn(0L, scene.durationSeconds - 1L).toFloat()..
                scene.trimEndSec.coerceIn(1L, scene.durationSeconds).toFloat()
        )
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.35f)),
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
                    text = "Edit Scene #${scene.sceneNumber}: ${scene.title}",
                    style = MaterialTheme.typography.titleSmall,
                    color = ElectricBlueBright,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row {
                    IconButton(onClick = onMoveLeft, enabled = canMoveLeft, modifier = Modifier.testTag("scene_move_left")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Move scene earlier")
                    }
                    IconButton(onClick = onMoveRight, enabled = canMoveRight, modifier = Modifier.testTag("scene_move_right")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Move scene later")
                    }
                    IconButton(onClick = onSplit, modifier = Modifier.testTag("scene_split_button")) {
                        Icon(Icons.Default.ContentCut, contentDescription = "Split scene")
                    }
                    if (canDelete) {
                        IconButton(onClick = onDelete, modifier = Modifier.testTag("scene_delete_button")) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete scene", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            if (scene.status == "FAILED") {
                OutlinedButton(onClick = onRetry, enabled = !isBusy, shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Retry Generating Frame")
                }
            }

            // Duration quick pills
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Clip Length:", style = MaterialTheme.typography.labelMedium)
                listOf(4L, 6L, 10L, 15L).forEach { sec ->
                    FilterChip(
                        selected = scene.durationSeconds == sec,
                        onClick = { onUpdateDuration(sec) },
                        label = { Text("${sec}s") }
                    )
                }
            }

            // Trim Range Slider
            val startSec = trimRange.start.toLong().coerceIn(0L, (scene.durationSeconds - 1L).coerceAtLeast(0L))
            val endSec = trimRange.endInclusive.toLong().coerceIn(startSec + 1L, scene.durationSeconds.coerceAtLeast(1L))
            Text(
                text = "Trim Range: ${startSec}s – ${endSec}s (Active: ${endSec - startSec}s)",
                style = MaterialTheme.typography.labelMedium
            )
            RangeSlider(
                value = trimRange,
                onValueChange = { range ->
                    if (range.endInclusive - range.start >= 1f) {
                        trimRange = range
                    }
                },
                valueRange = 0f..maxDur,
                onValueChangeFinished = {
                    val s = trimRange.start.toLong().coerceIn(0L, (scene.durationSeconds - 1L).coerceAtLeast(0L))
                    val e = trimRange.endInclusive.toLong().coerceIn(s + 1L, scene.durationSeconds.coerceAtLeast(1L))
                    onUpdateTrim(s, e)
                },
                modifier = Modifier.testTag("scene_trim_slider")
            )

            // Transition Selector
            Text("Transition In", style = MaterialTheme.typography.labelMedium)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(VideoStudioCatalog.transitions) { _, (code, label) ->
                    FilterChip(
                        selected = scene.transitionType == code,
                        onClick = { onUpdateTransition(code) },
                        label = { Text(label) }
                    )
                }
            }

            // Text Overlay & Subtitle Editor
            OutlinedTextField(
                value = overlayText,
                onValueChange = { overlayText = it },
                label = { Text("Text Overlay (shown on video)") },
                placeholder = { Text("e.g., CHAPTER 01 • MARS HORIZON") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("scene_overlay_input")
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Overlay Position:", style = MaterialTheme.typography.labelMedium)
                VideoStudioCatalog.overlayPositions.forEach { (code, label) ->
                    FilterChip(
                        selected = overlayPos == code,
                        onClick = { overlayPos = code },
                        label = { Text(label) }
                    )
                }
            }

            OutlinedTextField(
                value = subtitleText,
                onValueChange = { subtitleText = it },
                label = { Text("Subtitle Caption") },
                maxLines = 2,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = { onUpdateOverlay(overlayText, overlayPos, subtitleText) },
                colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = Color.White),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("save_overlay_button")
            ) {
                Text("Apply Text Overlay & Caption")
            }
        }
    }
}
