<div align="center">

# 浅音 · Lumina Music

**一款融合 Liquid Glass 液态玻璃美学、网易云音乐官方直连与洛雪多源聚合的 Android 原生音乐播放器**

[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-141518?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1.0-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-FA2D48?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![Release](https://img.shields.io/badge/Release-v2.3.0-FA2D48?style=flat-square)](https://github.com/icebin724/LuminaMusic/releases/latest)
[![License](https://img.shields.io/badge/License-MIT-6E737D?style=flat-square)](LICENSE)

[立即下载 APK](https://github.com/icebin724/LuminaMusic/releases/latest) · [界面预览](#-界面预览) · [核心特性](#-核心特性) · [本地构建](#-本地编译构建)

</div>

---

## ✨ 简介

**浅音 (Lumina Music)** 是一款基于 **Kotlin + Jetpack Compose + Media3** 从零打造的 Android 原生音乐播放器。

界面设计克制纯粹，采用 **浅色瓷白** 与 **暗色黑曜石液态玻璃** 双套高质感主题，结合实时背景模糊（Haze）与弹簧触感反馈，兼顾流畅的听歌体验与现代视觉审美。在音源架构上，支持 **网易云音乐纯客户端直连登录同步** 与 **洛雪自定义音源脚本（LX `.js`）+ 多平台极速并发解析**，无需部署任何外部服务端，开箱即用。

---

## 📱 界面预览

### 浅色瓷白 & 暗色黑曜石液态玻璃

<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/01-home-light.png" alt="浅色模式首页" width="210" />
      <br /><sub><b>浅色瓷白 · Music 首页</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/02-mine-light.png" alt="浅色模式我的" width="210" />
      <br /><sub><b>浅色瓷白 · Mine 个人曲库</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/03-player-light.png" alt="浅色模式播放页" width="210" />
      <br /><sub><b>浅色液态玻璃 · 播放详情页</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/04-player-dark.png" alt="暗色模式播放页" width="210" />
      <br /><sub><b>暗色液态玻璃 · 播放详情页</b></sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/06-home-dark.png" alt="暗色模式首页" width="210" />
      <br /><sub><b>暗色液态玻璃 · Music 首页</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/05-mine-dark.png" alt="暗色模式我的" width="210" />
      <br /><sub><b>暗色液态玻璃 · Mine 个人曲库</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/08-settings-overview.png" alt="设置与音源中心" width="210" />
      <br /><sub><b>设置中心 · 外观与音源解耦</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/07-settings-source.png" alt="音质策略与洛雪音源管理" width="210" />
      <br /><sub><b>音质策略 · 洛雪音源管理</b></sub>
    </td>
  </tr>
</table>

---

## 🚀 核心特性

### 🎨 克制高级的 Liquid Glass 液态玻璃交互
- **双套主题体系**：全局支持「浅色瓷白 / 暗色液态玻璃 / 跟随系统」；播放详情页右上角日月按钮可**独立切换播放页明暗模式**，不影响其他页面主题。
- **实时背景模糊与高光描边**：基于 `Haze 1.5.4` 实现底部三段式悬浮液态玻璃停靠栏（首页球 + 迷你播放胶囊 + 个人球）、弧面顶部高光反光与弹性按压反馈。
- **无冗余广告元素**：纯白/黑曜石极简卡片流 + 玫瑰红 `#FA2D48` 点缀色，专注音乐本身。

### ☁️ 网易云音乐纯客户端官方直连（无需后端）
- **三合一官方登录**：内置 WebView 网页登录、EAPI 官方二维码扫码登录、手动粘贴 `MUSIC_U` / Cookie。
- **云端曲库同步**：自动同步头像、昵称、VIP 标识、每日推荐 30 首、私人漫游 FM、「我喜欢的音乐」、自建歌单与收藏歌单，完整保留歌单自建封面，红心收藏双向同步。
- **网易云歌曲评论区**：在网易云主音源模式下，播放页可直接进入歌曲评论区，支持查看精彩热评与最新评论、分页加载、点赞、回复及发表评论。

### 🔌 洛雪多音源引擎 & 零卡顿极速播放管道
- **音源与推荐曲库解耦**：
  - **主音源选择**：支持在「网易云音乐」与「洛雪多源聚合」间自由切换；播放页顶部药丸实时区分标注真实解析内核（如 `网易云官方 · SQ` vs `洛雪·CCNET(网易云) · 320K` / `洛雪·CCNET(QQ) · 320K`），切换后原位无缝生效；
  - **主页推荐曲库**：未登录网易云时默认采用免登录「QQ 音乐曲库」，登录网易云后可在 QQ / 网易云之间自由切换。
- **WebView V8 洛雪自定义音源运行时**：完整对齐 `lx-music-mobile` `globalThis.lx` 协议（含现代 ES2024+ `async/await` 与 `AES/RSA/MD5/Zlib` 原生加解密桥接），默认预置 `CCNET-quiet` 多源聚合脚本并支持导入任意在线链接或本地 `.js` 洛雪音源，在设置页一键切换、更新与删除。
- **极速切歌与后台/锁屏防断流**：自动识别 30s VIP 试听片段并触发多源并发竞速解锁；开启 `WAKE_MODE_NETWORK` 唤醒锁与 3 分钟音频大缓冲池，后台/锁屏遇链接过期或网络波动自动原位刷新续播；起播后静默预加载下一首音频直链与双语歌词。

### 🎧 沉浸播放与曲库管理
- **Media3 后台播放**：基于 `ExoPlayer` + `MediaSessionService`，完整支持后台播放、锁屏与通知栏播控。
- **全屏双语同步歌词**：点击封面或歌词区进入全屏滚动双语歌词，支持点击歌词精准跳转、双语译文开关、字号切换与上下羽化渐隐。
- **0–120 分钟滑动标尺定时关闭**：播放页底部集成闹钟定时关闭，支持横向拖动/点按设定 0–120 分钟、实时倒计时显示与「播完整首歌再停止」。
- **完整大歌单加载 & 实时热搜**：支持网易云与 QQ 超过 100 首乃至上千首大歌单全量分批加载；搜索页「热门探索」自动同步实时热搜词并支持一键刷新；首页与个人页返回精准保持原滚动位置；歌单与播放队列均支持多选批量管理，「我的」页面支持本地相册自定义头像。

---

## 📦 下载与安装

前往项目的 **[Releases 页面](https://github.com/icebin724/LuminaMusic/releases/latest)** 下载最新版本的正式签名安装包 `LuminaMusic-v2.3.0.apk`，直接安装到 Android 8.0 (API 26) 及以上设备即可使用。

> 首次安装未知来源应用时，请在系统提示中允许安装。后续同签名版本可直接覆盖更新，保留本地配置与歌单数据。

---

## 🛠 技术栈与项目结构

- **语言与界面**：Kotlin 2.1.0、Jetpack Compose（BOM `2025.02.00`）、Material 3
- **液态玻璃模糊**：`dev.chrisbanes.haze:haze:1.5.4`
- **音频播放**：AndroidX Media3 (`ExoPlayer` + `MediaSessionService` + `OkHttpDataSource`)
- **网络与序列化**：OkHttp 4.12.0、`kotlinx.serialization`、Coil 2.7.0、AndroidX Palette
- **脚本引擎与二维码**：Android WebView Chromium V8（现代 LX `.js` 自定义音源沙箱）+ Mozilla Rhino 1.7.15、ZXing Core 3.5.3
- **持久化**：AndroidX DataStore Preferences + 独立本地脚本磁盘缓存

```text
app/src/main/java/com/lumina/music/
├── LuminaApp.kt                      # 全局容器与 Coil 防盗链配置
├── MainActivity.kt                   # 主入口、状态栏明暗联动、全局导航与浮层
├── data/
│   ├── model/MusicModels.kt          # 主题、音源、推荐曲库、歌曲、歌单与评论模型
│   ├── lyrics/LrcParser.kt           # 双语 LRC 歌词解析与二分时间轴匹配
│   ├── lx/WebViewLxJsRuntime.kt      # Chromium V8 无头洛雪 `.js` 运行时与原生桥接
│   ├── lx/LxCryptoUtils.kt           # AES / RSA / MD5 / Zlib 加解密桥接实现
│   ├── lx/LxScriptStorage.kt         # 多音源 `.js` 脚本本地磁盘缓存管理
│   ├── lx/LxMusicSourceEngine.kt     # 洛雪多音源引擎与健康检测
│   ├── netease/NeteaseCrypto.kt      # 纯 Kotlin WEAPI / EAPI 加密实现
│   ├── netease/NeteaseOfficialClient.kt # 网易云登录、同步、推荐、直连播放与评论客户端
│   ├── repo/MusicRepository.kt       # 多平台发现、真刷新、音频内核路由、并发竞速与预加载
│   └── store/LibraryStore.kt         # DataStore 持久化存储与旧配置自动迁移
├── player/
│   ├── LuminaPlaybackService.kt      # Media3 后台播放服务
│   └── PlayerController.kt           # 播放队列、预加载、定时关闭与切歌调度
└── ui/
    ├── LuminaViewModel.kt            # 全局状态管理
    ├── theme/LuminaTheme.kt          # 浅色瓷白 / 暗色液态玻璃调色板
    ├── components/LiquidGlass.kt     # 液态玻璃组件、悬浮底栏与弹簧交互
    └── screens/
        ├── HomeScreen.kt             # 首页发现与真刷新
        ├── MineScreen.kt             # 个人主页与同步歌单
        ├── PlayerOverlay.kt          # 沉浸播放页与全屏双语歌词
        ├── SleepTimerSheet.kt        # 0–120 分钟滑动标尺定时关闭
        ├── CommentsOverlay.kt        # 网易云评论区（热评/最新/发评/回复/点赞）
        ├── NeteaseLoginScreen.kt     # 网易云三合一登录页
        └── SecondaryScreens.kt       # 搜索、多选歌单详情、设置中心与播放队列
```

---

## 💻 本地编译构建

### 环境要求
- JDK 17+（推荐 JDK 21）
- Android SDK（`compileSdk = 35`，`minSdk = 26`）

### 编译步骤
```bash
# 1. 克隆仓库
git clone https://github.com/icebin724/LuminaMusic.git
cd LuminaMusic

# 2. (可选) 如需使用自定义签名构建 Release APK，请复制模板并填入签名信息
cp keystore.properties.example keystore.properties

# 3. 构建 Debug 或 Release APK
./gradlew assembleDebug
# 或
./gradlew assembleRelease
```

---

## 🙏 致谢与免责声明

### 致谢
- 洛雪音乐自定义音源协议参考：[lyswhut/lx-music-mobile](https://github.com/lyswhut/lx-music-mobile)
- 液态玻璃实时模糊库：[chrisbanes/haze](https://github.com/chrisbanes/haze)
- 媒体播放框架：[AndroidX Media3](https://github.com/androidx/media)

### 免责声明
本项目仅用于 Android 原生开发技术交流与学习，**不内置任何受版权保护的音频文件或商业分发内容**，亦不用于任何商业用途。所有音乐数据、歌词与评论均来自第三方平台公开接口或用户自行登录/导入的音源配置，版权归各自版权方所有。如涉及侵权，请联系删除。

---

## 📄 开源协议

本项目基于 [MIT License](LICENSE) 开源。
