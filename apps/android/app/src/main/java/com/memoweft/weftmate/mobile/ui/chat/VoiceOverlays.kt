package com.memoweft.weftmate.mobile.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.memoweft.weftmate.mobile.R
import com.memoweft.weftmate.mobile.core.VoiceBarZone
import com.memoweft.weftmate.mobile.core.VoiceCallPhase
import com.memoweft.weftmate.mobile.core.WeftAppState
import kotlin.math.PI
import kotlin.math.sin

/**
 * Mode 1: Hold-to-talk animated voice bar overlay.
 * - Release in center: send immediately
 * - Slide up-left: convert speech to editable text in composer
 * - Slide up-right: cancel recording
 */
@Composable
fun VoiceGestureOverlay(
    state: WeftAppState,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val zone = state.voiceBarZone
    val toTextSelected = zone == VoiceBarZone.ToText
    val cancelSelected = zone == VoiceBarZone.Cancel
    val sendSelected = zone == VoiceBarZone.Send

    val toTextScale by animateFloatAsState(
        targetValue = if (toTextSelected) 1.22f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "to-text-scale",
    )
    val cancelScale by animateFloatAsState(
        targetValue = if (cancelSelected) 1.22f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "cancel-scale",
    )
    val barColor by animateColorAsState(
        targetValue = when (zone) {
            VoiceBarZone.Cancel -> scheme.error
            VoiceBarZone.ToText -> scheme.primary
            VoiceBarZone.Send -> scheme.secondary
        },
        animationSpec = tween(160),
        label = "voice-bar-color",
    )

    AnimatedVisibility(
        visible = state.voiceBarActive,
        enter = fadeIn(tween(140)) + slideInVertically(tween(180)) { it / 6 },
        exit = fadeOut(tween(120)) + slideOutVertically(tween(150)) { it / 6 },
        modifier = modifier.fillMaxSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.25f),
                            Color.Black.copy(alpha = 0.68f),
                            Color.Black.copy(alpha = 0.88f),
                        ),
                    ),
                )
                .navigationBarsPadding(),
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Live Speech-to-Text Preview Bubble
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = when (zone) {
                        VoiceBarZone.Cancel -> scheme.errorContainer.copy(alpha = 0.94f)
                        VoiceBarZone.ToText -> scheme.primaryContainer.copy(alpha = 0.95f)
                        VoiceBarZone.Send -> scheme.surface.copy(alpha = 0.96f)
                    },
                    shadowElevation = 10.dp,
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (state.voiceBarBusy) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = barColor,
                                )
                                Text(
                                    text = "正在完成离线识别…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurface,
                                )
                            }
                        } else {
                            Text(
                                text = state.voiceBarTranscript.ifBlank { "请说话，正在实时识别…" },
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (state.voiceBarTranscript.isNotBlank()) FontWeight.Medium else FontWeight.Normal,
                                color = when (zone) {
                                    VoiceBarZone.Cancel -> scheme.onErrorContainer
                                    VoiceBarZone.ToText -> scheme.onPrimaryContainer
                                    VoiceBarZone.Send -> if (state.voiceBarTranscript.isNotBlank()) scheme.onSurface else scheme.onSurfaceVariant
                                },
                                textAlign = TextAlign.Center,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                            LiveWaveformBars(
                                amplitude = state.voiceAmplitude,
                                barColor = barColor,
                                barCount = 19,
                                modifier = Modifier
                                    .fillMaxWidth(0.72f)
                                    .height(34.dp),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(26.dp))

                // Directional Gesture Targets: Top-Left (To Text) & Top-Right (Cancel)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            modifier = Modifier
                                .size(64.dp)
                                .scale(toTextScale),
                            shape = CircleShape,
                            color = if (toTextSelected) scheme.primary else Color.White.copy(alpha = 0.16f),
                            border = BorderStroke(
                                1.5.dp,
                                if (toTextSelected) Color.White else Color.White.copy(alpha = 0.28f),
                            ),
                            shadowElevation = if (toTextSelected) 12.dp else 0.dp,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "文",
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (toTextSelected) scheme.onPrimary else Color.White,
                                )
                            }
                        }
                        Text(
                            text = if (toTextSelected) "松开转为文字" else "左上滑转文字",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (toTextSelected) Color.White else Color.White.copy(alpha = 0.72f),
                            fontWeight = if (toTextSelected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            modifier = Modifier
                                .size(64.dp)
                                .scale(cancelScale),
                            shape = CircleShape,
                            color = if (cancelSelected) scheme.error else Color.White.copy(alpha = 0.16f),
                            border = BorderStroke(
                                1.5.dp,
                                if (cancelSelected) Color.White else Color.White.copy(alpha = 0.28f),
                            ),
                            shadowElevation = if (cancelSelected) 12.dp else 0.dp,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(R.drawable.wm_close),
                                    contentDescription = "取消",
                                    modifier = Modifier.size(26.dp),
                                    tint = if (cancelSelected) scheme.onError else Color.White,
                                )
                            }
                        }
                        Text(
                            text = if (cancelSelected) "松开取消发送" else "右上滑取消",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (cancelSelected) Color(0xFFFF8A80) else Color.White.copy(alpha = 0.72f),
                            fontWeight = if (cancelSelected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }

                Spacer(Modifier.height(22.dp))

                // Bottom Active Voice Capsule Bar
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp),
                    shape = RoundedCornerShape(999.dp),
                    color = barColor,
                    shadowElevation = 8.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.wm_mic),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = Color.White,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = when {
                                state.voiceBarBusy -> "正在识别…"
                                cancelSelected -> "松开取消"
                                toTextSelected -> "松开转为文字"
                                sendSelected -> "松开直接发送"
                                else -> "松开直接发送"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Mode 2: Full-screen local voice call interface.
 * Local SenseVoice + Silero VAD (listening) -> Active WeftMate model (thinking) -> Local Kokoro TTS (speaking).
 */
@Composable
fun VoiceCallOverlay(
    state: WeftAppState,
    modifier: Modifier = Modifier,
) {
    val phase = state.voiceCallPhase
    val infinite = rememberInfiniteTransition(label = "voice-call-orb")
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orb-phase",
    )
    val smoothAmp by animateFloatAsState(
        targetValue = state.voiceAmplitude,
        animationSpec = tween(90, easing = FastOutSlowInEasing),
        label = "orb-amp",
    )

    val orbPrimary by animateColorAsState(
        targetValue = when (phase) {
            VoiceCallPhase.Loading -> Color(0xFF64748B)
            VoiceCallPhase.Listening -> Color(0xFF38BDF8)
            VoiceCallPhase.Thinking -> Color(0xFF818CF8)
            VoiceCallPhase.Speaking -> Color(0xFF34D399)
            VoiceCallPhase.Muted -> Color(0xFF475569)
        },
        animationSpec = tween(320),
        label = "orb-primary",
    )
    val orbSecondary by animateColorAsState(
        targetValue = when (phase) {
            VoiceCallPhase.Loading -> Color(0xFF334155)
            VoiceCallPhase.Listening -> Color(0xFF2563EB)
            VoiceCallPhase.Thinking -> Color(0xFF4F46E5)
            VoiceCallPhase.Speaking -> Color(0xFF059669)
            VoiceCallPhase.Muted -> Color(0xFF334155)
        },
        animationSpec = tween(320),
        label = "orb-secondary",
    )

    AnimatedVisibility(
        visible = state.voiceCallActive,
        enter = fadeIn(tween(200)),
        exit = fadeOut(tween(180)),
        modifier = modifier.fillMaxSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF0B1120),
                            Color(0xFF0F172A),
                            Color(0xFF090D16),
                        ),
                    ),
                )
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // Top bar: active model + speaker switcher + close
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.selectedModel?.displayName ?: "WeftMate 语音通话",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append(if (state.isUsingComputer) state.connection.hostName else "手机直连")
                            append(" · ")
                            append(if (state.voicePreferOnlineTts) "超拟人人声（离线兜底）" else "纯离线语音")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.width(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { state.toggleVoiceOnlineTts() },
                        shape = RoundedCornerShape(999.dp),
                        color = if (state.voicePreferOnlineTts) orbPrimary.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.10f),
                        border = BorderStroke(
                            1.dp,
                            if (state.voicePreferOnlineTts) orbPrimary.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.18f),
                        ),
                    ) {
                        Text(
                            text = if (state.voicePreferOnlineTts) "超拟人" else "纯离线",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }

                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { state.cycleVoiceSpeaker() },
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                    ) {
                        Text(
                            text = state.voiceSpeakerLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            // Center breathing orb + live subtitles
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(230.dp)
                        .clip(CircleShape)
                        .clickable {
                            if (phase == VoiceCallPhase.Speaking || phase == VoiceCallPhase.Thinking) {
                                state.interruptVoiceCall()
                            } else if (phase == VoiceCallPhase.Muted) {
                                state.toggleVoiceCallMute()
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val maxR = size.minDimension / 2f
                        val breathe = sin(pulse) * 0.045f
                        val ampBoost = smoothAmp * 0.22f

                        // Outer soft halo
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    orbPrimary.copy(alpha = 0.32f + smoothAmp * 0.25f),
                                    orbSecondary.copy(alpha = 0.08f),
                                    Color.Transparent,
                                ),
                                center = Offset(cx, cy),
                                radius = maxR * (0.95f + ampBoost),
                            ),
                            radius = maxR * (0.95f + ampBoost),
                            center = Offset(cx, cy),
                        )

                        // Mid ripple ring
                        drawCircle(
                            color = orbPrimary.copy(alpha = 0.22f + smoothAmp * 0.18f),
                            radius = maxR * (0.64f + breathe + ampBoost * 0.65f),
                            center = Offset(cx, cy),
                        )

                        // Core orb
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.92f),
                                    orbPrimary,
                                    orbSecondary,
                                ),
                                center = Offset(cx - maxR * 0.12f, cy - maxR * 0.14f),
                                radius = maxR * 0.62f,
                            ),
                            radius = maxR * (0.44f + breathe * 0.7f + ampBoost * 0.35f),
                            center = Offset(cx, cy),
                        )
                    }

                    if (phase == VoiceCallPhase.Loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(34.dp),
                            color = Color.White,
                            strokeWidth = 3.dp,
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                Text(
                    text = when (phase) {
                        VoiceCallPhase.Loading -> "正在加载离线语音模型（SenseVoice + Kokoro）…"
                        VoiceCallPhase.Listening -> "正在聆听，直接说话即可"
                        VoiceCallPhase.Thinking -> "正在思考与处理…"
                        VoiceCallPhase.Speaking -> "正在语音回复 · 点击光球可随时打断"
                        VoiceCallPhase.Muted -> "麦克风已静音"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White.copy(alpha = 0.9f),
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(20.dp))

                LiveWaveformBars(
                    amplitude = if (phase == VoiceCallPhase.Listening || phase == VoiceCallPhase.Speaking) {
                        smoothAmp.coerceAtLeast(0.12f)
                    } else if (phase == VoiceCallPhase.Thinking) {
                        (0.18f + 0.12f * ((sin(pulse * 2f) + 1f) / 2f))
                    } else {
                        0.05f
                    },
                    barColor = orbPrimary,
                    barCount = 23,
                    modifier = Modifier
                        .fillMaxWidth(0.75f)
                        .height(34.dp),
                )

                Spacer(Modifier.height(22.dp))

                // Live subtitles
                if (state.voiceCallUserSubtitle.isNotBlank()) {
                    Text(
                        text = "你：${state.voiceCallUserSubtitle}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.68f),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                if (state.voiceCallAiSubtitle.isNotBlank()) {
                    Text(
                        text = state.voiceCallAiSubtitle,
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Bottom call dock: Mute / Interrupt / Hang up
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 36.dp, vertical = 28.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .clickable { state.toggleVoiceCallMute() },
                        shape = CircleShape,
                        color = if (state.voiceCallMuted) Color.White else Color.White.copy(alpha = 0.14f),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.wm_mic),
                                contentDescription = if (state.voiceCallMuted) "取消静音" else "静音",
                                modifier = Modifier.size(24.dp),
                                tint = if (state.voiceCallMuted) Color(0xFF0F172A) else Color.White,
                            )
                        }
                    }
                    Text(
                        text = if (state.voiceCallMuted) "取消静音" else "静音",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val canInterrupt = phase == VoiceCallPhase.Speaking || phase == VoiceCallPhase.Thinking
                    Surface(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .clickable {
                                if (canInterrupt) state.interruptVoiceCall()
                                else if (state.voiceCallMuted) state.toggleVoiceCallMute()
                            },
                        shape = CircleShape,
                        color = if (canInterrupt) orbPrimary else Color.White.copy(alpha = 0.14f),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(if (canInterrupt) R.drawable.wm_stop else R.drawable.wm_mic),
                                contentDescription = if (canInterrupt) "打断" else "说话",
                                modifier = Modifier.size(24.dp),
                                tint = Color.White,
                            )
                        }
                    }
                    Text(
                        text = if (canInterrupt) "打断" else "聆听中",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .clickable { state.endVoiceCall() },
                        shape = CircleShape,
                        color = Color(0xFFEF4444),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.wm_close),
                                contentDescription = "挂断",
                                modifier = Modifier.size(24.dp),
                                tint = Color.White,
                            )
                        }
                    }
                    Text(
                        text = "挂断",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFCA5A5),
                    )
                }
            }
        }
    }
}

