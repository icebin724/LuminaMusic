package com.lumina.music.ui.screens

import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.palette.graphics.Palette
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.lumina.music.data.lyrics.LrcParser
import com.lumina.music.data.model.AudioQuality
import com.lumina.music.data.model.MusicTrack
import com.lumina.music.data.model.PlayMode
import com.lumina.music.player.PlaybackUiState
import com.lumina.music.ui.components.AlbumCoverImage
import com.lumina.music.ui.components.LiquidGlassOrb
import com.lumina.music.ui.components.LiquidGlassSurface
import com.lumina.music.ui.components.blockTouchThrough
import com.lumina.music.ui.components.formatDuration
import com.lumina.music.ui.components.liquidSpringClick
import com.lumina.music.ui.theme.LocalLuminaColors
import com.lumina.music.ui.theme.LuminaPalette
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlayerOverlay(
    playback: PlaybackUiState,
    isFavorite: Boolean,
    darkGlassMode: Boolean,
    showFullLyrics: Boolean,
    showCommentsButton: Boolean,
    preferredQuality: AudioQuality,
    onToggleDarkGlass: () -> Unit,
    onClose: () -> Unit,
    onOpenFullLyrics: () -> Unit,
    onCloseFullLyrics: () -> Unit,
    onOpenComments: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onCyclePlayMode: () -> Unit,
    onToggleFavorite: (MusicTrack) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenPlaylistPicker: (MusicTrack) -> Unit,
    onOpenSettings: () -> Unit,
    onCycleQuality: () -> Unit,
    onDismissBanner: () -> Unit,
) {
    val track = playback.currentTrack
    val context = LocalContext.current
    val playerHazeState = remember { HazeState() }

    var ambientTint by remember { mutableStateOf(Color(0xFF9EA4B0)) }
    LaunchedEffect(track?.coverUrl) {
        val url = track?.coverUrl.orEmpty()
        if (url.isBlank()) {
            ambientTint = Color(0xFF9EA4B0)
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val loader = ImageLoader(context)
                val req = ImageRequest.Builder(context)
                    .data(url)
                    .allowHardware(false)
                    .size(120)
                    .build()
                val result = loader.execute(req) as? SuccessResult
                val bmp = (result?.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
                val palette = Palette.from(bmp).generate()
                val rgb = palette.mutedSwatch?.rgb
                    ?: palette.dominantSwatch?.rgb
                    ?: palette.lightMutedSwatch?.rgb
                rgb?.let { Color(it) }
            }.getOrNull()
        }
        if (extracted != null) ambientTint = extracted
    }

    val primaryText = if (darkGlassMode) Color.White else Color(0xFF141518)
    val secondaryText = if (darkGlassMode) Color.White.copy(alpha = 0.62f) else Color(0xFF6E737D)

    val bgBrush = if (darkGlassMode) {
        Brush.verticalGradient(
            0f to ambientTint.copy(alpha = 0.34f).compositeOverSafe(LuminaPalette.DarkCanvas),
            0.48f to LuminaPalette.DarkCanvas,
            1f to Color(0xFF07080A),
        )
    } else {
        Brush.verticalGradient(
            0f to ambientTint.copy(alpha = 0.11f).compositeOverSafe(Color(0xFFFAFBFD)),
            0.48f to Color(0xFFF6F7FA),
            1f to Color(0xFFF3F5F8),
        )
    }

    val activeLyricIndex = remember(playback.lyrics, playback.positionMs) {
        LrcParser.findActiveIndex(playback.lyrics, playback.positionMs)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .blockTouchThrough(),
    ) {
        // Sibling haze source layer: strictly behind controls so hazeEffect never self-references its children
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bgBrush)
                .hazeSource(state = playerHazeState),
        )

        AnimatedContent(
            targetState = showFullLyrics,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "playerModeSwitch",
            modifier = Modifier.fillMaxSize(),
        ) { lyricsMode ->
            if (!lyricsMode) {
                MainNowPlayingContent(
                    playback = playback,
                    track = track,
                    isFavorite = isFavorite,
                    darkGlassMode = darkGlassMode,
                    showCommentsButton = showCommentsButton,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    activeLyricIndex = activeLyricIndex,
                    preferredQuality = preferredQuality,
                    hazeState = playerHazeState,
                    onToggleDarkGlass = onToggleDarkGlass,
                    onClose = onClose,
                    onOpenFullLyrics = onOpenFullLyrics,
                    onOpenComments = onOpenComments,
                    onOpenSleepTimer = onOpenSleepTimer,
                    onTogglePlayPause = onTogglePlayPause,
                    onSeekTo = onSeekTo,
                    onSkipPrevious = onSkipPrevious,
                    onSkipNext = onSkipNext,
                    onCyclePlayMode = onCyclePlayMode,
                    onToggleFavorite = onToggleFavorite,
                    onOpenQueue = onOpenQueue,
                    onOpenPlaylistPicker = onOpenPlaylistPicker,
                    onOpenSettings = onOpenSettings,
                    onCycleQuality = onCycleQuality,
                    onDismissBanner = onDismissBanner,
                )
            } else {
                FullScreenLyricsContent(
                    playback = playback,
                    track = track,
                    isFavorite = isFavorite,
                    darkGlassMode = darkGlassMode,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    activeLyricIndex = activeLyricIndex,
                    hazeState = playerHazeState,
                    onClose = onCloseFullLyrics,
                    onToggleDarkGlass = onToggleDarkGlass,
                    onTogglePlayPause = onTogglePlayPause,
                    onSkipNext = onSkipNext,
                    onSeekTo = onSeekTo,
                    onToggleFavorite = onToggleFavorite,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MainNowPlayingContent(
    playback: PlaybackUiState,
    track: MusicTrack?,
    isFavorite: Boolean,
    darkGlassMode: Boolean,
    showCommentsButton: Boolean,
    primaryText: Color,
    secondaryText: Color,
    activeLyricIndex: Int,
    preferredQuality: AudioQuality,
    hazeState: HazeState,
    onToggleDarkGlass: () -> Unit,
    onClose: () -> Unit,
    onOpenFullLyrics: () -> Unit,
    onOpenComments: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onCyclePlayMode: () -> Unit,
    onToggleFavorite: (MusicTrack) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenPlaylistPicker: (MusicTrack) -> Unit,
    onOpenSettings: () -> Unit,
    onCycleQuality: () -> Unit,
    onDismissBanner: () -> Unit,
) {
    val colors = LocalLuminaColors.current
    val coverScale by animateFloatAsState(
        targetValue = if (playback.isPlaying) 1f else 0.91f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "coverBounce",
    )

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }
    val durationMs = playback.durationMs.coerceAtLeast(1L)
    val currentSliderFraction = if (isScrubbing) {
        scrubValue
    } else {
        (playback.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .blockTouchThrough()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            LiquidGlassOrb(
                onClick = onClose,
                hazeState = hazeState,
                size = 42.dp,
                darkModeOverride = darkGlassMode,
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "收起播放器",
                    tint = primaryText,
                    modifier = Modifier.size(24.dp),
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                LiquidGlassSurface(
                    modifier = Modifier
                        .height(34.dp)
                        .liquidSpringClick(onClick = onOpenSettings),
                    hazeState = hazeState,
                    shape = RoundedCornerShape(17.dp),
                    darkModeOverride = darkGlassMode,
                    elevation = 6.dp,
                ) {
                    Text(
                        text = playback.activeSourceLabel,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 14.dp),
                    )
                }
            }

            LiquidGlassOrb(
                onClick = onToggleDarkGlass,
                hazeState = hazeState,
                size = 42.dp,
                darkModeOverride = darkGlassMode,
            ) {
                Icon(
                    imageVector = if (darkGlassMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = "切换播放页浅色/暗色模式",
                    tint = primaryText,
                    modifier = Modifier.size(19.dp),
                )
            }
        }

        if (!playback.statusBanner.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (darkGlassMode) Color.White.copy(alpha = 0.12f) else colors.accentSoft)
                    .liquidSpringClick(onClick = onDismissBanner)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = playback.statusBanner,
                    fontSize = 12.sp,
                    color = if (darkGlassMode) Color.White else colors.accent,
                    maxLines = 2,
                )
            }
        }

        Spacer(Modifier.weight(0.6f))

        Box(
            modifier = Modifier
                .fillMaxWidth(0.82f)
                .aspectRatio(1f)
                .graphicsLayer {
                    scaleX = coverScale
                    scaleY = coverScale
                }
                .shadow(
                    elevation = if (playback.isPlaying) 28.dp else 12.dp,
                    shape = RoundedCornerShape(28.dp),
                    ambientColor = if (darkGlassMode) Color.Black else Color(0x33141518),
                    spotColor = if (darkGlassMode) Color.Black else Color(0x2A141518),
                )
                .liquidSpringClick(pressedScale = 0.97f, onClick = onOpenFullLyrics),
        ) {
            AlbumCoverImage(
                url = track?.coverUrl.orEmpty(),
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 28.dp,
                placeholderBg = if (darkGlassMode) Color(0xFF1D1F26) else Color(0xFFEDF0F4),
            )
        }

        Spacer(Modifier.height(22.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(78.dp)
                .liquidSpringClick(pressedScale = 0.99f, onClick = onOpenFullLyrics),
            verticalArrangement = Arrangement.Center,
        ) {
            val lyrics = playback.lyrics
            if (lyrics.isEmpty()) {
                Text(
                    text = if (playback.isLoadingLyrics) "正在加载同步歌词..." else "轻触封面进入沉浸歌词",
                    fontSize = 15.sp,
                    color = secondaryText,
                    fontWeight = FontWeight.Medium,
                )
            } else {
                val curr = lyrics.getOrNull(activeLyricIndex)
                val next = lyrics.getOrNull(activeLyricIndex + 1)
                Text(
                    text = curr?.text.orEmpty(),
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 25.sp,
                )
                val subLine = curr?.translation?.takeIf { it.isNotBlank() } ?: next?.text.orEmpty()
                if (subLine.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = subLine,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = secondaryText.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(Modifier.weight(0.5f))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track?.title ?: "未选择歌曲",
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    color = primaryText,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(),
                )
                Spacer(Modifier.height(5.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = track?.artist ?: "浅音",
                        fontSize = 14.sp,
                        color = secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (darkGlassMode) Color.White.copy(alpha = 0.14f) else Color(0xFFEDF0F4)
                            )
                            .liquidSpringClick(onClick = onCycleQuality)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = playback.activeQualityBadge.ifBlank { preferredQuality.badge },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (darkGlassMode) Color.White.copy(alpha = 0.85f) else Color(0xFF6E737D),
                        )
                    }
                }
            }

            Spacer(Modifier.width(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .liquidSpringClick(pressedScale = 0.85f) {
                            track?.let(onToggleFavorite)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "喜欢",
                        tint = if (isFavorite) LuminaPalette.Accent else primaryText,
                        modifier = Modifier.size(23.dp),
                    )
                }
                if (showCommentsButton) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .liquidSpringClick(pressedScale = 0.85f, onClick = onOpenComments),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChatBubbleOutline,
                            contentDescription = "歌曲评论",
                            tint = primaryText,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .liquidSpringClick(pressedScale = 0.85f) {
                            track?.let(onOpenPlaylistPicker)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        contentDescription = "加入歌单",
                        tint = primaryText,
                        modifier = Modifier.size(23.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Slider(
            value = currentSliderFraction,
            onValueChange = {
                isScrubbing = true
                scrubValue = it
            },
            onValueChangeFinished = {
                isScrubbing = false
                onSeekTo((scrubValue * durationMs).toLong())
            },
            colors = SliderDefaults.colors(
                thumbColor = primaryText,
                activeTrackColor = primaryText,
                inactiveTrackColor = if (darkGlassMode) Color.White.copy(alpha = 0.18f) else Color(0xFFE7EAF0),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val displayPos = if (isScrubbing) (scrubValue * durationMs).toLong() else playback.positionMs
            Text(text = formatDuration(displayPos), fontSize = 11.5.sp, color = secondaryText)
            Text(text = formatDuration(playback.durationMs), fontSize = 11.5.sp, color = secondaryText)
        }

        Spacer(Modifier.height(18.dp))

        // Light Liquid Glass transport contour: mirrors dark mode's curved specular rim & glossy depth in porcelain crystal
        val lightControlBorder = remember {
            Brush.linearGradient(
                colors = listOf(
                    Color(0xF0D2D9E5),
                    Color(0xD0C3CCD9),
                    Color(0xEEB4BFCF),
                ),
                start = Offset.Zero,
                end = Offset.Infinite,
            )
        }
        val controlLightBorder = if (darkGlassMode) null else lightControlBorder
        val controlBorderWidth = if (darkGlassMode) 1.dp else 1.15.dp

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            LiquidGlassOrb(
                onClick = onSkipPrevious,
                hazeState = hazeState,
                size = 58.dp,
                darkModeOverride = darkGlassMode,
                elevation = if (darkGlassMode) 10.dp else 5.dp,
                borderWidth = controlBorderWidth,
                borderBrushOverride = controlLightBorder,
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = "上一首",
                    tint = primaryText,
                    modifier = Modifier.size(28.dp),
                )
            }

            LiquidGlassSurface(
                modifier = Modifier
                    .width(136.dp)
                    .height(62.dp)
                    .liquidSpringClick(pressedScale = 0.92f, onClick = onTogglePlayPause),
                hazeState = hazeState,
                shape = RoundedCornerShape(31.dp),
                darkModeOverride = darkGlassMode,
                elevation = if (darkGlassMode) 14.dp else 6.dp,
                borderWidth = controlBorderWidth,
                borderBrushOverride = controlLightBorder,
            ) {
                if (playback.isBuffering) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.5.dp,
                        color = LuminaPalette.Accent,
                    )
                } else {
                    Icon(
                        imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playback.isPlaying) "暂停" else "播放",
                        tint = primaryText,
                        modifier = Modifier.size(34.dp),
                    )
                }
            }

            LiquidGlassOrb(
                onClick = onSkipNext,
                hazeState = hazeState,
                size = 58.dp,
                darkModeOverride = darkGlassMode,
                elevation = if (darkGlassMode) 10.dp else 5.dp,
                borderWidth = controlBorderWidth,
                borderBrushOverride = controlLightBorder,
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "下一首",
                    tint = primaryText,
                    modifier = Modifier.size(28.dp),
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        val sleepActive = playback.sleepTimerRemainingMs > 0L || playback.sleepTimerWaitingTrackEnd
        val sleepLabel = when {
            playback.sleepTimerWaitingTrackEnd -> "播完停止"
            playback.sleepTimerRemainingMs > 0L -> formatSleepCountdown(playback.sleepTimerRemainingMs)
            else -> "定时关闭"
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .liquidSpringClick(onClick = onCyclePlayMode)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = when (playback.playMode) {
                        PlayMode.SEQUENCE -> Icons.Rounded.Repeat
                        PlayMode.SHUFFLE -> Icons.Rounded.Shuffle
                        PlayMode.REPEAT_ONE -> Icons.Rounded.RepeatOne
                    },
                    contentDescription = playback.playMode.label,
                    tint = secondaryText,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(text = playback.playMode.label, fontSize = 12.sp, color = secondaryText)
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .liquidSpringClick(onClick = onOpenSleepTimer)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Alarm,
                    contentDescription = "定时关闭",
                    tint = if (sleepActive) LuminaPalette.Accent else secondaryText,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = sleepLabel,
                    fontSize = 12.sp,
                    fontWeight = if (sleepActive) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (sleepActive) LuminaPalette.Accent else secondaryText,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .liquidSpringClick(onClick = onOpenQueue)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                    contentDescription = "播放列表",
                    tint = secondaryText,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(text = "播放列表 (${playback.queue.size})", fontSize = 12.sp, color = secondaryText)
            }
        }
    }
}

