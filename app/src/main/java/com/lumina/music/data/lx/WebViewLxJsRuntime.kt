package com.lumina.music.data.lx

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.lumina.music.data.model.AudioQuality
import com.lumina.music.data.model.LxScriptSource
import com.lumina.music.data.model.MusicTrack
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class LxRuntimeInitInfo(
    val sourceId: String,
    val supportedPlatforms: List<String>,
    val latencyMs: Long,
)

interface LxJsRuntime {
    suspend fun ensureLoaded(source: LxScriptSource, scriptText: String): Result<LxRuntimeInitInfo>
    suspend fun resolveMusicUrl(
        source: LxScriptSource,
        scriptText: String,
        track: MusicTrack,
        quality: AudioQuality,
        timeoutMs: Long = 16_000L,
    ): Result<String>
    fun invalidateLoadedScript(sourceId: String? = null)
}

/**
 * Persistent headless Chromium V8 (`android.webkit.WebView`) runtime for LX Music custom source `.js`
 * scripts. Provides full ES2024+ support (`async/await`, `?.`, `??`, `URL`, `TextEncoder`, `setTimeout`)
 * and 100% `globalThis.lx` parity with `lx-music-mobile` — capable of running heavy 2 MB+ obfuscated
 * multi-source aggregators like `CCNET.js` while keeping internal source-health rankings warm across tracks.
 */
