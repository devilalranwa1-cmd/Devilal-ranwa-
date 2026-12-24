package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.audio.CallAudioController
import com.example.camera.CameraXLivePreview
import com.example.data.CallType
import com.example.ui.components.ContactAvatar
import com.example.ui.components.formatCallDuration
import com.example.ui.components.shareRoomInvite
import com.example.ui.theme.CallEndRed
import com.example.ui.theme.CallStudioDeep
import com.example.ui.theme.CallStudioGlow
import com.example.ui.theme.CallStudioObsidian
import com.example.ui.theme.JadePrimaryLight
import com.example.viewmodel.ActiveCallSession

@Composable
fun ActiveCallScreen(
    session: ActiveCallSession,
    micLevel: Float,
    hostName: String,
    tonesEnabled: Boolean,
    audioController: CallAudioController,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleCamera: () -> Unit,
    onFlipCamera: () -> Unit,
    onSwitchCallType: (CallType) -> Unit,
    onToggleKeypad: () -> Unit,
    onInCallDigit: (Char) -> Unit,
    onEndCall: () -> Unit,
    onShowLocalModeInfo: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val isVideo = session.callType == CallType.VIDEO

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }

    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        hasMicPermission = results[Manifest.permission.RECORD_AUDIO] ?: hasMicPermission
        hasCameraPermission = results[Manifest.permission.CAMERA] ?: hasCameraPermission
        audioController.startMicMonitoring(session.isMuted)
    }

    // Request permissions on launch / switch to video
    LaunchedEffect(session.callType) {
        val needed = mutableListOf<String>()
        if (!hasMicPermission) needed += Manifest.permission.RECORD_AUDIO
        if (session.callType == CallType.VIDEO && !hasCameraPermission) {
            needed += Manifest.permission.CAMERA
        }
        if (needed.isNotEmpty()) {
            permissionsLauncher.launch(needed.toTypedArray())
        }
    }

    // Enter / exit communication audio mode
    DisposableEffect(Unit) {
        audioController.enterCallAudioMode(session.isSpeakerOn)
        onDispose {
            audioController.exitCallAudioMode()
        }
    }

    LaunchedEffect(session.isConnected) {
        if (session.isConnected) {
            audioController.playConnectChime(tonesEnabled)
        }
    }

    LaunchedEffect(session.isSpeakerOn) {
        audioController.setSpeakerphone(session.isSpeakerOn)
    }

    LaunchedEffect(session.isMuted, hasMicPermission) {
        audioController.startMicMonitoring(session.isMuted)
    }

    BackHandler {
        audioController.playHangupTone(tonesEnabled)
        onEndCall()
    }

    val smoothLevel by animateFloatAsState(
        targetValue = if (session.isMuted) 0f else micLevel.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.72f),
        label = "mic_level",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(CallStudioGlow, CallStudioDeep, CallStudioObsidian),
                ),
            ),
    ) {
        // Video Live Preview or Voice Studio Backdrop
        if (isVideo && session.isCameraOn) {
            if (hasCameraPermission) {
                CameraXLivePreview(
                    useFrontCamera = session.useFrontCamera,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                PermissionNeededOverlay(
                    isVideo = true,
                    onRequest = {
                        permissionsLauncher.launch(
                            arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO),
                        )
                    },
                )
            }
            // Scrims for legible top & bottom controls
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent),
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
                        ),
                    ),
            )
        } else {
            // Atmospheric Voice Studio / Camera-Off View
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Spacer(modifier = Modifier.height(16.dp))

                // Reactive concentric sound rings around avatar
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(216.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(204.dp)
                            .scale(0.84f + smoothLevel * 0.28f)
                            .clip(CircleShape)
                            .background(JadePrimaryLight.copy(alpha = 0.08f + smoothLevel * 0.14f)),
                    )
                    Box(
                        modifier = Modifier
                            .size(164.dp)
                            .scale(0.88f + smoothLevel * 0.20f)
                            .clip(CircleShape)
                            .background(JadePrimaryLight.copy(alpha = 0.16f + smoothLevel * 0.18f)),
                    )
                    ContactAvatar(
                        name = session.displayName,
                        avatarUri = session.avatarUri,
                        colorValue = session.avatarColor,
                        size = 122.dp,
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                Text(
                    text = session.displayName,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = when {
                        !session.isConnected -> stringResource(R.string.call_connecting)
                        isVideo && !session.isCameraOn -> stringResource(R.string.call_camera_off)
                        session.isMuted -> stringResource(R.string.call_muted)
                        else -> stringResource(R.string.call_live_preview)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.78f),
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = formatCallDuration(session.elapsedSeconds),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = JadePrimaryLight,
                )

                Spacer(modifier = Modifier.height(22.dp))

                // Live AudioRecord equalizer bar
                LiveMicVisualizer(
                    level = smoothLevel,
                    isMuted = session.isMuted,
                    hasMicPermission = hasMicPermission,
                    onRequestMic = {
                        permissionsLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                    },
                )

                Spacer(modifier = Modifier.height(120.dp))
            }
        }

        // Top Bar overlay (shared across voice & video)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                onClick = onShowLocalModeInfo,
                shape = RoundedCornerShape(999.dp),
                color = Color.Black.copy(alpha = 0.42f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (session.isConnected) JadePrimaryLight else Color(0xFFFBBF24)),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isVideo) {
                            if (session.isConnected) "${formatCallDuration(session.elapsedSeconds)} · Live" else "Ringing…"
                        } else {
                            if (session.isConnected) stringResource(R.string.local_mode_badge) else "Ringing…"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.8f),
                        modifier = Modifier.size(14.dp),
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (isVideo && session.isCameraOn && hasCameraPermission) {
                    IconButton(
                        onClick = onFlipCamera,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = Color.Black.copy(alpha = 0.42f),
                            contentColor = Color.White,
                        ),
                        modifier = Modifier.testTag("call_flip_camera"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Cameraswitch,
                            contentDescription = stringResource(R.string.cd_switch_camera),
                        )
                    }
                }
                IconButton(
                    onClick = {
                        val code = session.roomCode.ifBlank { "varta-call" }
                        shareRoomInvite(context, code, hostName)
                    },
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.42f),
                        contentColor = Color.White,
                    ),
                    modifier = Modifier.testTag("call_share_invite"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = stringResource(R.string.action_share_invite),
                    )
                }
            }
        }

        // Video overlay name & live mic pill above controls
        if (isVideo && session.isCameraOn) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, bottom = 148.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = session.displayName,
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (session.isMuted) {
                            stringResource(R.string.call_muted)
                        } else {
                            stringResource(R.string.call_video_live)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                    LiveMiniBar(level = smoothLevel, muted = session.isMuted)
                }
            }
        }

        // Optional In-Call DTMF Keypad overlay
        AnimatedVisibility(
            visible = session.showInCallKeypad,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 128.dp, start = 20.dp, end = 20.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color.Black.copy(alpha = 0.82f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = session.inCallDigits.ifEmpty { "Dialpad" },
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                    )
                    listOf(
                        listOf('1', '2', '3'),
                        listOf('4', '5', '6'),
                        listOf('7', '8', '9'),
                        listOf('*', '0', '#'),
                    ).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            row.forEach { d ->
                                Surface(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                                        audioController.playDtmf(d, tonesEnabled)
                                        onInCallDigit(d)
                                    },
                                    shape = CircleShape,
                                    color = Color.White.copy(alpha = 0.14f),
                                    modifier = Modifier.size(54.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = d.toString(),
                                            style = MaterialTheme.typography.titleLarge,
                                            color = Color.White,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Floating Control Deck
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = Color.Black.copy(alpha = 0.62f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CallControlButton(
                    icon = if (session.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    contentDescription = stringResource(R.string.cd_toggle_mic),
                    active = session.isMuted,
                    onClick = onToggleMute,
                    testTag = "call_toggle_mic",
                )

                if (isVideo) {
                    CallControlButton(
                        icon = if (session.isCameraOn) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                        contentDescription = stringResource(R.string.cd_toggle_camera),
                        active = !session.isCameraOn,
                        onClick = onToggleCamera,
                        testTag = "call_toggle_camera",
                    )
                } else {
                    CallControlButton(
                        icon = Icons.Rounded.Dialpad,
                        contentDescription = stringResource(R.string.cd_toggle_keypad),
                        active = session.showInCallKeypad,
                        onClick = onToggleKeypad,
                        testTag = "call_toggle_keypad",
                    )
                }

                CallControlButton(
                    icon = if (session.isSpeakerOn) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                    contentDescription = stringResource(R.string.cd_toggle_speaker),
                    active = session.isSpeakerOn,
                    onClick = onToggleSpeaker,
                    testTag = "call_toggle_speaker",
                )

                CallControlButton(
                    icon = if (isVideo) Icons.Rounded.Call else Icons.Rounded.Videocam,
                    contentDescription = stringResource(
                        if (isVideo) R.string.cd_switch_to_voice else R.string.cd_switch_to_video,
                    ),
                    active = false,
                    onClick = {
                        onSwitchCallType(if (isVideo) CallType.VOICE else CallType.VIDEO)
                    },
                    testTag = "call_switch_mode",
                )

                // End Call Pill
                Surface(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        audioController.playHangupTone(tonesEnabled)
                        onEndCall()
                    },
                    shape = CircleShape,
                    color = CallEndRed,
                    modifier = Modifier
                        .size(58.dp)
                        .testTag("call_end_button"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.CallEnd,
                            contentDescription = stringResource(R.string.cd_end_call),
                            tint = Color.White,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CallControlButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (active) Color.White else Color.White.copy(alpha = 0.16f),
        modifier = Modifier
            .size(52.dp)
            .testTag(testTag),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (active) CallStudioObsidian else Color.White,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun LiveMicVisualizer(
    level: Float,
    isMuted: Boolean,
    hasMicPermission: Boolean,
    onRequestMic: () -> Unit,
) {
    if (!hasMicPermission) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White.copy(alpha = 0.12f),
            modifier = Modifier.clickable { onRequestMic() },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MicOff,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Tap to allow microphone waveform",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                )
            }
        }
        return
    }

    val weights = listOf(0.45f, 0.78f, 1.0f, 0.72f, 0.5f, 0.85f, 0.42f)
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(38.dp),
    ) {
        weights.forEach { weight ->
            val barHeight = if (isMuted) {
                6.dp
            } else {
                (8f + (level * weight * 30f)).dp
            }
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height(barHeight)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (isMuted) Color.White.copy(alpha = 0.25f) else JadePrimaryLight,
                    ),
            )
        }
    }
}

@Composable
private fun LiveMiniBar(level: Float, muted: Boolean) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(14.dp),
    ) {
        listOf(0.6f, 1f, 0.75f).forEach { w ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(if (muted) 4.dp else (4f + level * w * 10f).dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (muted) Color.White.copy(alpha = 0.4f) else JadePrimaryLight),
            )
        }
    }
}

@Composable
private fun PermissionNeededOverlay(
    isVideo: Boolean,
    onRequest: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(CallStudioDeep, CallStudioObsidian)))
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = if (isVideo) Icons.Rounded.VideocamOff else Icons.Rounded.MicOff,
            contentDescription = null,
            tint = JadePrimaryLight,
            modifier = Modifier.size(56.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(
                if (isVideo) R.string.permission_camera_needed else R.string.permission_mic_needed,
            ),
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(18.dp))
        Button(
            onClick = onRequest,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = JadePrimaryLight,
                contentColor = CallStudioObsidian,
            ),
            modifier = Modifier.testTag("grant_call_permission_button"),
        ) {
            Text(stringResource(R.string.action_grant_permission))
        }
    }
}
