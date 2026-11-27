package com.example

import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberDrawerState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.remote.FirestoreMessage
import com.example.domain.ThemePreference
import com.example.firebase.authStateFlow
import com.example.firebase.configureAppCheck
import com.example.firebase.signOut
import com.example.ui.AetherViewModel
import com.example.ui.AppDestination
import com.example.ui.components.AetherDrawerContent
import com.example.ui.screens.ArcadeGameScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatWorkspaceScreen
import com.example.ui.screens.ImageStudioScreen
import com.example.ui.screens.MapExplorerScreen
import com.example.ui.screens.SavedInsightsScreen
import com.example.ui.screens.Scene3DStudioScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.screens.VoiceLabScreen
import com.example.ui.theme.AetherTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Must configure Firebase App Check before any Firebase SDK usage or Compose UI init.
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            val currentUser by Firebase.auth.authStateFlow().collectAsStateWithLifecycle(
                initialValue = Firebase.auth.currentUser
            )

            val user = currentUser
            if (user == null) {
                AetherTheme(darkTheme = isSystemInDarkTheme(), dynamicColor = false) {
                    AuthScreen(onAuthSuccess = {})
                }
            } else {
                key(user.uid) {
                    val viewModel: AetherViewModel = viewModel(
                        key = user.uid,
                        factory = AetherViewModel.provideFactory(user.uid)
                    )
                    val settings by viewModel.settings.collectAsStateWithLifecycle()
                    val darkTheme = when (settings.themePreference) {
                        ThemePreference.DARK -> true
                        ThemePreference.LIGHT -> false
                        ThemePreference.SYSTEM -> isSystemInDarkTheme()
                    }
                    AetherTheme(
                        darkTheme = darkTheme,
                        dynamicColor = settings.dynamicColorEnabled
                    ) {
                        AetherAppRoot(
                            user = user,
                            viewModel = viewModel
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AetherAppRoot(
    user: FirebaseUser,
    viewModel: AetherViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    val destination by viewModel.destination.collectAsStateWithLifecycle()
    val conversations by viewModel.filteredConversations.collectAsStateWithLifecycle()
    val activeConversationId by viewModel.activeConversationId.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val messagesState by viewModel.activeMessagesState.collectAsStateWithLifecycle()
    val streamState by viewModel.streamState.collectAsStateWithLifecycle()
    val selectedMode by viewModel.selectedMode.collectAsStateWithLifecycle()
    val selectedDepth by viewModel.selectedDepth.collectAsStateWithLifecycle()
    val searchGroundingEnabled by viewModel.searchGroundingEnabled.collectAsStateWithLifecycle()
    val personas by viewModel.personas.collectAsStateWithLifecycle()
    val selectedPersonaId by viewModel.selectedPersonaId.collectAsStateWithLifecycle()
    val draftInput by viewModel.draftInput.collectAsStateWithLifecycle()
    val attachedImageUri by viewModel.attachedImageUri.collectAsStateWithLifecycle()
    val savedInsightsState by viewModel.savedInsightsState.collectAsStateWithLifecycle()
    val imageGenState by viewModel.imageGenState.collectAsStateWithLifecycle()
    val voiceLabState by viewModel.voiceLabState.collectAsStateWithLifecycle()
    val voiceTurns by viewModel.voiceConversationHistory.collectAsStateWithLifecycle()
    val placesState by viewModel.placesState.collectAsStateWithLifecycle()
    val gameScoresState by viewModel.gameScoresState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    val activePersona = remember(personas, selectedPersonaId) {
        personas.firstOrNull { it.id == selectedPersonaId }
    }

    var speakingMessageId by remember { mutableStateOf<String?>(null) }
    var ttsReady by remember { mutableStateOf(false) }
    val tts = remember(context) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine?.language = Locale.getDefault()
                ttsReady = true
            }
        }
        engine
    }

    DisposableEffect(tts) {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                if (speakingMessageId == utteranceId) speakingMessageId = null
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (speakingMessageId == utteranceId) speakingMessageId = null
            }
        })
        onDispose {
            tts.stop()
            tts.shutdown()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val speakPlainText: (String, String) -> Unit = { utteranceId, text ->
        if (ttsReady) {
            val cleanText = text
                .replace(Regex("```[\\s\\S]*?```"), "Code snippet omitted.")
                .replace(Regex("[#*`>_]"), "")
            speakingMessageId = utteranceId
            tts.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        }
    }

    val handleSpeakToggle: (FirestoreMessage) -> Unit = { msg ->
        if (speakingMessageId == msg.id) {
            tts.stop()
            speakingMessageId = null
        } else if (ttsReady) {
            speakPlainText(msg.id, msg.content)
        } else {
            viewModel.notifyMessage("Text-to-Speech is not ready on this device")
        }
    }

    val handleSignOut: () -> Unit = {
        tts.stop()
        signOut(
            credentialManager = credentialManager,
            scope = scope
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val usePermanentDrawer = maxWidth >= 840.dp
        val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

        val drawerContent: @Composable () -> Unit = {
            AetherDrawerContent(
                destination = destination,
                conversations = conversations,
                activeConversationId = activeConversationId,
                searchQuery = searchQuery,
                userDisplayName = user.displayName,
                userEmail = user.email,
                userPhotoUrl = user.photoUrl?.toString(),
                onSearchQueryChange = viewModel::updateSearchQuery,
                onNewChat = {
                    viewModel.startNewChat()
                    scope.launch { drawerState.close() }
                },
                onSelectDestination = { dest ->
                    viewModel.selectDestination(dest)
                    scope.launch { drawerState.close() }
                },
                onSelectConversation = { conv ->
                    viewModel.selectConversation(conv)
                    scope.launch { drawerState.close() }
                },
                onTogglePin = viewModel::togglePinConversation,
                onRenameConversation = viewModel::renameConversation,
                onDeleteConversation = viewModel::deleteConversation,
                onSignOutClick = {
                    scope.launch { drawerState.close() }
                    handleSignOut()
                }
            )
        }

        val screenContent: @Composable () -> Unit = {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) }
            ) { innerPadding ->
                val contentModifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = innerPadding.calculateLeftPadding(LayoutDirection.Ltr),
                        end = innerPadding.calculateRightPadding(LayoutDirection.Ltr)
                    )
                val openDrawer: () -> Unit = { scope.launch { drawerState.open() } }
                val showMenu = !usePermanentDrawer
                val backToChat: () -> Unit = { viewModel.selectDestination(AppDestination.CHAT) }

                when (destination) {
                    AppDestination.CHAT -> ChatWorkspaceScreen(
                        showMenuButton = showMenu,
                        onOpenDrawer = openDrawer,
                        onNewChat = { viewModel.startNewChat() },
                        messagesState = messagesState,
                        streamState = streamState,
                        selectedMode = selectedMode,
                        selectedDepth = selectedDepth,
                        searchGroundingEnabled = searchGroundingEnabled,
                        activePersona = activePersona,
                        expandThinkingByDefault = settings.expandThinkingByDefault,
                        draftInput = draftInput,
                        attachedImageUri = attachedImageUri,
                        speakingMessageId = speakingMessageId,
                        onDraftChange = viewModel::updateDraftInput,
                        onSelectMode = viewModel::selectMode,
                        onSelectDepth = viewModel::selectDepth,
                        onToggleSearchGrounding = viewModel::toggleSearchGrounding,
                        onAttachImage = viewModel::attachImage,
                        onSendMessage = viewModel::sendMessage,
                        onStopGenerating = viewModel::stopGenerating,
                        onRegenerate = viewModel::regenerateLastResponse,
                        onToggleBookmark = viewModel::toggleBookmark,
                        onSpeakToggle = handleSpeakToggle,
                        onLaunchTool = viewModel::launchPromptTool,
                        onNavigateDestination = viewModel::selectDestination,
                        onNotify = viewModel::notifyMessage,
                        modifier = contentModifier
                    )

                    AppDestination.IMAGE_STUDIO -> ImageStudioScreen(
                        showMenuButton = showMenu,
                        onOpenDrawer = openDrawer,
                        onBackToChat = backToChat,
                        imageGenState = imageGenState,
                        onGenerateImage = viewModel::generateImage,
                        onEditImage = viewModel::editImage,
                        onNotify = viewModel::notifyMessage,
                        modifier = contentModifier
                    )

                    AppDestination.VOICE_LAB -> VoiceLabScreen(
                        showMenuButton = showMenu,
                        onOpenDrawer = openDrawer,
                        onBackToChat = backToChat,
                        voiceState = voiceLabState,
                        voiceTurns = voiceTurns,
                        onTranscribeBytes = viewModel::transcribeAudioClip,
                        onVoiceConversationBytes = { bytes ->
                            viewModel.sendVoiceConversationTurn(bytes) { reply ->
                                speakPlainText("voice_${System.currentTimeMillis()}", reply)
                            }
                        },
                        onClearVoiceHistory = viewModel::clearVoiceHistory,
                        onSendTranscriptToChat = { text ->
                            viewModel.sendTextToChat(text)
                        },
                        onNotify = viewModel::notifyMessage,
                        modifier = contentModifier
                    )

                    AppDestination.SCENE_3D -> Scene3DStudioScreen(
                        showMenuButton = showMenu,
                        onOpenDrawer = openDrawer,
                        onBackToChat = backToChat,
                        modifier = contentModifier
                    )

                    AppDestination.ARCADE -> ArcadeGameScreen(
                        showMenuButton = showMenu,
                        onOpenDrawer = openDrawer,
                        onBackToChat = backToChat,
                        scoresState = gameScoresState,
                        onRecordScore = viewModel::recordArcadeScore,
                        modifier = contentModifier
                    )

                    AppDestination.MAP_EXPLORER -> MapExplorerScreen(
                        showMenuButton = showMenu,
                        onOpenDrawer = openDrawer,
                        onBackToChat = backToChat,
                        placesState = placesState,
                        onSearchPlaces = viewModel::searchPlacesWithGrounding,
                        modifier = contentModifier
                    )

                    AppDestination.STUDIO -> StudioScreen(
                        showMenuButton = showMenu,
                        onOpenDrawer = openDrawer,
                        onBackToChat = backToChat,
                        personas = personas,
                        activePersonaId = selectedPersonaId,
                        onSelectPersona = viewModel::selectPersona,
                        onSaveCustomPersona = { name, tag, prompt, mode ->
                            viewModel.saveCustomPersona(name, tag, prompt, mode)
                        },
                        onDeleteCustomPersona = viewModel::deleteCustomPersona,
                        onLaunchTool = viewModel::launchPromptTool,
                        modifier = contentModifier
                    )

                    AppDestination.SAVED -> SavedInsightsScreen(
                        showMenuButton = showMenu,
                        onOpenDrawer = openDrawer,
                        onBackToChat = backToChat,
                        insightsState = savedInsightsState,
                        onDeleteInsight = viewModel::deleteSavedInsight,
                        onOpenThread = viewModel::openConversationById,
                        onNotify = viewModel::notifyMessage,
                        modifier = contentModifier
                    )

                    AppDestination.SETTINGS -> SettingsScreen(
                        showMenuButton = showMenu,
                        onOpenDrawer = openDrawer,
                        onBackToChat = backToChat,
                        settings = settings,
                        isLiveModelConnected = viewModel.isLiveModelConnected,
                        userDisplayName = user.displayName,
                        userEmail = user.email,
                        onThemeChange = viewModel::updateTheme,
                        onDefaultDepthChange = viewModel::updateDefaultDepth,
                        onExpandThinkingChange = viewModel::updateExpandThinking,
                        onDynamicColorChange = viewModel::updateDynamicColor,
                        onClearAllThreads = viewModel::clearAllConversations,
                        onSignOut = handleSignOut,
                        modifier = contentModifier
                    )
                }
            }
        }

        if (usePermanentDrawer) {
            PermanentNavigationDrawer(
                drawerContent = {
                    PermanentDrawerSheet { drawerContent() }
                },
                content = screenContent
            )
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet { drawerContent() }
                },
                content = screenContent
            )
        }
    }
}
