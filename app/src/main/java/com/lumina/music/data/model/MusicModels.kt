package com.lumina.music.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class ThemeMode(val label: String) {
    LIGHT("浅色瓷白"),
    DARK("暗色液态玻璃"),
    SYSTEM("跟随系统");
}

@Serializable
enum class ActiveSourceMode(
    val title: String,
    val shortBadge: String,
    val description: String,
) {
    NETEASE(
        title = "网易云音乐",
        shortBadge = "网易云",
        description = "搜索与播放优先直连网易云官方通道，支持查看与发表网易云乐评",
    ),
    LX_AGGREGATE(
        title = "洛雪多源聚合",
        shortBadge = "洛雪聚合",
        description = "优先通过选中的洛雪 (.js) 音源解析全平台曲库，支持多音源自由切换",
    );
}

@Serializable
enum class HomeFeedSource(
    val title: String,
    val shortBadge: String,
    val description: String,
) {
    QQ_MUSIC(
        title = "QQ 音乐曲库",
        shortBadge = "QQ曲库",
        description = "主页推荐、潮流歌单与热门榜单均来自 QQ 音乐曲库（免登录可用）",
    ),
    NETEASE(
        title = "网易云音乐",
        shortBadge = "网易云",
        description = "主页推送网易云专属每日推荐30首、私人漫游 FM 与官方榜单（需登录网易云）",
    );
}

@Serializable
data class NeteaseAccountInfo(
    val userId: Long = 0L,
    val nickname: String = "",
    val avatarUrl: String = "",
    val vipType: Int = 0,
    val cookieRaw: String = "",
    val musicU: String = "",
    val csrf: String = "",
    val likedPlaylistId: Long = 0L,
) {
    val isLoggedIn: Boolean
        get() = musicU.isNotBlank() && userId > 0L

    val isVip: Boolean
        get() = vipType > 0
}

@Serializable
enum class MusicPlatform(
    val code: String,
    val displayName: String,
    val badge: String,
    val pillName: String,
) {
    TX("tx", "QQ音乐", "TX", "QQ"),
    WY("wy", "网易云", "WY", "网易云"),
    KW("kw", "酷我", "KW", "酷我"),
    KG("kg", "酷狗", "KG", "酷狗"),
    MG("mg", "咪咕", "MG", "咪咕"),
    JOOX("joox", "JOOX", "JX", "JOOX");

    companion object {
        fun fromCode(code: String): MusicPlatform =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: TX
    }
}

@Serializable
enum class AudioQuality(val lxKey: String, val neteaseLevel: String, val bitrate: Int, val label: String, val badge: String) {
    STANDARD_128K("128k", "standard", 128, "标准 128k", "HQ"),
    HIGH_320K("320k", "exhigh", 320, "高品 320k", "320K"),
    LOSSLESS_FLAC("flac", "lossless", 999, "无损 FLAC", "SQ");

    companion object {
        fun fromKey(key: String): AudioQuality =
            entries.firstOrNull { it.lxKey.equals(key, ignoreCase = true) } ?: HIGH_320K
    }
}

@Serializable
enum class PlayMode(val label: String) {
    SEQUENCE("列表循环"),
    SHUFFLE("随机播放"),
    REPEAT_ONE("单曲循环");

    fun next(): PlayMode = when (this) {
        SEQUENCE -> SHUFFLE
        SHUFFLE -> REPEAT_ONE
        REPEAT_ONE -> SEQUENCE
    }
}

@Serializable
data class MusicTrack(
    val id: String,
    val platform: MusicPlatform,
    val songId: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val coverUrl: String = "",
    val durationMs: Long = 0L,
    val qualityBadge: String = "320K",
    val picId: String = "",
    val lyricId: String = "",
)

@Serializable
data class MusicPlaylist(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val coverUrl: String = "",
    val creator: String = "浅音",
    val playCount: Long = 0L,
    val trackCount: Int = 0,
    val platform: MusicPlatform = MusicPlatform.TX,
    val isUserCreated: Boolean = false,
    val isSyncedNetease: Boolean = false,
    val period: String = "",
    val updateFrequency: String = "",
    val topId: Int = 0,
    val tracks: List<MusicTrack> = emptyList(),
)

data class LyricLine(
    val timeMs: Long,
    val text: String,
    val translation: String? = null,
)

data class ResolvedStream(
    val url: String,
    val qualityLabel: String,
    val sourceLabel: String,
    val bitrate: Int = 320,
    val isFromLxPrimary: Boolean = false,
    val isOfficialDirect: Boolean = false,
    val diagnosticNote: String? = null,
)

