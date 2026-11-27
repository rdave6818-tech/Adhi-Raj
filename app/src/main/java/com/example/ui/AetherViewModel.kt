package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.ai.FirebaseAiRepository
import com.example.data.local.SettingsDataStore
import com.example.data.local.UserSettings
import com.example.data.remote.FirestoreConversation
import com.example.data.remote.FirestoreGameScore
import com.example.data.remote.FirestoreMessage
import com.example.data.remote.FirestorePersona
import com.example.data.remote.FirestoreRepository
import com.example.data.remote.FirestoreSavedInsight
import com.example.data.repository.WorkspaceRepository
import com.example.domain.AiGenerationRequest
import com.example.domain.CognitiveMode
import com.example.domain.GroundedPlacesResult
import com.example.domain.ImageAspectOption
import com.example.domain.PromptTool
import com.example.domain.ReasoningDepth
import com.example.domain.ThemePreference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "AetherViewModel"

enum class AppDestination(val label: String) {
    CHAT("Workspace"),
    IMAGE_STUDIO("Image Lab"),
    VOICE_LAB("Voice & Audio"),
    SCENE_3D("3D Studio"),
    ARCADE("Aether Pulse"),
    MAP_EXPLORER("Places & Search"),
    STUDIO("Personas"),
    SAVED("Insights"),
    SETTINGS("Settings")
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface StreamState {
    data object Idle : StreamState
    data class Generating(
        val conversationId: String,
        val answerText: String,
        val groundingSources: List<String>,
        val mode: CognitiveMode,
        val depth: ReasoningDepth
    ) : StreamState
    data class Error(val message: String) : StreamState
}

sealed interface ImageGenUiState {
    data object Idle : ImageGenUiState
    data object Loading : ImageGenUiState
    data class Success(val bitmap: Bitmap, val prompt: String) : ImageGenUiState
    data class Error(val message: String) : ImageGenUiState
}

sealed interface VoiceLabUiState {
    data object Idle : VoiceLabUiState
    data object Processing : VoiceLabUiState
    data class Transcribed(val transcript: String) : VoiceLabUiState
    data class Error(val message: String) : VoiceLabUiState
}

sealed interface PlacesUiState {
    data object Idle : PlacesUiState
    data object Loading : PlacesUiState
    data class Success(val result: GroundedPlacesResult) : PlacesUiState
    data class Error(val message: String) : PlacesUiState
}

data class VoiceTurnBubble(
    val id: String,
    val userTranscript: String,
    val assistantReply: String
)

@OptIn(ExperimentalCoroutinesApi::class)
class AetherViewModel(
    private val repository: WorkspaceRepository,
    private val currentUserId: String
) : ViewModel() {

    val isLiveModelConnected: Boolean = repository.isLiveModelConnected

    private val _destination = MutableStateFlow(AppDestination.CHAT)
    val destination: StateFlow<AppDestination> = _destination.asStateFlow()

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedMode = MutableStateFlow(CognitiveMode.CORE)
    val selectedMode: StateFlow<CognitiveMode> = _selectedMode.asStateFlow()

    private val _selectedDepth = MutableStateFlow(ReasoningDepth.BALANCED)
    val selectedDepth: StateFlow<ReasoningDepth> = _selectedDepth.asStateFlow()

    private val _searchGroundingEnabled = MutableStateFlow(true)
    val searchGroundingEnabled: StateFlow<Boolean> = _searchGroundingEnabled.asStateFlow()

    private val _selectedPersonaId = MutableStateFlow("persona_aether")
    val selectedPersonaId: StateFlow<String> = _selectedPersonaId.asStateFlow()

    private val _draftInput = MutableStateFlow("")
    val draftInput: StateFlow<String> = _draftInput.asStateFlow()

    private val _attachedImageUri = MutableStateFlow<String?>(null)
    val attachedImageUri: StateFlow<String?> = _attachedImageUri.asStateFlow()

    private val _streamState = MutableStateFlow<StreamState>(StreamState.Idle)
    val streamState: StateFlow<StreamState> = _streamState.asStateFlow()

    private val _imageGenState = MutableStateFlow<ImageGenUiState>(ImageGenUiState.Idle)
    val imageGenState: StateFlow<ImageGenUiState> = _imageGenState.asStateFlow()

    private val _voiceLabState = MutableStateFlow<VoiceLabUiState>(VoiceLabUiState.Idle)
    val voiceLabState: StateFlow<VoiceLabUiState> = _voiceLabState.asStateFlow()

    private val _voiceConversationHistory = MutableStateFlow<List<VoiceTurnBubble>>(emptyList())
    val voiceConversationHistory: StateFlow<List<VoiceTurnBubble>> = _voiceConversationHistory.asStateFlow()

    private val _placesState = MutableStateFlow<PlacesUiState>(PlacesUiState.Idle)
    val placesState: StateFlow<PlacesUiState> = _placesState.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 6)
    val snackbarEvents = _snackbarEvents.asSharedFlow()

