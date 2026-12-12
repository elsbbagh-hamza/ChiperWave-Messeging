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
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class CallRepository(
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

    fun observeActiveCalls(userId: String, conversationId: String): Flow<List<CallSession>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "conversations/$conversationId/calls"
        emitAll(
            db.collection("conversations").document(conversationId).collection("calls")
                .whereArrayContains("participantUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CallSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun startCall(
        conversation: Conversation,
        callerName: String,
        callType: CallType,
        initialFilter: VideoFilterType = VideoFilterType.NONE
    ): Result<CallSession> {
        val callId = "call_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "conversations/${conversation.id}/calls/$callId"
        return try {
            val uid = requireUserId()
            val participants = conversation.participantUids.ifEmpty { listOf(uid) }
            val cleanName = callerName.trim().ifEmpty { "CipherWave User" }.take(50)

            val payload = mapOf(
                "callerId" to uid,
                "callerName" to cleanName,
                "participantUids" to participants,
                "callType" to callType.name,
                "status" to CallStatus.ACTIVE.name,
                "activeFilter" to initialFilter.name,
                "activeGame" to CallMiniGameType.NONE.name,
                "gameStatePayload" to "",
                "durationSec" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            db.collection("conversations").document(conversation.id)
                .collection("calls").document(callId)
                .set(payload).await()

            Result.success(
                CallSession(
                    id = callId,
                    callerId = uid,
                    callerName = cleanName,
                    participantUids = participants,
                    callType = callType.name,
                    status = CallStatus.ACTIVE.name,
                    activeFilter = initialFilter.name,
                    activeGame = CallMiniGameType.NONE.name,
                    gameStatePayload = "",
                    durationSec = 0L
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateFilterAndGame(
        conversationId: String,
        callId: String,
        filter: VideoFilterType,
        game: CallMiniGameType,
        gameStatePayload: String,
        durationSec: Long
    ): Result<Unit> {
        val path = "conversations/$conversationId/calls/$callId"
        return try {
            requireUserId()
            db.collection("conversations").document(conversationId)
                .collection("calls").document(callId)
                .update(
                    mapOf(
                        "activeFilter" to filter.name,
                        "activeGame" to game.name,
                        "gameStatePayload" to gameStatePayload.take(2000),
                        "durationSec" to durationSec.coerceIn(0L, 86400L),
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

    suspend fun endCall(
        conversationId: String,
        callId: String,
        durationSec: Long
    ): Result<Unit> {
        val path = "conversations/$conversationId/calls/$callId"
        return try {
            requireUserId()
            db.collection("conversations").document(conversationId)
                .collection("calls").document(callId)
                .update(
                    mapOf(
                        "status" to CallStatus.ENDED.name,
                        "durationSec" to durationSec.coerceIn(0L, 86400L),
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
}
