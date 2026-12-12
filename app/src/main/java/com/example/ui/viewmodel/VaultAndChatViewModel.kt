package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiComposerRepository
import com.example.data.AuthAndVaultRepository
import com.example.data.CallMiniGameType
import com.example.data.CallRepository
import com.example.data.CallSession
import com.example.data.CallStatus
import com.example.data.CallType
import com.example.data.ContactEntry
import com.example.data.Conversation
import com.example.data.CustomizationSettings
import com.example.data.DecryptedMessageItem
import com.example.data.MessageTone
import com.example.data.MessageType
import com.example.data.MessagingRepository
import com.example.data.PreferencesRepository
import com.example.data.UserVaultProfile
import com.example.data.VideoFilterType
import com.example.ui.theme.AccentThemePreset
import com.example.ui.theme.BubbleStyle
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.WallpaperPattern
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "VaultAndChatVM"
private const val STOP_TIMEOUT_MS = 5000L

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface AiUiState {
    data object Idle : AiUiState
    data object Loading : AiUiState
    data class Streaming(val text: String) : AiUiState
    data class Success(val text: String) : AiUiState
    data class Error(val message: String) : AiUiState
}

sealed interface SmartRepliesState {
    data object Idle : SmartRepliesState
    data object Loading : SmartRepliesState
    data class Success(val replies: List<String>) : SmartRepliesState
    data class Error(val message: String) : SmartRepliesState
}

