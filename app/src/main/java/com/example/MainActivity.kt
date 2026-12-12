package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AiComposerRepository
import com.example.data.AuthAndVaultRepository
import com.example.data.CallRepository
import com.example.data.CustomizationSettings
import com.example.data.MessagingRepository
import com.example.data.PreferencesRepository
import com.example.security.attemptAutoSignIn
import com.example.security.authStateFlow
import com.example.security.configureAppCheck
import com.example.security.signOut
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatThreadScreen
import com.example.ui.screens.HomeHubScreen
import com.example.ui.screens.PhoneVaultLockScreen
import com.example.ui.screens.VideoCallScreen
import com.example.ui.theme.CipherWaveTheme
import com.example.ui.viewmodel.UiState
import com.example.ui.viewmodel.VaultAndChatViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI or Firebase operations
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            CipherWaveAppRoot()
        }
    }
}

@Composable
fun CipherWaveAppRoot(auth: FirebaseAuth = Firebase.auth) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)

    LaunchedEffect(Unit) {
        if (auth.currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {},
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val user = currentUser
    if (user == null) {
        CipherWaveTheme {
            AuthScreen(onAuthSuccess = {})
        }
    } else {
        val uid = user.uid
        key(uid) {
            AuthenticatedCipherWaveApp(
                currentUserId = uid,
                onSignOut = {
                    signOut(credentialManager = credentialManager, scope = scope)
                }
            )
        }
    }
}

@Composable
private fun AuthenticatedCipherWaveApp(
    currentUserId: String,
    onSignOut: () -> Unit
) {
    val vm: VaultAndChatViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                VaultAndChatViewModel(
                    vaultRepo = AuthAndVaultRepository(db),
                    messagingRepo = MessagingRepository(db),
                    callRepo = CallRepository(db),
                    aiRepo = AiComposerRepository(),
                    prefsRepo = PreferencesRepository(app),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val customization by vm.customizationState.collectAsStateWithLifecycle()
    val profileState by vm.vaultProfileState.collectAsStateWithLifecycle()
    val conversationsState by vm.conversationsState.collectAsStateWithLifecycle()
    val contactsState by vm.contactsState.collectAsStateWithLifecycle()
    val selectedConvId by vm.selectedConversationId.collectAsStateWithLifecycle()
    val messagesState by vm.messagesState.collectAsStateWithLifecycle()
    val isVaultUnlocked by vm.isVaultUnlocked.collectAsStateWithLifecycle()
    val vaultBusy by vm.vaultBusy.collectAsStateWithLifecycle()
    val vaultError by vm.vaultError.collectAsStateWithLifecycle()
    val aiUiState by vm.aiUiState.collectAsStateWithLifecycle()
    val smartRepliesState by vm.smartRepliesState.collectAsStateWithLifecycle()
    val statusBanner by vm.statusBanner.collectAsStateWithLifecycle()
    val activeCall by vm.activeCallSession.collectAsStateWithLifecycle()
    val activeCallConv by vm.activeCallConversation.collectAsStateWithLifecycle()
    val callDuration by vm.callDurationSec.collectAsStateWithLifecycle()

    val conversations = (conversationsState as? UiState.Success)?.data.orEmpty()
    val selectedConversation = remember(conversations, selectedConvId) {
        conversations.firstOrNull { it.id == selectedConvId }
    }
    val profile = (profileState as? UiState.Success)?.data

    CipherWaveTheme(
        preset = customization.accentPreset,
        themeMode = customization.themeMode,
        fontScaleMultiplier = customization.fontScaleMultiplier
    ) {
        when {
            !isVaultUnlocked -> {
                PhoneVaultLockScreen(
                    profileState = profileState,
                    isBusy = vaultBusy,
                    errorMessage = vaultError,
                    onRegisterVault = { name, phone, pass ->
                        vm.registerPhoneVault(name, phone, pass)
                    },
                    onUnlockVault = { phone, pass ->
                        vm.unlockPhoneVault(phone, pass)
                    },
                    onSwitchGoogleAccount = onSignOut,
                    onClearError = vm::clearVaultError
                )
            }

            activeCall != null && activeCallConv != null -> {
                VideoCallScreen(
                    callSession = activeCall!!,
                    conversation = activeCallConv!!,
                    durationSec = callDuration,
                    onUpdateFilterAndGame = vm::updateCallFilterAndGame,
                    onEndCall = vm::endActiveCall
                )
            }

            selectedConversation != null -> {
                ChatThreadScreen(
                    conversation = selectedConversation,
                    currentUserId = currentUserId,
                    messagesState = messagesState,
                    customization = customization,
                    aiUiState = aiUiState,
                    smartRepliesState = smartRepliesState,
                    onBack = { vm.selectConversation(null) },
                    onSendMessage = { text, aiGenerated ->
                        vm.sendEncryptedMessage(selectedConversation, text, aiGenerated)
                    },
                    onSendVoiceNote = { bytes, sec, bars ->
                        vm.sendVoiceNote(selectedConversation, bytes, sec, bars)
                    },
                    onDecryptVoiceAudio = { item ->
                        vm.decryptVoiceAudio(item, selectedConversation.id)
                    },
                    onDeleteMessage = { msgId ->
                        vm.deleteMessage(selectedConversation.id, msgId)
                    },
                    onStartCall = { type ->
                        vm.startCall(selectedConversation, type)
                    },
                    onGenerateAiMessage = { prompt, tone, ctx ->
                        vm.generateAiMessage(prompt, tone, ctx)
                    },
                    onResetAiState = vm::resetAiState,
                    onRefreshSmartReplies = vm::refreshSmartReplies
                )
            }

            else -> {
                HomeHubScreen(
                    profile = profile,
                    conversationsState = conversationsState,
                    contactsState = contactsState,
                    customization = customization,
                    aiUiState = aiUiState,
                    statusBanner = statusBanner,
                    onClearBanner = vm::clearStatusBanner,
                    onOpenConversation = { conv -> vm.selectConversation(conv.id) },
                    onCreateNewChat = { name, phone, greeting ->
                        vm.createNewEncryptedChat(name, phone, greeting)
                    },
                    onDeleteConversation = vm::deleteConversation,
                    onStartCall = { conv, type -> vm.startCall(conv, type) },
                    onGenerateAiMessage = { prompt, tone ->
                        vm.generateAiMessage(prompt, tone)
                    },
                    onSendAiToConversation = { conv, text ->
                        vm.sendEncryptedMessage(conv, text, aiGenerated = true)
                    },
                    onSelectAccent = vm::setAccentPreset,
                    onSelectThemeMode = vm::setThemeMode,
                    onSelectBubbleStyle = vm::setBubbleStyle,
                    onSelectWallpaper = vm::setWallpaperPattern,
                    onSetFontScale = vm::setFontScale,
                    onSetCompactDensity = vm::setCompactDensity,
                    onSetHaptics = vm::setHapticFeedback,
                    onSetRingtone = vm::setRingtoneStyle,
                    onSetDefaultFilter = vm::setPreferredCallFilter,
                    onLockVault = vm::lockVault,
                    onSignOut = onSignOut
                )
            }
        }
    }
}
