package com.lumina.music

import com.lumina.music.data.lx.LxCryptoUtils
import com.lumina.music.data.lx.LxJsRuntime
import com.lumina.music.data.lx.LxMusicSourceEngine
import com.lumina.music.data.lx.LxRuntimeInitInfo
import com.lumina.music.data.lx.LxScriptStorage
import com.lumina.music.data.lyrics.LrcParser
import com.lumina.music.data.model.ActiveSourceMode
import com.lumina.music.data.model.AudioQuality
import com.lumina.music.data.model.HomeFeedSource
import com.lumina.music.data.model.LxScriptSource
import com.lumina.music.data.model.LxSourceConfig
import com.lumina.music.data.model.MusicPlatform
import com.lumina.music.data.model.MusicTrack
import com.lumina.music.data.netease.NeteaseCrypto
import com.lumina.music.data.netease.NeteaseOfficialClient
import com.lumina.music.data.repo.MusicRepository
import com.lumina.music.ui.screens.formatSleepCountdown
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class LuminaUnitTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val httpClient = OkHttpClient()

    @Test
    fun lrcParser_parsesBilingualLyricsAndMatchesActiveLine() {
        val raw = """
            [ti:春を告げる]
            [ar:yama]
            [00:01.75]深夜東京の六畳半夢を見てた
            [00:06.06]灯りの灯らない蛍光灯
            [00:08.03]明日には消えてる電脳城に
        """.trimIndent()
        val trans = """
            [00:01.80]在深夜东京的六叠半房间做着梦
            [00:06.10]点不亮的荧光灯
            [00:08.05]在逐渐消失于未来的电脑城中
        """.trimIndent()

        val lines = LrcParser.parse(raw, trans)
        assertEquals(3, lines.size)
        assertEquals("深夜東京の六畳半夢を見てた", lines[0].text)
        assertEquals("在深夜东京的六叠半房间做着梦", lines[0].translation)
        assertEquals("在逐渐消失于未来的电脑城中", lines[2].translation)

        assertEquals(0, LrcParser.findActiveIndex(lines, 2_000L))
        assertEquals(1, LrcParser.findActiveIndex(lines, 6_500L))
        assertEquals(2, LrcParser.findActiveIndex(lines, 9_000L))
    }

    @Test
    fun lxEngine_defaultsToCcnetAndSanitizesLegacyHuibq() {
        val defaultCfg = LxSourceConfig()
        assertEquals(1, defaultCfg.sources.size)
        assertEquals(LxSourceConfig.DEFAULT_CCNET_ID, defaultCfg.activeSourceId)
        assertEquals("CCNET-quiet", defaultCfg.activeSource()?.name)
        assertEquals(LxSourceConfig.DEFAULT_CCNET_URL, defaultCfg.activeSource()?.scriptUrl)

        val legacyCfg = LxSourceConfig(
            sources = listOf(
                LxScriptSource(
                    id = "legacy_huibq",
                    name = "Huibq_lxmusic源",
                    scriptUrl = "https://fastly.jsdelivr.net/gh/Huibq/keep-alive/render_api.js",
                )
            ),
            activeSourceId = "legacy_huibq",
            name = "Huibq 洛雪音源",
            apiBaseUrl = "https://lxmusicapi.onrender.com",
        ).sanitized()
        assertEquals(LxSourceConfig.DEFAULT_CCNET_ID, legacyCfg.activeSourceId)
        assertTrue(legacyCfg.sources.none { it.name.contains("Huibq", ignoreCase = true) })
        assertEquals("CCNET-quiet", legacyCfg.activeSource()?.name)

        val headerSample = """
            /**
             * @name CCNET-quiet
             * @description 合并 27 个明文音源，同平台多源自动切换
             * @version 3.7.0
             * @author CCNET
             */
            globalThis.lx.on(globalThis.lx.EVENT_NAMES.request, async () => {});
        """.trimIndent()
        val engine = LxMusicSourceEngine(httpClient, json)
        val meta = engine.parseScriptMetadata(headerSample)
        assertEquals("CCNET-quiet", meta.name)
        assertEquals("3.7.0", meta.version)
        assertEquals("CCNET", meta.author)
        assertTrue(meta.supportedSources.containsAll(listOf("wy", "tx", "kw")))
    }

    @Test
    fun lxCryptoUtils_md5AesAndZlibRoundtrip() {
        assertEquals("5d41402abc4b2a76b9719d911017c592", LxCryptoUtils.md5("hello"))
        val plainB64 = LxCryptoUtils.strToBase64("lumina-music-test")
        val keyB64 = LxCryptoUtils.strToBase64("1234567890abcdef")
        val ivB64 = LxCryptoUtils.strToBase64("abcdef1234567890")
        val cbc = LxCryptoUtils.aesEncryptBase64(plainB64, "aes-128-cbc", keyB64, ivB64)
        val ecb = LxCryptoUtils.aesEncryptBase64(plainB64, "aes-128-ecb", keyB64, "")
        assertTrue(LxCryptoUtils.decodeBase64(cbc).size == 32)
        assertTrue(LxCryptoUtils.decodeBase64(ecb).size == 32)

        val deflated = LxCryptoUtils.zlibDeflateBase64(plainB64)
        val inflated = String(LxCryptoUtils.decodeBase64(LxCryptoUtils.zlibInflateBase64(deflated)), Charsets.UTF_8)
        assertEquals("lumina-music-test", inflated)
    }

    @Test
    fun lxRouting_lxAggregateModeUsesSelectedSourceAndDistinctPillLabels() = runBlocking {
        val tempDir = Files.createTempDirectory("lumina_lx_test").toFile()
        try {
            val storage = LxScriptStorage(tempDir)
            storage.saveScript(LxSourceConfig.DEFAULT_CCNET_ID, "/* ccnet mock */ globalThis.lx.on('request',()=>{});")
            storage.saveScript("custom_star", "/* star mock */ globalThis.lx.on('request',()=>{});")

            val fakeRuntime = object : LxJsRuntime {
                override suspend fun ensureLoaded(source: LxScriptSource, scriptText: String) =
                    Result.success(LxRuntimeInitInfo(source.id, listOf("wy", "tx", "kw"), 12L))

                override suspend fun resolveMusicUrl(
                    source: LxScriptSource,
                    scriptText: String,
                    track: MusicTrack,
                    quality: AudioQuality,
                    timeoutMs: Long,
                ): Result<String> {
                    val ext = if (source.id == "custom_star" && quality == AudioQuality.LOSSLESS_FLAC) "flac" else "mp3"
                    return Result.success("https://cdn.${source.id}.example/${track.platform.code}/${track.songId}.$ext")
                }

                override fun invalidateLoadedScript(sourceId: String?) = Unit
            }

            val engine = LxMusicSourceEngine(httpClient, json, storage, fakeRuntime)
            val client = NeteaseOfficialClient(httpClient, json)
            val repo = MusicRepository(httpClient, json, engine, client)

            val ccnet = LxSourceConfig.defaultCcnetSource()
            val star = LxScriptSource(id = "custom_star", name = "星辰音源", version = "1.0.0")
            val cfgCcnet = LxSourceConfig(
                sources = listOf(ccnet, star),
                activeSourceId = ccnet.id,
                preferredQuality = AudioQuality.HIGH_320K,
            )

            val wyTrack = MusicTrack("wy:1330348068", MusicPlatform.WY, "1330348068", "起风了", "买辣椒也用券")
            val txTrack = MusicTrack("tx:0039MnYb0qxYhV", MusicPlatform.TX, "0039MnYb0qxYhV", "晴天", "周杰伦")

            val wyStream = repo.resolvePlayableUrl(wyTrack, ActiveSourceMode.LX_AGGREGATE, cfgCcnet, AudioQuality.HIGH_320K).getOrThrow()
            assertTrue(wyStream.isFromLxPrimary)
            assertFalse(wyStream.isOfficialDirect)
            assertEquals("洛雪·CCNET(网易云) · 320K", wyStream.sourceLabel)
            assertTrue(wyStream.url.contains("builtin_ccnet"))

            val txStream = repo.resolvePlayableUrl(txTrack, ActiveSourceMode.LX_AGGREGATE, cfgCcnet, AudioQuality.HIGH_320K).getOrThrow()
            assertEquals("洛雪·CCNET(QQ) · 320K", txStream.sourceLabel)

            // Switch active LX source to Star and ensure cache isolates by activeSourceId + updates label!
            val cfgStar = cfgCcnet.copy(activeSourceId = star.id, preferredQuality = AudioQuality.LOSSLESS_FLAC)
            val starStream = repo.resolvePlayableUrl(wyTrack, ActiveSourceMode.LX_AGGREGATE, cfgStar, AudioQuality.LOSSLESS_FLAC).getOrThrow()
            assertEquals("洛雪·星辰(网易云) · SQ", starStream.sourceLabel)
            assertTrue(starStream.url.contains("custom_star"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun lxEngine_liveFetchesDefaultCcnetScript() = runBlocking {
        val engine = LxMusicSourceEngine(httpClient, json)
        val res = engine.fetchRemoteScript(
            url = LxSourceConfig.DEFAULT_CCNET_URL,
            fallbackUrl = LxSourceConfig.DEFAULT_CCNET_FALLBACK_URL,
        )
        assertTrue("Expected live CCNET.js download to succeed, got: ${res.exceptionOrNull()}", res.isSuccess)
        val (script, meta) = res.getOrThrow()
        assertTrue("Expected CCNET.js > 100KB, got ${script.length}", script.length > 100_000)
        assertTrue("Expected CCNET name, got ${meta.name}", meta.name.contains("CCNET", ignoreCase = true))
    }

    @Test
    fun lxEngine_executesCustomLxJsScriptViaRhinoBridge() {
        val mockLxScript = """
            const { EVENT_NAMES, on, send } = globalThis.lx;
            on(EVENT_NAMES.request, ({ action, source, info }) => {
              if (action === 'musicUrl') {
                return Promise.resolve('https://cdn.example.com/' + source + '/' + info.musicInfo.songmid + '/' + info.type + '.mp3');
              }
              return Promise.reject('unsupported');
            });
            send(EVENT_NAMES.inited, { status: true, sources: { tx: { actions: ['musicUrl'] } } });
        """.trimIndent()

        val engine = LxMusicSourceEngine(httpClient, json)
        val track = MusicTrack(
            id = "tx:0039MnYb0qxYhV",
            platform = MusicPlatform.TX,
            songId = "0039MnYb0qxYhV",
            title = "晴天",
            artist = "周杰伦",
        )
        val result = engine.executeLxJsScript(mockLxScript, track, AudioQuality.HIGH_320K)
        assertTrue("Expected success but got: ${result.exceptionOrNull()}", result.isSuccess)
        assertEquals(
            "https://cdn.example.com/tx/0039MnYb0qxYhV/320k.mp3",
            result.getOrThrow().url,
        )
    }

    @Test
    fun neteaseCrypto_weapiAndEapiFormatsAreValid() {
        val we = NeteaseCrypto.weApiEncrypt("""{"type":1}""")
        assertTrue(we["params"].orEmpty().isNotBlank())
        assertEquals(256, we["encSecKey"].orEmpty().length)

        val eapi = NeteaseCrypto.eApiEncrypt("/eapi/login/qrcode/unikey", """{"type":3}""")
        val hex = eapi["params"].orEmpty()
        assertTrue(hex.length >= 64)
        assertTrue(hex.all { it in '0'..'9' || it in 'A'..'F' })
    }

    @Test
    fun neteaseClient_liveQrSessionAndToplistHydration() = runBlocking {
        val client = NeteaseOfficialClient(httpClient, json)

        // Verify live EAPI/WEAPI encryption works end-to-end against music.163.com
        val qrRes = client.createQrLoginSession()
        assertTrue("QR session failed: ${qrRes.exceptionOrNull()}", qrRes.isSuccess)
        val session = qrRes.getOrThrow()
        assertTrue(session.unikey.length >= 16)
        assertTrue(session.qrUrl.startsWith("https://music.163.com/login?codekey="))

        // Verify live NetEase charts & playlist detail hydration return non-empty tracks
        val charts = client.fetchOfficialToplists()
        assertTrue("Expected non-empty NetEase toplists", charts.isNotEmpty())
        val hotTracks = client.fetchPlaylistTracks("3778678", 20)
        assertTrue("Expected hydrated NetEase tracks >= 10, got ${hotTracks.size}", hotTracks.size >= 10)
        assertNotEquals("", hotTracks.first().title)
    }

    @Test
    fun sourceSeparation_onlyNeteaseAndLxInActiveSources() {
        assertEquals(listOf(ActiveSourceMode.NETEASE, ActiveSourceMode.LX_AGGREGATE), ActiveSourceMode.entries)
        assertEquals(listOf(HomeFeedSource.QQ_MUSIC, HomeFeedSource.NETEASE), HomeFeedSource.entries)
    }

    @Test
    fun neteaseComments_andQqJapanDeck_liveVerification() = runBlocking {
        val client = NeteaseOfficialClient(httpClient, json)
        val commentsRes = client.fetchSongComments("186016", limit = 10, offset = 0)
        assertTrue("Comments fetch failed: ${commentsRes.exceptionOrNull()}", commentsRes.isSuccess)
        val page = commentsRes.getOrThrow()
        assertTrue("Expected hot comments", page.hotComments.isNotEmpty())
        assertTrue("Expected latest comments", page.comments.isNotEmpty())
        assertTrue("Expected total > 1000", page.total > 1000)

        val repo = MusicRepository(httpClient, json, LxMusicSourceEngine(httpClient, json), client)
        val qqFeed = repo.loadHomeFeed(HomeFeedSource.QQ_MUSIC)
        val jpopDeck = qqFeed.featuredCards.firstOrNull { it.id == "qq_featured_jpop" }
        assertTrue("Expected qq_featured_jpop deck in QQ home feed", jpopDeck != null)
        assertEquals("日系私藏氛围", jpopDeck!!.cnTitle)
        assertEquals("日系私藏氛围", jpopDeck.playlist.title)
        assertEquals(17, jpopDeck.playlist.topId)
    }

    @Test
    fun sleepTimer_formatsCountdownFrom0To120Minutes() {
        assertEquals("00:00", formatSleepCountdown(0L))
        assertEquals("00:01", formatSleepCountdown(500L))
        assertEquals("40:50", formatSleepCountdown((40 * 60 + 50) * 1000L))
        assertEquals("120:00", formatSleepCountdown(120 * 60_000L))
        assertEquals("120:00", formatSleepCountdown(180 * 60_000L))
    }

    @Test
    fun neteasePlaylist_hydratesMoreThan100TracksInFull() = runBlocking {
        val client = NeteaseOfficialClient(httpClient, json)
        // NetEase Hot Songs chart (3778678) has 200 tracks; ensure full hydration exceeds old 100-track cap
        val fullTracks = client.fetchPlaylistTracks("3778678", Int.MAX_VALUE)
        assertTrue("Expected > 100 tracks from NetEase 3778678, got ${fullTracks.size}", fullTracks.size > 100)

        // Verify live trending hot search keywords return fresh network terms
        val hotKeywords = client.fetchHotSearchKeywords(16)
        assertTrue("Expected >= 10 live hot search keywords, got ${hotKeywords.size}", hotKeywords.size >= 10)
    }

    @Test
    fun neteaseClient_deviceIdentityAndRiskControlErrorFormatting() {
        val client = NeteaseOfficialClient(httpClient, json)
        client.configureDeviceIdentity(
            persistedDeviceId = "aabbccddeeff00112233445566778899",
            persistedNuid = "00112233445566778899aabbccddeeff",
            persistedWnmcid = "abcdef.1700000000000.01.0",
        )

        val riskDialogJson = json.parseToJsonElement(
            """{"code":405,"data":{"dialog":{"title":"提示","subtitle":"为了安全使用，请切换设备尝试"}}}"""
        ) as kotlinx.serialization.json.JsonObject
        val riskFormatted = client.formatNeteaseWriteError(riskDialogJson, "发表评论失败")
        assertTrue("Expected risk control explanation, got: $riskFormatted", riskFormatted.contains("风控"))
        assertTrue("Expected server detail preserved, got: $riskFormatted", riskFormatted.contains("为了安全使用"))

        val cheatingJson = json.parseToJsonElement("""{"code":-460,"msg":"Cheating"}""") as kotlinx.serialization.json.JsonObject
        val cheatingFormatted = client.formatNeteaseWriteError(cheatingJson, "点赞操作失败")
        assertTrue("Expected risk control explanation for -460, got: $cheatingFormatted", cheatingFormatted.contains("风控"))

        val normalJson = json.parseToJsonElement("""{"code":400,"msg":"评论内容不能为空"}""") as kotlinx.serialization.json.JsonObject
        assertEquals("评论内容不能为空", client.formatNeteaseWriteError(normalJson, "发表评论失败"))
    }
}
