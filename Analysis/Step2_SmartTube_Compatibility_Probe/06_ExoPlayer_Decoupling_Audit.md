# 06. ExoPlayer 解耦与 r2.9.6 播放兼容审计

## 1. 目标模块与 SmartTube 定制版 ExoPlayer (`exoplayer-amzn-2.10.6`) 的耦合审计

对以下 5 个模块的全量 `.java` 与 `.kt` 源码及全部 `build.gradle` 进行了精确正则扫描（检索 `com.google.android.exoplayer`、`exoplayer2`、`ExoPlayer`、`SimpleExoPlayer`、`MediaSource`、`DataSource.Factory`、`TrackSelection`、`smarttubetv`、`common`）：

| 模块 | Gradle 依赖 ExoPlayer/common/UI？ | 源码 import / 代码引用 ExoPlayer？ | 仅注释中提及 ExoPlayer 的位置 | 验证状态 |
|---|---|---|---|---|
| `MediaServiceCore/mediaserviceinterfaces` | **否** | **0 处** | 0 处 | `已由源码确认` + `已由隔离编译验证` |
| `MediaServiceCore/youtubeapi` | **否** | **0 处** | 1 处（`CaptionTrack.java:10` Javadoc） | `已由源码确认` + `已由隔离编译验证` |
| `SharedModules/sharedutils` | **否** | **0 处** | 2 处（`CronetManager.kt:29`、`DeviceHelpers.java:368` 注释） | `已由源码确认` + `已由隔离编译验证` |
| `SharedModules/commons-io-2.8.0` | **否** | **0 处** | 0 处 | `已由源码确认` + `已由隔离编译验证` |
| `SharedModules/j2v8` | **否** | **0 处** | 0 处 | `已由源码确认` + `已由隔离编译验证` |

**核心结论**：SmartTube 的数据层（`MediaServiceCore` + `SharedModules/sharedutils`）与播放器层（`exoplayer-amzn-2.10.6`）和 UI/业务层（`common`、`smarttubetv`）实现了**彻底的编译期与运行时解耦**。我们在隔离探针构建中完全排除了 `smarttubetv`、`common` 和 `exoplayer-amzn-2.10.6`，三个目标模块全部成功编译产出 `.aar`（`已由隔离编译验证`）。

## 2. SmartTube 流输出与 SkyTubeLegacy 现有 ExoPlayer r2.9.6 的适配矩阵

SkyTubeLegacy 当前保留的播放器依赖为：
- `com.github.google.ExoPlayer:exoplayer-core:r2.9.6`
- `com.github.google.ExoPlayer:exoplayer-ui:r2.9.6`
- 播放入口为 Step 1 建立的 `PlaybackManager`（使用 `ExtractorMediaSource` + `MergingMediaSource`，并在 `DefaultTrackSelector` 上硬限制 `maxVideoSize = 854x480`）。

| SmartTube `MediaItemFormatInfo` 产出流形态 | ExoPlayer r2.9.6 (`exoplayer-core`) 支持度 | 如何对接 `PlaybackManager` | 480p 硬上限保证方式 | 验证状态 |
|---|---|---|---|---|
| **Progressive 单流** (`getUrlFormats()`, `FORMAT_TYPE_REGULAR`, 如 itag 18 = 360p H.264/AAC MP4) | **完全支持** (`ExtractorMediaSource`) | 直接映射为 `PlaybackSource(deliveryType = PROGRESSIVE, videoOnly = false)`，透传 `User-Agent` 等请求头 | 检查 `format.getHeight() <= 480`（通过 `CappedStreamSelector`） | `已由源码确认` |
| **Adaptive 分离音视频直连 URL** (`getAdaptiveFormats()`, `FORMAT_TYPE_DASH`, `url != null`, 如 480p itag 135 H.264 `video/mp4` + itag 140 AAC `audio/mp4`) | **完全支持** (`MergingMediaSource(videoSource, audioSource)`) | 分别映射为 `PlaybackSource(deliveryType = ADAPTIVE_MERGED, videoOnly = true)` 与 `AudioTrackInfo`，由 `CappedStreamSelector` 配对后交 `PlaybackManager` 合并播放 | 双重拦截：`CappedStreamSelector` 过滤 `height <= 480` 且优先 H.264/MP4 + `DefaultTrackSelector` 限制 `854x480` | `已由源码确认` |
| **OTF 分片自适应流** (`format.isOtf() == true`) | **不支持**（需专用 DASH/OTF 分片器） | `SmartTubeEngineAdapter` 必须过滤掉 `format.isOtf() == true` 的轨道 | 不进入候选列表 | `已由源码确认` |
| **HLS Manifest** (`getHlsManifestUrl()`) / **DASH Manifest** (`getDashManifestUrl()`) | **当前未引入**（SkyTubeLegacy 未引入 `exoplayer-hls` / `exoplayer-dash`，且 Manifest 内可能含 >480p 自适应切换） | 非必需；优先使用直连 Progressive + Adaptive 合并流。若未来需支持，须额外引入 `exoplayer-hls:r2.9.6` 并依赖 `TrackSelector` 854×480 上限 | 仅作为保留项，不作为优先路径 | `已由源码确认` |
| **SABR 流** (`FORMAT_TYPE_SABR` / `url == null` + `serverAbrStreamingUrl`) | **完全不支持**（SABR 协议仅存在于 SmartTube 定制版 `exoplayer-amzn-2.10.6/library/sabr`） | `SmartTubeEngineAdapter` 必须严格拒绝 SABR-only 结果，触发客户端切换或回退至 `NewPipeEngineAdapter` | 不进入播放链路 | `已由源码确认` |

## 3. 请求头与防 403/限速传递要点（`已由源码确认`）

- ExoPlayer r2.9.6 使用 `DefaultHttpDataSourceFactory(userAgent, ...)` 拉取视频流时，必须携带与 SmartTube 获取 `/player` 时**一致的请求头**：
  - `User-Agent`：取自 `MediaItemFormatInfo.getClientInfo().getUserAgent()`（若为空则回退 `DefaultHeaders.APP_USER_AGENT`）。
  - `Referer` / `Origin`：当客户端为 Web/TV Web 类型时，根据 `AppClient` 规则附加 `https://www.youtube.com` 或 `https://www.youtube.com/tv`。
  - `Cookie`：若 `MediaItemFormatInfo.getVisitorCookie()` 非空，按需传递。
- 注意：`n` 参数防限速解密与 `pot` (PoToken) 参数已由 `VideoInfoServiceBase.transformFormats()` 直接拼接进 `MediaFormat.getUrl()` 中，无需 ExoPlayer r2.9.6 额外处理 URL 签名。
- **实机验证项**：ExoPlayer r2.9.6 在 Android 4.4.2 上通过 `DefaultHttpDataSource` 播放 SmartTube 解析出的 `googlevideo.com` HTTPS 链接时，需确保 Android 4.4.2 的 TLS 1.2 SocketFactory 对 ExoPlayer 数据源同样生效（或复用 OkHttp 3.12.13 `OkHttpDataSource`）（`需要 API 19 设备验证`）。
