package com.lumina.music.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.lumina.music.ui.NeteaseQrUiState
import com.lumina.music.ui.components.LiquidGlassOrb
import com.lumina.music.ui.components.blockTouchThrough
import com.lumina.music.ui.components.liquidSpringClick
import com.lumina.music.ui.components.luminaCardSurface
import com.lumina.music.ui.theme.LocalLuminaColors
import kotlinx.coroutines.delay

@Composable
fun NeteaseLoginScreen(
    qrState: NeteaseQrUiState,
    isBusy: Boolean,
    errorMessage: String?,
    onBack: () -> Unit,
    onStartQr: () -> Unit,
    onStopQr: () -> Unit,
    onSubmitCookie: (String) -> Unit,
) {
    val colors = LocalLuminaColors.current
    var selectedTab by remember { mutableIntStateOf(0) } // 0=WebView, 1=QR, 2=Cookie

    LaunchedEffect(selectedTab) {
        if (selectedTab == 1) {
            onStartQr()
        } else {
            onStopQr()
        }
    }

    DisposableEffect(Unit) {
        onDispose { onStopQr() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .blockTouchThrough()
            .background(colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LiquidGlassOrb(onClick = onBack, size = 42.dp) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = colors.inkPrimary,
                    modifier = Modifier.size(21.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = "登录网易云音乐",
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.inkPrimary,
                )
                Text(
                    text = "本地直连官方加密通道，凭据仅保存在本机",
                    fontSize = 12.sp,
                    color = colors.inkSecondary,
                )
            }
        }

        // 3 Clean Mode Tabs
        val tabs = listOf("网页登录(推荐)", "扫码登录", "Cookie")
        Row(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .fillMaxWidth()
                .luminaCardSurface(shape = RoundedCornerShape(18.dp), elevation = 6.dp)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            tabs.forEachIndexed { idx, label ->
                val active = selectedTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) colors.primaryButtonBg else Color.Transparent)
                        .liquidSpringClick(pressedScale = 0.96f) { selectedTab = idx }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) colors.primaryButtonFg else colors.inkSecondary,
                    )
                }
            }
        }

        if (!errorMessage.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.accentSoft)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Text(
                    text = errorMessage,
                    fontSize = 12.5.sp,
                    color = colors.accent,
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        when (selectedTab) {
            0 -> WebViewNeteaseLoginTab(
                isBusy = isBusy,
                onCapturedCookie = onSubmitCookie,
            )
            1 -> QrNeteaseLoginTab(
                qrState = qrState,
                isBusy = isBusy,
                onRefreshQr = onStartQr,
            )
            2 -> ManualCookieLoginTab(
                isBusy = isBusy,
                onSubmitCookie = onSubmitCookie,
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebViewNeteaseLoginTab(
    isBusy: Boolean,
    onCapturedCookie: (String) -> Unit,
) {
    val colors = LocalLuminaColors.current
    var alreadyTriggered by remember { mutableStateOf(false) }

    fun readMergedCookies(): String {
        val cm = CookieManager.getInstance()
        cm.flush()
        val c1 = cm.getCookie("https://music.163.com").orEmpty()
        val c2 = cm.getCookie("https://y.music.163.com").orEmpty()
        return listOf(c1, c2).filter { it.isNotBlank() }.joinToString("; ")
    }

    // Auto-poll CookieManager every 1.2s so login completes automatically as soon as MUSIC_U lands
    LaunchedEffect(Unit) {
        while (!alreadyTriggered) {
            delay(1200L)
            val merged = readMergedCookies()
            if (merged.contains("MUSIC_U=")) {
                val musicUVal = merged.substringAfter("MUSIC_U=").substringBefore(";").trim()
                if (musicUVal.length > 20) {
                    alreadyTriggered = true
                    onCapturedCookie(merged)
                    break
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "在下方登录成功后会自动识别并返回",
                fontSize = 12.sp,
                color = colors.inkSecondary,
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.primaryButtonBg)
                    .liquidSpringClick(enabled = !isBusy) {
                        val merged = readMergedCookies()
                        onCapturedCookie(merged)
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = if (isBusy) "校验中..." else "读取登录态",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primaryButtonFg,
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(bottom = 12.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color.White),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val cm = CookieManager.getInstance()
                    cm.setAcceptCookie(true)
                    cm.removeAllCookies(null)
                    cm.flush()

                    WebView(ctx).apply {
                        cm.setAcceptThirdPartyCookies(this, true)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        settings.userAgentString =
                            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                val url = request?.url?.toString().orEmpty()
                                // Prevent opening external app intent schemes inside login flow
                                return !(url.startsWith("http://") || url.startsWith("https://"))
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                val merged = readMergedCookies()
                                if (!alreadyTriggered && merged.contains("MUSIC_U=")) {
                                    val v = merged.substringAfter("MUSIC_U=").substringBefore(";").trim()
                                    if (v.length > 20) {
                                        alreadyTriggered = true
                                        onCapturedCookie(merged)
                                    }
                                }
                            }
                        }
                        loadUrl("https://music.163.com/m/login")
                    }
                },
            )
            if (isBusy) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .blockTouchThrough()
                        .background(Color.Black.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun QrNeteaseLoginTab(
    qrState: NeteaseQrUiState,
    isBusy: Boolean,
    onRefreshQr: () -> Unit,
) {
    val colors = LocalLuminaColors.current
    val qrBitmap = remember(qrState.session?.qrUrl) {
        qrState.session?.qrUrl?.let { generateQrBitmap(it, 520) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .luminaCardSurface(shape = RoundedCornerShape(26.dp), elevation = 10.dp)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(224.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White)
                    .padding(14.dp),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    qrState.isLoading || isBusy -> {
                        CircularProgressIndicator(color = Color(0xFF141518), strokeWidth = 2.5.dp)
                    }
                    qrBitmap != null -> {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "网易云登录二维码",
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    else -> {
                        Text(
                            text = "二维码生成失败",
                            color = Color(0xFF6E737D),
                            fontSize = 13.sp,
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (qrState.statusCode == 802 || qrState.statusCode == 803) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = qrState.statusText.ifBlank { "使用另一台设备的网易云音乐 App 扫码" },
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.inkPrimary,
                    textAlign = TextAlign.Center,
                )
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = "若只有一台手机，建议切换至左侧「网页登录」标签，可直接短信或密码快捷登录",
                fontSize = 12.sp,
                color = colors.inkSecondary,
                textAlign = TextAlign.Center,
                lineHeight = 17.sp,
            )

            Spacer(Modifier.height(18.dp))

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.canvas)
                    .liquidSpringClick(onClick = onRefreshQr)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = colors.inkPrimary,
                    modifier = Modifier.size(17.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "刷新二维码",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.inkPrimary,
                )
            }
        }
    }
}

@Composable
private fun ManualCookieLoginTab(
    isBusy: Boolean,
    onSubmitCookie: (String) -> Unit,
) {
    val colors = LocalLuminaColors.current
    var cookieInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .luminaCardSurface(shape = RoundedCornerShape(24.dp), elevation = 8.dp)
                .padding(18.dp),
        ) {
            Text(
                text = "粘贴 MUSIC_U 或完整 Cookie",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = colors.inkPrimary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "支持直接粘贴浏览器中 music.163.com 的完整 Cookie 字符串，或单独粘贴 MUSIC_U 的值，应用会自动补齐 __csrf 会话令牌。",
                fontSize = 12.sp,
                color = colors.inkSecondary,
                lineHeight = 17.sp,
            )
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = cookieInput,
                onValueChange = { cookieInput = it },
                placeholder = { Text("MUSIC_U=...", color = colors.inkTertiary) },
                minLines = 3,
                maxLines = 5,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.inkPrimary,
                    unfocusedBorderColor = colors.divider,
                    focusedTextColor = colors.inkPrimary,
                    unfocusedTextColor = colors.inkPrimary,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.primaryButtonBg)
                    .liquidSpringClick(enabled = !isBusy && cookieInput.isNotBlank()) {
                        onSubmitCookie(cookieInput)
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = colors.primaryButtonFg,
                    )
                } else {
                    Text(
                        text = "验证并登录",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primaryButtonFg,
                    )
                }
            }
        }
    }
}

private fun generateQrBitmap(content: String, sizePx: Int): Bitmap? = runCatching {
    val hints = mapOf(
        EncodeHintType.CHARACTER_SET to "UTF-8",
        EncodeHintType.MARGIN to 1,
    )
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
    val pixels = IntArray(sizePx * sizePx)
    for (y in 0 until sizePx) {
        val offset = y * sizePx
        for (x in 0 until sizePx) {
            pixels[offset + x] = if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE
        }
    }
    Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
        setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
    }
}.getOrNull()