@Serializable
data class LxScriptSource(
    val id: String,
    val name: String,
    val description: String = "",
    val version: String = "v1.0.0",
    val author: String = "",
    val homepage: String = "",
    val scriptUrl: String = "",
    val fallbackScriptUrl: String = "",
    val supportedSources: List<String> = listOf("wy", "tx", "kw", "kg", "mg"),
    val isBuiltInDefault: Boolean = false,
    val addedAtMs: Long = 0L,
) {
    val shortDisplayName: String
        get() {
            val clean = name.trim()
                .removeSuffix("-quiet")
                .removeSuffix("_lxmusic源")
                .removeSuffix("音源")
                .removeSuffix("源")
                .trim()
                .ifBlank { name.trim() }
            return if (clean.length > 10) clean.take(10) else clean
        }
}

@Serializable
data class LxSourceConfig(
    val sources: List<LxScriptSource> = listOf(defaultCcnetSource()),
    val activeSourceId: String = DEFAULT_CCNET_ID,
    val enableLxPrimary: Boolean = true,
    val enableSmartBackup: Boolean = true,
    val pauseOnError: Boolean = false,
    val autoRecoverPlayback: Boolean = true,
    val preferredQuality: AudioQuality = AudioQuality.HIGH_320K,
    // Legacy v2.2.2 fields retained solely for one-time migration (cleared after migration)
    val name: String = "",
    val scriptUrl: String = "",
    val apiBaseUrl: String = "",
    val apiKey: String = "",
    val customScriptContent: String = "",
) {
    fun activeSource(): LxScriptSource? =
        sources.firstOrNull { it.id == activeSourceId } ?: sources.firstOrNull()

    fun sanitized(): LxSourceConfig {
        val cleaned = sources
            .filterNot { isLegacyHuibq(it.name, it.scriptUrl, "") }
            .distinctBy { it.id }
        val finalSources = cleaned.ifEmpty { listOf(defaultCcnetSource()) }
        val resolvedActiveId = finalSources.firstOrNull { it.id == activeSourceId }?.id
            ?: finalSources.first().id
        return copy(
            sources = finalSources,
            activeSourceId = resolvedActiveId,
            name = "",
            scriptUrl = "",
            apiBaseUrl = "",
            apiKey = "",
            customScriptContent = "",
        )
    }

    companion object {
        const val DEFAULT_CCNET_ID = "builtin_ccnet"
        const val DEFAULT_CCNET_URL =
            "https://gh-proxy.com/https://raw.githubusercontent.com/chao921125/document/refs/heads/main/Source/lxmusic/CCNET.js"
        const val DEFAULT_CCNET_FALLBACK_URL =
            "https://raw.githubusercontent.com/chao921125/document/refs/heads/main/Source/lxmusic/CCNET.js"

        fun defaultCcnetSource(): LxScriptSource = LxScriptSource(
            id = DEFAULT_CCNET_ID,
            name = "CCNET-quiet",
            description = "合并 27 个明文音源，同平台多源自动切换",
            version = "3.7.0",
            author = "CCNET",
            scriptUrl = DEFAULT_CCNET_URL,
            fallbackScriptUrl = DEFAULT_CCNET_FALLBACK_URL,
            supportedSources = listOf("wy", "tx", "kw", "kg", "mg"),
            isBuiltInDefault = true,
        )

        fun isLegacyHuibq(name: String, scriptUrl: String, apiBaseUrl: String): Boolean {
            return name.contains("Huibq", ignoreCase = true) ||
                scriptUrl.contains("Huibq/keep-alive", ignoreCase = true) ||
                apiBaseUrl.contains("lxmusicapi.onrender.com", ignoreCase = true)
        }
    }
}

data class LxHealthResult(
    val isReachable: Boolean,
    val statusTitle: String,
    val detail: String,
    val latencyMs: Long = 0L,
)

data class HomeFeed(
    val feedSource: HomeFeedSource = HomeFeedSource.QQ_MUSIC,
    val featuredCards: List<FeaturedDeck> = emptyList(),
    val quickPickPages: List<List<MusicTrack>> = emptyList(),
    val quickPickSourceHint: String = "",
    val curatedPlaylists: List<MusicPlaylist> = emptyList(),
    val curatedCategoryLabel: String = "",
    val topCharts: List<MusicPlaylist> = emptyList(),
    val isLoadedFromNetwork: Boolean = false,
    val lastRefreshedAtMs: Long = 0L,
)

data class FeaturedDeck(
    val id: String,
    val cnTitle: String,
    val enTitle: String,
    val refreshHint: String,
    val coverUrl: String,
    val tracks: List<MusicTrack>,
    val playlist: MusicPlaylist,
)

data class SongComment(
    val commentId: Long,
    val userId: Long,
    val nickname: String,
    val avatarUrl: String,
    val content: String,
    val timeMs: Long,
    val timeStr: String,
    val ipLocation: String = "",
    val likedCount: Int = 0,
    val liked: Boolean = false,
    val repliedUser: String = "",
    val repliedContent: String = "",
)

data class SongCommentsPage(
    val neteaseSongId: String,
    val total: Int,
    val hotComments: List<SongComment>,
    val comments: List<SongComment>,
    val hasMore: Boolean,
)
