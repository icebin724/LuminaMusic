package com.lumina.music.data.store

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lumina.music.data.lx.LxScriptStorage
import com.lumina.music.data.model.ActiveSourceMode
import com.lumina.music.data.model.HomeFeedSource
import com.lumina.music.data.model.LxScriptSource
import com.lumina.music.data.model.LxSourceConfig
import com.lumina.music.data.model.MusicPlaylist
import com.lumina.music.data.model.MusicTrack
import com.lumina.music.data.model.NeteaseAccountInfo
import com.lumina.music.data.model.ThemeMode
import com.lumina.music.data.netease.NeteaseCrypto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

private val Context.luminaDataStore by preferencesDataStore(name = "lumina_music_store")

data class LibrarySnapshot(
    val userName: String = "浅音听客",
    val customAvatarPath: String = "",
    val favorites: List<MusicTrack> = emptyList(),
    val recentTracks: List<MusicTrack> = emptyList(),
    val userPlaylists: List<MusicPlaylist> = emptyList(),
    val collectedPlaylists: List<MusicPlaylist> = emptyList(),
    val searchHistory: List<String> = emptyList(),
    val lxConfig: LxSourceConfig = LxSourceConfig(),
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val playerDarkMode: Boolean? = null,
    val activeSourceMode: ActiveSourceMode = ActiveSourceMode.NETEASE,
    val homeFeedSource: HomeFeedSource = HomeFeedSource.QQ_MUSIC,
    val neteaseAccount: NeteaseAccountInfo = NeteaseAccountInfo(),
)