@Composable
fun VoiceModelDownloadDialog(
    state: WeftAppState,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = { if (!state.voiceDownloadBusy) onDismiss() },
        title = {
            Text(
                text = if (state.voicePackInstalled) "本地离线语音模型" else "下载本地离线语音模型",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = if (state.voicePackInstalled) {
                        "已安装 SenseVoice（识别 + 情绪）+ Silero VAD + Kokoro 中文神经人声（占用 ${state.voicePackSizeText.ifBlank { "约 400 MB" }}），断网离线可用。"
                    } else {
                        "包含 SenseVoice 语音识别、Silero 停顿检测与 Kokoro 中文自然人声（下载包约 292 MB），装完后长按语音条和全屏语音通话全部离线秒开，不依赖 Google 服务。"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
                if (state.voiceDownloadBusy) {
                    LinearProgressIndicator(
                        progress = { state.voiceDownloadProgress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp)),
                    )
                    Text(
                        text = state.voiceDownloadLabel.ifBlank { "准备下载…" },
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.secondary,
                    )
                }
                if (state.voiceDownloadError.isNotBlank()) {
                    Text(
                        text = state.voiceDownloadError,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.error,
                    )
                }
            }
        },
        confirmButton = {
            if (state.voiceDownloadBusy) {
                OutlinedButton(onClick = { state.cancelVoicePackDownload() }) {
                    Text("取消下载")
                }
            } else if (state.voicePackInstalled) {
                OutlinedButton(onClick = {
                    state.deleteLocalVoicePack()
                    onDismiss()
                }) {
                    Text("清理模型缓存", color = scheme.error)
                }
            } else {
                Button(onClick = { state.startVoicePackDownload() }) {
                    Text(if (state.voiceDownloadError.isNotBlank()) "重试下载" else "立即下载")
                }
            }
        },
        dismissButton = {
            if (!state.voiceDownloadBusy) {
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
        },
    )
}

