package com.lumina.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumina.music.data.model.ActiveSourceMode
import com.lumina.music.data.model.AudioQuality
import com.lumina.music.data.model.HomeFeedSource
import com.lumina.music.data.model.LxHealthResult
import com.lumina.music.data.model.LxSourceConfig
import com.lumina.music.data.model.MusicPlatform
import com.lumina.music.data.model.MusicPlaylist
import com.lumina.music.data.model.MusicTrack
import com.lumina.music.data.model.NeteaseAccountInfo
import com.lumina.music.data.model.ThemeMode
import com.lumina.music.ui.SearchUiState
import com.lumina.music.ui.components.AlbumCoverImage
import com.lumina.music.ui.components.LiquidGlassOrb
import com.lumina.music.ui.components.LiquidGlassSurface
import com.lumina.music.ui.components.blockTouchThrough
import com.lumina.music.ui.components.liquidSpringClick
import com.lumina.music.ui.components.luminaCardSurface
import com.lumina.music.ui.theme.LocalLuminaColors

// ===================================== SEARCH SCREEN =====================================

private val FALLBACK_HOT_KEYWORDS = listOf(
    "周杰伦",
    "陈奕迅",
    "林俊杰",
    "邓紫棋",
    "薛之谦",
    "陶喆",
    "YOASOBI",
    "米津玄師",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    state: SearchUiState,
    activeSourceMode: ActiveSourceMode,
    searchHistory: List<String>,
    favoriteIds: Set<String>,
    currentTrackId: String?,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSubmit: (String?) -> Unit,
    onPlatformSelect: (MusicPlatform?) -> Unit,
    onClearHistory: () -> Unit,
    onRefreshHotKeywords: () -> Unit,
    onPlayTrack: (MusicTrack, List<MusicTrack>) -> Unit,
    onToggleFavorite: (MusicTrack) -> Unit,
    onOpenPlaylistPicker: (MusicTrack) -> Unit,
) {
    val colors = LocalLuminaColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .blockTouchThrough()
            .background(colors.canvas)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LiquidGlassOrb(onClick = onBack, size = 44.dp) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = colors.inkPrimary,
                    modifier = Modifier.size(21.dp),
                )
            }

            LiquidGlassSurface(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
                shape = RoundedCornerShape(22.dp),
                elevation = 8.dp,
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = colors.inkSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (state.query.isEmpty()) {
                            Text(
                                text = "搜索歌名、歌手或专辑",
                                fontSize = 14.5.sp,
                                color = colors.inkTertiary,
                            )
                        }
                        BasicTextField(
                            value = state.query,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            textStyle = TextStyle(
                                fontSize = 14.5.sp,
                                color = colors.inkPrimary,
                                fontWeight = FontWeight.Medium,
                            ),
                            cursorBrush = SolidColor(colors.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { onSubmit(null) }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (state.query.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "清空",
                            tint = colors.inkTertiary,
                            modifier = Modifier
                                .size(18.dp)
                                .liquidSpringClick { onQueryChange("") },
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .height(42.dp)
                    .clip(RoundedCornerShape(21.dp))
                    .background(colors.primaryButtonBg)
                    .liquidSpringClick(pressedScale = 0.92f) { onSubmit(null) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "搜索",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primaryButtonFg,
                )
            }
        }

        val defaultLabel = "默认(${activeSourceMode.shortBadge})"
        val filterOptions: List<Pair<String, MusicPlatform?>> = listOf(
            defaultLabel to null,
            "网易云 WY" to MusicPlatform.WY,
            "QQ音乐 TX" to MusicPlatform.TX,
            "酷我 KW" to MusicPlatform.KW,
            "JOOX" to MusicPlatform.JOOX,
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 12.dp),
        ) {
            items(filterOptions) { (label, platform) ->
                val selected = state.selectedPlatform == platform
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (selected) colors.primaryButtonBg else colors.surfacePure)
                        .liquidSpringClick(pressedScale = 0.94f) { onPlatformSelect(platform) }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = label,
                        fontSize = 12.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) colors.primaryButtonFg else colors.inkSecondary,
                    )
                }
            }
        }

        if (state.isSearching) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 64.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(
                        color = colors.inkPrimary,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("正在检索曲库...", fontSize = 13.sp, color = colors.inkSecondary)
                }
            }
        } else if (!state.hasSearched || state.query.isBlank()) {
            LazyColumn(
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                if (searchHistory.isNotEmpty()) {
                    item {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "最近搜索",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.inkPrimary,
                                )
                                Text(
                                    text = "清空",
                                    fontSize = 12.5.sp,
                                    color = colors.inkSecondary,
                                    modifier = Modifier.liquidSpringClick(onClick = onClearHistory),
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                searchHistory.forEach { term ->
                                    Box(
                                        modifier = Modifier
                                            .luminaCardSurface(shape = RoundedCornerShape(16.dp), elevation = 3.dp)
                                            .liquidSpringClick { onSubmit(term) }
                                            .padding(horizontal = 13.dp, vertical = 7.dp),
                                    ) {
                                        Text(
                                            text = term,
                                            fontSize = 13.sp,
                                            color = colors.inkPrimary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "热门探索",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.inkPrimary,
                                )
                                Text(
                                    text = "实时热搜",
                                    fontSize = 11.5.sp,
                                    color = colors.inkTertiary,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(colors.surfacePure)
                                    .liquidSpringClick(
                                        pressedScale = 0.88f,
                                        enabled = !state.isLoadingHotKeywords,
                                        onClick = onRefreshHotKeywords,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (state.isLoadingHotKeywords) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                        color = colors.accent,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "刷新实时热搜",
                                        tint = colors.inkSecondary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        val displayedHot = state.hotKeywords.ifEmpty { FALLBACK_HOT_KEYWORDS }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            displayedHot.forEachIndexed { idx, term ->
                                Row(
                                    modifier = Modifier
                                        .luminaCardSurface(shape = RoundedCornerShape(16.dp), elevation = 3.dp)
                                        .liquidSpringClick { onSubmit(term) }
                                        .padding(horizontal = 13.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    if (state.hotKeywords.isNotEmpty() && idx < 3) {
                                        Text(
                                            text = "${idx + 1}",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.accent,
                                        )
                                    }
                                    Text(
                                        text = term,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.inkPrimary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else if (state.results.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 72.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("未找到相关歌曲，试试切换平台标签或关键词", fontSize = 14.sp, color = colors.inkSecondary)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.results, key = { it.id }) { track ->
                    TrackListRowCard(
                        track = track,
                        indexNumber = null,
                        isPlayingCurrent = track.id == currentTrackId,
                        isFavorite = track.id in favoriteIds,
                        selectionMode = false,
                        isSelected = false,
                        onClick = { onPlayTrack(track, state.results) },
                        onToggleFavorite = { onToggleFavorite(track) },
                        onAddToPlaylist = { onOpenPlaylistPicker(track) },
                    )
                }
            }
        }
    }
}

// ===================================== PLAYLIST DETAIL WITH MULTI-SELECT BATCH ACTIONS =====================================

@Composable
fun PlaylistDetailScreen(
    playlist: MusicPlaylist,
    tracks: List<MusicTrack>,
    isLoading: Boolean,
    isRefreshing: Boolean,
    isCollected: Boolean,
    favoriteIds: Set<String>,
    currentTrackId: String?,
    onBack: () -> Unit,
    onRefreshPlaylist: () -> Unit,
    onPlayAll: () -> Unit,
    onToggleCollect: () -> Unit,
    onPlayTrack: (MusicTrack) -> Unit,
    onToggleFavorite: (MusicTrack) -> Unit,
    onOpenPlaylistPicker: (MusicTrack) -> Unit,
    onBatchAddToPlaylist: (List<MusicTrack>) -> Unit,
    onBatchRemoveFromPlaylist: (Set<String>) -> Unit,
) {
    val colors = LocalLuminaColors.current
    var selectionMode by remember(playlist.id) { mutableStateOf(false) }
    var selectedIds by remember(playlist.id) { mutableStateOf(emptySet<String>()) }

    val canDeleteTracks = playlist.isUserCreated ||
        playlist.id == "virtual_favorites" ||
        playlist.id == "virtual_recents"
    val canRefreshFromNetwork = !playlist.isUserCreated && !playlist.id.startsWith("virtual_")

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .blockTouchThrough()
            .background(colors.canvas),
        contentPadding = PaddingValues(bottom = 124.dp),
    ) {
        item(key = "pl_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LiquidGlassOrb(onClick = onBack, size = 42.dp) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                            tint = colors.inkPrimary,
                            modifier = Modifier.size(21.dp),
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (canRefreshFromNetwork) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(colors.surfacePure)
                                    .liquidSpringClick(
                                        pressedScale = 0.90f,
                                        enabled = !isRefreshing && !isLoading,
                                        onClick = onRefreshPlaylist,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isRefreshing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(15.dp),
                                        strokeWidth = 2.dp,
                                        color = colors.accent,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "刷新最新歌单",
                                        tint = colors.inkSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }

                        if (tracks.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(if (selectionMode) colors.accentSoft else colors.surfacePure)
                                    .liquidSpringClick(pressedScale = 0.94f) {
                                        selectionMode = !selectionMode
                                        if (!selectionMode) selectedIds = emptySet()
                                    }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Checklist,
                                    contentDescription = null,
                                    tint = if (selectionMode) colors.accent else colors.inkPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (selectionMode) "完成" else "多选",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selectionMode) colors.accent else colors.inkPrimary,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .luminaCardSurface(shape = RoundedCornerShape(26.dp), elevation = 12.dp)
                        .padding(18.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AlbumCoverImage(
                            url = playlist.coverUrl.ifBlank { tracks.firstOrNull()?.coverUrl.orEmpty() },
                            modifier = Modifier.size(96.dp),
                            cornerRadius = 18.dp,
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = playlist.title,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.inkPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(5.dp))
                            Text(
                                text = playlist.subtitle.ifBlank { playlist.creator },
                                fontSize = 13.sp,
                                color = colors.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "共 ${tracks.size} 首",
                                fontSize = 12.sp,
                                color = colors.inkTertiary,
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    if (selectionMode) {
                        val allSelected = tracks.isNotEmpty() && selectedIds.size == tracks.size
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(colors.canvas)
                                    .liquidSpringClick {
                                        selectedIds = if (allSelected) emptySet() else tracks.map { it.id }.toSet()
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                            ) {
                                Text(
                                    text = if (allSelected) "取消全选" else "全选 (${tracks.size})",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.inkPrimary,
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        if (selectedIds.isNotEmpty()) colors.primaryButtonBg else colors.surfaceSoft
                                    )
                                    .liquidSpringClick(enabled = selectedIds.isNotEmpty()) {
                                        val picked = tracks.filter { it.id in selectedIds }
                                        onBatchAddToPlaylist(picked)
                                        selectionMode = false
                                        selectedIds = emptySet()
                                    }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "加到歌单 (${selectedIds.size})",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selectedIds.isNotEmpty()) colors.primaryButtonFg else colors.inkTertiary,
                                )
                            }

                            if (canDeleteTracks) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(
                                            if (selectedIds.isNotEmpty()) colors.accentSoft else colors.surfaceSoft
                                        )
                                        .liquidSpringClick(enabled = selectedIds.isNotEmpty()) {
                                            onBatchRemoveFromPlaylist(selectedIds)
                                            selectedIds = emptySet()
                                            selectionMode = false
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                ) {
                                    Text(
                                        text = "删除",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selectedIds.isNotEmpty()) colors.accent else colors.inkTertiary,
                                    )
                                }
                            }
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(colors.primaryButtonBg)
                                    .liquidSpringClick(pressedScale = 0.96f, onClick = onPlayAll),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = colors.primaryButtonFg,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "播放全部",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.primaryButtonFg,
                                )
                            }

                            if (!playlist.isUserCreated) {
                                Row(
                                    modifier = Modifier
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(if (isCollected) colors.accentSoft else colors.canvas)
                                        .liquidSpringClick(pressedScale = 0.96f, onClick = onToggleCollect)
                                        .padding(horizontal = 18.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        imageVector = if (isCollected) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                        contentDescription = null,
                                        tint = if (isCollected) colors.accent else colors.inkPrimary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = if (isCollected) "已收藏" else "收藏",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isCollected) colors.accent else colors.inkPrimary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (isLoading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        color = colors.inkPrimary,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        } else if (tracks.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("歌单里还没有歌曲", fontSize = 14.sp, color = colors.inkSecondary)
                }
            }
        } else {
            itemsIndexed(tracks, key = { idx, t -> "${t.id}_$idx" }) { index, track ->
                val checked = track.id in selectedIds
                Box(modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                    TrackListRowCard(
                        track = track,
                        indexNumber = index + 1,
                        isPlayingCurrent = track.id == currentTrackId,
                        isFavorite = track.id in favoriteIds,
                        selectionMode = selectionMode,
                        isSelected = checked,
                        onClick = {
                            if (selectionMode) {
                                selectedIds = if (checked) selectedIds - track.id else selectedIds + track.id
                            } else {
                                onPlayTrack(track)
                            }
                        },
                        onToggleFavorite = { onToggleFavorite(track) },
                        onAddToPlaylist = { onOpenPlaylistPicker(track) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackListRowCard(
    track: MusicTrack,
    indexNumber: Int?,
    isPlayingCurrent: Boolean,
    isFavorite: Boolean,
    selectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
) {
    val colors = LocalLuminaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .luminaCardSurface(shape = RoundedCornerShape(18.dp), elevation = 5.dp)
            .liquidSpringClick(pressedScale = 0.98f, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selectionMode) {
            Icon(
                imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (isSelected) colors.accent else colors.inkTertiary,
                modifier = Modifier
                    .padding(end = 10.dp)
                    .size(22.dp),
            )
        } else if (indexNumber != null) {
            Text(
                text = indexNumber.toString(),
                fontSize = 13.sp,
                fontWeight = if (indexNumber <= 3) FontWeight.Bold else FontWeight.Medium,
                color = if (indexNumber <= 3) colors.accent else colors.inkTertiary,
                modifier = Modifier.width(26.dp),
            )
        }
        AlbumCoverImage(
            url = track.coverUrl,
            modifier = Modifier.size(48.dp),
            cornerRadius = 11.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                fontSize = 14.5.sp,
                fontWeight = if (isPlayingCurrent) FontWeight.Bold else FontWeight.SemiBold,
                color = if (isPlayingCurrent) colors.accent else colors.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(colors.canvas)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = track.platform.badge,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.inkSecondary,
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = track.artist,
                    fontSize = 12.sp,
                    color = colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!selectionMode) {
            Icon(
                imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = "喜欢",
                tint = if (isFavorite) colors.accent else colors.inkTertiary,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .liquidSpringClick(pressedScale = 0.85f, onClick = onToggleFavorite)
                    .padding(7.dp),
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                contentDescription = "加入歌单",
                tint = colors.inkTertiary,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .liquidSpringClick(pressedScale = 0.85f, onClick = onAddToPlaylist)
                    .padding(6.dp),
            )
        }
    }
}

// ===================================== UNIFIED SETTINGS (THEME + SOURCE + ACCOUNT + LX) =====================================

@Composable
fun SettingsScreen(
    themeMode: ThemeMode,
    activeSourceMode: ActiveSourceMode,
    homeFeedSource: HomeFeedSource,
    neteaseAccount: NeteaseAccountInfo,
    isSyncingNetease: Boolean,
    config: LxSourceConfig,
    health: LxHealthResult?,
    isCheckingHealth: Boolean,
    isImporting: Boolean,
    refreshingSourceId: String?,
    lxCacheRevision: Int,
    importMessage: String?,
    cacheSummaryProvider: (String) -> String,
    onBack: () -> Unit,
    onSelectTheme: (ThemeMode) -> Unit,
    onSelectSourceMode: (ActiveSourceMode) -> Unit,
    onSelectHomeFeedSource: (HomeFeedSource) -> Unit,
    onOpenNeteaseLogin: () -> Unit,
    onSyncNetease: () -> Unit,
    onLogoutNetease: () -> Unit,
    onCheckHealth: () -> Unit,
    onSelectLxSource: (String) -> Unit,
    onRefreshLxSource: (String) -> Unit,
    onDeleteLxSource: (String) -> Unit,
    onImportUrl: (String) -> Unit,
    onRequestPickLocalScript: () -> Unit,
    onRestoreDefaultCcnet: () -> Unit,
    onToggleLxPrimary: (Boolean) -> Unit,
    onToggleSmartBackup: (Boolean) -> Unit,
    onTogglePauseOnError: (Boolean) -> Unit,
    onSelectQuality: (AudioQuality) -> Unit,
) {
    val colors = LocalLuminaColors.current
    var scriptUrlInput by remember { mutableStateOf("") }
    val activeLxSource = config.activeSource()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .blockTouchThrough()
            .background(colors.canvas),
        contentPadding = PaddingValues(bottom = 124.dp),
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LiquidGlassOrb(onClick = onBack, size = 42.dp) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = colors.inkPrimary,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(
                        text = "设置与音源中心",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.inkPrimary,
                    )
                    Text(
                        text = "全局外观、平台账号登录与洛雪音源管理",
                        fontSize = 12.sp,
                        color = colors.inkSecondary,
                    )
                }
            }
        }

        // Card 1: Global Light / Dark Liquid Glass Theme Switcher
        item {
            SettingsCard(title = "全局液态玻璃外观") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ThemeMode.entries.forEach { mode ->
                        val selected = themeMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) colors.primaryButtonBg else colors.canvas)
                                .liquidSpringClick(pressedScale = 0.95f) { onSelectTheme(mode) }
                                .padding(vertical = 11.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = mode.label,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) colors.primaryButtonFg else colors.inkPrimary,
                            )
                        }
                    }
                }
            }
        }

        // Card 2: Audio Playback & Search Source Switcher (ONLY NetEase & LX Aggregate!)
        item {
            SettingsCard(title = "主音源选择") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActiveSourceMode.entries.forEach { mode ->
                        val selected = activeSourceMode == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (selected) colors.accentSoft else colors.canvas)
                                .liquidSpringClick(pressedScale = 0.98f) { onSelectSourceMode(mode) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (selected) colors.accent else colors.inkTertiary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mode.title,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) colors.accent else colors.inkPrimary,
                                )
                                Spacer(Modifier.height(2.dp))
                                val modeDesc = if (mode == ActiveSourceMode.LX_AGGREGATE && activeLxSource != null) {
                                    "优先通过「${activeLxSource.name}」解析全平台曲库，播放页顶部会明确标注当前洛雪音源与平台"
                                } else {
                                    mode.description
                                }
                                Text(
                                    text = modeDesc,
                                    fontSize = 11.5.sp,
                                    color = colors.inkSecondary,
                                    lineHeight = 16.sp,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Card 3: Dedicated Home Recommendation Feed Platform (QQ Music always available; NetEase unlocked after login)
        item {
            SettingsCard(title = "主页推荐曲库") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HomeFeedSource.entries.forEach { feedOpt ->
                        val isLocked = feedOpt == HomeFeedSource.NETEASE && !neteaseAccount.isLoggedIn
                        val selected = !isLocked && homeFeedSource == feedOpt
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .alpha(if (isLocked) 0.62f else 1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (selected) colors.accentSoft else colors.canvas)
                                .liquidSpringClick(pressedScale = 0.98f) {
                                    onSelectHomeFeedSource(feedOpt)
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = when {
                                    isLocked -> Icons.Rounded.Lock
                                    selected -> Icons.Rounded.CheckCircle
                                    else -> Icons.Rounded.RadioButtonUnchecked
                                },
                                contentDescription = null,
                                tint = if (selected) colors.accent else colors.inkTertiary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = feedOpt.title,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) colors.accent else colors.inkPrimary,
                                    )
                                    if (isLocked) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(colors.surfaceSoft)
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                text = "需登录网易云",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.inkSecondary,
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = if (isLocked) "未登录网易云账号时默认仅使用 QQ 音乐曲库，登录下方账号后即可切换" else feedOpt.description,
                                    fontSize = 11.5.sp,
                                    color = colors.inkSecondary,
                                    lineHeight = 16.sp,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Card 3: Official NetEase Cloud Music Account Hub
        item {
            SettingsCard(title = "网易云音乐官方账号") {
                if (neteaseAccount.isLoggedIn) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AlbumCoverImage(
                            url = neteaseAccount.avatarUrl,
                            modifier = Modifier.size(48.dp),
                            cornerRadius = 24.dp,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = neteaseAccount.nickname,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.inkPrimary,
                                )
                                if (neteaseAccount.isVip) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(colors.accentSoft)
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    ) {
                                        Text(
                                            text = "VIP",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.accent,
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "已直连官方播放通道、每日推荐与云端歌单",
                                fontSize = 12.sp,
                                color = colors.inkSecondary,
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(colors.canvas)
                                .liquidSpringClick(onClick = onSyncNetease),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            if (isSyncingNetease) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp,
                                    color = colors.inkPrimary,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = null,
                                    tint = colors.inkPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "同步云端歌单",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.inkPrimary,
                            )
                        }
                        Row(
                            modifier = Modifier
                                .height(40.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(colors.accentSoft)
                                .liquidSpringClick(onClick = onLogoutNetease)
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "退出",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.accent,
                            )
                        }
                    }
                } else {
                    Text(
                        text = "登录网易云音乐后，首页将为你推送专属每日推荐30首、私人漫游 FM、同步「我喜欢的音乐」及全部自建/收藏歌单，切歌直连毫秒级响应。",
                        fontSize = 12.5.sp,
                        color = colors.inkSecondary,
                        lineHeight = 18.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(colors.primaryButtonBg)
                            .liquidSpringClick(pressedScale = 0.96f, onClick = onOpenNeteaseLogin),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "登录网易云音乐账号（网页 / 扫码 / Cookie）",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primaryButtonFg,
                        )
                    }
                }
            }
        }

        // Card 4: Audio Quality & Playback Safeguards
        item {
            SettingsCard(title = "音质与极速播放策略") {
                Text(
                    text = "优先试听音质",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.inkPrimary,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AudioQuality.entries.forEach { q ->
                        val selected = config.preferredQuality == q
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) colors.primaryButtonBg else colors.canvas)
                                .liquidSpringClick { onSelectQuality(q) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = q.label,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) colors.primaryButtonFg else colors.inkPrimary,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = colors.divider, thickness = 0.5.dp)

                SettingsToggleRow(
                    title = "启用洛雪自定义音源",
                    subtitle = "节点异常时自动熔断跳过，不再卡顿等待超时",
                    checked = config.enableLxPrimary,
                    onCheckedChange = onToggleLxPrimary,
                )
                HorizontalDivider(color = colors.divider, thickness = 0.5.dp)
                SettingsToggleRow(
                    title = "极速多源并发备用解锁",
                    subtitle = "无版权或 VIP 试听曲目自动并发竞速匹配高品可播流",
                    checked = config.enableSmartBackup,
                    onCheckedChange = onToggleSmartBackup,
                )
                HorizontalDivider(color = colors.divider, thickness = 0.5.dp)
                SettingsToggleRow(
                    title = "断流自动重连与续播",
                    subtitle = "后台或锁屏遇网络波动、链接过期时自动刷新续播，不擅自暂停",
                    checked = config.autoRecoverPlayback,
                    onCheckedChange = onTogglePauseOnError,
                )
            }
        }

        // Card 5: Multi-Source LX Music Custom Script Manager (Default CCNET-quiet + User Custom Sources)
        item {
            SettingsCard(title = "洛雪自定义音源管理") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "已配置音源 (${config.sources.size})",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.inkPrimary,
                        )
                        Text(
                            text = "轻触下方音源即可自由切换，支持导入任意 .js 脚本",
                            fontSize = 11.5.sp,
                            color = colors.inkSecondary,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.canvas)
                            .liquidSpringClick(onClick = onCheckHealth)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isCheckingHealth) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = colors.inkPrimary,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = colors.inkPrimary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "检测当前源",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.inkPrimary,
                        )
                    }
                }

                if (health != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (health.isReachable) colors.canvas else colors.accentSoft)
                            .padding(12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = if (health.isReachable) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
                            contentDescription = null,
                            tint = if (health.isReachable) colors.inkPrimary else colors.accent,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = health.statusTitle,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (health.isReachable) colors.inkPrimary else colors.accent,
                            )
                            Text(
                                text = health.detail,
                                fontSize = 11.5.sp,
                                color = colors.inkSecondary,
                                lineHeight = 16.sp,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    config.sources.forEach { src ->
                        val isSelected = src.id == config.activeSourceId
                        val isRefreshingThis = refreshingSourceId == src.id
                        val cacheLabel = remember(src.id, lxCacheRevision) { cacheSummaryProvider(src.id) }
                        val platformsText = src.supportedSources.joinToString("/") { it.uppercase() }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (isSelected) colors.accentSoft else colors.canvas)
                                .liquidSpringClick(pressedScale = 0.98f) { onSelectLxSource(src.id) }
                                .padding(horizontal = 13.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (isSelected) colors.accent else colors.inkTertiary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = src.name,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelected) colors.accent else colors.inkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (src.version.isNotBlank()) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(colors.surfaceSoft)
                                                .padding(horizontal = 5.dp, vertical = 1.dp),
                                        ) {
                                            Text(
                                                text = src.version,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.inkSecondary,
                                            )
                                        }
                                    }
                                    if (src.isBuiltInDefault) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(if (isSelected) colors.accent.copy(alpha = 0.14f) else colors.surfaceSoft)
                                                .padding(horizontal = 5.dp, vertical = 1.dp),
                                        ) {
                                            Text(
                                                text = "默认",
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) colors.accent else colors.inkSecondary,
                                            )
                                        }
                                    }
                                }
                                if (src.description.isNotBlank()) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = src.description,
                                        fontSize = 11.5.sp,
                                        color = colors.inkSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        lineHeight = 15.sp,
                                    )
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = "$cacheLabel · $platformsText",
                                    fontSize = 10.5.sp,
                                    color = colors.inkTertiary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            if (src.scriptUrl.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .liquidSpringClick(enabled = !isRefreshingThis) { onRefreshLxSource(src.id) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isRefreshingThis) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                            color = colors.inkPrimary,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Sync,
                                            contentDescription = "更新脚本",
                                            tint = colors.inkSecondary,
                                            modifier = Modifier.size(17.dp),
                                        )
                                    }
                                }
                            }

                            if (config.sources.size > 1) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .liquidSpringClick { onDeleteLxSource(src.id) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "删除音源",
                                        tint = colors.inkTertiary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = colors.divider, thickness = 0.5.dp)
                Spacer(Modifier.height(12.dp))

                Text(
                    text = "添加其他洛雪音源",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.inkPrimary,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = scriptUrlInput,
                    onValueChange = { scriptUrlInput = it },
                    placeholder = { Text("粘贴洛雪音源 .js 链接 (https://...)", fontSize = 12.sp, color = colors.inkTertiary) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.inkPrimary,
                        unfocusedBorderColor = colors.divider,
                        focusedTextColor = colors.inkPrimary,
                        unfocusedTextColor = colors.inkPrimary,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(colors.primaryButtonBg)
                            .liquidSpringClick(enabled = !isImporting && scriptUrlInput.isNotBlank()) {
                                val target = scriptUrlInput.trim()
                                if (target.isNotBlank()) {
                                    onImportUrl(target)
                                    scriptUrlInput = ""
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        if (isImporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(15.dp),
                                strokeWidth = 2.dp,
                                color = colors.primaryButtonFg,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.CloudDownload,
                                contentDescription = null,
                                tint = colors.primaryButtonFg,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isImporting) "导入中..." else "导入在线音源",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primaryButtonFg,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .height(40.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(colors.canvas)
                            .liquidSpringClick(enabled = !isImporting, onClick = onRequestPickLocalScript)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = colors.inkPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "本地 .js",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.inkPrimary,
                        )
                    }
                }
                if (!importMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(text = importMessage, fontSize = 12.sp, color = colors.accent)
                }

                if (config.sources.none { it.id == LxSourceConfig.DEFAULT_CCNET_ID }) {
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(38.dp)
                            .clip(RoundedCornerShape(19.dp))
                            .background(colors.canvas)
                            .liquidSpringClick(onClick = onRestoreDefaultCcnet),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "恢复默认 CCNET-quiet 音源",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.inkPrimary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    val colors = LocalLuminaColors.current
    Column(
        modifier = Modifier
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .fillMaxWidth()
            .luminaCardSurface(shape = RoundedCornerShape(24.dp), elevation = 8.dp)
            .padding(18.dp),
    ) {
        Text(
            text = title,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = colors.inkSecondary,
        )
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = LocalLuminaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.inkPrimary,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                color = colors.inkSecondary,
                lineHeight = 16.sp,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.primaryButtonFg,
                checkedTrackColor = colors.primaryButtonBg,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = colors.divider,
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

// ===================================== MULTI-SELECT QUEUE SHEET =====================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueBottomSheet(
    queue: List<MusicTrack>,
    currentTrackId: String?,
    onDismiss: () -> Unit,
    onSelectTrack: (MusicTrack) -> Unit,
    onRemoveAt: (Int) -> Unit,
    onBatchRemove: (Set<String>) -> Unit,
    onBatchAddToPlaylist: (List<MusicTrack>) -> Unit,
) {
    val colors = LocalLuminaColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfacePure,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "当前播放列表 (${queue.size})",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.inkPrimary,
                )
                if (queue.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selectionMode) colors.accentSoft else colors.canvas)
                            .liquidSpringClick {
                                selectionMode = !selectionMode
                                if (!selectionMode) selectedIds = emptySet()
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Checklist,
                            contentDescription = null,
                            tint = if (selectionMode) colors.accent else colors.inkPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (selectionMode) "完成" else "多选",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selectionMode) colors.accent else colors.inkPrimary,
                        )
                    }
                }
            }

            if (selectionMode && queue.isNotEmpty()) {
                val allSelected = selectedIds.size == queue.size
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.canvas)
                            .liquidSpringClick {
                                selectedIds = if (allSelected) emptySet() else queue.map { it.id }.toSet()
                            }
                            .padding(horizontal = 13.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = if (allSelected) "取消全选" else "全选",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.inkPrimary,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (selectedIds.isNotEmpty()) colors.primaryButtonBg else colors.surfaceSoft
                            )
                            .liquidSpringClick(enabled = selectedIds.isNotEmpty()) {
                                val picked = queue.filter { it.id in selectedIds }
                                onBatchAddToPlaylist(picked)
                                selectionMode = false
                                selectedIds = emptySet()
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "加到歌单 (${selectedIds.size})",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selectedIds.isNotEmpty()) colors.primaryButtonFg else colors.inkTertiary,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (selectedIds.isNotEmpty()) colors.accentSoft else colors.surfaceSoft
                            )
                            .liquidSpringClick(enabled = selectedIds.isNotEmpty()) {
                                onBatchRemove(selectedIds)
                                selectedIds = emptySet()
                                selectionMode = false
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "删除",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selectedIds.isNotEmpty()) colors.accent else colors.inkTertiary,
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            if (queue.isEmpty()) {
                Text(
                    text = "播放队列为空",
                    fontSize = 14.sp,
                    color = colors.inkSecondary,
                    modifier = Modifier.padding(vertical = 32.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.height(360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(queue, key = { idx, t -> "${t.id}_$idx" }) { idx, track ->
                        val active = track.id == currentTrackId
                        val checked = track.id in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    when {
                                        checked -> colors.accentSoft
                                        active -> colors.accentSoft
                                        else -> colors.canvas
                                    }
                                )
                                .liquidSpringClick {
                                    if (selectionMode) {
                                        selectedIds = if (checked) selectedIds - track.id else selectedIds + track.id
                                    } else {
                                        onSelectTrack(track)
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (selectionMode) {
                                Icon(
                                    imageVector = if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = if (checked) colors.accent else colors.inkTertiary,
                                    modifier = Modifier
                                        .padding(end = 10.dp)
                                        .size(20.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.title,
                                    fontSize = 14.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) colors.accent else colors.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = track.artist,
                                    fontSize = 12.sp,
                                    color = colors.inkSecondary,
                                    maxLines = 1,
                                )
                            }
                            if (!selectionMode) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "移出队列",
                                    tint = colors.inkTertiary,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .liquidSpringClick { onRemoveAt(idx) }
                                        .padding(6.dp),
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistBottomSheet(
    tracks: List<MusicTrack>,
    userPlaylists: List<MusicPlaylist>,
    onDismiss: () -> Unit,
    onSelectPlaylist: (String) -> Unit,
    onCreateNew: () -> Unit,
) {
    val colors = LocalLuminaColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfacePure,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
        ) {
            Text(
                text = if (tracks.size == 1) "收藏到自建歌单" else "批量收藏 ${tracks.size} 首歌曲",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = colors.inkPrimary,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (tracks.size == 1) {
                    "${tracks.first().title} · ${tracks.first().artist}"
                } else {
                    "已选择 ${tracks.size} 首曲目"
                },
                fontSize = 12.5.sp,
                color = colors.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(14.dp))

            if (userPlaylists.isEmpty()) {
                Text(
                    text = "还没有自建歌单，点击下方按钮立即新建",
                    fontSize = 13.sp,
                    color = colors.inkSecondary,
                    modifier = Modifier.padding(vertical = 10.dp),
                )
            } else {
                userPlaylists.forEach { pl ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.canvas)
                            .liquidSpringClick { onSelectPlaylist(pl.id) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AlbumCoverImage(
                            url = pl.coverUrl.ifBlank { pl.tracks.firstOrNull()?.coverUrl.orEmpty() },
                            modifier = Modifier.size(44.dp),
                            cornerRadius = 10.dp,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pl.title,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.inkPrimary,
                            )
                            Text(
                                text = "${pl.tracks.size}首",
                                fontSize = 12.sp,
                                color = colors.inkSecondary,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .border(1.dp, colors.divider, RoundedCornerShape(22.dp))
                    .liquidSpringClick(onClick = onCreateNew),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "+ 新建歌单",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.inkPrimary,
                )
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
fun SimpleTextInputDialog(
    title: String,
    placeholder: String,
    initialValue: String = "",
    confirmLabel: String = "确定",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val colors = LocalLuminaColors.current
    var text by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfacePure,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(text = title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = colors.inkPrimary)
        },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(placeholder, color = colors.inkTertiary) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.inkPrimary,
                    unfocusedBorderColor = colors.divider,
                    focusedTextColor = colors.inkPrimary,
                    unfocusedTextColor = colors.inkPrimary,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }) {
                Text(confirmLabel, color = colors.accent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = colors.inkSecondary)
            }
        },
    )
}
