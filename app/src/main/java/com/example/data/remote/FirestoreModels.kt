package com.example.data.remote

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class FirestoreConversation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val modeName: String = "CORE",
    val personaId: String = "persona_aether",
    val pinned: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val conversationId: String = "",
    val role: String = "user",
    val content: String = "",
    val thinkingTrace: String = "",
    val imageUri: String? = null,
    val modeName: String = "CORE",
    val reasoningDepth: String = "BALANCED",
    val bookmarked: Boolean = false,
    val followUpSuggestions: List<String> = emptyList(),
    val groundingSources: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestorePersona(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val roleTag: String = "",
    val systemPrompt: String = "",
    val preferredModeName: String = "CORE",
    val custom: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreSavedInsight(
    @DocumentId val id: String = "",
    val userId: String = "",
    val conversationId: String = "",
    val messageId: String = "",
    val content: String = "",
    val modeName: String = "CORE",
    val reasoningDepth: String = "BALANCED",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreGameScore(
    @DocumentId val id: String = "",
    val userId: String = "",
    val gameMode: String = "AETHER_PULSE",
    val score: Long = 0L,
    val wave: Long = 1L,
    @ServerTimestamp val createdAt: Timestamp? = null
)
