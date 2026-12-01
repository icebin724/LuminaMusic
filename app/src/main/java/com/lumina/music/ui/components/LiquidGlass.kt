package com.lumina.music.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumina.music.data.model.MusicTrack
import com.lumina.music.ui.theme.LocalLuminaColors
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import java.io.File

/**
 * Blocks unconsumed pointer/touch events and accessibility focus traversal on a full-screen
 * overlay or modal scrim from leaking through to sibling screens rendered underneath in a Box.
 * Uses the exact same hit-test isolation pattern as Material3 Surface so children inside the
 * overlay retain 100% normal scrolling, tapping, and text input behavior.
 */
fun Modifier.blockTouchThrough(): Modifier = this
    .semantics(mergeDescendants = false) { isTraversalGroup = true }
    .pointerInput(Unit) {}

/**
 * Tactile spring compression modifier mimicking iOS 26 Liquid Glass touch physics.
 */
fun Modifier.liquidSpringClick(
    pressedScale: Float = 0.94f,
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "liquidScale",
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = onClick,
        )
}

/**
 * Theme-aware card surface:
 * - Light mode: pure elevated white card with diffused cool porcelain shadow
 * - Dark mode: smoked obsidian card with subtle curved-glass specular rim & inner top sheen
 */
fun Modifier.luminaCardSurface(
    shape: Shape = RoundedCornerShape(24.dp),
    elevation: Dp = 10.dp,
): Modifier = composed {
    val colors = LocalLuminaColors.current
    if (colors.isDark) {
        val rimBrush = Brush.linearGradient(
            colors = listOf(
                colors.cardSpecularBorderTop,
                Color(0x0AFFFFFF),
                colors.cardSpecularBorderBottom,
            ),
            start = Offset(0f, 0f),
            end = Offset(300f, 300f),
        )
        val topSheen = Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.055f),
            0.35f to Color.Transparent,
        )
        this
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = colors.glassShadow,
                spotColor = colors.glassShadow,
            )
            .clip(shape)
            .background(colors.surfacePure)
            .drawWithContent {
                drawContent()
                drawRect(brush = topSheen)
            }
            .border(width = 0.8.dp, brush = rimBrush, shape = shape)
    } else {
        this
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = colors.glassShadow,
                spotColor = colors.glassShadow,
            )
            .clip(shape)
            .background(colors.surfacePure)
    }
}

