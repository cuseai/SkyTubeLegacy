# 05. SABR、PoToken 与 JS 解密链路专项审计

> 本报告重点核查 SmartTube 最新版引入的三大核心反爬/传输机制——**SABR**、**PoToken (BotGuard)**、**J2V8 JS Challenge Solver (`nsigsolver`)**——评估其是否强制绑定、能否与 ExoPlayer r2.9.6 及 API 19 共存。

## 1. SABR 协议耦合深度分析（`已由源码确认`）

### 1.1 SABR 代码实际分布
全仓扫描 `SmartTube`（含全部 submodule）所有含 `sabr` 的文件后确认：
- **协议解析与媒体源全部位于 `exoplayer-amzn-2.10.6/library/sabr/`**（包含 40+ 个 `.java` 与 `.proto` 文件，如 `DefaultSabrChunkSource`、`SabrManifestParser`、`SabrFragmentedMp4Adapter`、`SabrMatroskaAdapter`、`SabrStream` 等）。
- **`MediaServiceCore/youtubeapi` 中仅保留极轻量的元数据字段与一个可选回调**：
  1. `YouTubeMediaItemFormatInfo` 透传 `serverAbrStreamingUrl` 与 `videoPlaybackUstreamerConfig`。
  2. `YouTubeMediaFormat.from(AdaptiveVideoFormat)` 逻辑为：`mFormatType = format.isBroken() ? FORMAT_TYPE_SABR : FORMAT_TYPE_DASH`（即当格式缺少直连 `url` 时标记为 `FORMAT_TYPE_SABR`）。
  3. `SabrLiveHead.java` 定义静态注册点 `SabrLiveHead.setSource(Source)`，用于直播流向播放器探查 head 序号；Javadoc 明确注明：*“The SABR protocol is the player's: it registers the Source.”* 未注册时 `getSource()` 返回 `null`，`VideoInfoServiceBase.getDashInfoSabr()` 安全返回 `null` 而不抛异常。

### 1.2 SABR 是否强制？能否绕开给 ExoPlayer r2.9.6 使用？
- **结论**：**不强制！** `youtubeapi` 并不要求调用方支持 SABR（`已由源码确认`）。
- 当默认首位客户端（如 `AppClient.TV`）返回 SABR-only（`adaptiveFormats` 中 `url == null` 且 `formatType == FORMAT_TYPE_SABR`）时：
  - `FormatInfoWrapper` 自身还包含 `TV_SAMSUNG`（注释：`Still contains DASH formats`）、`TV_DOWNGRADED`、`IOS`、`VISIONOS`、`ANDROID_VR` 等多客户端，并且 `YouTubeServiceManager.switchNextClientNow()` 允许外部主动触发切换下一个客户端。
  - SkyTubeLegacy 的 `SmartTubeEngineAdapter` 只需**严格过滤掉 `FORMAT_TYPE_SABR` 和 `url == null` 的轨道**；若当前客户端仅产出 SABR 轨道且无直连渐进/自适应流，则调用 `switchNextClientNow()` 重试，或返回不可播错误交由 `VideoEngineManager` 回退至 `NewPipeEngineAdapter`。
- **关键风险**：YouTube 正持续将更多客户端向 SABR 迁移；如果未来 `TV_SAMSUNG` / `TV_DOWNGRADED` / `ANDROID_VR` / `IOS` 全部停止返回直连 DASH/Progressive URL，则在不升级播放器实现 SABR 的前提下，SmartTube 引擎对 ExoPlayer r2.9.6 的直连可用率会下降（`未验证`，取决于 YouTube 线上动态策略）。

## 2. PoToken (BotGuard) 机制与 API 19 兼容性分析（`已由源码确认`）

### 2.1 PoToken 生成路径
- **核心入口**：`PoTokenGate.kt`（由 `VideoInfoServiceBase.transformFormats()` 与 `VideoInfoApiHelper` 调用）。
- **哪些客户端需要 PoToken**（`AppClient.kt`）：
  - `isWebPotRequired = true`：`WEB`, `MWEB`, `WEB_EMBED`, `WEB_SAFARI`, `INITIAL`, `GEO` → 走 `WebPoTokenProvider` → `PoTokenSelector.selectFactory()` 硬编码返回 **`PoTokenWebView4`**。
  - `isTvPotRequired = true`：`TV`, `TV_SAMSUNG` → 走 `TvPoTokenProvider` → 内部同样使用 **`TvPoTokenWebView4`**（WebView 运行 BotGuard 生成 120 字符 session token，并绑定 `livingRoomPoTokenId`）。
  - **无需 PoToken 的客户端**：`TV_DOWNGRADED`、`VISIONOS`、`IOS`、`ANDROID_VR`、`ANDROID`（`PoTokenGate.getPoToken()` 直接返回 `null`！）。
