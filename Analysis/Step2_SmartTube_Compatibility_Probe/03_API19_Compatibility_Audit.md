# 03. Android 4.4.2 (API 19) 兼容性深度审计

## 1. 结论摘要

SmartTube 上游本就以旧版 Android TV 盒子（含 Android 4.4 / API 19）为主要兼容目标，其 `constants.gradle` 设置 `minSdkVersion = 17`，网络栈（OkHttp `3.12.13` + Cronet `105.5195.68`）与本地 `.so`（J2V8 API 17 / Cronet API 19）均针对 API 19 做过显式兼容设计（`已由源码确认`）。
**但是**，存在三个必须在 API 19 真机上验证的核心风险点：① **PoToken 依赖系统 WebView（API 19 为古旧 Chromium 30/33）执行 BotGuard JS**；② **J2V8 + Cronet 带来的 APK 体积与原生堆内存压力**；③ **AGP 8.5.2 D8 脱糖与 `androidx.webkit` `overrideLibrary` 运行时路径**。

## 2. Java / Kotlin 语言特性与标准库 API 审计

| 检查维度 | 审计结果（覆盖 `mediaserviceinterfaces`、`youtubeapi`、`sharedutils`、`commons-io-2.8.0`、`j2v8`） | API 19 兼容性结论 | 验证状态 |
|---|---|---|---|
| `java.time.*` | `mediaserviceinterfaces` / `youtubeapi` / `sharedutils` 中 **0 处引用**；仅 `commons-io-2.8.0`（`FileUtils.java`）有 6 处引用 | SkyTubeLegacy 已启用 `coreLibraryDesugaring 'com.android.tools:desugar_jdk_libs_nio:2.0.2'`，可安全脱糖 | `已由源码确认` |
| `java.util.Optional` / `Stream` / `function` | 仅 `commons-io-2.8.0` 有 12 处引用；三大核心模块 **0 处引用** | 通过 D8 + `desugar_jdk_libs_nio` 兼容 API 19 | `已由源码确认` |
| `java.nio.file.*` | 仅 `commons-io-2.8.0` 有 56 处引用；三大核心模块 **0 处引用** | `desugar_jdk_libs_nio` 支持 NIO 脱糖，且核心调用链路仅使用 `IOUtils` 流拷贝方法 | `已由源码确认` |
| `java.nio.charset.StandardCharsets` | 三大核心模块 **0 处直接调用**；`commons-io-2.8.0` 甚至专门定制了 `org.apache.commons.io.mod.StandardCharsets` 规避 API < 19 崩溃 | 完全兼容 API 19（API 19 原生也已提供 `StandardCharsets`） | `已由源码确认` |
| `java.util.Base64` / Java 9+ (`List.of`/`Map.of`/`isBlank`) | **0 处引用** | 完全兼容 API 19 | `已由源码确认` |
| Java 8 静态接口方法与 Lambda | `MediaItemFormatInfo.getMediaDurationMs(...)` 使用 Java 8 `static` 接口方法（在 `d8 --no-desugaring --min-api 19` 探针中显式触发校验） | AGP 8.5.2 默认开启 D8 字节码脱糖，可将 Java 8 接口方法/Lambda 降级至 API 19 DEX | `已由隔离编译验证` |
| Kotlin `1.8.10` + `kotlinx-coroutines-android:1.7.3` | `youtubeapi` 含 193 个 `.kt` 文件，`sharedutils` 含 4 个 `.kt` 文件；协程用于 `YouTubeInfoExtractor.runBlocking` / `PoTokenCloudService` | 字节码目标 `jvmTarget = 1.8`，兼容 API 19；但 `kotlinx.coroutines` 在 API 19 主线程/Dispatcher 性能需实机观察 | `已由隔离编译验证` / `需要 API 19 设备验证` |

## 3. Android SDK API 21+ 调用逐项核验（`已由源码确认`）

对三个目标模块全量源码检索 `SDK_INT`、WebView、NetworkCallback、NotificationChannel、Audio/Media 等 API 21+ 调用点：

1. **网络与 TLS 1.2（API 19 关键路径）**：
   - `SharedModules/sharedutils/src/main/java/com/liskovsoft/sharedutils/okhttp/OkHttpCommons.java`：显式检查 `if (VERSION.SDK_INT <= 19)`，内置 `Tls12SocketFactory` 强制启用 TLS 1.2，并锁定 `okhttp:3.12.13`（最后一个支持 Android 4.x 的 OkHttp 3 分支）。
   - `SharedModules/sharedutils/src/main/java/com/liskovsoft/sharedutils/cronet/CronetManager.kt`：使用 `org.chromium.net:cronet-embedded:105.5195.68`（`constants.gradle` 明确注释：`latest version with Android 4.4 support`），且 `try { ... } catch (e: UnsatisfiedLinkError)` 兜底——即使某 API 19 ROM 缺少符号导致 Cronet 加载失败，仍可无缝回落到纯 OkHttp 3.12.13。
   - **未发现**未加版本守卫的 `NetworkCallback` / `registerDefaultNetworkCallback` / `NetworkRequest` 调用。
