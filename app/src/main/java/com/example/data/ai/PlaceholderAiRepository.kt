package com.example.data.ai

import android.graphics.Bitmap
import com.example.domain.AiGenerationRequest
import com.example.domain.AiStreamEvent
import com.example.domain.GroundedPlacesResult
import com.example.domain.ImageAspectOption
import com.example.domain.VoiceTurnResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

class PlaceholderAiRepository : AiRepository {
    override val isLiveModelConnected: Boolean = false

    override fun streamResponse(request: AiGenerationRequest): Flow<AiStreamEvent> = flow {
        delay(120L)
        emit(
            AiStreamEvent(
                answerText = "> **Preview Mode** — Firebase AI Logic is active in production mode via `FirebaseAiRepository`.",
                isComplete = true
            )
        )
    }

    override suspend fun generateThreadTitle(firstPrompt: String): String =
        firstPrompt.take(40).ifBlank { "New Thread" }

    override suspend fun generateImage(prompt: String, aspect: ImageAspectOption): Bitmap {
        throw IllegalStateException("Connect Firebase AI Logic for image generation.")
    }

    override suspend fun editImage(inputBitmap: Bitmap, editInstruction: String): Bitmap {
        throw IllegalStateException("Connect Firebase AI Logic for image editing.")
    }

    override suspend fun transcribeAudio(audioBytes: ByteArray, mimeType: String): String {
        throw IllegalStateException("Connect Firebase AI Logic for audio transcription.")
    }

    override suspend fun processVoiceTurn(
        audioBytes: ByteArray,
        mimeType: String,
        systemPrompt: String,
        history: List<Pair<String, String>>
    ): VoiceTurnResult {
        throw IllegalStateException("Connect Firebase AI Logic for voice conversation.")
    }

    override suspend fun explorePlacesWithSearch(query: String): GroundedPlacesResult {
        throw IllegalStateException("Connect Firebase AI Logic for search grounding.")
    }
}