@Composable
private fun FullScreenLyricsContent(
    playback: PlaybackUiState,
    track: MusicTrack?,
    isFavorite: Boolean,
    darkGlassMode: Boolean,
    primaryText: Color,
    secondaryText: Color,
    activeLyricIndex: Int,
    hazeState: HazeState,
    onClose: () -> Unit,
    onToggleDarkGlass: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleFavorite: (MusicTrack) -> Unit,
) {
    var showTranslation by remember { mutableStateOf(true) }
    var largeTextMode by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()

    LaunchedEffect(activeLyricIndex) {
        if (activeLyricIndex >= 0 && playback.lyrics.isNotEmpty() && !listState.isScrollInProgress) {
            val target = (activeLyricIndex - 2).coerceAtLeast(0)
            listState.animateScrollToItem(target)
        }
    }

    val progress = (playback.positionMs.toFloat() / playback.durationMs.coerceAtLeast(1L).toFloat())
        .coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .blockTouchThrough()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LiquidGlassOrb(
                onClick = onClose,
                hazeState = hazeState,
                size = 38.dp,
                darkModeOverride = darkGlassMode,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "退出歌词",
                    tint = primaryText,
                    modifier = Modifier.size(20.dp),
                )
            }

            LiquidGlassOrb(
                onClick = onToggleDarkGlass,
                hazeState = hazeState,
                size = 38.dp,
                darkModeOverride = darkGlassMode,
            ) {
                Icon(
                    imageVector = if (darkGlassMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = "切换播放页浅色/暗色模式",
                    tint = primaryText,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AlbumCoverImage(
                url = track?.coverUrl.orEmpty(),
                modifier = Modifier.size(46.dp),
                cornerRadius = 10.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track?.title.orEmpty(),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = track?.artist.orEmpty(),
                    fontSize = 13.sp,
                    color = secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .liquidSpringClick(pressedScale = 0.85f) {
                        track?.let(onToggleFavorite)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "喜欢",
                    tint = if (isFavorite) LuminaPalette.Accent else primaryText,
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.10f to Color.Black,
                            0.88f to Color.Black,
                            1f to Color.Transparent,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
        ) {
            if (playback.lyrics.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (playback.isLoadingLyrics) "正在获取双语歌词..." else "暂无同步歌词",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = secondaryText,
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(top = 40.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(playback.lyrics) { index, line ->
                        val isActive = index == activeLyricIndex
                        val lineAlpha by animateFloatAsState(
                            targetValue = if (isActive) 1f else 0.30f,
                            animationSpec = spring(stiffness = Spring.StiffnessLow),
                            label = "lyricAlpha",
                        )
                        val lineScale by animateFloatAsState(
                            targetValue = if (isActive) 1.0f else 0.94f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessLow,
                            ),
                            label = "lyricScale",
                        )
                        val mainSize = if (largeTextMode == 1) 27.sp else 23.sp
                        val transSize = if (largeTextMode == 1) 16.sp else 14.5.sp

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = lineScale
                                    scaleY = lineScale
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                }
                                .alpha(lineAlpha)
                                .liquidSpringClick(pressedScale = 0.98f) {
                                    onSeekTo(line.timeMs)
                                },
                        ) {
                            Text(
                                text = line.text,
                                fontSize = mainSize,
                                fontWeight = FontWeight.Bold,
                                lineHeight = (mainSize.value + 8).sp,
                                color = primaryText,
                            )
                            if (showTranslation && !line.translation.isNullOrBlank()) {
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    text = line.translation,
                                    fontSize = transSize,
                                    fontWeight = FontWeight.Medium,
                                    lineHeight = (transSize.value + 6).sp,
                                    color = if (isActive) primaryText.copy(alpha = 0.78f) else secondaryText,
                                )
                            }
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(CircleShape)
                .background(if (darkGlassMode) Color.White.copy(alpha = 0.16f) else Color(0xFFE7EAF0)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(primaryText),
            )
        }

        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            LiquidGlassSurface(
                modifier = Modifier.height(54.dp),
                hazeState = hazeState,
                shape = RoundedCornerShape(27.dp),
                darkModeOverride = darkGlassMode,
                elevation = 12.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    Icon(
                        imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = "播放/暂停",
                        tint = primaryText,
                        modifier = Modifier
                            .size(28.dp)
                            .liquidSpringClick(pressedScale = 0.85f, onClick = onTogglePlayPause),
                    )
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "下一首",
                        tint = primaryText,
                        modifier = Modifier
                            .size(28.dp)
                            .liquidSpringClick(pressedScale = 0.85f, onClick = onSkipNext),
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LyricGlassBadgeButton(
                    label = "译",
                    active = showTranslation,
                    darkMode = darkGlassMode,
                    primaryText = primaryText,
                    hazeState = hazeState,
                    onClick = { showTranslation = !showTranslation },
                )
                LyricGlassBadgeButton(
                    label = if (largeTextMode == 1) "大" else "词",
                    active = largeTextMode == 1,
                    darkMode = darkGlassMode,
                    primaryText = primaryText,
                    hazeState = hazeState,
                    onClick = { largeTextMode = (largeTextMode + 1) % 2 },
                )
            }
        }
    }
}

@Composable
private fun LyricGlassBadgeButton(
    label: String,
    active: Boolean,
    darkMode: Boolean,
    primaryText: Color,
    hazeState: HazeState,
    onClick: () -> Unit,
) {
    LiquidGlassSurface(
        modifier = Modifier
            .size(42.dp)
            .liquidSpringClick(pressedScale = 0.90f, onClick = onClick),
        hazeState = hazeState,
        shape = RoundedCornerShape(14.dp),
        darkModeOverride = darkMode,
        elevation = 8.dp,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = if (active) LuminaPalette.Accent else primaryText.copy(alpha = 0.72f),
                modifier = Modifier.align(Alignment.Center),
            )
            if (active) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(LuminaPalette.Accent),
                )
            }
        }
    }
}

private fun Color.compositeOverSafe(background: Color): Color {
    val a = this.alpha
    val inv = 1f - a
    return Color(
        red = this.red * a + background.red * inv,
        green = this.green * a + background.green * inv,
        blue = this.blue * a + background.blue * inv,
        alpha = 1f,
    )
}