@Composable
private fun LiveWaveformBars(
    amplitude: Float,
    barColor: Color,
    barCount: Int,
    modifier: Modifier = Modifier,
) {
    val infinite = rememberInfiniteTransition(label = "wave-bars")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wave-phase",
    )
    val smoothAmp by animateFloatAsState(
        targetValue = amplitude.coerceIn(0.05f, 1f),
        animationSpec = tween(75),
        label = "wave-amp",
    )

    Canvas(modifier = modifier) {
        val gap = 4.dp.toPx()
        val barWidth = ((size.width - gap * (barCount - 1)) / barCount).coerceAtLeast(3.dp.toPx())
        val totalW = barCount * barWidth + (barCount - 1) * gap
        val startX = (size.width - totalW) / 2f
        val mid = (barCount - 1) / 2f

        for (i in 0 until barCount) {
            val dist = kotlin.math.abs(i - mid) / mid.coerceAtLeast(1f)
            val envelope = 1f - dist * 0.55f
            val wave = ((sin(phase + i * 0.55f) + 1f) / 2f)
            val ratio = (0.18f + (0.28f + 0.72f * wave) * smoothAmp * envelope).coerceIn(0.14f, 1f)
            val barH = size.height * ratio
            val x = startX + i * (barWidth + gap)
            val y = (size.height - barH) / 2f
            drawRoundRect(
                color = barColor.copy(alpha = 0.65f + 0.35f * envelope),
                topLeft = Offset(x, y),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}
