package com.example.data.repository

import android.graphics.Bitmap
import com.example.data.ai.AiRepository
import com.example.data.local.SettingsDataStore
import com.example.data.local.UserSettings
import com.example.data.remote.FirestoreConversation
import com.example.data.remote.FirestoreGameScore
import com.example.data.remote.FirestoreMessage
import com.example.data.remote.FirestorePersona
import com.example.data.remote.FirestoreRepository
import com.example.data.remote.FirestoreSavedInsight
import com.example.domain.AiGenerationRequest
import com.example.domain.AiStreamEvent
import com.example.domain.CognitiveMode
import com.example.domain.GroundedPlacesResult
import com.example.domain.ImageAspectOption
import com.example.domain.ReasoningDepth
import com.example.domain.ThemePreference
import com.example.domain.VoiceTurnResult
import kotlinx.coroutines.flow.Flow

class WorkspaceRepository(
    private val firestoreRepo: FirestoreRepository,
    private val aiRepository: AiRepository,
    private val settingsStore: SettingsDataStore
) {
    val isLiveModelConnected: Boolean get() = aiRepository.isLiveModelConnected
    val settingsFlow: Flow<UserSettings> = settingsStore.settingsFlow

    fun builtInPersonas(userId: String): List<FirestorePersona> = listOf(
        FirestorePersona(
            id = "persona_aether",
            userId = userId,
            name = "Aether Prime",
            roleTag = "Frontier Polymath",
            systemPrompt = "Synthesize deep technical rigor with crisp executive clarity. Surface hidden assumptions and actionable next steps.",
            preferredModeName = CognitiveMode.CORE.name,
            custom = false
        ),
        FirestorePersona(
            id = "persona_architect",
            userId = userId,
            name = "Staff Architect",
            roleTag = "Systems & Code",
            systemPrompt = "Think like a principal systems engineer. Prioritize correctness, concurrency safety, clean abstractions, and concrete code.",
            preferredModeName = CognitiveMode.ARCHITECT.name,
            custom = false
        ),
        FirestorePersona(
            id = "persona_strategist",
            userId = userId,
            name = "First-Principles Advisor",
            roleTag = "Strategy & Logic",
            systemPrompt = "Deconstruct complex decisions into measurable criteria, second-order effects, and clear risk mitigations.",
            preferredModeName = CognitiveMode.STRATEGIST.name,
            custom = false
        ),
        FirestorePersona(
            id = "persona_creative",
            userId = userId,
            name = "Creative Director",
            roleTag = "Narrative & Design",
            systemPrompt = "Craft memorable copy, product metaphors, and divergent concepts with strong editorial restraint.",
            preferredModeName = CognitiveMode.CREATIVE.name,
            custom = false
        )
    )

    fun observeConversations(userId: String): Flow<List<FirestoreConversation>> =
        firestoreRepo.observeConversations(userId)

    fun observeMessages(userId: String, conversationId: String): Flow<List<FirestoreMessage>> =
        firestoreRepo.observeMessages(userId, conversationId)

    fun observeCustomPersonas(userId: String): Flow<List<FirestorePersona>> =
        firestoreRepo.observeCustomPersonas(userId)

    fun observeSavedInsights(userId: String): Flow<List<FirestoreSavedInsight>> =
        firestoreRepo.observeSavedInsights(userId)

    fun observeGameScores(userId: String): Flow<List<FirestoreGameScore>> =
        firestoreRepo.observeGameScores(userId)

    suspend fun createConversation(
        title: String,
        mode: CognitiveMode,
        personaId: String
    ): Result<String> = firestoreRepo.createConversation(title, mode.name, personaId)

    suspend fun updateConversationMeta(
        conversationId: String,
        title: String? = null,
        mode: CognitiveMode? = null,
        personaId: String? = null,
        pinned: Boolean? = null
    ): Result<Unit> = firestoreRepo.updateConversationMeta(
        conversationId = conversationId,
        title = title,
        modeName = mode?.name,
        personaId = personaId,
        pinned = pinned
    )

    suspend fun deleteConversation(conversationId: String): Result<Unit> =
        firestoreRepo.deleteConversation(conversationId)

    suspend fun clearAllConversations(): Result<Unit> =
        firestoreRepo.clearAllConversations()

    suspend fun addUserMessage(
        conversationId: String,
        content: String,
        imageUri: String?,
        mode: CognitiveMode,
        depth: ReasoningDepth
    ): Result<String> = firestoreRepo.addMessage(
        conversationId = conversationId,
        role = "user",
        content = content,
        imageUri = imageUri,
        modeName = mode.name,
        reasoningDepth = depth.name
    )

    suspend fun addAssistantMessage(
        conversationId: String,
        content: String,
        thinkingTrace: String,
        mode: CognitiveMode,
        depth: ReasoningDepth,
        followUps: List<String>,
        groundingSources: List<String>
    ): Result<String> = firestoreRepo.addMessage(
        conversationId = conversationId,
        role = "assistant",
        content = content,
        thinkingTrace = thinkingTrace,
        modeName = mode.name,
        reasoningDepth = depth.name,
        followUpSuggestions = followUps,
        groundingSources = groundingSources
    )

    suspend fun deleteMessage(conversationId: String, messageId: String): Result<Unit> =
        firestoreRepo.deleteMessage(conversationId, messageId)

    suspend fun toggleBookmark(message: FirestoreMessage): Result<Unit> =
        firestoreRepo.toggleBookmark(message)

    suspend fun deleteSavedInsight(insight: FirestoreSavedInsight): Result<Unit> =
        firestoreRepo.deleteSavedInsight(insight)

    suspend fun saveCustomPersona(
        name: String,
        roleTag: String,
        systemPrompt: String,
        preferredMode: CognitiveMode
    ): Result<String> = firestoreRepo.saveCustomPersona(name, roleTag, systemPrompt, preferredMode.name)

    suspend fun deleteCustomPersona(personaId: String): Result<Unit> =
        firestoreRepo.deleteCustomPersona(personaId)

    suspend fun recordGameScore(gameMode: String, score: Long, wave: Long): Result<Unit> =
        firestoreRepo.recordGameScore(gameMode, score, wave)

    fun streamAiResponse(request: AiGenerationRequest): Flow<AiStreamEvent> =
        aiRepository.streamResponse(request)

    suspend fun generateThreadTitle(firstPrompt: String): String =
        aiRepository.generateThreadTitle(firstPrompt)

    suspend fun generateImage(prompt: String, aspect: ImageAspectOption): Bitmap =
        aiRepository.generateImage(prompt, aspect)

    suspend fun editImage(inputBitmap: Bitmap, editInstruction: String): Bitmap =
        aiRepository.editImage(inputBitmap, editInstruction)

    suspend fun transcribeAudio(audioBytes: ByteArray, mimeType: String = "audio/mp4"): String =
        aiRepository.transcribeAudio(audioBytes, mimeType)

    suspend fun processVoiceTurn(
        audioBytes: ByteArray,
        mimeType: String = "audio/mp4",
        systemPrompt: String,
        history: List<Pair<String, String>>
    ): VoiceTurnResult = aiRepository.processVoiceTurn(audioBytes, mimeType, systemPrompt, history)

    suspend fun explorePlacesWithSearch(query: String): GroundedPlacesResult =
        aiRepository.explorePlacesWithSearch(query)

    suspend fun setThemePreference(pref: ThemePreference) = settingsStore.setThemePreference(pref)
    suspend fun setDefaultReasoningDepth(depth: ReasoningDepth) = settingsStore.setDefaultReasoningDepth(depth)
    suspend fun setExpandThinkingByDefault(expanded: Boolean) = settingsStore.setExpandThinkingByDefault(expanded)
    suspend fun setDynamicColorEnabled(enabled: Boolean) = settingsStore.setDynamicColorEnabled(enabled)
}
