package com.lumina.music

import com.lumina.music.data.lx.LxMusicSourceEngine
import com.lumina.music.data.lyrics.LrcParser
import com.lumina.music.data.model.ActiveSourceMode
import com.lumina.music.data.model.AudioQuality
import com.lumina.music.data.model.HomeFeedSource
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
    fun lxEngine_parsesHuibqKeepAliveScriptMetadata() {
        val huibqScript = """
            /*!
             * @name Huibq_lxmusic源
             * @description Github搜索“洛雪音乐音源”，禁止批量下载！
             * @version v1.2.0
             * @author Huibq
             */
            const API_URL = 'https://lxmusicapi.onrender.com'
            const API_KEY = 'share-v3'
            const MUSIC_QUALITY = {
              kw: ['128k', '320k'],
              tx: ['128k', '320k'],
              wy: ['128k', '320k'],
            }
        """.trimIndent()

        val engine = LxMusicSourceEngine(httpClient, json)
        val meta = engine.parseScriptMetadata(huibqScript)
        assertEquals("Huibq_lxmusic源", meta.name)
        assertEquals("v1.2.0", meta.version)
        assertEquals("Huibq", meta.author)
        assertEquals("https://lxmusicapi.onrender.com", meta.detectedApiUrl)
        assertEquals("share-v3", meta.detectedApiKey)
        assertTrue(meta.supportedSources.containsAll(listOf("kw", "tx", "wy")))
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
}
