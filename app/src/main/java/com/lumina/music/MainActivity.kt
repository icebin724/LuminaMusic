package com.lumina.music

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumina.music.data.model.ActiveSourceMode
import com.lumina.music.data.model.AudioQuality
import com.lumina.music.ui.AppOverlay
import com.lumina.music.ui.LuminaViewModel
import com.lumina.music.ui.components.FloatingLiquidBottomDock
import com.lumina.music.ui.components.LiquidGlassSurface
import com.lumina.music.ui.screens.AddToPlaylistBottomSheet
import com.lumina.music.ui.screens.HomeScreen
import com.lumina.music.ui.screens.MineScreen
import com.lumina.music.ui.screens.NeteaseLoginScreen
import com.lumina.music.ui.screens.PlayerOverlay
import com.lumina.music.ui.screens.PlaylistDetailScreen
import com.lumina.music.ui.screens.QueueBottomSheet
import com.lumina.music.ui.screens.SearchScreen
import com.lumina.music.ui.screens.SettingsScreen
import com.lumina.music.ui.screens.SimpleTextInputDialog
import com.lumina.music.ui.screens.SleepTimerBottomSheet
import com.lumina.music.ui.screens.SongCommentsOverlay
import com.lumina.music.ui.theme.LocalLuminaColors
import com.lumina.music.ui.theme.LuminaTheme
import com.lumina.music.ui.theme.rememberIsDarkTheme
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

class MainActivity : ComponentActivity() {
    private val viewModel: LuminaViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
            }
        }
        setContent {
            val library by viewModel.libraryState.collectAsState()
            val showPlayer by viewModel.showPlayer.collectAsState()
            val isDark = rememberIsDarkTheme(library.themeMode)
            val playerDarkMode = library.playerDarkMode ?: isDark
            val effectiveStatusBarDark = if (showPlayer) playerDarkMode else isDark

            LaunchedEffect(effectiveStatusBarDark) {
                val style = if (effectiveStatusBarDark) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            LuminaTheme(darkTheme = isDark) {
                LuminaRootScreen(
                    viewModel = viewModel,
                    playerDarkMode = playerDarkMode,
                )
            }
        }
    }
}