- **是否还有非 WebView 的 PoToken 生成器？**
  - 源码中存在 `PoTokenV8.kt`、`potokencloud/PoTokenCloudService.kt`、`potokencloud2/PoTokenCloudService.kt`，但当前 `PoTokenSelector.kt` **仅激活了 `PoTokenWebView4`**，未启用云端或 V8 PoToken 生成器（`已由源码确认`）。

### 2.2 API 19 上的 PoToken 行为与崩溃安全性
- **崩溃防护完善（`已由源码确认`）**：
  - `WebViewUtil.kt` 使用 `evaluateJavascriptLegacy()` 兼容 API 19；将 API 29 `ThermalService` 隔离至 `@RequiresApi(29)` 内部类。
  - `WebPoTokenProvider.kt` 显式捕获 `BadWebViewException` 及 **`LinkageError`（含 `NoClassDefFoundError`）**，一旦检测到系统 WebView 异常即置 `webViewBadImpl = true` 并安全返回 `null`，不会让整个视频解析崩溃。
  - `TvPoTokenWebView4` 同样捕获 WebView 失败。
- **核心短板（`需要 API 19 设备验证`）**：
  - Android 4.4.2 内置不可升级的 Chromium 30/33 WebView，而 `BotGuardIdentity.kt` 注释显示当前 BotGuard 已高度依赖现代 Chromium WebView（注释提及 Shield WebView 158 / Fire TV WebView 152；老 WebView 极易因缺少 ES6/WebGL/现代 DOM API 导致 `PoTokenWebView4` 初始化失败或产出无效 Token）。
  - 此外，WebView 渲染进程在 Fire TV 上实测额外占用约 **49 MB RAM**（`TvPoTokenProvider.kt` 第 413 行源码注释），在 API 19 低内存 KTV 盒子上需警惕内存峰值。
  - **应对策略**：在 API 19 上若 WebView PoToken 失败，SmartTube 自动降级返回 `null` Token 并尝试不依赖 PoToken 的客户端（`TV_DOWNGRADED`、`ANDROID_VR`、`IOS`、`VISIONOS`），且不允许绕过认证或伪造无效机制。

## 3. JS 签名/限速解密 (`n`-sig / `sig`) 与 J2V8 依赖分析（`已由源码确认`）

### 3.1 当前实现架构
- `VideoInfoServiceBase.transformFormats()` 调用 `AppService.instance().bulkSigExtract(client, nParams, sParams)`。
- 实际执行路径：`WebPlayerDataExtractor` / `TclPlayerDataExtractor` → `BasePlayerDataExtractor` → **`V8ChallengeProvider`** → `com.eclipsesource.v8.V8`（**J2V8 原生引擎**）。
- `V8ChallengeProvider` 从 `assets/nsigsolver/` 加载 **`meriyah-6.1.4.min.js`（ES2020+ JS 解析器）+ `astring-1.9.0.min.js`（AST 代码生成器）+ `yt.solver.core.js`（yt-dlp EJS 求解器）**，在 V8 中解析 YouTube `base.js` / `tv-player-es6-tcl.js` 并解密 `n` 与 `sig`。
- **缓存与内存特性**：`V8ChallengeProvider` 在内存中常驻已预处理的 V8 Runtime（空闲 30 分钟后通过 `RELEASE_IDLE_MS` 释放），注释指出每次重建 V8 耗时 1.9–2.1 秒（Mi Box），常驻后单次解密仅 67–175 ms。

### 3.2 能否脱离 J2V8 改用 SkyTubeLegacy 现有的 Rhino (`1.7.15`)？
- **结论：短期不可直接无痛替换**（`已由源码确认`）。
  1. 虽然 `V8ChallengeProvider` 继承自抽象类 `JsRuntimeChalBaseJCP : JsChallengeProvider`，但 `WebPlayerDataExtractor` 与 `TclPlayerDataExtractor` 均直接硬编码引用 `V8ChallengeProvider`，且旧的 `V8Runtime.java` 也直接 import `com.eclipsesource.v8.V8`。
  2. `yt.solver.core.js` + `meriyah-6.1.4.min.js` 依赖现代 V8 的 ES6+ 特性与执行速度；强行在 Rhino 1.7.15 上运行现代 `meriyah` AST 解析 2 MB 的 `base.js` 不仅需要重写 Provider，还存在语法不兼容或十秒级卡顿/OOM 风险。
  3. **好消息**：`SharedModules/j2v8` 预编译的 `armeabi-v7a/libj2v8.so` 经 ELF 核验确实是以 **NDK r18 + API 17** 编译（静态链接 STL，无 API 21+ 缺失符号），技术上可在 API 19 上直接加载使用——代价是 **单 `armeabi-v7a` 架构增加 24.33 MB 未压缩 `.so`**（APK 内压缩后约 9–10 MB）。
