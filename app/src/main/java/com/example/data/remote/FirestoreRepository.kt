package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.google.firebase.Firebase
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
import java.util.UUID

class FirestoreRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun isValidDocId(id: String): Boolean =
        id.isNotBlank() && id.length <= 128 && id.matches(Regex("^[a-zA-Z0-9_\\-]+$"))

    fun observeConversations(userId: String): Flow<List<FirestoreConversation>> = flow {
        val path = "users/$userId/conversations"
        emitAll(
            db.collection("users").document(userId).collection("conversations")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreConversation::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.pinned }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMessages(userId: String, conversationId: String): Flow<List<FirestoreMessage>> = flow {
        require(isValidDocId(conversationId)) { "Invalid conversation ID" }
        val path = "users/$userId/conversations/$conversationId/messages"
        emitAll(
            db.collection("users").document(userId)
                .collection("conversations").document(conversationId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeCustomPersonas(userId: String): Flow<List<FirestorePersona>> = flow {
        val path = "users/$userId/personas"
        emitAll(
            db.collection("users").document(userId).collection("personas")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestorePersona::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeSavedInsights(userId: String): Flow<List<FirestoreSavedInsight>> = flow {
        val path = "users/$userId/saved_insights"
        emitAll(
            db.collection("users").document(userId).collection("saved_insights")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreSavedInsight::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeGameScores(userId: String): Flow<List<FirestoreGameScore>> = flow {
        val path = "users/$userId/game_scores"
        emitAll(
            db.collection("users").document(userId).collection("game_scores")
                .orderBy("score", Query.Direction.DESCENDING)
                .limit(20)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreGameScore::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createConversation(
        title: String,
        modeName: String,
        personaId: String
    ): Result<String> {
        val docId = UUID.randomUUID().toString()
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/conversations/$docId"
        return try {
            val uid = requireUserId()
            val safeTitle = title.trim().ifBlank { "New Thread" }.take(120)
            val docRef = db.collection("users").document(uid).collection("conversations").document(docId)
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "title" to safeTitle,
                "modeName" to modeName.take(40),
                "personaId" to personaId.take(128),
                "pinned" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateConversationMeta(
        conversationId: String,
        title: String? = null,
        modeName: String? = null,
        personaId: String? = null,
        pinned: Boolean? = null
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/conversations/$conversationId"
        return try {
            val uid = requireUserId()
            require(isValidDocId(conversationId)) { "Invalid conversation ID" }
            val docRef = db.collection("users").document(uid).collection("conversations").document(conversationId)
            docPath = docRef.path
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            title?.trim()?.takeIf { it.isNotEmpty() }?.let { updates["title"] = it.take(120) }
            modeName?.let { updates["modeName"] = it.take(40) }
            personaId?.let { updates["personaId"] = it.take(128) }
            pinned?.let { updates["pinned"] = it }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteConversation(conversationId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/conversations/$conversationId"
        return try {
            val uid = requireUserId()
            require(isValidDocId(conversationId)) { "Invalid conversation ID" }
            val convRef = db.collection("users").document(uid).collection("conversations").document(conversationId)
            docPath = convRef.path
            val msgs = convRef.collection("messages").get().await()
            for (doc in msgs.documents) {
                doc.reference.delete().await()
            }
            convRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearAllConversations(): Result<Unit> {
        val uid = auth.currentUser?.uid
        val path = "users/${uid ?: "unauthenticated"}/conversations"
        return try {
            val verifiedUid = requireUserId()
            val convs = db.collection("users").document(verifiedUid).collection("conversations").get().await()
            for (conv in convs.documents) {
                deleteConversation(conv.id).getOrThrow()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addMessage(
        conversationId: String,
        role: String,
        content: String,
        thinkingTrace: String = "",
        imageUri: String? = null,
        modeName: String,
        reasoningDepth: String,
        followUpSuggestions: List<String> = emptyList(),
        groundingSources: List<String> = emptyList()
    ): Result<String> {
        val msgId = UUID.randomUUID().toString()
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/conversations/$conversationId/messages/$msgId"
        return try {
            val uid = requireUserId()
            require(isValidDocId(conversationId)) { "Invalid conversation ID" }
            require(role == "user" || role == "assistant") { "Invalid role" }
            val safeFollowUps = followUpSuggestions.map { it.take(160) }.take(6)
            val safeSources = groundingSources.map { it.take(512) }.take(10)

            val convRef = db.collection("users").document(uid).collection("conversations").document(conversationId)
            val msgRef = convRef.collection("messages").document(msgId)
            docPath = msgRef.path

            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "conversationId" to conversationId,
                "role" to role,
                "content" to content.take(32000),
                "thinkingTrace" to thinkingTrace.take(16000),
                "modeName" to modeName.take(40),
                "reasoningDepth" to reasoningDepth.take(40),
                "bookmarked" to false,
                "followUpSuggestions" to safeFollowUps,
                "groundingSources" to safeSources,
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (!imageUri.isNullOrBlank()) {
                payload["imageUri"] = imageUri.take(1024)
            }
            msgRef.set(payload).await()
            convRef.update("updatedAt", FieldValue.serverTimestamp()).await()
            Result.success(msgId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteMessage(conversationId: String, messageId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/conversations/$conversationId/messages/$messageId"
        return try {
            val uid = requireUserId()
            require(isValidDocId(conversationId) && isValidDocId(messageId)) { "Invalid ID" }
            val ref = db.collection("users").document(uid)
                .collection("conversations").document(conversationId)
                .collection("messages").document(messageId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleBookmark(message: FirestoreMessage): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/conversations/${message.conversationId}/messages/${message.id}"
        return try {
            val uid = requireUserId()
            require(isValidDocId(message.conversationId) && isValidDocId(message.id)) { "Invalid ID" }
            val newState = !message.bookmarked
            val msgRef = db.collection("users").document(uid)
                .collection("conversations").document(message.conversationId)
                .collection("messages").document(message.id)
            docPath = msgRef.path
            msgRef.update("bookmarked", newState).await()

            val insightRef = db.collection("users").document(uid)
                .collection("saved_insights").document(message.id)
            if (newState) {
                insightRef.set(
                    mapOf(
                        "userId" to uid,
                        "conversationId" to message.conversationId,
                        "messageId" to message.id,
                        "content" to message.content.take(32000),
                        "modeName" to message.modeName.take(40),
                        "reasoningDepth" to message.reasoningDepth.take(40),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                insightRef.delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteSavedInsight(insight: FirestoreSavedInsight): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/saved_insights/${insight.id}"
        return try {
            val uid = requireUserId()
            require(isValidDocId(insight.id)) { "Invalid insight ID" }
            val insightRef = db.collection("users").document(uid).collection("saved_insights").document(insight.id)
            docPath = insightRef.path
            insightRef.delete().await()
            if (isValidDocId(insight.conversationId) && isValidDocId(insight.messageId)) {
                val msgRef = db.collection("users").document(uid)
                    .collection("conversations").document(insight.conversationId)
                    .collection("messages").document(insight.messageId)
                runCatching { msgRef.update("bookmarked", false).await() }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveCustomPersona(
        name: String,
        roleTag: String,
        systemPrompt: String,
        preferredModeName: String
    ): Result<String> {
        val personaId = "custom_${UUID.randomUUID()}"
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/personas/$personaId"
        return try {
            val uid = requireUserId()
            val safeName = name.trim().take(60)
            val safeTag = roleTag.trim().ifBlank { "Custom Agent" }.take(40)
            val safePrompt = systemPrompt.trim().take(2000)
            require(safeName.isNotEmpty() && safePrompt.isNotEmpty()) { "Name and system prompt required" }

            val ref = db.collection("users").document(uid).collection("personas").document(personaId)
            docPath = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "name" to safeName,
                    "roleTag" to safeTag,
                    "systemPrompt" to safePrompt,
                    "preferredModeName" to preferredModeName.take(40),
                    "custom" to true,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(personaId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteCustomPersona(personaId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/personas/$personaId"
        return try {
            val uid = requireUserId()
            require(isValidDocId(personaId)) { "Invalid persona ID" }
            val ref = db.collection("users").document(uid).collection("personas").document(personaId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordGameScore(gameMode: String, score: Long, wave: Long): Result<Unit> {
        val scoreId = UUID.randomUUID().toString()
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/game_scores/$scoreId"
        return try {
            val uid = requireUserId()
            val safeScore = score.coerceIn(0L, 10_000_000L)
            val safeWave = wave.coerceIn(1L, 999L)
            val ref = db.collection("users").document(uid).collection("game_scores").document(scoreId)
            docPath = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "gameMode" to gameMode.take(40),
                    "score" to safeScore,
                    "wave" to safeWave,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }
}