@Composable
private fun LuminaRootScreen(
    viewModel: LuminaViewModel,
    playerDarkMode: Boolean,
) {
    val colors = LocalLuminaColors.current
    val homeFeed by viewModel.homeFeed.collectAsState()
    val isLoadingHome by viewModel.isLoadingHome.collectAsState()
    val isRefreshingQuickPicks by viewModel.isRefreshingQuickPicks.collectAsState()
    val isRefreshingCurated by viewModel.isRefreshingCurated.collectAsState()
    val library by viewModel.libraryState.collectAsState()
    val neteaseLibrary by viewModel.neteaseUserLibrary.collectAsState()
    val isSyncingNetease by viewModel.isSyncingNeteaseLib.collectAsState()
    val playback by viewModel.playbackState.collectAsState()
    val selectedTab by viewModel.selectedTab.collectAsState()
    val overlay by viewModel.overlay.collectAsState()
    val showPlayer by viewModel.showPlayer.collectAsState()
    val showFullLyrics by viewModel.showFullLyrics.collectAsState()
    val commentsState by viewModel.commentsState.collectAsState()
    val showQueueSheet by viewModel.showQueueSheet.collectAsState()
    val showSleepTimerSheet by viewModel.showSleepTimerSheet.collectAsState()
    val pickerTracks by viewModel.tracksForPlaylistPicker.collectAsState()
    val searchState by viewModel.searchState.collectAsState()
    val lxHealth by viewModel.lxHealth.collectAsState()
    val isCheckingHealth by viewModel.isCheckingHealth.collectAsState()
    val isImportingScript by viewModel.isImportingScript.collectAsState()
    val refreshingLxSourceId by viewModel.refreshingLxSourceId.collectAsState()
    val lxCacheRevision by viewModel.lxCacheRevision.collectAsState()
    val lxImportMessage by viewModel.lxImportMessage.collectAsState()
    val qrState by viewModel.qrState.collectAsState()
    val loginBusy by viewModel.loginBusy.collectAsState()
    val loginError by viewModel.loginError.collectAsState()
    val toastMessage by viewModel.toastMessage.collectAsState()

    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var showEditProfileDialog by remember { mutableStateOf(false) }

    // Hoisted scroll states & Mine tab so returning from PlaylistDetail/Search/Settings restores exact position!
    val homeListState = rememberLazyListState()
    val mineListState = rememberLazyListState()
    var mineSelectedPlaylistTab by rememberSaveable { mutableIntStateOf(0) }

    // Native Android Photo Picker for importing local gallery avatar (no runtime storage permission required!)
    val avatarPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.importAvatarFromGallery(uri)
        }
    }

    // Native Android Document Picker for importing local `.js` LX Music custom source scripts
    val lxScriptPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importLxScriptFromLocalUri(uri)
        }
    }

    val favoriteIds = remember(library.favorites) { library.favorites.map { it.id }.toSet() }
    val rootHazeState = remember { HazeState() }

    val playbackProgress = remember(playback.positionMs, playback.durationMs) {
        if (playback.durationMs > 0L) {
            (playback.positionMs.toFloat() / playback.durationMs.toFloat()).coerceIn(0f, 1f)
        } else 0f
    }

    BackHandler(enabled = commentsState.isVisible || showPlayer || overlay !is AppOverlay.None) {
        when {
            commentsState.isVisible -> viewModel.closeComments()
            showFullLyrics -> viewModel.closeFullLyrics()
            showPlayer -> viewModel.closePlayer()
            overlay !is AppOverlay.None -> viewModel.closeOverlay()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = rootHazeState),
        ) {
            when (val currentOverlay = overlay) {
                is AppOverlay.None -> {
                    if (selectedTab == 0) {
                        HomeScreen(
                            feed = homeFeed,
                            activeSourceMode = library.activeSourceMode,
                            homeFeedSource = library.homeFeedSource,
                            isLoading = isLoadingHome,
                            isRefreshingQuickPicks = isRefreshingQuickPicks,
                            isRefreshingCurated = isRefreshingCurated,
                            favoriteIds = favoriteIds,
                            currentTrackId = playback.currentTrack?.id,
                            onOpenSearch = viewModel::openSearch,
                            onOpenSettings = viewModel::openSettings,
                            onRefreshAll = { viewModel.loadHomeFeed() },
                            onRefreshQuickPicks = viewModel::refreshQuickPicksFromNetwork,
                            onRefreshCurated = viewModel::refreshCuratedPlaylistsFromNetwork,
                            onPlayTrack = viewModel::playTrack,
                            onPlayPlaylist = { viewModel.playPlaylist(it) },
                            onOpenPlaylist = { pl -> viewModel.openPlaylist(pl, refreshFromNetwork = false) },
                            onToggleFavorite = viewModel::toggleFavorite,
                            listState = homeListState,
                        )
                    } else {
                        val fallbackCover = homeFeed.featuredCards.firstOrNull()?.coverUrl.orEmpty()
                        MineScreen(
                            library = library,
                            neteaseLibrary = neteaseLibrary,
                            isSyncingNetease = isSyncingNetease,
                            fallbackCoverUrl = fallbackCover,
                            onOpenSettings = viewModel::openSettings,
                            onOpenNeteaseLogin = viewModel::openNeteaseLogin,
                            onSyncNetease = { viewModel.syncNeteaseLibrary() },
                            onOpenFavorites = viewModel::openFavoritesPlaylist,
                            onPlayFavorites = {
                                val syncedLiked = neteaseLibrary.likedPlaylist
                                if (library.neteaseAccount.isLoggedIn && syncedLiked != null) {
                                    viewModel.playPlaylist(syncedLiked)
                                } else if (library.favorites.isNotEmpty()) {
                                    viewModel.playTrack(library.favorites.first(), library.favorites)
                                } else {
                                    viewModel.showToast("还没有喜欢的歌曲")
                                }
                            },
                            onOpenRecents = viewModel::openRecentsPlaylist,
                            onPlayRecents = {
                                val recents = library.recentTracks
                                if (recents.isNotEmpty()) viewModel.playTrack(recents.first(), recents)
                                else viewModel.showToast("还没有最近播放记录")
                            },
                            onOpenPlaylist = { pl ->
                                viewModel.openPlaylist(pl, refreshFromNetwork = !pl.isUserCreated)
                            },
                            onRequestCreatePlaylist = { showCreatePlaylistDialog = true },
                            onDeleteUserPlaylist = viewModel::deleteUserPlaylist,
                            onRequestEditProfile = { showEditProfileDialog = true },
                            onRequestPickAvatar = {
                                avatarPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            selectedPlaylistTab = mineSelectedPlaylistTab,
                            onSelectPlaylistTab = { mineSelectedPlaylistTab = it },
                            listState = mineListState,
                        )
                    }
                }

                is AppOverlay.Search -> {
                    SearchScreen(
                        state = searchState,
                        activeSourceMode = library.activeSourceMode,
                        searchHistory = library.searchHistory,
                        favoriteIds = favoriteIds,
                        currentTrackId = playback.currentTrack?.id,
                        onBack = viewModel::closeOverlay,
                        onQueryChange = viewModel::updateSearchQuery,
                        onSubmit = viewModel::submitSearch,
                        onPlatformSelect = viewModel::setSearchPlatform,
                        onClearHistory = viewModel::clearSearchHistory,
                        onRefreshHotKeywords = { viewModel.refreshHotKeywords(showFeedback = true) },
                        onPlayTrack = viewModel::playTrack,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onOpenPlaylistPicker = viewModel::openPlaylistPicker,
                    )
                }

                is AppOverlay.PlaylistDetail -> {
                    val isCollected = library.collectedPlaylists.any { it.id == currentOverlay.playlist.id }
                    PlaylistDetailScreen(
                        playlist = currentOverlay.playlist,
                        tracks = currentOverlay.tracks,
                        isLoading = currentOverlay.isLoading,
                        isRefreshing = currentOverlay.isRefreshing,
                        isCollected = isCollected,
                        favoriteIds = favoriteIds,
                        currentTrackId = playback.currentTrack?.id,
                        onBack = viewModel::closeOverlay,
                        onRefreshPlaylist = viewModel::refreshCurrentPlaylist,
                        onPlayAll = { viewModel.playPlaylist(currentOverlay.playlist) },
                        onToggleCollect = { viewModel.toggleCollectPlaylist(currentOverlay.playlist) },
                        onPlayTrack = { track -> viewModel.playTrack(track, currentOverlay.tracks) },
                        onToggleFavorite = viewModel::toggleFavorite,
                        onOpenPlaylistPicker = viewModel::openPlaylistPicker,
                        onBatchAddToPlaylist = viewModel::openPlaylistPickerBatch,
                        onBatchRemoveFromPlaylist = { ids ->
                            viewModel.removeTracksFromCurrentPlaylist(currentOverlay.playlist, ids)
                        },
                    )
                }

                is AppOverlay.Settings -> {
                    SettingsScreen(
                        themeMode = library.themeMode,
                        activeSourceMode = library.activeSourceMode,
                        homeFeedSource = library.homeFeedSource,
                        neteaseAccount = library.neteaseAccount,
                        isSyncingNetease = isSyncingNetease,
                        config = library.lxConfig,
                        health = lxHealth,
                        isCheckingHealth = isCheckingHealth,
                        isImporting = isImportingScript,
                        refreshingSourceId = refreshingLxSourceId,
                        lxCacheRevision = lxCacheRevision,
                        importMessage = lxImportMessage,
                        cacheSummaryProvider = viewModel::getLxCacheSummary,
                        onBack = viewModel::closeOverlay,
                        onSelectTheme = viewModel::setThemeMode,
                        onSelectSourceMode = viewModel::switchActiveSourceMode,
                        onSelectHomeFeedSource = viewModel::switchHomeFeedSource,
                        onOpenNeteaseLogin = viewModel::openNeteaseLogin,
                        onSyncNetease = {
                            viewModel.syncNeteaseLibrary()
                            viewModel.showToast("正在同步网易云歌单...")
                        },
                        onLogoutNetease = viewModel::logoutNetease,
                        onCheckHealth = { viewModel.checkLxHealth() },
                        onSelectLxSource = viewModel::selectLxSource,
                        onRefreshLxSource = viewModel::refreshLxSource,
                        onDeleteLxSource = viewModel::deleteLxSource,
                        onImportUrl = viewModel::importLxScriptFromUrl,
                        onRequestPickLocalScript = {
                            lxScriptPickerLauncher.launch(arrayOf("*/*"))
                        },
                        onRestoreDefaultCcnet = viewModel::restoreDefaultCcnetSource,
                        onToggleLxPrimary = { enabled ->
                            viewModel.updateLxConfig { it.copy(enableLxPrimary = enabled) }
                        },
                        onToggleSmartBackup = { enabled ->
                            viewModel.updateLxConfig { it.copy(enableSmartBackup = enabled) }
                        },
                        onTogglePauseOnError = { enabled ->
                            viewModel.updateLxConfig { it.copy(autoRecoverPlayback = enabled, pauseOnError = !enabled) }
                        },
                        onSelectQuality = { q ->
                            viewModel.updateLxConfig { it.copy(preferredQuality = q) }
                            viewModel.showToast("已切换优先音质：${q.label}")
                        },
                    )
                }

                is AppOverlay.NeteaseLogin -> {
                    NeteaseLoginScreen(
                        qrState = qrState,
                        isBusy = loginBusy,
                        errorMessage = loginError,
                        onBack = viewModel::closeOverlay,
                        onStartQr = viewModel::startNeteaseQrLogin,
                        onStopQr = viewModel::stopQrPolling,
                        onSubmitCookie = viewModel::completeNeteaseCookieLogin,
                    )
                }
            }
        }

        // Persistent Floating Liquid Glass Bottom Dock (Hidden on Player & NetEase Login WebView)
        AnimatedVisibility(
            visible = !showPlayer && overlay !is AppOverlay.NeteaseLogin,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            FloatingLiquidBottomDock(
                selectedTab = selectedTab,
                onSelectTab = viewModel::selectTab,
                currentTrack = playback.currentTrack,
                isPlaying = playback.isPlaying,
                isBuffering = playback.isBuffering,
                progress = playbackProgress,
                sourceBadge = library.activeSourceMode.shortBadge,
                hazeState = rootHazeState,
                onOpenPlayer = viewModel::openPlayer,
                onTogglePlayPause = viewModel::togglePlayPause,
            )
        }

        // Full-Screen Liquid Glass Now Playing & Bilingual Lyrics Sheet
        AnimatedVisibility(
            visible = showPlayer,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ) + fadeIn(),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
            ) + fadeOut(),
        ) {
            val currentIsFav = playback.currentTrack?.id?.let { it in favoriteIds } ?: false
            PlayerOverlay(
                playback = playback,
                isFavorite = currentIsFav,
                darkGlassMode = playerDarkMode,
                showFullLyrics = showFullLyrics,
                showCommentsButton = library.activeSourceMode == ActiveSourceMode.NETEASE,
                preferredQuality = library.lxConfig.preferredQuality,
                onToggleDarkGlass = { viewModel.togglePlayerDarkMode(playerDarkMode) },
                onClose = viewModel::closePlayer,
                onOpenFullLyrics = viewModel::openFullLyrics,
                onCloseFullLyrics = viewModel::closeFullLyrics,
                onOpenComments = viewModel::openComments,
                onOpenSleepTimer = { viewModel.setSleepTimerSheetVisible(true) },
                onTogglePlayPause = viewModel::togglePlayPause,
                onSeekTo = viewModel::seekTo,
                onSkipPrevious = viewModel::skipPrevious,
                onSkipNext = viewModel::skipNext,
                onCyclePlayMode = viewModel::cyclePlayMode,
                onToggleFavorite = viewModel::toggleFavorite,
                onOpenQueue = { viewModel.setQueueSheetVisible(true) },
                onOpenPlaylistPicker = viewModel::openPlaylistPicker,
                onOpenSettings = {
                    viewModel.closePlayer()
                    viewModel.openSettings()
                },
                onCycleQuality = {
                    val nextQ = when (library.lxConfig.preferredQuality) {
                        AudioQuality.STANDARD_128K -> AudioQuality.HIGH_320K
                        AudioQuality.HIGH_320K -> AudioQuality.LOSSLESS_FLAC
                        AudioQuality.LOSSLESS_FLAC -> AudioQuality.STANDARD_128K
                    }
                    viewModel.switchQuality(nextQ)
                    viewModel.showToast("切换音质：${nextQ.label}")
                },
                onDismissBanner = viewModel::dismissPlaybackBanner,
            )
        }

        // NetEase Song Comments Overlay (only reachable under NetEase source mode)
        AnimatedVisibility(
            visible = showPlayer && commentsState.isVisible,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ) + fadeIn(),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
            ) + fadeOut(),
        ) {
            SongCommentsOverlay(
                state = commentsState,
                isLoggedInNetease = library.neteaseAccount.isLoggedIn,
                darkGlassMode = playerDarkMode,
                onClose = viewModel::closeComments,
                onRefresh = viewModel::refreshComments,
                onLoadMore = viewModel::loadMoreComments,
                onSelectReplyTarget = viewModel::selectReplyTarget,
                onSubmitComment = viewModel::submitComment,
                onToggleLike = viewModel::toggleCommentLike,
                onOpenLogin = {
                    viewModel.closeComments()
                    viewModel.closePlayer()
                    viewModel.openNeteaseLogin()
                },
            )
        }

        // Liquid Glass Floating Toast Pill
        AnimatedVisibility(
            visible = !toastMessage.isNullOrBlank(),
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            LiquidGlassSurface(
                shape = RoundedCornerShape(20.dp),
                elevation = 10.dp,
            ) {
                Text(
                    text = toastMessage.orEmpty(),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.inkPrimary,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
                )
            }
        }
    }

    if (showSleepTimerSheet) {
        SleepTimerBottomSheet(
            remainingMs = playback.sleepTimerRemainingMs,
            finishCurrentTrack = playback.sleepTimerFinishCurrentTrack,
            waitingTrackEnd = playback.sleepTimerWaitingTrackEnd,
            darkGlassMode = playerDarkMode,
            onDismiss = { viewModel.setSleepTimerSheetVisible(false) },
            onSetMinutes = viewModel::setSleepTimerMinutes,
            onToggleFinishCurrentTrack = viewModel::toggleSleepTimerFinishCurrentTrack,
        )
    }

    if (showQueueSheet) {
        QueueBottomSheet(
            queue = playback.queue,
            currentTrackId = playback.currentTrack?.id,
            onDismiss = { viewModel.setQueueSheetVisible(false) },
            onSelectTrack = { track ->
                viewModel.playTrack(track, playback.queue)
                viewModel.setQueueSheetVisible(false)
            },
            onRemoveAt = viewModel::removeFromQueue,
            onBatchRemove = viewModel::removeTracksFromQueue,
            onBatchAddToPlaylist = { picked ->
                viewModel.setQueueSheetVisible(false)
                viewModel.openPlaylistPickerBatch(picked)
            },
        )
    }

    if (pickerTracks.isNotEmpty()) {
        AddToPlaylistBottomSheet(
            tracks = pickerTracks,
            userPlaylists = library.userPlaylists,
            onDismiss = viewModel::closePlaylistPicker,
            onSelectPlaylist = { plId -> viewModel.addPickedTracksToUserPlaylist(plId) },
            onCreateNew = {
                viewModel.closePlaylistPicker()
                showCreatePlaylistDialog = true
            },
        )
    }

    if (showCreatePlaylistDialog) {
        SimpleTextInputDialog(
            title = "新建歌单",
            placeholder = "输入歌单名称",
            confirmLabel = "创建",
            onDismiss = { showCreatePlaylistDialog = false },
            onConfirm = { name ->
                showCreatePlaylistDialog = false
                if (name.isNotBlank()) viewModel.createPlaylist(name)
            },
        )
    }

    if (showEditProfileDialog) {
        SimpleTextInputDialog(
            title = "修改昵称",
            placeholder = "输入新的昵称",
            initialValue = library.userName,
            confirmLabel = "保存",
            onDismiss = { showEditProfileDialog = false },
            onConfirm = { name ->
                showEditProfileDialog = false
                if (name.isNotBlank()) viewModel.updateUserName(name)
            },
        )
    }
}
