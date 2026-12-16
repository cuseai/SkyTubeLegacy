# Step 3A：依赖与构建配置整合报告

> **阶段边界**：本阶段严格仅完成工程完整备份与根级依赖/构建配置对齐，**尚未接入任何 SmartTube 模块源码**（留待 Step 3B），亦未修改 `app/build.gradle`、`NewPipeExtractor`、`ExoPlayer r2.9.6`、`CappedStreamSelector`、`PlaybackManager` 或 1280×720 UI。

---

## 1. 完整基线备份与 SHA-256 记录

- **归档路径**：`/tmp/skytube_backups/SkyTubeLegacy_Step3A_Baseline.tar.gz`
- **覆盖范围**：备份修改前全部工程源码、Gradle、Manifest、资源与测试文件（排除 `build/`、`.gradle/`、`Analysis/` 及临时 `.apk`），共计 **805 个文件**
- **归档大小**：`7,029.5 KB`
- **归档 SHA-256**：`540419cba6bbfb16bbb9b89b8eb8793b9dbaad713a919312eeb8e361c42315a2`
- **逐文件 SHA-256 清单**：已保存至 `/Analysis/Step3_SmartTube_Integration/Step3A_Baseline_SHA256.txt`

---

## 2. 本阶段实施的 7 项构建与依赖整合（仅修改 `/build.gradle`）

| 序号 | 审计项 | 具体配置改动（`/build.gradle`） | 验证依据与影响评估 |
|---|---|---|---|
| 1 | **`nanojson` 重复类消除** | 在 `allprojects.configurations.all.resolutionStrategy.dependencySubstitution` 中将 `com.grack:nanojson` 统一替换为 `com.github.TeamNewPipe:nanojson:e9d656ddb49a412a5a0a5d5ef20ca7ef09549996` | 经 `javap` 字节码比对，两者包含完全一致的 19 个 `com.grack.nanojson.*` 类及 SmartTube 所需的 `JsonParser`/`JsonObject`/`JsonWriter`/`JsonParserException` 签名，零 API 损耗 |
| 2 | **OkHttp 统一锁定 API 19 版本** | `force "com.squareup.okhttp3:okhttp:3.12.13"` | 与 SkyTubeLegacy 现有 `okhttp-client:0.0.10` 一致，防止 Step 3B 引入 `okhttp-brotli:4.1.0` 时将 OkHttp 升级至仅支持 API 21+ 的 4.x |
| 3 | **Cronet 与 Coroutines 版本核对与锁定** | `force "org.chromium.net:cronet-api:105.5195.68"`；`force "org.jetbrains.kotlinx:kotlinx-coroutines-{android,core,core-jvm}:1.7.3"` | 锁定 Android 4.4 最后兼容版 Cronet 105，并将传递依赖 `kotlinx-coroutines` 由 `1.6.4` 平滑对齐至 `1.7.3`（兼容 Step 3B 中 `youtubeapi` 误写 `$kotlinVersion` 的问题） |
| 4 | **Kotlin 插件升级评估与落实** | `kotlinVersion` 由 `1.6.21` 升级至 **`1.8.22`**，并强锁 `kotlin-stdlib*` 为 `1.8.22` | **必要性**：Step 3B `youtubeapi` 含 193 个 `.kt` 文件，依赖 Kotlin 1.8.10+ 元数据与 `coroutines:1.7.3`。<br>**兼容性**：升级前 SkyTubeLegacy 的 `debugRuntimeClasspath` 实际已因 AndroidX 传递解析到 `kotlin-stdlib:1.8.22`；`:app` 当前 0 个 `.kt` 文件，升级至 `1.8.22` 实现插件与标准库 1:1 对齐且无降级冲突 |
| 5 | **AGP 8 `namespace`、`buildConfig`、`jvmTarget`** | 在 `subprojects` 为 `com.android.library` 自动从 `AndroidManifest.xml` 提取 `namespace`、开启 `buildFeatures.buildConfig = true`、统一 `buildToolsVersion = '34.0.0'`；为所有 `KotlinCompile` 显式配置 `kotlinOptions.jvmTarget = '1.8'` | 消除 JDK 21 下 Kotlin 1.8 报 `Unknown Kotlin JVM target: 21` 的问题，并使 Step 3B 模块可在不篡改上游源码的情况下兼容 AGP 8.5.2 与 API 19 字节码 |
| 6 | **保留 `minSdkVersion 14` 与核心基线** | `app/build.gradle` **零改动** | `minSdkVersion 14`、`compileSdkVersion 34`、`ExoPlayer r2.9.6`、`NewPipeExtractor`、`CappedStreamSelector`、`VideoEngineManager`、`PlaybackManager` 与 1280×720 UI 100% 保持原样 |
| 7 | **依赖树与重复类核验** | 执行 `./gradlew :app:dependencies --configuration debugRuntimeClasspath` 及 `:app:checkDebugDuplicateClasses` | 无重复类、无不兼容传递升级、未随意排除任何未知依赖 |

