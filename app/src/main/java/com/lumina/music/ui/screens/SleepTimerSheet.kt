package com.lumina.music.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumina.music.ui.components.liquidSpringClick
import kotlin.math.roundToInt

private const val MAX_SLEEP_MINUTES = 120

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepTimerBottomSheet(
    remainingMs: Long,
    finishCurrentTrack: Boolean,
    waitingTrackEnd: Boolean,
    darkGlassMode: Boolean,
    onDismiss: () -> Unit,
    onSetMinutes: (Int) -> Unit,
    onToggleFinishCurrentTrack: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current

    val sheetBg = if (darkGlassMode) Color(0xFF15171F) else Color(0xFFF6F7F9)
    val trackBg = if (darkGlassMode) Color(0xFF2B3040) else Color(0xFFE3E5EA)
    val fillBlack = if (darkGlassMode) Color(0xFF07080C) else Color(0xFF141518)
    val inkPrimary = if (darkGlassMode) Color(0xFFF4F6FA) else Color(0xFF141518)
    val inkSecondary = if (darkGlassMode) Color(0xFF9DA3B2) else Color(0xFF5D626C)
    val inkMuted = if (darkGlassMode) Color(0xFF7B8294) else Color(0xFF9EA4B0)

    var isDragging by remember { mutableStateOf(false) }
    var dragMinutes by remember { mutableIntStateOf(0) }
    var barWidthPx by remember { mutableFloatStateOf(1f) }
    var lastHapticBucket by remember { mutableIntStateOf(-1) }

    val activeFraction = if (isDragging) {
        (dragMinutes.toFloat() / MAX_SLEEP_MINUTES.toFloat()).coerceIn(0f, 1f)
    } else {
        (remainingMs.toFloat() / (MAX_SLEEP_MINUTES * 60_000f)).coerceIn(0f, 1f)
    }

    val displayTimeText = when {
        isDragging -> formatSleepCountdown(dragMinutes * 60_000L)
        waitingTrackEnd -> "播完停止"
        remainingMs > 0L -> formatSleepCountdown(remainingMs)
        else -> "00:00"
    }

    fun xToMinutes(x: Float): Int {
        val ratio = (x / barWidthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
        return (ratio * MAX_SLEEP_MINUTES).roundToInt().coerceIn(0, MAX_SLEEP_MINUTES)
    }

    fun triggerMinuteHaptic(min: Int) {
        val bucket = if (min == 0 || min == MAX_SLEEP_MINUTES) min else (min / 15) * 15
        if (bucket != lastHapticBucket) {
            lastHapticBucket = bucket
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBg,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
        ) {
            Text(
                text = "定时关闭",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = inkPrimary,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )

            Spacer(Modifier.height(22.dp))

            // Draggable 0..120 min Ruler Bar (Black fill with pixel-split inverted text & ruler ticks)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(86.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(trackBg)
                    .onSizeChanged { barWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val picked = xToMinutes(offset.x)
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSetMinutes(picked)
                        }
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                isDragging = true
                                val m = xToMinutes(offset.x)
                                dragMinutes = m
                                triggerMinuteHaptic(m)
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                val m = xToMinutes(change.position.x)
                                dragMinutes = m
                                triggerMinuteHaptic(m)
                            },
                            onDragEnd = {
                                val finalMinutes = dragMinutes
                                isDragging = false
                                onSetMinutes(finalMinutes)
                            },
                            onDragCancel = {
                                isDragging = false
                            },
                        )
                    },
            ) {
                // Filled black region + crisp bottom scale ticks
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val fillW = size.width * activeFraction
                    if (fillW > 0f) {
                        drawRect(
                            color = fillBlack,
                            topLeft = Offset.Zero,
                            size = Size(fillW, size.height),
                        )
                        // Subtle crisp highlight hairline along the black edge in dark mode so contrast stays unmistakable
                        if (darkGlassMode && fillW < size.width) {
                            drawLine(
                                color = Color.White.copy(alpha = 0.28f),
                                start = Offset(fillW, 0f),
                                end = Offset(fillW, size.height),
                                strokeWidth = 1.5.dp.toPx(),
                            )
                        }
                    }

                    // Bottom ruler ticks: 8 segments of 15 min = 120 min (7 major ticks + 3 minor dots per segment)
                    val totalSubSteps = 32 // 8 segments * 4 sub-steps
                    val majorHeight = 11.dp.toPx()
                    val majorStroke = 2.dp.toPx()
                    val minorRadius = 1.3.dp.toPx()
                    val bottomY = size.height

                    for (i in 1 until totalSubSteps) {
                        val x = size.width * (i.toFloat() / totalSubSteps.toFloat())
                        val insideFill = x <= fillW
                        val isMajor = i % 4 == 0
                        if (isMajor) {
                            val tickColor = if (insideFill) {
                                Color.White.copy(alpha = 0.48f)
                            } else {
                                inkMuted.copy(alpha = 0.72f)
                            }
                            drawLine(
                                color = tickColor,
                                start = Offset(x, bottomY - majorHeight),
                                end = Offset(x, bottomY - 1.dp.toPx()),
                                strokeWidth = majorStroke,
                                cap = StrokeCap.Round,
                            )
                        } else {
                            val dotColor = if (insideFill) {
                                Color.White.copy(alpha = 0.26f)
                            } else {
                                inkMuted.copy(alpha = 0.42f)
                            }
                            drawCircle(
                                color = dotColor,
                                radius = minorRadius,
                                center = Offset(x, bottomY - 4.5.dp.toPx()),
                            )
                        }
                    }
                }

                // Base text layer (for uncovered grey area)
                SleepBarOverlayLabels(
                    displayTime = displayTimeText,
                    textColor = inkPrimary,
                    modifier = Modifier.fillMaxSize(),
                )

                // Inverted white text layer clipped strictly to the black filled width
                if (activeFraction > 0f) {
                    SleepBarOverlayLabels(
                        displayTime = displayTimeText,
                        textColor = Color.White,
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithContent {
                                clipRect(right = size.width * activeFraction) {
                                    this@drawWithContent.drawContent()
                                }
                            },
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("0分", fontSize = 11.sp, color = inkMuted)
                Text("30分", fontSize = 11.sp, color = inkMuted)
                Text("60分", fontSize = 11.sp, color = inkMuted)
                Text("90分", fontSize = 11.sp, color = inkMuted)
                Text("120分", fontSize = 11.sp, color = inkMuted)
            }

            Spacer(Modifier.height(18.dp))

            // Bottom option row matching reference image: "播完整首歌再停止" + optional quick cancel
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 26.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .liquidSpringClick(pressedScale = 0.96f, onClick = onToggleFinishCurrentTrack)
                        .padding(vertical = 6.dp, horizontal = 2.dp),
                ) {
                    Icon(
                        imageVector = if (finishCurrentTrack) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = "播完整首歌再停止",
                        tint = if (finishCurrentTrack) inkPrimary else inkMuted,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text = "播完整首歌再停止",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = inkSecondary,
                    )
                }

                if (remainingMs > 0L || waitingTrackEnd) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(trackBg)
                            .liquidSpringClick(pressedScale = 0.94f) {
                                onSetMinutes(0)
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "关闭定时",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = inkPrimary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SleepBarOverlayLabels(
    displayTime: String,
    textColor: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .padding(horizontal = 18.dp)
            .padding(bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "右滑设置关闭时间",
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = textColor,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Alarm,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = displayTime,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = textColor,
            )
        }
    }
}

fun formatSleepCountdown(remainingMs: Long): String {
    if (remainingMs <= 0L) return "00:00"
    val totalSec = ((remainingMs + 999L) / 1000L).coerceAtMost(MAX_SLEEP_MINUTES * 60L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "${min.toString().padStart(2, '0')}:${sec.toString().padStart(2, '0')}"
}
