package com.lumina.music.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lumina.music.LuminaApp
import com.lumina.music.data.lx.LxMusicSourceEngine
import com.lumina.music.data.model.ActiveSourceMode
import com.lumina.music.data.model.AudioQuality
import com.lumina.music.data.model.HomeFeed
import com.lumina.music.data.model.HomeFeedSource
import com.lumina.music.data.model.LxHealthResult
import com.lumina.music.data.model.LxScriptSource
import com.lumina.music.data.model.LxSourceConfig
import com.lumina.music.data.model.MusicPlatform
import com.lumina.music.data.model.MusicPlaylist
import com.lumina.music.data.model.MusicTrack
import com.lumina.music.data.model.SongComment
import com.lumina.music.data.model.ThemeMode
import com.lumina.music.data.netease.NeteaseUserLibrary
import com.lumina.music.data.netease.QrSession
import com.lumina.music.data.store.LibrarySnapshot
import com.lumina.music.player.PlaybackUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

sealed interface AppOverlay {
    data object None : AppOverlay
    data object Search : AppOverlay
    data class PlaylistDetail(
        val playlist: MusicPlaylist,
        val tracks: List<MusicTrack>,
        val isLoading: Boolean,
        val isRefreshing: Boolean = false,
    ) : AppOverlay
    data object Settings : AppOverlay
    data object NeteaseLogin : AppOverlay
}

data class CommentsUiState(
    val isVisible: Boolean = false,
    val track: MusicTrack? = null,
    val neteaseSongId: String = "",
    val total: Int = 0,
    val hotComments: List<SongComment> = emptyList(),
    val latestComments: List<SongComment> = emptyList(),
    val hasMore: Boolean = false,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isPosting: Boolean = false,
    val errorMessage: String? = null,
    val replyTarget: SongComment? = null,
    val postedSuccessSeq: Int = 0,
)

data class SearchUiState(
    val query: String = "",
    val selectedPlatform: MusicPlatform? = null,
    val results: List<MusicTrack> = emptyList(),
    val isSearching: Boolean = false,
    val hasSearched: Boolean = false,
    val hotKeywords: List<String> = emptyList(),
    val isLoadingHotKeywords: Boolean = false,
)

data class NeteaseQrUiState(
    val session: QrSession? = null,
    val statusCode: Int = 0, // 0=idle, 800=expired, 801=waiting, 802=confirming, 803=success
    val statusText: String = "",
    val scannedNickname: String = "",
    val isLoading: Boolean = false,
)

class LuminaViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as LuminaApp
    private val repository = app.repository
    private val libraryStore = app.libraryStore
    private val playerController = app.playerController

    val playbackState: StateFlow<PlaybackUiState> = playerController.state

    val libraryState: StateFlow<LibrarySnapshot> = libraryStore.snapshotFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = LibrarySnapshot(),
        )

    private val _homeFeed = MutableStateFlow(HomeFeed())
    val homeFeed: StateFlow<HomeFeed> = _homeFeed.asStateFlow()

    private val _isLoadingHome = MutableStateFlow(true)
    val isLoadingHome: StateFlow<Boolean> = _isLoadingHome.asStateFlow()

    private val _isRefreshingQuickPicks = MutableStateFlow(false)
    val isRefreshingQuickPicks: StateFlow<Boolean> = _isRefreshingQuickPicks.asStateFlow()

    private val _isRefreshingCurated = MutableStateFlow(false)
    val isRefreshingCurated: StateFlow<Boolean> = _isRefreshingCurated.asStateFlow()

    private val _neteaseUserLibrary = MutableStateFlow(NeteaseUserLibrary(null, emptyList(), emptyList()))
    val neteaseUserLibrary: StateFlow<NeteaseUserLibrary> = _neteaseUserLibrary.asStateFlow()

    private val _isSyncingNeteaseLib = MutableStateFlow(false)
    val isSyncingNeteaseLib: StateFlow<Boolean> = _isSyncingNeteaseLib.asStateFlow()

    private val _selectedTab = MutableStateFlow(0)
    val selectedTab: StateFlow<Int> = _selectedTab.asStateFlow()

    private val _overlay = MutableStateFlow<AppOverlay>(AppOverlay.None)
    val overlay: StateFlow<AppOverlay> = _overlay.asStateFlow()

    private val _showPlayer = MutableStateFlow(false)
    val showPlayer: StateFlow<Boolean> = _showPlayer.asStateFlow()

    private val _showFullLyrics = MutableStateFlow(false)
    val showFullLyrics: StateFlow<Boolean> = _showFullLyrics.asStateFlow()

    private val _commentsState = MutableStateFlow(CommentsUiState())
    val commentsState: StateFlow<CommentsUiState> = _commentsState.asStateFlow()

    private val _showQueueSheet = MutableStateFlow(false)
    val showQueueSheet: StateFlow<Boolean> = _showQueueSheet.asStateFlow()

    private val _showSleepTimerSheet = MutableStateFlow(false)
    val showSleepTimerSheet: StateFlow<Boolean> = _showSleepTimerSheet.asStateFlow()

    private val _tracksForPlaylistPicker = MutableStateFlow<List<MusicTrack>>(emptyList())
    val tracksForPlaylistPicker: StateFlow<List<MusicTrack>> = _tracksForPlaylistPicker.asStateFlow()

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _lxHealth = MutableStateFlow<LxHealthResult?>(null)
    val lxHealth: StateFlow<LxHealthResult?> = _lxHealth.asStateFlow()

    private val _isCheckingHealth = MutableStateFlow(false)
    val isCheckingHealth: StateFlow<Boolean> = _isCheckingHealth.asStateFlow()

    private val _lxImportMessage = MutableStateFlow<String?>(null)
    val lxImportMessage: StateFlow<String?> = _lxImportMessage.asStateFlow()

    private val _isImportingScript = MutableStateFlow(false)
    val isImportingScript: StateFlow<Boolean> = _isImportingScript.asStateFlow()

    private val _refreshingLxSourceId = MutableStateFlow<String?>(null)
    val refreshingLxSourceId: StateFlow<String?> = _refreshingLxSourceId.asStateFlow()

    private val _lxCacheRevision = MutableStateFlow(0)
    val lxCacheRevision: StateFlow<Int> = _lxCacheRevision.asStateFlow()

    private val _qrState = MutableStateFlow(NeteaseQrUiState())
    val qrState: StateFlow<NeteaseQrUiState> = _qrState.asStateFlow()

    private val _loginBusy = MutableStateFlow(false)
    val loginBusy: StateFlow<Boolean> = _loginBusy.asStateFlow()

    private val _loginError = MutableStateFlow<String?>(null)
    val loginError: StateFlow<String?> = _loginError.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private var searchJob: Job? = null
    private var qrPollJob: Job? = null
    private var lastHotKeywordsFetchedAtMs: Long = 0L
    private val seenQuickPickIds = LinkedHashSet<String>()

    init {
        viewModelScope.launch {
            libraryStore.removeLegacyStarterPlaylists()
            libraryStore.migrateLegacyLxConfig(app.lxScriptStorage)
            val (devId, nuid, wnmcid) = libraryStore.getOrCreateNeteaseDeviceIdentity()
            repository.neteaseClient.configureDeviceIdentity(devId, nuid, wnmcid)
            val initial = libraryStore.snapshotFlow.first()
            if (initial.neteaseAccount.isLoggedIn) {
                repository.neteaseClient.applyAccount(initial.neteaseAccount)
                syncNeteaseLibrary(initial.neteaseAccount.userId)
            }
            loadHomeFeed(initial.homeFeedSource)
            // Silently cache & warm up the active LX source (e.g. CCNET-quiet) so switching to LX is instant
            initial.lxConfig.activeSource()?.let { activeLx ->
                launch {
                    val res = repository.lxEngine.warmUpSource(activeLx)
                    if (res.isSuccess) {
                        _lxCacheRevision.update { it + 1 }
                    }
                }
            }
        }
    }

    fun selectTab(tab: Int) {
        _selectedTab.value = tab
        _overlay.value = AppOverlay.None
    }

    // ===================================== HOME FEED & TRUE NETWORK REFRESH =====================================

    fun loadHomeFeed(feedSourceOverride: HomeFeedSource? = null) {
        viewModelScope.launch {
            val snap = libraryState.value
            val requested = feedSourceOverride ?: snap.homeFeedSource
            val effective = if (requested == HomeFeedSource.NETEASE && !snap.neteaseAccount.isLoggedIn) {
                HomeFeedSource.QQ_MUSIC
            } else requested
            _isLoadingHome.value = true
            val feed = runCatching { repository.loadHomeFeed(effective) }.getOrElse { HomeFeed(feedSource = effective) }
            _homeFeed.value = feed
            seenQuickPickIds.clear()
            feed.quickPickPages.flatten().forEach { seenQuickPickIds.add(it.id) }
            _isLoadingHome.value = false
        }
    }

    /** True network refresh for "一首就心动": fetches 15–18 genuinely brand-new songs! */
    fun refreshQuickPicksFromNetwork() {
        if (_isRefreshingQuickPicks.value) return
        viewModelScope.launch {
            _isRefreshingQuickPicks.value = true
            val feedSource = libraryState.value.homeFeedSource
            val freshPages = runCatching {
                repository.fetchFreshQuickPicks(feedSource, seenQuickPickIds.toSet())
            }.getOrDefault(emptyList())

            if (freshPages.isNotEmpty()) {
                val flat = freshPages.flatten()
                if (seenQuickPickIds.size > 120) seenQuickPickIds.clear()
                flat.forEach { seenQuickPickIds.add(it.id) }
                _homeFeed.update { it.copy(quickPickPages = freshPages) }
                showToast("已为你换新 ${flat.size} 首心动歌曲")
            } else {
                showToast("暂时未能拉取新曲，请稍后再试")
            }
            _isRefreshingQuickPicks.value = false
        }
    }

    /** True network refresh for "潮流私藏歌单": rotates category & page offset! */
    fun refreshCuratedPlaylistsFromNetwork() {
        if (_isRefreshingCurated.value) return
        viewModelScope.launch {
            _isRefreshingCurated.value = true
            val feedSource = libraryState.value.homeFeedSource
            val result = runCatching { repository.fetchFreshCuratedPlaylists(feedSource) }.getOrNull()
            if (result != null && result.second.isNotEmpty()) {
                _homeFeed.update {
                    it.copy(
                        curatedCategoryLabel = result.first,
                        curatedPlaylists = result.second,
                    )
                }
                showToast("已刷新「${result.first}」歌单")
            } else {
                showToast("歌单刷新失败，请检查网络")
            }
            _isRefreshingCurated.value = false
        }
    }

    // ===================================== THEME, PLAYER MODE & SOURCE SWITCH =====================================

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            libraryStore.setThemeMode(mode)
        }
    }

    fun togglePlayerDarkMode(currentPlayerIsDark: Boolean) {
        viewModelScope.launch {
            libraryStore.setPlayerDarkMode(!currentPlayerIsDark)
        }
    }

    fun switchActiveSourceMode(mode: ActiveSourceMode) {
        viewModelScope.launch {
            val currentCfg = libraryState.value.lxConfig
            libraryStore.setActiveSourceMode(mode)
            repository.clearAllStreamCache()
            repository.resetLxCircuitBreaker()
            _searchState.update { it.copy(selectedPlatform = null) }
            playerController.onAudioSourceChanged(mode, currentCfg)
            if (mode == ActiveSourceMode.LX_AGGREGATE) {
                val activeLx = currentCfg.activeSource()
                showToast("已切换主音源：洛雪 · ${activeLx?.name ?: "多源聚合"}")
                if (activeLx != null) {
                    launch {
                        repository.lxEngine.warmUpSource(activeLx)
                        _lxCacheRevision.update { it + 1 }
                    }
                }
            } else {
                showToast("已切换主音源：${mode.title}")
            }
        }
    }

    fun switchHomeFeedSource(source: HomeFeedSource) {
        viewModelScope.launch {
            if (source == HomeFeedSource.NETEASE && !libraryState.value.neteaseAccount.isLoggedIn) {
                showToast("请先登录网易云音乐账号后再切换")
                return@launch
            }
            libraryStore.setHomeFeedSource(source)
            showToast("已切换主页推荐：${source.title}")
            loadHomeFeed(source)
        }
    }

    // ===================================== NETEASE OFFICIAL LOGIN & SYNC =====================================

    fun openNeteaseLogin() {
        _loginError.value = null
        _overlay.value = AppOverlay.NeteaseLogin
    }

    fun startNeteaseQrLogin() {
        qrPollJob?.cancel()
        viewModelScope.launch {
            _qrState.value = NeteaseQrUiState(isLoading = true, statusText = "正在生成官方二维码...")
            val sessionRes = repository.neteaseClient.createQrLoginSession()
            sessionRes.onSuccess { session ->
                _qrState.value = NeteaseQrUiState(
                    session = session,
                    statusCode = 801,
                    statusText = "请使用网易云音乐 App 扫码登录",
                    isLoading = false,
                )
                beginQrPolling(session)
            }.onFailure { err ->
                _qrState.value = NeteaseQrUiState(
                    statusCode = 800,
                    statusText = err.message ?: "二维码生成失败，请改用内置网页登录",
                    isLoading = false,
                )
            }
        }
    }

    private fun beginQrPolling(session: QrSession) {
        qrPollJob?.cancel()
        qrPollJob = viewModelScope.launch {
            while (isActive) {
                delay(2200L)
                val poll = repository.neteaseClient.pollQrLogin(session.unikey).getOrNull() ?: continue
                when (poll.code) {
                    800 -> {
                        _qrState.update { it.copy(statusCode = 800, statusText = "二维码已过期，点击重新生成") }
                        break
                    }
                    801 -> {
                        _qrState.update { it.copy(statusCode = 801, statusText = "等待扫码中...") }
                    }
                    802 -> {
                        _qrState.update {
                            it.copy(
                                statusCode = 802,
                                scannedNickname = poll.nickname,
                                statusText = "已扫码（${poll.nickname}），请在手机上确认登录",
                            )
                        }
                    }
                    803 -> {
                        val cookieStr = poll.cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
                        _qrState.update { it.copy(statusCode = 803, statusText = "授权成功，正在同步账号...") }
                        completeNeteaseCookieLogin(cookieStr)
                        break
                    }
                }
            }
        }
    }

    fun stopQrPolling() {
        qrPollJob?.cancel()
        qrPollJob = null
    }

    fun completeNeteaseCookieLogin(cookieRaw: String) {
        if (_loginBusy.value) return
        viewModelScope.launch {
            _loginBusy.value = true
            _loginError.value = null
            val res = repository.neteaseClient.verifyCookieAndFetchAccount(cookieRaw)
            res.onSuccess { account ->
                stopQrPolling()
                libraryStore.saveNeteaseAccount(account)
                libraryStore.setActiveSourceMode(ActiveSourceMode.NETEASE)
                libraryStore.setHomeFeedSource(HomeFeedSource.NETEASE)
                repository.clearAllStreamCache()
                playerController.onAudioSourceChanged(ActiveSourceMode.NETEASE, libraryState.value.lxConfig)
                _loginBusy.value = false
                _overlay.value = AppOverlay.None
                showToast("欢迎回来，${account.nickname}！已切换至网易云音乐")
                syncNeteaseLibrary(account.userId)
                loadHomeFeed(HomeFeedSource.NETEASE)
            }.onFailure { err ->
                _loginBusy.value = false
                _loginError.value = err.message ?: "登录校验失败"
            }
        }
    }

    fun syncNeteaseLibrary(userIdOverride: Long? = null) {
        val uid = userIdOverride ?: libraryState.value.neteaseAccount.userId
        if (uid <= 0L) return
        viewModelScope.launch {
            _isSyncingNeteaseLib.value = true
            val lib = runCatching { repository.neteaseClient.fetchUserLibrary(uid) }
                .getOrDefault(NeteaseUserLibrary(null, emptyList(), emptyList()))
            _neteaseUserLibrary.value = lib
            _isSyncingNeteaseLib.value = false
        }
    }

    fun logoutNetease() {
        viewModelScope.launch {
            repository.neteaseClient.clearSession()
            libraryStore.clearNeteaseAccount()
            _neteaseUserLibrary.value = NeteaseUserLibrary(null, emptyList(), emptyList())
            showToast("已退出网易云账号，主页推荐已切回 QQ 音乐曲库")
            loadHomeFeed(HomeFeedSource.QQ_MUSIC)
        }
    }

    // ===================================== CUSTOM LOCAL AVATAR =====================================

    fun importAvatarFromGallery(uri: Uri) {
        viewModelScope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                runCatching {
                    val destFile = File(app.filesDir, "custom_avatar_${System.currentTimeMillis()}.jpg")
                    // Clean old avatar copies
                    app.filesDir.listFiles { f -> f.name.startsWith("custom_avatar_") }?.forEach { it.delete() }
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        destFile.outputStream().use { output -> input.copyTo(output) }
                    }
                    destFile.absolutePath
                }.getOrNull()
            }
            if (!savedPath.isNullOrBlank()) {
                libraryStore.updateCustomAvatar(savedPath)
                showToast("已更新头像")
            } else {
                showToast("头像读取失败，请重新选择图片")
            }
        }
    }

    // ===================================== PLAYBACK ACTIONS =====================================

    fun playTrack(track: MusicTrack, queue: List<MusicTrack>? = null) {
        playerController.playTrack(track, queue)
    }

    fun playPlaylist(playlist: MusicPlaylist, startIndex: Int = 0) {
        viewModelScope.launch {
            val tracks = if (playlist.tracks.isNotEmpty()) {
                playlist.tracks
            } else {
                repository.fetchPlaylistTracks(playlist)
            }
            if (tracks.isEmpty()) {
                showToast("歌单暂无可播放曲目")
                return@launch
            }
            val safeIdx = startIndex.coerceIn(0, tracks.lastIndex)
            playerController.playTrack(tracks[safeIdx], tracks)
        }
    }

    fun togglePlayPause() = playerController.togglePlayPause()
    fun seekTo(ms: Long) = playerController.seekTo(ms)
    fun skipNext() = playerController.skipNext(userInitiated = true)
    fun skipPrevious() = playerController.skipPrevious()
    fun cyclePlayMode() = playerController.cyclePlayMode()
    fun switchQuality(quality: AudioQuality) = playerController.switchQuality(quality)
    fun removeFromQueue(index: Int) = playerController.removeFromQueue(index)
    fun removeTracksFromQueue(trackIds: Set<String>) {
        playerController.removeTracksFromQueue(trackIds)
        showToast("已从播放队列移除 ${trackIds.size} 首歌曲")
    }
    fun dismissPlaybackBanner() = playerController.dismissBanner()

    fun setSleepTimerSheetVisible(visible: Boolean) {
        _showSleepTimerSheet.value = visible
    }

    fun setSleepTimerMinutes(minutes: Int) {
        playerController.setSleepTimerMinutes(minutes)
        if (minutes <= 0) {
            showToast("已关闭定时停止")
        } else {
            showToast("已设置 ${minutes} 分钟后停止播放")
        }
    }

    fun toggleSleepTimerFinishCurrentTrack() {
        playerController.toggleSleepTimerFinishCurrentTrack()
    }

    // ===================================== NAVIGATION & OVERLAYS =====================================

    fun openPlayer() {
        if (playbackState.value.currentTrack == null) {
            val firstTrack = _homeFeed.value.quickPickPages.flatten().firstOrNull()
                ?: _homeFeed.value.featuredCards.firstOrNull()?.tracks?.firstOrNull()
            if (firstTrack != null) {
                playTrack(firstTrack, _homeFeed.value.quickPickPages.flatten())
            }
        }
        _showPlayer.value = true
    }

    fun closePlayer() {
        _showFullLyrics.value = false
        _commentsState.update { it.copy(isVisible = false, replyTarget = null) }
        _showPlayer.value = false
    }

    fun openFullLyrics() { _showFullLyrics.value = true }
    fun closeFullLyrics() { _showFullLyrics.value = false }
    fun openSearch() {
        _overlay.value = AppOverlay.Search
        val stale = System.currentTimeMillis() - lastHotKeywordsFetchedAtMs > 5 * 60_000L
        if (_searchState.value.hotKeywords.isEmpty() || stale) {
            refreshHotKeywords(showFeedback = false)
        }
    }

    fun refreshHotKeywords(showFeedback: Boolean = true) {
        if (_searchState.value.isLoadingHotKeywords) return
        viewModelScope.launch {
            _searchState.update { it.copy(isLoadingHotKeywords = true) }
            val fresh = runCatching { repository.fetchLiveHotKeywords(16) }.getOrDefault(emptyList())
            if (fresh.isNotEmpty()) {
                lastHotKeywordsFetchedAtMs = System.currentTimeMillis()
                _searchState.update { it.copy(hotKeywords = fresh, isLoadingHotKeywords = false) }
                if (showFeedback) showToast("已更新实时热搜词")
            } else {
                _searchState.update { it.copy(isLoadingHotKeywords = false) }
                if (showFeedback) showToast("热搜刷新失败，请检查网络")
            }
        }
    }

    // ===================================== NETEASE SONG COMMENTS =====================================

    fun openComments() {
        val track = playbackState.value.currentTrack ?: run {
            showToast("当前没有正在播放的歌曲")
            return
        }
        val prev = _commentsState.value
        if (prev.track?.id == track.id && prev.neteaseSongId.isNotBlank() && prev.errorMessage == null) {
            _commentsState.update { it.copy(isVisible = true) }
            return
        }
        _commentsState.value = CommentsUiState(
            isVisible = true,
            track = track,
            isLoading = true,
        )
        viewModelScope.launch {
            val res = repository.fetchNeteaseComments(track, offset = 0, limit = 20)
            res.onSuccess { page ->
                if (_commentsState.value.track?.id == track.id) {
                    _commentsState.update {
                        it.copy(
                            neteaseSongId = page.neteaseSongId,
                            total = page.total,
                            hotComments = page.hotComments,
                            latestComments = page.comments,
                            hasMore = page.hasMore,
                            isLoading = false,
                            errorMessage = null,
                        )
                    }
                }
            }.onFailure { err ->
                if (_commentsState.value.track?.id == track.id) {
                    _commentsState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = err.message ?: "评论加载失败，请稍后重试",
                        )
                    }
                }
            }
        }
    }

    fun refreshComments() {
        val track = _commentsState.value.track ?: playbackState.value.currentTrack ?: return
        val knownId = _commentsState.value.neteaseSongId.takeIf { it.isNotBlank() }
        _commentsState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            val res = repository.fetchNeteaseComments(track, offset = 0, limit = 20, knownNeteaseSongId = knownId)
            res.onSuccess { page ->
                _commentsState.update {
                    it.copy(
                        neteaseSongId = page.neteaseSongId,
                        total = page.total,
                        hotComments = page.hotComments,
                        latestComments = page.comments,
                        hasMore = page.hasMore,
                        isLoading = false,
                        errorMessage = null,
                    )
                }
            }.onFailure { err ->
                _commentsState.update {
                    it.copy(isLoading = false, errorMessage = err.message ?: "评论刷新失败")
                }
            }
        }
    }

    fun loadMoreComments() {
        val st = _commentsState.value
        val track = st.track ?: return
        if (st.isLoading || st.isLoadingMore || !st.hasMore || st.neteaseSongId.isBlank()) return
        _commentsState.update { it.copy(isLoadingMore = true) }
        viewModelScope.launch {
            val offset = st.latestComments.size
            val res = repository.fetchNeteaseComments(
                track = track,
                offset = offset,
                limit = 20,
                knownNeteaseSongId = st.neteaseSongId,
            )
            res.onSuccess { page ->
                _commentsState.update { cur ->
                    val existingIds = cur.latestComments.map { it.commentId }.toSet()
                    val appended = page.comments.filterNot { it.commentId in existingIds }
                    cur.copy(
                        latestComments = cur.latestComments + appended,
                        hasMore = page.hasMore && appended.isNotEmpty(),
                        isLoadingMore = false,
                    )
                }
            }.onFailure {
                _commentsState.update { it.copy(isLoadingMore = false) }
            }
        }
    }

    fun closeComments() {
        _commentsState.update { it.copy(isVisible = false, replyTarget = null) }
    }

    fun selectReplyTarget(comment: SongComment?) {
        _commentsState.update { it.copy(replyTarget = comment) }
    }

    fun submitComment(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return
        val st = _commentsState.value
        if (st.isPosting || st.neteaseSongId.isBlank()) return
        if (!libraryState.value.neteaseAccount.isLoggedIn) {
            showToast("请先登录网易云音乐账号后再发表评论")
            return
        }
        val replyTo = st.replyTarget
        _commentsState.update { it.copy(isPosting = true) }
        viewModelScope.launch {
            val res = repository.postNeteaseComment(
                neteaseSongId = st.neteaseSongId,
                content = text,
                replyCommentId = replyTo?.commentId,
            )
            res.onSuccess { posted ->
                val account = libraryState.value.neteaseAccount
                val displayComment = posted ?: SongComment(
                    commentId = System.currentTimeMillis(),
                    userId = account.userId,
                    nickname = account.nickname.ifBlank { "我" },
                    avatarUrl = account.avatarUrl,
                    content = text,
                    timeMs = System.currentTimeMillis(),
                    timeStr = "刚刚",
                    repliedUser = replyTo?.nickname.orEmpty(),
                    repliedContent = replyTo?.content.orEmpty(),
                )
                _commentsState.update { cur ->
                    cur.copy(
                        total = cur.total + 1,
                        latestComments = listOf(displayComment) + cur.latestComments.filterNot { it.commentId == displayComment.commentId },
                        isPosting = false,
                        replyTarget = null,
                        postedSuccessSeq = cur.postedSuccessSeq + 1,
                    )
                }
                showToast(if (replyTo != null) "回复发布成功" else "评论发布成功")
            }.onFailure { err ->
                _commentsState.update { it.copy(isPosting = false) }
                showToast(err.message ?: "评论发布失败", durationMs = 3800L)
            }
        }
    }

    fun toggleCommentLike(comment: SongComment) {
        val st = _commentsState.value
        if (st.neteaseSongId.isBlank()) return
        if (!libraryState.value.neteaseAccount.isLoggedIn) {
            showToast("请先登录网易云音乐账号后再点赞")
            return
        }
        val targetLike = !comment.liked
        val delta = if (targetLike) 1 else -1

        fun List<SongComment>.applyOptimistic(): List<SongComment> = map { item ->
            if (item.commentId == comment.commentId) {
                item.copy(liked = targetLike, likedCount = (item.likedCount + delta).coerceAtLeast(0))
            } else item
        }

        _commentsState.update {
            it.copy(
                hotComments = it.hotComments.applyOptimistic(),
                latestComments = it.latestComments.applyOptimistic(),
            )
        }
        viewModelScope.launch {
            val res = repository.toggleNeteaseCommentLike(st.neteaseSongId, comment.commentId, targetLike)
            res.onFailure { err ->
                // Roll back optimistic update on failure
                fun List<SongComment>.rollback(): List<SongComment> = map { item ->
                    if (item.commentId == comment.commentId) {
                        item.copy(liked = comment.liked, likedCount = comment.likedCount)
                    } else item
                }
                _commentsState.update {
                    it.copy(
                        hotComments = it.hotComments.rollback(),
                        latestComments = it.latestComments.rollback(),
                    )
                }
                showToast(err.message ?: "点赞失败", durationMs = 3800L)
            }
        }
    }

    fun openSettings() {
        _overlay.value = AppOverlay.Settings
        if (_lxHealth.value == null) checkLxHealth()
    }

    fun openPlaylist(playlist: MusicPlaylist, refreshFromNetwork: Boolean = false) {
        val isLocalOnly = playlist.isUserCreated || playlist.id.startsWith("virtual_")
        if (isLocalOnly || (playlist.tracks.isNotEmpty() && !refreshFromNetwork)) {
            _overlay.value = AppOverlay.PlaylistDetail(
                playlist = playlist,
                tracks = playlist.tracks,
                isLoading = false,
                isRefreshing = false,
            )
            return
        }

        val hasCached = playlist.tracks.isNotEmpty()
        _overlay.value = AppOverlay.PlaylistDetail(
            playlist = playlist,
            tracks = playlist.tracks,
            isLoading = !hasCached,
            isRefreshing = hasCached,
        )
        viewModelScope.launch {
            val loaded = runCatching {
                repository.fetchPlaylistTracks(playlist, forceRefresh = refreshFromNetwork)
            }.getOrDefault(playlist.tracks)
            if (loaded.isNotEmpty()) {
                libraryStore.updateCollectedPlaylistSnapshot(playlist.id, loaded)
            }
            val current = _overlay.value
            if (current is AppOverlay.PlaylistDetail && current.playlist.id == playlist.id) {
                val resolvedCover = resolveUpdatedPlaylistCover(playlist, loaded)
                _overlay.value = current.copy(
                    playlist = playlist.copy(
                        tracks = loaded,
                        trackCount = loaded.size,
                        coverUrl = resolvedCover,
                    ),
                    tracks = loaded,
                    isLoading = false,
                    isRefreshing = false,
                )
            }
        }
    }

    fun refreshCurrentPlaylist() {
        val current = _overlay.value as? AppOverlay.PlaylistDetail ?: return
        val pl = current.playlist
        if (pl.isUserCreated || pl.id.startsWith("virtual_") || current.isRefreshing) return
        _overlay.value = current.copy(isRefreshing = true)
        viewModelScope.launch {
            val loaded = runCatching {
                repository.fetchPlaylistTracks(pl, forceRefresh = true)
            }.getOrDefault(current.tracks)
            if (loaded.isNotEmpty()) {
                libraryStore.updateCollectedPlaylistSnapshot(pl.id, loaded)
            }
            val now = _overlay.value
            if (now is AppOverlay.PlaylistDetail && now.playlist.id == pl.id) {
                val resolvedCover = resolveUpdatedPlaylistCover(pl, loaded)
                _overlay.value = now.copy(
                    playlist = pl.copy(
                        tracks = loaded,
                        trackCount = loaded.size,
                        coverUrl = resolvedCover,
                    ),
                    tracks = loaded,
                    isLoading = false,
                    isRefreshing = false,
                )
                showToast("已同步最新歌单内容 (${loaded.size}首)")
            }
        }
    }

    private fun resolveUpdatedPlaylistCover(playlist: MusicPlaylist, loaded: List<MusicTrack>): String {
        val isDynamicDeck = playlist.id.startsWith("wy_featured_") || playlist.id.startsWith("qq_featured_")
        return if (isDynamicDeck) {
            loaded.firstOrNull()?.coverUrl?.ifBlank { playlist.coverUrl } ?: playlist.coverUrl
        } else {
            playlist.coverUrl.ifBlank { loaded.firstOrNull()?.coverUrl.orEmpty() }
        }
    }

    fun openFavoritesPlaylist() {
        val syncedLiked = _neteaseUserLibrary.value.likedPlaylist
        if (libraryState.value.neteaseAccount.isLoggedIn && syncedLiked != null) {
            openPlaylist(syncedLiked)
            return
        }
        val favs = libraryState.value.favorites
        openPlaylist(
            MusicPlaylist(
                id = "virtual_favorites",
                title = "我喜欢的音乐",
                subtitle = "${favs.size} 首收藏单曲",
                coverUrl = favs.firstOrNull()?.coverUrl.orEmpty(),
                creator = libraryState.value.userName,
                isUserCreated = true,
                tracks = favs,
            )
        )
    }

    fun openRecentsPlaylist() {
        val recents = libraryState.value.recentTracks
        openPlaylist(
            MusicPlaylist(
                id = "virtual_recents",
                title = "最近播放",
                subtitle = "最近听过的 ${recents.size} 首音乐",
                coverUrl = recents.firstOrNull()?.coverUrl.orEmpty(),
                creator = libraryState.value.userName,
                isUserCreated = true,
                tracks = recents,
            )
        )
    }

    fun closeOverlay() {
        if (_overlay.value is AppOverlay.NeteaseLogin) stopQrPolling()
        _overlay.value = AppOverlay.None
    }

    fun setQueueSheetVisible(visible: Boolean) { _showQueueSheet.value = visible }

    fun openPlaylistPicker(track: MusicTrack) {
        _tracksForPlaylistPicker.value = listOf(track)
    }

    fun openPlaylistPickerBatch(tracks: List<MusicTrack>) {
        if (tracks.isNotEmpty()) {
            _tracksForPlaylistPicker.value = tracks
        }
    }

    fun closePlaylistPicker() {
        _tracksForPlaylistPicker.value = emptyList()
    }

    // ===================================== SEARCH =====================================

    fun updateSearchQuery(query: String) {
        _searchState.update { it.copy(query = query) }
    }

    fun setSearchPlatform(platform: MusicPlatform?) {
        _searchState.update { it.copy(selectedPlatform = platform) }
        val q = _searchState.value.query
        if (q.isNotBlank()) submitSearch(q)
    }

    fun submitSearch(queryOverride: String? = null) {
        val q = (queryOverride ?: _searchState.value.query).trim()
        if (q.isEmpty()) return
        _searchState.update { it.copy(query = q, isSearching = true, hasSearched = true) }
        viewModelScope.launch { libraryStore.addSearchHistory(q) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val results = runCatching {
                repository.searchTracks(
                    query = q,
                    platformFilter = _searchState.value.selectedPlatform,
                    sourceMode = libraryState.value.activeSourceMode,
                )
            }.getOrDefault(emptyList())
            _searchState.update { it.copy(results = results, isSearching = false) }
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch { libraryStore.clearSearchHistory() }
    }

    // ===================================== LIBRARY & BATCH MANAGEMENT =====================================

    fun toggleFavorite(track: MusicTrack) {
        viewModelScope.launch {
            val added = libraryStore.toggleFavorite(track)
            if (track.platform == MusicPlatform.WY && repository.neteaseClient.hasLogin()) {
                track.songId.toLongOrNull()?.let { id ->
                    runCatching { repository.neteaseClient.syncLikeSong(id, added) }
                }
            }
            showToast(if (added) "已添加到「喜欢」" else "已取消喜欢")
        }
    }

    fun createPlaylist(name: String) {
        viewModelScope.launch {
            libraryStore.createPlaylist(name)
            showToast("已创建歌单「$name」")
        }
    }

    fun deleteUserPlaylist(playlistId: String) {
        viewModelScope.launch {
            libraryStore.deleteUserPlaylist(playlistId)
            showToast("已删除歌单")
        }
    }

    fun addPickedTracksToUserPlaylist(playlistId: String) {
        val tracks = _tracksForPlaylistPicker.value
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            libraryStore.addTracksToUserPlaylist(playlistId, tracks)
            _tracksForPlaylistPicker.value = emptyList()
            showToast("已加入 ${tracks.size} 首歌曲到歌单")
        }
    }

    fun removeTracksFromCurrentPlaylist(playlist: MusicPlaylist, trackIds: Set<String>) {
        if (trackIds.isEmpty()) return
        viewModelScope.launch {
            when (playlist.id) {
                "virtual_favorites" -> libraryStore.removeFavorites(trackIds)
                "virtual_recents" -> libraryStore.removeRecents(trackIds)
                else -> if (playlist.isUserCreated) {
                    libraryStore.removeTracksFromUserPlaylist(playlist.id, trackIds)
                }
            }
            val current = _overlay.value
            if (current is AppOverlay.PlaylistDetail && current.playlist.id == playlist.id) {
                val remaining = current.tracks.filterNot { it.id in trackIds }
                _overlay.value = current.copy(
                    playlist = current.playlist.copy(tracks = remaining, trackCount = remaining.size),
                    tracks = remaining,
                )
            }
            showToast("已移除 ${trackIds.size} 首歌曲")
        }
    }

    fun toggleCollectPlaylist(playlist: MusicPlaylist) {
        viewModelScope.launch {
            val wasCollected = libraryState.value.collectedPlaylists.any { it.id == playlist.id }
            libraryStore.toggleCollectPlaylist(playlist)
            showToast(if (wasCollected) "已取消收藏歌单" else "已收藏歌单")
        }
    }

    fun updateUserName(name: String) {
        viewModelScope.launch {
            libraryStore.updateUserName(name)
            showToast("已更新昵称")
        }
    }

    // ===================================== LX SOURCE MANAGER =====================================

    fun getLxCacheSummary(sourceId: String): String {
        val bytes = repository.lxEngine.cachedSizeBytes(sourceId)
        return if (bytes > 40L) "已缓存 · ${LxMusicSourceEngine.formatScriptSize(bytes)}" else "首次使用自动拉取"
    }

    fun checkLxHealth(configOverride: LxSourceConfig? = null, forceRedownload: Boolean = false) {
        viewModelScope.launch {
            _isCheckingHealth.value = true
            val cfg = configOverride ?: libraryState.value.lxConfig
            val result = repository.checkLxHealth(cfg, forceRedownload = forceRedownload)
            _lxHealth.value = result
            _lxCacheRevision.update { it + 1 }
            _isCheckingHealth.value = false
        }
    }

    fun updateLxConfig(transform: (LxSourceConfig) -> LxSourceConfig) {
        viewModelScope.launch {
            val updated = transform(libraryState.value.lxConfig).sanitized()
            libraryStore.updateLxConfig(updated)
            repository.resetLxCircuitBreaker()
        }
    }

    fun selectLxSource(sourceId: String) {
        viewModelScope.launch {
            val currentCfg = libraryState.value.lxConfig
            val target = currentCfg.sources.firstOrNull { it.id == sourceId } ?: return@launch
            if (currentCfg.activeSourceId == sourceId) {
                checkLxHealth(currentCfg)
                return@launch
            }
            val updated = currentCfg.copy(activeSourceId = sourceId).sanitized()
            libraryStore.updateLxConfig(updated)
            repository.lxEngine.invalidateRuntime()
            repository.clearAllStreamCache()
            repository.resetLxCircuitBreaker()
            _lxImportMessage.value = null
            showToast("已切换洛雪音源：${target.name}")
            if (libraryState.value.activeSourceMode == ActiveSourceMode.LX_AGGREGATE) {
                playerController.onAudioSourceChanged(ActiveSourceMode.LX_AGGREGATE, updated)
            }
            checkLxHealth(updated)
        }
    }

    fun importLxScriptFromUrl(url: String) {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            _isImportingScript.value = true
            _lxImportMessage.value = null
            val fallback = if (trimmed == LxSourceConfig.DEFAULT_CCNET_URL) LxSourceConfig.DEFAULT_CCNET_FALLBACK_URL else ""
            val result = repository.lxEngine.fetchRemoteScript(trimmed, fallbackUrl = fallback)
            result.onSuccess { (script, meta) ->
                val cur = libraryState.value.lxConfig
                val existing = cur.sources.firstOrNull {
                    it.scriptUrl.equals(trimmed, ignoreCase = true) ||
                        (trimmed == LxSourceConfig.DEFAULT_CCNET_URL && it.id == LxSourceConfig.DEFAULT_CCNET_ID)
                }
                val entryId = existing?.id ?: "custom_${UUID.randomUUID().toString().take(8)}"
                val entry = LxScriptSource(
                    id = entryId,
                    name = meta.name,
                    description = meta.description.ifBlank { "在线导入的洛雪自定义音源" },
                    version = meta.version,
                    author = meta.author,
                    homepage = meta.homepage,
                    scriptUrl = trimmed,
                    fallbackScriptUrl = fallback.ifBlank { existing?.fallbackScriptUrl.orEmpty() },
                    supportedSources = meta.supportedSources,
                    isBuiltInDefault = existing?.isBuiltInDefault == true,
                    addedAtMs = System.currentTimeMillis(),
                )
                repository.lxEngine.saveLocalScript(entryId, script)
                val nextSources = if (existing != null) {
                    cur.sources.map { if (it.id == entryId) entry else it }
                } else {
                    cur.sources + entry
                }
                val updated = cur.copy(
                    sources = nextSources,
                    activeSourceId = entryId,
                ).sanitized()
                libraryStore.updateLxConfig(updated)
                repository.clearAllStreamCache()
                repository.resetLxCircuitBreaker()
                _lxCacheRevision.update { it + 1 }
                _lxImportMessage.value = "成功导入并启用「${meta.name} ${meta.version}」"
                if (libraryState.value.activeSourceMode == ActiveSourceMode.LX_AGGREGATE) {
                    playerController.onAudioSourceChanged(ActiveSourceMode.LX_AGGREGATE, updated)
                }
                checkLxHealth(updated)
            }.onFailure { err ->
                _lxImportMessage.value = "导入失败：${err.message ?: "请检查链接是否可访问"}"
            }
            _isImportingScript.value = false
        }
    }

    fun importLxScriptFromLocalUri(uri: Uri) {
        viewModelScope.launch {
            _isImportingScript.value = true
            _lxImportMessage.value = null
            val readResult = withContext(Dispatchers.IO) {
                runCatching {
                    var fileName = "本地洛雪音源"
                    app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (idx >= 0) {
                                fileName = cursor.getString(idx).orEmpty().removeSuffix(".js").ifBlank { fileName }
                            }
                        }
                    }
                    val text = app.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: error("无法读取所选文件")
                    repository.lxEngine.validateScriptText(text).getOrThrow()
                    val meta = repository.lxEngine.parseScriptMetadata(text, fallbackName = fileName)
                    text to meta
                }
            }
            readResult.onSuccess { (script, meta) ->
                val cur = libraryState.value.lxConfig
                val entryId = "local_${UUID.randomUUID().toString().take(8)}"
                val entry = LxScriptSource(
                    id = entryId,
                    name = meta.name,
                    description = meta.description.ifBlank { "本地导入的洛雪 (.js) 音源" },
                    version = meta.version,
                    author = meta.author,
                    homepage = meta.homepage,
                    scriptUrl = "",
                    supportedSources = meta.supportedSources,
                    isBuiltInDefault = false,
                    addedAtMs = System.currentTimeMillis(),
                )
                repository.lxEngine.saveLocalScript(entryId, script)
                val updated = cur.copy(
                    sources = cur.sources + entry,
                    activeSourceId = entryId,
                ).sanitized()
                libraryStore.updateLxConfig(updated)
                repository.clearAllStreamCache()
                repository.resetLxCircuitBreaker()
                _lxCacheRevision.update { it + 1 }
                _lxImportMessage.value = "已导入本地音源「${meta.name} ${meta.version}」并设为当前音源"
                if (libraryState.value.activeSourceMode == ActiveSourceMode.LX_AGGREGATE) {
                    playerController.onAudioSourceChanged(ActiveSourceMode.LX_AGGREGATE, updated)
                }
                checkLxHealth(updated)
            }.onFailure { err ->
                _lxImportMessage.value = "本地导入失败：${err.message ?: "请确认选择的是有效的 .js 音源文件"}"
            }
            _isImportingScript.value = false
        }
    }

    fun refreshLxSource(sourceId: String) {
        viewModelScope.launch {
            val cur = libraryState.value.lxConfig
            val target = cur.sources.firstOrNull { it.id == sourceId } ?: return@launch
            if (target.scriptUrl.isBlank()) {
                showToast("本地文件音源无需在线拉取，请重新导入更新")
                return@launch
            }
            _refreshingLxSourceId.value = sourceId
            val res = repository.lxEngine.ensureScriptText(target, forceRedownload = true)
            res.onSuccess { (_, meta) ->
                val updatedEntry = if (meta != null) {
                    target.copy(
                        name = meta.name,
                        description = meta.description.ifBlank { target.description },
                        version = meta.version,
                        author = meta.author,
                        supportedSources = meta.supportedSources,
                    )
                } else target
                val updatedCfg = cur.copy(
                    sources = cur.sources.map { if (it.id == sourceId) updatedEntry else it },
                ).sanitized()
                libraryStore.updateLxConfig(updatedCfg)
                repository.clearAllStreamCache()
                repository.resetLxCircuitBreaker()
                _lxCacheRevision.update { it + 1 }
                showToast("已更新「${updatedEntry.name} ${updatedEntry.version}」")
                if (updatedCfg.activeSourceId == sourceId) {
                    checkLxHealth(updatedCfg)
                    if (libraryState.value.activeSourceMode == ActiveSourceMode.LX_AGGREGATE) {
                        playerController.onAudioSourceChanged(ActiveSourceMode.LX_AGGREGATE, updatedCfg)
                    }
                }
            }.onFailure { err ->
                showToast("更新失败：${err.message ?: "请检查网络"}")
            }
            _refreshingLxSourceId.value = null
        }
    }

    fun deleteLxSource(sourceId: String) {
        viewModelScope.launch {
            val cur = libraryState.value.lxConfig
            if (cur.sources.size <= 1) {
                showToast("请至少保留一个可用洛雪音源")
                return@launch
            }
            val target = cur.sources.firstOrNull { it.id == sourceId } ?: return@launch
            repository.lxEngine.deleteLocalScript(sourceId)
            val remaining = cur.sources.filterNot { it.id == sourceId }
            val wasActive = cur.activeSourceId == sourceId
            val nextActiveId = if (wasActive) remaining.first().id else cur.activeSourceId
            val updated = cur.copy(
                sources = remaining,
                activeSourceId = nextActiveId,
            ).sanitized()
            libraryStore.updateLxConfig(updated)
            repository.clearAllStreamCache()
            repository.resetLxCircuitBreaker()
            _lxCacheRevision.update { it + 1 }
            showToast("已移除音源「${target.name}」")
            if (wasActive) {
                checkLxHealth(updated)
                if (libraryState.value.activeSourceMode == ActiveSourceMode.LX_AGGREGATE) {
                    playerController.onAudioSourceChanged(ActiveSourceMode.LX_AGGREGATE, updated)
                }
            }
        }
    }

    fun restoreDefaultCcnetSource() {
        viewModelScope.launch {
            val cur = libraryState.value.lxConfig
            val ccnet = LxSourceConfig.defaultCcnetSource()
            val merged = if (cur.sources.any { it.id == LxSourceConfig.DEFAULT_CCNET_ID }) {
                cur.sources.map { if (it.id == LxSourceConfig.DEFAULT_CCNET_ID) ccnet else it }
            } else {
                listOf(ccnet) + cur.sources
            }
            val updated = cur.copy(
                sources = merged,
                activeSourceId = LxSourceConfig.DEFAULT_CCNET_ID,
            ).sanitized()
            libraryStore.updateLxConfig(updated)
            repository.lxEngine.invalidateRuntime()
            repository.clearAllStreamCache()
            repository.resetLxCircuitBreaker()
            _lxImportMessage.value = "已恢复并切换至默认音源 CCNET-quiet"
            if (libraryState.value.activeSourceMode == ActiveSourceMode.LX_AGGREGATE) {
                playerController.onAudioSourceChanged(ActiveSourceMode.LX_AGGREGATE, updated)
            }
            checkLxHealth(updated, forceRedownload = true)
        }
    }

    fun showToast(message: String, durationMs: Long = 2200L) {
        _toastMessage.value = message
        viewModelScope.launch {
            delay(durationMs)
            if (_toastMessage.value == message) {
                _toastMessage.value = null
            }
        }
    }
}
