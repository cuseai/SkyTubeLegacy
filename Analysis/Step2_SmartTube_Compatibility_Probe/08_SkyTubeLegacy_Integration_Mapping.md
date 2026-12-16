# 08. SkyTubeLegacy 架构对接与 480p 硬上限映射方案

> 本报告仅作为 Step 3 正式集成的架构蓝图，Step 2 阶段不对 SkyTubeLegacy 做任何代码改动。所有接口均对照 Step 1 已落地的 `free.rm.skytube.engine.*` 源码逐一核验（`已由源码确认`）。

## 1. 初始化与生命周期接入点

- **初始化位置**：`SkyTubeApp.onCreate()`（在任何引擎调用前执行，非阻塞）。
  - 调用 `GlobalPreferences.instance(getApplicationContext())` 初始化 SmartTube 底层 `Context` 持有者。
  - **禁止**在主线程冷启动即调用 `YouTubeServiceManager.instance().warmUpCacheIfNeeded()`（避免在 API 19 低内存 KTV 盒子上提前拉起 WebView / J2V8 导致启动卡顿或 OOM）；应按需在首次使用 `SmartTubeEngineAdapter` 时在后台线程初始化。

## 2. `VideoEngine` 接口到 `MediaServiceCore` 精确映射表（`已由源码确认`）

SkyTubeLegacy Step 1 已定义 `free.rm.skytube.engine.api.VideoEngine` 统一接口，Step 3 只需替换当前 `SmartTubeEngineAdapter` 占位桩：

| `VideoEngine` 方法 | SmartTube 调用链路（优先同步 API，屏蔽 RxJava 2） | 返回模型转换规则 |
|---|---|---|
| `getEngineType()` | 固定返回 `EngineType.SMARTTUBE` | — |
| `isAvailable()` | 检查 `GlobalPreferences.isInitialized()` 且 SmartTube 引擎开关启用 | 返回 `true` / `false` |
| `searchVideos(query, pageToken)` | 首页：`YouTubeServiceManager.instance().getContentService().getSearch(query)` 取首个非空 `MediaGroup`；<br>翻页：若 `pageToken != null`，通过 `SearchService2.continueSearch(pageToken.getToken())` 或缓存的 `MediaGroup` 调用 `contentService.continueGroup(group)` | `MediaItem` → `VideoInfo`（映射 `videoId`, `title`, `secondTitle`, `durationMs/1000`, `cardImageUrl`, `channelId`, `isLive`）；`group.getNextPageKey()` → `PageToken` |
| `getTrending(pageToken)` | 优先：`contentService.getTrendingObserve().blockingFirst()`（若返回空则回退 `contentService.getHome()`）；<br>翻页：`contentService.continueGroup(group)` | 同上，映射为 `PagedVideos` |
| `getVideoDetails(videoId)` | `YouTubeServiceManager.instance().getMediaItemService().getMetadata(videoId)` | `MediaItemMetadata` → `VideoDetails`（标题、作者、频道 ID、时长、简介、观看数） |
| `getStreamInfo(videoId)` | `YouTubeServiceManager.instance().getMediaItemService().getFormatInfo(videoId)`；若返回 `null` 或 **仅含 SABR 轨道**（无直连 Progressive/Adaptive URL），最多循环 `switchNextClientNow()` 重试 2 次非 SABR 客户端，仍失败则返回 `EngineResult.failure(...)` 触发 `VideoEngineManager` 回退 `NewPipeEngineAdapter` | 见下文 §3 严格过滤与 480p 强制映射 |
| `getSupportedResolutions(streamInfo)` | 保持现有实现：`CappedStreamSelector.getAvailableHeights(streamInfo, true)` | 严格返回 `<= 480` 的有序分辨率列表 |

## 3. `MediaItemFormatInfo` → `UnifiedStreamInfo` 与 480p 硬上限强制映射

为确保 SmartTube 返回的 720p/1080p/4K 或 SABR 轨道**绝对无法绕过** SkyTubeLegacy 的 480p 硬限制与 ExoPlayer r2.9.6 兼容性，映射层必须执行四级硬过滤：

