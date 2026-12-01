package com.lumina.music.data.netease

import com.lumina.music.data.lyrics.LrcParser
import com.lumina.music.data.model.AudioQuality
import com.lumina.music.data.model.LyricLine
import com.lumina.music.data.model.MusicPlatform
import com.lumina.music.data.model.MusicPlaylist
import com.lumina.music.data.model.MusicTrack
import com.lumina.music.data.model.NeteaseAccountInfo
import com.lumina.music.data.model.ResolvedStream
import com.lumina.music.data.model.SongComment
import com.lumina.music.data.model.SongCommentsPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import kotlin.random.Random

data class QrSession(
    val unikey: String,
    val qrUrl: String,
)

data class QrPollResult(
    val code: Int, // 800=expired, 801=waiting, 802=scanned/confirming, 803=success
    val message: String,
    val nickname: String = "",
    val avatarUrl: String = "",
    val cookies: Map<String, String> = emptyMap(),
)

data class NeteaseUserLibrary(
    val likedPlaylist: MusicPlaylist?,
    val createdPlaylists: List<MusicPlaylist>,
    val collectedPlaylists: List<MusicPlaylist>,
)

/**
 * Direct client-side NetEase Cloud Music official API client (WEAPI + EAPI).
 * Modeled after proven Android players (NeriPlayer / Mooic):
 * - Zero external server required
 * - Supports WebView Cookie login, EAPI QR login, and manual MUSIC_U paste
 * - Syncs official profile, VIP tier, Daily 30 recommend, Personal FM, user playlists, toplists
 * - Fast direct `/eapi/song/enhance/player/url/v1` playback with VIP trial detection
 */