class LibraryStore(
    private val context: Context,
    private val json: Json,
) {
    private object Keys {
        val USER_NAME = stringPreferencesKey("user_name")
        val CUSTOM_AVATAR = stringPreferencesKey("custom_avatar_path")
        val FAVORITES = stringPreferencesKey("favorites_json")
        val RECENTS = stringPreferencesKey("recents_json")
        val USER_PLAYLISTS = stringPreferencesKey("user_playlists_json")
        val COLLECTED_PLAYLISTS = stringPreferencesKey("collected_playlists_json")
        val SEARCH_HISTORY = stringPreferencesKey("search_history_json")
        val LX_CONFIG = stringPreferencesKey("lx_config_json")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PLAYER_DARK_MODE = stringPreferencesKey("player_dark_mode")
        val ACTIVE_SOURCE_MODE = stringPreferencesKey("active_source_mode")
        val HOME_FEED_SOURCE = stringPreferencesKey("home_feed_source")
        val NETEASE_ACCOUNT = stringPreferencesKey("netease_account_json")
        val NETEASE_DEVICE_ID = stringPreferencesKey("netease_device_id")
        val NETEASE_NUID = stringPreferencesKey("netease_nuid")
        val NETEASE_WNMCID = stringPreferencesKey("netease_wnmcid")
    }

    companion object {
        private val LEGACY_STARTER_IDS = setOf("user_starter_daily", "user_starter_night")
    }

    val snapshotFlow: Flow<LibrarySnapshot> = context.luminaDataStore.data.map { prefs ->
        val rawUserPlaylists = decodeOrDefault<List<MusicPlaylist>>(prefs[Keys.USER_PLAYLISTS]) {
            emptyList()
        }
        val userPlaylists = rawUserPlaylists.filterNot {
            it.id in LEGACY_STARTER_IDS && it.tracks.isEmpty()
        }
        val theme = prefs[Keys.THEME_MODE]?.let { raw ->
            runCatching { ThemeMode.valueOf(raw) }.getOrNull()
        } ?: ThemeMode.LIGHT
        val playerDarkMode = when (prefs[Keys.PLAYER_DARK_MODE]) {
            "DARK" -> true
            "LIGHT" -> false
            else -> null
        }
        val rawSource = prefs[Keys.ACTIVE_SOURCE_MODE]
        val sourceMode = when (rawSource) {
            "QQ_MUSIC" -> ActiveSourceMode.LX_AGGREGATE
            null -> ActiveSourceMode.NETEASE
            else -> runCatching { ActiveSourceMode.valueOf(rawSource) }.getOrDefault(ActiveSourceMode.NETEASE)
        }
        val account = decodeOrDefault(prefs[Keys.NETEASE_ACCOUNT]) { NeteaseAccountInfo() }
        val savedHomeSource = prefs[Keys.HOME_FEED_SOURCE]?.let { raw ->
            runCatching { HomeFeedSource.valueOf(raw) }.getOrNull()
        }
        val effectiveHomeSource = if (!account.isLoggedIn) {
            HomeFeedSource.QQ_MUSIC
        } else {
            savedHomeSource ?: if (rawSource == "QQ_MUSIC") HomeFeedSource.QQ_MUSIC else HomeFeedSource.NETEASE
        }

        val rawLxConfig = decodeOrDefault(prefs[Keys.LX_CONFIG]) { LxSourceConfig() }
        val sanitizedLxConfig = rawLxConfig.sanitized()

        LibrarySnapshot(
            userName = prefs[Keys.USER_NAME]?.ifBlank { "浅音听客" } ?: "浅音听客",
            customAvatarPath = prefs[Keys.CUSTOM_AVATAR].orEmpty(),
            favorites = decodeOrDefault(prefs[Keys.FAVORITES]) { emptyList() },
            recentTracks = decodeOrDefault(prefs[Keys.RECENTS]) { emptyList() },
            userPlaylists = userPlaylists,
            collectedPlaylists = decodeOrDefault(prefs[Keys.COLLECTED_PLAYLISTS]) { emptyList() },
            searchHistory = decodeOrDefault(prefs[Keys.SEARCH_HISTORY]) { emptyList() },
            lxConfig = sanitizedLxConfig,
            themeMode = theme,
            playerDarkMode = playerDarkMode,
            activeSourceMode = sourceMode,
            homeFeedSource = effectiveHomeSource,
            neteaseAccount = account,
        )
    }

    suspend fun removeLegacyStarterPlaylists() {
        context.luminaDataStore.edit { prefs ->
            val raw = prefs[Keys.USER_PLAYLISTS] ?: return@edit
            val current = decodeOrDefault<List<MusicPlaylist>>(raw) { emptyList() }
            val cleaned = current.filterNot { it.id in LEGACY_STARTER_IDS && it.tracks.isEmpty() }
            if (cleaned.size != current.size) {
                prefs[Keys.USER_PLAYLISTS] = json.encodeToString(cleaned)
            }
        }
    }

    suspend fun toggleFavorite(track: MusicTrack): Boolean {
        var added = false
        context.luminaDataStore.edit { prefs ->
            val current = decodeOrDefault<List<MusicTrack>>(prefs[Keys.FAVORITES]) { emptyList() }.toMutableList()
            val existingIdx = current.indexOfFirst { it.id == track.id }
            if (existingIdx >= 0) {
                current.removeAt(existingIdx)
                added = false
            } else {
                current.add(0, track)
                added = true
            }
            prefs[Keys.FAVORITES] = json.encodeToString(current)
        }
        return added
    }

    suspend fun removeFavorites(trackIds: Set<String>) {
        if (trackIds.isEmpty()) return
        context.luminaDataStore.edit { prefs ->
            val current = decodeOrDefault<List<MusicTrack>>(prefs[Keys.FAVORITES]) { emptyList() }
                .filterNot { it.id in trackIds }
            prefs[Keys.FAVORITES] = json.encodeToString(current)
        }
    }

    suspend fun recordRecent(track: MusicTrack) {
        context.luminaDataStore.edit { prefs ->
            val current = decodeOrDefault<List<MusicTrack>>(prefs[Keys.RECENTS]) { emptyList() }
                .filterNot { it.id == track.id }
                .toMutableList()
            current.add(0, track)
            prefs[Keys.RECENTS] = json.encodeToString(current.take(100))
        }
    }

    suspend fun removeRecents(trackIds: Set<String>) {
        if (trackIds.isEmpty()) return
        context.luminaDataStore.edit { prefs ->
            val current = decodeOrDefault<List<MusicTrack>>(prefs[Keys.RECENTS]) { emptyList() }
                .filterNot { it.id in trackIds }
            prefs[Keys.RECENTS] = json.encodeToString(current)
        }
    }

    suspend fun createPlaylist(name: String): MusicPlaylist {
        val clean = name.trim().ifBlank { "新建歌单" }
        val newPlaylist = MusicPlaylist(
            id = "user_${UUID.randomUUID().toString().take(8)}",
            title = clean,
            subtitle = "自建歌单",
            creator = "我",
            isUserCreated = true,
            tracks = emptyList(),
        )
        context.luminaDataStore.edit { prefs ->
            val list = decodeOrDefault<List<MusicPlaylist>>(prefs[Keys.USER_PLAYLISTS]) {
                emptyList()
            }.filterNot { it.id in LEGACY_STARTER_IDS && it.tracks.isEmpty() }.toMutableList()
            list.add(0, newPlaylist)
            prefs[Keys.USER_PLAYLISTS] = json.encodeToString(list)
        }
        return newPlaylist
    }

    suspend fun deleteUserPlaylist(playlistId: String) {
        context.luminaDataStore.edit { prefs ->
            val list = decodeOrDefault<List<MusicPlaylist>>(prefs[Keys.USER_PLAYLISTS]) {
                emptyList()
            }.filterNot { it.id == playlistId }
            prefs[Keys.USER_PLAYLISTS] = json.encodeToString(list)
        }
    }

    suspend fun addTracksToUserPlaylist(playlistId: String, tracksToAdd: List<MusicTrack>) {
        if (tracksToAdd.isEmpty()) return
        context.luminaDataStore.edit { prefs ->
            val list = decodeOrDefault<List<MusicPlaylist>>(prefs[Keys.USER_PLAYLISTS]) {
                emptyList()
            }.map { pl ->
                if (pl.id == playlistId) {
                    val addIds = tracksToAdd.map { it.id }.toSet()
                    val updatedTracks = tracksToAdd + pl.tracks.filterNot { it.id in addIds }
                    pl.copy(
                        tracks = updatedTracks,
                        trackCount = updatedTracks.size,
                        coverUrl = pl.coverUrl.ifBlank { updatedTracks.firstOrNull()?.coverUrl.orEmpty() },
                    )
                } else pl
            }
            prefs[Keys.USER_PLAYLISTS] = json.encodeToString(list)
        }
    }

    suspend fun removeTracksFromUserPlaylist(playlistId: String, trackIds: Set<String>) {
        if (trackIds.isEmpty()) return
        context.luminaDataStore.edit { prefs ->
            val list = decodeOrDefault<List<MusicPlaylist>>(prefs[Keys.USER_PLAYLISTS]) {
                emptyList()
            }.map { pl ->
                if (pl.id == playlistId) {
                    val updatedTracks = pl.tracks.filterNot { it.id in trackIds }
                    pl.copy(
                        tracks = updatedTracks,
                        trackCount = updatedTracks.size,
                        coverUrl = updatedTracks.firstOrNull()?.coverUrl.orEmpty(),
                    )
                } else pl
            }
            prefs[Keys.USER_PLAYLISTS] = json.encodeToString(list)
        }
    }

    suspend fun toggleCollectPlaylist(playlist: MusicPlaylist) {
        context.luminaDataStore.edit { prefs ->
            val current = decodeOrDefault<List<MusicPlaylist>>(prefs[Keys.COLLECTED_PLAYLISTS]) {
                emptyList()
            }.toMutableList()
            val idx = current.indexOfFirst { it.id == playlist.id }
            if (idx >= 0) {
                current.removeAt(idx)
            } else {
                current.add(0, playlist.copy(isUserCreated = false))
            }
            prefs[Keys.COLLECTED_PLAYLISTS] = json.encodeToString(current)
        }
    }

    suspend fun updateCollectedPlaylistSnapshot(playlistId: String, tracks: List<MusicTrack>) {
        if (tracks.isEmpty()) return
        context.luminaDataStore.edit { prefs ->
            val current = decodeOrDefault<List<MusicPlaylist>>(prefs[Keys.COLLECTED_PLAYLISTS]) {
                emptyList()
            }
            if (current.none { it.id == playlistId }) return@edit
            val updated = current.map { pl ->
                if (pl.id == playlistId) {
                    val isDynamicDeck = pl.id.startsWith("wy_featured_") || pl.id.startsWith("qq_featured_")
                    val nextCover = if (isDynamicDeck) {
                        tracks.firstOrNull()?.coverUrl?.ifBlank { pl.coverUrl } ?: pl.coverUrl
                    } else {
                        pl.coverUrl.ifBlank { tracks.firstOrNull()?.coverUrl.orEmpty() }
                    }
                    pl.copy(
                        tracks = tracks.take(120),
                        trackCount = tracks.size,
                        coverUrl = nextCover,
                    )
                } else pl
            }
            prefs[Keys.COLLECTED_PLAYLISTS] = json.encodeToString(updated)
        }
    }

    suspend fun addSearchHistory(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        context.luminaDataStore.edit { prefs ->
            val list = decodeOrDefault<List<String>>(prefs[Keys.SEARCH_HISTORY]) { emptyList() }
                .filterNot { it.equals(clean, ignoreCase = true) }
                .toMutableList()
            list.add(0, clean)
            prefs[Keys.SEARCH_HISTORY] = json.encodeToString(list.take(12))
        }
    }

    suspend fun clearSearchHistory() {
        context.luminaDataStore.edit { prefs ->
            prefs[Keys.SEARCH_HISTORY] = "[]"
        }
    }

    suspend fun updateUserName(name: String) {
        val clean = name.trim().ifBlank { "浅音听客" }
        context.luminaDataStore.edit { prefs ->
            prefs[Keys.USER_NAME] = clean
        }
    }

    suspend fun updateCustomAvatar(path: String) {
        context.luminaDataStore.edit { prefs ->
            prefs[Keys.CUSTOM_AVATAR] = path
        }
    }

    suspend fun migrateLegacyLxConfig(scriptStorage: LxScriptStorage) {
        context.luminaDataStore.edit { prefs ->
            val raw = prefs[Keys.LX_CONFIG] ?: return@edit
            val decoded = decodeOrDefault(raw) { LxSourceConfig() }
            val hadLegacyFields = decoded.customScriptContent.isNotBlank() ||
                decoded.name.isNotBlank() ||
                decoded.apiBaseUrl.isNotBlank() ||
                decoded.scriptUrl.isNotBlank() ||
                decoded.sources.any { LxSourceConfig.isLegacyHuibq(it.name, it.scriptUrl, "") }
            if (!hadLegacyFields) return@edit

            val migratedSources = decoded.sources
                .filterNot { LxSourceConfig.isLegacyHuibq(it.name, it.scriptUrl, "") }
                .toMutableList()
            if (migratedSources.none { it.id == LxSourceConfig.DEFAULT_CCNET_ID }) {
                migratedSources.add(0, LxSourceConfig.defaultCcnetSource())
            }

            var nextActiveId = decoded.activeSourceId
            val legacyScript = decoded.customScriptContent.trim()
            val isLegacyNonHuibq = legacyScript.length > 40 &&
                !LxSourceConfig.isLegacyHuibq(decoded.name, decoded.scriptUrl, decoded.apiBaseUrl)
            if (isLegacyNonHuibq) {
                val migratedId = "custom_migrated_${UUID.randomUUID().toString().take(8)}"
                scriptStorage.saveScript(migratedId, legacyScript)
                migratedSources.add(
                    LxScriptSource(
                        id = migratedId,
                        name = decoded.name.ifBlank { "已导入的洛雪音源" },
                        scriptUrl = decoded.scriptUrl,
                        addedAtMs = System.currentTimeMillis(),
                    )
                )
                nextActiveId = migratedId
            }

            val cleaned = decoded.copy(
                sources = migratedSources,
                activeSourceId = nextActiveId,
            ).sanitized()
            prefs[Keys.LX_CONFIG] = json.encodeToString(cleaned)
        }
    }

    suspend fun updateLxConfig(config: LxSourceConfig) {
        context.luminaDataStore.edit { prefs ->
            prefs[Keys.LX_CONFIG] = json.encodeToString(config.sanitized())
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.luminaDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun setPlayerDarkMode(isDark: Boolean) {
        context.luminaDataStore.edit { prefs ->
            prefs[Keys.PLAYER_DARK_MODE] = if (isDark) "DARK" else "LIGHT"
        }
    }

    suspend fun setActiveSourceMode(mode: ActiveSourceMode) {
        context.luminaDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_SOURCE_MODE] = mode.name
        }
    }

    suspend fun setHomeFeedSource(source: HomeFeedSource) {
        context.luminaDataStore.edit { prefs ->
            prefs[Keys.HOME_FEED_SOURCE] = source.name
        }
    }

    suspend fun getOrCreateNeteaseDeviceIdentity(): Triple<String, String, String> {
        val current = context.luminaDataStore.data.first()
        val existingDev = current[Keys.NETEASE_DEVICE_ID].orEmpty()
        val existingNuid = current[Keys.NETEASE_NUID].orEmpty()
        val existingWnmcid = current[Keys.NETEASE_WNMCID].orEmpty()
        if (existingDev.isNotBlank() && existingNuid.isNotBlank() && existingWnmcid.isNotBlank()) {
            return Triple(existingDev, existingNuid, existingWnmcid)
        }
        val devId = existingDev.ifBlank { NeteaseCrypto.randomHex(16) }
        val nuid = existingNuid.ifBlank { NeteaseCrypto.randomHex(32) }
        val wnmcid = existingWnmcid.ifBlank {
            val letters = "abcdefghijklmnopqrstuvwxyz"
            val prefix = buildString(6) {
                repeat(6) { append(letters[(Math.random() * letters.length).toInt().coerceIn(0, letters.lastIndex)]) }
            }
            "$prefix.${System.currentTimeMillis()}.01.0"
        }
        context.luminaDataStore.edit { prefs ->
            prefs[Keys.NETEASE_DEVICE_ID] = devId
            prefs[Keys.NETEASE_NUID] = nuid
            prefs[Keys.NETEASE_WNMCID] = wnmcid
        }
        return Triple(devId, nuid, wnmcid)
    }

    suspend fun saveNeteaseAccount(account: NeteaseAccountInfo) {
        context.luminaDataStore.edit { prefs ->
            prefs[Keys.NETEASE_ACCOUNT] = json.encodeToString(account)
        }
    }

    suspend fun clearNeteaseAccount() {
        context.luminaDataStore.edit { prefs ->
            prefs[Keys.NETEASE_ACCOUNT] = json.encodeToString(NeteaseAccountInfo())
            prefs[Keys.HOME_FEED_SOURCE] = HomeFeedSource.QQ_MUSIC.name
        }
    }

    private inline fun <reified T> decodeOrDefault(raw: String?, default: () -> T): T {
        if (raw.isNullOrBlank()) return default()
        return runCatching { json.decodeFromString<T>(raw) }.getOrElse { default() }
    }
}
