# 07. 隔离模块编译探针实验记录

> **只读铁律执行记录**：所有编译探针均在 `/tmp/smarttube_probe/` 下执行；**未修改 `/tmp/smarttube_probe/SmartTube`（主仓及全部子模块）的任何源码或 Gradle 文件**（经 `git status --short` 核验全部为空），亦未修改 SkyTubeLegacy 工程任何文件。

## 1. 宿主机构建环境

- **JDK**：`OpenJDK 21.0.13.1`（Temurin-21 LTS，容器内唯一 JDK）
- **Android SDK**：`ANDROID_SDK_ROOT=/opt/android/sdk`，已安装 `platforms/android-34`、`build-tools/34.0.0`（未安装 SmartTube 默认声明的 `build-tools/30.0.3`）
- **SkyTubeLegacy 目标构建链**：Gradle `8.7` + AGP `8.5.2`

## 2. 四轮隔离编译探针完整记录（`已由隔离编译验证`）

### 探针 1：使用 SmartTube 原生 Gradle Wrapper (7.5 + AGP 7.4.2)
- **执行命令**：
  ```bash
  /tmp/smarttube_probe/SmartTube/gradlew -p /tmp/smarttube_probe/SmartTube \
    :sharedutils:assembleDebug :mediaserviceinterfaces:assembleDebug :youtubeapi:assembleStbetaDebug --no-daemon
  ```
- **结果**：**FAILED**（耗时 8s）
- **关键错误原文**：
  ```text
  Could not open settings generic class cache for settings file '/tmp/smarttube_probe/SmartTube/settings.gradle'
  > BUG! exception in phase 'semantic analysis' in source unit '_BuildScript_' Unsupported class file major version 65
  ```
- **根因**：Gradle 7.5 最高仅支持 Java 18，无法在当前 JDK 21（class file version 65）环境下运行。这也证明了必须测试在 SkyTubeLegacy 的 Gradle 8.7 + AGP 8.5.2 环境下独立编译这些模块。

### 探针 2：纯独立 AGP 8.5.2 探针（零 `smarttubetv` / 零 `common` / 零 `exoplayer`，无根级兼容注入）
- **探针目录**：`/tmp/smarttube_probe/isolated_harness_agp852_raw`
- **纳入模块**：仅 `:commons-io-2.8.0`、`:j2v8`、`:sharedutils`、`:mediaserviceinterfaces`、`:youtubeapi`（完全不包含 `smarttubetv`、`common`、`exoplayer-amzn-2.10.6`）
- **结果**：**FAILED**（配置阶段失败，耗时 21s）
- **关键错误原文**：
  ```text
  A problem occurred configuring project ':commons-io-2.8.0'.
  > Namespace not specified. Specify a namespace in the module's build file:
    /tmp/smarttube_probe/SmartTube/SharedModules/commons-io-2.8.0/build.gradle.
  ```
- **根因**：SmartTube 所有 5 个上游子模块仍采用 AGP 7 风格（在 `AndroidManifest.xml` 中声明 `package="..."` 而在 `build.gradle` 中未设 `namespace`），AGP 8.5.2 强制拒绝无 `namespace` 的模块。

### 探针 3A / 3B：外部探针根 `build.gradle` 动态注入 AGP 8 兼容配置（**仍保持上游源码零改动**）
在 `/tmp/smarttube_probe/isolated_harness_agp852_shim/build.gradle` 的 `subprojects` 块中，不改上游文件，动态读取各模块 Manifest 的 `package` 注入 `android.namespace`，开启 `buildFeatures.buildConfig = true`，并将 `buildToolsVersion` 覆盖为 `"34.0.0"`：
- **探针 3A 结果**：**FAILED**（配置阶段，耗时 13s）
  - 错误原文：`Build file '.../SharedModules/sharedutils/build.gradle' line: 43 -> Project with path ':sharedtests' could not be found in project ':sharedutils'.`
  - **发现**：`sharedutils/build.gradle` 的 `testImplementation project(':sharedtests')` 会在配置期强校验 `:sharedtests` 路径存在。
