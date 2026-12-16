# 10. 最终可行性裁决与建议（Go / No-Go Recommendation）

## 最终裁决：**`CONDITIONAL GO`（有条件推进）**

---

## 对五项核心决策问题的明确回答（A–E）

### A. 能否独立提取 `mediaserviceinterfaces` + `youtubeapi` + `sharedutils`（不引入 SmartTube UI / `common` / 定制 ExoPlayer）？
- **结论：可以（完全解耦）。**（`已由源码确认` + `已由隔离编译验证`）
- **依据**：
  - 全量源码及 Gradle 审计证实：上述三个模块对 `smarttubetv`、`common`、`leanback-*` 和 `exoplayer-amzn-2.10.6` **零代码引用、零依赖**。
  - 在隔离探针中，仅挂载这 3 个模块及其 2 个底层内部支撑模块（`:commons-io-2.8.0`、`:j2v8`，以及配置期校验所需的 `:sharedtests`），在 **完全排除 `smarttubetv` / `common` / `exoplayer-amzn-2.10.6` 且零改动上游源码** 的条件下，已在 SkyTubeLegacy 同款 **Gradle 8.7 + AGP 8.5.2 + JDK 21 + SDK 34** 环境中成功编译产出全部 `.aar`（耗时 1m 28s，退出码 0）。

### B. 能否与 Android 4.4.2（API 19）兼容？
- **结论：构建期、字节码与原生链接层有条件兼容；运行时（尤其 PoToken WebView 与内存预算）必须通过 API 19 真机验证放行。**（静态/链接层面 `已由源码确认` + `已由隔离编译验证`；运行时 `需要 API 19 设备验证`）
- **依据**：
  - **有利条件**：SmartTube 本身设置 `minSdkVersion = 17`；网络栈强锁 `okhttp:3.12.13`（与 SkyTubeLegacy 当前版本完全一致！）并内置 API 19 `Tls12SocketFactory`；ELF 二进制审计确认 `armeabi-v7a/libj2v8.so` 编译目标为 **API 17 (NDK r18)**、`armeabi-v7a/libcronet.105.0.5195.68.so` 编译目标为 **API 19**，无 API 21+ 缺失符号；三大模块无裸调 `java.time` / `Optional` / `Stream` / `NetworkCallback`，Java 8 静态接口方法可由 SkyTubeLegacy 已开启的 D8 + `coreLibraryDesugaring` 正常脱糖。
  - **核心限制**：① `PoTokenWebView4` 依赖系统 WebView 运行 BotGuard，API 19 不可升级的 Chromium 30/33 WebView 极大概率无法签发有效 PoToken（代码已捕获 `BadWebViewException`/`LinkageError` 不会崩溃，将自动降级为无 PoToken）；② `libj2v8.so`（24.33 MB）+ `libcronet.so`（3.30 MB）对低 RAM API 19 盒子带来明显体积与原生内存压力。

### C. 能否在保留现有 ExoPlayer r2.9.6 的前提下完成视频流播放（含 480p 硬上限）？
- **结论：可以，前提是仅消费非 SABR 直连流并由 `CappedStreamSelector` 执行统一 480p 硬限制。**（架构与接口层面 `已由源码确认`；线上各客户端直连率与 API 19 播放稳定性 `需要 API 19 设备验证`）
- **依据**：
  - SABR 协议栈完全位于 SmartTube 定制版 `exoplayer-amzn-2.10.6/library/sabr`，`youtubeapi` 仅透传元数据与可选的 `SabrLiveHead` 回调，不强制播放器支持 SABR。
  - `youtubeapi` 仍保留多客户端回退链（`TV_SAMSUNG`、`TV_DOWNGRADED`、`ANDROID_VR`、`IOS`、`VISIONOS`、`WEB_SAFARI` 等），可输出 **Progressive 单流**（`FORMAT_TYPE_REGULAR`，如 360p MP4）与 **Adaptive 分离音视频直连 URL**（`FORMAT_TYPE_DASH` + `url != null`，如 480p H.264 MP4 + AAC），可直接对接 SkyTubeLegacy 现有 `PlaybackManager`（ExoPlayer r2.9.6 `ExtractorMediaSource` + `MergingMediaSource` + `854×480` 轨道限制）与 `CappedStreamSelector`（强制 `height <= 480`，无合规流直接报错不越级回退）。