/**
 * Core Liquid Glass Surface:
 * Automatically adapts to global Light Porcelain or Dark Obsidian Liquid Glass mode,
 * or accepts an explicit `darkModeOverride` (e.g. inside Now Playing).
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
    shape: Shape = CircleShape,
    darkModeOverride: Boolean? = null,
    blurRadius: Dp = 22.dp,
    elevation: Dp = 8.dp,
    borderWidth: Dp = 1.dp,
    borderBrushOverride: Brush? = null,
    fillColorOverride: Color? = null,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalLuminaColors.current
    val darkMode = darkModeOverride ?: colors.isDark

    val fillColor = fillColorOverride ?: if (darkMode) Color(0x9E191C26) else Color(0xB8F4F6FA)
    val lightGlassBodyBrush = remember(fillColorOverride) {
        if (fillColorOverride != null) {
            Brush.verticalGradient(
                0f to fillColorOverride,
                0.52f to Color(0xEDF1F4F9),
                1f to Color(0xF2E6ECF5),
            )
        } else {
            Brush.verticalGradient(
                0f to Color(0xF5FFFFFF),
                0.48f to Color(0xE8F1F4FA),
                1f to Color(0xEDE6ECF5),
            )
        }
    }

    // Outer specular contour rim: mirrors Dark mode's bright-mid-bounce diagonal highlight in Light crystal
    val borderBrush = borderBrushOverride ?: if (darkMode) {
        Brush.linearGradient(
            colors = listOf(
                Color(0x52FFFFFF),
                Color(0x16FFFFFF),
                Color(0x28FFFFFF),
            ),
            start = Offset.Zero,
            end = Offset.Infinite,
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                Color(0xF0DCE2EC),
                Color(0xC2C8D1E0),
                Color(0xE6B9C3D4),
            ),
            start = Offset.Zero,
            end = Offset.Infinite,
        )
    }

    // Inner diagonal luminous specular edge (creates the crisp iOS 26 curved-glass inner highlight in light mode)
    val lightInnerSpecularRim = remember {
        Brush.linearGradient(
            colors = listOf(
                Color(0xFAFFFFFF),
                Color(0x28FFFFFF),
                Color(0xB8FFFFFF),
            ),
            start = Offset.Zero,
            end = Offset.Infinite,
        )
    }

    val topSheenBrush = if (darkMode) {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.14f),
            0.42f to Color.Transparent,
        )
    } else {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.88f),
            0.36f to Color.White.copy(alpha = 0.28f),
            0.62f to Color.Transparent,
            0.88f to Color.Transparent,
            1f to Color.White.copy(alpha = 0.45f),
        )
    }

    val hazeStyle = remember(darkMode, blurRadius, fillColor) {
        HazeStyle(
            backgroundColor = if (darkMode) Color(0xFF14161C) else Color(0xFFF3F5F8),
            tint = HazeTint(fillColor),
            blurRadius = blurRadius,
            noiseFactor = 0.015f,
        )
    }

    val baseModifier = modifier
        .shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = if (darkMode) Color.Black.copy(alpha = 0.50f) else Color(0x16141518),
            spotColor = if (darkMode) Color.Black.copy(alpha = 0.40f) else Color(0x12141518),
        )
        .clip(shape)
        .then(
            if (hazeState != null) {
                Modifier
                    .hazeEffect(state = hazeState, style = hazeStyle)
                    .then(if (!darkMode) Modifier.background(lightGlassBodyBrush) else Modifier)
            } else {
                if (darkMode) Modifier.background(Color(0xCC1B1E29))
                else Modifier.background(lightGlassBodyBrush)
            }
        )
        .drawWithContent {
            drawRect(brush = topSheenBrush)
            drawContent()
        }
        .then(
            if (!darkMode) {
                Modifier
                    .border(width = borderWidth, brush = borderBrush, shape = shape)
                    .padding(borderWidth)
                    .border(width = 0.9.dp, brush = lightInnerSpecularRim, shape = shape)
            } else {
                Modifier.border(width = borderWidth, brush = borderBrush, shape = shape)
            }
        )

    Box(
        modifier = baseModifier,
        contentAlignment = contentAlignment,
        content = content,
    )
}

@Composable
fun LiquidGlassOrb(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
    size: Dp = 54.dp,
    darkModeOverride: Boolean? = null,
    elevation: Dp = 5.dp,
    borderWidth: Dp = 1.dp,
    borderBrushOverride: Brush? = null,
    fillColorOverride: Color? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    LiquidGlassSurface(
        modifier = modifier
            .size(size)
            .liquidSpringClick(pressedScale = 0.90f, onClick = onClick),
        hazeState = hazeState,
        shape = CircleShape,
        darkModeOverride = darkModeOverride,
        elevation = elevation,
        borderWidth = borderWidth,
        borderBrushOverride = borderBrushOverride,
        fillColorOverride = fillColorOverride,
        content = content,
    )
}

/**
 * Theme-aware Floating Liquid Glass Bottom Dock:
 * [ Left Glass Home Orb ]  [ Floating Glass Mini-Player Pill ]  [ Right Glass Mine Orb ]
 */
