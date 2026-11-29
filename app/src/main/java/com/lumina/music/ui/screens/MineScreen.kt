package com.lumina.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumina.music.data.model.ActiveSourceMode
import com.lumina.music.data.model.MusicPlaylist
import com.lumina.music.data.netease.NeteaseUserLibrary
import com.lumina.music.data.store.LibrarySnapshot
import com.lumina.music.ui.components.AlbumCoverImage
import com.lumina.music.ui.components.LiquidGlassOrb
import com.lumina.music.ui.components.liquidSpringClick
import com.lumina.music.ui.components.luminaCardSurface
import com.lumina.music.ui.theme.LocalLuminaColors

@Composable
fun MineScreen(
    library: LibrarySnapshot,
    neteaseLibrary: NeteaseUserLibrary,
    isSyncingNetease: Boolean,
    fallbackCoverUrl: String,
    onOpenSettings: () -> Unit,
    onOpenNeteaseLogin: () -> Unit,
    onSyncNetease: () -> Unit,
    onOpenFavorites: () -> Unit,
    onPlayFavorites: () -> Unit,
    onOpenRecents: () -> Unit,
    onPlayRecents: () -> Unit,
    onOpenPlaylist: (MusicPlaylist) -> Unit,
    onRequestCreatePlaylist: () -> Unit,
    onDeleteUserPlaylist: (String) -> Unit,
    onRequestEditProfile: () -> Unit,
    onRequestPickAvatar: () -> Unit,
    selectedPlaylistTab: Int = 0,
    onSelectPlaylistTab: (Int) -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier,
) {
    val colors = LocalLuminaColors.current
    var manageMode by remember { mutableStateOf(false) }

    val account = library.neteaseAccount
    val allCreatedPlaylists = remember(library.userPlaylists, neteaseLibrary.createdPlaylists) {
        library.userPlaylists + neteaseLibrary.createdPlaylists
    }
    val allCollectedPlaylists = remember(library.collectedPlaylists, neteaseLibrary.collectedPlaylists) {
        library.collectedPlaylists + neteaseLibrary.collectedPlaylists
    }
    val displayedPlaylists = if (selectedPlaylistTab == 0) allCreatedPlaylists else allCollectedPlaylists

    val displayNickname = if (account.isLoggedIn && library.userName == "浅音听客") {
        account.nickname
    } else {
        library.userName
    }
    // Avatar strictly follows: custom gallery photo -> logged-in NetEase avatar -> clean default avatar (never borrows song covers!)
    val avatarSource = library.customAvatarPath.ifBlank {
        if (account.isLoggedIn) account.avatarUrl else ""
    }
    val likedCount = if (account.isLoggedIn && neteaseLibrary.likedPlaylist != null) {
        neteaseLibrary.likedPlaylist.trackCount
    } else {
        library.favorites.size
    }
    // "喜欢" preserves synced NetEase liked-playlist cover (custom or latest liked) when logged in; otherwise shows latest local liked song
    val likedCover = when {
        account.isLoggedIn && neteaseLibrary.likedPlaylist != null ->
            neteaseLibrary.likedPlaylist.coverUrl.ifBlank { library.favorites.firstOrNull()?.coverUrl.orEmpty() }
        library.favorites.isNotEmpty() -> library.favorites.first().coverUrl
        else -> ""
    }
    // "最近" strictly shows the most recently played song's cover, never borrows home covers!
    val recentCover = library.recentTracks.firstOrNull()?.coverUrl.orEmpty()

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas),
        contentPadding = PaddingValues(bottom = 116.dp),
    ) {
        // Header: "Mine" + Floating Liquid Glass Settings Orb
        item(key = "mine_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Mine",
                    fontSize = 32.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.8).sp,
                    color = colors.inkPrimary,
                )

                LiquidGlassOrb(
                    onClick = onOpenSettings,
                    size = 42.dp,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "设置与音源管理",
                        tint = colors.inkPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        // Minimal Theme-Aware Profile + Local Avatar Picker + NetEase Account / Source Hub Card
        item(key = "profile_card") {
            Column(
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .fillMaxWidth()
                    .luminaCardSurface(shape = RoundedCornerShape(26.dp), elevation = 12.dp)
                    .padding(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Tappable Avatar -> Opens Local Gallery Photo Picker!
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .liquidSpringClick(pressedScale = 0.92f, onClick = onRequestPickAvatar),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(colors.surfaceSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (avatarSource.isNotBlank()) {
                                AlbumCoverImage(
                                    url = avatarSource,
                                    modifier = Modifier.fillMaxSize(),
                                    cornerRadius = 30.dp,
                                    placeholderIcon = Icons.Rounded.Person,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = "默认头像",
                                    tint = colors.inkSecondary,
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                        }
                        // Crisp mini camera badge indicating gallery upload
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(colors.primaryButtonBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CameraAlt,
                                contentDescription = "更换头像",
                                tint = colors.primaryButtonFg,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }

                    Spacer(Modifier.width(14.dp))

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .liquidSpringClick(pressedScale = 0.98f, onClick = onRequestEditProfile),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = displayNickname,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "编辑昵称",
                                tint = colors.inkTertiary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Spacer(Modifier.height(5.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.accentSoft)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = if (account.isLoggedIn) {
                                        if (account.isVip) "网易云 VIP" else "网易云已登录"
                                    } else {
                                        "${library.activeSourceMode.shortBadge} · ${library.lxConfig.preferredQuality.badge}"
                                    },
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.accent,
                                )
                            }
                            Text(
                                text = "轻触头像可更换",
                                fontSize = 11.5.sp,
                                color = colors.inkSecondary,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Sleek Account / Source Hub inner bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.canvas)
                        .liquidSpringClick(pressedScale = 0.98f) {
                            if (account.isLoggedIn) onOpenSettings() else onOpenNeteaseLogin()
                        }
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(colors.surfacePure),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (account.isLoggedIn) {
                                "网易云账号已同步 · ${account.nickname}"
                            } else {
                                "登录网易云音乐账号"
                            },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        val activeSourceDisplay = if (library.activeSourceMode == ActiveSourceMode.LX_AGGREGATE) {
                            "洛雪 · ${library.lxConfig.activeSource()?.shortDisplayName ?: "多源聚合"}"
                        } else {
                            library.activeSourceMode.title
                        }
                        Text(
                            text = if (account.isLoggedIn) {
                                "当前音源：$activeSourceDisplay · 轻触切换音源或外观"
                            } else {
                                "同步每日推荐、我喜欢的歌单，畅享丝滑直连听歌"
                            },
                            fontSize = 11.5.sp,
                            color = colors.inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = colors.inkTertiary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        // Side-by-side "喜欢" and "最近" stacked-cover cards
        item(key = "quick_library_cards") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                QuickLibraryTile(
                    title = "喜欢",
                    count = likedCount,
                    coverUrl = likedCover,
                    placeholderIcon = Icons.Rounded.Favorite,
                    placeholderTint = colors.accent.copy(alpha = 0.72f),
                    onClick = onOpenFavorites,
                    onPlay = onPlayFavorites,
                    modifier = Modifier.weight(1f),
                )
                QuickLibraryTile(
                    title = "最近",
                    count = library.recentTracks.size,
                    coverUrl = recentCover,
                    placeholderIcon = Icons.Rounded.History,
                    placeholderTint = colors.inkTertiary,
                    onClick = onOpenRecents,
                    onPlay = onPlayRecents,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(26.dp))
        }

        // Tabs: "自建歌单 N" / "收藏歌单 N" + Sync / Create "+" / Manage buttons
        item(key = "playlist_tabs") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    Text(
                        text = "自建歌单 ${allCreatedPlaylists.size}",
                        fontSize = 17.sp,
                        fontWeight = if (selectedPlaylistTab == 0) FontWeight.Bold else FontWeight.Medium,
                        color = if (selectedPlaylistTab == 0) colors.inkPrimary else colors.inkSecondary,
                        modifier = Modifier.liquidSpringClick {
                            onSelectPlaylistTab(0)
                            manageMode = false
                        },
                    )
                    Text(
                        text = "收藏歌单 ${allCollectedPlaylists.size}",
                        fontSize = 17.sp,
                        fontWeight = if (selectedPlaylistTab == 1) FontWeight.Bold else FontWeight.Medium,
                        color = if (selectedPlaylistTab == 1) colors.inkPrimary else colors.inkSecondary,
                        modifier = Modifier.liquidSpringClick {
                            onSelectPlaylistTab(1)
                            manageMode = false
                        },
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (account.isLoggedIn) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .luminaCardSurface(shape = CircleShape, elevation = 4.dp)
                                .liquidSpringClick(pressedScale = 0.88f, onClick = onSyncNetease),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isSyncingNetease) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp,
                                    color = colors.accent,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = "同步网易云歌单",
                                    tint = colors.inkSecondary,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .luminaCardSurface(shape = CircleShape, elevation = 4.dp)
                            .liquidSpringClick(pressedScale = 0.88f, onClick = onRequestCreatePlaylist),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "新建歌单",
                            tint = colors.inkPrimary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    if (selectedPlaylistTab == 0) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(if (manageMode) colors.accentSoft else colors.surfacePure)
                                .liquidSpringClick(pressedScale = 0.88f) { manageMode = !manageMode },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "管理歌单",
                                tint = if (manageMode) colors.accent else colors.inkSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        if (displayedPlaylists.isEmpty()) {
            item(key = "empty_playlists") {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .fillMaxWidth()
                        .luminaCardSurface(shape = RoundedCornerShape(22.dp))
                        .padding(vertical = 32.dp, horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = if (selectedPlaylistTab == 0) "还没有自建歌单" else "还没有收藏歌单",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.inkPrimary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (selectedPlaylistTab == 0) {
                            "点击右上角 + 创建专属歌单，或登录网易云自动同步"
                        } else {
                            "在首页收藏喜欢的歌单，或登录网易云自动同步"
                        },
                        fontSize = 12.5.sp,
                        color = colors.inkSecondary,
                    )
                }
            }
        } else {
            items(displayedPlaylists, key = { "${it.isSyncedNetease}_${it.id}" }) { playlist ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp)
                        .luminaCardSurface(shape = RoundedCornerShape(18.dp), elevation = 6.dp)
                        .liquidSpringClick(pressedScale = 0.98f) { onOpenPlaylist(playlist) }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AlbumCoverImage(
                        url = playlist.coverUrl.ifBlank {
                            playlist.tracks.firstOrNull()?.coverUrl.orEmpty()
                        },
                        modifier = Modifier.size(58.dp),
                        cornerRadius = 14.dp,
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = playlist.title,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(3.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (playlist.isSyncedNetease) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(colors.accentSoft)
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                ) {
                                    Text(
                                        text = "网易云",
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.accent,
                                    )
                                }
                            }
                            val countText = when {
                                playlist.tracks.isNotEmpty() -> "${playlist.tracks.size}首"
                                playlist.trackCount > 0 -> "${playlist.trackCount}首"
                                else -> "0首"
                            }
                            Text(
                                text = countText,
                                fontSize = 12.5.sp,
                                color = colors.inkSecondary,
                                maxLines = 1,
                            )
                        }
                    }
                    if (manageMode && playlist.isUserCreated) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .liquidSpringClick { onDeleteUserPlaylist(playlist.id) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "删除歌单",
                                tint = colors.accent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = colors.inkTertiary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickLibraryTile(
    title: String,
    count: Int,
    coverUrl: String,
    placeholderIcon: ImageVector,
    placeholderTint: Color,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLuminaColors.current
    Box(
        modifier = modifier
            .height(94.dp)
            .luminaCardSurface(shape = RoundedCornerShape(22.dp), elevation = 10.dp)
            .liquidSpringClick(pressedScale = 0.96f, onClick = onClick)
            .padding(12.dp),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .size(66.dp),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .offset(x = 5.dp)
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceSoft),
            )
            AlbumCoverImage(
                url = coverUrl,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(62.dp),
                cornerRadius = 14.dp,
                placeholderIcon = placeholderIcon,
                placeholderTint = placeholderTint,
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 2.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = colors.inkPrimary,
                modifier = Modifier.alignByBaseline(),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = count.toString(),
                fontSize = 12.5.sp,
                color = colors.inkSecondary,
                modifier = Modifier.alignByBaseline(),
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(30.dp)
                .clip(CircleShape)
                .background(colors.canvas)
                .liquidSpringClick(pressedScale = 0.86f, onClick = onPlay),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "播放$title",
                tint = colors.inkPrimary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
