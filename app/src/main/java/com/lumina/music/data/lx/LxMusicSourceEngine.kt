package com.lumina.music.data.lx

import com.lumina.music.data.model.AudioQuality
import com.lumina.music.data.model.LxHealthResult
import com.lumina.music.data.model.LxScriptSource
import com.lumina.music.data.model.LxSourceConfig
import com.lumina.music.data.model.MusicTrack
import com.lumina.music.data.model.ResolvedStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.mozilla.javascript.BaseFunction
import org.mozilla.javascript.Context
import org.mozilla.javascript.Function
import org.mozilla.javascript.NativeObject
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject
import java.util.Base64
import java.util.concurrent.TimeUnit

data class LxScriptMetadata(
    val name: String,
    val description: String,
    val version: String,
    val author: String,
    val homepage: String = "",
    val supportedSources: List<String> = listOf("wy", "tx", "kw", "kg", "mg"),
)

/**
 * Manages LX Music (洛雪音乐) custom `.js` audio sources:
 * - Default built-in CCNET-quiet source (downloaded & cached on disk automatically)
 * - Unlimited user-added LX `.js` sources (imported via URL or local `.js` file) with instant switching
 * - Executes modern ES2024+ obfuscated scripts (like 2 MB `CCNET.js`) via persistent Android Chromium V8
 *   `WebViewLxJsRuntime`, with an embedded Rhino fallback for lightweight scripts / JVM unit tests.
 */
