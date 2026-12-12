package com.example.media

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

private const val TAG = "VoiceNoteManager"

data class RecordedVoiceClip(
    val bytes: ByteArray,
    val durationSec: Int,
    val waveformBars: List<Long>
)

data class PlaybackUiState(
    val playingMessageId: String? = null,
    val progress: Float = 0f
)

class VoiceNoteManager(private val context: Context) {
    private val appContext = context.applicationContext
    private var recorder: MediaRecorder? = null
    private var recordFile: File? = null
    private var recordStartMs: Long = 0L
    private var recordJob: Job? = null

    private var player: MediaPlayer? = null
    private var playFile: File? = null
    private var playJob: Job? = null

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _recordingSeconds = MutableStateFlow(0)
    val recordingSeconds: StateFlow<Int> = _recordingSeconds.asStateFlow()

    private val _liveWaveform = MutableStateFlow<List<Long>>(emptyList())
    val liveWaveform: StateFlow<List<Long>> = _liveWaveform.asStateFlow()

    private val _playbackState = MutableStateFlow(PlaybackUiState())
    val playbackState: StateFlow<PlaybackUiState> = _playbackState.asStateFlow()

    fun startRecording(scope: CoroutineScope, onMaxDurationReached: () -> Unit = {}): Result<Unit> {
        return try {
            stopPlayback()
            releaseRecorder()
            val outFile = File(appContext.cacheDir, "cw_rec_${System.currentTimeMillis()}.m4a")
            recordFile = outFile
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(appContext)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioSamplingRate(16000)
            mr.setAudioEncodingBitRate(16000)
            mr.setOutputFile(outFile.absolutePath)
            mr.prepare()
            mr.start()

            recorder = mr
            recordStartMs = System.currentTimeMillis()
            _isRecording.value = true
            _recordingSeconds.value = 0
            _liveWaveform.value = emptyList()

            recordJob?.cancel()
            recordJob = scope.launch(Dispatchers.Main) {
                val samples = mutableListOf<Long>()
                while (isActive && _isRecording.value) {
                    val elapsedSec = ((System.currentTimeMillis() - recordStartMs) / 1000L).toInt()
                    _recordingSeconds.value = elapsedSec
                    val amp = try {
                        recorder?.maxAmplitude ?: 0
                    } catch (_: Exception) {
                        0
                    }
                    val normalized = ((amp / 32767.0) * 90.0 + 10.0).toLong().coerceIn(8L, 100L)
                    samples.add(normalized)
                    if (samples.size > 36) samples.removeAt(0)
                    _liveWaveform.value = samples.toList()
                    if (elapsedSec >= 25) {
                        onMaxDurationReached()
                        break
                    }
                    delay(140L)
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start audio recording", e)
            releaseRecorder()
            _isRecording.value = false
            Result.failure(e)
        }
    }

    fun stopRecording(): RecordedVoiceClip? {
        recordJob?.cancel()
        recordJob = null
        val elapsedSec = (((System.currentTimeMillis() - recordStartMs) / 1000L).toInt()).coerceAtLeast(1)
        val bars = _liveWaveform.value.ifEmpty { listOf(24L, 48L, 62L, 40L, 28L, 54L, 32L) }
        val file = recordFile
        try {
            recorder?.stop()
        } catch (e: Exception) {
            Log.w(TAG, "MediaRecorder stop error", e)
        }
        releaseRecorder()
        _isRecording.value = false
        _recordingSeconds.value = 0

        if (file == null || !file.exists() || file.length() == 0L) {
            file?.delete()
            return null
        }
        val bytes = file.readBytes()
        file.delete()
        recordFile = null
        return RecordedVoiceClip(bytes = bytes, durationSec = elapsedSec, waveformBars = bars)
    }

    fun cancelRecording() {
        recordJob?.cancel()
        recordJob = null
        try {
            recorder?.stop()
        } catch (_: Exception) {
        }
        releaseRecorder()
        recordFile?.delete()
        recordFile = null
        _isRecording.value = false
        _recordingSeconds.value = 0
        _liveWaveform.value = emptyList()
    }

    fun togglePlayback(
        scope: CoroutineScope,
        messageId: String,
        audioBytes: ByteArray,
        onError: (String) -> Unit
    ) {
        if (_playbackState.value.playingMessageId == messageId) {
            stopPlayback()
            return
        }
        stopPlayback()
        try {
            val temp = File(appContext.cacheDir, "cw_play_${System.currentTimeMillis()}.m4a")
            temp.writeBytes(audioBytes)
            playFile = temp

            val mp = MediaPlayer()
            mp.setDataSource(temp.absolutePath)
            mp.prepare()
            mp.setOnCompletionListener {
                stopPlayback()
            }
            mp.start()
            player = mp
            _playbackState.value = PlaybackUiState(playingMessageId = messageId, progress = 0f)

            playJob = scope.launch(Dispatchers.Main) {
                while (isActive && player != null) {
                    val p = player ?: break
                    val dur = p.duration.coerceAtLeast(1)
                    val pos = p.currentPosition.coerceIn(0, dur)
                    _playbackState.value = PlaybackUiState(
                        playingMessageId = messageId,
                        progress = (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                    )
                    delay(80L)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Voice note playback failed", e)
            stopPlayback()
            onError(e.localizedMessage ?: "Unable to play voice note")
        }
    }

    fun stopPlayback() {
        playJob?.cancel()
        playJob = null
        try {
            player?.stop()
        } catch (_: Exception) {
        }
        try {
            player?.release()
        } catch (_: Exception) {
        }
        player = null
        playFile?.delete()
        playFile = null
        _playbackState.value = PlaybackUiState()
    }

    private fun releaseRecorder() {
        try {
            recorder?.release()
        } catch (_: Exception) {
        }
        recorder = null
    }

    fun releaseAll() {
        cancelRecording()
        stopPlayback()
    }
}
