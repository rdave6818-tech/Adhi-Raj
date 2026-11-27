package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.example.domain.AiGenerationRequest
import com.example.domain.AiStreamEvent
import com.example.domain.CognitiveMode
import com.example.domain.GroundedPlacesResult
import com.example.domain.ImageAspectOption
import com.example.domain.PlaceRecommendation
import com.example.domain.ReasoningDepth
import com.example.domain.VoiceTurnResult
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import kotlin.math.max

private const val TAG = "FirebaseAiRepository"
private const val AI_TIMEOUT_MS = 60_000L

class FirebaseAiRepository(private val appContext: Context) : AiRepository {

    override val isLiveModelConnected: Boolean = true

    private val titleModel by lazy {
        Firebase.ai.generativeModel(modelName = "gemini-3.5-flash-lite")
    }

    private val transcriptionModel by lazy {
        Firebase.ai.generativeModel(modelName = "gemini-3.8-flash")
    }

    private val voiceTurnSchema = Schema.obj(
        properties = mapOf(
            "userTranscript" to Schema.string(description = "Exact transcription of what the user spoke in the audio"),
            "assistantReply" to Schema.string(description = "Clear, concise, natural conversational response to be spoken aloud")
        )
    )

    private val voiceTurnModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = voiceTurnSchema
            }
        )
    }

    private val placesSchema = Schema.obj(
        properties = mapOf(
            "summaryMarkdown" to Schema.string(description = "Helpful overview answering the location/place query"),
            "places" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string(),
                        "category" to Schema.string(),
                        "highlight" to Schema.string(),
                        "mapQuery" to Schema.string(description = "Search query string suitable for opening in Google Maps")
                    )
                ),
                description = "Up to 5 recommended places or landmarks"
            )
        )
    )

    override fun streamResponse(request: AiGenerationRequest): Flow<AiStreamEvent> = flow {
        val systemText = buildString {
            appendLine("You are ${request.personaName}, an advanced AI assistant operating in ${request.mode.displayName} mode.")
            appendLine("Role instructions: ${request.personaSystemPrompt}")
            appendLine("Mode guidance: ${request.mode.systemHint}")
            if (request.depth == ReasoningDepth.DEEP_THINK || request.mode == CognitiveMode.STRATEGIST) {
                appendLine("Structure your response cleanly. Start with a brief '### Reasoning Steps' section before your main answer.")
            }
        }

        val tools = if (request.useSearchGrounding) listOf(Tool.googleSearch()) else emptyList()
        val model = Firebase.ai.generativeModel(
            modelName = request.depth.modelId,
            systemInstruction = content { text(systemText) },
            tools = tools
        )

        val historyContents: List<Content> = request.conversationHistory
            .filter { it.second.isNotBlank() }
            .dropLast(1) // Exclude just-saved current user prompt if already appended
            .map { (role, text) ->
                val mappedRole = if (role == "assistant") "model" else "user"
                content(mappedRole) { text(text) }
            }

        val attachedBitmap = request.imageUri?.let { loadScaledBitmap(it) }
        val userContent = content("user") {
            if (attachedBitmap != null) {
                image(attachedBitmap)
            }
            text(request.prompt)
        }

        val chat = model.startChat(history = historyContents)
        val accumulated = StringBuilder()
        val collectedSources = linkedSetOf<String>()

        withTimeout(AI_TIMEOUT_MS) {
            chat.sendMessageStream(userContent).collect { chunk ->
                val chunkText = chunk.text.orEmpty()
                if (chunkText.isNotEmpty()) {
                    accumulated.append(chunkText)
                }
                chunk.candidates.firstOrNull()?.groundingMetadata?.groundingChunks?.forEach { gChunk ->
                    val web = gChunk.web
                    val title = web?.title?.takeIf { it.isNotBlank() }
                    val uri = web?.uri?.takeIf { it.isNotBlank() }
                    if (uri != null) {
                        collectedSources += if (title != null) "$title — $uri" else uri
                    }
                }
                emit(
                    AiStreamEvent(
                        thinkingText = "",
                        answerText = accumulated.toString(),
                        groundingSources = collectedSources.toList(),
                        isComplete = false
                    )
                )
            }
        }

        val finalAnswer = accumulated.toString().trim()
        if (finalAnswer.isEmpty()) {
            throw IllegalStateException("Gemini returned an empty response.")
        }

        emit(
            AiStreamEvent(
                thinkingText = "",
                answerText = finalAnswer,
                followUps = suggestFollowUps(request.mode),
                groundingSources = collectedSources.toList(),
                isComplete = true
            )
        )
    }

    override suspend fun generateThreadTitle(firstPrompt: String): String {
        val fallback = firstPrompt.replace("\n", " ").trim().split(Regex("\\s+")).take(5).joinToString(" ")
            .ifBlank { "New Thread" }
        return try {
            withTimeout(15_000L) {
                val res = titleModel.generateContent(
                    "Summarize this user prompt into a concise 3 to 5 word title without quotes or punctuation: $firstPrompt"
                )
                res.text?.trim()?.take(60)?.ifBlank { fallback } ?: fallback
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Title generation fallback used", e)
            fallback
        }
    }

    override suspend fun generateImage(prompt: String, aspect: ImageAspectOption): Bitmap {
        val config = generationConfig {
            responseModalities = listOf(ResponseModality.IMAGE)
            if (aspect != ImageAspectOption.SQUARE) {
                val ratio = when (aspect) {
                    ImageAspectOption.LANDSCAPE -> AspectRatio.LANDSCAPE_16x9
                    ImageAspectOption.PORTRAIT -> AspectRatio.PORTRAIT_9x16
                    ImageAspectOption.CLASSIC -> AspectRatio.LANDSCAPE_4x3
                    ImageAspectOption.SQUARE -> AspectRatio.SQUARE_1x1
                }
                imageConfig = ImageConfig.builder()
                    .setAspectRatio(ratio)
                    .setImageSize(ImageSize.SIZE_1K)
                    .build()
            }
        }
        val imageModel = Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = config
        )
        return withTimeout(AI_TIMEOUT_MS) {
            val response = imageModel.generateContent(prompt)
            val imagePart = response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()
            imagePart?.image ?: throw IllegalStateException("No image was returned by gemini-nano-banana-2.1.")
        }
    }

    override suspend fun editImage(inputBitmap: Bitmap, editInstruction: String): Bitmap {
        val imageModel = Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
        return withTimeout(AI_TIMEOUT_MS) {
            val response = imageModel.generateContent(
                content {
                    image(inputBitmap)
                    text(editInstruction)
                }
            )
            val imagePart = response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()
            imagePart?.image ?: throw IllegalStateException("No edited image was returned by gemini-nano-banana-2.1.")
        }
    }

    override suspend fun transcribeAudio(audioBytes: ByteArray, mimeType: String): String {
        return withTimeout(AI_TIMEOUT_MS) {
            val response = transcriptionModel.generateContent(
                content {
                    inlineData(audioBytes, mimeType)
                    text("Transcribe the spoken audio accurately with proper punctuation. Output only the transcript text.")
                }
            )
            response.text?.trim()?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Audio transcription returned empty text.")
        }
    }

    override suspend fun processVoiceTurn(
        audioBytes: ByteArray,
        mimeType: String,
        systemPrompt: String,
        history: List<Pair<String, String>>
    ): VoiceTurnResult {
        val historyContext = history.takeLast(6).joinToString("\n") { (r, t) -> "$r: $t" }
        return withTimeout(AI_TIMEOUT_MS) {
            val response = voiceTurnModel.generateContent(
                content {
                    inlineData(audioBytes, mimeType)
                    text(
                        buildString {
                            appendLine("System role: $systemPrompt")
                            if (historyContext.isNotBlank()) {
                                appendLine("Recent context:\n$historyContext")
                            }
                            append("Listen to the attached user voice clip, transcribe it into 'userTranscript', and provide a concise, helpful spoken response in 'assistantReply' (plain conversational text, under 90 words).")
                        }
                    )
                }
            )
            val jsonStr = response.text ?: throw IllegalStateException("Voice model returned empty output.")
            val json = JSONObject(jsonStr)
            VoiceTurnResult(
                userTranscript = json.optString("userTranscript", "(Voice message)").trim(),
                assistantReply = json.optString("assistantReply", "").trim()
            )
        }
    }

    override suspend fun explorePlacesWithSearch(query: String): GroundedPlacesResult {
        val groundedModel = Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            tools = listOf(Tool.googleSearch()),
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = placesSchema
            }
        )
        return withTimeout(AI_TIMEOUT_MS) {
            val response = groundedModel.generateContent(
                "Using up-to-date Google Search data, answer this place/travel/location query and return up to 5 real places with map search queries: $query"
            )
            val jsonStr = response.text ?: throw IllegalStateException("Places search returned empty response.")
            val json = JSONObject(jsonStr)
            val summary = json.optString("summaryMarkdown", "")
            val placesJson = json.optJSONArray("places")
            val places = buildList {
                if (placesJson != null) {
                    for (i in 0 until placesJson.length()) {
                        val obj = placesJson.getJSONObject(i)
                        add(
                            PlaceRecommendation(
                                name = obj.optString("name"),
                                category = obj.optString("category"),
                                highlight = obj.optString("highlight"),
                                mapQuery = obj.optString("mapQuery")
                            )
                        )
                    }
                }
            }
            val sources = linkedSetOf<String>()
            response.candidates.firstOrNull()?.groundingMetadata?.groundingChunks?.forEach { chunk ->
                val uri = chunk.web?.uri?.takeIf { it.isNotBlank() }
                val title = chunk.web?.title?.takeIf { it.isNotBlank() }
                if (uri != null) {
                    sources += if (title != null) "$title — $uri" else uri
                }
            }
            GroundedPlacesResult(
                summaryMarkdown = summary,
                places = places,
                sources = sources.toList()
            )
        }
    }

    private suspend fun loadScaledBitmap(uriString: String): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val uri = Uri.parse(uriString)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            val maxDim = max(bounds.outWidth, bounds.outHeight)
            var sampleSize = 1
            while (maxDim / sampleSize > 1280) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        }.getOrNull()
    }

    private fun suggestFollowUps(mode: CognitiveMode): List<String> = when (mode) {
        CognitiveMode.ARCHITECT -> listOf("Show unit tests", "Analyze edge cases", "Simplify implementation")
        CognitiveMode.STRATEGIST -> listOf("List top risks", "Create action plan", "Challenge assumptions")
        CognitiveMode.CREATIVE -> listOf("Give bolder variations", "Shorten for mobile", "Change tone")
        CognitiveMode.VISION -> listOf("Check accessibility", "Critique layout spacing", "Suggest color tweaks")
        CognitiveMode.CORE -> listOf("Explain with an example", "Summarize key takeaways", "Go deeper")
    }
}
