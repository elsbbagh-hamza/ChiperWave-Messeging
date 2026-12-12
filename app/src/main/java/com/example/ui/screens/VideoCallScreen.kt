package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.os.Build
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FilterVintage
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.CallMiniGameType
import com.example.data.CallSession
import com.example.data.CallType
import com.example.data.Conversation
import com.example.data.VideoFilterType
import com.example.ui.components.ContactAvatar
import com.example.ui.components.EncryptedBadgeChip
import com.example.ui.theme.CallDangerRose
import com.example.ui.theme.VerifiedMint
import kotlinx.coroutines.delay
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun VideoCallScreen(
    callSession: CallSession,
    conversation: Conversation,
    durationSec: Long,
    onUpdateFilterAndGame: (VideoFilterType, CallMiniGameType, String) -> Unit,
    onEndCall: () -> Unit
) {
    BackHandler { onEndCall() }

    val context = LocalContext.current
    val isVideoCall = callSession.callType == CallType.VIDEO.name
    val activeFilter = VideoFilterType.fromRaw(callSession.activeFilter)
    val activeGame = CallMiniGameType.fromRaw(callSession.activeGame)

    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasMicPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasCameraPerm = results[Manifest.permission.CAMERA] == true || hasCameraPerm
        hasMicPerm = results[Manifest.permission.RECORD_AUDIO] == true || hasMicPerm
    }

    LaunchedEffect(Unit) {
        val needed = buildList {
            if (isVideoCall && !hasCameraPerm) add(Manifest.permission.CAMERA)
            if (!hasMicPerm) add(Manifest.permission.RECORD_AUDIO)
        }
        if (needed.isNotEmpty()) {
            permLauncher.launch(needed.toTypedArray())
        }
    }

    var isMuted by remember { mutableStateOf(false) }
    var isSpeakerOn by remember { mutableStateOf(true) }
    var useFrontCamera by remember { mutableStateOf(true) }
    var showFiltersTray by remember { mutableStateOf(false) }
    var showGamesTray by remember { mutableStateOf(false) }

    val mins = durationSec / 60L
    val secs = durationSec % 60L
    val timerFormatted = "${mins.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF050811))
    ) {
        // Remote / Main Backdrop Layer with Live Filter ColorMatrix / RenderEffect
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val matrix = filterColorMatrix(activeFilter)
                        if (matrix != null) {
                            Modifier.graphicsLayer {
                                renderEffect = RenderEffect.createColorFilterEffect(
                                    ColorMatrixColorFilter(matrix)
                                ).asComposeRenderEffect()
                            }
                        } else Modifier
                    } else Modifier
                )
        ) {
            if (isVideoCall) {
                Image(
                    painter = painterResource(id = R.drawable.img_caller_backdrop),
                    contentDescription = "Remote encrypted video stream",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                VoiceCallWaveBackdrop(durationSec = durationSec)
            }

            // Live Filter Overlay (works on every API level + adds artistic glow/scanlines)
            FilterVisualOverlay(filter = activeFilter)
        }

        // Subtle dark readability scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.62f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.78f)
                        )
                    )
                )
        )

        // Top Call Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = conversation.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "$timerFormatted • ${if (isVideoCall) "HD Video" else "Crystal Voice"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                    if (activeFilter != VideoFilterType.NONE) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = activeFilter.badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            EncryptedBadgeChip(label = "E2EE SRTP")
        }

        // Self Camera PiP Preview (Real CameraX when granted)
        if (isVideoCall) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 64.dp, end = 16.dp)
                    .size(width = 112.dp, height = 164.dp),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
                color = Color(0xFF0F172A)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (hasCameraPerm) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        val matrix = filterColorMatrix(activeFilter)
                                        if (matrix != null) {
                                            Modifier.graphicsLayer {
                                                renderEffect = RenderEffect.createColorFilterEffect(
                                                    ColorMatrixColorFilter(matrix)
                                                ).asComposeRenderEffect()
                                            }
                                        } else Modifier
                                    } else Modifier
                                )
                        ) {
                            CameraXPreview(
                                useFrontCamera = useFrontCamera,
                                modifier = Modifier.fillMaxSize()
                            )
                            FilterVisualOverlay(filter = activeFilter)
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable { permLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) }
                                .padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            ContactAvatar(name = callSession.callerName, size = 44.dp)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Tap for Camera",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            }
        } else {
            // Voice Call Center Avatar
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ContactAvatar(name = conversation.title, size = 104.dp)
                Text(
                    text = if (isMuted) "Microphone Muted" else "Encrypted Voice Active",
                    style = MaterialTheme.typography.titleMedium,
                    color = VerifiedMint
                )
            }
        }

        // Bottom Interactive Layer (In-Call Mini-Games + Filter Carousel + Controls)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Active In-Call Mini-Game Overlay Card
            AnimatedVisibility(visible = activeGame != CallMiniGameType.NONE) {
                InCallMiniGameCard(
                    gameType = activeGame,
                    payload = callSession.gameStatePayload,
                    onUpdatePayload = { newPayload ->
                        onUpdateFilterAndGame(activeFilter, activeGame, newPayload)
                    },
                    onCloseGame = {
                        onUpdateFilterAndGame(activeFilter, CallMiniGameType.NONE, "")
                    }
                )
            }

            // Filter Selector Tray
            AnimatedVisibility(visible = showFiltersTray) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xCC0F172A),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Live Call Filters",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            VideoFilterType.entries.forEach { filter ->
                                FilterChip(
                                    selected = activeFilter == filter,
                                    onClick = {
                                        onUpdateFilterAndGame(filter, activeGame, callSession.gameStatePayload)
                                    },
                                    label = { Text(filter.label) }
                                )
                            }
                        }
                    }
                }
            }

            // Mini-Game Picker Tray
            AnimatedVisibility(visible = showGamesTray) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xCC0F172A),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Play Mini-Games During Call",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                CallMiniGameType.TIC_TAC_TOE,
                                CallMiniGameType.EMOJI_DUEL,
                                CallMiniGameType.REACTION_TAP
                            ).forEach { game ->
                                FilterChip(
                                    selected = activeGame == game,
                                    onClick = {
                                        val initialPayload = when (game) {
                                            CallMiniGameType.TIC_TAC_TOE -> "---------"
                                            CallMiniGameType.EMOJI_DUEL -> "0"
                                            CallMiniGameType.REACTION_TAP -> "0"
                                            CallMiniGameType.NONE -> ""
                                        }
                                        onUpdateFilterAndGame(activeFilter, game, initialPayload)
                                        showGamesTray = false
                                    },
                                    label = { Text(game.label) }
                                )
                            }
                        }
                    }
                }
            }

            // Main Call Control Dock
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = Color(0xD90F172A),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.15f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CallDockButton(
                        icon = if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        label = if (isMuted) "Muted" else "Mic",
                        active = isMuted,
                        onClick = { isMuted = !isMuted }
                    )
                    if (isVideoCall) {
                        CallDockButton(
                            icon = Icons.Rounded.Cameraswitch,
                            label = "Flip",
                            active = false,
                            onClick = { useFrontCamera = !useFrontCamera }
                        )
                        CallDockButton(
                            icon = Icons.Rounded.FilterVintage,
                            label = "Filters",
                            active = showFiltersTray || activeFilter != VideoFilterType.NONE,
                            onClick = {
                                showFiltersTray = !showFiltersTray
                                showGamesTray = false
                            },
                            testTag = "call_filters_button"
                        )
                    } else {
                        CallDockButton(
                            icon = Icons.AutoMirrored.Rounded.VolumeUp,
                            label = if (isSpeakerOn) "Speaker" else "Ear",
                            active = isSpeakerOn,
                            onClick = { isSpeakerOn = !isSpeakerOn }
                        )
                    }
                    CallDockButton(
                        icon = Icons.Rounded.SportsEsports,
                        label = "Games",
                        active = showGamesTray || activeGame != CallMiniGameType.NONE,
                        onClick = {
                            showGamesTray = !showGamesTray
                            showFiltersTray = false
                        },
                        testTag = "call_games_button"
                    )
                    IconButton(
                        onClick = onEndCall,
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(CallDangerRose)
                            .testTag("end_call_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CallEnd,
                            contentDescription = "End encrypted call",
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CallDockButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String = ""
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(
                    if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                    else Color.White.copy(alpha = 0.12f)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) MaterialTheme.colorScheme.primary else Color.White,
                modifier = Modifier.size(21.dp)
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.85f)
        )
    }
}