---

## 3. 依赖树关键解析结果实测（`debugRuntimeClasspath`）

| 依赖 | Step 3A 解析结果 | 状态 |
|---|---|---|
| `com.squareup.okhttp3:okhttp` | `3.12.13`（搭配 `okio:2.2.2`） | 正常（API 19 兼容） |
| `com.github.TeamNewPipe:nanojson` | `e9d656ddb49a412a5a0a5d5ef20ca7ef09549996` | 正常（已配置替换 `com.grack:nanojson`） |
| `org.jetbrains.kotlin:kotlin-stdlib*` | `1.8.22`（`stdlib` / `jdk7` / `jdk8` / `common` 全对齐） | 正常 |
| `org.jetbrains.kotlinx:kotlinx-coroutines-*` | `1.7.3`（`android` / `core` / `core-jvm` 全对齐） | 正常 |
| `com.github.google.ExoPlayer:exoplayer-{core,ui}` | `r2.9.6` | 未受影响 |
| `com.github.SkyTubeTeam:NewPipeExtractor` | `skytube-2026-10-24`（搭配 `org.mozilla:rhino:1.7.15`） | 未受影响 |
| `io.reactivex.rxjava3:rxjava` / `RxAndroid` | `3.0.13` / `3.0.1.SkyTubeTeam` | 未受影响 |
| `androidx.appcompat` / `androidx.core` | `1.6.1` / `1.10.0` | 未受影响 |

---

## 4. 独立构建与单元测试验收结果

执行命令：`./gradlew :app:testDebugUnitTest :app:assembleDebug --no-daemon`

- **整体结果**：`BUILD SUCCESSFUL in 1m 45s`（退出码 `0`，`:app:checkDebugDuplicateClasses` 与 `:app:fastlaneCheck` 均通过）
- **JVM 单元测试（29 / 29 通过，0 失败，0 跳过）**：
  - `StreamSelectionPolicyTest`：10 / 10 通过
  - `ChannelIdTest`：4 / 4 通过
  - `VideoEngineManagerTest`：6 / 6 通过
  - `CappedStreamSelectorTest`：8 / 8 通过
  - `LinkerTest`：1 / 1 通过
- **Debug APK 基线指标（供 Step 3B 对比增量）**：
  - 产物：`app/build/outputs/apk/debug/app-debug.apk`
  - APK 体积：**13.27 MB**（`13,916,354` bytes）
  - DEX 文件数：**4**（`classes.dex` 16,108 + `classes2.dex` 14,293 + `classes3.dex` 59,747 + `classes4.dex` 56,882 = **147,030** 方法引用，含 Debug LeakCanary）
  - 原生 `.so` 数：**0**

---

## 5. API 19 未验证项登记（保持诚实标注）

本阶段仅完成构建与 JVM 单元测试验证，以下项目仍属 **`需要 API 19 设备验证`**（未在真实 Android 4.4.2 设备/模拟器上实测）：
- Android 4.4.2 网络 TLS 实机连通性
- SmartTube 模块接入后的原生库加载、PoToken 降级、480p 播放与低内存稳定性（待 Step 3B–3D 后统一真机验证）

---

## 6. 暂停确认点

**Step 3A 已完成且未破坏任何既有基线。** 现按流程暂停，待您确认 Step 3A 结果后进入 **Step 3B：SmartTube 最小模块接入**。
