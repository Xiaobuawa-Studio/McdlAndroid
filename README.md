# 小布のMC版本库 · Android

小布のMC版本库的 Android 客户端，提供 Minecraft 基岩版客户端与 BDS 服务端版本浏览、下载管理，以及应用内实用工具入口。

- 网站：https://mcdl.xbu.hk
- 工具站：https://mctool.xbu.hk
- 仓库：https://github.com/SSS6r6r6SSS/McdlAndroid
- 当前源码版本：**1.8.5**（`versionCode = 24`，FRP 配置自动保存版）
- 应用包名：`hk.xbu.mcdl`
- 系统要求：**Android 8.0 / API 26 及以上**

## 功能

- **版本库**：浏览和搜索 BE 客户端、BDS 服务端的正式版和测试版；按平台、架构及包体类型选择下载，下载前在应用内完成人机验证。
- **下载中心**：查看传输量和速度，支持暂停、继续、取消和失败重试；支持勾选、全选、反选和按状态批量操作。删除记录时可选择是否同时删除文件，默认保留文件；点按已下载的 APK 可打开系统安装确认。
- **下载和站点设置**：可配置下载并发数、重试和保存位置，并切换主站公布的可信节点；已有任务不因节点切换而改写下载地址。
- **App 更新**：启动时检查新版本，可进入下载中心、取消本次提示或忽略该版本，不会自动安装。
- **界面**：使用 Mochi Compose 的 iOS `Frosted` 毛玻璃样式，支持浅色、深色和跟随系统。Android 12 及以上可选择五组壁纸取色配色。
- **工具**：独立工具页提供一秒心算、闪灯反应、数字风暴、客户端／服务端实用工具及 MCNav。MCNav 站内链接在 App 内打开，站外链接交给系统浏览器。
- **端口转发**：支持 TCP、UDP 或同端口双协议；默认仅监听回环地址，开放局域网监听需确认，不修改路由器设置。
- **FRP 客户端**：支持同一 `frps` 配置多条隧道；运行库按需下载、校验和加载，安装包不内置运行库。可使用自定义镜像，停止后可单独清除运行库，不删除配置。
- **站点互动**：查看公告、关于信息、联系方式和评论，支持验证后发表评论、回复。关于页展示 App 备案号 **粤ICP备2026092731号-2A**。

> 网页工具需要联网及可用的 Android System WebView。`level.dat`、`server.properties` 等工具文件通过系统界面选择或保存，单次导出上限为 16 MiB。

### FRP 配置

- 基础表单和原始 TOML 编辑器双向同步；高级字段单独折叠。导入文件须为 UTF-8，最多 128 KiB；经表单回写时会重新排版，不保留原注释。
- 隧道名在启动或导出前必填。有效配置自动保存，语法无效的 TOML 不会覆盖上一次有效配置；仅勾选令牌输入框下方的「记住令牌」才持久化 `auth.token`，并由 Android Keystore 保护。
- 可复制运行日志，令牌内容会被遮蔽；日志区分服务端连接和隧道建立，并显示启动或端口占用错误。

## 技术栈

Kotlin 2.3.21、Jetpack Compose、Mochi Compose iOS 0.6.6（`Frosted`）、Android WebView、OkHttp、Kotlin Coroutines、Coil、Markwon、Tomlj、JUnit。

## 开发环境

- 支持 Android Gradle Plugin 8.13.2 的 Android Studio。
- **JDK 17**（项目使用 Java 17 工具链）。
- Android SDK Platform **36**（`compileSdk = 36`、`targetSdk = 35`、`minSdk = 26`）。
- Gradle **8.13**，优先使用仓库自带的 Gradle Wrapper。

首次构建需要联网下载 Gradle 和依赖；仅在依赖缓存齐全时使用 `--offline`。

## 获取源码

```bash
git clone https://github.com/SSS6r6r6SSS/McdlAndroid.git
cd McdlAndroid
```

使用 Android Studio 打开仓库根目录，配置 Android SDK 后同步 Gradle。若通过命令行构建，可在本机 `local.properties` 中设置 `sdk.dir`，或设置 `ANDROID_HOME`。本机配置不要提交到仓库。

## 构建与测试

### Windows

```bat
gradlew.bat assembleDebug
gradlew.bat testDebugUnitTest lintDebug
```

### macOS / Linux

```bash
chmod +x gradlew
./gradlew assembleDebug
./gradlew testDebugUnitTest lintDebug
```

调试安装包输出位置：

```text
app/build/outputs/apk/debug/app-debug.apk
```

没有私有签名配置时，Debug 使用开发机的调试签名。自行构建的调试包通常无法直接覆盖生产签名的安装包；请使用测试设备或独立测试环境，避免卸载操作造成应用数据丢失。