class LxMusicSourceEngine(
    private val httpClient: OkHttpClient,
    private val json: Json,
    private val scriptStorage: LxScriptStorage? = null,
    private val jsRuntime: LxJsRuntime? = null,
) {
    private val downloadClient = httpClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val rhinoHttpClient = httpClient.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.SECONDS)
        .build()

    private val downloadMutex = Mutex()

    fun parseScriptMetadata(scriptText: String, fallbackName: String = "自定义洛雪音源"): LxScriptMetadata {
        // Scan only the header block to stay O(1) even on 2 MB+ obfuscated scripts
        val headerSlice = scriptText.take(4096)
        fun headerTag(tag: String): String =
            Regex("""@$tag\s+([^\r\n*]+)""").find(headerSlice)?.groupValues?.getOrNull(1)?.trim().orEmpty()

        val detectedSources = listOf("wy", "tx", "kw", "kg", "mg").filter { src ->
            Regex("""\b$src\s*:""").containsMatchIn(headerSlice)
        }.ifEmpty { listOf("wy", "tx", "kw", "kg", "mg") }

        return LxScriptMetadata(
            name = headerTag("name").ifBlank { fallbackName },
            description = headerTag("description"),
            version = headerTag("version").ifBlank { "v1.0.0" },
            author = headerTag("author").ifBlank { "Community" },
            homepage = headerTag("homepage"),
            supportedSources = detectedSources,
        )
    }

    fun isScriptCached(sourceId: String): Boolean = scriptStorage?.hasScript(sourceId) == true

    fun cachedSizeBytes(sourceId: String): Long = scriptStorage?.scriptSizeBytes(sourceId) ?: 0L

    fun saveLocalScript(sourceId: String, scriptText: String) {
        scriptStorage?.saveScript(sourceId, scriptText)
        jsRuntime?.invalidateLoadedScript(sourceId)
    }

    fun deleteLocalScript(sourceId: String) {
        scriptStorage?.deleteScript(sourceId)
        jsRuntime?.invalidateLoadedScript(sourceId)
    }

    fun invalidateRuntime(sourceId: String? = null) {
        jsRuntime?.invalidateLoadedScript(sourceId)
    }

    fun validateScriptText(body: String): Result<Unit> {
        val trimmed = body.trimStart()
        if (trimmed.length < 40) {
            return Result.failure(IllegalArgumentException("脚本内容过短，不是有效的洛雪音源"))
        }
        val lowerPrefix = trimmed.take(256).lowercase()
        if (lowerPrefix.startsWith("<!doctype") || lowerPrefix.startsWith("<html") || lowerPrefix.startsWith("<?xml")) {
            return Result.failure(IllegalArgumentException("链接返回了网页而非 JS 音源脚本，请检查直链地址"))
        }
        val looksLikeLx = body.contains("lx", ignoreCase = true) ||
            body.contains("EVENT_NAMES") ||
            body.contains("musicUrl") ||
            body.contains("globalThis")
        if (!looksLikeLx) {
            return Result.failure(IllegalArgumentException("文件内容不是有效的洛雪音源 JS 脚本"))
        }
        return Result.success(Unit)
    }

    suspend fun fetchRemoteScript(
        url: String,
        fallbackUrl: String = "",
    ): Result<Pair<String, LxScriptMetadata>> = withContext(Dispatchers.IO) {
        val urls = listOf(url.trim(), fallbackUrl.trim()).filter { it.startsWith("http", ignoreCase = true) }.distinct()
        if (urls.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("请输入以 http:// 或 https:// 开头的脚本直链"))
        }

        var lastError: Throwable? = null
        for (targetUrl in urls) {
            val attempt = runCatching {
                val req = Request.Builder()
                    .url(targetUrl)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) LuminaMusic/2.3")
                    .header("Accept", "*/*")
                    .get()
                    .build()
                downloadClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        error("HTTP ${resp.code}: 无法下载音源脚本")
                    }
                    val body = resp.body?.string().orEmpty()
                    validateScriptText(body).getOrThrow()
                    body to parseScriptMetadata(body)
                }
            }
            if (attempt.isSuccess) return@withContext attempt
            lastError = attempt.exceptionOrNull()
        }
        Result.failure(lastError ?: IllegalStateException("音源脚本下载失败"))
    }

    /**
     * Returns cached script text from local disk, or automatically fetches & caches it from `source.scriptUrl`.
     */
    suspend fun ensureScriptText(
        source: LxScriptSource,
        forceRedownload: Boolean = false,
    ): Result<Pair<String, LxScriptMetadata?>> = withContext(Dispatchers.IO) {
        if (!forceRedownload) {
            scriptStorage?.readScript(source.id)?.let { cached ->
                return@withContext Result.success(cached to null)
            }
        }
        downloadMutex.withLock {
            if (!forceRedownload) {
                scriptStorage?.readScript(source.id)?.let { cached ->
                    return@withLock Result.success(cached to null)
                }
            }
            if (source.scriptUrl.isBlank()) {
                return@withLock Result.failure(IllegalStateException("本地脚本文件缺失，请重新导入「${source.name}」"))
            }
            val fetched = fetchRemoteScript(source.scriptUrl, source.fallbackScriptUrl)
            fetched.onSuccess { (scriptText, _) ->
                scriptStorage?.saveScript(source.id, scriptText)
                jsRuntime?.invalidateLoadedScript(source.id)
            }
        }
    }

    /**
     * Silently ensures the active LX script is downloaded and warmed up in V8 so the first play feels snappy.
     */
    suspend fun warmUpSource(source: LxScriptSource): Result<LxRuntimeInitInfo> {
        val scriptRes = ensureScriptText(source, forceRedownload = false)
        val scriptText = scriptRes.getOrElse { return Result.failure(it) }.first
        val runtime = jsRuntime ?: return Result.success(
            LxRuntimeInitInfo(source.id, source.supportedSources, 0L)
        )
        return runtime.ensureLoaded(source, scriptText)
    }

    suspend fun checkHealth(
        config: LxSourceConfig,
        forceRedownload: Boolean = false,
    ): LxHealthResult = withContext(Dispatchers.IO) {
        val active = config.activeSource()
            ?: return@withContext LxHealthResult(
                isReachable = false,
                statusTitle = "尚未配置洛雪音源",
                detail = "请在下方导入在线或本地 .js 音源脚本",
            )

        val start = System.currentTimeMillis()
        val scriptRes = ensureScriptText(active, forceRedownload = forceRedownload)
        if (scriptRes.isFailure) {
            return@withContext LxHealthResult(
                isReachable = false,
                statusTitle = "脚本获取失败",
                detail = scriptRes.exceptionOrNull()?.message ?: "无法下载或读取「${active.name}」",
                latencyMs = System.currentTimeMillis() - start,
            )
        }
        val scriptText = scriptRes.getOrThrow().first
        val sizeText = formatScriptSize(scriptText.toByteArray(Charsets.UTF_8).size.toLong())

        val runtime = jsRuntime
        if (runtime != null) {
            val initRes = runtime.ensureLoaded(active, scriptText)
            val elapsed = System.currentTimeMillis() - start
            return@withContext initRes.fold(
                onSuccess = { info ->
                    val plats = info.supportedPlatforms.joinToString("/") { it.uppercase() }
                    LxHealthResult(
                        isReachable = true,
                        statusTitle = "${active.name} 已就绪",
                        detail = "V8 引擎初始化成功 (${elapsed}ms) · 支持 $plats · 本地缓存 $sizeText",
                        latencyMs = elapsed,
                    )
                },
                onFailure = { err ->
                    LxHealthResult(
                        isReachable = false,
                        statusTitle = "脚本初始化异常",
                        detail = err.message ?: "该脚本未能完成 lx.send('inited') 初始化",
                        latencyMs = elapsed,
                    )
                },
            )
        }

        LxHealthResult(
            isReachable = true,
            statusTitle = "${active.name} 已缓存",
            detail = "脚本校验通过 · 大小 $sizeText",
            latencyMs = System.currentTimeMillis() - start,
        )
    }

    suspend fun resolveMusicUrl(
        track: MusicTrack,
        config: LxSourceConfig,
        quality: AudioQuality = config.preferredQuality,
    ): Result<ResolvedStream> = withContext(Dispatchers.IO) {
        if (!config.enableLxPrimary) {
            return@withContext Result.failure(IllegalStateException("洛雪自定义音源已关闭"))
        }
        val active = config.activeSource()
            ?: return@withContext Result.failure(IllegalStateException("未选择可用的洛雪音源"))

        val sourceCode = track.platform.code
        if (sourceCode !in setOf("wy", "tx", "kw", "kg", "mg")) {
            return@withContext Result.failure(IllegalArgumentException("该曲目平台 ($sourceCode) 不在洛雪标准平台内"))
        }

        val scriptText = ensureScriptText(active, forceRedownload = false)
            .getOrElse { return@withContext Result.failure(it) }
            .first

        val resolvedUrlResult = if (jsRuntime != null) {
            jsRuntime.resolveMusicUrl(active, scriptText, track, quality, timeoutMs = 16_000L)
        } else {
            executeLxJsScript(scriptText, track, quality, active.shortDisplayName).map { it.url }
        }

        resolvedUrlResult.map { finalUrl ->
            val inferredQualityBadge = inferQualityBadge(finalUrl, quality)
            val inferredBitrate = when (inferredQualityBadge) {
                "SQ" -> 999
                "320K" -> 320
                else -> 128
            }
            ResolvedStream(
                url = finalUrl,
                qualityLabel = inferredQualityBadge,
                sourceLabel = formatLxSourcePillLabel(active.shortDisplayName, track.platform.pillName, inferredQualityBadge),
                bitrate = inferredBitrate,
                isFromLxPrimary = true,
                isOfficialDirect = false,
            )
        }
    }

    internal fun inferQualityBadge(url: String, requested: AudioQuality): String {
        val lower = url.lowercase()
        return when {
            lower.contains(".flac") || lower.contains("flac") -> "SQ"
            lower.contains("320") -> "320K"
            lower.contains("128") -> "HQ"
            requested == AudioQuality.LOSSLESS_FLAC && lower.contains(".mp3") -> "320K"
            else -> requested.badge
        }
    }

    /**
     * Embedded Rhino ES6 fallback runtime (primarily used for JVM unit tests and simple non-async scripts
     * when `WebViewLxJsRuntime` is not attached).
     */
    internal fun executeLxJsScript(
        rawScript: String,
        track: MusicTrack,
        quality: AudioQuality,
        sourceShortName: String = "自定义",
    ): Result<ResolvedStream> = runCatching {
        val cx = Context.enter()
        try {
            cx.optimizationLevel = -1
            cx.languageVersion = Context.VERSION_ES6
            val scope = cx.initStandardObjects()

            var requestHandler: Function? = null
            var initedInfo: String? = null

            val lxObj = NativeObject()
            val eventNames = NativeObject().apply {
                put("inited", this, "inited")
                put("request", this, "request")
                put("updateAlert", this, "updateAlert")
            }
            lxObj.put("EVENT_NAMES", lxObj, eventNames)
            lxObj.put("env", lxObj, "mobile")
            lxObj.put("version", lxObj, "2.0.0")
            lxObj.put("currentScriptInfo", lxObj, NativeObject())

            lxObj.put("on", lxObj, object : BaseFunction() {
                override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable?, args: Array<out Any?>): Any? {
                    val event = args.getOrNull(0)?.toString()
                    val fn = args.getOrNull(1) as? Function
                    if (event == "request" && fn != null) requestHandler = fn
                    return Context.getUndefinedValue()
                }
            })

            lxObj.put("send", lxObj, object : BaseFunction() {
                override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable?, args: Array<out Any?>): Any? {
                    initedInfo = args.getOrNull(0)?.toString()
                    return Context.getUndefinedValue()
                }
            })

            lxObj.put("request", lxObj, object : BaseFunction() {
                override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable?, args: Array<out Any?>): Any? {
                    val url = args.getOrNull(0)?.toString().orEmpty()
                    val opts = args.getOrNull(1) as? Scriptable
                    val callback = args.getOrNull(2) as? Function ?: return Context.getUndefinedValue()
                    try {
                        val method = opts?.get("method", opts)?.takeIf { it != Scriptable.NOT_FOUND }
                            ?.toString()?.uppercase() ?: "GET"
                        val reqBuilder = Request.Builder().url(url)
                        val headersObj = opts?.get("headers", opts) as? Scriptable
                        headersObj?.ids?.forEach { key ->
                            val k = key.toString()
                            val v = headersObj.get(k, headersObj)?.toString().orEmpty()
                            if (v.isNotBlank()) reqBuilder.header(k, v)
                        }
                        if (method == "POST" || method == "PUT") {
                            val bodyVal = opts?.get("body", opts)?.takeIf { it != Scriptable.NOT_FOUND }?.toString().orEmpty()
                            reqBuilder.method(method, bodyVal.toRequestBody("application/json; charset=utf-8".toMediaType()))
                        } else {
                            reqBuilder.get()
                        }
                        rhinoHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                            val rawBody = resp.body?.string().orEmpty()
                            val respObj = NativeObject()
                            respObj.put("statusCode", respObj, resp.code)
                            val parsedBody: Any = if (rawBody.trimStart().startsWith("{") || rawBody.trimStart().startsWith("[")) {
                                try {
                                    cx.evaluateString(scope, "($rawBody)", "json", 1, null)
                                } catch (_: Exception) {
                                    rawBody
                                }
                            } else {
                                rawBody
                            }
                            respObj.put("body", respObj, parsedBody)
                            callback.call(cx, scope, thisObj, arrayOf(null, respObj, parsedBody))
                        }
                    } catch (e: Exception) {
                        callback.call(cx, scope, thisObj, arrayOf(e.message ?: "network error", null))
                    }
                    return Context.getUndefinedValue()
                }
            })

            val utilsObj = NativeObject()
            val cryptoObj = NativeObject().apply {
                put("md5", this, object : BaseFunction() {
                    override fun call(cx: Context, s: Scriptable, t: Scriptable?, args: Array<out Any?>): Any =
                        LxCryptoUtils.md5(args.getOrNull(0)?.toString().orEmpty())
                })
            }
            val bufferObj = NativeObject().apply {
                put("from", this, object : BaseFunction() {
                    override fun call(cx: Context, s: Scriptable, t: Scriptable?, args: Array<out Any?>): Any {
                        val str = args.getOrNull(0)?.toString().orEmpty()
                        val enc = args.getOrNull(1)?.toString()?.lowercase() ?: "utf8"
                        return if (enc == "base64") {
                            String(Base64.getDecoder().decode(str), Charsets.UTF_8)
                        } else {
                            Base64.getEncoder().encodeToString(str.toByteArray(Charsets.UTF_8))
                        }
                    }
                })
            }
            utilsObj.put("crypto", utilsObj, cryptoObj)
            utilsObj.put("buffer", utilsObj, bufferObj)
            lxObj.put("utils", lxObj, utilsObj)

            ScriptableObject.putProperty(scope, "lx", lxObj)
            cx.evaluateString(
                scope,
                """
                var globalThis = this;
                globalThis.lx = lx;
                var console = { log: function(){}, warn: function(){}, error: function(){}, group: function(){}, groupEnd: function(){} };
                function SyncPromise(executor) {
                  var self = this;
                  self._state = 'pending';
                  self._value = undefined;
                  self._handlers = [];
                  function resolve(val) {
                    if (self._state !== 'pending') return;
                    if (val && typeof val.then === 'function') { val.then(resolve, reject); return; }
                    self._state = 'fulfilled'; self._value = val;
                    self._handlers.forEach(function(h){ h.onFulfilled(val); });
                  }
                  function reject(err) {
                    if (self._state !== 'pending') return;
                    self._state = 'rejected'; self._value = err;
                    self._handlers.forEach(function(h){ h.onRejected(err); });
                  }
                  this.then = function(onFulfilled, onRejected) {
                    return new SyncPromise(function(res, rej) {
                      function handle() {
                        try {
                          if (self._state === 'fulfilled') {
                            res(typeof onFulfilled === 'function' ? onFulfilled(self._value) : self._value);
                          } else if (self._state === 'rejected') {
                            if (typeof onRejected === 'function') res(onRejected(self._value));
                            else rej(self._value);
                          }
                        } catch (e) { rej(e); }
                      }
                      if (self._state === 'pending') self._handlers.push({ onFulfilled: handle, onRejected: handle });
                      else handle();
                    });
                  };
                  this.catch = function(onRejected) { return this.then(null, onRejected); };
                  try { executor(resolve, reject); } catch (e) { reject(e); }
                }
                SyncPromise.resolve = function(v) { return new SyncPromise(function(res){ res(v); }); };
                SyncPromise.reject = function(e) { return new SyncPromise(function(_, rej){ rej(e); }); };
                globalThis.Promise = SyncPromise;
                var Promise = SyncPromise;
                """.trimIndent(),
                "lx-bootstrap.js",
                1,
                null,
            )

            cx.evaluateString(scope, rawScript, "lx-source.js", 1, null)

            val handler = requestHandler
                ?: error("脚本未注册 EVENT_NAMES.request 处理器 (inited=$initedInfo)")

            val musicInfo = NativeObject().apply {
                put("songmid", this, track.songId)
                put("hash", this, if (track.platform.code == "kg") track.songId else null)
                put("id", this, track.songId)
                put("name", this, track.title)
                put("singer", this, track.artist)
            }
            val infoObj = NativeObject().apply {
                put("type", this, quality.lxKey)
                put("musicInfo", this, musicInfo)
            }
            val payload = NativeObject().apply {
                put("action", this, "musicUrl")
                put("source", this, track.platform.code)
                put("info", this, infoObj)
            }

            val returned = handler.call(cx, scope, lxObj, arrayOf(payload))
            var resolvedUrl: String? = null
            var resolvedErr: String? = null

            val thenProp = if (returned is Scriptable) {
                ScriptableObject.getProperty(returned, "then")
            } else null

            if (returned is Scriptable && thenProp is Function) {
                val onFulfilled = object : BaseFunction() {
                    override fun call(cx: Context, s: Scriptable, t: Scriptable?, args: Array<out Any?>): Any? {
                        resolvedUrl = args.getOrNull(0)?.toString()
                        return Context.getUndefinedValue()
                    }
                }
                val onRejected = object : BaseFunction() {
                    override fun call(cx: Context, s: Scriptable, t: Scriptable?, args: Array<out Any?>): Any? {
                        resolvedErr = args.getOrNull(0)?.toString()
                        return Context.getUndefinedValue()
                    }
                }
                thenProp.call(cx, scope, returned, arrayOf(onFulfilled, onRejected))
            } else if (returned != null && returned != Context.getUndefinedValue()) {
                resolvedUrl = returned.toString()
            }

            if (!resolvedErr.isNullOrBlank()) {
                error("LX 脚本返回错误: $resolvedErr")
            }
            val finalUrl = resolvedUrl?.takeIf { it.startsWith("http") }
                ?: error("LX 脚本未返回有效的音频播放链接")

            val qBadge = inferQualityBadge(finalUrl, quality)
            ResolvedStream(
                url = finalUrl,
                qualityLabel = qBadge,
                sourceLabel = formatLxSourcePillLabel(sourceShortName, track.platform.pillName, qBadge),
                bitrate = quality.bitrate,
                isFromLxPrimary = true,
            )
        } finally {
            Context.exit()
        }
    }

    companion object {
        fun formatLxSourcePillLabel(
            sourceShortName: String,
            platformPillName: String,
            qualityBadge: String,
        ): String {
            val cleanName = sourceShortName.trim().ifBlank { "自定义" }
            return "洛雪·$cleanName($platformPillName) · $qualityBadge"
        }

        fun formatScriptSize(bytes: Long): String = when {
            bytes >= 1024L * 1024L -> String.format("%.2f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1024L -> String.format("%.0f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }
}
