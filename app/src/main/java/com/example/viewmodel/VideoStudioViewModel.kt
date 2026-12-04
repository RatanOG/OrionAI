package com.example.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.ai.CustomImageEndpointClient
import com.example.ai.ImageAspectOption
import com.example.ai.ImageStudioPreset
import com.example.ai.OrionAiEngine
import com.example.data.OrionRepository
import com.example.data.VideoJob
import com.example.data.VideoScene
import com.example.media.LocalProviderPrefs
import com.example.video.DeviceVideoCapabilities
import com.example.video.DeviceVideoProfile
import com.example.video.RemoteVeoClient
import com.example.video.RenderSpec
import com.example.video.VideoEncoderMuxer
import com.example.video.VideoProviderCapability
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private const val VIDEO_TAG = "VideoStudioVM"

data class VideoStudioUiState(
    val mode: String = "TEXT_TO_VIDEO",
    val aspectRatio: String = "16:9",
    val resolution: String = "720p",
    val durationMinutes: Int = 1,
    val voiceLanguage: String = "EN",
    val musicMood: String = "CINEMATIC",
    val musicVolume: Float = 0.35f,
    val subtitlesEnabled: Boolean = true,
    val fastPreset: Boolean = false,
    val referenceImage: Bitmap? = null,
    val activeJobId: String? = null,
    val selectedSceneId: String? = null,
    val isBusy: Boolean = false,
    val liveProgress: Float = 0f,
    val stageMessage: String = "",
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val deviceProfile: DeviceVideoProfile? = null,
    val localProvider: VideoProviderCapability = RemoteVeoClient().defaultLocalStudioCapability(null),
    val remoteProvider: VideoProviderCapability? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class VideoStudioViewModel(
    private val repository: OrionRepository,
    private val currentUserId: String,
    private val aiEngine: OrionAiEngine = OrionAiEngine(),
    private val remoteVeoClient: RemoteVeoClient = RemoteVeoClient(),
    private val customImageClient: CustomImageEndpointClient = CustomImageEndpointClient()
) : ViewModel() {

    private val _uiState = MutableStateFlow(VideoStudioUiState())
    val uiState: StateFlow<VideoStudioUiState> = _uiState.asStateFlow()

    private val _activeJobId = MutableStateFlow<String?>(null)
    private var pipelineJob: Job? = null

    val videoJobs: StateFlow<List<VideoJob>> = repository.observeVideoJobs(currentUserId)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeScenes: StateFlow<List<VideoScene>> = _activeJobId
        .flatMapLatest { jobId ->
            if (jobId.isNullOrBlank()) flowOf(emptyList())
            else repository.observeVideoScenes(currentUserId, jobId).catch { emit(emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun initializeHardwareProfile(context: Context, backendUrl: String) {
        if (_uiState.value.deviceProfile != null) return
        val profile = DeviceVideoCapabilities.inspect(context.applicationContext)
        _uiState.value = _uiState.value.copy(
            deviceProfile = profile,
            resolution = profile.recommendedResolution,
            fastPreset = profile.isLowRamDevice,
            localProvider = remoteVeoClient.defaultLocalStudioCapability(profile)
        )
        refreshRemoteProvider(backendUrl)
    }

    fun refreshRemoteProvider(backendUrl: String) {
        viewModelScope.launch {
            val remote = remoteVeoClient.probeBackend(backendUrl)
            _uiState.value = _uiState.value.copy(remoteProvider = remote)
        }
    }

    fun updateConfig(
        mode: String? = null,
        aspectRatio: String? = null,
        resolution: String? = null,
        durationMinutes: Int? = null,
        voiceLanguage: String? = null,
        musicMood: String? = null,
        musicVolume: Float? = null,
        subtitlesEnabled: Boolean? = null,
        fastPreset: Boolean? = null
    ) {
        val current = _uiState.value
        val allow1080 = current.deviceProfile?.supports1080p ?: true
        val safeResolution = when {
            resolution == "1080p" && !allow1080 -> "720p"
            resolution != null -> resolution
            else -> current.resolution
        }
        _uiState.value = current.copy(
            mode = mode ?: current.mode,
            aspectRatio = aspectRatio ?: current.aspectRatio,
            resolution = safeResolution,
            durationMinutes = durationMinutes ?: current.durationMinutes,
            voiceLanguage = voiceLanguage ?: current.voiceLanguage,
            musicMood = musicMood ?: current.musicMood,
            musicVolume = musicVolume?.coerceIn(0f, 1f) ?: current.musicVolume,
            subtitlesEnabled = subtitlesEnabled ?: current.subtitlesEnabled,
            fastPreset = fastPreset ?: current.fastPreset
        )
    }

    fun setReferenceImage(bitmap: Bitmap?) {
        _uiState.value = _uiState.value.copy(referenceImage = bitmap)
    }

    fun selectJob(jobId: String?) {
        _activeJobId.value = jobId
        _uiState.value = _uiState.value.copy(activeJobId = jobId, selectedSceneId = null)
    }

    fun selectScene(sceneId: String?) {
        _uiState.value = _uiState.value.copy(selectedSceneId = sceneId)
    }

    fun setStatusMessage(msg: String?) {
        _uiState.value = _uiState.value.copy(statusMessage = msg)
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
    }

    fun cancelActiveGeneration() {
        pipelineJob?.cancel()
        pipelineJob = null
        _uiState.value = _uiState.value.copy(
            isBusy = false,
            stageMessage = "Stopped.",
            statusMessage = "Generation paused. You can resume or edit scenes anytime."
        )
    }

    // --- 1. AI TEXT-TO-VIDEO & IMAGE-TO-VIDEO GENERATION ---

    fun startAiVideoGeneration(context: Context, promptText: String, backendUrl: String) {
        val cleanPrompt = promptText.trim()
        if (cleanPrompt.isEmpty() || _uiState.value.isBusy) return
        val cfg = _uiState.value
        val appCtx = context.applicationContext

        pipelineJob?.cancel()
        pipelineJob = viewModelScope.launch {
            _uiState.value = cfg.copy(
                isBusy = true,
                liveProgress = 0.05f,
                stageMessage = "Planning scenes & storyboard...",
                errorMessage = null,
                statusMessage = null
            )

            // Optional: dispatch to authorized Cloud Veo backend if configured & healthy
            if (backendUrl.isNotBlank() && cfg.remoteProvider?.available == true) {
                remoteVeoClient.submitRemoteJob(
                    baseUrl = backendUrl,
                    prompt = cleanPrompt,
                    aspectRatio = cfg.aspectRatio,
                    resolution = cfg.resolution,
                    durationMinutes = cfg.durationMinutes,
                    voiceLanguage = cfg.voiceLanguage
                ).onSuccess { remoteId ->
                    _uiState.value = _uiState.value.copy(
                        statusMessage = "Dispatched Cloud Veo job ($remoteId) alongside local timeline."
                    )
                }.onFailure { err ->
                    Log.w(VIDEO_TAG, "Cloud Veo dispatch failed; continuing locally: ${err.message}")
                }
            }

            val jobIdResult = repository.createVideoJob(
                userId = currentUserId,
                title = cleanPrompt.take(48),
                prompt = cleanPrompt,
                mode = cfg.mode,
                aspectRatio = cfg.aspectRatio,
                resolution = cfg.resolution,
                durationMinutes = cfg.durationMinutes.toLong(),
                voiceLanguage = cfg.voiceLanguage,
                musicMood = cfg.musicMood,
                musicVolume = cfg.musicVolume.toDouble(),
                subtitlesEnabled = cfg.subtitlesEnabled,
                fastPreset = cfg.fastPreset,
                providerName = if (cfg.remoteProvider?.available == true) "ORION Studio + Cloud Veo" else "ORION Studio Engine",
                initialStatus = "PLANNING"
            )

            val jobId = jobIdResult.getOrElse { err ->
                _uiState.value = _uiState.value.copy(
                    isBusy = false,
                    errorMessage = err.localizedMessage ?: "Failed to create video project."
                )
                return@launch
            }

            selectJob(jobId)

            try {
                val planned = aiEngine.planVideoScript(
                    prompt = cleanPrompt,
                    mode = cfg.mode,
                    durationMinutes = cfg.durationMinutes,
                    voiceLanguage = cfg.voiceLanguage,
                    musicMood = cfg.musicMood,
                    fastPreset = cfg.fastPreset,
                    referenceImage = if (cfg.mode == "IMAGE_TO_VIDEO") cfg.referenceImage else null
                )

                val initialScenes = planned.scenes.mapIndexed { idx, s ->
                    val dur = s.durationSeconds.toLong().coerceIn(3L, 20L)
                    VideoScene(
                        userId = currentUserId,
                        jobId = jobId,
                        sceneNumber = (idx + 1L),
                        title = s.title,
                        visualPrompt = s.visualPrompt,
                        narrationText = s.narrationText,
                        subtitleText = s.subtitleText,
                        overlayText = s.overlayText,
                        overlayPosition = "TOP",
                        transitionType = s.transitionType,
                        durationSeconds = dur,
                        trimStartSec = 0L,
                        trimEndSec = dur,
                        status = "PENDING"
                    )
                }

                repository.updateVideoJob(
                    userId = currentUserId,
                    jobId = jobId,
                    title = planned.title,
                    status = "GENERATING_SCENES",
                    progressPercent = 18L,
                    sceneCount = initialScenes.size.toLong(),
                    scriptSummary = planned.summary
                )

                val savedScenes = repository.saveVideoScenes(currentUserId, jobId, initialScenes)
                    .getOrThrow()

                if (savedScenes.isNotEmpty()) {
                    _uiState.value = _uiState.value.copy(selectedSceneId = savedScenes.first().id)
                }

                generateFramesAndCompile(
                    context = appCtx,
                    jobId = jobId,
                    title = planned.title,
                    aspectRatio = cfg.aspectRatio,
                    resolution = cfg.resolution,
                    musicMood = cfg.musicMood,
                    musicVolume = cfg.musicVolume,
                    subtitlesEnabled = cfg.subtitlesEnabled,
                    fastPreset = cfg.fastPreset,
                    scenes = savedScenes,
                    referenceBitmap = if (cfg.mode == "IMAGE_TO_VIDEO") cfg.referenceImage else null
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(VIDEO_TAG, "Video generation failed", e)
                repository.updateVideoJob(
                    userId = currentUserId,
                    jobId = jobId,
                    status = "FAILED",
                    errorMessage = e.localizedMessage ?: "Generation failed."
                )
                _uiState.value = _uiState.value.copy(
                    isBusy = false,
                    errorMessage = e.localizedMessage ?: "Video generation failed."
                )
            }
        }
    }

    // --- 2. 100% LOCAL PHOTO / IMAGE-TO-VIDEO PROJECT CREATION (NO CLOUD AI OR VEO REQUIRED) ---

    fun createLocalPhotoProject(context: Context, projectTitle: String, imageUris: List<Uri>) {
        if (imageUris.isEmpty() || _uiState.value.isBusy) return
        val cfg = _uiState.value
        val appCtx = context.applicationContext

        viewModelScope.launch {
            _uiState.value = cfg.copy(
                isBusy = true,
                liveProgress = 0.15f,
                stageMessage = "Importing ${imageUris.size} photos for local timeline...",
                errorMessage = null
            )

            val cleanTitle = projectTitle.trim().ifBlank { "Local Studio Project" }
            val jobId = repository.createVideoJob(
                userId = currentUserId,
                title = cleanTitle,
                prompt = "Local Image-to-Video timeline (${imageUris.size} scenes)",
                mode = "IMAGE_TO_VIDEO",
                aspectRatio = cfg.aspectRatio,
                resolution = cfg.resolution,
                durationMinutes = 1L,
                voiceLanguage = cfg.voiceLanguage,
                musicMood = cfg.musicMood,
                musicVolume = cfg.musicVolume.toDouble(),
                subtitlesEnabled = cfg.subtitlesEnabled,
                fastPreset = cfg.fastPreset,
                providerName = "ORION Local Studio",
                initialStatus = "EDITING"
            ).getOrElse { err ->
                _uiState.value = _uiState.value.copy(
                    isBusy = false,
                    errorMessage = err.localizedMessage ?: "Could not create local project."
                )
                return@launch
            }

            selectJob(jobId)

            val projectDir = File(appCtx.filesDir, "orion_videos/$jobId").apply { mkdirs() }
            val scenesToSave = withContext(Dispatchers.IO) {
                imageUris.mapIndexedNotNull { idx, uri ->
                    val bmp = DeviceVideoCapabilities.decodeSampledBitmapFromUri(appCtx, uri, 1280, 1280)
                        ?: return@mapIndexedNotNull null
                    val frameFile = File(projectDir, "local_scene_${System.currentTimeMillis()}_$idx.jpg")
                    FileOutputStream(frameFile).use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                    bmp.recycle()
                    VideoScene(
                        userId = currentUserId,
                        jobId = jobId,
                        sceneNumber = idx + 1L,
                        title = "Scene ${idx + 1}",
                        visualPrompt = "Imported local image ${idx + 1}",
                        narrationText = "Scene ${idx + 1}",
                        subtitleText = "",
                        overlayText = if (idx == 0) cleanTitle else "",
                        overlayPosition = "TOP",
                        transitionType = if (idx == 0) "ZOOM_IN" else "CROSSFADE",
                        durationSeconds = 5L,
                        trimStartSec = 0L,
                        trimEndSec = 5L,
                        status = "READY",
                        localFramePath = frameFile.absolutePath
                    )
                }
            }

            if (scenesToSave.isEmpty()) {
                _uiState.value = _uiState.value.copy(
                    isBusy = false,
                    errorMessage = "Could not decode selected images."
                )
                return@launch
            }

            val persisted = repository.saveVideoScenes(currentUserId, jobId, scenesToSave).getOrElse {
                _uiState.value = _uiState.value.copy(
                    isBusy = false,
                    errorMessage = it.localizedMessage ?: "Failed to save scenes."
                )
                return@launch
            }

            repository.updateVideoJob(
                userId = currentUserId,
                jobId = jobId,
                status = "EDITING",
                progressPercent = 65L,
                sceneCount = persisted.size.toLong(),
                completedScenes = persisted.size.toLong()
            )

            _uiState.value = _uiState.value.copy(
                isBusy = false,
                liveProgress = 1f,
                selectedSceneId = persisted.firstOrNull()?.id,
                stageMessage = "Ready to edit & export MP4",
                statusMessage = "Loaded ${persisted.size} scenes into Timeline Editor."
            )
        }
    }

    fun addLocalPhotoScene(context: Context, job: VideoJob, currentScenes: List<VideoScene>, imageUri: Uri) {
        val appCtx = context.applicationContext
        viewModelScope.launch {
            val projectDir = File(appCtx.filesDir, "orion_videos/${job.id}").apply { mkdirs() }
            val frameFile = withContext(Dispatchers.IO) {
                val bmp = DeviceVideoCapabilities.decodeSampledBitmapFromUri(appCtx, imageUri, 1280, 1280)
                    ?: return@withContext null
                val out = File(projectDir, "added_scene_${System.currentTimeMillis()}.jpg")
                FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                bmp.recycle()
                out
            } ?: run {
                _uiState.value = _uiState.value.copy(errorMessage = "Could not decode selected photo.")
                return@launch
            }

            val nextNumber = (currentScenes.maxOfOrNull { it.sceneNumber } ?: 0L) + 1L
            val newScene = VideoScene(
                userId = currentUserId,
                jobId = job.id,
                sceneNumber = nextNumber,
                title = "Scene $nextNumber",
                visualPrompt = "User imported photo",
                narrationText = "Scene $nextNumber",
                subtitleText = "",
                overlayText = "",
                overlayPosition = "TOP",
                transitionType = "CROSSFADE",
                durationSeconds = 5L,
                trimStartSec = 0L,
                trimEndSec = 5L,
                status = "READY",
                localFramePath = frameFile.absolutePath
            )

            repository.addVideoScene(currentUserId, job.id, newScene)
                .onSuccess { newId ->
                    val newCount = currentScenes.size + 1L
                    val readyCount = currentScenes.count { it.status == "READY" } + 1L
                    repository.updateVideoJob(
                        userId = currentUserId,
                        jobId = job.id,
                        sceneCount = newCount,
                        completedScenes = readyCount
                    )
                    _uiState.value = _uiState.value.copy(
                        selectedSceneId = newId,
                        statusMessage = "Added photo scene to timeline."
                    )
                }
                .onFailure {
                    _uiState.value = _uiState.value.copy(errorMessage = it.localizedMessage)
                }
        }
    }

    // --- 3. TIMELINE EDITING (TRIM, SPLIT, REORDER, TRANSITIONS, TEXT OVERLAYS, DELETE) ---

    fun updateSceneTrim(job: VideoJob, scene: VideoScene, trimStart: Long, trimEnd: Long) {
        val dur = scene.durationSeconds.coerceAtLeast(2L)
        val safeStart = trimStart.coerceIn(0L, dur - 1L)
        val safeEnd = trimEnd.coerceIn(safeStart + 1L, dur)
        viewModelScope.launch {
            repository.updateVideoScene(
                userId = currentUserId,
                jobId = job.id,
                sceneId = scene.id,
                trimStartSec = safeStart,
                trimEndSec = safeEnd
            ).onSuccess {
                _uiState.value = _uiState.value.copy(
                    statusMessage = "Trimmed ${scene.title} to ${safeEnd - safeStart}s (${safeStart}s–${safeEnd}s)."
                )
            }.onFailure {
                _uiState.value = _uiState.value.copy(errorMessage = it.localizedMessage)
            }
        }
    }

    fun updateSceneDuration(job: VideoJob, scene: VideoScene, newDurationSec: Long) {
        val safeDur = newDurationSec.coerceIn(2L, 30L)
        val safeStart = scene.trimStartSec.coerceIn(0L, safeDur - 1L)
        val safeEnd = safeDur
        viewModelScope.launch {
            repository.updateVideoScene(
                userId = currentUserId,
                jobId = job.id,
                sceneId = scene.id,
                durationSeconds = safeDur,
                trimStartSec = safeStart,
                trimEndSec = safeEnd
            )
        }
    }

    fun updateSceneTransition(job: VideoJob, scene: VideoScene, transitionType: String) {
        viewModelScope.launch {
            repository.updateVideoScene(
                userId = currentUserId,
                jobId = job.id,
                sceneId = scene.id,
                transitionType = transitionType
            ).onSuccess {
                _uiState.value = _uiState.value.copy(statusMessage = "Transition updated to $transitionType.")
            }
        }
    }

    fun updateSceneOverlay(
        job: VideoJob,
        scene: VideoScene,
        overlayText: String,
        overlayPosition: String,
        subtitleText: String
    ) {
        viewModelScope.launch {
            repository.updateVideoScene(
                userId = currentUserId,
                jobId = job.id,
                sceneId = scene.id,
                overlayText = overlayText,
                overlayPosition = overlayPosition,
                subtitleText = subtitleText
            ).onSuccess {
                _uiState.value = _uiState.value.copy(statusMessage = "Text overlay & caption saved.")
            }.onFailure {
                _uiState.value = _uiState.value.copy(errorMessage = it.localizedMessage)
            }
        }
    }

    fun splitScene(job: VideoJob, scenes: List<VideoScene>, target: VideoScene) {
        val ordered = scenes.sortedBy { it.sceneNumber }
        val idx = ordered.indexOfFirst { it.id == target.id }
        if (idx < 0) return

        val effectiveDur = target.effectiveDurationSeconds()
        if (effectiveDur < 2L) {
            _uiState.value = _uiState.value.copy(
                statusMessage = "Scene must be at least 2 seconds long to split."
            )
            return
        }

        val firstHalfDur = (effectiveDur / 2L).coerceAtLeast(1L)
        val secondHalfDur = (effectiveDur - firstHalfDur).coerceAtLeast(1L)

        viewModelScope.launch {
            // Update original scene to first half
            repository.updateVideoScene(
                userId = currentUserId,
                jobId = job.id,
                sceneId = target.id,
                durationSeconds = firstHalfDur,
                trimStartSec = 0L,
                trimEndSec = firstHalfDur
            )

            // Create second half right after original
            val partTwo = target.copy(
                id = "",
                sceneNumber = target.sceneNumber + 1L,
                title = "${target.title} (Part 2)".take(120),
                durationSeconds = secondHalfDur,
                trimStartSec = 0L,
                trimEndSec = secondHalfDur
            )
            val newId = repository.addVideoScene(currentUserId, job.id, partTwo).getOrElse { err ->
                _uiState.value = _uiState.value.copy(errorMessage = err.localizedMessage)
                return@launch
            }

            // Reorder full list cleanly so sceneNumbers remain 1..N
            val newOrderIds = mutableListOf<String>()
            ordered.forEachIndexed { i, sc ->
                newOrderIds.add(sc.id)
                if (i == idx) newOrderIds.add(newId)
            }
            repository.reorderVideoScenes(currentUserId, job.id, newOrderIds)
            repository.updateVideoJob(
                userId = currentUserId,
                jobId = job.id,
                sceneCount = newOrderIds.size.toLong(),
                completedScenes = (ordered.count { it.status == "READY" } + if (target.status == "READY") 1 else 0).toLong()
            )
            _uiState.value = _uiState.value.copy(
                selectedSceneId = newId,
                statusMessage = "Split scene into ${firstHalfDur}s + ${secondHalfDur}s."
            )
        }
    }

    fun moveScene(job: VideoJob, scenes: List<VideoScene>, sceneId: String, delta: Int) {
        val ordered = scenes.sortedBy { it.sceneNumber }.toMutableList()
        val index = ordered.indexOfFirst { it.id == sceneId }
        val newIndex = index + delta
        if (index < 0 || newIndex !in ordered.indices) return

        val moved = ordered.removeAt(index)
        ordered.add(newIndex, moved)

        viewModelScope.launch {
            repository.reorderVideoScenes(currentUserId, job.id, ordered.map { it.id })
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        statusMessage = "Moved ${moved.title} to position #${newIndex + 1}."
                    )
                }
        }
    }

    fun deleteScene(job: VideoJob, scenes: List<VideoScene>, sceneId: String) {
        val remaining = scenes.sortedBy { it.sceneNumber }.filterNot { it.id == sceneId }
        viewModelScope.launch {
            repository.deleteVideoScene(currentUserId, job.id, sceneId).onSuccess {
                if (remaining.isNotEmpty()) {
                    repository.reorderVideoScenes(currentUserId, job.id, remaining.map { it.id })
                }
                repository.updateVideoJob(
                    userId = currentUserId,
                    jobId = job.id,
                    sceneCount = remaining.size.toLong(),
                    completedScenes = remaining.count { it.status == "READY" }.toLong()
                )
                _uiState.value = _uiState.value.copy(
                    selectedSceneId = remaining.firstOrNull()?.id,
                    statusMessage = "Scene removed from timeline."
                )
            }
        }
    }

    fun updateProjectSettings(
        job: VideoJob,
        musicMood: String? = null,
        musicVolume: Float? = null,
        subtitlesEnabled: Boolean? = null,
        resolution: String? = null,
        aspectRatio: String? = null,
        fastPreset: Boolean? = null
    ) {
        val allow1080 = _uiState.value.deviceProfile?.supports1080p ?: true
        val safeRes = if (resolution == "1080p" && !allow1080) "720p" else resolution
        viewModelScope.launch {
            repository.updateVideoJob(
                userId = currentUserId,
                jobId = job.id,
                musicMood = musicMood,
                musicVolume = musicVolume?.toDouble(),
                subtitlesEnabled = subtitlesEnabled,
                resolution = safeRes,
                aspectRatio = aspectRatio,
                fastPreset = fastPreset
            )
        }
    }

    // --- 4. RESUME, RETRY SCENE, AND ON-DEVICE MP4 + MUSIC EXPORT ---

    fun retrySingleScene(context: Context, job: VideoJob, scene: VideoScene) {
        val appCtx = context.applicationContext
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isBusy = true,
                stageMessage = "Regenerating Scene ${scene.sceneNumber}...",
                errorMessage = null
            )
            repository.updateVideoScene(currentUserId, job.id, scene.id, status = "GENERATING", errorMessage = "")
            val aspect = mapAspect(job.aspectRatio)
            val result = generateAndSaveFrame(appCtx, job.id, scene, aspect, null)
            result.onSuccess { path ->
                repository.updateVideoScene(currentUserId, job.id, scene.id, status = "READY", localFramePath = path, errorMessage = "")
                _uiState.value = _uiState.value.copy(
                    isBusy = false,
                    stageMessage = "Scene ${scene.sceneNumber} ready.",
                    statusMessage = "Scene ${scene.sceneNumber} regenerated. Tap Export MP4 to rebuild."
                )
            }.onFailure { err ->
                repository.updateVideoScene(
                    currentUserId,
                    job.id,
                    scene.id,
                    status = "FAILED",
                    errorMessage = err.localizedMessage ?: "Frame generation failed."
                )
                _uiState.value = _uiState.value.copy(
                    isBusy = false,
                    errorMessage = err.localizedMessage ?: "Scene retry failed."
                )
            }
        }
    }

    fun resumeJob(context: Context, job: VideoJob, scenes: List<VideoScene>) {
        if (_uiState.value.isBusy) return
        val appCtx = context.applicationContext
        pipelineJob?.cancel()
        pipelineJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isBusy = true,
                stageMessage = "Resuming unfinished scenes...",
                errorMessage = null
            )
            generateFramesAndCompile(
                context = appCtx,
                jobId = job.id,
                title = job.title,
                aspectRatio = job.aspectRatio,
                resolution = job.resolution,
                musicMood = job.musicMood,
                musicVolume = job.musicVolume.toFloat(),
                subtitlesEnabled = job.subtitlesEnabled,
                fastPreset = job.fastPreset,
                scenes = scenes,
                referenceBitmap = null
            )
        }
    }

    fun renderProjectToMp4(context: Context, job: VideoJob, scenes: List<VideoScene>) {
        if (_uiState.value.isBusy) return
        val appCtx = context.applicationContext
        val profile = _uiState.value.deviceProfile
        pipelineJob?.cancel()
        pipelineJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isBusy = true,
                liveProgress = 0.05f,
                stageMessage = "Encoding H.264 MP4 (${job.resolution}) + audio...",
                errorMessage = null
            )
            repository.updateVideoJob(currentUserId, job.id, status = "RENDERING", progressPercent = 82L)

            val outputDir = File(appCtx.filesDir, "orion_videos/${job.id}").apply { mkdirs() }
            val mp4File = File(outputDir, "orion_export_${System.currentTimeMillis()}.mp4")
            val srtFile = File(outputDir, "subtitles.srt")
            runCatching { VideoEncoderMuxer.writeSrtSubtitles(scenes, srtFile) }

            val renderResult = VideoEncoderMuxer.compileScenesToMp4(
                scenes = scenes,
                outputFile = mp4File,
                spec = RenderSpec(
                    aspectRatio = job.aspectRatio,
                    resolution = job.resolution,
                    subtitlesEnabled = job.subtitlesEnabled,
                    fastPreset = job.fastPreset,
                    musicMood = job.musicMood,
                    musicVolume = job.musicVolume.toFloat(),
                    lowRamMode = profile?.isLowRamDevice ?: false,
                    allow1080p = profile?.supports1080p ?: true
                ),
                onProgress = { p ->
                    _uiState.value = _uiState.value.copy(
                        liveProgress = p,
                        stageMessage = "Rendering MP4 ${(p * 100).toInt()}%..."
                    )
                }
            )

            renderResult.onSuccess { file ->
                repository.updateVideoJob(
                    userId = currentUserId,
                    jobId = job.id,
                    status = "COMPLETED",
                    progressPercent = 100L,
                    outputVideoPath = file.absolutePath,
                    errorMessage = ""
                )
                _uiState.value = _uiState.value.copy(
                    isBusy = false,
                    liveProgress = 1f,
                    stageMessage = "MP4 ready!",
                    statusMessage = "Exported ${job.resolution} MP4 with transitions, overlays & audio."
                )
            }.onFailure { err ->
                Log.e(VIDEO_TAG, "MP4 render failed", err)
                repository.updateVideoJob(
                    userId = currentUserId,
                    jobId = job.id,
                    status = "FAILED",
                    errorMessage = err.localizedMessage ?: "MP4 render failed."
                )
                _uiState.value = _uiState.value.copy(
                    isBusy = false,
                    errorMessage = err.localizedMessage ?: "MP4 export failed."
                )
            }
        }
    }

    fun deleteJob(jobId: String) {
        viewModelScope.launch {
            repository.deleteVideoJob(currentUserId, jobId).onSuccess {
                if (_activeJobId.value == jobId) selectJob(null)
                _uiState.value = _uiState.value.copy(statusMessage = "Video project deleted.")
            }
        }
    }

    private suspend fun generateFramesAndCompile(
        context: Context,
        jobId: String,
        title: String,
        aspectRatio: String,
        resolution: String,
        musicMood: String,
        musicVolume: Float,
        subtitlesEnabled: Boolean,
        fastPreset: Boolean,
        scenes: List<VideoScene>,
        referenceBitmap: Bitmap?
    ) {
        val aspect = mapAspect(aspectRatio)
        val profile = _uiState.value.deviceProfile
        // Low-RAM devices generate sequentially (1 permit) to keep peak heap minimal
        val permits = if (profile?.isLowRamDevice == true) 1 else 2
        val semaphore = Semaphore(permits = permits)
        var doneCount = scenes.count { it.status == "READY" && it.localFramePath.isNotBlank() && File(it.localFramePath).exists() }

        val updatedScenes = coroutineScope {
            scenes.map { scene ->
                async {
                    if (scene.status == "READY" && scene.localFramePath.isNotBlank() && File(scene.localFramePath).exists()) {
                        return@async scene
                    }
                    semaphore.withPermit {
                        repository.updateVideoScene(currentUserId, jobId, scene.id, status = "GENERATING", errorMessage = "")
                        _uiState.value = _uiState.value.copy(
                            stageMessage = "Generating Scene ${scene.sceneNumber}/${scenes.size}..."
                        )
                        val res = generateAndSaveFrame(context, jobId, scene, aspect, referenceBitmap)
                        res.fold(
                            onSuccess = { path ->
                                doneCount++
                                val pct = 20L + ((doneCount * 60L) / scenes.size.coerceAtLeast(1))
                                repository.updateVideoScene(
                                    userId = currentUserId,
                                    jobId = jobId,
                                    sceneId = scene.id,
                                    status = "READY",
                                    localFramePath = path,
                                    errorMessage = ""
                                )
                                repository.updateVideoJob(
                                    userId = currentUserId,
                                    jobId = jobId,
                                    completedScenes = doneCount.toLong(),
                                    progressPercent = pct
                                )
                                _uiState.value = _uiState.value.copy(liveProgress = pct / 100f)
                                scene.copy(status = "READY", localFramePath = path)
                            },
                            onFailure = { err ->
                                repository.updateVideoScene(
                                    userId = currentUserId,
                                    jobId = jobId,
                                    sceneId = scene.id,
                                    status = "FAILED",
                                    errorMessage = err.localizedMessage ?: "Frame generation failed."
                                )
                                scene.copy(status = "FAILED", errorMessage = err.localizedMessage.orEmpty())
                            }
                        )
                    }
                }
            }.awaitAll()
        }

        val readyScenes = updatedScenes.filter { it.status == "READY" && File(it.localFramePath).exists() }
        if (readyScenes.isEmpty()) {
            val firstErr = updatedScenes.firstOrNull { it.errorMessage.isNotBlank() }?.errorMessage
                ?: "AI image keyframes failed to generate. You can retry scenes or add local photos directly."
            repository.updateVideoJob(
                userId = currentUserId,
                jobId = jobId,
                status = "FAILED",
                errorMessage = firstErr
            )
            _uiState.value = _uiState.value.copy(isBusy = false, errorMessage = firstErr)
            return
        }

        // Compile initial MP4 automatically
        repository.updateVideoJob(currentUserId, jobId, status = "RENDERING", progressPercent = 85L)
        _uiState.value = _uiState.value.copy(stageMessage = "Compiling H.264 MP4 + music...")

        val outputDir = File(context.filesDir, "orion_videos/$jobId").apply { mkdirs() }
        val mp4File = File(outputDir, "orion_video_${System.currentTimeMillis()}.mp4")
        val srtFile = File(outputDir, "subtitles.srt")
        runCatching { VideoEncoderMuxer.writeSrtSubtitles(updatedScenes, srtFile) }

        val renderResult = VideoEncoderMuxer.compileScenesToMp4(
            scenes = readyScenes,
            outputFile = mp4File,
            spec = RenderSpec(
                aspectRatio = aspectRatio,
                resolution = resolution,
                subtitlesEnabled = subtitlesEnabled,
                fastPreset = fastPreset,
                musicMood = musicMood,
                musicVolume = musicVolume,
                lowRamMode = profile?.isLowRamDevice ?: false,
                allow1080p = profile?.supports1080p ?: true
            ),
            onProgress = { p ->
                val combined = 0.85f + p * 0.15f
                _uiState.value = _uiState.value.copy(
                    liveProgress = combined,
                    stageMessage = "Encoding MP4 ${(p * 100).toInt()}%..."
                )
            }
        )

        renderResult.onSuccess { file ->
            repository.updateVideoJob(
                userId = currentUserId,
                jobId = jobId,
                status = "COMPLETED",
                progressPercent = 100L,
                completedScenes = readyScenes.size.toLong(),
                outputVideoPath = file.absolutePath,
                errorMessage = ""
            )
            _uiState.value = _uiState.value.copy(
                isBusy = false,
                liveProgress = 1f,
                stageMessage = "Completed!",
                statusMessage = "\"$title\" rendered! Edit timeline or export to Gallery."
            )
        }.onFailure { err ->
            repository.updateVideoJob(
                userId = currentUserId,
                jobId = jobId,
                status = "FAILED",
                errorMessage = err.localizedMessage ?: "MP4 encoding failed."
            )
            _uiState.value = _uiState.value.copy(
                isBusy = false,
                errorMessage = err.localizedMessage ?: "MP4 encoding failed."
            )
        }
    }

    private suspend fun generateAndSaveFrame(
        context: Context,
        jobId: String,
        scene: VideoScene,
        aspect: ImageAspectOption,
        referenceBitmap: Bitmap?
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val customConfig = LocalProviderPrefs.getImageProviderConfig(context)
            val bitmap = if (customConfig.isActive) {
                if (referenceBitmap != null) {
                    customImageClient.editImage(
                        config = customConfig,
                        sourceBitmap = referenceBitmap,
                        instruction = "Transform into cinematic film frame matching this scene: ${scene.visualPrompt}",
                        aspect = aspect
                    )
                } else {
                    customImageClient.generateImage(
                        config = customConfig,
                        prompt = "Cinematic movie still, ultra-clean lighting, no text overlays: ${scene.visualPrompt}",
                        aspect = aspect,
                        preset = ImageStudioPreset.GENERAL,
                        highRes = false
                    )
                }
            } else if (referenceBitmap != null) {
                aiEngine.editImage(
                    sourceBitmap = referenceBitmap,
                    instruction = "Transform into cinematic film frame matching this scene: ${scene.visualPrompt}",
                    aspect = aspect
                )
            } else {
                aiEngine.generateImage(
                    prompt = "Cinematic movie still, ultra-clean lighting, no text overlays: ${scene.visualPrompt}",
                    aspect = aspect,
                    preset = ImageStudioPreset.GENERAL,
                    highRes = false
                )
            }
            val dir = File(context.filesDir, "orion_videos/$jobId").apply { mkdirs() }
            val file = File(dir, "frame_${scene.id}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            bitmap.recycle()
            Result.success(file.absolutePath)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun mapAspect(ratio: String): ImageAspectOption = when (ratio) {
        "9:16" -> ImageAspectOption.PORTRAIT
        "1:1" -> ImageAspectOption.SQUARE
        else -> ImageAspectOption.LANDSCAPE
    }

    companion object {
        fun provideFactory(
            repository: OrionRepository,
            currentUserId: String
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return VideoStudioViewModel(
                    repository = repository,
                    currentUserId = currentUserId
                ) as T
            }
        }
    }
}
