package com.example.data.ai

import android.graphics.Bitmap
import com.example.domain.AiGenerationRequest
import com.example.domain.AiStreamEvent
import com.example.domain.GroundedPlacesResult
import com.example.domain.ImageAspectOption
import com.example.domain.VoiceTurnResult
import kotlinx.coroutines.flow.Flow

interface AiRepository {
    val isLiveModelConnected: Boolean
    fun streamResponse(request: AiGenerationRequest): Flow<AiStreamEvent>
    suspend fun generateThreadTitle(firstPrompt: String): String
    suspend fun generateImage(prompt: String, aspect: ImageAspectOption): Bitmap
    suspend fun editImage(inputBitmap: Bitmap, editInstruction: String): Bitmap
    suspend fun transcribeAudio(audioBytes: ByteArray, mimeType: String = "audio/mp4"): String
    suspend fun processVoiceTurn(
        audioBytes: ByteArray,
        mimeType: String = "audio/mp4",
        systemPrompt: String,
        history: List<Pair<String, String>>
    ): VoiceTurnResult
    suspend fun explorePlacesWithSearch(query: String): GroundedPlacesResult
}
