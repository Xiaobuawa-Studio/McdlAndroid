# 小布のMC版本库 · Android

小布のMC版本库的 Android 客户端，用于浏览和下载 Minecraft 基岩版（BE）与基岩版专用服务端（BDS），并提供常用工具和下载管理。

**源码版本：** 1.8.5（`versionCode = 24`） · **系统要求：** Android 8.0+（API 26） · [项目官网](https://mcdl.xbu.hk)

## 主要功能

- 浏览和搜索 BE、BDS 的正式版与测试版，按平台和架构选择下载。
- 在下载中心暂停、继续、重试或批量管理任务；点按已下载的 APK 可打开系统安装确认。
- 使用客户端／服务端实用工具、MCNav、TCP／UDP 端口转发和 FRP 客户端。FRP 运行库按需下载，支持多隧道，以及表单和 TOML 双向编辑与自动保存。
- 支持浅色、深色和跟随系统主题；Android 12+ 支持壁纸取色。

## 安装与使用

从[项目官网](https://mcdl.xbu.hk)的 App 下载入口获取安装包，或按下文自行构建。打开 App 后，从「客户端」或「服务端」选择版本，点击下载后在「下载」页查看任务；其他实用功能位于「工具」页。

## 从源码构建

需要 JDK 17、Android SDK Platform 36；项目自带 Gradle 8.13 Wrapper。使用 Android Studio 打开仓库根目录并同步，或运行以下命令：

```bash
git clone https://github.com/SSS6r6r6SSS/McdlAndroid.git
cd McdlAndroid
./gradlew assembleDebug testDebugUnitTest
```

Windows 将最后一条命令替换为 `.\gradlew.bat assembleDebug testDebugUnitTest`。调试 APK 输出到 `app/build/outputs/apk/debug/app-debug.apk`。

Release 构建需要自行提供签名，通过 `MCDL_SIGNING_PROPERTIES` 指向仓库外的签名配置。签名不同的自建 APK 无法直接覆盖官方安装包。

## 反馈与贡献

- 在 [Issues](https://github.com/SSS6r6r6SSS/McdlAndroid/issues) 报告问题或提出建议。报告问题时请附上 App 版本、Android 版本、复现步骤和脱敏日志。
- 提交 Pull Request 前，建议先通过 Issue 讨论较大的改动。提交时说明修改原因、影响范围和验证方式；不要提交签名文件、令牌或本机配置。

## 许可证与声明

本项目自有代码采用 [MIT License](LICENSE)。第三方组件仍遵循各自的许可证，相关声明见 [`app/src/main/assets/third-party/`](app/src/main/assets/third-party/)。

本项目不是 Minecraft 官方产品，与 Mojang Studios 或 Microsoft 无从属关系。
