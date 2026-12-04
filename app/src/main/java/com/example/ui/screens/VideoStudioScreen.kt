package com.example.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.VideoJob
import com.example.data.VideoScene
import com.example.data.VideoStudioCatalog
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.ElectricCyan
import com.example.video.DeviceVideoCapabilities
import com.example.viewmodel.VideoStudioUiState

@Composable
fun VideoStudioScreen(
    state: VideoStudioUiState,
    jobs: List<VideoJob>,
    activeScenes: List<VideoScene>,
    backendUrl: String,
    isSpeaking: Boolean,
    onInitHardware: () -> Unit,
    onRefreshProvider: (String) -> Unit,
    onUpdateConfig: (
        mode: String?,
        aspectRatio: String?,
        resolution: String?,
        durationMinutes: Int?,
        voiceLanguage: String?,
        musicMood: String?,
        musicVolume: Float?,
        subtitlesEnabled: Boolean?,
        fastPreset: Boolean?
    ) -> Unit,
    onSetReferenceImage: (Bitmap?) -> Unit,
    onGenerateAiVideo: (String) -> Unit,
    onCreateLocalPhotoProject: (String, List<Uri>) -> Unit,
    onAddPhotoScene: (VideoJob, List<VideoScene>, Uri) -> Unit,
    onCancelGeneration: () -> Unit,
    onSelectJob: (String?) -> Unit,
    onSelectScene: (String?) -> Unit,
    onUpdateTrim: (VideoJob, VideoScene, Long, Long) -> Unit,
    onUpdateDuration: (VideoJob, VideoScene, Long) -> Unit,
    onUpdateTransition: (VideoJob, VideoScene, String) -> Unit,
    onUpdateOverlay: (VideoJob, VideoScene, String, String, String) -> Unit,
    onSplitScene: (VideoJob, List<VideoScene>, VideoScene) -> Unit,
    onMoveScene: (VideoJob, List<VideoScene>, String, Int) -> Unit,
    onDeleteScene: (VideoJob, List<VideoScene>, String) -> Unit,
    onRetryScene: (VideoJob, VideoScene) -> Unit,
    onResumeJob: (VideoJob, List<VideoScene>) -> Unit,
    onUpdateProjectSettings: (
        VideoJob,
        musicMood: String?,
        musicVolume: Float?,
        subtitlesEnabled: Boolean?,
        resolution: String?,
        aspectRatio: String?,
        fastPreset: Boolean?
    ) -> Unit,
    onRenderMp4: (VideoJob, List<VideoScene>) -> Unit,
    onDeleteJob: (String) -> Unit,
    onNarrateScript: (String, String) -> Unit,
    onStopNarration: () -> Unit,
    onStatusMessage: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Create, 1 = Timeline Editor, 2 = Projects
    var promptText by remember { mutableStateOf("") }
    var localProjectTitle by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        onInitHardware()
    }
    LaunchedEffect(backendUrl) {
        onRefreshProvider(backendUrl)
    }

    val activeJob = remember(jobs, state.activeJobId) {
        jobs.firstOrNull { it.id == state.activeJobId } ?: jobs.firstOrNull()
    }

    // Auto-select first job so Timeline Editor is populated immediately
    LaunchedEffect(activeJob?.id) {
        if (state.activeJobId == null && activeJob != null) {
            onSelectJob(activeJob.id)
        }
    }

    // Single photo picker for AI Image-to-Video reference
    val refImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val bmp = DeviceVideoCapabilities.decodeSampledBitmapFromUri(context, uri, 1024, 1024)
            onSetReferenceImage(bmp)
        }
    }

    // Multi-photo picker for 100% Local Image-to-Video timeline project (unlimited scenes)
    val localMultiPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onCreateLocalPhotoProject(localProjectTitle, uris)
            selectedTab = 1
        }
    }

    val allow1080p = state.deviceProfile?.supports1080p ?: true

    Column(modifier = modifier.fillMaxSize()) {
        // Header + Tabs
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "ORION Video Studio",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = state.deviceProfile?.hardwareSummary ?: "On-Device H.264 MP4 Editor & AI Storyboard",
                style = MaterialTheme.typography.bodySmall,
                color = ElectricCyan
            )
        }

        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Create") },
                modifier = Modifier.testTag("video_tab_create")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Timeline") },
                modifier = Modifier.testTag("video_tab_timeline")
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text("Projects (${jobs.size})") },
                modifier = Modifier.testTag("video_tab_projects")
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Live Progress & Status Banner
            if (state.isBusy) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ElectricBlue.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = state.stageMessage.ifBlank { "Processing..." },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ElectricBlueBright,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(
                                    onClick = onCancelGeneration,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Stop")
                                }
                            }
                            LinearProgressIndicator(
                                progress = { state.liveProgress.coerceIn(0.02f, 1f) },
                                color = ElectricBlue,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            state.errorMessage?.let { err ->
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            state.statusMessage?.let { msg ->
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ElectricBlue.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Text(
                                text = "Dismiss",
                                style = MaterialTheme.typography.labelMedium,
                                color = ElectricBlueBright,
                                modifier = Modifier.clickable { onStatusMessage(null) }
                            )
                        }
                    }
                }
            }

            when (selectedTab) {
                0 -> {
                    // TAB 0: CREATE (AI Text-to-Video, AI Image-to-Video, OR 100% Local Photo Timeline)
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = "AI Video Generator",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = ElectricBlueBright
                                )

                                // Mode Selector
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(
                                        "TEXT_TO_VIDEO" to "Text-to-Video",
                                        "IMAGE_TO_VIDEO" to "Image-to-Video",
                                        "STORY_TO_VIDEO" to "Story"
                                    ).forEach { (code, label) ->
                                        FilterChip(
                                            selected = state.mode == code,
                                            onClick = { onUpdateConfig(code, null, null, null, null, null, null, null, null) },
                                            label = { Text(label) },
                                            modifier = Modifier.testTag("video_mode_${code.lowercase()}")
                                        )
                                    }
                                }

                                // Reference image picker for Image-to-Video
                                if (state.mode == "IMAGE_TO_VIDEO") {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                refImagePicker.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.testTag("pick_reference_image_button")
                                        ) {
                                            Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (state.referenceImage != null) "Change Reference Photo" else "Pick Reference Photo")
                                        }
                                        state.referenceImage?.let { bmp ->
                                            Image(
                                                bitmap = bmp.asImageBitmap(),
                                                contentDescription = "Reference frame",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                            )
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = promptText,
                                    onValueChange = { promptText = it },
                                    label = { Text("Describe your video concept or story") },
                                    placeholder = { Text("e.g., A futuristic journey across Neo-Tokyo and Mars colonies at dusk...") },
                                    minLines = 3,
                                    maxLines = 5,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth().testTag("video_prompt_input")
                                )

                                // Format & Resolution
                                Text("Aspect Ratio & Quality", style = MaterialTheme.typography.labelMedium)
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(listOf("16:9", "9:16", "1:1")) { ratio ->
                                        FilterChip(
                                            selected = state.aspectRatio == ratio,
                                            onClick = { onUpdateConfig(null, ratio, null, null, null, null, null, null, null) },
                                            label = { Text(ratio) }
                                        )
                                    }
                                    items(listOf("480p", "720p", "1080p")) { res ->
                                        val enabled = res != "1080p" || allow1080p
                                        FilterChip(
                                            selected = state.resolution == res,
                                            enabled = enabled,
                                            onClick = {
                                                onUpdateConfig(null, null, res, null, null, null, null, null, res == "480p")
                                            },
                                            label = { Text(if (res == "1080p" && !allow1080p) "1080p (HW N/A)" else res) }
                                        )
                                    }
                                }

                                // Narration Language & Music Mood
                                Text("Narration Language & Background Music", style = MaterialTheme.typography.labelMedium)
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(listOf("EN" to "English", "HI" to "Hindi", "HINGLISH" to "Hinglish")) { (code, label) ->
                                        FilterChip(
                                            selected = state.voiceLanguage == code,
                                            onClick = { onUpdateConfig(null, null, null, null, code, null, null, null, null) },
                                            label = { Text(label) }
                                        )
                                    }
                                    items(VideoStudioCatalog.musicMoods) { (code, label) ->
                                        FilterChip(
                                            selected = state.musicMood == code,
                                            onClick = { onUpdateConfig(null, null, null, null, null, code, null, null, null) },
                                            label = { Text(label) }
                                        )
                                    }
                                }

                                Button(
                                    onClick = {
                                        onGenerateAiVideo(promptText)
                                        selectedTab = 1
                                    },
                                    enabled = !state.isBusy && promptText.isNotBlank(),
                                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = Color.White),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("generate_video_button")
                                ) {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Generate Multi-Scene Video", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }

                    // 100% Local Offline Image-to-Video Studio Card (Works with ZERO cloud backend!)
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = ElectricCyan)
                                    Text("Local Photo-to-Video Editor", style = MaterialTheme.typography.titleMedium)
                                }
                                Text(
                                    text = "Build a multi-scene MP4 directly from your device photos with trimming, splitting, transitions, text overlays, and embedded music — works locally without any cloud backend.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedTextField(
                                    value = localProjectTitle,
                                    onValueChange = { localProjectTitle = it },
                                    label = { Text("Project Title (optional)") },
                                    placeholder = { Text("e.g., Summer Highlights") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedButton(
                                    onClick = {
                                        localMultiPhotoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    enabled = !state.isBusy,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("create_local_video_button")
                                ) {
                                    Icon(Icons.Default.MovieCreation, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Pick Photos & Open Timeline Editor")
                                }
                            }
                        }
                    }

                    // Provider & Hardware Capabilities Transparency Card
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.Memory, contentDescription = null, tint = ElectricBlueBright)
                                    Text(state.localProvider.name, style = MaterialTheme.typography.titleSmall)
                                }
                                Text(
                                    text = "${state.localProvider.resolutionLabel} • ${state.localProvider.costDisclosure}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                state.remoteProvider?.let { remote ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            if (remote.available) Icons.Default.CloudDone else Icons.Default.CloudOff,
                                            contentDescription = null,
                                            tint = if (remote.available) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(remote.name, style = MaterialTheme.typography.titleSmall)
                                    }
                                    Text(
                                        text = "${remote.statusDetail}\n${remote.costDisclosure}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                1 -> {
                    // TAB 1: FULL TIMELINE EDITOR & PREVIEW
                    if (activeJob == null) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Default.MovieCreation, contentDescription = null, tint = ElectricBlueBright, modifier = Modifier.size(36.dp))
                                    Text("No Active Video Project", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Generate an AI storyboard or pick local photos on the Create tab to launch the timeline editor.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(onClick = { selectedTab = 0 }) {
                                        Text("Go to Create")
                                    }
                                }
                            }
                        }
                    } else {
                        item {
                            VideoTimelineEditorSection(
                                job = activeJob,
                                scenes = activeScenes,
                                selectedSceneId = state.selectedSceneId,
                                allow1080p = allow1080p,
                                isBusy = state.isBusy,
                                isSpeaking = isSpeaking,
                                onSelectScene = onSelectScene,
                                onAddPhotoScene = { uri -> onAddPhotoScene(activeJob, activeScenes, uri) },
                                onUpdateTrim = { sc, s, e -> onUpdateTrim(activeJob, sc, s, e) },
                                onUpdateDuration = { sc, d -> onUpdateDuration(activeJob, sc, d) },
                                onUpdateTransition = { sc, tr -> onUpdateTransition(activeJob, sc, tr) },
                                onUpdateOverlay = { sc, ov, pos, sub -> onUpdateOverlay(activeJob, sc, ov, pos, sub) },
                                onSplitScene = { sc -> onSplitScene(activeJob, activeScenes, sc) },
                                onMoveScene = { id, delta -> onMoveScene(activeJob, activeScenes, id, delta) },
                                onDeleteScene = { id -> onDeleteScene(activeJob, activeScenes, id) },
                                onRetryScene = { sc -> onRetryScene(activeJob, sc) },
                                onResumeJob = { onResumeJob(activeJob, activeScenes) },
                                onUpdateProjectSettings = { m, v, sub, res, ar, fast ->
                                    onUpdateProjectSettings(activeJob, m, v, sub, res, ar, fast)
                                },
                                onRenderMp4 = { onRenderMp4(activeJob, activeScenes) },
                                onNarrateScript = onNarrateScript,
                                onStopNarration = onStopNarration,
                                onStatusMessage = { msg -> onStatusMessage(msg) }
                            )
                        }
                    }
                }

                2 -> {
                    // TAB 2: SAVED FIRESTORE PROJECTS
                    if (jobs.isEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Your cloud-synced video projects will appear here.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(20.dp)
                                )
                            }
                        }
                    } else {
                        items(jobs, key = { it.id }) { job ->
                            val isSelected = job.id == activeJob?.id
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) ElectricBlue else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSelectJob(job.id)
                                        selectedTab = 1
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = job.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${job.status} • ${job.sceneCount} scenes • ${job.resolution} (${job.aspectRatio}) • ${job.musicMood}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ElectricCyan
                                        )
                                        if (job.errorMessage.isNotBlank()) {
                                            Text(
                                                text = job.errorMessage,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.error,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    IconButton(onClick = { onDeleteJob(job.id) }) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "Delete video project",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
