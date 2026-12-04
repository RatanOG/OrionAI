package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MovieCreation
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.authStateFlow
import com.example.core.configureAppCheck
import com.example.core.isFirebaseConfigured
import com.example.core.signOutOrion
import com.example.data.OrionRepository
import com.example.data.UiState
import com.example.media.MediaExportHelper
import com.example.media.VoiceAssistantController
import com.example.ui.components.ModelSelectorBottomSheet
import com.example.ui.components.VoiceAssistantModalSheet
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ImageWorkspaceScreen
import com.example.ui.screens.OrionSplashOverlay
import com.example.ui.screens.PersonalAssistantScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VideoStudioScreen
import com.example.ui.theme.OrionTheme
import com.example.viewmodel.ImageStudioViewModel
import com.example.viewmodel.OrionViewModel
import com.example.viewmodel.VideoStudioViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class OrionDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", "Home", Icons.Filled.Home, Icons.Outlined.Home),
    CHAT("chat", "Chat", Icons.Filled.Chat, Icons.Outlined.Chat),
    IMAGES("images", "Imagine", Icons.Filled.Image, Icons.Outlined.Image),
    VIDEO("video", "Video", Icons.Filled.MovieCreation, Icons.Outlined.MovieCreation),
    PERSONAL("personal", "Hub", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
    SETTINGS("settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1 (MANDATORY): Configure Firebase App Check with launch intent before UI/ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            OrionRootApp()
        }
    }
}

@Composable
private fun OrionRootApp() {
    val context = LocalContext.current
    var splashDone by remember { mutableStateOf(false) }
    val firebaseConfigured = remember(context) { isFirebaseConfigured(context) }

    if (!splashDone) {
        OrionTheme(themeMode = "DARK") {
            OrionSplashOverlay(onFinished = { splashDone = true })
        }
        return
    }

    if (!firebaseConfigured) {
        OrionTheme(themeMode = "DARK") {
            AuthScreen(
                onAuthSuccess = {},
                firebaseConfigured = false
            )
        }
        return
    }

    val currentUser by Firebase.auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    val user = currentUser
    if (user == null) {
        OrionTheme(themeMode = "DARK") {
            AuthScreen(
                onAuthSuccess = { /* authStateFlow reacts automatically */ },
                firebaseConfigured = true
            )
        }
    } else {
        key(user.uid) {
            AuthenticatedOrionShell(
                currentUserId = user.uid,
                userDisplayName = user.displayName ?: "Orion User",
                userEmail = user.email.orEmpty()
            )
        }
    }
}