@Composable
private fun CameraXPreview(
    useFrontCamera: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    LaunchedEffect(useFrontCamera) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            try {
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val selector = if (useFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview)
            } catch (e: Exception) {
                Log.w("CameraXPreview", "Camera bind fallback: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier
    )
}

private fun filterColorMatrix(filter: VideoFilterType): ColorMatrix? = when (filter) {
    VideoFilterType.NONE -> null
    VideoFilterType.NOIR_MONO -> ColorMatrix().apply { setSaturation(0f) }
    VideoFilterType.VINTAGE_FILM -> ColorMatrix(
        floatArrayOf(
            1.15f, 0.08f, 0.0f, 0f, 12f,
            0.05f, 1.02f, 0.0f, 0f, 6f,
            0.0f, 0.05f, 0.78f, 0f, -6f,
            0f, 0f, 0f, 1f, 0f
        )
    )
    VideoFilterType.NEON_CYBER -> ColorMatrix(
        floatArrayOf(
            0.85f, 0f, 0.45f, 0f, 10f,
            0f, 1.15f, 0.25f, 0f, 12f,
            0.25f, 0.1f, 1.35f, 0f, 22f,
            0f, 0f, 0f, 1f, 0f
        )
    )
    VideoFilterType.WARM_GLOW -> ColorMatrix(
        floatArrayOf(
            1.22f, 0.06f, 0f, 0f, 18f,
            0.04f, 1.08f, 0f, 0f, 10f,
            0f, 0f, 0.85f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
    )
    VideoFilterType.THERMAL_WAVE -> ColorMatrix(
        floatArrayOf(
            1.35f, -0.2f, 0.1f, 0f, 20f,
            0.2f, 0.75f, 0.4f, 0f, 0f,
            0.1f, 0.3f, 1.25f, 0f, 15f,
            0f, 0f, 0f, 1f, 0f
        )
    )
}

@Composable
private fun FilterVisualOverlay(filter: VideoFilterType) {
    when (filter) {
        VideoFilterType.NONE -> Unit
        VideoFilterType.NEON_CYBER -> {
            Canvas(modifier = Modifier.fillMaxSize()) {
                var y = 0f
                while (y < size.height) {
                    drawLine(
                        color = Color(0x2200E5FF),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.2f
                    )
                    y += 14f
                }
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.Transparent, Color(0x557C3AED)),
                        radius = size.maxDimension * 0.75f
                    )
                )
            }
        }
        VideoFilterType.VINTAGE_FILM -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x2E92400E))
            )
        }
        VideoFilterType.NOIR_MONO -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color(0x18FFFFFF), Color(0x88000000))
                        )
                    )
            )
        }
        VideoFilterType.WARM_GLOW -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0x33F59E0B), Color(0x22FB7185))
                        )
                    )
            )
        }
        VideoFilterType.THERMAL_WAVE -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0x3DF43F5E), Color(0x3306B6D4))
                        )
                    )
            )
        }
    }
}

