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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumina.music.data.model.ActiveSourceMode
import com.lumina.music.data.model.FeaturedDeck
import com.lumina.music.data.model.HomeFeed
import com.lumina.music.data.model.HomeFeedSource
import com.lumina.music.data.model.MusicPlaylist
import com.lumina.music.data.model.MusicTrack
import com.lumina.music.ui.components.AlbumCoverImage
import com.lumina.music.ui.components.LiquidGlassSurface
import com.lumina.music.ui.components.formatPlayCount
import com.lumina.music.ui.components.liquidSpringClick
import com.lumina.music.ui.components.luminaCardSurface
import com.lumina.music.ui.theme.LocalLuminaColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    feed: HomeFeed,
    activeSourceMode: ActiveSourceMode,
    homeFeedSource: HomeFeedSource,
    isLoading: Boolean,
    isRefreshingQuickPicks: Boolean,
    isRefreshingCurated: Boolean,
    favoriteIds: Set<String>,
    currentTrackId: String?,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefreshAll: () -> Unit,
    onRefreshQuickPicks: () -> Unit,
    onRefreshCurated: () -> Unit,
    onPlayTrack: (MusicTrack, List<MusicTrack>) -> Unit,
    onPlayPlaylist: (MusicPlaylist) -> Unit,
    onOpenPlaylist: (MusicPlaylist) -> Unit,
    onToggleFavorite: (MusicTrack) -> Unit,
    listState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier,
) {
    val colors = LocalLuminaColors.current

    PullToRefreshBox(
        isRefreshing = isLoading && feed.isLoadedFromNetwork,
        onRefresh = onRefreshAll,
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas),
            contentPadding = PaddingValues(bottom = 116.dp),
        ) {
            // Header: "Music" + subtle active source pill + Liquid Glass Search Pill
            item(key = "header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Music",
                            fontSize = 32.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.8).sp,
                            color = colors.inkPrimary,
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surfacePure)
                                .liquidSpringClick(pressedScale = 0.92f, onClick = onOpenSettings)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            val badgeText = if (activeSourceMode == ActiveSourceMode.NETEASE && homeFeedSource == HomeFeedSource.NETEASE) {
                                activeSourceMode.shortBadge
                            } else {
                                "${activeSourceMode.shortBadge} · ${homeFeedSource.shortBadge}"
                            }
                            Text(
                                text = badgeText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.inkSecondary,
                            )
                        }
                    }

                    LiquidGlassSurface(
                        modifier = Modifier
                            .height(40.dp)
                            .width(156.dp)
                            .liquidSpringClick(pressedScale = 0.96f, onClick = onOpenSearch),
                        shape = RoundedCornerShape(20.dp),
                        elevation = 6.dp,
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "搜索",
                                tint = colors.inkSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "搜你想听",
                                fontSize = 14.sp,
                                color = colors.inkSecondary,
                            )
                        }
                    }
                }
            }

            if (isLoading && !feed.isLoadedFromNetwork) {
                item(key = "loading") {
                    HomeSkeletonLoader(homeFeedSource = homeFeedSource)
                }
            } else if (!feed.isLoadedFromNetwork) {
                item(key = "empty_network") {
                    EmptyNetworkCard(onRetry = onRefreshAll)
                }
            } else {
                // Section 1: Featured Hero Cards (Dynamic per active platform!)
                if (feed.featuredCards.isNotEmpty()) {
                    item(key = "featured_decks") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(feed.featuredCards, key = { it.id }) { deck ->
                                FeaturedDeckCard(
                                    deck = deck,
                                    onOpen = { onOpenPlaylist(deck.playlist) },
                                    onPlay = { onPlayPlaylist(deck.playlist) },
                                )
                            }
                        }
                        Spacer(Modifier.height(28.dp))
                    }
                }

                // Section 2: "一首就心动 ▶" with TRUE Network Refresh Button
                if (feed.quickPickPages.isNotEmpty()) {
                    item(key = "quick_picks_header") {
                        val allQuick = feed.quickPickPages.flatten()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.liquidSpringClick {
                                    allQuick.firstOrNull()?.let { onPlayTrack(it, allQuick) }
                                },
                            ) {
                                Text(
                                    text = "一首就心动",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.4).sp,
                                    color = colors.inkPrimary,
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "播放推荐",
                                    tint = colors.inkPrimary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .luminaCardSurface(shape = CircleShape, elevation = 4.dp)
                                    .liquidSpringClick(
                                        pressedScale = 0.88f,
                                        enabled = !isRefreshingQuickPicks,
                                        onClick = onRefreshQuickPicks,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isRefreshingQuickPicks) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = colors.accent,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "换一批新歌",
                                        tint = colors.inkSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                    }

                    item(key = "quick_picks_pager") {
                        val allQuick = feed.quickPickPages.flatten()
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            itemsIndexed(feed.quickPickPages) { _, pageTracks ->
                                QuickPickCard(
                                    tracks = pageTracks,
                                    favoriteIds = favoriteIds,
                                    currentTrackId = currentTrackId,
                                    onTrackClick = { track -> onPlayTrack(track, allQuick) },
                                    onToggleFavorite = onToggleFavorite,
                                )
                            }
                        }
                        Spacer(Modifier.height(28.dp))
                    }
                }

                // Section 3: "潮流私藏歌单" with TRUE Refresh & Category Rotation
                if (feed.curatedPlaylists.isNotEmpty()) {
                    item(key = "curated_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "潮流私藏歌单",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.4).sp,
                                    color = colors.inkPrimary,
                                )
                                if (feed.curatedCategoryLabel.isNotBlank()) {
                                    Text(
                                        text = feed.curatedCategoryLabel,
                                        fontSize = 12.sp,
                                        color = colors.inkSecondary,
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .luminaCardSurface(shape = CircleShape, elevation = 4.dp)
                                    .liquidSpringClick(
                                        pressedScale = 0.88f,
                                        enabled = !isRefreshingCurated,
                                        onClick = onRefreshCurated,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isRefreshingCurated) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = colors.accent,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "换一批歌单",
                                        tint = colors.inkSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                    }

                    item(key = "curated_row") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(feed.curatedPlaylists, key = { "${it.platform}_${it.id}" }) { pl ->
                                CuratedPlaylistCard(
                                    playlist = pl,
                                    onClick = { onOpenPlaylist(pl) },
                                )
                            }
                        }
                        Spacer(Modifier.height(28.dp))
                    }
                }

                // Section 4: Live "热门榜单" with real update frequency labels
                if (feed.topCharts.isNotEmpty()) {
                    item(key = "charts_header") {
                        Text(
                            text = "热门榜单",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.4).sp,
                            color = colors.inkPrimary,
                            modifier = Modifier.padding(horizontal = 20.dp),
                        )
                        Spacer(Modifier.height(14.dp))
                    }

                    item(key = "charts_card") {
                        Column(
                            modifier = Modifier
                                .padding(horizontal = 20.dp)
                                .fillMaxWidth()
                                .luminaCardSurface(shape = RoundedCornerShape(24.dp), elevation = 10.dp)
                                .padding(vertical = 8.dp),
                        ) {
                            feed.topCharts.forEachIndexed { idx, chart ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .liquidSpringClick(pressedScale = 0.98f) { onOpenPlaylist(chart) }
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    AlbumCoverImage(
                                        url = chart.coverUrl,
                                        modifier = Modifier.size(52.dp),
                                        cornerRadius = 12.dp,
                                    )
                                    Spacer(Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = chart.title,
                                            fontSize = 15.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.inkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = chart.subtitle.ifBlank { "官方实时更新" },
                                            fontSize = 12.sp,
                                            color = colors.inkSecondary,
                                            maxLines = 1,
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        tint = colors.inkTertiary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                if (idx < feed.topCharts.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 82.dp, end = 16.dp),
                                        thickness = 0.5.dp,
                                        color = colors.divider,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeaturedDeckCard(
    deck: FeaturedDeck,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
) {
    val colors = LocalLuminaColors.current
    Column(
        modifier = Modifier
            .width(232.dp)
            .luminaCardSurface(shape = RoundedCornerShape(26.dp), elevation = 14.dp)
            .liquidSpringClick(pressedScale = 0.97f, onClick = onOpen)
            .padding(12.dp),
    ) {
        AlbumCoverImage(
            url = deck.coverUrl,
            modifier = Modifier
                .fillMaxWidth()
                .height(208.dp),
            cornerRadius = 18.dp,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = deck.cnTitle,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = colors.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = deck.enTitle,
                fontSize = 23.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.6).sp,
                color = colors.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .width(50.dp)
                    .height(32.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.primaryButtonBg)
                    .liquidSpringClick(pressedScale = 0.90f, onClick = onPlay),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "播放",
                    tint = colors.primaryButtonFg,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun QuickPickCard(
    tracks: List<MusicTrack>,
    favoriteIds: Set<String>,
    currentTrackId: String?,
    onTrackClick: (MusicTrack) -> Unit,
    onToggleFavorite: (MusicTrack) -> Unit,
) {
    val colors = LocalLuminaColors.current
    Column(
        modifier = Modifier
            .width(316.dp)
            .luminaCardSurface(shape = RoundedCornerShape(24.dp), elevation = 10.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        tracks.forEach { track ->
            val isFav = track.id in favoriteIds
            val isCurrent = track.id == currentTrackId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidSpringClick(pressedScale = 0.98f) { onTrackClick(track) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AlbumCoverImage(
                    url = track.coverUrl,
                    modifier = Modifier.size(54.dp),
                    cornerRadius = 13.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        fontSize = 15.sp,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (isCurrent) colors.accent else colors.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = track.artist,
                        fontSize = 12.5.sp,
                        color = colors.inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .liquidSpringClick(pressedScale = 0.85f) { onToggleFavorite(track) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "喜欢",
                        tint = if (isFav) colors.accent else colors.inkTertiary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CuratedPlaylistCard(
    playlist: MusicPlaylist,
    onClick: () -> Unit,
) {
    val colors = LocalLuminaColors.current
    Column(
        modifier = Modifier
            .width(148.dp)
            .liquidSpringClick(pressedScale = 0.96f, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .size(148.dp)
                .shadow(
                    elevation = 10.dp,
                    shape = RoundedCornerShape(20.dp),
                    ambientColor = colors.glassShadow,
                    spotColor = colors.glassShadow,
                )
                .clip(RoundedCornerShape(20.dp))
                .background(colors.surfacePure),
        ) {
            AlbumCoverImage(
                url = playlist.coverUrl,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 20.dp,
            )
            val countStr = formatPlayCount(playlist.playCount)
            if (countStr.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (colors.isDark) Color(0xC012141B) else Color.White.copy(alpha = 0.86f)
                        )
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = countStr,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.inkPrimary,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = playlist.title,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            color = colors.inkPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 18.sp,
        )
    }
}

@Composable
private fun HomeSkeletonLoader(homeFeedSource: HomeFeedSource) {
    val colors = LocalLuminaColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(
            color = colors.inkPrimary,
            strokeWidth = 2.5.dp,
            modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = "正在同步「${homeFeedSource.title}」推荐与榜单...",
            fontSize = 13.5.sp,
            color = colors.inkSecondary,
        )
    }
}

@Composable
private fun EmptyNetworkCard(onRetry: () -> Unit) {
    val colors = LocalLuminaColors.current
    Column(
        modifier = Modifier
            .padding(horizontal = 20.dp, vertical = 32.dp)
            .fillMaxWidth()
            .luminaCardSurface(shape = RoundedCornerShape(24.dp))
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "暂时无法连接曲库",
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.inkPrimary,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "请检查网络连接后轻触重试，或直接前往搜索",
            fontSize = 13.sp,
            color = colors.inkSecondary,
        )
        Spacer(Modifier.height(18.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(colors.primaryButtonBg)
                .liquidSpringClick(onClick = onRetry)
                .padding(horizontal = 22.dp, vertical = 10.dp),
        ) {
            Text(
                text = "重新加载",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.primaryButtonFg,
            )
        }
    }
}
