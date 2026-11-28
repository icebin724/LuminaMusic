package com.lumina.music.data.lx

import com.lumina.music.data.model.AudioQuality
import com.lumina.music.data.model.LxHealthResult
import com.lumina.music.data.model.LxSourceConfig
import com.lumina.music.data.model.MusicTrack
import com.lumina.music.data.model.ResolvedStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.TimeUnit

data class LxScriptMetadata(
    val name: String,
    val description: String,
    val version: String,
    val author: String,
    val detectedApiUrl: String?,
    val detectedApiKey: String?,
    val supportedSources: List<String>,
)

/**
 * Implements the LX Music (洛雪音乐) custom source protocol learned from Huibq/keep-alive:
 * 1. Direct Huibq REST protocol: GET {apiBaseUrl}/url/{source}/{songId}/{quality}
 *    with headers X-Request-Key and User-Agent: lx-music-mobile/2.0.0
 * 2. Embedded Rhino JS runtime implementing `globalThis.lx` (`EVENT_NAMES`, `on`, `send`,
 *    `request`, `utils`, `env`, `version`) so users can import Huibq/keep-alive/render_api.js
 *    or ANY third-party LX Music custom source `.js` script directly inside the app.
 */
class LxMusicSourceEngine(
    private val httpClient: OkHttpClient,
    private val json: Json,
) {
    private val lxHttpClient = httpClient.newBuilder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(9, TimeUnit.SECONDS)
        .writeTimeout(7, TimeUnit.SECONDS)
        .build()

    fun parseScriptMetadata(scriptText: String): LxScriptMetadata {
        fun headerTag(tag: String): String =
            Regex("""@$tag\s+([^\r\n*]+)""").find(scriptText)?.groupValues?.getOrNull(1)?.trim().orEmpty()

        val apiUrl = Regex("""(?:API_URL|apiUrl|baseUrl)\s*=\s*['"](https?://[^'"]+)['"]""")
            .find(scriptText)?.groupValues?.getOrNull(1)?.trimEnd('/')
        val apiKey = Regex("""(?:(?:API_KEY|apiKey|requestKey)\s*=|['"]?X-Request-Key['"]?\s*:)\s*['"]([^'"]+)['"]""")
            .find(scriptText)?.groupValues?.getOrNull(1)?.trim()

        val sources = listOf("kw", "kg", "tx", "wy", "mg").filter { src ->
            Regex("""\b$src\s*:""").containsMatchIn(scriptText)
        }.ifEmpty { listOf("kw", "kg", "tx", "wy", "mg") }

        return LxScriptMetadata(
            name = headerTag("name").ifBlank { "自定义洛雪音源" },
            description = headerTag("description"),
            version = headerTag("version").ifBlank { "v1.0.0" },
            author = headerTag("author").ifBlank { "Community" },
            detectedApiUrl = apiUrl,
            detectedApiKey = apiKey,
            supportedSources = sources,
        )
    }

    suspend fun fetchRemoteScript(url: String): Result<Pair<String, LxScriptMetadata>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url(url.trim())
                    .header("User-Agent", "lx-music-mobile/2.0.0")
                    .get()
                    .build()
                lxHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        error("HTTP ${resp.code}: 无法下载音源脚本")
                    }
                    val body = resp.body?.string().orEmpty()
                    if (body.length < 40 || (!body.contains("lx") && !body.contains("musicUrl") && !body.contains("http"))) {
                        error("文件内容不是有效的洛雪音源 JS 脚本")
                    }
                    body to parseScriptMetadata(body)
                }
            }
        }

    suspend fun checkHealth(config: LxSourceConfig): LxHealthResult = withContext(Dispatchers.IO) {
        val baseUrl = config.apiBaseUrl.trim().trimEnd('/')
        if (baseUrl.isBlank()) {
            return@withContext LxHealthResult(
                isReachable = false,
                statusTitle = "未配置音源地址",
                detail = "请填写洛雪音源 API 地址或导入 JS 音源脚本",
            )
        }
        val start = System.currentTimeMillis()
        try {
            val req = Request.Builder()
                .url("$baseUrl/url/tx/0039MnYb0qxYhV/128k")
                .header("Content-Type", "application/json")
                .header("User-Agent", "lx-music-mobile/2.0.0")
                .apply {
                    if (config.apiKey.isNotBlank()) {
                        header("X-Request-Key", config.apiKey.trim())
                    }
                }
                .get()
                .build()
            lxHttpClient.newCall(req).execute().use { resp ->
                val latency = System.currentTimeMillis() - start
                val raw = resp.body?.string().orEmpty()
                val lower = raw.lowercase()
                when {
                    lower.contains("service suspended") -> LxHealthResult(
                        isReachable = false,
                        statusTitle = "Render 节点已暂停 (Suspended)",
                        detail = "Huibq 默认免费节点当前被托管商挂起，已自动启用内置智能备用音源保障正常播放，您也可导入新的洛雪 JS 音源替换。",
                        latencyMs = latency,
                    )
                    raw.trimStart().startsWith("{") -> {
                        val obj = json.parseToJsonElement(raw).jsonObject
                        val code = obj["code"]?.jsonPrimitive?.intOrNull
                        val url = obj["url"]?.jsonPrimitive?.content.orEmpty()
                        if (code == 0 && url.startsWith("http")) {
                            LxHealthResult(
                                isReachable = true,
                                statusTitle = "音源连接正常",
                                detail = "成功响应 (${latency}ms)，已就绪 ${config.preferredQuality.label}",
                                latencyMs = latency,
                            )
                        } else {
                            val msg = obj["msg"]?.jsonPrimitive?.content ?: "code=$code"
                            LxHealthResult(
                                isReachable = false,
                                statusTitle = "音源返回异常 ($msg)",
                                detail = when (code) {
                                    1 -> "当前 IP 被临时限制，请切换网络或使用备用音源"
                                    5 -> "请求过于频繁，请稍候再试"
                                    else -> "服务端返回: $msg"
                                },
                                latencyMs = latency,
                            )
                        }
                    }
                    else -> LxHealthResult(
                        isReachable = false,
                        statusTitle = "节点不可用 (HTTP ${resp.code})",
                        detail = "目标服务器未返回有效 JSON，建议开启智能备用音源或更换节点。",
                        latencyMs = latency,
                    )
                }
            }
        } catch (e: Exception) {
            LxHealthResult(
                isReachable = false,
                statusTitle = "连接超时或失败",
                detail = e.message ?: "请检查网络或代理设置",
                latencyMs = System.currentTimeMillis() - start,
            )
        }
    }

    suspend fun resolveMusicUrl(
        track: MusicTrack,
        config: LxSourceConfig,
        quality: AudioQuality = config.preferredQuality,
    ): Result<ResolvedStream> = withContext(Dispatchers.IO) {
        if (!config.enableLxPrimary) {
            return@withContext Result.failure(IllegalStateException("LX 主音源已关闭"))
        }

        // First: if the user imported a custom non-Huibq LX JS script, execute it inside Rhino.
        val script = config.customScriptContent.trim()
        val isCustomJs = script.isNotBlank() &&
            !script.contains(LxSourceConfig.DEFAULT_API_URL) &&
            script.contains("EVENT_NAMES")

        if (isCustomJs) {
            val jsResult = executeLxJsScript(script, track, quality)
            if (jsResult.isSuccess) return@withContext jsResult
        }

        // Standard Huibq/keep-alive REST protocol (exact match with render_api.js):
        // GET ${API_URL}/url/${source}/${songId}/${quality}
        val baseUrl = config.apiBaseUrl.trim().trimEnd('/')
        if (baseUrl.isBlank()) {
            return@withContext Result.failure(IllegalStateException("未配置洛雪音源 API 地址"))
        }

        // Huibq render_api.js supports kw, kg, tx, wy, mg with 128k / 320k
        val sourceCode = track.platform.code
        if (sourceCode !in setOf("kw", "kg", "tx", "wy", "mg")) {
            return@withContext Result.failure(IllegalArgumentException("该平台暂不在默认洛雪源列表内: $sourceCode"))
        }
        val lxQuality = when (quality) {
            AudioQuality.STANDARD_128K -> "128k"
            AudioQuality.HIGH_320K -> "320k"
            AudioQuality.LOSSLESS_FLAC ->
                if (baseUrl == LxSourceConfig.DEFAULT_API_URL) "320k" else "flac"
        }

        runCatching {
            val req = Request.Builder()
                .url("$baseUrl/url/$sourceCode/${track.songId}/$lxQuality")
                .header("Content-Type", "application/json")
                .header("User-Agent", "lx-music-mobile/2.0.0")
                .apply {
                    if (config.apiKey.isNotBlank()) {
                        header("X-Request-Key", config.apiKey.trim())
                    }
                }
                .get()
                .build()

            lxHttpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (raw.contains("Service Suspended", ignoreCase = true)) {
                    error("Huibq Render 服务当前已暂停")
                }
                if (!raw.trimStart().startsWith("{")) {
                    error("音源返回非 JSON 响应 (HTTP ${resp.code})")
                }
                val obj = json.parseToJsonElement(raw).jsonObject
                val code = obj["code"]?.jsonPrimitive?.intOrNull ?: -1
                when (code) {
                    0 -> {
                        val url = obj["url"]?.jsonPrimitive?.content
                            ?: obj["data"]?.jsonPrimitive?.content
                            ?: error("音源返回空链接")
                        if (!url.startsWith("http")) error("音源链接格式无效")
                        ResolvedStream(
                            url = url,
                            qualityLabel = if (lxQuality == "flac") "SQ" else lxQuality.uppercase(),
                            sourceLabel = "${config.name} · ${track.platform.badge}",
                            bitrate = if (lxQuality == "128k") 128 else if (lxQuality == "flac") 999 else 320,
                            isFromLxPrimary = true,
                        )
                    }
                    1 -> error("block ip (IP被风控限制)")
                    2 -> error("get music url failed (获取链接失败)")
                    4 -> error("internal server error")
                    5 -> error("too many requests (请求过于频繁)")
                    6 -> error("param error")
                    else -> error(obj["msg"]?.jsonPrimitive?.content ?: "unknown error ($code)")
                }
            }
        }
    }

    /**
     * Executes an LX Music custom source `.js` script inside a sandboxed Rhino ES6 runtime
     * exposing `globalThis.lx` (`EVENT_NAMES`, `request`, `on`, `send`, `utils`, `env`, `version`).
     */
    internal fun executeLxJsScript(
        rawScript: String,
        track: MusicTrack,
        quality: AudioQuality,
    ): Result<ResolvedStream> = runCatching {
        val cx = Context.enter()
        try {
            cx.optimizationLevel = -1 // Required on Android (no JVM bytecode emitter)
            cx.languageVersion = Context.VERSION_ES6
            val scope = cx.initStandardObjects()

            var requestHandler: Function? = null
            var initedInfo: String? = null

            // Build globalThis.lx bridge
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

            // lx.on(eventName, handler)
            lxObj.put("on", lxObj, object : BaseFunction() {
                override fun call(
                    cx: Context,
                    scope: Scriptable,
                    thisObj: Scriptable?,
                    args: Array<out Any?>,
                ): Any? {
                    val event = args.getOrNull(0)?.toString()
                    val fn = args.getOrNull(1) as? Function
                    if (event == "request" && fn != null) {
                        requestHandler = fn
                    }
                    return Context.getUndefinedValue()
                }
            })

            // lx.send(eventName, data)
            lxObj.put("send", lxObj, object : BaseFunction() {
                override fun call(
                    cx: Context,
                    scope: Scriptable,
                    thisObj: Scriptable?,
                    args: Array<out Any?>,
                ): Any? {
                    initedInfo = args.getOrNull(0)?.toString()
                    return Context.getUndefinedValue()
                }
            })

            // lx.request(url, options, callback)
            lxObj.put("request", lxObj, object : BaseFunction() {
                override fun call(
                    cx: Context,
                    scope: Scriptable,
                    thisObj: Scriptable?,
                    args: Array<out Any?>,
                ): Any? {
                    val url = args.getOrNull(0)?.toString().orEmpty()
                    val opts = args.getOrNull(1) as? Scriptable
                    val callback = args.getOrNull(2) as? Function
                    if (callback == null) return Context.getUndefinedValue()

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
                            val bodyVal = opts?.get("body", opts)?.takeIf { it != Scriptable.NOT_FOUND }
                                ?.toString().orEmpty()
                            reqBuilder.method(method, bodyVal.toRequestBody("application/json; charset=utf-8".toMediaType()))
                        } else {
                            reqBuilder.get()
                        }

                        lxHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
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

            // lx.utils (crypto md5 & buffer base64 helpers)
            val utilsObj = NativeObject()
            val cryptoObj = NativeObject().apply {
                put("md5", this, object : BaseFunction() {
                    override fun call(cx: Context, s: Scriptable, t: Scriptable?, args: Array<out Any?>): Any {
                        val input = args.getOrNull(0)?.toString().orEmpty()
                        val md = MessageDigest.getInstance("MD5").digest(input.toByteArray())
                        return md.joinToString("") { "%02x".format(it) }
                    }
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

            // Expose globalThis + lx + console + deterministic synchronous Promise for IO-thread bridge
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

            ResolvedStream(
                url = finalUrl,
                qualityLabel = quality.badge,
                sourceLabel = "LX 自定义脚本 · ${track.platform.badge}",
                bitrate = quality.bitrate,
                isFromLxPrimary = true,
            )
        } finally {
            Context.exit()
        }
    }
}