@Composable
private fun VoiceCallWaveBackdrop(durationSec: Long) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    Canvas(modifier = Modifier.fillMaxSize()) {
        val center = Offset(size.width / 2f, size.height / 2f)
        for (i in 1..4) {
            val pulse = 1f + 0.08f * sin((durationSec + i) * 1.3).toFloat()
            drawCircle(
                color = if (i % 2 == 0) primary.copy(alpha = 0.14f / i) else tertiary.copy(alpha = 0.14f / i),
                radius = (90f * i) * pulse,
                center = center
            )
        }
    }
}

@Composable
private fun InCallMiniGameCard(
    gameType: CallMiniGameType,
    payload: String,
    onUpdatePayload: (String) -> Unit,
    onCloseGame: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Color(0xE60F172A),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.SportsEsports,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = gameType.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onCloseGame, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close mini-game", tint = Color.White)
                }
            }

            when (gameType) {
                CallMiniGameType.TIC_TAC_TOE -> TicTacToeMiniGame(payload, onUpdatePayload)
                CallMiniGameType.EMOJI_DUEL -> EmojiDuelMiniGame(payload, onUpdatePayload)
                CallMiniGameType.REACTION_TAP -> ReactionTapMiniGame(payload, onUpdatePayload)
                CallMiniGameType.NONE -> Unit
            }
        }
    }
}