@Composable
fun FloatingLiquidBottomDock(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    currentTrack: MusicTrack?,
    isPlaying: Boolean,
    isBuffering: Boolean,
    progress: Float,
    sourceBadge: String,
    hazeState: HazeState,
    onOpenPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLuminaColors.current
    val infiniteTransition = rememberInfiniteTransition(label = "vinylSpin")
    val spinAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "spinAngle",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Left Home Orb
        LiquidGlassOrb(
            onClick = { onSelectTab(0) },
            hazeState = hazeState,
            size = 56.dp,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Rounded.Home,
                    contentDescription = "Music",
                    tint = if (selectedTab == 0) colors.inkPrimary else colors.inkSecondary,
                    modifier = Modifier.size(24.dp),
                )
                if (selectedTab == 0) {
                    Spacer(Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(colors.accent),
                    )
                }
            }
        }

        // Center Floating Liquid Glass Mini-Player Pill
        LiquidGlassSurface(
            modifier = Modifier
                .weight(1f)
                .height(56.dp)
                .liquidSpringClick(pressedScale = 0.97f, onClick = onOpenPlayer),
            hazeState = hazeState,
            shape = RoundedCornerShape(28.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Crest progress hairline along top edge of glass pill
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 24.dp)
                        .fillMaxWidth()
                        .height(2.dp)
                        .clip(CircleShape)
                        .background(colors.divider.copy(alpha = 0.65f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .height(2.dp)
                            .clip(CircleShape)
                            .background(colors.accent),
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 8.dp, end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AlbumCoverImage(
                        url = currentTrack?.coverUrl.orEmpty(),
                        modifier = Modifier
                            .size(40.dp)
                            .graphicsLayer {
                                rotationZ = if (isPlaying) spinAngle else 0f
                            }
                            .clip(CircleShape),
                        cornerRadius = 20.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = currentTrack?.title ?: "浅音 · 轻触选曲",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = currentTrack?.artist ?: "$sourceBadge 就绪",
                            fontSize = 11.sp,
                            color = colors.inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                if (colors.isDark) Color.White.copy(alpha = 0.12f)
                                else Color.White.copy(alpha = 0.65f)
                            )
                            .liquidSpringClick(pressedScale = 0.88f) {
                                if (currentTrack != null) onTogglePlayPause() else onOpenPlayer()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isBuffering) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = colors.accent,
                            )
                        } else {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "暂停" else "播放",
                                tint = colors.inkPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }

        // Right Mine Orb
        LiquidGlassOrb(
            onClick = { onSelectTab(1) },
            hazeState = hazeState,
            size = 56.dp,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = "Mine",
                    tint = if (selectedTab == 1) colors.inkPrimary else colors.inkSecondary,
                    modifier = Modifier.size(24.dp),
                )
                if (selectedTab == 1) {
                    Spacer(Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(colors.accent),
                    )
                }
            }
        }
    }
}

@Composable
fun AlbumCoverImage(
    url: String,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    placeholderBg: Color? = null,
    placeholderIcon: ImageVector = Icons.Rounded.MusicNote,
    placeholderTint: Color? = null,
) {
    val colors = LocalLuminaColors.current
    val bg = placeholderBg ?: colors.surfaceSoft
    val iconTint = placeholderTint ?: colors.inkTertiary.copy(alpha = 0.65f)
    val imageModel: Any? = remember(url) {
        when {
            url.isBlank() -> null
            url.startsWith("http://") || url.startsWith("https://") -> url
            else -> File(url.substringBefore("?"))
        }
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = placeholderIcon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(24.dp),
        )
        if (imageModel != null) {
            AsyncImage(
                model = imageModel,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

fun formatDuration(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = (ms / 1000L).toInt()
    val min = totalSec / 60
    val sec = totalSec % 60
    return "$min:${sec.toString().padStart(2, '0')}"
}

fun formatPlayCount(count: Long): String = when {
    count >= 100_000_000L -> String.format("%.1f亿", count / 100_000_000.0)
    count >= 10_000L -> String.format("%.1f万", count / 10_000.0)
    count > 0L -> count.toString()
    else -> ""
}