class NeteaseOfficialClient(
    baseHttpClient: OkHttpClient,
    private val json: Json,
) {
    @Volatile private var deviceId: String = NeteaseCrypto.randomHex(16)
    @Volatile private var nuid: String = NeteaseCrypto.randomHex(32)
    @Volatile private var wnmcid: String = buildDefaultWnmcid()

    @Volatile
    private var sessionCookies: MutableMap<String, String> = createBaseCookies()

    private val client: OkHttpClient = baseHttpClient.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()

    private val http1Client: OkHttpClient = client.newBuilder()
        .protocols(listOf(Protocol.HTTP_1_1))
        .build()

    companion object {
        private const val PC_OS = "pc"
        private const val PC_APPVER = "3.1.17.204416"
        private const val PC_OSVER = "Microsoft-Windows-10-Professional-build-19045-64bit"
        private const val PC_CHANNEL = "netease"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
        private const val EAPI_DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Safari/537.36 Chrome/91.0.4472.164 NeteaseMusicDesktop/3.1.29.205117"

        private fun buildDefaultWnmcid(): String {
            val letters = "abcdefghijklmnopqrstuvwxyz"
            val prefix = buildString(6) {
                repeat(6) { append(letters[Random.nextInt(letters.length)]) }
            }
            return "$prefix.${System.currentTimeMillis()}.01.0"
        }
    }

    private fun createBaseCookies(): LinkedHashMap<String, String> = linkedMapOf(
        "os" to PC_OS,
        "appver" to PC_APPVER,
        "osver" to PC_OSVER,
        "channel" to PC_CHANNEL,
        "deviceId" to deviceId,
        "WEVNSM" to "1.0.0",
        "WNMCID" to wnmcid,
        "__remember_me" to "true",
        "_ntes_nuid" to nuid,
    )

    /**
     * Installs the app's persisted per-device identity so NetEase sees a consistent client across
     * restarts instead of a brand-new device fingerprint every launch.
     */
    fun configureDeviceIdentity(persistedDeviceId: String, persistedNuid: String, persistedWnmcid: String) {
        if (persistedDeviceId.isNotBlank()) deviceId = persistedDeviceId
        if (persistedNuid.isNotBlank()) nuid = persistedNuid
        if (persistedWnmcid.isNotBlank()) wnmcid = persistedWnmcid
        val updated = LinkedHashMap(sessionCookies)
        updated["deviceId"] = deviceId
        if (updated["_ntes_nuid"].isNullOrBlank()) updated["_ntes_nuid"] = nuid
        if (updated["WNMCID"].isNullOrBlank()) updated["WNMCID"] = wnmcid
        sessionCookies = updated
    }

    fun applyAccount(account: NeteaseAccountInfo) {
        val fresh = createBaseCookies()
        if (account.cookieRaw.isNotBlank()) {
            parseCookieString(account.cookieRaw).forEach { (k, v) ->
                if (k.isNotBlank() && v.isNotBlank()) fresh[k] = v
            }
        }
        // Normalize legacy mismatched os=pc + android appver=8.10.35 from older app versions
        if (fresh["os"].equals(PC_OS, ignoreCase = true) && fresh["appver"] == "8.10.35") {
            fresh["appver"] = PC_APPVER
        }
        fresh["deviceId"] = fresh["deviceId"]?.takeIf { it.isNotBlank() } ?: deviceId
        if (account.musicU.isNotBlank()) fresh["MUSIC_U"] = account.musicU
        if (account.csrf.isNotBlank()) fresh["__csrf"] = account.csrf
        sessionCookies = fresh
    }

    fun clearSession() {
        sessionCookies = createBaseCookies()
    }

    fun hasLogin(): Boolean = !sessionCookies["MUSIC_U"].isNullOrBlank()

    // ===================================== AUTH: QR & COOKIE =====================================

    suspend fun createQrLoginSession(): Result<QrSession> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("type", 3)
            }.toString()
            val raw = postEApi("/eapi/login/qrcode/unikey", payload, includeAuth = false)
            val obj = json.parseToJsonElement(raw).jsonObject
            val code = obj["code"]?.jsonPrimitive?.intOrNull ?: -1
            val unikey = obj.str("unikey")
            if (code != 200 || unikey.isBlank()) {
                // Fallback to weapi type=1
                val wRaw = postWeApi(
                    "/weapi/login/qrcode/unikey",
                    buildJsonObject {
                        put("type", 1)
                        put("noCheckToken", true)
                    }.toString(),
                    includeAuth = false,
                )
                val wObj = json.parseToJsonElement(wRaw).jsonObject
                val wKey = wObj.str("unikey")
                if (wObj["code"]?.jsonPrimitive?.intOrNull != 200 || wKey.isBlank()) {
                    error("获取登录二维码失败 (code=$code)")
                }
                return@runCatching QrSession(
                    unikey = wKey,
                    qrUrl = "https://music.163.com/login?codekey=$wKey",
                )
            }
            QrSession(
                unikey = unikey,
                qrUrl = "https://music.163.com/login?codekey=$unikey",
            )
        }
    }

    suspend fun pollQrLogin(unikey: String): Result<QrPollResult> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("type", 3)
                put("key", unikey)
            }.toString()
            val encrypted = NeteaseCrypto.eApiEncrypt("/api/login/qrcode/client/login", payload)
            val form = FormBody.Builder(StandardCharsets.UTF_8)
                .apply { encrypted.forEach { (k, v) -> add(k, v) } }
                .build()

            val req = Request.Builder()
                .url("https://interface.music.163.com/eapi/login/qrcode/client/login")
                .header("User-Agent", DESKTOP_UA)
                .header("Referer", "https://music.163.com/")
                .header("Cookie", buildCookieHeader(includeAuth = false))
                .post(form)
                .build()

            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val obj = json.parseToJsonElement(raw).jsonObject
                val code = obj["code"]?.jsonPrimitive?.intOrNull ?: -1
                val msg = obj.str("message").ifBlank { obj.str("msg") }
                val captured = linkedMapOf<String, String>()
                resp.headers("Set-Cookie").forEach { header ->
                    val pair = header.substringBefore(";").split("=", limit = 2)
                    if (pair.size == 2 && pair[0].isNotBlank() && pair[1].isNotBlank()) {
                        captured[pair[0].trim()] = pair[1].trim()
                    }
                }
                val refreshToken = resp.header("x-refresh-token").orEmpty().trim()
                if (captured["MUSIC_U"].isNullOrBlank() && refreshToken.isNotBlank()) {
                    captured["MUSIC_U"] = refreshToken
                }
                QrPollResult(
                    code = code,
                    message = msg,
                    nickname = obj.str("nickname"),
                    avatarUrl = normalizeHttps(obj.str("avatarUrl")),
                    cookies = captured,
                )
            }
        }
    }

    suspend fun verifyCookieAndFetchAccount(rawCookieOrMusicU: String): Result<NeteaseAccountInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val parsed = parseCookieString(rawCookieOrMusicU)
                val musicU = parsed["MUSIC_U"]
                    ?: rawCookieOrMusicU.trim().takeIf { !it.contains("=") && it.length > 30 }
                    ?: error("未检测到有效的 MUSIC_U 登录凭据")

                val merged = linkedMapOf<String, String>()
                merged.putAll(parsed)
                merged["MUSIC_U"] = musicU
                merged.putIfAbsent("os", PC_OS)
                if (merged["os"].equals(PC_OS, ignoreCase = true)) {
                    merged["appver"] = PC_APPVER
                } else {
                    merged.putIfAbsent("appver", PC_APPVER)
                }
                merged.putIfAbsent("osver", PC_OSVER)
                merged.putIfAbsent("channel", PC_CHANNEL)
                merged.putIfAbsent("deviceId", deviceId)

                val tempAccount = NeteaseAccountInfo(
                    cookieRaw = merged.entries.joinToString("; ") { "${it.key}=${it.value}" },
                    musicU = musicU,
                    csrf = merged["__csrf"].orEmpty(),
                )
                applyAccount(tempAccount)

                // Preheat __csrf if missing (NeriPlayer pattern)
                if (sessionCookies["__csrf"].isNullOrBlank()) {
                    preheatCsrf()
                }

                val raw = postWeApi("/weapi/w/nuser/account/get", "{}", includeAuth = true)
                val root = json.parseToJsonElement(raw).jsonObject
                val code = root["code"]?.jsonPrimitive?.intOrNull ?: -1
                val profile = root["profile"] as? JsonObject
                val accountObj = root["account"] as? JsonObject
                val uid = profile?.get("userId")?.jsonPrimitive?.longOrNull
                    ?: accountObj?.get("id")?.jsonPrimitive?.longOrNull
                    ?: 0L
                val isAnon = accountObj?.get("anonimousUser")?.jsonPrimitive?.booleanOrNull ?: false
                if (code != 200 || uid <= 0L || isAnon) {
                    error("登录态无效或已过期，请重新登录")
                }

                val nickname = profile?.str("nickname").orEmpty().ifBlank { "网易云用户" }
                val avatarUrl = normalizeHttps(profile?.str("avatarUrl").orEmpty())
                val vipType = profile?.get("vipType")?.jsonPrimitive?.intOrNull
                    ?: accountObj?.get("vipType")?.jsonPrimitive?.intOrNull ?: 0

                // Resolve user's liked playlist id (specialType == 5)
                val likedPlId = runCatching {
                    val plRaw = postWeApi(
                        "/weapi/user/playlist",
                        buildJsonObject {
                            put("uid", uid)
                            put("limit", 20)
                            put("offset", 0)
                            put("includeVideo", false)
                        }.toString(),
                        includeAuth = true,
                    )
                    val list = json.parseToJsonElement(plRaw).jsonObject["playlist"] as? JsonArray
                    list?.firstOrNull {
                        it.jsonObject["specialType"]?.jsonPrimitive?.intOrNull == 5
                    }?.jsonObject?.get("id")?.jsonPrimitive?.longOrNull ?: 0L
                }.getOrDefault(0L)

                val finalCsrf = sessionCookies["__csrf"].orEmpty()
                val cookieString = sessionCookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
                NeteaseAccountInfo(
                    userId = uid,
                    nickname = nickname,
                    avatarUrl = avatarUrl,
                    vipType = vipType,
                    cookieRaw = cookieString,
                    musicU = musicU,
                    csrf = finalCsrf,
                    likedPlaylistId = likedPlId,
                )
            }
        }

    // ===================================== USER SYNC & DISCOVERY =====================================

    suspend fun fetchUserLibrary(userId: Long): NeteaseUserLibrary = withContext(Dispatchers.IO) {
        if (userId <= 0L) return@withContext NeteaseUserLibrary(null, emptyList(), emptyList())
        val raw = postWeApi(
            "/weapi/user/playlist",
            buildJsonObject {
                put("uid", userId)
                put("limit", 100)
                put("offset", 0)
                put("includeVideo", true)
            }.toString(),
            includeAuth = true,
        )
        val arr = json.parseToJsonElement(raw).jsonObject["playlist"] as? JsonArray
            ?: return@withContext NeteaseUserLibrary(null, emptyList(), emptyList())

        var liked: MusicPlaylist? = null
        val created = mutableListOf<MusicPlaylist>()
        val collected = mutableListOf<MusicPlaylist>()

        for (el in arr) {
            val obj = el.jsonObject
            val id = obj.str("id")
            if (id.isBlank()) continue
            val specialType = obj["specialType"]?.jsonPrimitive?.intOrNull ?: 0
            val subscribed = obj["subscribed"]?.jsonPrimitive?.booleanOrNull ?: false
            val creatorObj = obj["creator"] as? JsonObject
            val creatorId = creatorObj?.get("userId")?.jsonPrimitive?.longOrNull ?: 0L
            val trackCount = obj["trackCount"]?.jsonPrimitive?.intOrNull ?: 0

            val playlist = MusicPlaylist(
                id = id,
                title = obj.str("name"),
                subtitle = "${trackCount}首 · 网易云同步",
                coverUrl = normalizeHttps(obj.str("coverImgUrl")),
                creator = creatorObj?.str("nickname").orEmpty().ifBlank { "网易云音乐" },
                playCount = obj["playCount"]?.jsonPrimitive?.longOrNull ?: 0L,
                trackCount = trackCount,
                platform = MusicPlatform.WY,
                isUserCreated = false,
                isSyncedNetease = true,
            )

            if (specialType == 5 && creatorId == userId && liked == null) {
                liked = playlist
            } else if (!subscribed && creatorId == userId) {
                created.add(playlist)
            } else {
                collected.add(playlist)
            }
        }
        NeteaseUserLibrary(liked, created, collected)
    }

    suspend fun fetchDailyRecommendSongs(): List<MusicTrack> = withContext(Dispatchers.IO) {
        if (!hasLogin()) return@withContext emptyList()
        val raw = postWeApi("/weapi/v3/discovery/recommend/songs", "{}", includeAuth = true)
        val root = json.parseToJsonElement(raw).jsonObject
        val dailySongs = root["data"]?.jsonObject?.get("dailySongs") as? JsonArray ?: return@withContext emptyList()
        dailySongs.mapNotNull { parseNeteaseSong(it.jsonObject) }
    }

    suspend fun fetchPersonalFm(): List<MusicTrack> = withContext(Dispatchers.IO) {
        if (!hasLogin()) return@withContext emptyList()
        val raw = postWeApi("/weapi/v1/radio/get", "{}", includeAuth = true)
        val arr = json.parseToJsonElement(raw).jsonObject["data"] as? JsonArray ?: return@withContext emptyList()
        arr.mapNotNull { parseNeteaseSong(it.jsonObject) }
    }

    suspend fun fetchPersonalizedNewSongs(limit: Int = 18): List<MusicTrack> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("https://music.163.com/api/personalized/newsong?limit=$limit")
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", DESKTOP_UA)
            .header("Cookie", buildCookieHeader(includeAuth = hasLogin()))
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val arr = json.parseToJsonElement(raw).jsonObject["result"] as? JsonArray ?: return@withContext emptyList()
            arr.mapNotNull { el ->
                val item = el.jsonObject
                val songObj = item["song"] as? JsonObject ?: return@mapNotNull null
                val pic = normalizeHttps(item.str("picUrl"))
                parseNeteaseSong(songObj, fallbackCover = pic)
            }
        }
    }

    suspend fun fetchRecommendedPlaylists(
        category: String = "全部",
        offset: Int = 0,
        limit: Int = 12,
    ): List<MusicPlaylist> = withContext(Dispatchers.IO) {
        val results = mutableListOf<MusicPlaylist>()

        // If logged in and requesting first default page, prepend personal daily recommended playlists
        if (hasLogin() && category == "全部" && offset == 0) {
            runCatching {
                val recRaw = postWeApi("/weapi/v1/discovery/recommend/resource", "{}", includeAuth = true)
                val recArr = json.parseToJsonElement(recRaw).jsonObject["recommend"] as? JsonArray
                recArr?.forEach { el ->
                    val obj = el.jsonObject
                    val id = obj.str("id")
                    if (id.isNotBlank()) {
                        results.add(
                            MusicPlaylist(
                                id = id,
                                title = obj.str("name"),
                                subtitle = obj.str("copywriter").ifBlank { "每日个性化推荐" },
                                coverUrl = normalizeHttps(obj.str("picUrl")),
                                creator = obj["creator"]?.jsonObject?.str("nickname").orEmpty().ifBlank { "网易云推荐" },
                                playCount = obj["playcount"]?.jsonPrimitive?.longOrNull ?: 0L,
                                trackCount = obj["trackCount"]?.jsonPrimitive?.intOrNull ?: 0,
                                platform = MusicPlatform.WY,
                            )
                        )
                    }
                }
            }
        }

        // Category hot playlists with dynamic offset so every refresh surfaces brand-new playlists
        val encodedCat = URLEncoder.encode(category, "UTF-8")
        val req = Request.Builder()
            .url("https://music.163.com/api/playlist/list?cat=$encodedCat&order=hot&offset=$offset&total=true&limit=$limit")
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", DESKTOP_UA)
            .header("Cookie", buildCookieHeader(includeAuth = hasLogin()))
            .get()
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val arr = json.parseToJsonElement(raw).jsonObject["playlists"] as? JsonArray
                arr?.forEach { el ->
                    val obj = el.jsonObject
                    val id = obj.str("id")
                    val count = obj["trackCount"]?.jsonPrimitive?.intOrNull ?: 0
                    if (id.isNotBlank() && count > 0) {
                        results.add(
                            MusicPlaylist(
                                id = id,
                                title = obj.str("name"),
                                subtitle = "${count}首 · $category",
                                coverUrl = normalizeHttps(obj.str("coverImgUrl")),
                                creator = obj["creator"]?.jsonObject?.str("nickname").orEmpty().ifBlank { "网易云歌单" },
                                playCount = obj["playCount"]?.jsonPrimitive?.longOrNull ?: 0L,
                                trackCount = count,
                                platform = MusicPlatform.WY,
                            )
                        )
                    }
                }
            }
        }
        results.distinctBy { it.id }
    }

    suspend fun fetchOfficialToplists(): List<MusicPlaylist> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("https://music.163.com/api/toplist")
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", DESKTOP_UA)
            .get()
            .build()

        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val arr = json.parseToJsonElement(raw).jsonObject["list"] as? JsonArray ?: return@withContext emptyList()
            arr.mapNotNull { el ->
                val obj = el.jsonObject
                val id = obj.str("id")
                val name = obj.str("name")
                if (id.isBlank() || name.isBlank()) return@mapNotNull null
                val freq = obj.str("updateFrequency").ifBlank { inferNeteaseChartFreq(name) }
                val count = obj["trackCount"]?.jsonPrimitive?.intOrNull ?: 0
                MusicPlaylist(
                    id = id,
                    title = name,
                    subtitle = "$freq · ${count}首",
                    coverUrl = normalizeHttps(obj.str("coverImgUrl")),
                    creator = "网易云官方榜",
                    playCount = obj["playCount"]?.jsonPrimitive?.longOrNull ?: 0L,
                    trackCount = count,
                    platform = MusicPlatform.WY,
                    updateFrequency = freq,
                )
            }
        }
    }

    /**
     * Loads tracks of ANY NetEase playlist/toplist via `/api/v6/playlist/detail`,
     * and hydrates ALL missing tracks from `trackIds` via batched POST `/api/v3/song/detail`
     * so large playlists (e.g. 200 / 600 / 1000+ songs) ALWAYS load in full and in exact order!
     */
    suspend fun fetchPlaylistTracks(playlistId: String, maxTracks: Int = Int.MAX_VALUE): List<MusicTrack> =
        withContext(Dispatchers.IO) {
            val requestN = if (maxTracks == Int.MAX_VALUE) 1000 else maxTracks.coerceIn(1, 1000)
            val form = FormBody.Builder(StandardCharsets.UTF_8)
                .add("id", playlistId)
                .add("n", requestN.toString())
                .add("s", "0")
                .build()
            val req = Request.Builder()
                .url("https://music.163.com/api/v6/playlist/detail")
                .header("Referer", "https://music.163.com/")
                .header("User-Agent", DESKTOP_UA)
                .header("Cookie", buildCookieHeader(includeAuth = hasLogin()))
                .post(form)
                .build()

            val raw = client.newCall(req).execute().use { it.body?.string().orEmpty() }
            val plObj = json.parseToJsonElement(raw).jsonObject["playlist"] as? JsonObject
                ?: return@withContext emptyList()

            val directTracks = (plObj["tracks"] as? JsonArray)
                ?.mapNotNull { parseNeteaseSong(it.jsonObject) }
                .orEmpty()

            val allTrackIds = (plObj["trackIds"] as? JsonArray)
                ?.mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.longOrNull }
                .orEmpty()
            val targetIds = if (maxTracks < Int.MAX_VALUE) allTrackIds.take(maxTracks) else allTrackIds

            if (targetIds.isEmpty()) {
                return@withContext if (maxTracks < Int.MAX_VALUE) directTracks.take(maxTracks) else directTracks
            }

            val trackById = LinkedHashMap<Long, MusicTrack>(targetIds.size)
            directTracks.forEach { t ->
                t.songId.toLongOrNull()?.let { id -> trackById[id] = t }
            }

            val missingIds = targetIds.filterNot { it in trackById }
            if (missingIds.isNotEmpty()) {
                val hydrated = runCatching { fetchSongsByIds(missingIds) }.getOrDefault(emptyList())
                hydrated.forEach { t ->
                    t.songId.toLongOrNull()?.let { id -> trackById[id] = t }
                }
            }

            val ordered = targetIds.mapNotNull { trackById[it] }
            if (ordered.size >= directTracks.size) ordered else directTracks
        }

    suspend fun fetchSongsByIds(ids: List<Long>): List<MusicTrack> = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext emptyList()
        val batches = ids.distinct().chunked(250)
        val collected = mutableListOf<MusicTrack>()

        // Fetch up to 4 batches concurrently via POST form body (avoids GET URL length limits!)
        for (wave in batches.chunked(4)) {
            val waveResults = coroutineScope {
                wave.map { batch ->
                    async {
                        runCatching { fetchSongsByIdsBatch(batch) }.getOrDefault(emptyList())
                    }
                }.awaitAll()
            }
            waveResults.forEach { collected.addAll(it) }
        }
        collected
    }

    private fun fetchSongsByIdsBatch(batch: List<Long>): List<MusicTrack> {
        if (batch.isEmpty()) return emptyList()
        val cParam = batch.joinToString(",", "[", "]") { """{"id":$it}""" }
        val form = FormBody.Builder(StandardCharsets.UTF_8)
            .add("c", cParam)
            .build()
        val req = Request.Builder()
            .url("https://music.163.com/api/v3/song/detail")
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", DESKTOP_UA)
            .header("Cookie", buildCookieHeader(includeAuth = hasLogin()))
            .post(form)
            .build()

        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val songs = json.parseToJsonElement(raw).jsonObject["songs"] as? JsonArray
                ?: return emptyList()
            return songs.mapNotNull { parseNeteaseSong(it.jsonObject) }
        }
    }

    suspend fun syncLikeSong(songId: Long, like: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (!hasLogin()) return@withContext false
        runCatching {
            val raw = postWeApi(
                "/weapi/radio/like",
                buildJsonObject {
                    put("alg", "itembased")
                    put("trackId", songId.toString())
                    put("like", like)
                    put("time", "3")
                }.toString(),
                includeAuth = true,
            )
            json.parseToJsonElement(raw).jsonObject["code"]?.jsonPrimitive?.intOrNull == 200
        }.getOrDefault(false)
    }

    suspend fun fetchHotSearchKeywords(limit: Int = 16): List<String> = withContext(Dispatchers.IO) {
        // Primary: real-time trending hot search list (/api/hotsearchlist/get)
        val primary = runCatching {
            val req = Request.Builder()
                .url("https://music.163.com/api/hotsearchlist/get")
                .header("Referer", "https://music.163.com/")
                .header("User-Agent", DESKTOP_UA)
                .post(FormBody.Builder(StandardCharsets.UTF_8).build())
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val arr = json.parseToJsonElement(raw).jsonObject["data"] as? JsonArray ?: return@use emptyList()
                arr.mapNotNull { it.jsonObject.str("searchWord").trim().takeIf(String::isNotBlank) }
                    .distinct()
                    .take(limit)
            }
        }.getOrDefault(emptyList())
        if (primary.isNotEmpty()) return@withContext primary

        // Fallback: /api/search/hot?type=1111
        runCatching {
            val req = Request.Builder()
                .url("https://music.163.com/api/search/hot?type=1111")
                .header("Referer", "https://music.163.com/")
                .header("User-Agent", DESKTOP_UA)
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val arr = json.parseToJsonElement(raw).jsonObject["result"]?.jsonObject
                    ?.get("hots") as? JsonArray ?: return@use emptyList()
                arr.mapNotNull { it.jsonObject.str("first").trim().takeIf(String::isNotBlank) }
                    .distinct()
                    .take(limit)
            }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchLyrics(songId: String): List<LyricLine> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("https://music.163.com/api/song/lyric?id=$songId&lv=1&tv=1&rv=1")
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", DESKTOP_UA)
            .header("Cookie", buildCookieHeader(includeAuth = hasLogin()))
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val root = json.parseToJsonElement(raw).jsonObject
            val lrc = root["lrc"]?.jsonObject?.str("lyric").orEmpty()
            val tlrc = root["tlyric"]?.jsonObject?.str("lyric").orEmpty()
            LrcParser.parse(lrc, tlrc)
        }
    }

    // ===================================== SONG COMMENTS (READ / POST / LIKE) =====================================

    suspend fun fetchSongComments(
        songId: String,
        limit: Int = 20,
        offset: Int = 0,
    ): Result<SongCommentsPage> = withContext(Dispatchers.IO) {
        runCatching {
            val threadId = "R_SO_4_$songId"
            val req = Request.Builder()
                .url("https://music.163.com/api/v1/resource/comments/$threadId?limit=$limit&offset=$offset")
                .header("Referer", "https://music.163.com/")
                .header("User-Agent", DESKTOP_UA)
                .header("Cookie", buildCookieHeader(includeAuth = hasLogin()))
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val root = json.parseToJsonElement(raw).jsonObject
                val code = root["code"]?.jsonPrimitive?.intOrNull ?: -1
                if (code != 200) {
                    error("评论加载失败 (code=$code)")
                }
                val total = root["total"]?.jsonPrimitive?.intOrNull ?: 0
                val hasMore = root["more"]?.jsonPrimitive?.booleanOrNull ?: false
                val hot = (root["hotComments"] as? JsonArray)
                    ?.mapNotNull { parseNeteaseComment(it.jsonObject) }
                    .orEmpty()
                val latest = (root["comments"] as? JsonArray)
                    ?.mapNotNull { parseNeteaseComment(it.jsonObject) }
                    .orEmpty()
                SongCommentsPage(
                    neteaseSongId = songId,
                    total = total,
                    hotComments = hot,
                    comments = latest,
                    hasMore = hasMore,
                )
            }
        }
    }

    suspend fun postSongComment(
        songId: String,
        content: String,
        replyCommentId: Long? = null,
    ): Result<SongComment?> = withContext(Dispatchers.IO) {
        runCatching {
            if (!hasLogin()) error("请先登录网易云音乐账号后再发表评论")
            val trimmed = content.trim()
            if (trimmed.isEmpty()) error("评论内容不能为空")
            ensureServerCookies()

            val threadId = "R_SO_4_$songId"
            val action = if (replyCommentId != null && replyCommentId > 0L) "reply" else "add"

            // 1. Primary path: Native EAPI with persistent deviceId & consistent desktop client headers
            val eapiPath = "/eapi/resource/comments/$action"
            var eapiHeader = buildEApiHeaderObject(includeAuth = true)
            var eapiPayload = buildJsonObject {
                put("threadId", threadId)
                put("content", trimmed)
                if (replyCommentId != null && replyCommentId > 0L) {
                    put("commentId", replyCommentId)
                }
                put("header", eapiHeader)
            }.toString()

            var eapiRoot = runCatching {
                json.parseToJsonElement(
                    postEApi(eapiPath, eapiPayload, includeAuth = true, eapiHeader = eapiHeader)
                ).jsonObject
            }.getOrNull()

            if (eapiRoot?.get("code")?.jsonPrimitive?.intOrNull == 301) {
                preheatCsrf()
                eapiHeader = buildEApiHeaderObject(includeAuth = true)
                eapiPayload = buildJsonObject {
                    put("threadId", threadId)
                    put("content", trimmed)
                    if (replyCommentId != null && replyCommentId > 0L) {
                        put("commentId", replyCommentId)
                    }
                    put("header", eapiHeader)
                }.toString()
                eapiRoot = runCatching {
                    json.parseToJsonElement(
                        postEApi(eapiPath, eapiPayload, includeAuth = true, eapiHeader = eapiHeader)
                    ).jsonObject
                }.getOrNull()
            }

            if (eapiRoot?.get("code")?.jsonPrimitive?.intOrNull == 200) {
                val cmtObj = eapiRoot["comment"] as? JsonObject
                return@runCatching cmtObj?.let { parseNeteaseComment(it) }
            }

            // 2. Fallback path: WEAPI (useful when session cookies originated from WebView web login)
            val weapiPath = "/weapi/resource/comments/$action"
            val weapiPayload = buildJsonObject {
                put("threadId", threadId)
                put("content", trimmed)
                if (replyCommentId != null && replyCommentId > 0L) {
                    put("commentId", replyCommentId)
                }
            }.toString()

            var weapiRoot = runCatching {
                json.parseToJsonElement(postWeApi(weapiPath, weapiPayload, includeAuth = true)).jsonObject
            }.getOrNull()

            if (weapiRoot?.get("code")?.jsonPrimitive?.intOrNull == 301) {
                preheatCsrf()
                weapiRoot = runCatching {
                    json.parseToJsonElement(postWeApi(weapiPath, weapiPayload, includeAuth = true)).jsonObject
                }.getOrNull()
            }

            if (weapiRoot?.get("code")?.jsonPrimitive?.intOrNull == 200) {
                val cmtObj = weapiRoot["comment"] as? JsonObject
                return@runCatching cmtObj?.let { parseNeteaseComment(it) }
            }

            val bestErrorRoot = eapiRoot ?: weapiRoot
            error(formatNeteaseWriteError(bestErrorRoot, "发表评论失败"))
        }
    }

    suspend fun toggleCommentLike(
        songId: String,
        commentId: Long,
        like: Boolean,
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            if (!hasLogin()) error("请先登录网易云音乐账号后再点赞")
            ensureServerCookies()

            val action = if (like) "like" else "unlike"
            val threadId = "R_SO_4_$songId"

            // 1. Primary path: Native EAPI with persistent deviceId & consistent client headers
            val eapiPath = "/eapi/v1/comment/$action"
            var eapiHeader = buildEApiHeaderObject(includeAuth = true)
            var eapiPayload = buildJsonObject {
                put("threadId", threadId)
                put("commentId", commentId)
                put("header", eapiHeader)
            }.toString()

            var eapiRoot = runCatching {
                json.parseToJsonElement(
                    postEApi(eapiPath, eapiPayload, includeAuth = true, eapiHeader = eapiHeader)
                ).jsonObject
            }.getOrNull()

            if (eapiRoot?.get("code")?.jsonPrimitive?.intOrNull == 301) {
                preheatCsrf()
                eapiHeader = buildEApiHeaderObject(includeAuth = true)
                eapiPayload = buildJsonObject {
                    put("threadId", threadId)
                    put("commentId", commentId)
                    put("header", eapiHeader)
                }.toString()
                eapiRoot = runCatching {
                    json.parseToJsonElement(
                        postEApi(eapiPath, eapiPayload, includeAuth = true, eapiHeader = eapiHeader)
                    ).jsonObject
                }.getOrNull()
            }

            if (eapiRoot?.get("code")?.jsonPrimitive?.intOrNull == 200) {
                return@runCatching true
            }

            // 2. Fallback path: WEAPI
            val weapiPath = "/weapi/v1/comment/$action"
            val weapiPayload = buildJsonObject {
                put("threadId", threadId)
                put("commentId", commentId)
            }.toString()

            var weapiRoot = runCatching {
                json.parseToJsonElement(postWeApi(weapiPath, weapiPayload, includeAuth = true)).jsonObject
            }.getOrNull()

            if (weapiRoot?.get("code")?.jsonPrimitive?.intOrNull == 301) {
                preheatCsrf()
                weapiRoot = runCatching {
                    json.parseToJsonElement(postWeApi(weapiPath, weapiPayload, includeAuth = true)).jsonObject
                }.getOrNull()
            }

            if (weapiRoot?.get("code")?.jsonPrimitive?.intOrNull == 200) {
                return@runCatching true
            }

            val bestErrorRoot = eapiRoot ?: weapiRoot
            error(formatNeteaseWriteError(bestErrorRoot, "点赞操作失败"))
        }
    }

    internal fun formatNeteaseWriteError(root: JsonObject?, defaultPrefix: String): String {
        if (root == null) return "$defaultPrefix，请检查网络连接"
        val code = root["code"]?.jsonPrimitive?.intOrNull ?: -1
        val dialogObj = (root["data"] as? JsonObject)?.get("dialog") as? JsonObject
        val dialogMsg = dialogObj?.str("subtitle")?.ifBlank { dialogObj.str("title") }.orEmpty()
        val rawMsg = listOf(
            root.str("msg"),
            root.str("message"),
            dialogMsg,
        ).firstOrNull { it.isNotBlank() }.orEmpty()

        val isRiskControl = code in setOf(-460, -462, 405, 406, 250) ||
            rawMsg.contains("安全") ||
            rawMsg.contains("切换设备") ||
            rawMsg.contains("风控") ||
            rawMsg.contains("异常") ||
            rawMsg.contains("Cheating", ignoreCase = true)

        return if (isRiskControl) {
            val detail = rawMsg.ifBlank { "为了安全使用，请切换设备尝试" }
            "网易云官方安全风控限制（$detail），可重新网页登录或前往网易云官方 App 操作"
        } else if (rawMsg.isNotBlank()) {
            rawMsg
        } else {
            "$defaultPrefix (code=$code)"
        }
    }

    // ===================================== DIRECT OFFICIAL PLAYBACK URL =====================================

    /**
     * Direct NetEase EAPI `/eapi/song/enhance/player/url/v1` playback URL resolver.
     * - Returns full track URLs in ~150-300ms when logged in (including Black Vinyl VIP & FLAC!)
     * - Detects 30s VIP preview clips (`freeTrialInfo != null`) and returns null so the caller
     *   can cleanly unlock via backup sources instead of playing a 30-second snippet!
     */
    suspend fun resolveOfficialPlayUrl(
        songId: String,
        quality: AudioQuality,
        allowFreeTrial: Boolean = false,
    ): ResolvedStream? = withContext(Dispatchers.IO) {
        val idLong = songId.toLongOrNull() ?: return@withContext null

        suspend fun attempt(level: String): ResolvedStream? {
            val encodeType = if (level == "lossless") "flac" else "mp3"
            val eapiHeader = buildEApiHeaderObject(includeAuth = hasLogin())
            val payload = buildJsonObject {
                put("ids", "[$idLong]")
                put("level", level)
                put("encodeType", encodeType)
                put("header", eapiHeader)
            }.toString()

            var raw = runCatching {
                postEApi("/eapi/song/enhance/player/url/v1", payload, includeAuth = hasLogin(), eapiHeader = eapiHeader)
            }.getOrElse {
                // Retry with HTTP/1.1 on transient HTTP/2 stream resets (NeriPlayer pattern)
                runCatching {
                    postEApi("/eapi/song/enhance/player/url/v1", payload, includeAuth = hasLogin(), forceHttp1 = true, eapiHeader = eapiHeader)
                }.getOrNull()
            } ?: return null

            var root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
            if (root["code"]?.jsonPrimitive?.intOrNull == 301 && hasLogin()) {
                preheatCsrf()
                val retryHeader = buildEApiHeaderObject(includeAuth = true)
                val retryPayload = buildJsonObject {
                    put("ids", "[$idLong]")
                    put("level", level)
                    put("encodeType", encodeType)
                    put("header", retryHeader)
                }.toString()
                raw = runCatching {
                    postEApi("/eapi/song/enhance/player/url/v1", retryPayload, includeAuth = true, eapiHeader = retryHeader)
                }.getOrNull() ?: return null
                root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
            }

            val first = (root["data"] as? JsonArray)?.firstOrNull()?.jsonObject ?: return null
            val url = normalizeHttps(first.str("url"))
            if (!url.startsWith("http")) return null

            // Detect 30s VIP preview clip (Mooic & NeriPlayer safeguard!)
            val freeTrialInfo = first["freeTrialInfo"]
            val isTrial = (freeTrialInfo != null && freeTrialInfo.toString() != "null") ||
                url.contains("musicrep-ts")
            if (isTrial && !allowFreeTrial) {
                return null
            }

            val brBps = first["br"]?.jsonPrimitive?.intOrNull ?: 0
            val brKbps = if (brBps > 1000) brBps / 1000 else brBps
            val actualLevel = first.str("level")
            val badge = when {
                actualLevel == "lossless" || actualLevel == "hires" || brKbps >= 700 -> "SQ"
                brKbps >= 300 -> "320K"
                else -> "HQ"
            }
            val labelPrefix = if (hasLogin()) "网易云官方" else "网易云直连"
            return ResolvedStream(
                url = url,
                qualityLabel = badge,
                sourceLabel = "$labelPrefix · $badge",
                bitrate = if (brKbps > 0) brKbps else quality.bitrate,
                isOfficialDirect = true,
            )
        }

        // Try requested level, then graceful downgrade from lossless -> exhigh -> standard
        val levelsToTry = when (quality) {
            AudioQuality.LOSSLESS_FLAC -> listOf("lossless", "exhigh")
            AudioQuality.HIGH_320K -> listOf("exhigh", "standard")
            AudioQuality.STANDARD_128K -> listOf("standard")
        }
        for (lvl in levelsToTry) {
            val resolved = attempt(lvl)
            if (resolved != null) return@withContext resolved
        }
        null
    }

    // ===================================== HTTP & CRYPTO INTERNALS =====================================

    private fun ensureServerCookies() {
        if (sessionCookies["__csrf"].isNullOrBlank() || sessionCookies["NMTID"].isNullOrBlank()) {
            preheatCsrf()
        }
    }

    private fun preheatCsrf() {
        runCatching {
            val req = Request.Builder()
                .url("https://music.163.com/")
                .header("User-Agent", DESKTOP_UA)
                .header("Cookie", buildCookieHeader(includeAuth = true))
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                captureSetCookies(resp.headers("Set-Cookie"))
            }
        }
    }

    private fun postWeApi(path: String, jsonPayload: String, includeAuth: Boolean): String {
        val csrf = if (includeAuth) sessionCookies["__csrf"].orEmpty() else ""
        val payloadWithCsrf = if (jsonPayload == "{}") {
            """{"csrf_token":"$csrf"}"""
        } else {
            jsonPayload.removeSuffix("}") + ""","csrf_token":"$csrf"}"""
        }
        val encrypted = NeteaseCrypto.weApiEncrypt(payloadWithCsrf)
        val form = FormBody.Builder(StandardCharsets.UTF_8)
            .apply { encrypted.forEach { (k, v) -> add(k, v) } }
            .build()

        val url = "https://music.163.com$path?csrf_token=${URLEncoder.encode(csrf, "UTF-8")}"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", DESKTOP_UA)
            .header("Referer", "https://music.163.com/")
            .header("Origin", "https://music.163.com")
            .header("Cookie", buildCookieHeader(includeAuth))
            .post(form)
            .build()

        client.newCall(req).execute().use { resp ->
            captureSetCookies(resp.headers("Set-Cookie"))
            return resp.body?.string().orEmpty()
        }
    }

    private fun postEApi(
        path: String,
        jsonPayload: String,
        includeAuth: Boolean,
        forceHttp1: Boolean = false,
        eapiHeader: JsonObject? = null,
    ): String {
        val encrypted = NeteaseCrypto.eApiEncrypt(path, jsonPayload)
        val form = FormBody.Builder(StandardCharsets.UTF_8)
            .apply { encrypted.forEach { (k, v) -> add(k, v) } }
            .build()

        val cookieHeader = if (eapiHeader != null) {
            buildEApiCookieHeader(eapiHeader)
        } else {
            buildCookieHeader(includeAuth)
        }

        val req = Request.Builder()
            .url("https://interface.music.163.com$path")
            .header("User-Agent", EAPI_DESKTOP_UA)
            .header("Referer", "https://music.163.com/")
            .header("Cookie", cookieHeader)
            .post(form)
            .build()

        val http = if (forceHttp1) http1Client else client
        http.newCall(req).execute().use { resp ->
            captureSetCookies(resp.headers("Set-Cookie"))
            return resp.body?.string().orEmpty()
        }
    }

    private fun buildEApiHeaderObject(includeAuth: Boolean = hasLogin()): JsonObject {
        val nowMs = System.currentTimeMillis()
        val activeOs = sessionCookies["os"]?.ifBlank { PC_OS } ?: PC_OS
        val activeAppver = sessionCookies["appver"]?.ifBlank { PC_APPVER } ?: PC_APPVER
        val activeOsver = sessionCookies["osver"]?.ifBlank { PC_OSVER } ?: PC_OSVER
        val activeChannel = sessionCookies["channel"]?.ifBlank { PC_CHANNEL } ?: PC_CHANNEL
        val activeDevId = sessionCookies["deviceId"]?.ifBlank { deviceId } ?: deviceId
        val realNmtid = sessionCookies["NMTID"].orEmpty()

        return buildJsonObject {
            put("osver", activeOsver)
            put("deviceId", activeDevId)
            put("os", activeOs)
            put("appver", activeAppver)
            put("versioncode", "140")
            put("mobilename", "")
            put("buildver", (nowMs / 1000L).toString())
            put("resolution", "1920x1080")
            put("__csrf", if (includeAuth) sessionCookies["__csrf"].orEmpty() else "")
            put("channel", activeChannel)
            put("requestId", "${nowMs}_${Random.nextInt(1000, 9999)}")
            if (includeAuth && hasLogin()) {
                put("MUSIC_U", sessionCookies["MUSIC_U"].orEmpty())
            }
            if (realNmtid.isNotBlank()) {
                put("NMTID", realNmtid)
            }
        }
    }

    private fun buildEApiCookieHeader(eapiHeader: JsonObject): String =
        eapiHeader.entries.joinToString("; ") { (k, v) ->
            val raw = runCatching { v.jsonPrimitive.content }.getOrDefault("")
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(raw, "UTF-8")}"
        }

    private fun buildCookieHeader(includeAuth: Boolean): String {
        val map = if (includeAuth) {
            sessionCookies
        } else {
            sessionCookies.filterKeys { it != "MUSIC_U" && it != "__csrf" }
        }
        return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    private fun captureSetCookies(headers: List<String>) {
        if (headers.isEmpty()) return
        val updated = LinkedHashMap(sessionCookies)
        headers.forEach { header ->
            val pair = header.substringBefore(";").split("=", limit = 2)
            if (pair.size == 2) {
                val k = pair[0].trim()
                val v = pair[1].trim()
                if (k.isNotBlank() && v.isNotBlank()) {
                    updated[k] = v
                }
            }
        }
        sessionCookies = updated
    }

    fun parseCookieString(raw: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        raw.split(";", "\n").forEach { segment ->
            val trimmed = segment.trim()
            val eqIdx = trimmed.indexOf('=')
            if (eqIdx > 0) {
                val key = trimmed.substring(0, eqIdx).trim()
                val value = trimmed.substring(eqIdx + 1).trim()
                if (key.isNotBlank() && value.isNotBlank()) {
                    result[key] = value
                }
            }
        }
        return result
    }

    private fun parseNeteaseSong(item: JsonObject, fallbackCover: String = ""): MusicTrack? {
        val id = item.str("id")
        if (id.isBlank()) return null
        val title = item.str("name")
        if (title.isBlank()) return null
        val artists = ((item["ar"] ?: item["artists"]) as? JsonArray)
            ?.mapNotNull { it.jsonObject.str("name").takeIf(String::isNotBlank) }
            ?.joinToString(" / ").orEmpty()
        val albumObj = (item["al"] ?: item["album"]) as? JsonObject
        val rawPic = normalizeHttps(albumObj?.str("picUrl").orEmpty().ifBlank { fallbackCover })
        val cover = if (rawPic.isNotBlank() && !rawPic.contains("param=")) "$rawPic?param=500y500" else rawPic
        val dt = item["dt"]?.jsonPrimitive?.longOrNull
            ?: item["duration"]?.jsonPrimitive?.longOrNull ?: 0L
        val hasSq = item["sq"] != null && item["sq"].toString() != "null"
        return MusicTrack(
            id = "wy:$id",
            platform = MusicPlatform.WY,
            songId = id,
            title = title,
            artist = artists.ifBlank { "未知歌手" },
            album = albumObj?.str("name").orEmpty(),
            coverUrl = cover,
            durationMs = dt,
            qualityBadge = if (hasSq) "SQ" else "320K",
        )
    }

    private fun parseNeteaseComment(obj: JsonObject): SongComment? {
        val commentId = obj["commentId"]?.jsonPrimitive?.longOrNull ?: return null
        val content = obj.str("content").trim()
        if (content.isBlank()) return null
        val userObj = obj["user"] as? JsonObject
        val userId = userObj?.get("userId")?.jsonPrimitive?.longOrNull ?: 0L
        val nickname = userObj?.str("nickname").orEmpty().ifBlank { "云村乐迷" }
        val rawAvatar = normalizeHttps(userObj?.str("avatarUrl").orEmpty())
        val avatar = if (rawAvatar.isNotBlank() && !rawAvatar.contains("param=")) "$rawAvatar?param=120y120" else rawAvatar
        val timeMs = obj["time"]?.jsonPrimitive?.longOrNull ?: System.currentTimeMillis()
        val timeStr = obj.str("timeStr").ifBlank { formatCommentTime(timeMs) }
        val ipLoc = (obj["ipLocation"] as? JsonObject)?.str("location").orEmpty()
        val likedCount = obj["likedCount"]?.jsonPrimitive?.intOrNull ?: 0
        val liked = obj["liked"]?.jsonPrimitive?.booleanOrNull ?: false

        val firstReply = (obj["beReplied"] as? JsonArray)?.firstOrNull() as? JsonObject
        val repliedUser = (firstReply?.get("user") as? JsonObject)?.str("nickname").orEmpty()
        val repliedContent = firstReply?.str("content").orEmpty()

        return SongComment(
            commentId = commentId,
            userId = userId,
            nickname = nickname,
            avatarUrl = avatar,
            content = content,
            timeMs = timeMs,
            timeStr = timeStr,
            ipLocation = ipLoc,
            likedCount = likedCount,
            liked = liked,
            repliedUser = repliedUser,
            repliedContent = repliedContent,
        )
    }

    private fun formatCommentTime(timeMs: Long): String {
        val diff = System.currentTimeMillis() - timeMs
        return when {
            diff < 60_000L -> "刚刚"
            diff < 3_600_000L -> "${diff / 60_000L}分钟前"
            diff < 86_400_000L -> "${diff / 3_600_000L}小时前"
            else -> {
                val cal = java.util.Calendar.getInstance().apply { timeInMillis = timeMs }
                val y = cal.get(java.util.Calendar.YEAR)
                val m = cal.get(java.util.Calendar.MONTH) + 1
                val d = cal.get(java.util.Calendar.DAY_OF_MONTH)
                "$y-${m.toString().padStart(2, '0')}-${d.toString().padStart(2, '0')}"
            }
        }
    }

    private fun inferNeteaseChartFreq(name: String): String = when {
        name.contains("飙升") || name.contains("新歌") || name.contains("热歌") -> "每天更新"
        name.contains("原创") -> "每周四更新"
        name.contains("欧美") || name.contains("日语") || name.contains("韩语") || name.contains("说唱") -> "每周更新"
        else -> "定期更新"
    }

    private fun normalizeHttps(url: String): String {
        val trimmed = url.trim()
        return if (trimmed.startsWith("http://")) trimmed.replaceFirst("http://", "https://") else trimmed
    }

    private fun JsonObject.str(key: String): String {
        val el: JsonElement = this[key] ?: return ""
        return runCatching { (el as? JsonPrimitive)?.content ?: el.jsonPrimitive.content }.getOrDefault("")
    }
}