    val settings: StateFlow<UserSettings> = repository.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UserSettings()
        )

    private val conversationsRawState: StateFlow<UiState<List<FirestoreConversation>>> =
        repository.observeConversations(currentUserId)
            .map<List<FirestoreConversation>, UiState<List<FirestoreConversation>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing conversations", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load conversations"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    val filteredConversations: StateFlow<List<FirestoreConversation>> = combine(
        conversationsRawState,
        _searchQuery
    ) { state, query ->
        val list = (state as? UiState.Success)?.data ?: emptyList()
        val q = query.trim()
        if (q.isEmpty()) list else list.filter { it.title.contains(q, ignoreCase = true) }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = emptyList()
    )

    val activeMessagesState: StateFlow<UiState<List<FirestoreMessage>>> = _activeConversationId
        .flatMapLatest { convId ->
            if (convId == null) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeMessages(currentUserId, convId)
                    .map<List<FirestoreMessage>, UiState<List<FirestoreMessage>>> { UiState.Success(it) }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val rootError = firestoreError ?: error
                        Log.w(TAG, "Error observing messages", rootError)
                        emit(UiState.Error(rootError.message ?: "Failed to observe messages"))
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Success(emptyList())
        )

    val personas: StateFlow<List<FirestorePersona>> = repository.observeCustomPersonas(currentUserId)
        .map { custom -> repository.builtInPersonas(currentUserId) + custom }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(repository.builtInPersonas(currentUserId))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = repository.builtInPersonas(currentUserId)
        )

    val savedInsightsState: StateFlow<UiState<List<FirestoreSavedInsight>>> =
        repository.observeSavedInsights(currentUserId)
            .map<List<FirestoreSavedInsight>, UiState<List<FirestoreSavedInsight>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                emit(UiState.Error(rootError.message ?: "Failed to load saved insights"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    val gameScoresState: StateFlow<UiState<List<FirestoreGameScore>>> =
        repository.observeGameScores(currentUserId)
            .map<List<FirestoreGameScore>, UiState<List<FirestoreGameScore>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                emit(UiState.Error(rootError.message ?: "Failed to load scores"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    private var activeGenerationJob: Job? = null

    init {
        viewModelScope.launch {
            val initialSettings = repository.settingsFlow.first()
            _selectedDepth.value = initialSettings.defaultReasoningDepth
        }
    }

    fun selectDestination(dest: AppDestination) {
        _destination.value = dest
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun updateDraftInput(text: String) {
        _draftInput.value = text
    }

    fun toggleSearchGrounding() {
        _searchGroundingEnabled.value = !_searchGroundingEnabled.value
    }

    fun attachImage(uri: String?) {
        _attachedImageUri.value = uri
        if (uri != null && _selectedMode.value == CognitiveMode.CORE) {
            _selectedMode.value = CognitiveMode.VISION
        }
    }

    fun selectMode(mode: CognitiveMode) {
        _selectedMode.value = mode
        val convId = _activeConversationId.value ?: return
        viewModelScope.launch {
            repository.updateConversationMeta(convId, mode = mode)
        }
    }

    fun selectDepth(depth: ReasoningDepth) {
        _selectedDepth.value = depth
    }

    fun selectPersona(persona: FirestorePersona) {
        _selectedPersonaId.value = persona.id
        val preferredMode = CognitiveMode.entries.firstOrNull { it.name == persona.preferredModeName }
            ?: CognitiveMode.CORE
        _selectedMode.value = preferredMode
        val convId = _activeConversationId.value
        if (convId != null) {
            viewModelScope.launch {
                repository.updateConversationMeta(convId, mode = preferredMode, personaId = persona.id)
            }
        }
    }

    fun startNewChat(
        mode: CognitiveMode = _selectedMode.value,
        personaId: String = _selectedPersonaId.value,
        depth: ReasoningDepth = _selectedDepth.value
    ) {
        activeGenerationJob?.cancel()
        _streamState.value = StreamState.Idle
        _activeConversationId.value = null
        _selectedMode.value = mode
        _selectedPersonaId.value = personaId
        _selectedDepth.value = depth
        _attachedImageUri.value = null
        _destination.value = AppDestination.CHAT
    }

    fun selectConversation(conversation: FirestoreConversation) {
        activeGenerationJob?.cancel()
        _streamState.value = StreamState.Idle
        _activeConversationId.value = conversation.id
        _selectedMode.value = CognitiveMode.entries.firstOrNull { it.name == conversation.modeName }
            ?: CognitiveMode.CORE
        _selectedPersonaId.value = conversation.personaId
        _destination.value = AppDestination.CHAT
    }

    fun openConversationById(conversationId: String) {
        val list = (conversationsRawState.value as? UiState.Success)?.data ?: emptyList()
        val found = list.firstOrNull { it.id == conversationId }
        if (found != null) {
            selectConversation(found)
        } else {
            _activeConversationId.value = conversationId
            _destination.value = AppDestination.CHAT
        }
    }

    fun launchPromptTool(tool: PromptTool) {
        startNewChat(mode = tool.mode, depth = tool.depth)
        if (tool.mode == CognitiveMode.VISION) {
            _draftInput.value = tool.starterPrompt
            _snackbarEvents.tryEmit("Attach an image or screenshot, then tap Send")
        } else {
            sendMessage(overridePrompt = tool.starterPrompt)
        }
    }

    fun sendMessage(overridePrompt: String? = null) {
        val rawPrompt = (overridePrompt ?: _draftInput.value).trim()
        val imageUri = _attachedImageUri.value
        if (rawPrompt.isEmpty() && imageUri == null) return
        if (_streamState.value is StreamState.Generating) return

        val effectivePrompt = rawPrompt.ifEmpty { "Analyze this attached image in detail." }
        if (overridePrompt == null) {
            _draftInput.value = ""
        }
        _attachedImageUri.value = null

        val mode = _selectedMode.value
        val depth = _selectedDepth.value
        val personaId = _selectedPersonaId.value
        val useSearch = _searchGroundingEnabled.value

        activeGenerationJob = viewModelScope.launch {
            try {
                var convId = _activeConversationId.value
                val isNew = convId == null
                if (convId == null) {
                    val createdTitle = repository.generateThreadTitle(effectivePrompt)
                    val res = repository.createConversation(createdTitle, mode, personaId)
                    convId = res.getOrElse { err ->
                        _streamState.value = StreamState.Error(err.localizedMessage ?: "Failed to create thread")
                        return@launch
                    }
                    _activeConversationId.value = convId
                }

                val existingMessages = if (isNew) {
                    emptyList()
                } else {
                    (activeMessagesState.value as? UiState.Success)?.data.orEmpty()
                }

                val userMsgRes = repository.addUserMessage(
                    conversationId = convId,
                    content = effectivePrompt,
                    imageUri = imageUri,
                    mode = mode,
                    depth = depth
                )
                if (userMsgRes.isFailure) {
                    _streamState.value = StreamState.Error(
                        userMsgRes.exceptionOrNull()?.localizedMessage ?: "Failed to save message"
                    )
                    return@launch
                }

                runGeneration(
                    conversationId = convId,
                    prompt = effectivePrompt,
                    imageUri = imageUri,
                    mode = mode,
                    depth = depth,
                    personaId = personaId,
                    useSearchGrounding = useSearch,
                    history = existingMessages.takeLast(12).map { it.role to it.content } + ("user" to effectivePrompt)
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Gemini generation timed out", e)
                _streamState.value = StreamState.Error("Generation timed out after 60 seconds. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini generation failed", e)
                _streamState.value = StreamState.Error(e.localizedMessage ?: "Failed to generate response.")
            }
        }
    }

    fun regenerateLastResponse() {
        val convId = _activeConversationId.value ?: return
        val messages = (activeMessagesState.value as? UiState.Success)?.data.orEmpty()
        val lastUser = messages.lastOrNull { it.role == "user" } ?: return
        if (_streamState.value is StreamState.Generating) return

        activeGenerationJob = viewModelScope.launch {
            try {
                val lastMessage = messages.lastOrNull()
                if (lastMessage != null && lastMessage.role == "assistant") {
                    repository.deleteMessage(convId, lastMessage.id)
                }
                val historyWithoutLast = messages.dropLastWhile { it.role == "assistant" }
                    .takeLast(12)
                    .map { it.role to it.content }
                runGeneration(
                    conversationId = convId,
                    prompt = lastUser.content,
                    imageUri = lastUser.imageUri,
                    mode = _selectedMode.value,
                    depth = _selectedDepth.value,
                    personaId = _selectedPersonaId.value,
                    useSearchGrounding = _searchGroundingEnabled.value,
                    history = historyWithoutLast
                )
            } catch (e: TimeoutCancellationException) {
                _streamState.value = StreamState.Error("Regeneration timed out after 60 seconds.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to regenerate", e)
                _streamState.value = StreamState.Error(e.localizedMessage ?: "Regeneration failed.")
            }
        }
    }

    fun stopGenerating() {
        val current = _streamState.value
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        _streamState.value = StreamState.Idle

        if (current is StreamState.Generating && current.answerText.isNotBlank()) {
            viewModelScope.launch {
                repository.addAssistantMessage(
                    conversationId = current.conversationId,
                    content = current.answerText + "\n\n_(Stopped)_",
                    thinkingTrace = "",
                    mode = current.mode,
                    depth = current.depth,
                    followUps = emptyList(),
                    groundingSources = current.groundingSources
                )
            }
        }
    }

    private suspend fun runGeneration(
        conversationId: String,
        prompt: String,
        imageUri: String?,
        mode: CognitiveMode,
        depth: ReasoningDepth,
        personaId: String,
        useSearchGrounding: Boolean,
        history: List<Pair<String, String>>
    ) {
        val persona = personas.value.firstOrNull { it.id == personaId }
            ?: repository.builtInPersonas(currentUserId).first()

        val request = AiGenerationRequest(
            prompt = prompt,
            mode = mode,
            depth = depth,
            personaName = persona.name,
            personaSystemPrompt = persona.systemPrompt,
            imageUri = imageUri,
            useSearchGrounding = useSearchGrounding,
            conversationHistory = history
        )

        var latestAnswer = ""
        var latestFollowUps = emptyList<String>()
        var latestSources = emptyList<String>()

        _streamState.value = StreamState.Generating(
            conversationId = conversationId,
            answerText = "",
            groundingSources = emptyList(),
            mode = mode,
            depth = depth
        )

        repository.streamAiResponse(request).collect { event ->
            latestAnswer = event.answerText
            if (event.followUps.isNotEmpty()) latestFollowUps = event.followUps
            if (event.groundingSources.isNotEmpty()) latestSources = event.groundingSources
            _streamState.value = StreamState.Generating(
                conversationId = conversationId,
                answerText = latestAnswer,
                groundingSources = latestSources,
                mode = mode,
                depth = depth
            )
        }

        if (latestAnswer.isNotBlank()) {
            val saveRes = repository.addAssistantMessage(
                conversationId = conversationId,
                content = latestAnswer,
                thinkingTrace = "",
                mode = mode,
                depth = depth,
                followUps = latestFollowUps,
                groundingSources = latestSources
            )
            if (saveRes.isFailure) {
                _snackbarEvents.tryEmit("Failed to sync assistant message to cloud")
            }
        }
        _streamState.value = StreamState.Idle
    }

    fun generateImage(prompt: String, aspect: ImageAspectOption) {
        if (prompt.isBlank()) return
        viewModelScope.launch {
            _imageGenState.value = ImageGenUiState.Loading
            try {
                val bmp = repository.generateImage(prompt.trim(), aspect)
                _imageGenState.value = ImageGenUiState.Success(bmp, prompt.trim())
            } catch (e: TimeoutCancellationException) {
                _imageGenState.value = ImageGenUiState.Error("Image generation timed out after 60 seconds.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Image generation failed", e)
                _imageGenState.value = ImageGenUiState.Error(e.localizedMessage ?: "Image generation failed.")
            }
        }
    }

    fun editImage(inputBitmap: Bitmap, instruction: String) {
        if (instruction.isBlank()) return
        viewModelScope.launch {
            _imageGenState.value = ImageGenUiState.Loading
            try {
                val bmp = repository.editImage(inputBitmap, instruction.trim())
                _imageGenState.value = ImageGenUiState.Success(bmp, instruction.trim())
            } catch (e: TimeoutCancellationException) {
                _imageGenState.value = ImageGenUiState.Error("Image editing timed out after 60 seconds.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Image editing failed", e)
                _imageGenState.value = ImageGenUiState.Error(e.localizedMessage ?: "Image editing failed.")
            }
        }
    }

    fun transcribeAudioClip(audioBytes: ByteArray) {
        viewModelScope.launch {
            _voiceLabState.value = VoiceLabUiState.Processing
            try {
                val transcript = repository.transcribeAudio(audioBytes)
                _voiceLabState.value = VoiceLabUiState.Transcribed(transcript)
            } catch (e: TimeoutCancellationException) {
                _voiceLabState.value = VoiceLabUiState.Error("Transcription timed out after 60 seconds.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Audio transcription failed", e)
                _voiceLabState.value = VoiceLabUiState.Error(e.localizedMessage ?: "Audio transcription failed.")
            }
        }
    }

    fun sendVoiceConversationTurn(
        audioBytes: ByteArray,
        onAssistantReply: (String) -> Unit
    ) {
        viewModelScope.launch {
            _voiceLabState.value = VoiceLabUiState.Processing
            try {
                val persona = personas.value.firstOrNull { it.id == _selectedPersonaId.value }
                    ?: repository.builtInPersonas(currentUserId).first()
                val historyPairs = _voiceConversationHistory.value.flatMap {
                    listOf("user" to it.userTranscript, "assistant" to it.assistantReply)
                }
                val result = repository.processVoiceTurn(
                    audioBytes = audioBytes,
                    systemPrompt = persona.systemPrompt,
                    history = historyPairs
                )
                val turn = VoiceTurnBubble(
                    id = "${System.currentTimeMillis()}",
                    userTranscript = result.userTranscript,
                    assistantReply = result.assistantReply
                )
                _voiceConversationHistory.value = _voiceConversationHistory.value + turn
                _voiceLabState.value = VoiceLabUiState.Idle
                if (result.assistantReply.isNotBlank()) {
                    onAssistantReply(result.assistantReply)
                }
            } catch (e: TimeoutCancellationException) {
                _voiceLabState.value = VoiceLabUiState.Error("Voice turn timed out after 60 seconds.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Voice conversation turn failed", e)
                _voiceLabState.value = VoiceLabUiState.Error(e.localizedMessage ?: "Voice turn failed.")
            }
        }
    }

    fun clearVoiceHistory() {
        _voiceConversationHistory.value = emptyList()
        _voiceLabState.value = VoiceLabUiState.Idle
    }

    fun searchPlacesWithGrounding(query: String) {
        if (query.isBlank()) return
        viewModelScope.launch {
            _placesState.value = PlacesUiState.Loading
            try {
                val result = repository.explorePlacesWithSearch(query.trim())
                _placesState.value = PlacesUiState.Success(result)
            } catch (e: TimeoutCancellationException) {
                _placesState.value = PlacesUiState.Error("Search timed out after 60 seconds.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Places grounding failed", e)
                _placesState.value = PlacesUiState.Error(e.localizedMessage ?: "Place search failed.")
            }
        }
    }

    fun recordArcadeScore(score: Long, wave: Long) {
        viewModelScope.launch {
            val res = repository.recordGameScore("AETHER_PULSE", score, wave)
            if (res.isSuccess) {
                _snackbarEvents.tryEmit("High score synced to cloud: $score")
            }
        }
    }

    fun renameConversation(id: String, title: String) {
        viewModelScope.launch {
            val res = repository.updateConversationMeta(id, title = title)
            if (res.isFailure) _snackbarEvents.tryEmit("Failed to rename thread")
        }
    }

    fun togglePinConversation(conversation: FirestoreConversation) {
        viewModelScope.launch {
            repository.updateConversationMeta(conversation.id, pinned = !conversation.pinned)
        }
    }

    fun deleteConversation(id: String) {
        viewModelScope.launch {
            if (_activeConversationId.value == id) {
                activeGenerationJob?.cancel()
                _streamState.value = StreamState.Idle
                _activeConversationId.value = null
            }
            repository.deleteConversation(id)
        }
    }

    fun clearAllConversations() {
        viewModelScope.launch {
            activeGenerationJob?.cancel()
            _streamState.value = StreamState.Idle
            _activeConversationId.value = null
            val res = repository.clearAllConversations()
            _snackbarEvents.tryEmit(
                if (res.isSuccess) "All cloud conversations cleared" else "Failed to clear conversations"
            )
        }
    }

    fun toggleBookmark(message: FirestoreMessage) {
        viewModelScope.launch {
            val res = repository.toggleBookmark(message)
            if (res.isSuccess) {
                _snackbarEvents.tryEmit(if (!message.bookmarked) "Saved to Insights" else "Removed from Insights")
            } else {
                _snackbarEvents.tryEmit("Failed to update bookmark")
            }
        }
    }

    fun deleteSavedInsight(insight: FirestoreSavedInsight) {
        viewModelScope.launch {
            repository.deleteSavedInsight(insight)
        }
    }

    fun saveCustomPersona(
        name: String,
        roleTag: String,
        systemPrompt: String,
        preferredMode: CognitiveMode
    ) {
        if (name.isBlank() || systemPrompt.isBlank()) return
        viewModelScope.launch {
            val res = repository.saveCustomPersona(name, roleTag, systemPrompt, preferredMode)
            if (res.isSuccess) {
                _selectedPersonaId.value = res.getOrThrow()
                _selectedMode.value = preferredMode
                _snackbarEvents.tryEmit("Persona \"$name\" saved & active")
            } else {
                _snackbarEvents.tryEmit("Failed to save persona")
            }
        }
    }

    fun deleteCustomPersona(id: String) {
        viewModelScope.launch {
            if (_selectedPersonaId.value == id) {
                _selectedPersonaId.value = "persona_aether"
                _selectedMode.value = CognitiveMode.CORE
            }
            repository.deleteCustomPersona(id)
        }
    }

    fun sendTextToChat(promptText: String, mode: CognitiveMode = CognitiveMode.CORE) {
        startNewChat(mode = mode)
        _draftInput.value = promptText
    }

    fun updateTheme(pref: ThemePreference) {
        viewModelScope.launch { repository.setThemePreference(pref) }
    }

    fun updateDefaultDepth(depth: ReasoningDepth) {
        viewModelScope.launch {
            repository.setDefaultReasoningDepth(depth)
            _selectedDepth.value = depth
        }
    }

    fun updateExpandThinking(expanded: Boolean) {
        viewModelScope.launch { repository.setExpandThinkingByDefault(expanded) }
    }

    fun updateDynamicColor(enabled: Boolean) {
        viewModelScope.launch { repository.setDynamicColorEnabled(enabled) }
    }

    fun notifyMessage(msg: String) {
        _snackbarEvents.tryEmit(msg)
    }

    companion object {
        fun provideFactory(currentUserId: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) { "APPLICATION_KEY missing" } as Application
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                val repo = WorkspaceRepository(
                    firestoreRepo = FirestoreRepository(db),
                    aiRepository = FirebaseAiRepository(app.applicationContext),
                    settingsStore = SettingsDataStore(app.applicationContext)
                )
                AetherViewModel(repo, currentUserId)
            }
        }
    }
}
