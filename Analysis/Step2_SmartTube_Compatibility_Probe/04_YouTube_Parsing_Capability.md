# 04. YouTube 数据解析能力与接口审计

> 本报告逐项核验 `MediaServiceCore/mediaserviceinterfaces` 与 `MediaServiceCore/youtubeapi` 是否满足 SkyTubeLegacy（KTV 点播场景）的核心业务需求，且不依赖 SmartTube UI 或登录账号。

## 1. 核心入口与初始化前置条件（`已由源码确认`）

- **唯一主入口**：`YouTubeServiceManager.instance()`（实现 `ServiceManager` 接口），下挂：
  - `getContentService()` → `YouTubeContentService`（搜索、分页、热门、首页）
  - `getMediaItemService()` → `YouTubeMediaItemService`（视频详情 Metadata、视频流 FormatInfo）
- **必需初始化条件**：
  - 必须在调用任何服务前执行 `GlobalPreferences.instance(applicationContext)`！
  - 原因：`AppService.instance().getContext()` 通过 `GlobalPreferences.context()` 获取 `Context`，而 `RetrofitOkHttpHelper`（初始化 Cronet）、`CacheService`（缓存 player JS 与 solver）、`LocaleManager`、`MediaServiceData` 均依赖 `GlobalPreferences`（`已由源码确认`）。
  - **无需 Google / YouTube 登录**：`YouTubeSignInService.checkAuth()` 在未登录时静默跳过，搜索、热门、详情与流解析均支持匿名访问（`已由源码确认`）。

## 2. 逐项业务能力核验表（`已由源码确认`）

| SkyTubeLegacy 核心需求 | SmartTube 对应接口与实现类 | 同步/异步支持 | 关键细节与限制 |
|---|---|---|---|
| **1. YouTube 视频搜索** | `ContentService.getSearch(String query)` / `getSearch(String query, int options)`<br>实现：`YouTubeContentService` → `SearchService2.kt` → `SearchApi` | 同步返回 `List<MediaGroup>`；另有 `getSearchObserve()`（RxJava 2） | 返回按区块划分的 `SearchSectionMediaGroup` 列表（主搜索结果为首组），内部包含 `List<MediaItem>`。支持匿名失败自动 `wrapper.clone()` 重试 |
| **2. 搜索分页与滚动加载** | `ContentService.continueGroup(MediaGroup group)`<br>实现：`YouTubeContentService` → `SearchService2.continueSearch(group.getNextPageKey())` | 同步返回下一页 `MediaGroup`（含新的 `getNextPageKey()`） | 通过 InnerTube `continuation` token 驱动，可直接映射至 SkyTubeLegacy 的 `PageToken` |
| **3. 热门视频 / 推荐列表** | `ContentService.getTrendingObserve()` / 内部 `BrowseService2.getTrending()`；备选 `ContentService.getHome()` | `BrowseService2.getTrending()` 为同步方法（`ContentService` 仅暴露了 `getTrendingObserve()`，但 `getHome()` 有同步版） | **注意细节**：`BrowseService2.getTrending()` 使用 `AppClient.WEB` 请求 YouTube Explore/Trending 页面；若某些地区 Trending 改版为空，可回退 `ContentService.getHome()`（使用 TV 客户端） |
| **4. 视频卡片基础信息** | `MediaItem` 接口（实现：`MediaItemImpl.kt` / `YouTubeMediaItem.java`） | 同步字段读取 | 提供 `getVideoId()`、`getTitle()`、`getSecondTitle()`（作者/播放量/发布时间）、`getDurationMs()`、`getCardImageUrl()`、`getBackgroundImageUrl()`、`getChannelId()`、`isLive()`、`getClickTrackingParams()` |
| **5. 视频详情 Metadata** | `MediaItemService.getMetadata(String videoId)`<br>实现：`YouTubeMediaItemService` → `WatchNextService` | 同步返回 `MediaItemMetadata` | 提供完整标题、频道名、频道 ID、发布时间、观看数、简介、相关推荐等 |
| **6. 视频流解析（URL / 分辨率 / 格式）** | `MediaItemService.getFormatInfo(String videoId)` / `getFormatInfo(videoId, clickTrackingParams)`<br>实现：`FormatInfoWrapper.kt` → `VideoInfoService.java` / `InnertubeService.kt` | 同步返回 `MediaItemFormatInfo`（实现：`YouTubeMediaItemFormatInfo` / `MediaItemFormatInfoImpl`） | 自动跨 10+ `AppClient` 轮询获取首个可播放结果，并完成 `n` 参数（防限速）与 `s` 参数（signatureCipher）批量解密及 PoToken 附加 |
| **7. 缩略图尺寸适配（1280×720 性能要求）** | `MediaItem.getCardImageUrl()` / `DefaultHeaders.kt` | 同步返回 URL | 需注意部分 TV UA 返回 320×180 缩略图，可结合 `videoId` 或 Glide `override(width, height)` 匹配 1280×720 卡片尺寸，避免拉取 `maxresdefault` |
| **8. 请求头与客户端身份管理** | `MediaItemFormatInfo.getClientInfo()`（返回 `clientName`、`clientVersion`、`osName`、`osVersion`、`userAgent`）、`getVisitorCookie()`、`getPoToken()`；底层 `DefaultHeaders.kt` + `RetrofitOkHttpHelper.kt` | 同步获取 | 明确暴露实际命中的 `AppClient` 的 `User-Agent` 及 `Referer` 规则（`AppClient.getRefererUrl(videoId)`），可直接透传给 SkyTubeLegacy 的 `PlaybackSource.headers` 与 ExoPlayer `DefaultHttpDataSourceFactory` |

