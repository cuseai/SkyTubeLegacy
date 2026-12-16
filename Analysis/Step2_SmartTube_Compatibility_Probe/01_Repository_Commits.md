# 01. SmartTube 仓库与版本锁定记录

> **审计边界**：本报告所有数据均来自隔离探针目录 `/tmp/smarttube_probe/SmartTube` 中的只读检出，未修改 SmartTube 上游源码，也未修改 SkyTubeLegacy 工程任何文件。

## 1. 检出仓库清单与 Commit 锁定

| 仓库 / 子模块 | 远程地址 | 本地检出路径（隔离目录） | 分支 / HEAD 状态 | 完整 Commit Hash | 提交时间 | 提交说明 | 验证状态 |
|---|---|---|---|---|---|---|---|
| SmartTube（主仓） | `https://github.com/yuliskov/SmartTube` | `/tmp/smarttube_probe/SmartTube` | `master` | `13de83189501f985bf42560bc6144046f2edaf30` | `2026-12-16 14:52:43 +0200` | `bump 32.98` | `已由源码确认` |
| MediaServiceCore | `https://github.com/yuliskov/MediaServiceCore` | `/tmp/smarttube_probe/SmartTube/MediaServiceCore` | Detached HEAD (submodule) | `479979794601df74160375097f022372e5efbfe8` | `2026-12-16 14:12:31 +0200` | `fix(Lounge): screen id validation fixes` | `已由源码确认` |
| SharedModules（顶层） | `https://github.com/yuliskov/SharedModules` | `/tmp/smarttube_probe/SmartTube/SharedModules` | Detached HEAD (submodule) | `3ba376dd50714984705314680d9a28a24c06a96d` | `2026-11-24 09:21:33 +0200` | `Merge branch 'Ugoyo-claude/optimistic-johnson-5g4pla'` | `已由源码确认` |
| MediaServiceCore/SharedModules（嵌套子模块） | `https://github.com/yuliskov/SharedModules` | `/tmp/smarttube_probe/SmartTube/MediaServiceCore/SharedModules` | Detached HEAD (submodule) | `3ba376dd50714984705314680d9a28a24c06a96d` | `2026-11-24 09:21:33 +0200` | 与顶层 `SharedModules` 指向完全一致的 commit | `已由源码确认` |

## 2. Submodule 完整性与路径拓扑核验

- **检查对象**：`SmartTube/.gitmodules`、`MediaServiceCore/.gitmodules`、`SmartTube/settings.gradle`、`MediaServiceCore/core_settings.gradle`、`SharedModules/core_settings.gradle`（`已由源码确认`）。
- **子模块状态**：所有 `.gitmodules` 声明的 submodule 均已递归初始化完成，无缺失或初始化失败的 submodule（`已由源码确认`）。
- **外部本地路径检查**：
  - `SmartTube/settings.gradle` 优先查找同级兄弟目录 `../SharedModules`、`../MediaServiceCore`，若不存在则回退到仓库内子目录 `./SharedModules`、`./MediaServiceCore`，**不存在硬编码个人机器绝对路径**（`已由源码确认`）。
  - 注意：`MediaServiceCore/googleapi` 目录在本 commit 中**不存在**；原 Google Drive / OAuth2 / YouTube Data v3 代码已合并在 `MediaServiceCore/youtubeapi/src/main/java/com/liskovsoft/googleapi/` 与 `googlecommon/` 包中（`已由源码确认`）。

## 3. 目标模块规模统计（仅 `src/main`）

| 模块路径 | 包名（Manifest） | Java 文件数 | Kotlin 文件数 | Assets 文件数 | 预编译 `.so` 文件 | 验证状态 |
|---|---|---:|---:|---:|---|---|
| `MediaServiceCore/mediaserviceinterfaces` | `com.liskovsoft.mediaserviceinterfaces` | 35 | 0 | 0 | 无 | `已由源码确认` |
| `MediaServiceCore/youtubeapi` | `com.liskovsoft.youtubeapi` | 227 | 193 | 8（`nsigsolver/*`, `potokennp2/*`） | 无（依赖 `:j2v8` 及 `cronet-embedded`） | `已由源码确认` |
| `SharedModules/sharedutils` | `com.liskovsoft.sharedutils` | 54 | 4 | 0 | 无（依赖 `cronet-embedded`） | `已由源码确认` |
| `SharedModules/commons-io-2.8.0`（必需传递模块） | `org.apache.commons.commonsio` | 165 | 0 | 0 | 无 | `已由源码确认` |
| `SharedModules/j2v8`（必需传递模块，`stbeta`/`ststable`） | `com.eclipsesource.v8` | 62 | 0 | 0 | 4 ABI `libj2v8.so`（合计 119.6 MB） | `已由源码确认` |

## 4. 工具链版本基线对比（SmartTube vs SkyTubeLegacy）

| 构建配置项 | SmartTube 上游基线 | SkyTubeLegacy 当前基线 | 兼容性影响 | 验证状态 |
|---|---|---|---|---|
| Gradle Wrapper | `7.5` (`gradle-7.5-bin.zip`) | `8.7` (`gradle-8.7-bin.zip`) | SmartTube 原生 Wrapper 无法在 JDK 21 下运行 | `已由隔离编译验证` |
| Android Gradle Plugin | `7.4.2`（`MediaServiceCore` 独立 `build.gradle` 为老旧 `3.3.1` + `jcenter()`） | `8.5.2` | AGP 8.5.2 强制要求 `namespace` 与显式 `buildFeatures.buildConfig = true` | `已由隔离编译验证` |
| JDK 编译环境 | Java 8 源码/目标兼容 | Java 17 源码/目标兼容（容器 JDK 21） | 需显式指定 `kotlinOptions.jvmTarget = "1.8"` | `已由隔离编译验证` |
| Kotlin 插件版本 | `1.8.10` | `1.6.21`（但传递依赖 `kotlin-stdlib` 已解析到 `1.8.22`） | 需升级 Kotlin Gradle 插件至 `1.8.10+` | `已由隔离编译验证` |
| `compileSdk` / `buildTools` | `34` / `30.0.3` | `34` / `34.0.0` | `buildToolsVersion` 需统一为 `34.0.0` | `已由隔离编译验证` |
| `minSdkVersion` | `17`（`constants.gradle`） | `14`（目标兼容 API 19） | 存在 `androidx.webkit` `overrideLibrary` 需求 | `已由源码确认` |
| 上游只读完整性检查 | `git status --short`（主仓及全部子模块）均为空 | 工作区源码/Gradle 零改动 | 严格遵守只读边界 | `已由源码确认` |
