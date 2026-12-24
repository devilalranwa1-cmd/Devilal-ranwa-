package com.example.audio

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * Manages real on-device call audio hardware:
 * - Speakerphone / earpiece routing via [AudioManager]
 * - DTMF keypad, ringback, and hangup tones via [ToneGenerator]
 * - Live microphone amplitude meter via [AudioRecord]
 */
class CallAudioController(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var toneGenerator: ToneGenerator? = null
    private var micJob: Job? = null
    private var previousAudioMode: Int = AudioManager.MODE_NORMAL

    private val _micLevel = MutableStateFlow(0f)
    val micLevel: StateFlow<Float> = _micLevel.asStateFlow()

    private fun ensureToneGenerator(): ToneGenerator? {
        if (toneGenerator == null) {
            toneGenerator = runCatching {
                ToneGenerator(AudioManager.STREAM_MUSIC, 65)
            }.onFailure {
                Log.w(TAG, "ToneGenerator unavailable on this device", it)
            }.getOrNull()
        }
        return toneGenerator
    }

    fun playDtmf(digit: Char, enabled: Boolean) {
        if (!enabled) return
        val tone = when (digit) {
            '0' -> ToneGenerator.TONE_DTMF_0
            '1' -> ToneGenerator.TONE_DTMF_1
            '2' -> ToneGenerator.TONE_DTMF_2
            '3' -> ToneGenerator.TONE_DTMF_3
            '4' -> ToneGenerator.TONE_DTMF_4
            '5' -> ToneGenerator.TONE_DTMF_5
            '6' -> ToneGenerator.TONE_DTMF_6
            '7' -> ToneGenerator.TONE_DTMF_7
            '8' -> ToneGenerator.TONE_DTMF_8
            '9' -> ToneGenerator.TONE_DTMF_9
            '*' -> ToneGenerator.TONE_DTMF_S
            '#' -> ToneGenerator.TONE_DTMF_P
            else -> return
        }
        runCatching { ensureToneGenerator()?.startTone(tone, 110) }
    }

    fun playConnectChime(enabled: Boolean) {
        if (!enabled) return
        runCatching { ensureToneGenerator()?.startTone(ToneGenerator.TONE_PROP_ACK, 180) }
    }

    fun playHangupTone(enabled: Boolean) {
        if (!enabled) return
        runCatching { ensureToneGenerator()?.startTone(ToneGenerator.TONE_PROP_BEEP2, 220) }
    }

    fun enterCallAudioMode(speakerOn: Boolean) {
        audioManager?.let { am ->
            runCatching {
                previousAudioMode = am.mode
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                setSpeakerphone(speakerOn)
            }.onFailure {
                Log.w(TAG, "Unable to enter communication audio mode", it)
            }
        }
    }

    fun setSpeakerphone(speakerOn: Boolean) {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (speakerOn) {
                    val speaker = am.availableCommunicationDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    }
                    if (speaker != null) {
                        am.setCommunicationDevice(speaker)
                    } else {
                        @Suppress("DEPRECATION")
                        am.isSpeakerphoneOn = true
                    }
                } else {
                    val earpiece = am.availableCommunicationDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    }
                    if (earpiece != null) {
                        am.setCommunicationDevice(earpiece)
                    } else {
                        am.clearCommunicationDevice()
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = speakerOn
            }
        }.onFailure {
            Log.w(TAG, "Unable to toggle speakerphone", it)
        }
    }

    fun exitCallAudioMode() {
        stopMicMonitoring()
        audioManager?.let { am ->
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    am.clearCommunicationDevice()
                } else {
                    @Suppress("DEPRECATION")
                    am.isSpeakerphoneOn = false
                }
                am.mode = previousAudioMode
            }.onFailure {
                Log.w(TAG, "Unable to restore audio mode", it)
            }
        }
    }

    fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun startMicMonitoring(muted: Boolean) {
        stopMicMonitoring()
        if (muted || !hasMicPermission()) {
            _micLevel.value = 0f
            return
        }

        micJob = scope.launch {
            val sampleRate = 16000
            val minBuffer = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minBuffer <= 0) {
                _micLevel.value = 0f
                return@launch
            }

            var recorder: AudioRecord? = null
            try {
                recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuffer * 2,
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    _micLevel.value = 0f
                    return@launch
                }
                recorder.startRecording()
                val buffer = ShortArray(minBuffer)
                while (isActive) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        var sum = 0.0
                        for (i in 0 until read) {
                            val normalized = buffer[i] / 32768.0
                            sum += normalized * normalized
                        }
                        val rms = sqrt(sum / read).toFloat()
                        val scaled = (rms * 5.2f).coerceIn(0f, 1f)
                        // Smooth decay for fluid ring animations
                        val prev = _micLevel.value
                        _micLevel.value = if (scaled > prev) scaled else prev * 0.72f + scaled * 0.28f
                    }
                    delay(45L)
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "Mic permission revoked while monitoring", e)
                _micLevel.value = 0f
            } catch (e: Exception) {
                Log.w(TAG, "AudioRecord monitoring unavailable", e)
                _micLevel.value = 0f
            } finally {
                _micLevel.value = 0f
                runCatching { recorder?.stop() }
                runCatching { recorder?.release() }
            }
        }
    }

    fun stopMicMonitoring() {
        micJob?.cancel()
        micJob = null
        _micLevel.value = 0f
    }

    fun release() {
        exitCallAudioMode()
        runCatching { toneGenerator?.release() }
        toneGenerator = null
        scope.cancel()
    }

    companion object {
        private const val TAG = "CallAudioController"
    }
}
