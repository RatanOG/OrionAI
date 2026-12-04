package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class OrionRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    // --- USER PROFILE & SETTINGS ---

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            userDoc(userId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    handleFlowError(error, OperationType.GET, path, userId)
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(userId: String, displayName: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val ref = userDoc(userId)
            val snap = ref.get().await()
            if (!snap.exists()) {
                val cleanName = displayName.trim().take(80).ifBlank { "Orion User" }
                val payload = mapOf(
                    "userId" to userId,
                    "displayName" to cleanName,
                    "themeMode" to "DARK",
                    "language" to "AUTO",
                    "defaultModelId" to "orion_core",
                    "memoryEnabled" to true,
                    "personalInstructions" to "",
                    "voiceLocale" to "en-IN",
                    "voiceSpeed" to 1.0,
                    "voicePitch" to 1.0,
                    "videoBackendUrl" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateUserProfile(
        userId: String,
        displayName: String? = null,
        themeMode: String? = null,
        language: String? = null,
        defaultModelId: String? = null,
        memoryEnabled: Boolean? = null,
        personalInstructions: String? = null,
        voiceLocale: String? = null,
        voiceSpeed: Double? = null,
        voicePitch: Double? = null,
        videoBackendUrl: String? = null
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            displayName?.let { updates["displayName"] = it.trim().take(80).ifBlank { "Orion User" } }
            themeMode?.takeIf { it in listOf("DARK", "LIGHT", "SYSTEM") }?.let { updates["themeMode"] = it }
            language?.takeIf { it in listOf("AUTO", "EN", "HI", "HINGLISH") }?.let { updates["language"] = it }
            defaultModelId?.let { updates["defaultModelId"] = it.trim().take(60) }
            memoryEnabled?.let { updates["memoryEnabled"] = it }
            personalInstructions?.let { updates["personalInstructions"] = it.take(2000) }
            voiceLocale?.let { updates["voiceLocale"] = it.take(20) }
            voiceSpeed?.let { updates["voiceSpeed"] = it.coerceIn(0.5, 2.0) }
            voicePitch?.let { updates["voicePitch"] = it.coerceIn(0.5, 2.0) }
            videoBackendUrl?.let { updates["videoBackendUrl"] = it.trim().take(300) }
            userDoc(userId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- CONVERSATIONS ---

    fun observeConversations(userId: String): Flow<List<Conversation>> = flow {
        val path = "users/$userId/conversations"
        emitAll(
            userDoc(userId).collection("conversations")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Conversation::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareByDescending<Conversation> { it.pinned }
                            .thenByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                    )
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    suspend fun createConversation(
        userId: String,
        title: String,
        modeId: String,
        modelId: String,
        assistantId: String = ""
    ): Result<String> {
        val path = "users/$userId/conversations"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val ref = userDoc(userId).collection("conversations").document()
            val payload = mapOf(
                "userId" to userId,
                "title" to title.trim().take(120).ifBlank { "New Conversation" },
                "lastPreview" to "",
                "modeId" to modeId.take(40).ifBlank { "CHAT" },
                "modelId" to modelId.take(60).ifBlank { "orion_core" },
                "assistantId" to assistantId.take(128),
                "pinned" to false,
                "archived" to false,
                "messageCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateConversation(
        userId: String,
        conversationId: String,
        title: String? = null,
        lastPreview: String? = null,
        modeId: String? = null,
        modelId: String? = null,
        assistantId: String? = null,
        pinned: Boolean? = null,
        archived: Boolean? = null,
        incrementMessages: Boolean = false
    ): Result<Unit> {
        val path = "users/$userId/conversations/$conversationId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(conversationId.isNotBlank()) { "Conversation ID required." }
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            title?.let { updates["title"] = it.trim().take(120).ifBlank { "Untitled Chat" } }
            lastPreview?.let { updates["lastPreview"] = it.take(300) }
            modeId?.let { updates["modeId"] = it.take(40) }
            modelId?.let { updates["modelId"] = it.take(60) }
            assistantId?.let { updates["assistantId"] = it.take(128) }
            pinned?.let { updates["pinned"] = it }
            archived?.let { updates["archived"] = it }
            if (incrementMessages) {
                updates["messageCount"] = FieldValue.increment(1L)
            }
            userDoc(userId).collection("conversations").document(conversationId)
                .update(updates)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteConversation(userId: String, conversationId: String): Result<Unit> {
        val path = "users/$userId/conversations/$conversationId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val convRef = userDoc(userId).collection("conversations").document(conversationId)
            val msgs = convRef.collection("messages").get().await()
            val batch = db.batch()
            msgs.documents.forEach { batch.delete(it.reference) }
            batch.delete(convRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- MESSAGES ---

    fun observeMessages(userId: String, conversationId: String): Flow<List<ChatMessage>> = flow {
        val path = "users/$userId/conversations/$conversationId/messages"
        emitAll(
            userDoc(userId).collection("conversations").document(conversationId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    suspend fun addMessage(
        userId: String,
        conversationId: String,
        role: String,
        content: String,
        modeId: String,
        modelLabel: String,
        attachmentName: String = "",
        attachmentType: String = ""
    ): Result<String> {
        val path = "users/$userId/conversations/$conversationId/messages"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val safeContent = content.trim().take(59000).ifBlank { "(empty)" }
            val convRef = userDoc(userId).collection("conversations").document(conversationId)
            val msgRef = convRef.collection("messages").document()
            val payload = mapOf(
                "userId" to userId,
                "conversationId" to conversationId,
                "role" to if (role == "assistant") "assistant" else "user",
                "content" to safeContent,
                "modeId" to modeId.take(40).ifBlank { "CHAT" },
                "modelLabel" to modelLabel.take(80),
                "attachmentName" to attachmentName.take(200),
                "attachmentType" to attachmentType.take(60),
                "edited" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            msgRef.set(payload).await()
            convRef.update(
                mapOf(
                    "lastPreview" to safeContent.replace("\n", " ").take(280),
                    "messageCount" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(msgRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateMessage(
        userId: String,
        conversationId: String,
        messageId: String,
        newContent: String,
        modelLabel: String? = null
    ): Result<Unit> {
        val path = "users/$userId/conversations/$conversationId/messages/$messageId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val safeContent = newContent.trim().take(59000)
            require(safeContent.isNotEmpty()) { "Message content cannot be blank." }
            val updates = mutableMapOf<String, Any>(
                "content" to safeContent,
                "edited" to true,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            modelLabel?.let { updates["modelLabel"] = it.take(80) }
            userDoc(userId).collection("conversations").document(conversationId)
                .collection("messages").document(messageId)
                .update(updates)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMessagesAfter(
        userId: String,
        conversationId: String,
        messageIds: List<String>
    ): Result<Unit> {
        val path = "users/$userId/conversations/$conversationId/messages"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            if (messageIds.isEmpty()) return Result.success(Unit)
            val msgsCol = userDoc(userId).collection("conversations").document(conversationId)
                .collection("messages")
            val batch = db.batch()
            messageIds.forEach { batch.delete(msgsCol.document(it)) }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- MEMORIES ---

    fun observeMemories(userId: String): Flow<List<AiMemory>> = flow {
        val path = "users/$userId/memories"
        emitAll(
            userDoc(userId).collection("memories")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AiMemory::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    suspend fun addMemory(userId: String, fact: String, category: String): Result<Unit> {
        val path = "users/$userId/memories"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val cleanFact = fact.trim().take(500)
            require(cleanFact.isNotEmpty()) { "Memory text cannot be empty." }
            val safeCat = if (category in listOf("PREFERENCE", "WORK", "STUDY", "STYLE", "OTHER")) category else "OTHER"
            userDoc(userId).collection("memories").document().set(
                mapOf(
                    "userId" to userId,
                    "fact" to cleanFact,
                    "category" to safeCat,
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleMemory(userId: String, memoryId: String, active: Boolean): Result<Unit> {
        val path = "users/$userId/memories/$memoryId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            userDoc(userId).collection("memories").document(memoryId).update(
                mapOf(
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMemory(userId: String, memoryId: String): Result<Unit> {
        val path = "users/$userId/memories/$memoryId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            userDoc(userId).collection("memories").document(memoryId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- CUSTOM ASSISTANTS ---

    fun observeAssistants(userId: String): Flow<List<CustomAssistant>> = flow {
        val path = "users/$userId/assistants"
        emitAll(
            userDoc(userId).collection("assistants")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CustomAssistant::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    suspend fun createAssistant(
        userId: String,
        name: String,
        tagline: String,
        systemPrompt: String,
        preferredModelId: String,
        iconKey: String
    ): Result<Unit> {
        val path = "users/$userId/assistants"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val cleanName = name.trim().take(60)
            val cleanPrompt = systemPrompt.trim().take(4000)
            require(cleanName.isNotEmpty() && cleanPrompt.isNotEmpty()) { "Name and instructions are required." }
            userDoc(userId).collection("assistants").document().set(
                mapOf(
                    "userId" to userId,
                    "name" to cleanName,
                    "tagline" to tagline.trim().take(140),
                    "systemPrompt" to cleanPrompt,
                    "preferredModelId" to preferredModelId.take(60).ifBlank { "orion_core" },
                    "iconKey" to iconKey.take(40).ifBlank { "spark" },
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAssistant(userId: String, assistantId: String): Result<Unit> {
        val path = "users/$userId/assistants/$assistantId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            userDoc(userId).collection("assistants").document(assistantId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- SAVED PROMPTS ---

    fun observeSavedPrompts(userId: String): Flow<List<SavedPrompt>> = flow {
        val path = "users/$userId/savedPrompts"
        emitAll(
            userDoc(userId).collection("savedPrompts")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SavedPrompt::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    suspend fun createSavedPrompt(
        userId: String,
        title: String,
        promptText: String,
        category: String
    ): Result<Unit> {
        val path = "users/$userId/savedPrompts"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val cleanTitle = title.trim().take(80)
            val cleanPrompt = promptText.trim().take(3000)
            require(cleanTitle.isNotEmpty() && cleanPrompt.isNotEmpty()) { "Title and prompt text are required." }
            userDoc(userId).collection("savedPrompts").document().set(
                mapOf(
                    "userId" to userId,
                    "title" to cleanTitle,
                    "promptText" to cleanPrompt,
                    "category" to category.trim().take(40).ifBlank { "General" },
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSavedPrompt(userId: String, promptId: String): Result<Unit> {
        val path = "users/$userId/savedPrompts/$promptId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            userDoc(userId).collection("savedPrompts").document(promptId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- VIDEO STUDIO PROJECTS & TIMELINE SCENES ---

    fun observeVideoJobs(userId: String): Flow<List<VideoJob>> = flow {
        val path = "users/$userId/videoJobs"
        emitAll(
            userDoc(userId).collection("videoJobs")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        VideoJob::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeVideoScenes(userId: String, jobId: String): Flow<List<VideoScene>> = flow {
        val path = "users/$userId/videoJobs/$jobId/scenes"
        emitAll(
            userDoc(userId).collection("videoJobs").document(jobId)
                .collection("scenes")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        VideoScene::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.sceneNumber }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    suspend fun createVideoJob(
        userId: String,
        title: String,
        prompt: String,
        mode: String,
        aspectRatio: String,
        resolution: String,
        durationMinutes: Long,
        voiceLanguage: String,
        musicMood: String,
        musicVolume: Double,
        subtitlesEnabled: Boolean,
        fastPreset: Boolean,
        providerName: String,
        initialStatus: String = "PLANNING"
    ): Result<String> {
        val path = "users/$userId/videoJobs"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val ref = userDoc(userId).collection("videoJobs").document()
            val safeMood = if (musicMood in listOf("NONE", "CINEMATIC", "LOFI", "ELECTRONIC", "UPLIFTING")) musicMood else "CINEMATIC"
            val safeStatus = if (initialStatus in listOf("PLANNING", "GENERATING_SCENES", "EDITING", "RENDERING", "COMPLETED", "FAILED")) initialStatus else "PLANNING"
            ref.set(
                mapOf(
                    "userId" to userId,
                    "title" to title.trim().take(120).ifBlank { "Untitled Video Project" },
                    "prompt" to prompt.trim().take(4000).ifBlank { "Local Studio Project" },
                    "mode" to if (mode in listOf("TEXT_TO_VIDEO", "IMAGE_TO_VIDEO", "STORY_TO_VIDEO")) mode else "TEXT_TO_VIDEO",
                    "aspectRatio" to if (aspectRatio in listOf("16:9", "9:16", "1:1")) aspectRatio else "16:9",
                    "resolution" to if (resolution in listOf("480p", "720p", "1080p")) resolution else "720p",
                    "durationMinutes" to durationMinutes.coerceIn(1L, 60L),
                    "voiceLanguage" to if (voiceLanguage in listOf("EN", "HI", "HINGLISH")) voiceLanguage else "EN",
                    "musicMood" to safeMood,
                    "musicVolume" to musicVolume.coerceIn(0.0, 1.0),
                    "subtitlesEnabled" to subtitlesEnabled,
                    "fastPreset" to fastPreset,
                    "status" to safeStatus,
                    "progressPercent" to if (safeStatus == "EDITING") 50L else 5L,
                    "sceneCount" to 0L,
                    "completedScenes" to 0L,
                    "scriptSummary" to "",
                    "providerName" to providerName.take(80).ifBlank { "ORION Studio Pipeline" },
                    "outputVideoPath" to "",
                    "errorMessage" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateVideoJob(
        userId: String,
        jobId: String,
        title: String? = null,
        resolution: String? = null,
        aspectRatio: String? = null,
        musicMood: String? = null,
        musicVolume: Double? = null,
        subtitlesEnabled: Boolean? = null,
        fastPreset: Boolean? = null,
        status: String? = null,
        progressPercent: Long? = null,
        sceneCount: Long? = null,
        completedScenes: Long? = null,
        scriptSummary: String? = null,
        providerName: String? = null,
        outputVideoPath: String? = null,
        errorMessage: String? = null
    ): Result<Unit> {
        val path = "users/$userId/videoJobs/$jobId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            title?.let { updates["title"] = it.trim().take(120).ifBlank { "Untitled Project" } }
            resolution?.takeIf { it in listOf("480p", "720p", "1080p") }?.let { updates["resolution"] = it }
            aspectRatio?.takeIf { it in listOf("16:9", "9:16", "1:1") }?.let { updates["aspectRatio"] = it }
            musicMood?.takeIf { it in listOf("NONE", "CINEMATIC", "LOFI", "ELECTRONIC", "UPLIFTING") }?.let { updates["musicMood"] = it }
            musicVolume?.let { updates["musicVolume"] = it.coerceIn(0.0, 1.0) }
            subtitlesEnabled?.let { updates["subtitlesEnabled"] = it }
            fastPreset?.let { updates["fastPreset"] = it }
            status?.takeIf { it in listOf("PLANNING", "GENERATING_SCENES", "EDITING", "RENDERING", "COMPLETED", "FAILED") }
                ?.let { updates["status"] = it }
            progressPercent?.let { updates["progressPercent"] = it.coerceIn(0L, 100L) }
            sceneCount?.let { updates["sceneCount"] = it.coerceIn(0L, 200L) }
            completedScenes?.let { updates["completedScenes"] = it.coerceIn(0L, 200L) }
            scriptSummary?.let { updates["scriptSummary"] = it.take(8000) }
            providerName?.let { updates["providerName"] = it.take(80) }
            outputVideoPath?.let { updates["outputVideoPath"] = it.take(500) }
            errorMessage?.let { updates["errorMessage"] = it.take(1000) }
            userDoc(userId).collection("videoJobs").document(jobId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveVideoScenes(
        userId: String,
        jobId: String,
        scenes: List<VideoScene>
    ): Result<List<VideoScene>> {
        val path = "users/$userId/videoJobs/$jobId/scenes"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val col = userDoc(userId).collection("videoJobs").document(jobId).collection("scenes")
            val batch = db.batch()
            val persisted = mutableListOf<VideoScene>()
            scenes.forEachIndexed { idx, scene ->
                val ref = col.document()
                val dur = scene.durationSeconds.coerceIn(1L, 120L)
                val safeEnd = scene.trimEndSec.coerceIn(1L, dur)
                val safeStart = scene.trimStartSec.coerceIn(0L, (safeEnd - 1L).coerceAtLeast(0L))
                val safeTransition = if (scene.transitionType in listOf("NONE", "CROSSFADE", "ZOOM_IN", "PAN_RIGHT", "SLIDE_LEFT", "FADE_BLACK")) {
                    scene.transitionType
                } else "CROSSFADE"
                val safePos = if (scene.overlayPosition in listOf("TOP", "CENTER", "BOTTOM")) scene.overlayPosition else "TOP"
                val safeStatus = if (scene.status in listOf("PENDING", "GENERATING", "READY", "FAILED")) scene.status else "PENDING"

                batch.set(
                    ref,
                    mapOf(
                        "userId" to userId,
                        "jobId" to jobId,
                        "sceneNumber" to (idx + 1L),
                        "title" to scene.title.trim().take(120).ifBlank { "Scene ${idx + 1}" },
                        "visualPrompt" to scene.visualPrompt.trim().take(2000).ifBlank { "Cinematic scene" },
                        "narrationText" to scene.narrationText.trim().take(4000).ifBlank { "..." },
                        "subtitleText" to scene.subtitleText.trim().take(4000),
                        "overlayText" to scene.overlayText.trim().take(300),
                        "overlayPosition" to safePos,
                        "transitionType" to safeTransition,
                        "durationSeconds" to dur,
                        "trimStartSec" to safeStart,
                        "trimEndSec" to safeEnd,
                        "status" to safeStatus,
                        "localFramePath" to scene.localFramePath.take(500),
                        "errorMessage" to scene.errorMessage.take(500),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                persisted.add(
                    scene.copy(
                        id = ref.id,
                        userId = userId,
                        jobId = jobId,
                        sceneNumber = idx + 1L,
                        durationSeconds = dur,
                        trimStartSec = safeStart,
                        trimEndSec = safeEnd,
                        transitionType = safeTransition,
                        overlayPosition = safePos,
                        status = safeStatus
                    )
                )
            }
            batch.commit().await()
            Result.success(persisted)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun addVideoScene(
        userId: String,
        jobId: String,
        scene: VideoScene
    ): Result<String> {
        val path = "users/$userId/videoJobs/$jobId/scenes"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val ref = userDoc(userId).collection("videoJobs").document(jobId).collection("scenes").document()
            val dur = scene.durationSeconds.coerceIn(1L, 120L)
            val safeEnd = scene.trimEndSec.coerceIn(1L, dur)
            val safeStart = scene.trimStartSec.coerceIn(0L, (safeEnd - 1L).coerceAtLeast(0L))
            val safeTransition = if (scene.transitionType in listOf("NONE", "CROSSFADE", "ZOOM_IN", "PAN_RIGHT", "SLIDE_LEFT", "FADE_BLACK")) {
                scene.transitionType
            } else "CROSSFADE"
            val safePos = if (scene.overlayPosition in listOf("TOP", "CENTER", "BOTTOM")) scene.overlayPosition else "TOP"
            val safeStatus = if (scene.status in listOf("PENDING", "GENERATING", "READY", "FAILED")) scene.status else "READY"
            ref.set(
                mapOf(
                    "userId" to userId,
                    "jobId" to jobId,
                    "sceneNumber" to scene.sceneNumber.coerceIn(1L, 200L),
                    "title" to scene.title.trim().take(120).ifBlank { "Scene ${scene.sceneNumber}" },
                    "visualPrompt" to scene.visualPrompt.trim().take(2000).ifBlank { "Custom visual scene" },
                    "narrationText" to scene.narrationText.trim().take(4000).ifBlank { "..." },
                    "subtitleText" to scene.subtitleText.trim().take(4000),
                    "overlayText" to scene.overlayText.trim().take(300),
                    "overlayPosition" to safePos,
                    "transitionType" to safeTransition,
                    "durationSeconds" to dur,
                    "trimStartSec" to safeStart,
                    "trimEndSec" to safeEnd,
                    "status" to safeStatus,
                    "localFramePath" to scene.localFramePath.take(500),
                    "errorMessage" to scene.errorMessage.take(500),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateVideoScene(
        userId: String,
        jobId: String,
        sceneId: String,
        sceneNumber: Long? = null,
        title: String? = null,
        subtitleText: String? = null,
        overlayText: String? = null,
        overlayPosition: String? = null,
        transitionType: String? = null,
        durationSeconds: Long? = null,
        trimStartSec: Long? = null,
        trimEndSec: Long? = null,
        status: String? = null,
        localFramePath: String? = null,
        errorMessage: String? = null
    ): Result<Unit> {
        val path = "users/$userId/videoJobs/$jobId/scenes/$sceneId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            sceneNumber?.let { updates["sceneNumber"] = it.coerceIn(1L, 200L) }
            title?.let { updates["title"] = it.trim().take(120).ifBlank { "Scene" } }
            subtitleText?.let { updates["subtitleText"] = it.trim().take(4000) }
            overlayText?.let { updates["overlayText"] = it.trim().take(300) }
            overlayPosition?.takeIf { it in listOf("TOP", "CENTER", "BOTTOM") }?.let { updates["overlayPosition"] = it }
            transitionType?.takeIf { it in listOf("NONE", "CROSSFADE", "ZOOM_IN", "PAN_RIGHT", "SLIDE_LEFT", "FADE_BLACK") }
                ?.let { updates["transitionType"] = it }
            durationSeconds?.let { updates["durationSeconds"] = it.coerceIn(1L, 120L) }
            trimStartSec?.let { updates["trimStartSec"] = it.coerceIn(0L, 119L) }
            trimEndSec?.let { updates["trimEndSec"] = it.coerceIn(1L, 120L) }
            status?.takeIf { it in listOf("PENDING", "GENERATING", "READY", "FAILED") }?.let { updates["status"] = it }
            localFramePath?.let { updates["localFramePath"] = it.take(500) }
            errorMessage?.let { updates["errorMessage"] = it.take(500) }
            userDoc(userId).collection("videoJobs").document(jobId)
                .collection("scenes").document(sceneId)
                .update(updates)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun reorderVideoScenes(
        userId: String,
        jobId: String,
        orderedSceneIds: List<String>
    ): Result<Unit> {
        val path = "users/$userId/videoJobs/$jobId/scenes"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val col = userDoc(userId).collection("videoJobs").document(jobId).collection("scenes")
            val batch = db.batch()
            orderedSceneIds.forEachIndexed { idx, id ->
                batch.update(
                    col.document(id),
                    mapOf(
                        "sceneNumber" to (idx + 1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteVideoScene(userId: String, jobId: String, sceneId: String): Result<Unit> {
        val path = "users/$userId/videoJobs/$jobId/scenes/$sceneId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            userDoc(userId).collection("videoJobs").document(jobId)
                .collection("scenes").document(sceneId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteVideoJob(userId: String, jobId: String): Result<Unit> {
        val path = "users/$userId/videoJobs/$jobId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val jobRef = userDoc(userId).collection("videoJobs").document(jobId)
            val scenes = jobRef.collection("scenes").get().await()
            val batch = db.batch()
            scenes.documents.forEach { batch.delete(it.reference) }
            batch.delete(jobRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- ACCOUNT DATA DELETION (PRIVACY CONTROLS) ---

    suspend fun deleteAllUserData(userId: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }

            val convs = userDoc(userId).collection("conversations").get().await()
            for (conv in convs.documents) {
                val msgs = conv.reference.collection("messages").get().await()
                val batch = db.batch()
                msgs.documents.forEach { batch.delete(it.reference) }
                batch.delete(conv.reference)
                batch.commit().await()
            }

            val jobs = userDoc(userId).collection("videoJobs").get().await()
            for (job in jobs.documents) {
                val scenes = job.reference.collection("scenes").get().await()
                val batch = db.batch()
                scenes.documents.forEach { batch.delete(it.reference) }
                batch.delete(job.reference)
                batch.commit().await()
            }

            for (colName in listOf("memories", "assistants", "savedPrompts")) {
                val docs = userDoc(userId).collection(colName).get().await()
                if (docs.documents.isNotEmpty()) {
                    val batch = db.batch()
                    docs.documents.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun handleFlowError(error: Throwable, op: OperationType, path: String, uid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
    }
}
