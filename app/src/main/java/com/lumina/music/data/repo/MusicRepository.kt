package com.lumina.music.data.repo

import android.util.Base64
import com.lumina.music.data.lx.LxMusicSourceEngine
import com.lumina.music.data.lyrics.LrcParser
import com.lumina.music.data.model.ActiveSourceMode
import com.lumina.music.data.model.AudioQuality
import com.lumina.music.data.model.FeaturedDeck
import com.lumina.music.data.model.HomeFeed
import com.lumina.music.data.model.HomeFeedSource
import com.lumina.music.data.model.LxHealthResult
import com.lumina.music.data.model.LxSourceConfig
import com.lumina.music.data.model.LyricLine
import com.lumina.music.data.model.MusicPlatform
import com.lumina.music.data.model.MusicPlaylist
import com.lumina.music.data.model.MusicTrack
import com.lumina.music.data.model.ResolvedStream
import com.lumina.music.data.model.SongComment
import com.lumina.music.data.model.SongCommentsPage
import com.lumina.music.data.netease.NeteaseOfficialClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class MusicRepository(
    private val httpClient: OkHttpClient,
    private val json: Json,
    val lxEngine: LxMusicSourceEngine,
    val neteaseClient: NeteaseOfficialClient,
) {
    private data class CachedStream(val stream: ResolvedStream, val cachedAt: Long)

    private val streamCache = ConcurrentHashMap<String, CachedStream>()
    private val lyricCache = ConcurrentHashMap<String, List<LyricLine>>()

    // Circuit breaker only tracks repeated fatal script initialization failures per source ID
    private val lxConsecutiveFailures = AtomicInteger(0)
    private val lxCooldownUntilMs = AtomicLong(0L)
    @Volatile private var lxCooldownSourceId: String = ""

    // Rotating cursors for genuine brand-new refreshes on "一首就心动" & "潮流私藏歌单"
    private val quickPickCursor = AtomicInteger(0)
    private val curatedCursor = AtomicInteger(0)

    companion object {
        private const val CACHE_TTL_MS = 15 * 60 * 1000L
        private const val LX_COOLDOWN_MS = 10 * 60 * 1000L
        private const val CHROME_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"

        private val NETEASE_STYLE_CATS = listOf(
            "全部", "流行", "日语", "欧美", "华语", "夜晚", "治愈", "R&B/Soul", "民谣", "轻音乐", "说唱", "电子"
        )
        private val QQ_CURATED_CATS = listOf(
            10000000 to "精选推荐",
            165 to "流行热歌",
            167 to "华语精选",
            169 to "日语氛围",
            168 to "欧美潮流",
            71 to "夜晚静听",
            52 to "治愈系",
            15 to "轻音乐",
            64 to "民谣时光",
        )
        private val QQ_QUICK_CHART_IDS = listOf(4, 26, 62, 27, 5, 16, 17, 52, 60, 58)
    }

    fun resetLxCircuitBreaker() {
        lxConsecutiveFailures.set(0)
        lxCooldownUntilMs.set(0L)
        lxCooldownSourceId = ""
    }

    fun clearAllStreamCache() {
        streamCache.clear()
    }

    // ===================================== SOURCE-ALIGNED HOME FEED =====================================

    suspend fun loadHomeFeed(feedSource: HomeFeedSource): HomeFeed = withContext(Dispatchers.IO) {
        when (feedSource) {
            HomeFeedSource.NETEASE -> if (neteaseClient.hasLogin()) loadNeteaseHomeFeed() else loadQqHomeFeed()
            HomeFeedSource.QQ_MUSIC -> loadQqHomeFeed()
        }
    }

    private suspend fun loadNeteaseHomeFeed(): HomeFeed = coroutineScope {
        val loggedIn = neteaseClient.hasLogin()

        val dailyDeferred = async {
            if (loggedIn) {
                runCatching { neteaseClient.fetchDailyRecommendSongs() }
                    .getOrDefault(emptyList())
                    .ifEmpty { runCatching { neteaseClient.fetchPlaylistTracks("3778678", 30) }.getOrDefault(emptyList()) }
            } else {
                runCatching { neteaseClient.fetchPlaylistTracks("3778678", 30) }.getOrDefault(emptyList())
            }
        }
        val surgeDeferred = async {
            runCatching { neteaseClient.fetchPlaylistTracks("19723756", 30) }.getOrDefault(emptyList())
        }
        val newSongsDeferred = async {
            runCatching { neteaseClient.fetchPlaylistTracks("3779629", 25) }.getOrDefault(emptyList())
        }
        val vibeDeferred = async {
            if (loggedIn) {
                val fm = runCatching {
                    val b1 = neteaseClient.fetchPersonalFm()
                    val b2 = neteaseClient.fetchPersonalFm()
                    (b1 + b2).distinctBy { it.id }
                }.getOrDefault(emptyList())
                fm.ifEmpty { runCatching { neteaseClient.fetchPlaylistTracks("2884035", 20) }.getOrDefault(emptyList()) }
            } else {
                runCatching { neteaseClient.fetchPlaylistTracks("2884035", 20) }.getOrDefault(emptyList())
            }
        }
        val quickDeferred = async {
            fetchFreshQuickPicks(HomeFeedSource.NETEASE, emptySet())
        }
        val playlistsDeferred = async {
            runCatching { neteaseClient.fetchRecommendedPlaylists("全部", offset = 0, limit = 12) }
                .getOrDefault(emptyList())
        }
        val chartsDeferred = async {
            runCatching { neteaseClient.fetchOfficialToplists() }.getOrDefault(emptyList())
        }

        val dailyTracks = dailyDeferred.await()
        val surgeTracks = surgeDeferred.await()
        val newTracks = newSongsDeferred.await()
        val vibeTracks = vibeDeferred.await()
        val quickPages = quickDeferred.await()
        val playlists = playlistsDeferred.await()
        val charts = chartsDeferred.await()

        val featured = buildList {
            if (dailyTracks.isNotEmpty()) {
                val hint = if (loggedIn) "网易云专属 · 每日 06:00 更新" else "网易云热歌 · 每日更新"
                val pl = MusicPlaylist(
                    id = "wy_featured_daily30",
                    title = "每日推荐30首",
                    subtitle = hint,
                    coverUrl = dailyTracks.first().coverUrl,
                    creator = "网易云音乐",
                    trackCount = dailyTracks.size,
                    platform = MusicPlatform.WY,
                    tracks = dailyTracks,
                )
                add(FeaturedDeck(pl.id, "每日推荐30首", "Daily 30", hint, pl.coverUrl, dailyTracks, pl))
            }
            if (surgeTracks.isNotEmpty()) {
                val hint = "网易云飙升榜 · 每日更新"
                val pl = MusicPlaylist(
                    id = "19723756",
                    title = "飙升热曲 · 飙升榜",
                    subtitle = hint,
                    coverUrl = surgeTracks.first().coverUrl,
                    creator = "网易云官方榜",
                    trackCount = surgeTracks.size,
                    platform = MusicPlatform.WY,
                    tracks = surgeTracks,
                )
                add(FeaturedDeck(pl.id, "飙升热曲", "Top Fav", hint, pl.coverUrl, surgeTracks, pl))
            }
            if (newTracks.isNotEmpty()) {
                val hint = "网易云新歌榜 · 每日更新"
                val pl = MusicPlaylist(
                    id = "3779629",
                    title = "新歌首发精选",
                    subtitle = hint,
                    coverUrl = newTracks.first().coverUrl,
                    creator = "网易云官方榜",
                    trackCount = newTracks.size,
                    platform = MusicPlatform.WY,
                    tracks = newTracks,
                )
                add(FeaturedDeck(pl.id, "新歌首发", "New Wave", hint, pl.coverUrl, newTracks, pl))
            }
            if (vibeTracks.isNotEmpty()) {
                val cnTitle = if (loggedIn) "私人漫游 FM" else "云音乐原创精选"
                val enTitle = if (loggedIn) "Personal FM" else "Indie Pick"
                val hint = if (loggedIn) "随心刷新 · 专属推荐" else "每周四更新"
                val pl = MusicPlaylist(
                    id = "wy_featured_vibe",
                    title = cnTitle,
                    subtitle = hint,
                    coverUrl = vibeTracks.first().coverUrl,
                    creator = "网易云音乐",
                    trackCount = vibeTracks.size,
                    platform = MusicPlatform.WY,
                    tracks = vibeTracks,
                )
                add(FeaturedDeck(pl.id, cnTitle, enTitle, hint, pl.coverUrl, vibeTracks, pl))
            }
        }

        HomeFeed(
            feedSource = HomeFeedSource.NETEASE,
            featuredCards = featured,
            quickPickPages = quickPages,
            quickPickSourceHint = if (loggedIn) "网易云私人推荐" else "网易云实时精选",
            curatedPlaylists = playlists.take(10),
            curatedCategoryLabel = if (loggedIn) "专属精选" else "热门推荐",
            topCharts = charts.take(10),
            isLoadedFromNetwork = featured.isNotEmpty() || quickPages.isNotEmpty() || playlists.isNotEmpty(),
            lastRefreshedAtMs = System.currentTimeMillis(),
        )
    }

    private suspend fun loadQqHomeFeed(): HomeFeed = coroutineScope {
        val chartsDeferred = async { runCatching { fetchQqTopLists() }.getOrDefault(emptyList()) }
        val dailyDeferred = async { runCatching { fetchQqTopListDetail(4, "", 30, 0) }.getOrDefault(emptyList()) }
        val surgeDeferred = async { runCatching { fetchQqTopListDetail(62, "", 30, 0) }.getOrDefault(emptyList()) }
        val newDeferred = async { runCatching { fetchQqTopListDetail(27, "", 25, 0) }.getOrDefault(emptyList()) }
        val jpopDeferred = async {
            runCatching { fetchQqTopListDetail(17, "", 20, 0) }
                .getOrDefault(emptyList())
                .ifEmpty {
                    runCatching {
                        val jpPlaylist = fetchQqCuratedPlaylists(categoryId = 169, offset = 0, count = 3).firstOrNull()
                        if (jpPlaylist != null) fetchQqPlaylistDetail(jpPlaylist.id).take(20) else emptyList()
                    }.getOrDefault(emptyList())
                }
        }
        val quickDeferred = async { fetchFreshQuickPicks(HomeFeedSource.QQ_MUSIC, emptySet()) }
        val playlistsDeferred = async {
            runCatching { fetchQqCuratedPlaylists(categoryId = 10000000, offset = 0, count = 10) }
                .getOrDefault(emptyList())
        }

        val charts = chartsDeferred.await()
        val dailyTracks = dailyDeferred.await()
        val surgeTracks = surgeDeferred.await()
        val newTracks = newDeferred.await()
        val jpopTracks = jpopDeferred.await()
        val quickPages = quickDeferred.await()
        val playlists = playlistsDeferred.await()

        val featured = buildList {
            if (dailyTracks.isNotEmpty()) {
                val pl = MusicPlaylist(
                    id = "qq_featured_daily30",
                    title = "每日推荐30首",
                    subtitle = "QQ 流行指数 · 每日更新",
                    coverUrl = dailyTracks.first().coverUrl,
                    creator = "QQ音乐榜单",
                    trackCount = dailyTracks.size,
                    platform = MusicPlatform.TX,
                    topId = 4,
                    tracks = dailyTracks,
                )
                add(FeaturedDeck(pl.id, "每日推荐30首", "Daily 30", "每日更新", pl.coverUrl, dailyTracks, pl))
            }
            if (surgeTracks.isNotEmpty()) {
                val pl = MusicPlaylist(
                    id = "qq_featured_topfav",
                    title = "百万收藏 · 飙升榜",
                    subtitle = "QQ 飙升榜 · 每日更新",
                    coverUrl = surgeTracks.first().coverUrl,
                    creator = "QQ音乐榜单",
                    trackCount = surgeTracks.size,
                    platform = MusicPlatform.TX,
                    topId = 62,
                    tracks = surgeTracks,
                )
                add(FeaturedDeck(pl.id, "百万收藏", "Top Fav", "每日更新", pl.coverUrl, surgeTracks, pl))
            }
            if (newTracks.isNotEmpty()) {
                val pl = MusicPlaylist(
                    id = "qq_featured_newwave",
                    title = "新歌首发精选",
                    subtitle = "QQ 新歌榜 · 每日更新",
                    coverUrl = newTracks.first().coverUrl,
                    creator = "QQ音乐榜单",
                    trackCount = newTracks.size,
                    platform = MusicPlatform.TX,
                    topId = 27,
                    tracks = newTracks,
                )
                add(FeaturedDeck(pl.id, "新歌首发", "New Wave", "每日更新", pl.coverUrl, newTracks, pl))
            }
            if (jpopTracks.isNotEmpty()) {
                val pl = MusicPlaylist(
                    id = "qq_featured_jpop",
                    title = "日系私藏氛围",
                    subtitle = "QQ 日本榜 · 每周更新",
                    coverUrl = jpopTracks.first().coverUrl,
                    creator = "QQ音乐榜单",
                    trackCount = jpopTracks.size,
                    platform = MusicPlatform.TX,
                    topId = 17,
                    tracks = jpopTracks,
                )
                add(FeaturedDeck(pl.id, "日系私藏氛围", "Tokyo Mist", "每周更新", pl.coverUrl, jpopTracks, pl))
            }
        }

        HomeFeed(
            feedSource = HomeFeedSource.QQ_MUSIC,
            featuredCards = featured,
            quickPickPages = quickPages,
            quickPickSourceHint = "实时榜单与精选歌单",
            curatedPlaylists = playlists,
            curatedCategoryLabel = "精选推荐",
            topCharts = charts.take(10),
            isLoadedFromNetwork = featured.isNotEmpty() || quickPages.isNotEmpty() || playlists.isNotEmpty(),
            lastRefreshedAtMs = System.currentTimeMillis(),
        )
    }

    // ===================================== TRUE NETWORK REFRESH =====================================

    /**
     * Fetches 15–18 genuinely brand-new songs from the network on every single refresh tap
     * (never just reshuffling the same local list!).
     */
    suspend fun fetchFreshQuickPicks(
        feedSource: HomeFeedSource,
        excludeIds: Set<String>,
    ): List<List<MusicTrack>> = withContext(Dispatchers.IO) {
        val step = quickPickCursor.getAndIncrement()
        val freshPool = mutableListOf<MusicTrack>()

        if (feedSource == HomeFeedSource.NETEASE) {
            coroutineScope {
                // 1. Personal FM if logged in (returns fresh tracks every call!)
                val fmTask = async {
                    if (neteaseClient.hasLogin()) {
                        runCatching {
                            neteaseClient.fetchPersonalFm() + neteaseClient.fetchPersonalFm()
                        }.getOrDefault(emptyList())
                    } else emptyList()
                }
                // 2. Rotating NetEase style playlists at advancing offsets
                val cat = NETEASE_STYLE_CATS[step % NETEASE_STYLE_CATS.size]
                val offset = ((step / NETEASE_STYLE_CATS.size) * 6 + (step * 3) % 36)
                val plTask = async {
                    runCatching {
                        val pls = neteaseClient.fetchRecommendedPlaylists(cat, offset = offset, limit = 6)
                        val picked = pls.shuffled().take(2)
                        picked.map { pl ->
                            async { runCatching { neteaseClient.fetchPlaylistTracks(pl.id, 18) }.getOrDefault(emptyList()) }
                        }.awaitAll().flatten()
                    }.getOrDefault(emptyList())
                }
                // 3. New songs pool on first load
                val newTask = async {
                    if (step == 0) {
                        runCatching { neteaseClient.fetchPersonalizedNewSongs(18) }.getOrDefault(emptyList())
                    } else emptyList()
                }

                freshPool.addAll(fmTask.await())
                freshPool.addAll(plTask.await())
                freshPool.addAll(newTask.await())
            }
        } else {
            coroutineScope {
                // Rotate across 10 different QQ official charts with varying offsets + curated playlists
                val chartA = QQ_QUICK_CHART_IDS[step % QQ_QUICK_CHART_IDS.size]
                val chartB = QQ_QUICK_CHART_IDS[(step + 3) % QQ_QUICK_CHART_IDS.size]
                val offsetA = (step * 12) % 60
                val offsetB = ((step + 1) * 15) % 50

                val t1 = async { runCatching { fetchQqTopListDetail(chartA, "", 15, offsetA) }.getOrDefault(emptyList()) }
                val t2 = async { runCatching { fetchQqTopListDetail(chartB, "", 15, offsetB) }.getOrDefault(emptyList()) }
                val catPair = QQ_CURATED_CATS[step % QQ_CURATED_CATS.size]
                val t3 = async {
                    runCatching {
                        val pls = fetchQqCuratedPlaylists(catPair.first, offset = (step * 4) % 30, count = 4)
                        val pick = pls.randomOrNull()
                        if (pick != null) fetchQqPlaylistDetail(pick.id).take(15) else emptyList()
                    }.getOrDefault(emptyList())
                }
                freshPool.addAll(t1.await())
                freshPool.addAll(t2.await())
                freshPool.addAll(t3.await())
            }
        }

        val unique = freshPool
            .distinctBy { it.title.lowercase() + "|" + it.artist.lowercase() }
        val strictlyNew = unique.filterNot { it.id in excludeIds }
        val finalList = (if (strictlyNew.size >= 12) strictlyNew else unique)
            .shuffled()
            .take(18) // 6 swipeable cards × 3 songs each!

        finalList.chunked(3).filter { it.isNotEmpty() }
    }

    /**
     * Fetches a brand-new set of verified playlists (rotating categories & offsets)
     * so "潮流私藏歌单" always stays fresh and never gets stuck on the same 6 playlists.
     */
    suspend fun fetchFreshCuratedPlaylists(
        feedSource: HomeFeedSource,
    ): Pair<String, List<MusicPlaylist>> = withContext(Dispatchers.IO) {
        val step = curatedCursor.incrementAndGet()
        if (feedSource == HomeFeedSource.NETEASE) {
            val cat = NETEASE_STYLE_CATS[step % NETEASE_STYLE_CATS.size]
            val offset = (step * 8) % 64
            val list = runCatching {
                neteaseClient.fetchRecommendedPlaylists(cat, offset = offset, limit = 12)
            }.getOrDefault(emptyList())
            cat to list.take(10)
        } else {
            val (catId, catLabel) = QQ_CURATED_CATS[step % QQ_CURATED_CATS.size]
            val offset = (step * 6) % 42
            val list = runCatching {
                fetchQqCuratedPlaylists(categoryId = catId, offset = offset, count = 10)
            }.getOrDefault(emptyList())
            catLabel to list
        }
    }

    // ===================================== SEARCH, PLAYLIST DETAIL & LYRICS =====================================

    suspend fun fetchLiveHotKeywords(limit: Int = 16): List<String> = withContext(Dispatchers.IO) {
        val wyHot = runCatching { neteaseClient.fetchHotSearchKeywords(limit) }.getOrDefault(emptyList())
        if (wyHot.isNotEmpty()) return@withContext wyHot

        // Last-resort live fallback: derive fresh hot song titles from QQ live surge/new charts
        runCatching {
            fetchQqTopListDetail(62, "", limit, 0)
                .map { cleanTrackTitle(it.title) }
                .filter { it.isNotBlank() }
                .distinct()
                .take(limit)
        }.getOrDefault(emptyList())
    }

    suspend fun searchTracks(
        query: String,
        platformFilter: MusicPlatform? = null,
        sourceMode: ActiveSourceMode = ActiveSourceMode.NETEASE,
        limit: Int = 24,
    ): List<MusicTrack> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()

        coroutineScope {
            when (platformFilter) {
                MusicPlatform.WY -> runCatching { searchNetease(trimmed, limit) }.getOrDefault(emptyList())
                MusicPlatform.TX -> runCatching { searchQq(trimmed, limit) }.getOrDefault(emptyList())
                MusicPlatform.KW -> runCatching { searchKuwo(trimmed, limit) }.getOrDefault(emptyList())
                MusicPlatform.JOOX -> runCatching { searchJooxGd(trimmed, limit) }.getOrDefault(emptyList())
                else -> when (sourceMode) {
                    ActiveSourceMode.NETEASE -> {
                        val wy = async { runCatching { searchNetease(trimmed, 20) }.getOrDefault(emptyList()) }
                        val tx = async { runCatching { searchQq(trimmed, 6) }.getOrDefault(emptyList()) }
                        (wy.await() + tx.await()).distinctBy { it.id }
                    }
                    ActiveSourceMode.LX_AGGREGATE -> {
                        val wy = async { runCatching { searchNetease(trimmed, 12) }.getOrDefault(emptyList()) }
                        val tx = async { runCatching { searchQq(trimmed, 10) }.getOrDefault(emptyList()) }
                        val kw = async { runCatching { searchKuwo(trimmed, 8) }.getOrDefault(emptyList()) }
                        val jx = async { runCatching { searchJooxGd(trimmed, 6) }.getOrDefault(emptyList()) }
                        interleaveLists(wy.await(), tx.await(), kw.await(), jx.await())
                    }
                }
            }
        }
    }

    suspend fun fetchPlaylistTracks(
        playlist: MusicPlaylist,
        forceRefresh: Boolean = false,
    ): List<MusicTrack> = withContext(Dispatchers.IO) {
        if (!forceRefresh && playlist.tracks.isNotEmpty()) return@withContext playlist.tracks
        if (playlist.isUserCreated || playlist.id.startsWith("virtual_")) {
            return@withContext playlist.tracks
        }
        val fetched = when {
            playlist.id == "wy_featured_daily30" -> {
                if (neteaseClient.hasLogin()) {
                    runCatching { neteaseClient.fetchDailyRecommendSongs() }
                        .getOrDefault(emptyList())
                        .ifEmpty { runCatching { neteaseClient.fetchPlaylistTracks("3778678", 30) }.getOrDefault(emptyList()) }
                } else {
                    runCatching { neteaseClient.fetchPlaylistTracks("3778678", 30) }.getOrDefault(emptyList())
                }
            }
            playlist.id == "wy_featured_vibe" -> {
                if (neteaseClient.hasLogin()) {
                    runCatching {
                        (neteaseClient.fetchPersonalFm() + neteaseClient.fetchPersonalFm()).distinctBy { it.id }
                    }.getOrDefault(emptyList())
                        .ifEmpty { runCatching { neteaseClient.fetchPlaylistTracks("2884035", 20) }.getOrDefault(emptyList()) }
                } else {
                    runCatching { neteaseClient.fetchPlaylistTracks("2884035", 20) }.getOrDefault(emptyList())
                }
            }
            playlist.id == "qq_featured_daily30" ->
                runCatching { fetchQqTopListDetail(4, "", 30, 0) }.getOrDefault(emptyList())
            playlist.id == "qq_featured_topfav" ->
                runCatching { fetchQqTopListDetail(62, "", 30, 0) }.getOrDefault(emptyList())
            playlist.id == "qq_featured_newwave" ->
                runCatching { fetchQqTopListDetail(27, "", 25, 0) }.getOrDefault(emptyList())
            playlist.id == "qq_featured_jpop" ->
                runCatching { fetchQqTopListDetail(17, "", 20, 0) }.getOrDefault(emptyList())
            playlist.platform == MusicPlatform.WY ->
                runCatching { neteaseClient.fetchPlaylistTracks(playlist.id, Int.MAX_VALUE) }.getOrDefault(emptyList())
            playlist.topId > 0 ->
                runCatching { fetchQqTopListDetail(playlist.topId, "", 200, 0) }.getOrDefault(emptyList())
            playlist.platform == MusicPlatform.TX ->
                runCatching { fetchQqPlaylistDetail(playlist.id) }.getOrDefault(emptyList())
            playlist.platform == MusicPlatform.KW ->
                runCatching { fetchKuwoPlaylistDetail(playlist.id) }.getOrDefault(emptyList())
            else -> emptyList()
        }
        fetched.ifEmpty { playlist.tracks }
    }

    // ===================================== NETEASE SONG COMMENTS =====================================

    suspend fun resolveNeteaseSongId(track: MusicTrack): String? = withContext(Dispatchers.IO) {
        if (track.platform == MusicPlatform.WY && track.songId.isNotBlank()) {
            return@withContext track.songId
        }
        val cleanTitle = cleanTrackTitle(track.title)
        val artist = primaryArtist(track.artist)
        val q = "$cleanTitle $artist".trim()
        runCatching {
            pickBestMatch(searchNetease(q, 5), cleanTitle, artist)?.songId
        }.getOrNull()
    }

    suspend fun fetchNeteaseComments(
        track: MusicTrack,
        offset: Int = 0,
        limit: Int = 20,
        knownNeteaseSongId: String? = null,
    ): Result<SongCommentsPage> = withContext(Dispatchers.IO) {
        val wyId = knownNeteaseSongId?.takeIf { it.isNotBlank() }
            ?: resolveNeteaseSongId(track)
            ?: return@withContext Result.failure(IllegalStateException("暂未在网易云匹配到该曲目的评论区"))
        neteaseClient.fetchSongComments(wyId, limit = limit, offset = offset)
    }

    suspend fun postNeteaseComment(
        neteaseSongId: String,
        content: String,
        replyCommentId: Long? = null,
    ): Result<SongComment?> = neteaseClient.postSongComment(neteaseSongId, content, replyCommentId)

    suspend fun toggleNeteaseCommentLike(
        neteaseSongId: String,
        commentId: Long,
        like: Boolean,
    ): Result<Boolean> = neteaseClient.toggleCommentLike(neteaseSongId, commentId, like)

    suspend fun fetchLyrics(track: MusicTrack): List<LyricLine> = withContext(Dispatchers.IO) {
        lyricCache[track.id]?.let { return@withContext it }

        var lines: List<LyricLine> = emptyList()
        when (track.platform) {
            MusicPlatform.WY -> {
                lines = runCatching { neteaseClient.fetchLyrics(track.songId) }.getOrDefault(emptyList())
            }
            MusicPlatform.TX -> {
                lines = runCatching { fetchQqLyric(track.songId) }.getOrDefault(emptyList())
            }
            MusicPlatform.JOOX -> {
                lines = runCatching { fetchGdStudioLyric("joox", track.lyricId.ifBlank { track.songId }) }
                    .getOrDefault(emptyList())
            }
            else -> Unit
        }

        val hasTranslation = lines.any { !it.translation.isNullOrBlank() }
        if (lines.isEmpty() || (!hasTranslation && containsNonAsciiNonChinese(track.title))) {
            val cleanQuery = "${cleanTrackTitle(track.title)} ${track.artist.split(",", "/", "、").firstOrNull().orEmpty()}".trim()
            val wyMatch = runCatching { searchNetease(cleanQuery, 3).firstOrNull() }.getOrNull()
            if (wyMatch != null) {
                val wyLines = runCatching { neteaseClient.fetchLyrics(wyMatch.songId) }.getOrDefault(emptyList())
                if (wyLines.size >= lines.size || wyLines.any { !it.translation.isNullOrBlank() }) {
                    lines = wyLines
                }
            }
            if (lines.isEmpty()) {
                val txMatch = runCatching { searchQq(cleanQuery, 3).firstOrNull() }.getOrNull()
                if (txMatch != null) {
                    val txLines = runCatching { fetchQqLyric(txMatch.songId) }.getOrDefault(emptyList())
                    if (txLines.isNotEmpty()) lines = txLines
                }
            }
        }

        if (lines.isNotEmpty()) {
            lyricCache[track.id] = lines
        }
        lines
    }

    // ===================================== ZERO-STALL PLAYBACK RESOLVER =====================================

    suspend fun prefetchTrack(
        track: MusicTrack,
        sourceMode: ActiveSourceMode,
        config: LxSourceConfig,
    ) = withContext(Dispatchers.IO) {
        runCatching {
            coroutineScope {
                launch { resolvePlayableUrl(track, sourceMode, config, config.preferredQuality) }
                launch { fetchLyrics(track) }
            }
        }
    }

    fun invalidateStreamCache(trackId: String) {
        val prefix = "$trackId:"
        streamCache.keys.filter { it.startsWith(prefix) }.forEach { streamCache.remove(it) }
    }

    suspend fun resolvePlayableUrl(
        track: MusicTrack,
        sourceMode: ActiveSourceMode,
        config: LxSourceConfig,
        quality: AudioQuality = config.preferredQuality,
        forceFresh: Boolean = false,
        preferBackup: Boolean = false,
    ): Result<ResolvedStream> = withContext(Dispatchers.IO) {
        val activeLxId = config.activeSourceId
        val cacheKey = "${track.id}:${sourceMode.name}:$activeLxId:${quality.lxKey}:${neteaseClient.hasLogin()}"
        if (forceFresh) {
            invalidateStreamCache(track.id)
        } else {
            streamCache[cacheKey]?.let { cached ->
                if (System.currentTimeMillis() - cached.cachedAt < CACHE_TTL_MS) {
                    return@withContext Result.success(cached.stream)
                }
            }
        }

        var primaryFailureReason: String? = null

        // When recovering from a dropped stream, race backup mirrors first for instant failover!
        if (preferBackup) {
            val raced = raceBackupSources(
                track = track,
                quality = quality,
                allowNeteaseOfficialFallback = sourceMode == ActiveSourceMode.LX_AGGREGATE,
            )
            if (raced != null) {
                streamCache[cacheKey] = CachedStream(raced, System.currentTimeMillis())
                return@withContext Result.success(raced)
            }
        }

        if (sourceMode == ActiveSourceMode.NETEASE) {
            // ==================== MODE 1: NETEASE OFFICIAL PRIMARY ====================
            // STEP 1: Official NetEase Direct Fast Path (~150-300ms)
            val wyId = if (track.platform == MusicPlatform.WY) {
                track.songId
            } else {
                val q = "${cleanTrackTitle(track.title)} ${primaryArtist(track.artist)}".trim()
                runCatching { pickBestMatch(searchNetease(q, 5), cleanTrackTitle(track.title), primaryArtist(track.artist))?.songId }
                    .getOrNull()
            }
            if (!wyId.isNullOrBlank()) {
                val official = runCatching {
                    neteaseClient.resolveOfficialPlayUrl(wyId, quality, allowFreeTrial = false)
                }.getOrNull()
                if (official != null) {
                    streamCache[cacheKey] = CachedStream(official, System.currentTimeMillis())
                    return@withContext Result.success(official)
                } else {
                    primaryFailureReason = if (neteaseClient.hasLogin()) "网易云 VIP/版权受限，尝试解锁" else "未登录网易云或需 VIP"
                }
            }

            // STEP 2: If NetEase Official can't play (copyright/VIP), try active LX source when enabled
            if (config.enableLxPrimary && config.enableSmartBackup) {
                val lxRes = tryResolveViaLx(track, config, quality)
                if (lxRes.isSuccess) {
                    val stream = lxRes.getOrThrow()
                    streamCache[cacheKey] = CachedStream(stream, System.currentTimeMillis())
                    return@withContext Result.success(stream)
                }
            }

            // STEP 3: Built-in parallel backup race
            if (config.enableSmartBackup) {
                val racedStream = raceBackupSources(track, quality, allowNeteaseOfficialFallback = false)
                if (racedStream != null) {
                    val enriched = racedStream.copy(diagnosticNote = primaryFailureReason)
                    streamCache[cacheKey] = CachedStream(enriched, System.currentTimeMillis())
                    return@withContext Result.success(enriched)
                }
            }
        } else {
            // ==================== MODE 2: LX CUSTOM SOURCE PRIMARY ====================
            // Strictly routes through the user's selected LX `.js` source FIRST (never silently bypassed by NetEase login!)
            if (config.enableLxPrimary) {
                val lxRes = tryResolveViaLx(track, config, quality)
                if (lxRes.isSuccess) {
                    val stream = lxRes.getOrThrow()
                    streamCache[cacheKey] = CachedStream(stream, System.currentTimeMillis())
                    return@withContext Result.success(stream)
                } else {
                    primaryFailureReason = lxRes.exceptionOrNull()?.message ?: "洛雪音源解析失败"
                }
            } else {
                primaryFailureReason = "洛雪自定义音源开关未开启"
            }

            if (!config.enableSmartBackup) {
                return@withContext Result.failure(
                    IllegalStateException(primaryFailureReason ?: "当前洛雪音源暂不可用，请开启智能备用或切换其他音源")
                )
            }

            // STEP 2 (Fallback only): Parallel backup race — if NetEase Official rescues a track, label it clearly as "备用·网易云官方"
            val racedStream = raceBackupSources(track, quality, allowNeteaseOfficialFallback = true)
            if (racedStream != null) {
                val enriched = racedStream.copy(diagnosticNote = primaryFailureReason)
                streamCache[cacheKey] = CachedStream(enriched, System.currentTimeMillis())
                return@withContext Result.success(enriched)
            }
        }

        Result.failure(
            IllegalStateException(
                primaryFailureReason?.let { "该歌曲受版权限制 ($it)，建议切换音源或更换歌曲" }
                    ?: "该歌曲暂无可播音频流，建议在设置中切换其他洛雪音源或登录网易云账号"
            )
        )
    }

    private suspend fun tryResolveViaLx(
        track: MusicTrack,
        config: LxSourceConfig,
        quality: AudioQuality,
    ): Result<ResolvedStream> {
        val activeId = config.activeSourceId
        val now = System.currentTimeMillis()
        if (lxCooldownSourceId == activeId && now < lxCooldownUntilMs.get()) {
            return Result.failure(IllegalStateException("当前洛雪脚本暂不可用，已自动跳过"))
        }

        val lxResult = withTimeoutOrNull(18_000L) {
            lxEngine.resolveMusicUrl(track, config, quality)
        }
        return if (lxResult != null && lxResult.isSuccess) {
            lxConsecutiveFailures.set(0)
            lxResult
        } else {
            val errMsg = lxResult?.exceptionOrNull()?.message ?: "洛雪音源响应超时"
            // Only cool down if the script ITSELF failed to download/initialize fatally (not per-song misses)
            val isFatalInitError = errMsg.contains("初始化") || errMsg.contains("下载") || errMsg.contains("语法") || errMsg.contains("缺失")
            if (isFatalInitError && lxConsecutiveFailures.incrementAndGet() >= 2) {
                lxCooldownSourceId = activeId
                lxCooldownUntilMs.set(System.currentTimeMillis() + 2 * 60 * 1000L)
            }
            Result.failure(IllegalStateException(errMsg))
        }
    }

    private suspend fun raceBackupSources(
        track: MusicTrack,
        quality: AudioQuality,
        allowNeteaseOfficialFallback: Boolean = true,
    ): ResolvedStream? = withTimeoutOrNull(8_500L) {
        val br = when (quality) {
            AudioQuality.STANDARD_128K -> 128
            AudioQuality.HIGH_320K -> 320
            AudioQuality.LOSSLESS_FLAC -> 999
        }
        val cleanTitle = cleanTrackTitle(track.title)
        val artist = primaryArtist(track.artist)
        val query = "$cleanTitle $artist".trim()

        supervisorScope {
            val winner = Channel<ResolvedStream>(Channel.CONFLATED)
            val jobs = listOf(
                // Branch 1: GDStudio NetEase (direct ID if WY, else quick match, with 320 -> 128 degrade)
                launch {
                    val wyId = if (track.platform == MusicPlatform.WY) {
                        track.songId
                    } else {
                        val cands = runCatching { searchNetease(query, 5) }.getOrDefault(emptyList())
                        pickBestMatch(cands, cleanTitle, artist)?.songId
                    }
                    if (!wyId.isNullOrBlank()) {
                        val stream = resolveGdStudioUrl("netease", wyId, br)
                            ?: (if (br > 320) resolveGdStudioUrl("netease", wyId, 320) else null)
                            ?: (if (br > 128) resolveGdStudioUrl("netease", wyId, 128) else null)
                        if (stream != null) winner.trySend(stream)
                    }
                },
                // Branch 2: GDStudio JOOX (direct ID if JOOX, else quick match)
                launch {
                    val jooxId = if (track.platform == MusicPlatform.JOOX) {
                        track.songId
                    } else {
                        val cands = runCatching { searchJooxGd(query, 5) }.getOrDefault(emptyList())
                        pickBestMatch(cands, cleanTitle, artist)?.songId
                    }
                    if (!jooxId.isNullOrBlank()) {
                        val stream = resolveGdStudioUrl("joox", jooxId, minOf(br, 320))
                            ?: resolveGdStudioUrl("joox", jooxId, 128)
                        if (stream != null) winner.trySend(stream)
                    }
                },
                // Branch 3: Logged-in NetEase Official rescue fallback (explicitly badged as "备用·网易云官方" so LX mode stays unmistakable!)
                launch {
                    if (allowNeteaseOfficialFallback && neteaseClient.hasLogin()) {
                        val wyId = if (track.platform == MusicPlatform.WY) {
                            track.songId
                        } else {
                            val cands = runCatching { searchNetease(query, 4) }.getOrDefault(emptyList())
                            pickBestMatch(cands, cleanTitle, artist)?.songId
                        }
                        if (!wyId.isNullOrBlank()) {
                            val stream = runCatching {
                                neteaseClient.resolveOfficialPlayUrl(wyId, quality, allowFreeTrial = false)
                            }.getOrNull()
                            if (stream != null) {
                                winner.trySend(
                                    stream.copy(
                                        sourceLabel = "备用·网易云官方 · ${stream.qualityLabel}",
                                        isOfficialDirect = false,
                                    )
                                )
                            }
                        }
                    }
                },
                // Branch 4: Kuwo mobile signed stream
                launch {
                    val kwId = if (track.platform == MusicPlatform.KW) {
                        track.songId
                    } else {
                        val cands = runCatching { searchKuwo(query, 4) }.getOrDefault(emptyList())
                        pickBestMatch(cands, cleanTitle, artist)?.songId
                    }
                    if (!kwId.isNullOrBlank()) {
                        val stream = resolveKuwoMobileUrl(kwId, quality)
                        if (stream != null) winner.trySend(stream)
                    }
                },
            )

            // Wait for first non-null winner or until all branches complete
            val watcher = launch {
                jobs.forEach { it.join() }
                winner.close()
            }

            val result = winner.receiveCatching().getOrNull()
            watcher.cancel()
            coroutineContext.cancelChildren()
            result
        }
    }

    suspend fun checkLxHealth(config: LxSourceConfig, forceRedownload: Boolean = false): LxHealthResult {
        val result = lxEngine.checkHealth(config, forceRedownload = forceRedownload)
        if (result.isReachable) {
            resetLxCircuitBreaker()
        }
        return result
    }

    // ===================================== QQ / NETEASE / KUWO / GDSTUDIO APIS =====================================

    private fun searchQq(query: String, limit: Int): List<MusicTrack> {
        val bodyJson = """
            {"req_1":{"method":"DoSearchForQQMusicDesktop","module":"music.search.SearchCgiService","param":{"num_per_page":$limit,"page_num":1,"query":${jsonQuote(query)},"search_type":0}}}
        """.trimIndent()
        val req = Request.Builder()
            .url("https://u.y.qq.com/cgi-bin/musicu.fcg")
            .header("Referer", "https://y.qq.com")
            .header("User-Agent", CHROME_UA)
            .header("Cookie", "uin=")
            .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val root = json.parseToJsonElement(raw).jsonObject
            val list = root["req_1"]?.jsonObject?.get("data")?.jsonObject
                ?.get("body")?.jsonObject?.get("song")?.jsonObject
                ?.get("list") as? JsonArray ?: return emptyList()
            return list.mapNotNull { parseQqSongObject(it.jsonObject) }
        }
    }

    private fun searchNetease(query: String, limit: Int): List<MusicTrack> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val req = Request.Builder()
            .url("https://music.163.com/api/cloudsearch/pc?s=$encoded&type=1&limit=$limit&offset=0")
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", CHROME_UA)
            .get()
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val root = json.parseToJsonElement(raw).jsonObject
            val songs = root["result"]?.jsonObject?.get("songs") as? JsonArray ?: return emptyList()
            return songs.mapNotNull { el ->
                val item = el.jsonObject
                val id = item.str("id")
                if (id.isBlank()) return@mapNotNull null
                val title = decodeHtml(item.str("name"))
                val artists = ((item["ar"] ?: item["artists"]) as? JsonArray)
                    ?.mapNotNull { it.jsonObject.str("name").takeIf(String::isNotBlank) }
                    ?.joinToString(" / ").orEmpty()
                val albumObj = (item["al"] ?: item["album"]) as? JsonObject
                val picUrl = normalizeCoverUrl(albumObj?.str("picUrl").orEmpty())
                val albumName = decodeHtml(albumObj?.str("name").orEmpty())
                val dt = item["dt"]?.jsonPrimitive?.longOrNull
                    ?: item["duration"]?.jsonPrimitive?.longOrNull ?: 0L
                val hasSq = item["sq"] != null && item["sq"].toString() != "null"
                MusicTrack(
                    id = "wy:$id",
                    platform = MusicPlatform.WY,
                    songId = id,
                    title = title,
                    artist = artists.ifBlank { "未知歌手" },
                    album = albumName,
                    coverUrl = if (picUrl.isNotBlank()) "$picUrl?param=500y500" else "",
                    durationMs = dt,
                    qualityBadge = if (hasSq) "SQ" else "320K",
                )
            }
        }
    }

    private fun searchKuwo(query: String, limit: Int): List<MusicTrack> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "http://search.kuwo.cn/r.s?client=kt&all=$encoded&pn=0&rn=$limit" +
            "&uid=2574109560&ver=kwplayer_ar_8.5.4.2&vipver=1&ft=music&cluster=0&strategy=2012" +
            "&encoding=utf8&rformat=json&vermerge=1&mobi=1"
        val req = Request.Builder().url(url).header("User-Agent", CHROME_UA).get().build()

        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val root = json.parseToJsonElement(raw).jsonObject
            val list = root["abslist"] as? JsonArray ?: return emptyList()
            return list.mapNotNull { el ->
                val item = el.jsonObject
                val rid = item.str("MUSICRID").removePrefix("MUSIC_")
                if (rid.isBlank()) return@mapNotNull null
                val dur = (item.str("DURATION").toLongOrNull() ?: 0L) * 1000L
                MusicTrack(
                    id = "kw:$rid",
                    platform = MusicPlatform.KW,
                    songId = rid,
                    title = decodeHtml(item.str("NAME").ifBlank { item.str("SONGNAME") }),
                    artist = decodeHtml(item.str("ARTIST")).replace("&", " / "),
                    album = decodeHtml(item.str("ALBUM")),
                    coverUrl = kuwoShortCover(item.str("web_albumpic_short")),
                    durationMs = dur,
                    qualityBadge = "320K",
                )
            }
        }
    }

    private fun searchJooxGd(query: String, limit: Int): List<MusicTrack> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val req = Request.Builder()
            .url("https://music-api.gdstudio.xyz/api.php?types=search&source=joox&name=$encoded&count=$limit&pages=1")
            .header("User-Agent", CHROME_UA)
            .get()
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!raw.trimStart().startsWith("[")) return emptyList()
            val arr = json.parseToJsonElement(raw).jsonArray
            return arr.take(limit).mapNotNull { el ->
                val item = el.jsonObject
                val id = item.str("id")
                if (id.isBlank()) return@mapNotNull null
                val artists = (item["artist"] as? JsonArray)
                    ?.mapNotNull { it.jsonPrimitive.content.takeIf(String::isNotBlank) }
                    ?.joinToString(" / ").orEmpty()
                val picId = item.str("pic_id")
                MusicTrack(
                    id = "joox:$id",
                    platform = MusicPlatform.JOOX,
                    songId = id,
                    title = decodeHtml(item.str("name")),
                    artist = artists.ifBlank { "未知歌手" },
                    album = decodeHtml(item.str("album")),
                    coverUrl = if (picId.isNotBlank()) "https://image.joox.com/JOOXcover/0/$picId/500" else "",
                    durationMs = 0L,
                    qualityBadge = "320K",
                    picId = picId,
                    lyricId = item.str("lyric_id").ifBlank { id },
                )
            }
        }
    }

    private fun fetchQqTopLists(): List<MusicPlaylist> {
        val url = "https://u.y.qq.com/cgi-bin/musicu.fcg?_=1577086820633&data=" +
            "%7B%22comm%22%3A%7B%22g_tk%22%3A5381%2C%22uin%22%3A123456%2C%22format%22%3A%22json%22%2C" +
            "%22inCharset%22%3A%22utf-8%22%2C%22outCharset%22%3A%22utf-8%22%2C%22notice%22%3A0%2C" +
            "%22platform%22%3A%22h5%22%2C%22needNewCode%22%3A1%2C%22ct%22%3A23%2C%22cv%22%3A0%7D%2C" +
            "%22topList%22%3A%7B%22module%22%3A%22musicToplist.ToplistInfoServer%22%2C" +
            "%22method%22%3A%22GetAll%22%2C%22param%22%3A%7B%7D%7D%7D"
        val req = Request.Builder()
            .url(url)
            .header("Cookie", "uin=")
            .header("User-Agent", CHROME_UA)
            .get()
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val root = json.parseToJsonElement(raw).jsonObject
            val groups = root["topList"]?.jsonObject?.get("data")?.jsonObject
                ?.get("group") as? JsonArray ?: return emptyList()
            val result = mutableListOf<MusicPlaylist>()
            for (g in groups) {
                val list = g.jsonObject["toplist"] as? JsonArray ?: continue
                for (itemEl in list) {
                    val item = itemEl.jsonObject
                    val topId = item["topId"]?.jsonPrimitive?.intOrNull ?: continue
                    val title = item.str("title")
                    if (title.isBlank() || title.contains("MV")) continue
                    val updateType = item["updateType"]?.jsonPrimitive?.intOrNull ?: 1
                    val freq = if (updateType == 1) "每日更新" else "每周更新"
                    val dateStr = item.str("updateTime").ifBlank { item.str("period") }
                    val cover = normalizeCoverUrl(
                        item.str("frontPicUrl").ifBlank { item.str("headPicUrl") }
                    )
                    result.add(
                        MusicPlaylist(
                            id = "qq_top_$topId",
                            title = title,
                            subtitle = if (dateStr.isNotBlank()) "$freq · $dateStr" else freq,
                            coverUrl = cover,
                            creator = "QQ官方榜",
                            playCount = item["listenNum"]?.jsonPrimitive?.longOrNull ?: 0L,
                            platform = MusicPlatform.TX,
                            period = item.str("period"),
                            updateFrequency = freq,
                            topId = topId,
                        )
                    )
                }
            }
            return result
        }
    }

    private fun fetchQqTopListDetail(topId: Int, period: String, count: Int, offset: Int): List<MusicTrack> {
        val encodedData = URLEncoder.encode(
            """{"detail":{"module":"musicToplist.ToplistInfoServer","method":"GetDetail","param":{"topId":$topId,"offset":$offset,"num":$count,"period":"$period"}},"comm":{"ct":24,"cv":0}}""",
            "UTF-8",
        )
        val req = Request.Builder()
            .url("https://u.y.qq.com/cgi-bin/musicu.fcg?g_tk=5381&data=$encodedData")
            .header("Cookie", "uin=")
            .header("User-Agent", CHROME_UA)
            .get()
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val root = json.parseToJsonElement(raw).jsonObject
            val dataObj = root["detail"]?.jsonObject?.get("data")?.jsonObject ?: return emptyList()
            val songInfoList = dataObj["songInfoList"] as? JsonArray ?: return emptyList()
            return songInfoList.mapNotNull { parseQqSongObject(it.jsonObject) }
        }
    }

    private fun fetchQqCuratedPlaylists(categoryId: Int, offset: Int, count: Int): List<MusicPlaylist> {
        val ein = offset + count - 1
        val url = "https://c.y.qq.com/splcloud/fcgi-bin/fcg_get_diss_by_tag.fcg" +
            "?picmid=1&rnd=${System.currentTimeMillis() % 1000}&g_tk=5381&loginUin=0&hostUin=0&format=json&inCharset=utf8" +
            "&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0&categoryId=$categoryId" +
            "&sortId=5&sin=$offset&ein=$ein"
        val req = Request.Builder()
            .url(url)
            .header("Referer", "https://y.qq.com/")
            .header("User-Agent", CHROME_UA)
            .get()
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val list = json.parseToJsonElement(raw).jsonObject["data"]?.jsonObject
                ?.get("list") as? JsonArray ?: return emptyList()
            return list.mapNotNull { el ->
                val item = el.jsonObject
                val id = item.str("dissid")
                if (id.isBlank()) return@mapNotNull null
                val creator = item["creator"]?.jsonObject?.str("name").orEmpty()
                MusicPlaylist(
                    id = id,
                    title = decodeHtml(item.str("dissname")),
                    subtitle = creator.ifBlank { "QQ音乐精选" },
                    coverUrl = normalizeCoverUrl(item.str("imgurl")),
                    creator = creator.ifBlank { "QQ音乐精选" },
                    playCount = item["listennum"]?.jsonPrimitive?.longOrNull ?: 0L,
                    platform = MusicPlatform.TX,
                )
            }
        }
    }

    /**
     * Uses QQ Music's modern `music.srfDissInfo.aiDissInfo` (`uniform_get_Dissinfo`) RPC endpoint
     * with automatic pagination so playlists with >100 songs load completely.
     */
    private fun fetchQqPlaylistDetail(dissId: String): List<MusicTrack> {
        val idLong = dissId.toLongOrNull() ?: return emptyList()
        val allTracks = mutableListOf<MusicTrack>()
        val pageSize = 500
        var begin = 0
        var totalExpected = Int.MAX_VALUE

        while (begin < totalExpected && begin < 2000) {
            val bodyJson = """
                {"req_0":{"module":"music.srfDissInfo.aiDissInfo","method":"uniform_get_Dissinfo","param":{"disstid":$idLong,"enc_host_uin":"","tag":1,"userinfo":1,"song_begin":$begin,"song_num":$pageSize}}}
            """.trimIndent()
            val req = Request.Builder()
                .url("https://u.y.qq.com/cgi-bin/musicu.fcg")
                .header("Referer", "https://y.qq.com/")
                .header("Cookie", "uin=")
                .header("User-Agent", CHROME_UA)
                .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            val pageResult = runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    val dataObj = json.parseToJsonElement(raw).jsonObject["req_0"]?.jsonObject
                        ?.get("data")?.jsonObject ?: return@use (0 to emptyList<MusicTrack>())
                    val total = dataObj["total_song_num"]?.jsonPrimitive?.intOrNull ?: 0
                    val songs = (dataObj["songlist"] as? JsonArray)
                        ?.mapNotNull { parseQqSongObject(it.jsonObject) }
                        .orEmpty()
                    total to songs
                }
            }.getOrDefault(0 to emptyList())

            val (total, batch) = pageResult
            if (batch.isEmpty()) break
            allTracks.addAll(batch)
            if (total > 0) totalExpected = total
            if (batch.size < pageSize) break
            begin += batch.size
        }

        if (allTracks.isNotEmpty()) return allTracks.distinctBy { it.id }

        // Legacy fallback if needed
        val fallbackUrl = "https://c.y.qq.com/qzone/fcg-bin/fcg_ucc_getcdinfo_byids_cp.fcg" +
            "?type=1&json=1&utf8=1&onlysong=0&disstid=$dissId&g_tk=5381&format=json&inCharset=utf8" +
            "&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0"
        val fbReq = Request.Builder()
            .url(fallbackUrl)
            .header("Referer", "https://y.qq.com/n/yqq/playlist/$dissId.html")
            .header("User-Agent", CHROME_UA)
            .get()
            .build()
        return runCatching {
            httpClient.newCall(fbReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val cdList = json.parseToJsonElement(raw).jsonObject["cdlist"] as? JsonArray ?: return emptyList()
                val songs = cdList.firstOrNull()?.jsonObject?.get("songlist") as? JsonArray ?: return emptyList()
                songs.mapNotNull { parseQqSongObject(it.jsonObject) }
            }
        }.getOrDefault(emptyList())
    }

    private fun parseQqSongObject(item: JsonObject): MusicTrack? {
        val mid = item.str("mid").ifBlank { item.str("songmid") }
        if (mid.isBlank()) return null
        val title = decodeHtml(item.str("title").ifBlank { item.str("name").ifBlank { item.str("songname") } })
        if (title.isBlank()) return null
        val singers = (item["singer"] as? JsonArray)
            ?.mapNotNull { it.jsonObject.str("name").takeIf(String::isNotBlank) }
            ?.joinToString(" / ").orEmpty()
        val albumObj = item["album"] as? JsonObject
        val albumMid = albumObj?.str("mid").orEmpty().ifBlank { item.str("albummid") }
        val albumName = decodeHtml(albumObj?.str("title").orEmpty().ifBlank { albumObj?.str("name").orEmpty().ifBlank { item.str("albumname") } })
        val interval = item["interval"]?.jsonPrimitive?.longOrNull ?: 0L
        return MusicTrack(
            id = "tx:$mid",
            platform = MusicPlatform.TX,
            songId = mid,
            title = title,
            artist = singers.ifBlank { "未知歌手" },
            album = albumName,
            coverUrl = if (albumMid.isNotBlank()) "https://y.gtimg.cn/music/photo_new/T002R800x800M000$albumMid.jpg" else "",
            durationMs = interval * 1000L,
            qualityBadge = "320K",
        )
    }

    private fun fetchKuwoPlaylistDetail(pid: String): List<MusicTrack> {
        val url = "http://nplserver.kuwo.cn/pl.svc?op=getlistinfo&pid=$pid&pn=0&rn=50" +
            "&encode=utf8&keyset=pl2012&identity=kuwo&pcmp4=1&vipver=MUSIC_9.0.5.0_W1&newver=1"
        val req = Request.Builder().url(url).header("User-Agent", CHROME_UA).get().build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val list = json.parseToJsonElement(raw).jsonObject["musiclist"] as? JsonArray ?: return emptyList()
            return list.mapNotNull { el ->
                val item = el.jsonObject
                val id = item.str("id")
                if (id.isBlank()) return@mapNotNull null
                val dur = (item.str("duration").toLongOrNull() ?: 0L) * 1000L
                MusicTrack(
                    id = "kw:$id",
                    platform = MusicPlatform.KW,
                    songId = id,
                    title = decodeHtml(item.str("name")),
                    artist = decodeHtml(item.str("artist")).replace("&", " / "),
                    album = decodeHtml(item.str("album")),
                    coverUrl = kuwoShortCover(item.str("pic")),
                    durationMs = dur,
                    qualityBadge = "320K",
                )
            }
        }
    }

    private fun fetchQqLyric(songMid: String): List<LyricLine> {
        val url = "http://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=$songMid" +
            "&pcachetime=${System.currentTimeMillis()}&g_tk=5381&loginUin=0&hostUin=0" +
            "&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq&needNewCode=0"
        val req = Request.Builder()
            .url(url)
            .header("Referer", "https://y.qq.com")
            .header("Cookie", "uin=")
            .header("User-Agent", CHROME_UA)
            .get()
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val jsonText = raw
                .replace(Regex("""^(?:MusicJsonCallback|callback|jsonCallback)\("""), "")
                .removeSuffix(")")
                .trim()
            if (!jsonText.startsWith("{")) return emptyList()
            val obj = json.parseToJsonElement(jsonText).jsonObject
            return LrcParser.parse(decodeBase64Safe(obj.str("lyric")), decodeBase64Safe(obj.str("trans")))
        }
    }

    private fun fetchGdStudioLyric(source: String, id: String): List<LyricLine> {
        val encodedId = URLEncoder.encode(id, "UTF-8")
        val req = Request.Builder()
            .url("https://music-api.gdstudio.xyz/api.php?types=lyric&source=$source&id=$encodedId")
            .header("User-Agent", CHROME_UA)
            .get()
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!raw.trimStart().startsWith("{")) return emptyList()
            val obj = json.parseToJsonElement(raw).jsonObject
            return LrcParser.parse(obj.str("lyric"), obj.str("tlyric"))
        }
    }

    private fun resolveGdStudioUrl(source: String, songId: String, br: Int): ResolvedStream? {
        return runCatching {
            val encodedId = URLEncoder.encode(songId, "UTF-8")
            val req = Request.Builder()
                .url("https://music-api.gdstudio.xyz/api.php?types=url&source=$source&id=$encodedId&br=$br")
                .header("User-Agent", CHROME_UA)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!raw.trimStart().startsWith("{")) return null
                val obj = json.parseToJsonElement(raw).jsonObject
                val url = obj.str("url")
                val actualBr = obj["br"]?.jsonPrimitive?.intOrNull ?: br
                if (!url.startsWith("http")) return null
                val qLabel = when {
                    actualBr >= 700 -> "SQ"
                    actualBr >= 300 -> "320K"
                    else -> "${actualBr}K"
                }
                val platformTag = if (source == "netease") "网易云" else "JOOX"
                ResolvedStream(
                    url = url,
                    qualityLabel = qLabel,
                    sourceLabel = "备用解析($platformTag) · $qLabel",
                    bitrate = actualBr,
                )
            }
        }.getOrNull()
    }

    private fun resolveKuwoMobileUrl(rid: String, quality: AudioQuality): ResolvedStream? {
        return runCatching {
            val brParam = if (quality == AudioQuality.STANDARD_128K) "128kmp3" else "320kmp3"
            val req = Request.Builder()
                .url("https://nmobi.kuwo.cn/mobi.s?f=web&source=kwplayer_ar_5.1.0.0_B_jiakong_vh.apk&type=convert_url_with_sign&rid=$rid&br=$brParam")
                .header("User-Agent", "okhttp/3.10.0")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!raw.trimStart().startsWith("{")) return null
                val data = json.parseToJsonElement(raw).jsonObject["data"]?.jsonObject ?: return null
                val url = data.str("url")
                if (!url.startsWith("http")) return null
                val duration = data["duration"]?.jsonPrimitive?.intOrNull ?: 0
                if (duration in 1..20) return null
                ResolvedStream(
                    url = url,
                    qualityLabel = "320K",
                    sourceLabel = "备用解析(酷我) · 320K",
                    bitrate = 320,
                )
            }
        }.getOrNull()
    }

    // ===================================== HELPERS =====================================

    private fun pickBestMatch(
        candidates: List<MusicTrack>,
        targetTitle: String,
        targetArtist: String,
    ): MusicTrack? {
        if (candidates.isEmpty()) return null
        val normTitle = normalizeMatchKey(targetTitle)
        val normArtist = normalizeMatchKey(targetArtist)
        return candidates.maxByOrNull { cand ->
            val ct = normalizeMatchKey(cand.title)
            val ca = normalizeMatchKey(cand.artist)
            var score = 0
            if (ct == normTitle) score += 100
            else if (ct.contains(normTitle) || normTitle.contains(ct)) score += 60
            if (normArtist.isNotBlank() && (ca.contains(normArtist) || normArtist.contains(ca))) score += 45
            if (!normTitle.contains("live") && (ct.contains("live") || ct.contains("tour"))) score -= 25
            score
        } ?: candidates.first()
    }

    private fun primaryArtist(artist: String): String =
        artist.split(",", "/", "、", "&").firstOrNull()?.trim().orEmpty()

    private fun cleanTrackTitle(title: String): String =
        title.replace(Regex("""[（(].*?[）)]"""), "").trim().ifBlank { title }

    private fun normalizeMatchKey(s: String): String =
        s.lowercase().replace(Regex("""[\s\-_()（）【】\[\]·'"]+"""), "")

    private fun containsNonAsciiNonChinese(text: String): Boolean =
        text.any { ch ->
            ch in '\u3040'..'\u30FF' || ch in '\uAC00'..'\uD7AF' || ch in 'A'..'Z' || ch in 'a'..'z'
        }

    private fun interleaveLists(vararg lists: List<MusicTrack>): List<MusicTrack> {
        val result = mutableListOf<MusicTrack>()
        val maxLen = lists.maxOfOrNull { it.size } ?: 0
        val seen = HashSet<String>()
        for (i in 0 until maxLen) {
            for (list in lists) {
                if (i < list.size) {
                    val item = list[i]
                    if (seen.add(item.id)) result.add(item)
                }
            }
        }
        return result
    }

    private fun kuwoShortCover(shortPic: String): String {
        if (shortPic.isBlank()) return ""
        if (shortPic.startsWith("http")) return normalizeCoverUrl(shortPic)
        val idx = shortPic.indexOf("/")
        return if (idx != -1) "https://img4.kuwo.cn/star/albumcover/500${shortPic.substring(idx)}" else ""
    }

    private fun normalizeCoverUrl(url: String): String {
        val trimmed = url.trim()
        return if (trimmed.startsWith("http://")) trimmed.replaceFirst("http://", "https://") else trimmed
    }

    private fun decodeBase64Safe(b64: String): String {
        if (b64.isBlank()) return ""
        return runCatching { String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8) }.getOrDefault("")
    }

    private fun decodeHtml(text: String): String = text
        .replace("&amp;", "&")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
        .replace("&quot;", "\"")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ")

    private fun jsonQuote(s: String): String =
        "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private fun JsonObject.str(key: String): String {
        val el: JsonElement = this[key] ?: return ""
        return runCatching { el.jsonPrimitive.content }.getOrDefault("")
    }
}