2. **Locale / File / Permission / Thermal / USB**：
   - `LocaleManager.java`（API 21+ 守卫）、`FileHelpers.java`（API 21+/24+ 守卫）、`PermissionHelpers.java`（API 23+/29+ 守卫）均有严格的 `Build.VERSION.SDK_INT` 分支保护。
   - `WebViewUtil.kt` 专门将 API 29 的 `PowerManager.OnThermalStatusChangedListener` 隔离到 `@Keep @RequiresApi(29) private object ThermalServiceApi29`，并注释说明其目的正是为了防止 ART/Dalvik 在旧设备类验证期抛出 `NoClassDefFoundError`。
3. **WebView & `androidx.webkit:1.11.0`（API 19 最大运行时隐患）**：
   - `WebViewUtil.kt`：`evaluateJavascriptLegacy()` 对 `SDK_INT >= 19` 调用 `WebView.evaluateJavascript()`（API 19 正好支持）。
   - `PoTokenWebView4.kt` / `TvPoTokenWebView4.kt`：调用 `WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)` 与 `WebViewFeature.USER_AGENT_METADATA` 做了安全判断；`BotGuardIdentity.kt` 调用 `WebViewCompat.getCurrentWebViewPackage(context)`（API < 21 时返回 `null` 并回退 `FALLBACK_CHROME_VERSION`）。
   - **风险本质**：API 19 原生系统 WebView 是基于 **Chromium 30 / 33（无法通过 Play 商店独立更新）**，不支持 ES6+ 语法（`let`/`const`/箭头函数/`Promise`/`TextEncoder`/`WebAssembly`/现代 `fetch`）及现代 BotGuard 脚本。`WebPoTokenProvider.kt` 虽然捕获了 `BadWebViewException` 和 `LinkageError` 并返回 `null`（不会导致 App 崩溃），但意味着 **API 19 设备上 WebView PoToken 极大概率无法成功签发**（`需要 API 19 设备验证`）。

## 4. 原生 `.so` 二进制文件 ELF ABI 与 API 级别审计

使用 Python ELF 解析器直接读取了 `armeabi-v7a` 原生库的 `.dynamic` (`DT_NEEDED`)、`.note.android.ident` 和未定义符号表（`已由源码确认`）：

| 原生库 | 来源 | `armeabi-v7a` 大小 | 全 4 ABI 总大小 | `DT_NEEDED` 依赖 | ELF `.note.android.ident` API 级别 | API 19 链接兼容性结论 |
|---|---|---:|---:|---|---|---|
| `libj2v8.so` | `SharedModules/j2v8` | **24.33 MB** | **119.6 MB** | `libm.so`, `libdl.so`, `libc.so`（静态链接 C++ STL） | **API 17**（NDK r18 `5002713`） | 无 API 21+ 缺失符号（无 `signal`/`atof`/`mmap64`/`__register_atfork`），静态链接检查兼容 API 19；但 24 MB 体积和 V8 堆内存开销需真机压测（`需要 API 19 设备验证`） |
| `libcronet.105.0.5195.68.so` | `cronet-embedded:105.5195.68` | **3.30 MB** | **18.9 MB** | `libdl.so`, `libm.so`, `libandroid.so`, `liblog.so`, `libc.so` | **API 19** | 原生针对 API 19 编译，且加载失败有 `UnsatisfiedLinkError` 兜底（`需要 API 19 设备验证`） |

## 5. MultiDex、DEX 方法数与内存预算评估

- 5 个目标模块自身编译产物统计（基于隔离构建产出的 `classes.jar` 字节码实测，`已由隔离编译验证`）：
  - `commons-io-2.8.0`：186 类 / 1,783 方法
  - `j2v8`：88 类 / 1,006 方法
  - `sharedutils`：91 类 / 912 方法
  - `mediaserviceinterfaces`：41 类 / 471 方法
  - `youtubeapi`：1,295 类 / 11,343 方法
  - **自身模块合计**：**1,701 类 / 15,515 声明方法**（加上 Retrofit2、Gson、JsonPath、RxJava2、NetCipher、dnsjava、Cronet Java、Webkit、Coroutines 等传递依赖，预计新增总 DEX 方法约 **25,000 ~ 32,000**）。
- SkyTubeLegacy 当前已启用 `multiDexEnabled true` 与 `androidx.multidex:multidex:2.0.1`，可在 API 19 Dalvik 下通过 MultiDex 装载，但 Dalvik 冷启动多 DEX 提取耗时会增加，且 J2V8 长期驻留（`V8ChallengeProvider` 空闲 30 分钟才释放）+ Glide 缓存 + ExoPlayer 缓冲在 1 GB RAM 的 Android 4.4.2 KTV 盒子上存在 OOM 风险（`需要 API 19 设备验证`）。