- **探针 3B（在探针 `settings.gradle` 补入 `:sharedtests`）结果**：**FAILED**（编译阶段，耗时 19s）
  - `:commons-io-2.8.0:compileDebugJavaWithJavac` **成功通过**。
  - `:sharedutils:compileDebugKotlin` 报错：`Failed to calculate the value of property 'jvmTarget'. > Unknown Kotlin JVM target: 21`
  - **发现**：Kotlin 1.8.10 在 JDK 21 下未显式指定 `jvmTarget` 时会默认推导为 `21`（超过 Kotlin 1.8 支持上限 `19`），必须在构建脚本中显式设置 `kotlinOptions.jvmTarget = "1.8"`。

### 探针 3C（补齐 `kotlinOptions.jvmTarget = "1.8"` 后全量编译）
- **执行命令**：
  ```bash
  /tmp/smarttube_probe/isolated_harness_agp852_shim/gradlew \
    -p /tmp/smarttube_probe/isolated_harness_agp852_shim \
    :sharedutils:assembleDebug :mediaserviceinterfaces:assembleDebug :youtubeapi:assembleStbetaDebug --no-daemon
  ```
- **结果**：**`BUILD SUCCESSFUL in 1m 28s`**（93 actionable tasks: 66 executed, 27 up-to-date，退出码 `0`）！

## 3. 隔离编译产物与字节码规模实测（`已由隔离编译验证`）

| 产物模块 | 产出文件 | 文件体积 | 类数 | 声明方法数 | 附带资产 / `.so` |
|---|---|---:|---:|---:|---|
| `:commons-io-2.8.0` | `classes.jar` | 560.4 KB | 186 | 1,783 | 无 |
| `:j2v8` | `classes.jar` + `jniLibs` | 274.2 KB (jar) | 88 | 1,006 | `libj2v8.so` (`armeabi-v7a` 24.33 MB / 全4 ABI 119.6 MB) |
| `:sharedutils` | `sharedutils-debug.aar` | 186.3 KB | 91 | 912 | 传递引入 `cronet-embedded` (`armeabi-v7a` 3.30 MB / AAR 10.41 MB) |
| `:mediaserviceinterfaces` | `mediaserviceinterfaces-debug.aar` | 20.8 KB | 41 | 471 | 无 |
| `:youtubeapi` (`stbetaDebug`) | `youtubeapi-stbeta-debug.aar` | 2,171.6 KB | 1,295 | 11,343 | 8 个 `assets/` JS/HTML 文件（含 `nsigsolver`、`potokennp2`） |
| **自身模块合计** | — | — | **1,701** | **15,515** | `armeabi-v7a` 原生库合计约 **27.63 MB**（未压缩） |

## 4. 隔离编译关键结论

1. **彻底证实独立可编译性（`已由隔离编译验证`）**：在不引入 `smarttubetv`、`common` 和 `exoplayer-amzn-2.10.6`、且零修改 SmartTube 上游源码的情况下，目标 3 个核心模块（及 2 个内部依赖模块 `:commons-io-2.8.0`、`:j2v8` + 配置期引用的 `:sharedtests`）可以在 SkyTubeLegacy 的 **Gradle 8.7 + AGP 8.5.2 + JDK 21 + SDK 34** 构建链中完整编译出 `.aar`。
2. **明确了 6 项构建接入前置条件**：① 注入或迁移 `namespace` + `buildFeatures.buildConfig = true`；② 统一 `buildToolsVersion = "34.0.0"`；③ 显式设置 `kotlinOptions.jvmTarget = "1.8"`；④ 将 Kotlin 插件由 `1.6.21` 升至 `1.8.10`（或 `1.8.22`）；⑤ 保留 SmartTube 的 `resolutionStrategy.force`（强锁 `okhttp:3.12.13`、`cronet-api:105.5195.68`、`kotlinx-coroutines-android:1.7.3`）；⑥ 解决 `com.grack:nanojson:1.7` 与 SkyTubeLegacy 的 `com.github.TeamNewPipe:nanojson` 重复类冲突。