### D. 集成到 SkyTubeLegacy 需要满足哪些前置条件（进入 Step 3 的硬门槛）？
进入 Step 3 正式集成**必须**同时落实以下 6 项条件：
1. **构建链适配**：将 SkyTubeLegacy 的 `kotlin-gradle-plugin` 由 `1.6.21` 升级至 `1.8.10`（或 `1.8.22`，当前运行时已解析至 `1.8.22`）；在根 `build.gradle` 为 SmartTube 子模块注入 `namespace`、`buildFeatures.buildConfig = true`、`buildToolsVersion = "34.0.0"`、`kotlinOptions.jvmTarget = "1.8"`；处理 `sharedutils` 的 `:sharedtests` 配置期引用与 `youtubeapi` 的 `flavorDimensions`。
2. **依赖冲突清理**：
   - **必解冲突**：排除 `youtubeapi` 引入的 `com.grack:nanojson:1.7`，统一使用 SkyTubeLegacy（NewPipeExtractor）的 `com.github.TeamNewPipe:nanojson`，消除 Duplicate Class 编译报错。
   - **版本强锁**：在根 `build.gradle` 强锁 `okhttp:3.12.13`、`cronet-api:105.5195.68`、`kotlinx-coroutines-android:1.7.3`。
   - **RxJava 边界隔离**：`SmartTubeEngineAdapter` 内部仅消费 SmartTube 同步 API，不向 SkyTubeLegacy 外泄 RxJava 2。
3. **Manifest 清洗**：将 `youtubeapi` 的 `android.hardware.usb.host` 覆写为 `android:required="false"`；移除 `sharedutils` 非必需的 `BLUETOOTH` 权限；保留 `tools:overrideLibrary="androidx.webkit"`。
4. **体积与 ABI 管控**：明确 `abiFilters`（目标 ARMv7 设备优先仅打 `armeabi-v7a`，避免 138.5 MB 全架构 `.so` 膨胀），并在 Step 3 评估是否关闭/排除 `cronet-embedded` 以进一步瘦身 3.3 MB 与降低原生内存占用。
5. **适配器硬约束**：在 `SmartTubeEngineAdapter` 中① 延迟初始化 `GlobalPreferences.instance(appContext)`；② 严格剔除 `FORMAT_TYPE_SABR`、`url == null` 与 `isOtf()` 轨道；③ 遇 SABR-only 自动切换客户端或失败回退至 `NewPipeEngineAdapter`；④ 全部候选流强制经过 `CappedStreamSelector` 实施 `<= 480p` 硬上限与 H.264/MP4 优先；⑤ 透传 `ClientInfo.userAgent` 与 `Referer`/`Cookie` 请求头给 ExoPlayer r2.9.6。
6. **API 19 实机验收闸门**：Step 3 集成完成后，必须在真实 Android 4.4.2（API 19）设备或模拟器上完成冷启动、搜索+翻页、热门加载、480p 播放与合并音视频播放、连续播放 20 首内存压测以及 Release ProGuard 回归验证，未通过前不得宣称 API 19 运行就绪。

### E. 如果不采用全量集成或实机验证受阻，备选方案是什么？
- **备选方案 1（当前即已可用 — 零增量风险）**：保持 Step 1 的双引擎抽象架构，短期以 **NewPipeExtractor**（已集成且纯 Java/Rhino，无 J2V8 24 MB `.so`、无 WebView PoToken）作为唯一激活引擎，并仅在需要时升级 `SkyTubeTeam/NewPipeExtractor` 版本。
- **备选方案 2（轻量化接入 SmartTube，去除 Cronet）**：在 Step 3 接入 SmartTube 时通过排除 `cronet-embedded`（利用 `CronetManager` 内置的 `UnsatisfiedLinkError` / `null` 降级机制完全走 `OkHttp 3.12.13`）缩减 native 体积与内存占用；若 API 19 上 J2V8 内存仍超标，再将 SmartTube 设为可选独立引擎开关（默认关闭，仅在 NewPipe 解析失败时按需启用）。

---

## 结论汇总表

| 评估维度 | 结论 | 验证状态 |
|---|---|---|
| 脱离 UI / `common` / 定制 ExoPlayer 独立提取 | **通过** | `已由源码确认` + `已由隔离编译验证` |
| 在 SkyTubeLegacy (Gradle 8.7 / AGP 8.5.2 / JDK 21) 编译 | **有条件通过**（需根级 AGP 8 注入 + 解决 `nanojson` 冲突 + Kotlin 1.8） | `已由隔离编译验证` |
| 搜索 / 分页 / 热门 / 详情 / 480p 流解析与请求头能力 | **通过**（完整覆盖 KTV 核心需求） | `已由源码确认`（线上实时率 `未验证`） |
| 保留现有 ExoPlayer r2.9.6 播放非 SABR 流 | **有条件通过**（严禁 SABR 轨道进入，依赖非 SABR 客户端及双引擎兜底） | `已由源码确认` |
| Android 4.4.2 (API 19) 兼容性 | **有条件通过**（ELF/字节码/OkHttp 兼容；WebView PoToken 与内存需实机检验） | 静态 `已由源码确认`；运行 `需要 API 19 设备验证` |
| **综合决策** | **`CONDITIONAL GO`** | 满足 §D 6 项前提后方可启动 Step 3 |
