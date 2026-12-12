package com.example.data

import android.content.Context
import android.util.Base64
import com.example.R
import com.example.security.CryptoEngine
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

class MessagingRepository(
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

    fun observeConversations(userId: String): Flow<List<Conversation>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "conversations"
        emitAll(
            db.collection(path)
                .whereArrayContains("participantUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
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

    fun observeMessages(userId: String, conversationId: String): Flow<List<DecryptedMessageItem>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "conversations/$conversationId/messages"
        emitAll(
            db.collection("conversations").document(conversationId).collection("messages")
                .whereArrayContains("participantUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(EncryptedMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt ?: Timestamp(0, 0) }
                        .map { msg ->
                            val plain = CryptoEngine.decryptText(
                                cipherTextBase64 = msg.cipherTextBase64,
                                ivBase64 = msg.ivBase64,
                                conversationId = conversationId,
                                participantUids = msg.participantUids
                            )
                            DecryptedMessageItem(
                                raw = msg,
                                plaintext = plain,
                                type = MessageType.fromRaw(msg.messageType)
                            )
                        }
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

    suspend fun createConversation(
        title: String,
        peerPhone: String?,
        peerUid: String? = null,
        initialGreeting: String? = null,
        senderName: String = "You"
    ): Result<Conversation> {
        val convId = "conv_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "conversations/$convId"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(60)
            require(cleanTitle.isNotEmpty()) { "Conversation title is required" }

            // Note: If peerUid is a real Firebase user UID, include both; otherwise keep uid + peerUid if valid
            val participants = buildList {
                add(uid)
                if (!peerUid.isNullOrBlank() && peerUid != uid) {
                    add(peerUid)
                }
            }.distinct().take(10)

            val preview = if (!initialGreeting.isNullOrBlank()) "AES-256 Encrypted Message" else "Encrypted vault ready"
            val payload = mapOf(
                "ownerId" to uid,
                "participantUids" to participants,
                "title" to cleanTitle,
                "peerPhone" to peerPhone?.trim()?.take(24),
                "lastMessagePreview" to preview,
                "lastMessageType" to "TEXT",
                "encryptionAlgo" to "AES-256-GCM",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            db.collection("conversations").document(convId).set(payload).await()

            val conversation = Conversation(
                id = convId,
                ownerId = uid,
                participantUids = participants,
                title = cleanTitle,
                peerPhone = peerPhone.orEmpty(),
                lastMessagePreview = preview,
                lastMessageType = "TEXT",
                encryptionAlgo = "AES-256-GCM"
            )

            if (!initialGreeting.isNullOrBlank()) {
                sendEncryptedText(
                    conversation = conversation,
                    senderName = senderName,
                    plaintext = initialGreeting,
                    aiGenerated = false
                )
            }

            Result.success(conversation)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendEncryptedText(
        conversation: Conversation,
        senderName: String,
        plaintext: String,
        aiGenerated: Boolean = false,
        messageType: MessageType = if (aiGenerated) MessageType.AI_GENERATED else MessageType.TEXT
    ): Result<Unit> {
        val msgId = "msg_${UUID.randomUUID().toString().replace("-", "").take(18)}"
        val path = "conversations/${conversation.id}/messages/$msgId"
        return try {
            val uid = requireUserId()
            val trimmed = plaintext.trim()
            require(trimmed.isNotEmpty()) { "Message cannot be empty" }
            val participants = conversation.participantUids.ifEmpty { listOf(uid) }
            val encrypted = CryptoEngine.encryptText(trimmed, conversation.id, participants)

            val payload = mapOf(
                "senderId" to uid,
                "senderName" to senderName.trim().ifEmpty { "CipherWave User" }.take(50),
                "participantUids" to participants,
                "messageType" to messageType.name,
                "cipherTextBase64" to encrypted.cipherTextBase64.take(12000),
                "ivBase64" to encrypted.ivBase64,
                "keyChecksum" to encrypted.keyChecksum,
                "aiGenerated" to aiGenerated,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("conversations").document(conversation.id)
                .collection("messages").document(msgId)
                .set(payload).await()

            val convType = when (messageType) {
                MessageType.CALL_EVENT -> "CALL_LOG"
                MessageType.AI_GENERATED -> "AI_DRAFT"
                MessageType.VOICE_NOTE -> "VOICE_NOTE"
                MessageType.TEXT -> "TEXT"
            }
            val preview = when (messageType) {
                MessageType.CALL_EVENT -> trimmed.take(100)
                MessageType.AI_GENERATED -> "AI Encrypted • ${trimmed.take(36)}"
                else -> "Encrypted • ${encrypted.keyChecksum}"
            }
            db.collection("conversations").document(conversation.id)
                .update(
                    mapOf(
                        "lastMessagePreview" to preview.take(200),
                        "lastMessageType" to convType,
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

    suspend fun sendEncryptedVoiceNote(
        conversation: Conversation,
        senderName: String,
        audioBytes: ByteArray,
        durationSec: Int,
        waveformBars: List<Long>
    ): Result<Unit> {
        val msgId = "vn_${UUID.randomUUID().toString().replace("-", "").take(18)}"
        val path = "conversations/${conversation.id}/messages/$msgId"
        return try {
            val uid = requireUserId()
            require(audioBytes.isNotEmpty()) { "Voice note recording is empty" }
            val participants = conversation.participantUids.ifEmpty { listOf(uid) }
            val caption = "Voice Note (${durationSec}s) • AES-256-GCM"
            val encryptedCaption = CryptoEngine.encryptText(caption, conversation.id, participants)
            val encryptedAudioB64 = CryptoEngine.encryptBytes(
                rawBytes = audioBytes,
                conversationId = conversation.id,
                participantUids = participants,
                ivBase64 = encryptedCaption.ivBase64
            )
            require(encryptedAudioB64.length <= 350_000) {
                "Voice note exceeds encrypted packet limit; keep recordings under 25 seconds."
            }

            val payload = mapOf(
                "senderId" to uid,
                "senderName" to senderName.trim().ifEmpty { "CipherWave User" }.take(50),
                "participantUids" to participants,
                "messageType" to MessageType.VOICE_NOTE.name,
                "cipherTextBase64" to encryptedCaption.cipherTextBase64,
                "ivBase64" to encryptedCaption.ivBase64,
                "keyChecksum" to encryptedCaption.keyChecksum,
                "audioBase64" to encryptedAudioB64,
                "audioDurationSec" to durationSec.coerceIn(1, 300).toLong(),
                "waveformBars" to waveformBars.take(40),
                "aiGenerated" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("conversations").document(conversation.id)
                .collection("messages").document(msgId)
                .set(payload).await()

            db.collection("conversations").document(conversation.id)
                .update(
                    mapOf(
                        "lastMessagePreview" to "Voice Note • 0:${durationSec.toString().padStart(2, '0')}",
                        "lastMessageType" to "VOICE_NOTE",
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

    fun decryptVoiceAudio(
        message: EncryptedMessage,
        conversationId: String
    ): ByteArray? {
        if (message.audioBase64.isBlank()) return null
        return CryptoEngine.decryptBytes(
            encryptedBase64 = message.audioBase64,
            ivBase64 = message.ivBase64,
            conversationId = conversationId,
            participantUids = message.participantUids
        )
    }

    suspend fun deleteMessage(conversationId: String, messageId: String): Result<Unit> {
        val path = "conversations/$conversationId/messages/$messageId"
        return try {
            requireUserId()
            db.collection("conversations").document(conversationId)
                .collection("messages").document(messageId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteConversation(conversationId: String): Result<Unit> {
        val path = "conversations/$conversationId"
        return try {
            requireUserId()
            db.collection("conversations").document(conversationId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
