# 02. 目标模块依赖树、Manifest 与冲突审计

## 1. 模块内部项目依赖拓扑（`已由源码确认`）

```text
:youtubeapi (flavorDimensions "default": stbeta / ststable / stfdroid)
 ├── project :mediaserviceinterfaces
 │    └── project :sharedutils
 ├── project :sharedutils
 │    ├── project :commons-io-2.8.0     (Android 4.3 兼容定制版 Apache Commons IO)
 │    └── testImplementation :sharedtests (配置期即校验工程路径存在!)
 ├── project :commons-io-2.8.0
 └── [stbeta/ststable] project :j2v8    (本地预编译 V8 原生库；stfdroid 改为 Maven j2v8:6.2.1@aar)
```

**关键发现**：
1. `:mediaserviceinterfaces`、`:youtubeapi`、`:sharedutils` **均不依赖** `:smarttubetv`、`:common`、`:leanback-*`、`:fragment-1.1.0` 或任何 `:exoplayer-*` 模块（`已由源码确认`、`已由隔离编译验证`）。
2. **隐藏配置期耦合**：`SharedModules/sharedutils/build.gradle` 第 43 行存在 `testImplementation project(':sharedtests')`。即使只构建 `assembleDebug`（不跑测试），Gradle 在配置阶段也会检查 `:sharedtests` 是否已在 `settings.gradle` 中注册，否则直接配置失败（`已由隔离编译验证`）。
3. **Product Flavor 耦合**：`MediaServiceCore/youtubeapi/build.gradle` 声明了 `flavorDimensions "default"` 以及 `stbeta`、`ststable`、`stfdroid` 三个 flavor，用于切换 `:j2v8` 本地模块与 Maven `com.eclipsesource.j2v8:j2v8:6.2.1@aar`。引入 SkyTubeLegacy（无 flavor）时需配置 `missingDimensionStrategy 'default', 'stbeta'` 或在独立集成阶段移除多余 flavor（`已由源码确认`）。

## 2. 第三方依赖全量审计（基于 `:youtubeapi:dependencies --configuration stbetaDebugRuntimeClasspath`）