1. **提取统一请求头 `defaultHeaders`**：
   - `User-Agent` ← `formatInfo.getClientInfo().getUserAgent()`（空则回退 `DefaultHeaders.APP_USER_AGENT`）
   - `Cookie` ← 若 `formatInfo.getVisitorCookie()` 非空则写入
   - `Referer` ← 若命中 Web/TV Web 客户端则附加 `https://www.youtube.com/tv` 或 `https://www.youtube.com/watch?v=<videoId>`
2. **过滤与转换 Progressive 流（`formatInfo.getUrlFormats()`）**：
   - 仅保留：`format.getUrl() != null && !format.getUrl().isEmpty()` 且 `format.getFormatType() == MediaFormat.FORMAT_TYPE_REGULAR` 且 `!format.isOtf()`。
   - 提取真实像素高度 `height = format.getHeight()`（若为 0 则从 `qualityLabel` 如 `"360p"` 兜底解析；仍未知则拒绝）。
   - 映射为 `PlaybackSource(url, audioUrl=null, width, height, fps, bitrateBps, codec, containerFormat, StreamDeliveryType.PROGRESSIVE, videoOnly=false, defaultHeaders, qualityLabel)`。
3. **过滤与转换 Adaptive 音视频流（`formatInfo.getAdaptiveFormats()`）**：
   - **硬拒 SABR 与 OTF**：严格跳过 `format.getFormatType() == MediaFormat.FORMAT_TYPE_SABR`、`format.getUrl() == null`、`format.isOtf()`！
   - **视频轨道**（`mimeType.startsWith("video/")`）：映射为 `PlaybackSource(..., StreamDeliveryType.ADAPTIVE_MERGED, videoOnly=true, ...)`，完整保留 `codec`（如 `avc1.4d401e` vs `vp9` vs `av01`）供 `CappedStreamSelector` 优先选择 H.264/MP4！
   - **音频轨道**（`mimeType.startsWith("audio/")`）：映射为 `AudioTrackInfo(url, bitrateBps, codec, containerFormat, language)`，优先保留 `audio/mp4` (AAC/mp4a) 轨道以兼容 Android 4.4.2 硬件/标准解码器。
4. **交由 `CappedStreamSelector` 统一裁决（`<= 480p` 硬门槛）**：
   - `CappedStreamSelector` 在底层过滤所有 `height > 480` 的 `PlaybackSource`（即便 SmartTube 原始列表包含 720p/1080p/2160p，也绝不进入播放器和 UI 分辨率菜单）。
   - 在 `<= 480p` 合规轨道中优先 H.264/MP4（适合 ARMv7 硬件解码），兼容 Progressive 单流与 Adaptive 音视频合并播放（`MergingMediaSource`）。
   - 若没有任何 `height <= 480` 且可直连播放的合规轨道（例如全为 >480p 或全为 SABR），**明确返回失败**，严禁回退至 >480p 轨道，由 `VideoEngineManager` 决定是否切换备用引擎。

## 4. 双引擎协同与降级策略（`VideoEngineManager`）

- 推荐策略：**双引擎并存、可配置主备**（例如默认优先 `NewPipeEngineAdapter` 或 `SmartTubeEngineAdapter`，另一方作为自动故障转移兜底）：
  - 当主引擎因 YouTube 签名更新、PoToken 失败或 SABR-only 无法产出 `<= 480p` 直连流时，`VideoEngineManager` 自动无缝切至备引擎重试一次，显著提升 KTV 场景的长期点播存活率。
- **RxJava 边界隔离**：SkyTubeLegacy 主工程继续仅使用 RxJava 3 (`io.reactivex.rxjava3.*`)；`SmartTubeEngineAdapter` 内部仅调用 SmartTube 的同步方法（或就地 `.blockingFirst()`），严禁将 RxJava 2 类型暴露到 `engine.api` 之外。
