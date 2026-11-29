package com.lumina.music

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.lumina.music.data.lx.LxMusicSourceEngine
import com.lumina.music.data.lx.LxScriptStorage
import com.lumina.music.data.lx.WebViewLxJsRuntime
import com.lumina.music.data.netease.NeteaseOfficialClient
import com.lumina.music.data.repo.MusicRepository
import com.lumina.music.data.store.LibraryStore
import com.lumina.music.player.PlayerController
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class LuminaApp : Application(), ImageLoaderFactory {
    val json: Json by lazy {
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
            encodeDefaults = true
        }
    }

    val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    val lxScriptStorage: LxScriptStorage by lazy {
        LxScriptStorage(filesDir)
    }

    val lxJsRuntime: WebViewLxJsRuntime by lazy {
        WebViewLxJsRuntime(applicationContext, httpClient, json)
    }

    val lxEngine: LxMusicSourceEngine by lazy {
        LxMusicSourceEngine(httpClient, json, lxScriptStorage, lxJsRuntime)
    }

    val neteaseClient: NeteaseOfficialClient by lazy {
        NeteaseOfficialClient(httpClient, json)
    }

    val repository: MusicRepository by lazy {
        MusicRepository(httpClient, json, lxEngine, neteaseClient)
    }

    val libraryStore: LibraryStore by lazy {
        LibraryStore(this, json)
    }

    val playerController: PlayerController by lazy {
        PlayerController(this, repository, libraryStore)
    }

    override fun newImageLoader(): ImageLoader {
        val imageClient = httpClient.newBuilder()
            .addInterceptor { chain ->
                val req = chain.request()
                val host = req.url.host.lowercase()
                val builder = req.newBuilder()
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
                    )
                when {
                    host.contains("qq.com") || host.contains("gtimg.cn") ->
                        builder.header("Referer", "https://y.qq.com/")
                    host.contains("126.net") || host.contains("163.com") ->
                        builder.header("Referer", "https://music.163.com/")
                    host.contains("kuwo.cn") ->
                        builder.header("Referer", "https://www.kuwo.cn/")
                }
                chain.proceed(builder.build())
            }
            .build()

        return ImageLoader.Builder(this)
            .okHttpClient(imageClient)
            .crossfade(250)
            .build()
    }
}