class WebViewLxJsRuntime(
    private val appContext: Context,
    private val httpClient: OkHttpClient,
    private val json: Json,
) : LxJsRuntime {

    companion object {
        private const val VIRTUAL_HOST = "lumina.lx.local"
        private const val SANDBOX_URL = "https://$VIRTUAL_HOST/sandbox.html"
        private const val SCRIPT_PATH = "/active_source.js"
        private const val DEFAULT_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
        private const val MAX_TEXT_RESPONSE_BYTES = 1024 * 1024 // 1 MB cap
        private const val MAX_BINARY_PROBE_BYTES = 64 * 1024 // 64 KB cap for audio Range probes
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val loadMutex = Mutex()

    private val generationCounter = AtomicLong(0L)
    private val callSeq = AtomicInteger(0)

    @Volatile private var webView: WebView? = null
    @Volatile private var loadedSourceId: String? = null
    @Volatile private var loadedScriptHash: Int = 0
    @Volatile private var loadedInfo: LxRuntimeInitInfo? = null
    @Volatile private var activeScriptText: String = ""
    @Volatile private var activeScriptMeta: LxScriptSource? = null
    @Volatile private var activeGeneration: Long = 0L

    @Volatile private var pendingInitDeferred: CompletableDeferred<Result<List<String>>>? = null
    private val pendingResolveMap = ConcurrentHashMap<String, CompletableDeferred<Result<String>>>()
    private val activeHttpCalls = ConcurrentHashMap<String, Call>()

    override fun invalidateLoadedScript(sourceId: String?) {
        if (sourceId == null || sourceId == loadedSourceId) {
            loadedSourceId = null
            loadedScriptHash = 0
            loadedInfo = null
        }
    }

    override suspend fun ensureLoaded(
        source: LxScriptSource,
        scriptText: String,
    ): Result<LxRuntimeInitInfo> = loadMutex.withLock {
        val hash = scriptText.hashCode()
        val existing = loadedInfo
        if (loadedSourceId == source.id && loadedScriptHash == hash && existing != null && webView != null) {
            return@withLock Result.success(existing)
        }

        val startMs = System.currentTimeMillis()
        val gen = generationCounter.incrementAndGet()

        // Cancel in-flight HTTP calls & pending resolves from previous script generation
        cancelAllInFlight()

        activeScriptText = scriptText
        activeScriptMeta = source
        activeGeneration = gen

        val initDeferred = CompletableDeferred<Result<List<String>>>()
        pendingInitDeferred = initDeferred

        withContext(Dispatchers.Main) {
            val wv = getOrCreateWebViewLocked()
            wv.stopLoading()
            wv.loadUrl("$SANDBOX_URL?g=$gen")
        }

        val initOutcome = withTimeoutOrNull(12_000L) {
            initDeferred.await()
        } ?: Result.failure(IllegalStateException("洛雪脚本初始化超时 (${source.name})"))

        pendingInitDeferred = null

        return@withLock initOutcome.fold(
            onSuccess = { platforms ->
                val info = LxRuntimeInitInfo(
                    sourceId = source.id,
                    supportedPlatforms = platforms.ifEmpty { source.supportedSources },
                    latencyMs = System.currentTimeMillis() - startMs,
                )
                loadedSourceId = source.id
                loadedScriptHash = hash
                loadedInfo = info
                Result.success(info)
            },
            onFailure = { err ->
                loadedSourceId = null
                loadedScriptHash = 0
                loadedInfo = null
                Result.failure(err)
            },
        )
    }

    override suspend fun resolveMusicUrl(
        source: LxScriptSource,
        scriptText: String,
        track: MusicTrack,
        quality: AudioQuality,
        timeoutMs: Long,
    ): Result<String> {
        val initRes = ensureLoaded(source, scriptText)
        if (initRes.isFailure) {
            return Result.failure(initRes.exceptionOrNull() ?: IllegalStateException("洛雪引擎初始化失败"))
        }

        val callId = "c_${activeGeneration}_${callSeq.incrementAndGet()}"
        val deferred = CompletableDeferred<Result<String>>()
        pendingResolveMap[callId] = deferred

        val payloadJson = buildJsonObject {
            put("source", track.platform.code)
            put("action", "musicUrl")
            put("info", buildJsonObject {
                put("type", quality.lxKey)
                put("musicInfo", buildJsonObject {
                    put("songmid", track.songId)
                    put("id", track.songId)
                    put("hash", if (track.platform.code == "kg") track.songId else "")
                    put("copyrightId", if (track.platform.code == "mg") track.songId else "")
                    put("name", track.title)
                    put("singer", track.artist)
                    put("albumName", track.album)
                    put("interval", formatInterval(track.durationMs))
                    put("source", track.platform.code)
                })
            })
        }.toString()
        val payloadB64 = LxCryptoUtils.strToBase64(payloadJson)

        withContext(Dispatchers.Main) {
            val wv = webView
            if (wv == null) {
                pendingResolveMap.remove(callId)
                deferred.complete(Result.failure(IllegalStateException("WebView 运行时不可用")))
            } else {
                wv.evaluateJavascript("window.__luminaLxInvokeRequest('$callId','$payloadB64');", null)
            }
        }

        return try {
            withTimeout(timeoutMs) {
                deferred.await()
            }
        } catch (_: Exception) {
            pendingResolveMap.remove(callId)
            Result.failure(IllegalStateException("${source.shortDisplayName} 解析超时"))
        }
    }

    private fun cancelAllInFlight() {
        activeHttpCalls.values.forEach { runCatching { it.cancel() } }
        activeHttpCalls.clear()
        pendingResolveMap.entries.toList().forEach { (k, def) ->
            pendingResolveMap.remove(k)
            if (!def.isCompleted) {
                def.complete(Result.failure(IllegalStateException("已切换音源")))
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun getOrCreateWebViewLocked(): WebView {
        webView?.let { return it }
        val wv = WebView(appContext).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            addJavascriptInterface(NativeLxBridge(), "__LuminaLxBridge")
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): WebResourceResponse? {
                    val uri = request?.url ?: return null
                    if (uri.host != VIRTUAL_HOST) return null
                    val path = uri.path.orEmpty()
                    return when {
                        path.startsWith("/sandbox.html") -> {
                            val html = buildSandboxHtml(activeGeneration, activeScriptMeta)
                            WebResourceResponse(
                                "text/html",
                                "utf-8",
                                200,
                                "OK",
                                mapOf("Cache-Control" to "no-store"),
                                ByteArrayInputStream(html.toByteArray(StandardCharsets.UTF_8)),
                            )
                        }
                        path.startsWith(SCRIPT_PATH) -> {
                            val bytes = activeScriptText.toByteArray(StandardCharsets.UTF_8)
                            WebResourceResponse(
                                "application/javascript",
                                "utf-8",
                                200,
                                "OK",
                                mapOf("Cache-Control" to "no-store"),
                                ByteArrayInputStream(bytes),
                            )
                        }
                        else -> WebResourceResponse("text/plain", "utf-8", 204, "No Content", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                    }
                }
            }
        }
        webView = wv
        return wv
    }

    private fun formatInterval(durationMs: Long): String {
        if (durationMs <= 0L) return "03:30"
        val totalSec = durationMs / 1000L
        val m = totalSec / 60L
        val s = totalSec % 60L
        return "%02d:%02d".format(m, s)
    }

    private fun buildSandboxHtml(gen: Long, meta: LxScriptSource?): String {
        val metaJson = buildJsonObject {
            put("name", meta?.name.orEmpty())
            put("description", meta?.description.orEmpty())
            put("version", meta?.version.orEmpty())
            put("author", meta?.author.orEmpty())
            put("homepage", meta?.homepage.orEmpty())
        }.toString()
        val metaB64 = LxCryptoUtils.strToBase64(metaJson)

        return """
<!doctype html>
<html>
<head><meta charset="utf-8"></head>
<body>
<script>
(function() {
  const GEN = $gen;
  const B = window.__LuminaLxBridge;
  const textEncoder = new TextEncoder();
  const textDecoder = new TextDecoder('utf-8');

  function decodeB64Utf8(b64) {
    if (!b64) return '';
    const bin = atob(b64);
    const bytes = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
    return textDecoder.decode(bytes);
  }
  function encodeB64Bytes(bytes) {
    const arr = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
    let bin = '';
    const chunk = 0x8000;
    for (let i = 0; i < arr.length; i += chunk) {
      bin += String.fromCharCode.apply(null, arr.subarray(i, Math.min(i + chunk, arr.length)));
    }
    return btoa(bin);
  }
  function decodeB64Bytes(b64) {
    if (!b64) return new Uint8Array(0);
    const bin = atob(b64.replace(/\s+/g, ''));
    const out = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
    return out;
  }
  function dataToB64(data) {
    if (typeof data === 'string') return encodeB64Bytes(textEncoder.encode(data));
    if (Array.isArray(data) || ArrayBuffer.isView(data)) return encodeB64Bytes(new Uint8Array(data.buffer || data, data.byteOffset || 0, data.byteLength || data.length));
    return '';
  }

  const EVENT_NAMES = { request: 'request', inited: 'inited', updateAlert: 'updateAlert' };
  const events = { request: null };
  const httpCallbacks = new Map();
  let httpSeq = 0;
  let initedSent = false;

  const utils = {
    buffer: {
      from(input, encoding) {
        if (typeof input === 'string') {
          if (encoding === 'base64') return decodeB64Bytes(input);
          if (encoding === 'hex') {
            const m = input.match(/.{1,2}/g) || [];
            return new Uint8Array(m.map(h => parseInt(h, 16)));
          }
          if (encoding === 'latin1' || encoding === 'binary') {
            const out = new Uint8Array(input.length);
            for (let i = 0; i < input.length; i++) out[i] = input.charCodeAt(i) & 0xff;
            return out;
          }
          return textEncoder.encode(input);
        }
        if (Array.isArray(input) || ArrayBuffer.isView(input)) {
          return new Uint8Array(input);
        }
        return new Uint8Array(0);
      },
      bufToString(buf, format) {
        if (!(Array.isArray(buf) || ArrayBuffer.isView(buf))) return String(buf || '');
        const arr = new Uint8Array(buf.buffer || buf, buf.byteOffset || 0, buf.byteLength || buf.length);
        if (format === 'hex') {
          let hex = '';
          for (let i = 0; i < arr.length; i++) hex += arr[i].toString(16).padStart(2, '0');
          return hex;
        }
        if (format === 'base64') return encodeB64Bytes(arr);
        if (format === 'binary') return arr;
        return textDecoder.decode(arr);
      }
    },
    crypto: {
      md5(str) {
        return String(B.md5(String(str)));
      },
      randomBytes(size) {
        const out = new Uint8Array(size);
        if (window.crypto && window.crypto.getRandomValues) {
          window.crypto.getRandomValues(out);
        } else {
          for (let i = 0; i < size; i++) out[i] = Math.floor(Math.random() * 256);
        }
        return out;
      },
      aesEncrypt(buffer, mode, key, iv) {
        const resB64 = B.aesEncrypt(dataToB64(buffer), String(mode || 'aes-128-cbc'), dataToB64(key), dataToB64(iv || ''));
        return decodeB64Bytes(resB64);
      },
      rsaEncrypt(buffer, key) {
        const resB64 = B.rsaEncrypt(dataToB64(buffer), String(key || ''));
        return decodeB64Bytes(resB64);
      }
    },
    zlib: {
      inflate(buf) {
        return Promise.resolve(decodeB64Bytes(B.zlibInflate(dataToB64(buf))));
      },
      deflate(buf) {
        return Promise.resolve(decodeB64Bytes(B.zlibDeflate(dataToB64(buf))));
      }
    }
  };

  const scriptMeta = JSON.parse(decodeB64Utf8('$metaB64'));
  const currentScriptInfo = {
    name: scriptMeta.name || '',
    description: scriptMeta.description || '',
    version: scriptMeta.version || '',
    author: scriptMeta.author || '',
    homepage: scriptMeta.homepage || '',
    get rawScript() { return String(B.getRawScript() || ''); }
  };

  globalThis.lx = {
    EVENT_NAMES,
    env: 'mobile',
    version: '2.0.0',
    currentScriptInfo,
    utils,
    on(eventName, handler) {
      if (eventName === EVENT_NAMES.request) {
        events.request = handler;
        return Promise.resolve();
      }
      return Promise.reject(new Error('Unsupported event: ' + eventName));
    },
    send(eventName, data) {
      if (eventName === EVENT_NAMES.inited) {
        if (!initedSent) {
          initedSent = true;
          const platforms = [];
          if (data && data.sources && typeof data.sources === 'object') {
            for (const [k, v] of Object.entries(data.sources)) {
              if (k !== 'local' && v && (!v.actions || v.actions.includes('musicUrl'))) {
                platforms.push(k);
              }
            }
          }
          B.onInitResult(GEN, true, JSON.stringify(platforms));
        }
        return Promise.resolve();
      }
      if (eventName === EVENT_NAMES.updateAlert) {
        return Promise.resolve();
      }
      return Promise.resolve();
    },
    request(url, options, callback) {
      if (typeof options === 'function') {
        callback = options;
        options = {};
      }
      options = options || {};
      const reqId = 'r_' + GEN + '_' + (++httpSeq);
      let aborted = false;
      httpCallbacks.set(reqId, (err, resp) => {
        if (aborted) return;
        if (typeof callback === 'function') {
          if (err) callback(new Error(err), null, null);
          else callback(null, resp, resp.body);
        }
      });
      const safeOpts = {
        method: options.method || 'GET',
        headers: options.headers || {},
        body: options.body !== undefined ? options.body : null,
        form: options.form !== undefined ? options.form : null,
        formData: options.formData !== undefined ? options.formData : null,
        timeout: typeof options.timeout === 'number' ? options.timeout : 5000,
        binary: options.binary === true,
        follow_max: typeof options.follow_max === 'number' ? options.follow_max : -1
      };
      B.onHttpRequest(GEN, reqId, String(url), JSON.stringify(safeOpts));
      return () => {
        aborted = true;
        httpCallbacks.delete(reqId);
        B.cancelHttpRequest(reqId);
      };
    }
  };

  window.__luminaLxHttpCallback = function(reqId, payloadB64) {
    const cb = httpCallbacks.get(reqId);
    if (!cb) return;
    httpCallbacks.delete(reqId);
    try {
      const msg = JSON.parse(decodeB64Utf8(payloadB64));
      if (msg.error) {
        cb(msg.error, null);
      } else {
        const resp = msg.resp;
        if (resp.isBinary && typeof resp.bodyB64 === 'string') {
          resp.body = decodeB64Bytes(resp.bodyB64);
        } else if (typeof resp.rawBody === 'string') {
          const trimmed = resp.rawBody.trim();
          if (trimmed.startsWith('{') || trimmed.startsWith('[')) {
            try { resp.body = JSON.parse(trimmed); } catch (_) { resp.body = resp.rawBody; }
          } else {
            resp.body = resp.rawBody;
          }
        } else {
          resp.body = '';
        }
        delete resp.rawBody;
        delete resp.bodyB64;
        delete resp.isBinary;
        cb(null, resp);
      }
    } catch (e) {
      cb(String(e && e.message || e), null);
    }
  };

  window.__luminaLxInvokeRequest = function(callId, payloadB64) {
    if (!events.request) {
      B.onResolveResult(callId, false, '脚本未注册 request 处理器');
      return;
    }
    try {
      const payload = JSON.parse(decodeB64Utf8(payloadB64));
      Promise.resolve(events.request.call(globalThis.lx, payload))
        .then(res => {
          const url = typeof res === 'string' ? res : (res && typeof res.url === 'string' ? res.url : '');
          if (url && /^https?:\/\//i.test(url)) {
            B.onResolveResult(callId, true, url);
          } else {
            B.onResolveResult(callId, false, '脚本未返回有效音频直链');
          }
        })
        .catch(err => {
          B.onResolveResult(callId, false, String(err && (err.message || err) || '解析失败'));
        });
    } catch (e) {
      B.onResolveResult(callId, false, String(e && (e.message || e) || '脚本执行异常'));
    }
  };

  window.addEventListener('error', function(e) {
    if (!initedSent) {
      initedSent = true;
      B.onInitResult(GEN, false, String(e.message || '脚本语法或运行错误'));
    }
  });

  window.__luminaCheckSettled = function() {
    if (!initedSent && events.request) {
      initedSent = true;
      B.onInitResult(GEN, true, '["wy","tx","kw","kg","mg"]');
    }
  };
})();
</script>
<script src="https://$VIRTUAL_HOST$SCRIPT_PATH?g=$gen"></script>
<script>
(function() {
  setTimeout(function() {
    if (typeof window.__luminaCheckSettled === 'function') {
      window.__luminaCheckSettled();
    }
  }, 2500);
})();
</script>
</body>
</html>
        """.trimIndent()
    }

    private inner class NativeLxBridge {
        @JavascriptInterface
        fun getRawScript(): String = activeScriptText

        @JavascriptInterface
        fun md5(input: String): String = runCatching { LxCryptoUtils.md5(input) }.getOrDefault("")

        @JavascriptInterface
        fun aesEncrypt(dataB64: String, mode: String, keyB64: String, ivB64: String): String =
            runCatching { LxCryptoUtils.aesEncryptBase64(dataB64, mode, keyB64, ivB64) }.getOrDefault("")

        @JavascriptInterface
        fun rsaEncrypt(dataB64: String, pemKey: String): String =
            runCatching { LxCryptoUtils.rsaEncryptBase64(dataB64, pemKey) }.getOrDefault("")

        @JavascriptInterface
        fun zlibInflate(dataB64: String): String =
            runCatching { LxCryptoUtils.zlibInflateBase64(dataB64) }.getOrDefault("")

        @JavascriptInterface
        fun zlibDeflate(dataB64: String): String =
            runCatching { LxCryptoUtils.zlibDeflateBase64(dataB64) }.getOrDefault("")

        @JavascriptInterface
        fun onInitResult(gen: Long, ok: Boolean, dataOrError: String) {
            if (gen != activeGeneration) return
            val def = pendingInitDeferred ?: return
            if (def.isCompleted) return
            if (ok) {
                val platforms = runCatching {
                    (json.parseToJsonElement(dataOrError) as? JsonArray)
                        ?.mapNotNull { it.jsonPrimitive.content.takeIf(String::isNotBlank) }
                        .orEmpty()
                }.getOrDefault(emptyList())
                def.complete(Result.success(platforms))
            } else {
                def.complete(Result.failure(IllegalStateException(dataOrError.ifBlank { "脚本初始化失败" })))
            }
        }

        @JavascriptInterface
        fun onScriptLoadSettled(gen: Long) {
            if (gen != activeGeneration) return
            // Only matters if init still pending after script load settled
        }

        @JavascriptInterface
        fun onResolveResult(callId: String, ok: Boolean, valueOrError: String) {
            val def = pendingResolveMap.remove(callId) ?: return
            if (ok) {
                def.complete(Result.success(valueOrError))
            } else {
                def.complete(Result.failure(IllegalStateException(valueOrError.ifBlank { "解析失败" })))
            }
        }

        @JavascriptInterface
        fun cancelHttpRequest(reqId: String) {
            activeHttpCalls.remove(reqId)?.cancel()
        }

        @JavascriptInterface
        fun onHttpRequest(gen: Long, reqId: String, url: String, optionsJson: String) {
            if (gen != activeGeneration) return
            ioScope.launch {
                val payloadJson = executeHttpForJs(gen, reqId, url, optionsJson)
                if (gen != activeGeneration) return@launch
                val b64 = LxCryptoUtils.strToBase64(payloadJson)
                mainHandler.post {
                    if (gen == activeGeneration) {
                        webView?.evaluateJavascript("window.__luminaLxHttpCallback('$reqId','$b64');", null)
                    }
                }
            }
        }
    }

    private fun executeHttpForJs(
        gen: Long,
        reqId: String,
        url: String,
        optionsJson: String,
    ): String {
        return try {
            val opts = runCatching { json.parseToJsonElement(optionsJson).jsonObject }.getOrNull()
            val method = opts?.get("method")?.jsonPrimitive?.content?.uppercase()?.ifBlank { "GET" } ?: "GET"
            val reqTimeoutMs = (opts?.get("timeout")?.jsonPrimitive?.intOrNull ?: 5000).coerceIn(1500, 12_000).toLong()
            val isBinary = opts?.get("binary")?.jsonPrimitive?.booleanOrNull == true
            val followMax = opts?.get("follow_max")?.jsonPrimitive?.intOrNull ?: -1

            val reqBuilder = Request.Builder().url(url)
            var hasUa = false
            var contentTypeHeader: String? = null

            val headersObj = opts?.get("headers") as? JsonObject
            headersObj?.forEach { (k, v) ->
                val value = jsonElementToString(v)
                if (k.equals("User-Agent", ignoreCase = true)) hasUa = true
                if (k.equals("Content-Type", ignoreCase = true)) contentTypeHeader = value
                if (value.isNotBlank()) {
                    runCatching { reqBuilder.header(k, value) }
                }
            }
            if (!hasUa) {
                reqBuilder.header("User-Agent", DEFAULT_UA)
            }

            if (method == "POST" || method == "PUT" || method == "PATCH") {
                val formObj = opts?.get("form") as? JsonObject
                val formDataObj = opts?.get("formData") as? JsonObject
                val bodyEl = opts?.get("body")
                val requestBody = when {
                    formObj != null -> {
                        FormBody.Builder(StandardCharsets.UTF_8).apply {
                            formObj.forEach { (k, v) -> add(k, jsonElementToString(v)) }
                        }.build()
                    }
                    formDataObj != null -> {
                        FormBody.Builder(StandardCharsets.UTF_8).apply {
                            formDataObj.forEach { (k, v) -> add(k, jsonElementToString(v)) }
                        }.build()
                    }
                    bodyEl != null && bodyEl.toString() != "null" -> {
                        val rawBody = when (bodyEl) {
                            is JsonPrimitive -> if (bodyEl.isString) bodyEl.content else bodyEl.toString()
                            else -> bodyEl.toString()
                        }
                        val ct = contentTypeHeader?.ifBlank { null }
                            ?: if (bodyEl is JsonObject || bodyEl is JsonArray) "application/json; charset=utf-8" else "text/plain; charset=utf-8"
                        rawBody.toRequestBody(ct.toMediaType())
                    }
                    else -> ByteArray(0).toRequestBody(null)
                }
                reqBuilder.method(method, requestBody)
            } else if (method == "HEAD") {
                reqBuilder.head()
            } else if (method == "DELETE") {
                reqBuilder.delete()
            } else {
                reqBuilder.get()
            }

            val callClient = httpClient.newBuilder()
                .connectTimeout(minOf(reqTimeoutMs, 4_500L), TimeUnit.MILLISECONDS)
                .readTimeout(reqTimeoutMs, TimeUnit.MILLISECONDS)
                .writeTimeout(minOf(reqTimeoutMs, 5_000L), TimeUnit.MILLISECONDS)
                .followRedirects(followMax != 0)
                .followSslRedirects(followMax != 0)
                .build()

            val call = callClient.newCall(reqBuilder.build())
            activeHttpCalls[reqId] = call
            try {
                call.execute().use { resp ->
                    val respHeaders = buildJsonObject {
                        resp.headers.toMultimap().forEach { (k, values) ->
                            put(k.lowercase(), values.joinToString(", "))
                        }
                    }
                    val ct = resp.header("Content-Type").orEmpty().lowercase()
                    val isAudioOrBin = isBinary || ct.startsWith("audio/") || ct.startsWith("video/") || ct.startsWith("application/octet-stream")
                    val maxBytes = if (isAudioOrBin) MAX_BINARY_PROBE_BYTES else MAX_TEXT_RESPONSE_BYTES
                    val bytes = readBoundedBytes(resp.body?.byteStream(), maxBytes)

                    buildJsonObject {
                        put("error", JsonPrimitive(null as String?))
                        put("resp", buildJsonObject {
                            put("statusCode", resp.code)
                            put("statusMessage", resp.message)
                            put("headers", respHeaders)
                            put("isBinary", isBinary)
                            if (isBinary) {
                                put("bodyB64", LxCryptoUtils.bytesToBase64(bytes))
                            } else {
                                put("rawBody", String(bytes, StandardCharsets.UTF_8))
                            }
                        })
                    }.toString()
                }
            } finally {
                activeHttpCalls.remove(reqId)
            }
        } catch (e: Exception) {
            activeHttpCalls.remove(reqId)
            if (gen != activeGeneration) return """{"error":"aborted"}"""
            buildJsonObject {
                put("error", e.message ?: "network error")
            }.toString()
        }
    }

    private fun readBoundedBytes(stream: java.io.InputStream?, maxBytes: Int): ByteArray {
        if (stream == null) return ByteArray(0)
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var remaining = maxBytes
        while (remaining > 0) {
            val n = stream.read(buf, 0, minOf(buf.size, remaining))
            if (n <= 0) break
            out.write(buf, 0, n)
            remaining -= n
        }
        return out.toByteArray()
    }

    private fun jsonElementToString(el: JsonElement): String = when (el) {
        is JsonPrimitive -> if (el.isString) el.content else el.toString()
        else -> el.toString()
    }
}