@Composable
private fun TicTacToeMiniGame(
    payload: String,
    onUpdatePayload: (String) -> Unit
) {
    val board = remember(payload) {
        val normalized = payload.padEnd(9, '-').take(9)
        normalized.toCharArray()
    }
    val winner = remember(board.concatToString()) { detectTicTacToeWinner(board) }
    val isDraw = winner == null && board.none { it == '-' }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = when {
                winner != null -> "Winner: $winner!"
                isDraw -> "Draw! Tap Reset for rematch"
                else -> "Tap any square (You = X, Peer/AI = O)"
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (winner != null) VerifiedMint else Color.White.copy(alpha = 0.85f)
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (row in 0 until 3) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (col in 0 until 3) {
                        val idx = row * 3 + col
                        val cell = board[idx]
                        Surface(
                            modifier = Modifier
                                .size(56.dp)
                                .clickable(enabled = cell == '-' && winner == null) {
                                    val next = board.copyOf()
                                    next[idx] = 'X'
                                    if (detectTicTacToeWinner(next) == null) {
                                        val emptySpots = next.indices.filter { next[it] == '-' }
                                        if (emptySpots.isNotEmpty()) {
                                            next[emptySpots.random()] = 'O'
                                        }
                                    }
                                    onUpdatePayload(next.concatToString())
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFF1E293B),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (cell == '-') "" else cell.toString(),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = if (cell == 'X') MaterialTheme.colorScheme.primary else CallDangerRose,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        Button(
            onClick = { onUpdatePayload("---------") },
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Reset Board", color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

private fun detectTicTacToeWinner(b: CharArray): Char? {
    val lines = arrayOf(
        intArrayOf(0, 1, 2), intArrayOf(3, 4, 5), intArrayOf(6, 7, 8),
        intArrayOf(0, 3, 6), intArrayOf(1, 4, 7), intArrayOf(2, 5, 8),
        intArrayOf(0, 4, 8), intArrayOf(2, 4, 6)
    )
    for (line in lines) {
        val a = b[line[0]]
        if (a != '-' && a == b[line[1]] && a == b[line[2]]) return a
    }
    return null
}

@Composable
private fun EmojiDuelMiniGame(
    payload: String,
    onUpdatePayload: (String) -> Unit
) {
    val symbols = listOf("🔐", "⚡", "🛰️", "🎮", "💎", "🌊")
    var targetIndex by remember { mutableIntStateOf(Random.nextInt(symbols.size)) }
    val score = payload.toIntOrNull() ?: 0

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = "Match Target: ${symbols[targetIndex]}   •   Score: $score",
            style = MaterialTheme.typography.titleMedium,
            color = VerifiedMint
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            symbols.forEachIndexed { idx, emoji ->
                Surface(
                    modifier = Modifier
                        .size(48.dp)
                        .clickable {
                            if (idx == targetIndex) {
                                onUpdatePayload((score + 1).toString())
                                targetIndex = Random.nextInt(symbols.size)
                            }
                        },
                    shape = CircleShape,
                    color = Color(0xFF1E293B),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(text = emoji, style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReactionTapMiniGame(
    payload: String,
    onUpdatePayload: (String) -> Unit
) {
    var ready by remember { mutableStateOf(false) }
    var promptMs by remember { mutableStateOf(0L) }
    var lastResult by remember { mutableStateOf(payload.ifEmpty { "Tap Start" }) }

    LaunchedEffect(ready) {
        if (!ready) {
            delay(Random.nextLong(900L, 2400L))
            promptMs = System.currentTimeMillis()
            ready = true
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = "Best Reflex: $lastResult",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.85f)
        )
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clickable {
                    if (ready) {
                        val ms = (System.currentTimeMillis() - promptMs).coerceAtLeast(1L)
                        lastResult = "${ms}ms"
                        onUpdatePayload("${ms}ms")
                        ready = false
                    }
                },
            shape = RoundedCornerShape(16.dp),
            color = if (ready) VerifiedMint else Color(0xFF1E293B)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = if (ready) "TAP NOW!" else "Wait for Green Pulse...",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (ready) Color(0xFF041A12) else Color.White
                )
            }
        }
    }
}