## 正式版签名

**公开源码不包含生产签名密钥、签名密码或私有配置。**

Release 构建必须提供自己的签名配置，否则会主动报错。默认读取仓库外部的：

```text
../android-signing/signing.properties
```

也可以设置环境变量 `MCDL_SIGNING_PROPERTIES`，指向自己的配置文件。配置格式如下，示例仅为占位符：

```properties
storeFile=release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=YOUR_KEY_ALIAS
keyPassword=YOUR_KEY_PASSWORD
```

`storeFile` 相对于 `signing.properties` 所在目录解析。密钥和配置文件应保存在仓库之外。提供配置后，当前构建脚本也会将该签名用于 Debug，请留意测试包的签名来源。

```bash
# macOS / Linux
export MCDL_SIGNING_PROPERTIES="/your/private/path/signing.properties"
./gradlew testReleaseUnitTest lintRelease assembleRelease
```

```powershell
# Windows PowerShell
$env:MCDL_SIGNING_PROPERTIES = "C:/your/private/path/signing.properties"
.\gradlew.bat testReleaseUnitTest lintRelease assembleRelease
```

正式安装包输出位置：

```text
app/build/outputs/apk/release/app-release.apk
```

只有使用与已安装应用相同的签名证书，才能保持正常的覆盖升级关系。请勿提交生产密钥、密码或其他凭据。

## 目录结构

```text
app/
  src/main/
    java/hk/xbu/mcdl/    # 原生页面、网络、验证、下载与工具页
    res/                # 图标、主题和文件访问配置
    AndroidManifest.xml
  src/test/             # 下载、节点、App 更新、壁纸配色、工具、端口转发和 FRP 的单元测试
gradle/wrapper/         # Gradle Wrapper
build.gradle.kts
settings.gradle.kts
gradle.properties
gradlew
gradlew.bat
```

主要模块：

| 文件 | 作用 |
| --- | --- |
| `MainActivity.kt` / `GlassTheme.kt` | 底栏导航、版本列表、关于、主题和转场 |
| `SettingsPage.kt` | 设置与 App 更新流程 |
| `SiteNodes.kt` / `Verification.kt` | 可信节点与人机验证 |
| `DownloadPage.kt` / `DownloadStore.kt` | 下载界面、批量操作与任务记录 |
| `DownloadService.kt` / `FileTransfer.kt` | 后台下载与文件传输 |
| `FocusToolsPage.kt` / `ToolBrowser.kt` | 专注小游戏、应用内网页工具与文件导入导出 |
| `RelayTool.kt` / `PortRelayService.kt` | TCP／UDP 端口转发与前台服务 |
| `FrpTool.kt` / `FrpToml.kt` / `FrpStructuredFields.kt` | FRP 配置界面、TOML 解析与表单双向转换 |
| `FrpRuntime.kt` / `FrpArchive.kt` / `FrpSecrets.kt` | FRP 运行库管理、归档校验与配置保护 |

## 网络与数据

本仓库是 Android 客户端，不包含网站后端或版本库数据库。版本、公告等内容由网站公开接口提供；工具网页由工具站提供，实际可用性取决于服务端和网络状态。

人机验证由服务端核验，客户端不应内置验证私钥或通过修改源码绕过授权。现有下载使用创建任务时保存的地址与请求头信息，不因后续切换节点而自动改写。

公开源码已排除生产签名材料、私有配置、本机 SDK 路径、构建缓存、日志及 APK。公开站点地址和运行时请求字段不属于服务端机密凭据。

## 验证状态

1.8.5 的 FRP 配置自动保存版已通过 51 项单元测试。此前已在 Android 12 ARM64 真机验证 FRP 运行库下载、TCP 隧道往返及停止后释放端口；独立端口转发的 TCP 和 UDP 均已真机验证。FRP 的 UDP、多隧道并发、端口占用提示和重启后的配置恢复仍待专项真机复测。

**已知问题**：在原始 TOML 输入框内快速上下滑动，触顶或触底时可能带动外层页面滚动。

## 反馈

提交 Issue 时，请提供 App 版本、Android 版本、复现步骤及脱敏后的错误信息。不要上传访问令牌、签名材料、密码、个人文件或完整私密配置。

## 声明与许可

本项目不是 Minecraft 官方产品，与 Mojang Studios 或 Microsoft 无从属关系。Minecraft 及相关商标、资源的权利归各自权利人所有；第三方依赖遵循各自许可证。

本 README 不构成开源许可证授权。请以仓库中的实际许可证文件为准；若尚未提供许可证，使用、修改及再分发前请联系仓库维护者确认授权范围。