## 3. 多客户端回退机制详解（`FormatInfoWrapper.kt`，`已由源码确认`）

`FormatInfoWrapper.CLIENT_LIST` 当前按顺序尝试以下客户端（遇到不可播放时自动切换下一个，且保留 `firstInfoWith { it.urlFormats != null }` 作为 480p/360p 常规流兜底）：

1. `AppClient.TV`（LEGACY）— 需 TV PoToken，支持登录态，可能返回 SABR 或 DASH
2. `AppClient.TV_SAMSUNG`（LEGACY）— 源码注释：`Still contains DASH formats`（含直连 DASH）
3. `AppClient.VISIONOS`（LEGACY）— 不需 PoToken，返回 HLS / 自适应流（注释：`no url formats`）
4. `AppClient.TV_DOWNGRADED`（LEGACY）— 使用旧 Cobalt UA（非 TCL 播放器），不需 PoToken
5. `AppClient.WEB`（INNERTUBE）— 需 Web PoToken
6. `AppClient.WEB_EMBED`（LEGACY）— 需 Web PoToken
7. `AppClient.WEB_SAFARI`（LEGACY）— 需 Web PoToken
8. `AppClient.IOS`（LEGACY）— 不需 Web/TV PoToken
9. `AppClient.GEO`（LEGACY）— WEB 地理绕过客户端
10. `AppClient.MWEB`（LEGACY）— 移动 Web 客户端
11. `AppClient.ANDROID_VR`（LEGACY）— 源码注释：`doesn't require pot and cipher`（**不需 PoToken 与 JS 解密！** 对 API 19 极具价值）

## 4. 输出流形态盘点（`YouTubeMediaItemFormatInfo` / `MediaFormat`，`已由源码确认`）

`MediaItemFormatInfo` 可产出 4 类播放形态：
1. **渐进式单流（Progressive）**：`getUrlFormats()`，类型为 `MediaFormat.FORMAT_TYPE_REGULAR`（常见 itag 18 = 360p H.264/AAC MP4，直接可播，无需合并）。
2. **自适应分离音视频流（Adaptive DASH）**：`getAdaptiveFormats()` 且 `format.getFormatType() == FORMAT_TYPE_DASH` 且 `format.getUrl() != null`（含 144p/240p/360p/480p H.264 `video/mp4` + `audio/mp4` AAC，完美适配 ExoPlayer r2.9.6 `MergingMediaSource`！）。
3. **HLS / DASH Manifest**：`getHlsManifestUrl()` / `getDashManifestUrl()`（注意 SkyTubeLegacy 当前仅引入了 `exoplayer-core` 与 `exoplayer-ui`，未引入 `exoplayer-hls` / `exoplayer-dash` 扩展库，因此应优先使用渐进式流与直连自适应音视频 URL 合并播放！）。
4. **SABR 流**：`format.getFormatType() == FORMAT_TYPE_SABR`（`format.getUrl() == null`）且提供 `getServerAbrStreamingUrl()` + `getVideoPlaybackUstreamerConfig()` —— **ExoPlayer r2.9.6 无法播放，详见报告 05 与 06**。

## 5. 尚未在线验证项

- 本次审计遵循只读与离线隔离探针原则，未在真机上发起实时 YouTube 线上网络请求；各客户端（尤其是 `ANDROID_VR`、`TV_DOWNGRADED`、`TV_SAMSUNG`、`VISIONOS`、`IOS`）在当前 YouTube 服务端策略下返回非 SABR `<= 480p` 直连流的实时成功率标注为 **`未验证`**（需在 API 19 设备联调阶段实测）。