@OptIn(ExperimentalCoroutinesApi::class)
class VaultAndChatViewModel(
    private val vaultRepo: AuthAndVaultRepository,
    private val messagingRepo: MessagingRepository,
    private val callRepo: CallRepository,
    private val aiRepo: AiComposerRepository,
    private val prefsRepo: PreferencesRepository,
    val currentUserId: String
) : ViewModel() {

    private fun <T> Flow<T>.asUiState(label: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing $label", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load $label"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val customizationState: StateFlow<CustomizationSettings> = prefsRepo.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = CustomizationSettings()
        )

    val vaultProfileState: StateFlow<UiState<UserVaultProfile?>> =
        vaultRepo.observeVaultProfile(currentUserId).asUiState("vault profile")

    val contactsState: StateFlow<UiState<List<ContactEntry>>> =
        vaultRepo.observeContacts(currentUserId).asUiState("contacts")

    val conversationsState: StateFlow<UiState<List<Conversation>>> =
        messagingRepo.observeConversations(currentUserId).asUiState("conversations")

    private val _selectedConversationId = MutableStateFlow<String?>(null)
    val selectedConversationId: StateFlow<String?> = _selectedConversationId.asStateFlow()

    val messagesState: StateFlow<UiState<List<DecryptedMessageItem>>> =
        _selectedConversationId.flatMapLatest { convId ->
            if (convId.isNullOrBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                messagingRepo.observeMessages(currentUserId, convId).map<List<DecryptedMessageItem>, UiState<List<DecryptedMessageItem>>> {
                    UiState.Success(it)
                }.catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing messages", rootError)
                    emit(UiState.Error(rootError.message ?: "Failed to load messages"))
                }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Success(emptyList())
        )

    val callHistoryForThread: StateFlow<List<CallSession>> =
        _selectedConversationId.flatMapLatest { convId ->
            if (convId.isNullOrBlank()) flowOf(emptyList())
            else callRepo.observeActiveCalls(currentUserId, convId).catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(emptyList())
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = emptyList()
        )

    private val _isVaultUnlocked = MutableStateFlow(false)
    val isVaultUnlocked: StateFlow<Boolean> = _isVaultUnlocked.asStateFlow()

    private val _vaultError = MutableStateFlow<String?>(null)
    val vaultError: StateFlow<String?> = _vaultError.asStateFlow()

    private val _vaultBusy = MutableStateFlow(false)
    val vaultBusy: StateFlow<Boolean> = _vaultBusy.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _aiUiState = MutableStateFlow<AiUiState>(AiUiState.Idle)
    val aiUiState: StateFlow<AiUiState> = _aiUiState.asStateFlow()

    private val _smartRepliesState = MutableStateFlow<SmartRepliesState>(SmartRepliesState.Idle)
    val smartRepliesState: StateFlow<SmartRepliesState> = _smartRepliesState.asStateFlow()

    private val _activeCallSession = MutableStateFlow<CallSession?>(null)
    val activeCallSession: StateFlow<CallSession?> = _activeCallSession.asStateFlow()

    private val _activeCallConversation = MutableStateFlow<Conversation?>(null)
    val activeCallConversation: StateFlow<Conversation?> = _activeCallConversation.asStateFlow()

    private val _callDurationSec = MutableStateFlow(0L)
    val callDurationSec: StateFlow<Long> = _callDurationSec.asStateFlow()

    private var callTimerJob: kotlinx.coroutines.Job? = null

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun clearVaultError() {
        _vaultError.value = null
    }

    fun registerPhoneVault(
        displayName: String,
        phoneNumber: String,
        password: String,
        statusText: String = "End-to-end encrypted"
    ) {
        viewModelScope.launch {
            _vaultBusy.value = true
            _vaultError.value = null
            val res = vaultRepo.registerVaultProfile(displayName, phoneNumber, password, statusText)
            _vaultBusy.value = false
            res.onSuccess {
                _isVaultUnlocked.value = true
            }.onFailure { err ->
                _vaultError.value = err.localizedMessage ?: "Failed to create phone vault"
            }
        }
    }

    fun unlockPhoneVault(phoneInput: String, passwordInput: String) {
        val currentProfile = (vaultProfileState.value as? UiState.Success)?.data
        if (currentProfile == null) {
            _vaultError.value = "Vault profile not loaded yet."
            return
        }
        _vaultBusy.value = true
        _vaultError.value = null
        val ok = vaultRepo.verifyVaultUnlock(currentProfile, phoneInput, passwordInput)
        _vaultBusy.value = false
        if (ok) {
            _isVaultUnlocked.value = true
        } else {
            _vaultError.value = "Incorrect phone number or encryption password."
        }
    }

    fun lockVault() {
        _isVaultUnlocked.value = false
        _selectedConversationId.value = null
    }

    fun selectConversation(conversationId: String?) {
        _selectedConversationId.value = conversationId
        _smartRepliesState.value = SmartRepliesState.Idle
    }

    fun createNewEncryptedChat(
        contactName: String,
        rawPhone: String,
        initialGreeting: String? = null,
        onCreated: (Conversation) -> Unit = {}
    ) {
        viewModelScope.launch {
            val myName = (vaultProfileState.value as? UiState.Success)?.data?.displayName ?: "You"
            val contactRes = vaultRepo.addContact(contactName, rawPhone)
            val peerUid = contactRes.getOrNull()?.peerUid
            // Note: Only include peerUid in Firestore participantUids if it is a registered Firebase UID (not a local placeholder)
            val realPeerUid = if (peerUid != null && !peerUid.startsWith("peer_")) peerUid else null
            val convRes = messagingRepo.createConversation(
                title = contactName.trim(),
                peerPhone = rawPhone.trim(),
                peerUid = realPeerUid,
                initialGreeting = initialGreeting,
                senderName = myName
            )
            convRes.onSuccess { conv ->
                _selectedConversationId.value = conv.id
                onCreated(conv)
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Could not create chat"
            }
        }
    }

    fun sendEncryptedMessage(
        conversation: Conversation,
        plaintext: String,
        aiGenerated: Boolean = false
    ) {
        viewModelScope.launch {
            val myName = (vaultProfileState.value as? UiState.Success)?.data?.displayName ?: "CipherWave User"
            val res = messagingRepo.sendEncryptedText(
                conversation = conversation,
                senderName = myName,
                plaintext = plaintext,
                aiGenerated = aiGenerated
            )
            res.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Message failed to send"
            }
        }
    }

    fun sendVoiceNote(
        conversation: Conversation,
        audioBytes: ByteArray,
        durationSec: Int,
        waveformBars: List<Long>
    ) {
        viewModelScope.launch {
            val myName = (vaultProfileState.value as? UiState.Success)?.data?.displayName ?: "CipherWave User"
            val res = messagingRepo.sendEncryptedVoiceNote(
                conversation = conversation,
                senderName = myName,
                audioBytes = audioBytes,
                durationSec = durationSec,
                waveformBars = waveformBars
            )
            res.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Voice note failed to send"
            }
        }
    }

    fun decryptVoiceAudio(item: DecryptedMessageItem, conversationId: String): ByteArray? =
        messagingRepo.decryptVoiceAudio(item.raw, conversationId)

    fun deleteMessage(conversationId: String, messageId: String) {
        viewModelScope.launch {
            messagingRepo.deleteMessage(conversationId, messageId).onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Unable to delete message"
            }
        }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            messagingRepo.deleteConversation(conversationId).onSuccess {
                if (_selectedConversationId.value == conversationId) {
                    _selectedConversationId.value = null
                }
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Unable to delete chat"
            }
        }
    }

    fun generateAiMessage(
        prompt: String,
        tone: MessageTone,
        recentContext: List<String> = emptyList()
    ) {
        if (prompt.isBlank()) {
            _aiUiState.value = AiUiState.Error("Enter a topic or draft for AI to craft your message.")
            return
        }
        viewModelScope.launch {
            _aiUiState.value = AiUiState.Loading
            try {
                var latest = ""
                aiRepo.composeMessageStream(prompt, tone, recentContext).collect { streamed ->
                    latest = streamed
                    _aiUiState.value = AiUiState.Streaming(streamed)
                }
                _aiUiState.value = if (latest.isNotBlank()) {
                    AiUiState.Success(latest)
                } else {
                    AiUiState.Error("AI returned an empty message.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI message generation timed out", e)
                _aiUiState.value = AiUiState.Error("AI request timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI message generation failed", e)
                _aiUiState.value = AiUiState.Error(e.localizedMessage ?: "AI generation failed.")
            }
        }
    }

    fun resetAiState() {
        _aiUiState.value = AiUiState.Idle
    }

    fun refreshSmartReplies(recentMessages: List<String>) {
        if (recentMessages.isEmpty()) return
        viewModelScope.launch {
            _smartRepliesState.value = SmartRepliesState.Loading
            try {
                val replies = aiRepo.generateSmartReplies(recentMessages)
                _smartRepliesState.value = if (replies.isNotEmpty()) {
                    SmartRepliesState.Success(replies)
                } else {
                    SmartRepliesState.Error("No smart replies generated.")
                }
            } catch (e: TimeoutCancellationException) {
                _smartRepliesState.value = SmartRepliesState.Error("Smart replies timed out.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Smart replies failed", e)
                _smartRepliesState.value = SmartRepliesState.Error(
                    e.localizedMessage ?: "Smart replies failed"
                )
            }
        }
    }

    fun startCall(conversation: Conversation, callType: CallType) {
        viewModelScope.launch {
            val myName = (vaultProfileState.value as? UiState.Success)?.data?.displayName ?: "CipherWave User"
            val initialFilter = customizationState.value.preferredCallFilter
            val res = callRepo.startCall(
                conversation = conversation,
                callerName = myName,
                callType = callType,
                initialFilter = initialFilter
            )
            res.onSuccess { session ->
                _activeCallConversation.value = conversation
                _activeCallSession.value = session
                _callDurationSec.value = 0L
                startCallTimer()
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Unable to start call"
            }
        }
    }

    private fun startCallTimer() {
        callTimerJob?.cancel()
        callTimerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                _callDurationSec.value += 1L
            }
        }
    }

    fun updateCallFilterAndGame(
        filter: VideoFilterType,
        game: CallMiniGameType,
        gamePayload: String
    ) {
        val session = _activeCallSession.value ?: return
        val conv = _activeCallConversation.value ?: return
        val updated = session.copy(
            activeFilter = filter.name,
            activeGame = game.name,
            gameStatePayload = gamePayload,
            durationSec = _callDurationSec.value
        )
        _activeCallSession.value = updated
        viewModelScope.launch {
            callRepo.updateFilterAndGame(
                conversationId = conv.id,
                callId = session.id,
                filter = filter,
                game = game,
                gameStatePayload = gamePayload,
                durationSec = _callDurationSec.value
            )
        }
    }

    fun endActiveCall() {
        val session = _activeCallSession.value ?: return
        val conv = _activeCallConversation.value ?: return
        val duration = _callDurationSec.value
        callTimerJob?.cancel()
        callTimerJob = null
        _activeCallSession.value = null
        _activeCallConversation.value = null
        _callDurationSec.value = 0L

        viewModelScope.launch {
            callRepo.endCall(conv.id, session.id, duration)
            val myName = (vaultProfileState.value as? UiState.Success)?.data?.displayName ?: "CipherWave User"
            val label = if (session.callType == CallType.VIDEO.name) "Encrypted Video Call" else "Encrypted Voice Call"
            val mins = duration / 60L
            val secs = duration % 60L
            messagingRepo.sendEncryptedText(
                conversation = conv,
                senderName = myName,
                plaintext = "$label • ${mins}:${secs.toString().padStart(2, '0')} (${VideoFilterType.fromRaw(session.activeFilter).label} filter)",
                aiGenerated = false,
                messageType = MessageType.CALL_EVENT
            )
        }
    }

    // Customization setters
    fun setAccentPreset(preset: AccentThemePreset) = viewModelScope.launch { prefsRepo.updateAccentPreset(preset) }
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { prefsRepo.updateThemeMode(mode) }
    fun setBubbleStyle(style: BubbleStyle) = viewModelScope.launch { prefsRepo.updateBubbleStyle(style) }
    fun setWallpaperPattern(pattern: WallpaperPattern) = viewModelScope.launch { prefsRepo.updateWallpaperPattern(pattern) }
    fun setFontScale(scale: Float) = viewModelScope.launch { prefsRepo.updateFontScale(scale) }
    fun setCompactDensity(compact: Boolean) = viewModelScope.launch { prefsRepo.updateCompactDensity(compact) }
    fun setHapticFeedback(enabled: Boolean) = viewModelScope.launch { prefsRepo.updateHapticFeedback(enabled) }
    fun setRingtoneStyle(style: String) = viewModelScope.launch { prefsRepo.updateRingtoneStyle(style) }
    fun setPreferredCallFilter(filter: VideoFilterType) = viewModelScope.launch { prefsRepo.updatePreferredCallFilter(filter) }

    override fun onCleared() {
        super.onCleared()
        callTimerJob?.cancel()
    }
}