| 依赖坐标 | 解析版本 | 引入模块 | 用途 | 与 SkyTubeLegacy 现状对比 | 冲突 / 风险级别 | 验证状态 |
|---|---|---|---|---|---|---|
| `com.squareup.okhttp3:okhttp` | `3.12.13`（强制锁定） | `:sharedutils` | 核心 HTTP 客户端（Android 4.4 TLS） | SkyTubeLegacy 同样解析为 `3.12.13`（通过 `okhttp-client:0.0.10`） | **低（版本完全一致）**；需保留 `force 3.12.13` 防止 `okhttp-brotli:4.1.0` 升级到 OkHttp 4 | `已由隔离编译验证` |
| `com.squareup.okhttp3:okhttp-brotli` | `4.1.0` | `:sharedutils` | Brotli 压缩解压 | SkyTubeLegacy 未使用 | **中**：传递依赖 `okhttp:4.1.0`，必须依赖 `resolutionStrategy.force` 降回 `3.12.13` | `已由隔离编译验证` |
| `com.squareup.okhttp3:okhttp-dnsoverhttps` / `logging-interceptor` | `3.12.13` | `:sharedutils` | DoH / 调试日志 | SkyTubeLegacy 未使用 | 低 | `已由隔离编译验证` |
| `org.chromium.net:cronet-api` & `cronet-embedded` | `105.5195.68`（强制锁定） | `:sharedutils` / `:youtubeapi` | Chromium QUIC/HTTP2 网络栈 | SkyTubeLegacy 未使用 | **高（体积）**：自带 4 架构 `libcronet.105.0.5195.68.so`（`armeabi-v7a` 3.30 MB，AAR 10.41 MB） | `已由隔离编译验证` |
| `com.google.net.cronet:cronet-okhttp` | `0.1.0` | `:youtubeapi` | OkHttp→Cronet 桥接拦截器 | SkyTubeLegacy 未使用 | 低（需强锁 `cronet-api:105.5195.68`） | `已由隔离编译验证` |
| `com.squareup.retrofit2:retrofit` & `converter-gson` | `2.5.0` | `:youtubeapi` | InnerTube REST 接口定义 | SkyTubeLegacy 未使用 | 低（Retrofit 2.5.0 支持 API 19 + OkHttp 3.12） | `已由隔离编译验证` |
| `com.google.code.gson:gson` | `2.8.2` | `:sharedutils` / `:youtubeapi` | JSON 序列化 | SkyTubeLegacy 未使用 | 低 | `已由隔离编译验证` |
| `com.jayway.jsonpath:json-path` | `2.4.0` | `:youtubeapi` | 响应 JSONPath 抽取 | SkyTubeLegacy 未使用 | 中（带 `json-smart` / `slf4j-api` 传递依赖，需确认 ProGuard 规则） | `已由隔离编译验证` |
| `com.grack:nanojson` | `1.7` | `:youtubeapi` | 轻量 JSON 解析 | SkyTubeLegacy 通过 NewPipeExtractor 引入 `com.github.TeamNewPipe:nanojson:e9d656ddb49a...` | **极高（硬冲突！）**：两者 GAV 不同但包名均为 `com.grack.nanojson.*`，直接合并将触发 **Duplicate Class** 编译失败！必须排除 `com.grack:nanojson` 并统一使用 TeamNewPipe 分支 | `已由隔离编译验证` |
| `io.reactivex.rxjava2:rxjava` & `rxandroid` | `2.2.21` / `2.1.1` | 全部 3 模块 | SmartTube 异步封装 | SkyTubeLegacy 使用 RxJava 3 (`3.0.13`) + RxAndroid `3.0.1` | **中（无包名冲突但增 DEX）**：`io.reactivex.*` 与 `io.reactivex.rxjava3.*` 可共存；适配器应仅调用同步接口避免外泄 RxJava2 | `已由隔离编译验证` |
| `org.jetbrains.kotlin:kotlin-stdlib*` | `1.8.10` | `:sharedutils` / `:youtubeapi` | Kotlin 运行时（197 个 `.kt` 文件） | SkyTubeLegacy 插件 `1.6.21`，但运行时已解析到 `1.8.22` | **中**：SkyTubeLegacy 需将 `kotlin-gradle-plugin` 升至 `1.8.10` 或 `1.8.22` | `已由隔离编译验证` |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` | `1.7.3`（注意上游 `youtubeapi/build.gradle` 误写为 `$kotlinVersion` = `1.8.10`，靠根 `build.gradle` 强锁为 `1.7.3`） | `:youtubeapi` | `nsigsolver` / `potokencloud` 协程 | SkyTubeLegacy 传递解析为 `1.6.4` | **中**：必须在根配置强锁 `kotlinx-coroutines-android:1.7.3`，否则请求不存在的 `1.8.10` 报错 | `已由隔离编译验证` |
| `androidx.webkit:webkit` | `1.11.0` | `:youtubeapi` | PoToken WebView 封装 | SkyTubeLegacy 未使用 | **中**：其 `minSdk` 高于 14，需保留 `tools:overrideLibrary="androidx.webkit"` | `已由源码确认` |
| `com.github.florianingerl.util:regex` | `1.1.11` | `:youtubeapi` | 递归正则解析 JS 函数 | SkyTubeLegacy 未使用 | 低 | `已由隔离编译验证` |
| `info.guardianproject.netcipher:netcipher` | `2.1.0` | `:sharedutils` | Android 4 TLS 兼容辅助 | SkyTubeLegacy 未使用 | 低 | `已由隔离编译验证` |
| `dnsjava:dnsjava` | `2.1.9` | `:sharedutils` | IPv4/自定义 DNS 解析 | SkyTubeLegacy 未使用 | 低 | `已由隔离编译验证` |
| `project :j2v8` | `6.2.1`（自编译本地模块） | `:youtubeapi` | V8 JS 引擎执行 `yt.solver.core.js` | SkyTubeLegacy 已有 `org.mozilla:rhino:1.7.15`（供 NewPipe 使用） | **高（体积与内存）**：`armeabi-v7a/libj2v8.so` 单架构 **24.33 MB**（4 架构 119.6 MB） | `已由源码确认` |
| `androidx.appcompat` / `preference` / `core-ktx` | `1.2.0` / `1.1.0` / `1.12.0` | `:sharedutils` / `:youtubeapi` | AndroidX 基础组件 | SkyTubeLegacy 使用 `appcompat:1.6.1`, `preference:1.1.1`, `core:1.10.0` | 低（Gradle 自动解析至较高兼容版本，但需注意 `core-ktx:1.12.0` 与 `core:1.10.0` 版本对齐） | `已由隔离编译验证` |

## 3. AndroidManifest.xml 合并风险审计（`已由源码确认`）

| 模块 | Manifest 关键声明 | 合并到 SkyTubeLegacy 时的风险与处置 |
|---|---|---|
| `mediaserviceinterfaces` | 仅声明 `package="com.liskovsoft.mediaserviceinterfaces"`，无权限/组件 | 需在 AGP 8 下迁移为 `namespace`，无其他风险 |
| `sharedutils` | 1. `<uses-permission android:name="android.permission.BLUETOOTH" />`<br>2. `<queries>` 声明多个 TV Launcher 包名 | 需用 `tools:node="remove"` 移除非 KTV 必需的 `BLUETOOTH` 权限；`<queries>` 无害但可按需清理 |
| `youtubeapi` | 1. `<uses-sdk tools:overrideLibrary="com.squareup.quickjs, androidx.webkit"/>`<br>2. `<uses-feature android:name="android.hardware.usb.host" />`（**未设置 `android:required="false"`！**） | **重要风险**：未标记 `required="false"` 的 `android.hardware.usb.host` 会在应用商店/部分 ROM 过滤无 USB Host 特性的设备；必须通过 Manifest Merger 覆写为 `android:required="false"` 或移除 |
| `j2v8` / `commons-io-2.8.0` | 仅声明 `package` 与空 `<application />` | 需在 AGP 8 下声明 `namespace` |

## 4. 资源与 ProGuard 检查（`已由源码确认`）

- `youtubeapi/src/main/assets/` 包含 8 个 JS/HTML 资产（总计约 198 KB）：
  - `nsigsolver/astring-1.9.0.min.js` (16.3 KB)、`meriyah-6.1.4.min.js` (141.6 KB)、`polyfill.js` (2.0 KB)、`yt.solver.core.js` (25.5 KB)
  - `potokennp2/po_token2.html` (6.1 KB)、`potokennp2/v8/po_token.js` (6.2 KB)、`polyfill.js` (0.4 KB)、`bootstrap.js` (0 B)
- 这些 assets 在合并打包时不能被资源收缩器误删，且 Release 构建（`minifyEnabled true`）必须为 `@JsonPath`、Gson/Retrofit 模型、`@JavascriptInterface`（`PoTokenWebView4` / `TvPoTokenWebView4`）以及 `com.eclipsesource.v8.**` 添加 ProGuard keep 规则。