@Composable
private fun AuthenticatedOrionShell(
    currentUserId: String,
    userDisplayName: String,
    userEmail: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    val repository = remember(context) {
        val dbId = context.applicationContext.getString(R.string.firestore_database_id)
        OrionRepository(FirebaseFirestore.getInstance(dbId))
    }

    val orionVm: OrionViewModel = viewModel(
        key = "orion_$currentUserId",
        factory = OrionViewModel.provideFactory(repository, currentUserId, userDisplayName)
    )
    val imageVm: ImageStudioViewModel = viewModel(
        key = "image_$currentUserId",
        factory = ImageStudioViewModel.provideFactory(context.applicationContext)
    )
    val videoVm: VideoStudioViewModel = viewModel(
        key = "video_$currentUserId",
        factory = VideoStudioViewModel.provideFactory(repository, currentUserId)
    )

    val voiceController = remember(context) { VoiceAssistantController(context) }
    DisposableEffect(voiceController) {
        onDispose { voiceController.release() }
    }

    val userProfile by orionVm.userProfile.collectAsStateWithLifecycle()
    val conversationsState by orionVm.conversationsState.collectAsStateWithLifecycle()
    val activeMessagesState by orionVm.activeMessagesState.collectAsStateWithLifecycle()
    val composer by orionVm.composer.collectAsStateWithLifecycle()
    val memories by orionVm.memories.collectAsStateWithLifecycle()
    val assistants by orionVm.assistants.collectAsStateWithLifecycle()
    val savedPrompts by orionVm.savedPrompts.collectAsStateWithLifecycle()
    val imageState by imageVm.uiState.collectAsStateWithLifecycle()
    val videoState by videoVm.uiState.collectAsStateWithLifecycle()
    val videoJobs by videoVm.videoJobs.collectAsStateWithLifecycle()
    val activeVideoScenes by videoVm.activeScenes.collectAsStateWithLifecycle()
    val voiceState by voiceController.state.collectAsStateWithLifecycle()

    var currentDestination by remember { mutableStateOf(OrionDestination.HOME) }
    var showModelSheet by remember { mutableStateOf(false) }
    var showVoiceSheet by remember { mutableStateOf(false) }
    var prefillPrompt by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(userProfile.voiceLocale, userProfile.voiceSpeed, userProfile.voicePitch) {
        voiceController.applyTtsConfig(
            localeTag = userProfile.voiceLocale,
            speed = userProfile.voiceSpeed.toFloat(),
            pitch = userProfile.voicePitch.toFloat()
        )
    }

    LaunchedEffect(composer.statusBanner) {
        composer.statusBanner?.let { banner ->
            snackbarHostState.showSnackbar(banner)
            orionVm.clearStatusBanner()
        }
    }

    val voiceSheetMicPermission = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            voiceController.startListening(userProfile.voiceLocale) { spoken ->
                currentDestination = OrionDestination.CHAT
                showVoiceSheet = false
                orionVm.sendMessage(spoken) { reply ->
                    if (composer.voiceAutoReplyMode) {
                        voiceController.speak(reply, userProfile.voiceLocale)
                    }
                }
            }
        }
    }

    if (currentDestination != OrionDestination.HOME) {
        BackHandler {
            currentDestination = OrionDestination.HOME
        }
    }

    val conversations = (conversationsState as? UiState.Success)?.data.orEmpty()
    val activeConversation = conversations.firstOrNull { it.id == composer.activeConversationId }
    val activeAssistant = assistants.firstOrNull { it.id == composer.activeAssistantId }

    OrionTheme(themeMode = userProfile.themeMode) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 700.dp

            Scaffold(
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    if (!useNavRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            OrionDestination.entries.forEach { dest ->
                                val selected = currentDestination == dest
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentDestination = dest },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    },
                                    label = { Text(dest.label, maxLines = 1) },
                                    modifier = Modifier.testTag("nav_${dest.route}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavRail) {
                        NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                            OrionDestination.entries.forEach { dest ->
                                val selected = currentDestination == dest
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentDestination = dest },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    },
                                    label = { Text(dest.label) },
                                    modifier = Modifier.testTag("rail_${dest.route}")
                                )
                            }
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        modifier = Modifier.weight(1f).fillMaxSize()
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            when (currentDestination) {
                                OrionDestination.HOME -> HomeScreen(
                                    userProfile = userProfile,
                                    selectedModelId = composer.selectedModelId,
                                    conversationsState = conversationsState,
                                    onNewChat = { modeId ->
                                        orionVm.startNewChat(modeId = modeId)
                                        currentDestination = OrionDestination.CHAT
                                    },
                                    onOpenConversation = { conv ->
                                        orionVm.selectConversation(conv)
                                        currentDestination = OrionDestination.CHAT
                                    },
                                    onRenameConversation = orionVm::renameConversation,
                                    onTogglePin = orionVm::togglePinConversation,
                                    onToggleArchive = orionVm::toggleArchiveConversation,
                                    onDeleteConversation = orionVm::deleteConversation,
                                    onOpenModelSelector = { showModelSheet = true },
                                    onOpenVoiceAssistant = { showVoiceSheet = true },
                                    onOpenImageStudio = { currentDestination = OrionDestination.IMAGES },
                                    onOpenVideoStudio = { currentDestination = OrionDestination.VIDEO },
                                    onOpenSettings = { currentDestination = OrionDestination.SETTINGS }
                                )

                                OrionDestination.CHAT -> ChatScreen(
                                    composer = composer,
                                    messagesState = activeMessagesState,
                                    conversationTitle = activeConversation?.title ?: "ORION AI",
                                    activeAssistant = activeAssistant,
                                    voiceState = voiceState,
                                    prefillPrompt = prefillPrompt,
                                    onConsumePrefill = { prefillPrompt = null },
                                    onSelectMode = orionVm::selectMode,
                                    onOpenModelSelector = { showModelSheet = true },
                                    onNewChat = { orionVm.startNewChat() },
                                    onSendMessage = { promptText ->
                                        orionVm.sendMessage(promptText) { reply ->
                                            if (composer.voiceAutoReplyMode) {
                                                voiceController.speak(reply, userProfile.voiceLocale)
                                            }
                                        }
                                    },
                                    onStopGeneration = orionVm::stopGeneration,
                                    onRegenerate = {
                                        orionVm.regenerateLastResponse { reply ->
                                            if (composer.voiceAutoReplyMode) {
                                                voiceController.speak(reply, userProfile.voiceLocale)
                                            }
                                        }
                                    },
                                    onEditMessage = { msg, edited ->
                                        orionVm.editUserMessageAndResend(msg, edited)
                                    },
                                    onSetAttachment = orionVm::setPendingAttachment,
                                    onSpeakText = { text -> voiceController.speak(text, userProfile.voiceLocale) },
                                    onStopSpeaking = voiceController::stopSpeaking,
                                    onOpenVoiceSheet = { showVoiceSheet = true },
                                    onStartQuickVoiceInput = { onResult ->
                                        voiceController.startListening(userProfile.voiceLocale, onResult)
                                    },
                                    onExportConversation = { msgs ->
                                        val title = activeConversation?.title ?: "ORION_Chat"
                                        val md = orionVm.buildConversationExportText(title, msgs)
                                        MediaExportHelper.exportTextAsFile(context, "$title.md", md)
                                    },
                                    onShareConversation = { msgs ->
                                        val title = activeConversation?.title ?: "ORION AI Chat"
                                        val md = orionVm.buildConversationExportText(title, msgs)
                                        MediaExportHelper.shareText(context, title, md)
                                    },
                                    onClearError = orionVm::clearError
                                )

                                OrionDestination.IMAGES -> ImageWorkspaceScreen(
                                    state = imageState,
                                    onSelectTab = imageVm::selectTab,
                                    onSelectPreset = imageVm::selectPreset,
                                    onSelectAspect = imageVm::selectAspect,
                                    onToggleHighRes = imageVm::toggleHighRes,
                                    onSetSourceBitmap = imageVm::setSourceBitmap,
                                    onGenerate = imageVm::generateImage,
                                    onEdit = imageVm::editSourceImage,
                                    onUnderstand = imageVm::understandSourceImage,
                                    onUpdateLocalParams = imageVm::updateLocalEditParams,
                                    onResetLocalParams = imageVm::resetLocalEditParams,
                                    onApplyLocalEdit = imageVm::applyLocalPhotoEdit,
                                    onUseCurrentForEdit = imageVm::useCurrentAsEditSource,
                                    onSelectHistory = imageVm::selectHistoryItem,
                                    onStatusMessage = imageVm::setStatus
                                )

                                OrionDestination.VIDEO -> VideoStudioScreen(
                                    state = videoState,
                                    jobs = videoJobs,
                                    activeScenes = activeVideoScenes,
                                    backendUrl = userProfile.videoBackendUrl,
                                    isSpeaking = voiceState.speaking,
                                    onInitHardware = { videoVm.initializeHardwareProfile(context, userProfile.videoBackendUrl) },
                                    onRefreshProvider = videoVm::refreshRemoteProvider,
                                    onUpdateConfig = videoVm::updateConfig,
                                    onSetReferenceImage = videoVm::setReferenceImage,
                                    onGenerateAiVideo = { prompt ->
                                        videoVm.startAiVideoGeneration(context, prompt, userProfile.videoBackendUrl)
                                    },
                                    onCreateLocalPhotoProject = { title, uris ->
                                        videoVm.createLocalPhotoProject(context, title, uris)
                                    },
                                    onAddPhotoScene = { job, scenes, uri ->
                                        videoVm.addLocalPhotoScene(context, job, scenes, uri)
                                    },
                                    onCancelGeneration = videoVm::cancelActiveGeneration,
                                    onSelectJob = videoVm::selectJob,
                                    onSelectScene = videoVm::selectScene,
                                    onUpdateTrim = videoVm::updateSceneTrim,
                                    onUpdateDuration = videoVm::updateSceneDuration,
                                    onUpdateTransition = videoVm::updateSceneTransition,
                                    onUpdateOverlay = videoVm::updateSceneOverlay,
                                    onSplitScene = videoVm::splitScene,
                                    onMoveScene = videoVm::moveScene,
                                    onDeleteScene = videoVm::deleteScene,
                                    onRetryScene = { job, scene -> videoVm.retrySingleScene(context, job, scene) },
                                    onResumeJob = { job, scenes -> videoVm.resumeJob(context, job, scenes) },
                                    onUpdateProjectSettings = videoVm::updateProjectSettings,
                                    onRenderMp4 = { job, scenes -> videoVm.renderProjectToMp4(context, job, scenes) },
                                    onDeleteJob = videoVm::deleteJob,
                                    onNarrateScript = { script, locale ->
                                        voiceController.speak(script, locale)
                                    },
                                    onStopNarration = voiceController::stopSpeaking,
                                    onStatusMessage = videoVm::setStatusMessage
                                )

                                OrionDestination.PERSONAL -> PersonalAssistantScreen(
                                    userProfile = userProfile,
                                    memories = memories,
                                    assistants = assistants,
                                    savedPrompts = savedPrompts,
                                    onToggleMemoryConsent = { enabled ->
                                        orionVm.updateProfileSettings(memoryEnabled = enabled)
                                    },
                                    onSavePersonalInstructions = { text ->
                                        orionVm.updateProfileSettings(personalInstructions = text)
                                    },
                                    onAddMemory = orionVm::addMemory,
                                    onToggleMemoryItem = orionVm::toggleMemory,
                                    onDeleteMemory = orionVm::deleteMemory,
                                    onCreateAssistant = orionVm::createAssistant,
                                    onLaunchAssistantChat = { assistant ->
                                        orionVm.startNewChat(
                                            modeId = "CHAT",
                                            modelId = assistant.preferredModelId,
                                            assistantId = assistant.id
                                        )
                                        currentDestination = OrionDestination.CHAT
                                    },
                                    onDeleteAssistant = orionVm::deleteAssistant,
                                    onCreateSavedPrompt = orionVm::createSavedPrompt,
                                    onUseSavedPrompt = { saved ->
                                        orionVm.startNewChat()
                                        prefillPrompt = saved.promptText
                                        currentDestination = OrionDestination.CHAT
                                    },
                                    onDeleteSavedPrompt = orionVm::deleteSavedPrompt
                                )

                                OrionDestination.SETTINGS -> SettingsScreen(
                                    userEmail = userEmail,
                                    userProfile = userProfile,
                                    onUpdateProfile = { name, theme, lang, model, mem, vLoc, vSpd, vPitch, vUrl ->
                                        orionVm.updateProfileSettings(
                                            displayName = name,
                                            themeMode = theme,
                                            language = lang,
                                            defaultModelId = model,
                                            memoryEnabled = mem,
                                            voiceLocale = vLoc,
                                            voiceSpeed = vSpd,
                                            voicePitch = vPitch,
                                            videoBackendUrl = vUrl
                                        )
                                    },
                                    onTestVoice = { locale, speed, pitch ->
                                        val sample = when (locale) {
                                            "hi-IN" -> "नमस्ते! मैं ओरियन एआई हूँ। आपकी बुद्धिमत्ता, सीमाओं से परे।"
                                            "en-IN" -> "Namaste! I am ORION AI. Ready to help you in English and Hinglish."
                                            else -> "Hello! I am ORION AI. Your Intelligence, Beyond Limits."
                                        }
                                        voiceController.speak(sample, locale, speed, pitch)
                                    },
                                    onDeleteAllData = orionVm::deleteAllData,
                                    onSignOut = {
                                        voiceController.stopSpeaking()
                                        voiceController.stopListening()
                                        signOutOrion(credentialManager, scope)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (showModelSheet) {
                ModelSelectorBottomSheet(
                    selectedModelId = composer.selectedModelId,
                    onSelectModel = { tier -> orionVm.selectModel(tier.id) },
                    onDismiss = { showModelSheet = false }
                )
            }

            if (showVoiceSheet) {
                VoiceAssistantModalSheet(
                    voiceState = voiceState,
                    selectedLocale = userProfile.voiceLocale,
                    autoSpeakReplies = composer.voiceAutoReplyMode,
                    onLocaleSelected = { tag ->
                        orionVm.updateProfileSettings(voiceLocale = tag)
                    },
                    onToggleAutoSpeak = orionVm::setVoiceAutoReplyMode,
                    onStartListening = {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            voiceController.startListening(userProfile.voiceLocale) { spoken ->
                                currentDestination = OrionDestination.CHAT
                                showVoiceSheet = false
                                orionVm.sendMessage(spoken) { reply ->
                                    if (composer.voiceAutoReplyMode) {
                                        voiceController.speak(reply, userProfile.voiceLocale)
                                    }
                                }
                            }
                        } else {
                            voiceSheetMicPermission.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    onStopListening = voiceController::stopListening,
                    onStopSpeaking = voiceController::stopSpeaking,
                    onDismiss = {
                        voiceController.stopListening()
                        showVoiceSheet = false
                    }
                )
            }
        }
    }
}
