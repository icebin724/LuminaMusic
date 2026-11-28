package com.lumina.music.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.lumina.music.data.model.ActiveSourceMode
import com.lumina.music.data.model.AudioQuality
import com.lumina.music.data.model.LxSourceConfig
import com.lumina.music.data.model.LyricLine
import com.lumina.music.data.model.MusicTrack
import com.lumina.music.data.model.PlayMode
import com.lumina.music.data.repo.MusicRepository
import com.lumina.music.data.store.LibraryStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackUiState(
    val currentTrack: MusicTrack? = null,
    val queue: List<MusicTrack> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playMode: PlayMode = PlayMode.SEQUENCE,
    val activeSourceLabel: String = "网易云音乐",
    val activeQualityBadge: String = "320K",
    val lyrics: List<LyricLine> = emptyList(),
    val isLoadingLyrics: Boolean = false,
    val statusBanner: String? = null,
    val sleepTimerRemainingMs: Long = 0L,
    val sleepTimerTotalMinutes: Int = 0,
    val sleepTimerFinishCurrentTrack: Boolean = false,
    val sleepTimerWaitingTrackEnd: Boolean = false,
)

class PlayerController(
    private val context: Context,
    private val repository: MusicRepository,
    private val libraryStore: LibraryStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var latestLxConfig: LxSourceConfig = LxSourceConfig()
    private var latestSourceMode: ActiveSourceMode = ActiveSourceMode.NETEASE

    private var resolveJob: Job? = null
    private var lyricJob: Job? = null
    private var prefetchJob: Job? = null
    private var tickerJob: Job? = null
    private var sleepTimerJob: Job? = null

    init {
        scope.launch {
            libraryStore.snapshotFlow.collect { snap ->
                latestLxConfig = snap.lxConfig
                latestSourceMode = snap.activeSourceMode
                if (snap.neteaseAccount.isLoggedIn) {
                    repository.neteaseClient.applyAccount(snap.neteaseAccount)
                }
            }
        }
        connectToService()
        startPositionTicker()
    }

    private fun connectToService() {
        val token = SessionToken(context, ComponentName(context, LuminaPlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        scope.launch {
            runCatching {
                val controller = future.await()
                mediaController = controller
                controller.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        _state.update { it.copy(isPlaying = isPlaying) }
                        if (isPlaying) {
                            scheduleNextTrackPrefetch()
                        }
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        val buffering = playbackState == Player.STATE_BUFFERING
                        val dur = controller.duration.takeIf { it > 0L } ?: _state.value.durationMs
                        _state.update { it.copy(isBuffering = buffering, durationMs = dur) }
                        if (playbackState == Player.STATE_ENDED) {
                            handleTrackEnded()
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        _state.update {
                            it.copy(
                                isPlaying = false,
                                isBuffering = false,
                                statusBanner = "音频流中断，已自动暂停以保护音源",
                            )
                        }
                        if (!latestLxConfig.pauseOnError) {
                            scope.launch {
                                delay(1000)
                                skipNext(userInitiated = false)
                            }
                        }
                    }
                })
            }
        }
    }

    private fun startPositionTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                val ctrl = mediaController
                if (ctrl != null && (ctrl.isPlaying || _state.value.isBuffering)) {
                    val pos = ctrl.currentPosition.coerceAtLeast(0L)
                    val dur = ctrl.duration.takeIf { it > 0L } ?: _state.value.durationMs
                    _state.update { it.copy(positionMs = pos, durationMs = dur) }
                }
                delay(150L)
            }
        }
    }

    fun playTrack(
        track: MusicTrack,
        newQueue: List<MusicTrack>? = null,
        overrideQuality: AudioQuality? = null,
    ) {
        // Cancel previous jobs and halt previous track IMMEDIATELY for snappy zero-lag transitions
        resolveJob?.cancel()
        lyricJob?.cancel()
        prefetchJob?.cancel()
        mediaController?.let { ctrl ->
            if (ctrl.isPlaying) ctrl.pause()
        }

        val updatedQueue = when {
            !newQueue.isNullOrEmpty() -> newQueue
            _state.value.queue.any { it.id == track.id } -> _state.value.queue
            else -> listOf(track) + _state.value.queue
        }
        val idx = updatedQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)

        _state.update {
            it.copy(
                currentTrack = track,
                queue = updatedQueue,
                currentIndex = idx,
                isPlaying = false,
                isBuffering = true,
                positionMs = 0L,
                durationMs = track.durationMs,
                activeQualityBadge = (overrideQuality ?: latestLxConfig.preferredQuality).badge,
                statusBanner = null,
                lyrics = emptyList(),
                isLoadingLyrics = true,
            )
        }

        scope.launch { libraryStore.recordRecent(track) }

        lyricJob = scope.launch {
            val loadedLyrics = runCatching { repository.fetchLyrics(track) }.getOrDefault(emptyList())
            if (_state.value.currentTrack?.id == track.id) {
                _state.update { it.copy(lyrics = loadedLyrics, isLoadingLyrics = false) }
            }
        }

        resolveJob = scope.launch {
            val quality = overrideQuality ?: latestLxConfig.preferredQuality
            val result = repository.resolvePlayableUrl(track, latestSourceMode, latestLxConfig, quality)
            if (_state.value.currentTrack?.id != track.id) return@launch

            result.onSuccess { stream ->
                _state.update {
                    it.copy(
                        activeSourceLabel = stream.sourceLabel,
                        activeQualityBadge = stream.qualityLabel,
                        statusBanner = null,
                    )
                }
                playResolvedStream(track, stream.url)
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        statusBanner = err.message ?: "无法获取音频链接，已暂停播放",
                    )
                }
            }
        }
    }

    /** Silently pre-warms the next song's URL & lyrics so tapping Next starts instantaneously! */
    private fun scheduleNextTrackPrefetch() {
        prefetchJob?.cancel()
        val st = _state.value
        if (st.queue.size <= 1 || st.currentIndex < 0) return
        val nextIdx = (st.currentIndex + 1) % st.queue.size
        val nextTrack = st.queue.getOrNull(nextIdx) ?: return
        if (nextTrack.id == st.currentTrack?.id) return

        prefetchJob = scope.launch {
            delay(1500L)
            repository.prefetchTrack(nextTrack, latestSourceMode, latestLxConfig)
        }
    }

    private fun playResolvedStream(track: MusicTrack, url: String) {
        val ctrl = mediaController ?: run {
            scope.launch {
                delay(300)
                mediaController?.let { playResolvedStream(track, url) }
            }
            return
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .apply {
                if (track.coverUrl.isNotBlank()) {
                    setArtworkUri(Uri.parse(track.coverUrl))
                }
            }
            .build()

        val mediaItem = MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(url)
            .setMediaMetadata(metadata)
            .build()

        ctrl.setMediaItem(mediaItem)
        ctrl.prepare()
        ctrl.play()
    }

    fun togglePlayPause() {
        val ctrl = mediaController
        val track = _state.value.currentTrack ?: return
        if (ctrl == null) {
            playTrack(track)
            return
        }
        if (ctrl.isPlaying) {
            ctrl.pause()
        } else {
            if (ctrl.playbackState == Player.STATE_IDLE || ctrl.playbackState == Player.STATE_ENDED) {
                playTrack(track)
            } else {
                ctrl.play()
            }
        }
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        mediaController?.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
    }

    fun skipNext(userInitiated: Boolean = true) {
        val st = _state.value
        if (st.queue.isEmpty()) return
        val nextIndex = when {
            !userInitiated && st.playMode == PlayMode.REPEAT_ONE -> st.currentIndex.coerceAtLeast(0)
            st.playMode == PlayMode.SHUFFLE && st.queue.size > 1 -> {
                var candidate = st.queue.indices.random()
                if (candidate == st.currentIndex) candidate = (candidate + 1) % st.queue.size
                candidate
            }
            else -> (st.currentIndex + 1) % st.queue.size
        }
        playTrack(st.queue[nextIndex], st.queue)
    }

    fun skipPrevious() {
        val st = _state.value
        if (st.queue.isEmpty()) return
        if (st.positionMs > 4_000L) {
            seekTo(0L)
            return
        }
        val prevIndex = if (st.currentIndex <= 0) st.queue.lastIndex else st.currentIndex - 1
        playTrack(st.queue[prevIndex], st.queue)
    }

    fun cyclePlayMode() {
        _state.update { it.copy(playMode = it.playMode.next()) }
    }

    fun switchQuality(quality: AudioQuality) {
        scope.launch {
            libraryStore.updateLxConfig(latestLxConfig.copy(preferredQuality = quality))
        }
        val current = _state.value.currentTrack ?: return
        val resumePos = _state.value.positionMs
        playTrack(current, _state.value.queue, overrideQuality = quality)
        if (resumePos > 2_000L) {
            scope.launch {
                delay(1200)
                if (_state.value.currentTrack?.id == current.id) {
                    seekTo(resumePos)
                }
            }
        }
    }

    fun removeFromQueue(index: Int) {
        val st = _state.value
        if (index !in st.queue.indices) return
        val updated = st.queue.toMutableList().apply { removeAt(index) }
        val newIndex = when {
            updated.isEmpty() -> -1
            index < st.currentIndex -> st.currentIndex - 1
            index == st.currentIndex -> st.currentIndex.coerceAtMost(updated.lastIndex)
            else -> st.currentIndex
        }
        _state.update { it.copy(queue = updated, currentIndex = newIndex) }
    }

    fun removeTracksFromQueue(trackIds: Set<String>) {
        if (trackIds.isEmpty()) return
        val st = _state.value
        val currentId = st.currentTrack?.id
        val updated = st.queue.filterNot { it.id in trackIds }
        val newIndex = if (currentId != null) updated.indexOfFirst { it.id == currentId } else -1
        if (currentId in trackIds) {
            mediaController?.pause()
            if (updated.isNotEmpty()) {
                val fallback = updated[st.currentIndex.coerceIn(0, updated.lastIndex)]
                playTrack(fallback, updated)
            } else {
                _state.update {
                    it.copy(
                        currentTrack = null,
                        queue = emptyList(),
                        currentIndex = -1,
                        isPlaying = false,
                        isBuffering = false,
                    )
                }
            }
        } else {
            _state.update { it.copy(queue = updated, currentIndex = newIndex) }
        }
    }

    fun addToQueueNext(track: MusicTrack) {
        val st = _state.value
        if (st.currentTrack == null) {
            playTrack(track)
            return
        }
        val mutable = st.queue.filterNot { it.id == track.id }.toMutableList()
        val insertAt = (st.currentIndex + 1).coerceIn(0, mutable.size)
        mutable.add(insertAt, track)
        _state.update { it.copy(queue = mutable, statusBanner = "已添加到下一首播放") }
    }

    fun dismissBanner() {
        _state.update { it.copy(statusBanner = null) }
    }

    fun setSleepTimerMinutes(minutes: Int) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        val clamped = minutes.coerceIn(0, 120)
        if (clamped == 0) {
            _state.update {
                it.copy(
                    sleepTimerRemainingMs = 0L,
                    sleepTimerTotalMinutes = 0,
                    sleepTimerWaitingTrackEnd = false,
                )
            }
            return
        }

        val endAtMs = System.currentTimeMillis() + clamped * 60_000L
        _state.update {
            it.copy(
                sleepTimerRemainingMs = clamped * 60_000L,
                sleepTimerTotalMinutes = clamped,
                sleepTimerWaitingTrackEnd = false,
            )
        }
        sleepTimerJob = scope.launch {
            while (isActive) {
                val left = (endAtMs - System.currentTimeMillis()).coerceAtLeast(0L)
                if (left <= 0L) {
                    onSleepTimerExpired()
                    break
                }
                _state.update { it.copy(sleepTimerRemainingMs = left) }
                delay(1000L)
            }
        }
    }

    fun toggleSleepTimerFinishCurrentTrack() {
        val next = !_state.value.sleepTimerFinishCurrentTrack
        _state.update { it.copy(sleepTimerFinishCurrentTrack = next) }
        if (!next && _state.value.sleepTimerWaitingTrackEnd) {
            triggerSleepStop()
        }
    }

    private fun onSleepTimerExpired() {
        val st = _state.value
        val playingNow = mediaController?.isPlaying == true || st.isPlaying
        if (st.sleepTimerFinishCurrentTrack && playingNow) {
            _state.update {
                it.copy(
                    sleepTimerRemainingMs = 0L,
                    sleepTimerWaitingTrackEnd = true,
                    statusBanner = "定时已到，将在当前歌曲播完后停止播放",
                )
            }
        } else {
            triggerSleepStop()
        }
    }

    private fun triggerSleepStop() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        mediaController?.pause()
        _state.update {
            it.copy(
                isPlaying = false,
                sleepTimerRemainingMs = 0L,
                sleepTimerTotalMinutes = 0,
                sleepTimerWaitingTrackEnd = false,
                statusBanner = "定时关闭已触发，已暂停播放",
            )
        }
    }

    private fun handleTrackEnded() {
        val st = _state.value
        if (st.sleepTimerWaitingTrackEnd) {
            triggerSleepStop()
            return
        }
        if (st.playMode == PlayMode.REPEAT_ONE) {
            mediaController?.seekTo(0L)
            mediaController?.play()
        } else {
            skipNext(userInitiated = false)
        }
    }
}
