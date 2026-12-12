package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class MessageType {
    TEXT,
    VOICE_NOTE,
    CALL_EVENT,
    AI_GENERATED;

    companion object {
        fun fromRaw(raw: String?): MessageType =
            entries.firstOrNull { it.name == raw } ?: TEXT
    }
}

enum class CallType {
    VOICE,
    VIDEO;

    companion object {
        fun fromRaw(raw: String?): CallType =
            entries.firstOrNull { it.name == raw } ?: VIDEO
    }
}

enum class CallStatus {
    RINGING,
    ACTIVE,
    ENDED;

    companion object {
        fun fromRaw(raw: String?): CallStatus =
            entries.firstOrNull { it.name == raw } ?: ENDED
    }
}

enum class VideoFilterType(val label: String, val badge: String) {
    NONE("Natural", "OFF"),
    NEON_CYBER("Neon Cyber", "CYBER"),
    VINTAGE_FILM("Vintage 35mm", "FILM"),
    NOIR_MONO("Noir Mono", "NOIR"),
    WARM_GLOW("Golden Glow", "GLOW"),
    THERMAL_WAVE("Thermal Wave", "HEAT");

    companion object {
        fun fromRaw(raw: String?): VideoFilterType =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

enum class CallMiniGameType(val label: String) {
    NONE("No Game"),
    TIC_TAC_TOE("Tic-Tac-Toe"),
    EMOJI_DUEL("Emoji Match"),
    REACTION_TAP("Pulse Reflex");

    companion object {
        fun fromRaw(raw: String?): CallMiniGameType =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

@Keep
@IgnoreExtraProperties
data class UserVaultProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val phoneNumber: String = "",
    val phoneHash: String = "",
    val passwordSalt: String = "",
    val passwordHash: String = "",
    val publicKeyFingerprint: String = "",
    val publicKeyBase64: String = "",
    val statusText: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DirectoryEntry(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val displayName: String = "",
    val publicKeyBase64: String = "",
    val publicKeyFingerprint: String = "",
    val maskedPhone: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ContactEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val contactName: String = "",
    val phoneNumber: String = "",
    val peerUid: String = "",
    val peerFingerprint: String = "",
    val peerPublicKeyBase64: String = "",
    val verified: Boolean = false,
    val avatarHue: Long = 190L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Conversation(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val participantUids: List<String> = emptyList(),
    val title: String = "",
    val peerPhone: String = "",
    val lastMessagePreview: String = "",
    val lastMessageType: String = "TEXT",
    val encryptionAlgo: String = "AES-256-GCM",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EncryptedMessage(
    @DocumentId val id: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val participantUids: List<String> = emptyList(),
    val messageType: String = "TEXT",
    val cipherTextBase64: String = "",
    val ivBase64: String = "",
    val keyChecksum: String = "",
    val audioBase64: String = "",
    val audioDurationSec: Long = 0L,
    val waveformBars: List<Long> = emptyList(),
    val aiGenerated: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class DecryptedMessageItem(
    val raw: EncryptedMessage,
    val plaintext: String,
    val type: MessageType
)

@Keep
@IgnoreExtraProperties
data class CallSession(
    @DocumentId val id: String = "",
    val callerId: String = "",
    val callerName: String = "",
    val participantUids: List<String> = emptyList(),
    val callType: String = "VIDEO",
    val status: String = "RINGING",
    val activeFilter: String = "NONE",
    val activeGame: String = "NONE",
    val gameStatePayload: String = "",
    val durationSec: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
