package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.CallType
import com.example.data.Conversation
import com.example.data.CustomizationSettings
import com.example.data.DecryptedMessageItem
import com.example.data.MessageTone
import com.example.data.MessageType
import com.example.media.PlaybackUiState
import com.example.media.VoiceNoteManager
import com.example.ui.components.ChatWallpaperBackground
import com.example.ui.components.ContactAvatar
import com.example.ui.theme.AiVioletGlow
import com.example.ui.theme.BubbleStyle
import com.example.ui.theme.CallDangerRose
import com.example.ui.theme.VerifiedMint
import com.example.ui.viewmodel.AiUiState
import com.example.ui.viewmodel.SmartRepliesState
import com.example.ui.viewmodel.UiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatThreadScreen(
    conversation: Conversation,
    currentUserId: String,
    messagesState: UiState<List<DecryptedMessageItem>>,
    customization: CustomizationSettings,
    aiUiState: AiUiState,
    smartRepliesState: SmartRepliesState,
    onBack: () -> Unit,
    onSendMessage: (plaintext: String, aiGenerated: Boolean) -> Unit,
    onSendVoiceNote: (bytes: ByteArray, durationSec: Int, bars: List<Long>) -> Unit,
    onDecryptVoiceAudio: (DecryptedMessageItem) -> ByteArray?,
    onDeleteMessage: (String) -> Unit,
    onStartCall: (CallType) -> Unit,
    onGenerateAiMessage: (prompt: String, tone: MessageTone, contextLines: List<String>) -> Unit,
    onResetAiState: () -> Unit,
    onRefreshSmartReplies: (List<String>) -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val voiceManager = remember(context) { VoiceNoteManager(context) }
    DisposableEffect(voiceManager) {
        onDispose { voiceManager.releaseAll() }
    }

    val isRecording by voiceManager.isRecording.collectAsStateWithLifecycle()
    val recordingSeconds by voiceManager.recordingSeconds.collectAsStateWithLifecycle()
    val liveWaveform by voiceManager.liveWaveform.collectAsStateWithLifecycle()
    val playbackState by voiceManager.playbackState.collectAsStateWithLifecycle()

    var messageDraft by remember { mutableStateOf("") }
    var showAiSheet by remember { mutableStateOf(false) }
    var inspectedItem by remember { mutableStateOf<DecryptedMessageItem?>(null) }
    var audioError by remember { mutableStateOf<String?>(null) }

    val recordPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            voiceManager.startRecording(scope) {
                val clip = voiceManager.stopRecording()
                if (clip != null) {
                    onSendVoiceNote(clip.bytes, clip.durationSec, clip.waveformBars)
                }
            }.onFailure { err ->
                audioError = err.localizedMessage ?: "Microphone unavailable on this device"
            }
        } else {
            audioError = "Microphone permission is required to record encrypted voice notes."
        }
    }

    val listState = rememberLazyListState()
    val messageList = (messagesState as? UiState.Success)?.data.orEmpty()

    LaunchedEffect(messageList.size) {
        if (messageList.isNotEmpty()) {
            listState.animateScrollToItem(messageList.lastIndex)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        ChatWallpaperBackground(pattern = customization.wallpaperPattern)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Top Encrypted Header
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                tonalElevation = 4.dp,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to chats"
                        )
                    }
                    ContactAvatar(name = conversation.title, size = 40.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = conversation.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = VerifiedMint,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "100% AES-256-GCM",
                                style = MaterialTheme.typography.labelSmall,
                                color = VerifiedMint
                            )
                        }
                    }

                    IconButton(
                        onClick = { onStartCall(CallType.VOICE) },
                        modifier = Modifier.testTag("start_voice_call_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Call,
                            contentDescription = "Start encrypted voice call",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = { onStartCall(CallType.VIDEO) },
                        modifier = Modifier.testTag("start_video_call_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = "Start encrypted video call with filters and games",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Messages List
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (messagesState) {
                    is UiState.Loading -> {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    }
                    is UiState.Error -> {
                        Text(
                            text = messagesState.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp)
                        )
                    }
                    is UiState.Success -> {
                        if (messageList.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = VerifiedMint,
                                    modifier = Modifier.size(40.dp)
                                )
                                Text(
                                    text = "Zero-Knowledge Encrypted Room",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Send a message, record a voice note, ask Gemini AI to craft one, or launch a video call with filters & mini-games.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    horizontal = 14.dp,
                                    vertical = if (customization.compactDensity) 8.dp else 14.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(
                                    if (customization.compactDensity) 6.dp else 10.dp
                                )
                            ) {
                                items(messageList, key = { it.raw.id }) { item ->
                                    EncryptedMessageBubble(
                                        item = item,
                                        isMine = item.raw.senderId == currentUserId,
                                        bubbleStyle = customization.bubbleStyle,
                                        compact = customization.compactDensity,
                                        playbackState = playbackState,
                                        onPlayVoiceNote = {
                                            val audioBytes = onDecryptVoiceAudio(item)
                                            if (audioBytes != null) {
                                                voiceManager.togglePlayback(
                                                    scope = scope,
                                                    messageId = item.raw.id,
                                                    audioBytes = audioBytes,
                                                    onError = { audioError = it }
                                                )
                                            } else {
                                                audioError = "Unable to decrypt voice note audio."
                                            }
                                        },
                                        onInspectCipher = { inspectedItem = item },
                                        onDelete = { onDeleteMessage(item.raw.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Smart Replies Strip
            AnimatedVisibility(visible = messageList.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AssistChip(
                        onClick = {
                            onRefreshSmartReplies(messageList.map { "${it.raw.senderName}: ${it.plaintext}" })
                        },
                        label = {
                            Text(
                                if (smartRepliesState is SmartRepliesState.Loading) "Thinking..." else "AI Smart Replies",
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = "Generate AI Smart Replies",
                                tint = AiVioletGlow,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                    if (smartRepliesState is SmartRepliesState.Success) {
                        smartRepliesState.replies.forEach { reply ->
                            AssistChip(
                                onClick = { onSendMessage(reply, true) },
                                label = { Text(reply, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                    if (smartRepliesState is SmartRepliesState.Error) {
                        Text(
                            text = smartRepliesState.message,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            if (!audioError.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = audioError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { audioError = null }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Bottom Input / Voice Recording Bar
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                tonalElevation = 6.dp,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            ) {
                if (isRecording) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IconButton(onClick = { voiceManager.cancelRecording() }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Cancel voice note", tint = CallDangerRose)
                        }
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(CallDangerRose)
                        )
                        Text(
                            text = "0:${recordingSeconds.toString().padStart(2, '0')}",
                            style = MaterialTheme.typography.labelMedium,
                            color = CallDangerRose
                        )
                        Row(
                            modifier = Modifier.weight(1f).height(28.dp),
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            liveWaveform.takeLast(20).forEach { bar ->
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height((bar * 0.24f).dp.coerceIn(4.dp, 26.dp))
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                        }
                        Button(
                            onClick = {
                                val clip = voiceManager.stopRecording()
                                if (clip != null) {
                                    onSendVoiceNote(clip.bytes, clip.durationSec, clip.waveformBars)
                                }
                            },
                            modifier = Modifier.testTag("send_voice_note_button")
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = "Send encrypted voice note", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Send")
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(
                            onClick = {
                                onResetAiState()
                                showAiSheet = true
                            },
                            modifier = Modifier.testTag("open_ai_composer_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = "Open AI Message Writer",
                                tint = AiVioletGlow
                            )
                        }

                        OutlinedTextField(
                            value = messageDraft,
                            onValueChange = { messageDraft = it },
                            placeholder = { Text("Encrypted message...") },
                            maxLines = 4,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chat_message_input")
                        )

                        if (messageDraft.isBlank()) {
                            IconButton(
                                onClick = {
                                    val hasMic = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (hasMic) {
                                        voiceManager.startRecording(scope) {
                                            val clip = voiceManager.stopRecording()
                                            if (clip != null) {
                                                onSendVoiceNote(clip.bytes, clip.durationSec, clip.waveformBars)
                                            }
                                        }.onFailure { err ->
                                            audioError = err.localizedMessage ?: "Microphone unavailable"
                                        }
                                    } else {
                                        recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .testTag("record_voice_note_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = "Record encrypted voice note",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    val text = messageDraft.trim()
                                    if (text.isNotEmpty()) {
                                        onSendMessage(text, false)
                                        messageDraft = ""
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                                    .testTag("send_message_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = "Send encrypted message",
                                    tint = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // AI Composer Modal Bottom Sheet
    if (showAiSheet) {
        AiComposerSheet(
            aiUiState = aiUiState,
            initialDraft = messageDraft,
            recentContext = messageList.map { "${it.raw.senderName}: ${it.plaintext}" },
            onGenerate = onGenerateAiMessage,
            onUseDraft = { generated ->
                messageDraft = generated
                showAiSheet = false
            },
            onSendDirectly = { generated ->
                onSendMessage(generated, true)
                showAiSheet = false
            },
            onDismiss = { showAiSheet = false }
        )
    }

    // AES-256-GCM Cipher Inspection Dialog
    inspectedItem?.let { item ->
        AlertDialog(
            onDismissRequest = { inspectedItem = null },
            title = { Text("AES-256-GCM Cipher Proof") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Stored in Firestore as encrypted ciphertext:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Checksum: ${item.raw.keyChecksum}", style = MaterialTheme.typography.labelSmall, color = VerifiedMint)
                            Text("IV (12B): ${item.raw.ivBase64}", style = MaterialTheme.typography.labelSmall)
                            Text(
                                "Ciphertext: ${item.raw.cipherTextBase64.take(140)}${if (item.raw.cipherTextBase64.length > 140) "..." else ""}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectedItem = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun EncryptedMessageBubble(
    item: DecryptedMessageItem,
    isMine: Boolean,
    bubbleStyle: BubbleStyle,
    compact: Boolean,
    playbackState: PlaybackUiState,
    onPlayVoiceNote: () -> Unit,
    onInspectCipher: () -> Unit,
    onDelete: () -> Unit
) {
    val shape = when (bubbleStyle) {
        BubbleStyle.GLASS_PILL -> RoundedCornerShape(
            topStart = 20.dp,
            topEnd = 20.dp,
            bottomStart = if (isMine) 20.dp else 6.dp,
            bottomEnd = if (isMine) 6.dp else 20.dp
        )
        BubbleStyle.SHARP_CYBER -> RoundedCornerShape(
            topStart = 8.dp,
            topEnd = 16.dp,
            bottomStart = if (isMine) 16.dp else 2.dp,
            bottomEnd = if (isMine) 2.dp else 16.dp
        )
        BubbleStyle.SOFT_CLOUD -> RoundedCornerShape(26.dp)
        BubbleStyle.NEON_OUTLINE -> RoundedCornerShape(18.dp)
    }

    val containerColor = when {
        item.type == MessageType.CALL_EVENT -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
        bubbleStyle == BubbleStyle.NEON_OUTLINE -> MaterialTheme.colorScheme.surface.copy(alpha = 0.80f)
        isMine -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surface
    }

    val border = when {
        bubbleStyle == BubbleStyle.NEON_OUTLINE -> BorderStroke(
            1.4.dp,
            if (isMine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
        )
        else -> BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (item.type == MessageType.CALL_EVENT) Arrangement.Center
        else if (isMine) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = shape,
            color = containerColor,
            border = border,
            modifier = Modifier.widthIn(max = 310.dp)
        ) {
            Column(
                modifier = Modifier.padding(
                    horizontal = if (compact) 12.dp else 14.dp,
                    vertical = if (compact) 8.dp else 11.dp
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (item.raw.aiGenerated) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "AI crafted",
                            tint = AiVioletGlow,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Gemini AI Crafted",
                            style = MaterialTheme.typography.labelSmall,
                            color = AiVioletGlow
                        )
                    }
                }

                if (item.type == MessageType.VOICE_NOTE) {
                    val isPlaying = playbackState.playingMessageId == item.raw.id
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = onPlayVoiceNote,
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pause voice note" else "Play voice note",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.height(24.dp)
                            ) {
                                val bars = item.raw.waveformBars.ifEmpty { listOf(20L, 45L, 65L, 35L, 55L, 30L) }
                                bars.take(18).forEachIndexed { idx, amp ->
                                    val filled = isPlaying && (idx.toFloat() / bars.take(18).size) <= playbackState.progress
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height((amp * 0.22f).dp.coerceIn(4.dp, 22.dp))
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(
                                                if (filled) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                            )
                                    )
                                }
                            }
                            Text(
                                text = "Encrypted Voice • 0:${item.raw.audioDurationSec.toString().padStart(2, '0')}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    Text(
                        text = item.plaintext,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onInspectCipher)
                            .padding(horizontal = 2.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Inspect encryption proof",
                            tint = VerifiedMint,
                            modifier = Modifier.size(11.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = item.raw.keyChecksum.ifEmpty { "E2EE" },
                            style = MaterialTheme.typography.labelSmall,
                            color = VerifiedMint
                        )
                    }
                    if (isMine) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete message",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier
                                .size(15.dp)
                                .clickable(onClick = onDelete)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiComposerSheet(
    aiUiState: AiUiState,
    initialDraft: String,
    recentContext: List<String>,
    onGenerate: (String, MessageTone, List<String>) -> Unit,
    onUseDraft: (String) -> Unit,
    onSendDirectly: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var promptText by remember { mutableStateOf(initialDraft) }
    var selectedTone by remember { mutableStateOf(MessageTone.CASUAL) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = AiVioletGlow)
                Spacer(modifier = Modifier.width(8.dp))
                Text("AI Message Composer", style = MaterialTheme.typography.titleLarge)
            }

            OutlinedTextField(
                value = promptText,
                onValueChange = { promptText = it },
                label = { Text("What do you want to say? (or paste a draft to rewrite)") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_sheet_prompt_input")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MessageTone.entries.forEach { tone ->
                    FilterChip(
                        selected = selectedTone == tone,
                        onClick = { selectedTone = tone },
                        label = { Text(tone.label) }
                    )
                }
            }

            Button(
                onClick = { onGenerate(promptText, selectedTone, recentContext) },
                enabled = aiUiState !is AiUiState.Loading && aiUiState !is AiUiState.Streaming,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_sheet_generate_button")
            ) {
                if (aiUiState is AiUiState.Loading || aiUiState is AiUiState.Streaming) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Crafting with Gemini...")
                } else {
                    Text("Generate Message")
                }
            }

            val previewText = when (aiUiState) {
                is AiUiState.Streaming -> aiUiState.text
                is AiUiState.Success -> aiUiState.text
                else -> null
            }

            if (aiUiState is AiUiState.Error) {
                Text(
                    text = aiUiState.message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            if (!previewText.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, AiVioletGlow.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = previewText,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(14.dp)
                    )
                }
                if (aiUiState is AiUiState.Success) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onUseDraft(previewText) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Edit in Box")
                        }
                        Button(
                            onClick = { onSendDirectly(previewText) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Encrypt & Send")
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
