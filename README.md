<p align="center">
  <img src="desktopApp/src/main/resources/kaori_icon.png" alt="Kaori 标志" width="160">
</p>
<h1 align="center">Kaori</h1>
<p align="center">让收藏的音乐，陪在身边。</p>
<p align="center">
  <a href="https://github.com/Serina765P/Kaori/releases">下载</a> ·
  <a href="docs/RELEASING.md">构建与发布</a> ·
  <a href="LICENSE">GPL-3.0-or-later</a>
</p>

Navidrome / OpenSubsonic 音乐客户端，基于 Kotlin Multiplatform（KMP）与 Compose Multiplatform（CMP）构建。当前发行 **Android 10+** 与 **Windows x64** 版本；macOS、Linux 和 Windows ARM 暂不提供发行包。

## 下载与安装

从 [GitHub Releases](https://github.com/Serina765P/Kaori/releases) 下载正式版：

| 平台 | 文件 | 选择方式 |
|---|---|---|
| Android | `android-arm64-v8a.apk` | 大多数近年的手机和平板 |
| Android | `android-armeabi-v7a.apk` | 使用 32 位系统的 ARM 设备 |
| Android | `android-x86_64.apk` | Intel / AMD Android 设备或模拟器 |
| Windows x64 | `.msi` | 安装到当前用户，创建快捷方式 |
| Windows x64 | `.zip` | 解压后运行，无需另装 Java |

Android 三个安装包分别构建，不提供通用包。Windows 暂未进行数字签名，首次运行可能出现 SmartScreen 提示。发布附件包含 SHA-256 校验文件与构建信息。

## 主要特性

- **视觉与主题**
  - Material 3 Expressive 设计语言与 13 套内置柔和配色（长春花、鸢尾、晴空、浅湾、海沫、薄荷、抹茶、暖沙、杏黄、珊瑚、樱粉、兰紫、丁香）。
  - 支持浅色、深色、AMOLED 纯黑与 Android 12+ 动态取色，配合 4 层语义表面与封面取色氛围。
  - 基于 `RuntimeShader` 的液态玻璃悬浮底栏、播放条与队列面板，并提供独立开关与无损降级回退。
- **播放与音频**
  - Android 端使用 **Jetpack Media3（ExoPlayer + MediaSession）**，桌面端使用 **`open-ani/mediamp`（libmpv）**。
  - 支持 Subsonic 1.16.1 + OpenSubsonic 扩展探测、密码（Salt+MD5）与 Navidrome API Key（`nds_*`）认证。
  - 支持 HTTP Range / `timeOffset` 拖动、`reportPlayback` / `scrobble` 统一队列、原子 ReplayGain 与防削波。
  - 凭据使用 Android Keystore / Windows DPAPI 加密存储。
- **曲库、缓存与歌词**
  - 双端 `expect/actual` SQLite 持久化层，支持多碟专辑、演职员角色拆分与本地反查索引、最近搜索与播放历史、已点赞与已缓存曲目页。
  - 永久封面缓存（去 salt 稳定缓存键）与可配置的本地音频缓存。
  - 多源歌词（Navidrome 服务端、网易云音乐 `lrc`/`tlyric`/`romalrc`/`yrc`、LRCLIB、可选 LyricsPlus 镜像），支持逐字歌词弹簧动效与日语假名注音（Furigana）。

## 工程结构

```text
Kaori/
├── shared/          # KMP 共享层（UI、主题、状态、网络、SQLite、歌词、音频引擎契约与双端实现）
├── androidApp/      # Android 应用入口与资源
├── desktopApp/      # Desktop JVM 入口、窗口图标与打包配置
└── tools/theme-gen/ # 基于 @material/material-color-utilities 的配色生成器
```

## 构建与运行

前置要求：JDK 17+，Android 构建需 Android SDK（`compileSdk 37` / `minSdk 29`）。

```bash
# 运行 Desktop JVM 客户端
./gradlew :desktopApp:run

# 编译 Desktop 并构建 Android Debug APK
./gradlew :desktopApp:compileKotlin :androidApp:assembleDebug

# 运行共享层单元测试
./gradlew :shared:desktopTest
```

> 说明：如在本地存放私有调试配置或个人开发笔记，请放在已被 `.gitignore` 忽略的 `.local/` 目录中，勿提交至公开仓库。

## 开源鸣谢与协议声明

Kaori 在开发过程中移植或参考了以下开源项目的部分代码与设计，谨此致谢：

### 参考与移植项目

| 项目 | 协议 | 借鉴 / 移植部分 |
|---|---|---|
| [`Kyant0/AndroidLiquidGlass`](https://github.com/Kyant0/AndroidLiquidGlass)（`backdrop` / `shapes`） | Apache-2.0 | 液态玻璃底栏渲染、`DampedDragAnimation`、`InteractiveHighlight`、`LiquidBottomTabs` 透镜气泡与折射采样管线 |
| [`happycola233/BiliTools`](https://github.com/happycola233/BiliTools) | GPL-3.0 | 柔和主题 4 层语义表面与固定填充配色思路、分段列表卡片规范、液态玻璃默认光学参数与手势/上拽形变（`LiquidPullAnimation`、`LiquidTabGestures`）、部分 Rounded 图标路径与滚动条交互 |
| [`dokar3/amlv`](https://github.com/dokar3/amlv) | Apache-2.0 | 歌词行位置补偿与逐行跟随的交互思路；基于现有跨平台歌词组件实现 |

### 核心开源依赖

| 组件 / 库 | 协议 | 用途 |
|---|---|---|
| Kotlin Multiplatform / Compose Multiplatform | Apache-2.0 | 跨平台框架与 UI 工具包 |
| Ktor Client & kotlinx.serialization | Apache-2.0 | 网络请求与 JSON 序列化 |
| Coil 3 | Apache-2.0 | 跨平台图片加载与内存/磁盘缓存 |
| AndroidX Media3 | Apache-2.0 | Android 音频播放与媒体会话 |
| [`open-ani/mediamp`](https://github.com/open-ani/mediamp) | Apache-2.0（内嵌原生运行库按各自协议如 GPL/LGPL） | 桌面端 libmpv 音频播放后端 |
| `org.xerial:sqlite-jdbc` | Apache-2.0 | 桌面端 SQLite 驱动 |
| Atilika Kuromoji & IPADIC | Apache-2.0 + NAIST / ICOT | 日语分词与假名注音（词典版权归属 Nara Institute of Science and Technology (NAIST) 及 ICOT，按“原样”提供，NO WARRANTY） |
| Google Sans Flex | SIL Open Font License 1.1 | 应用内建字体 |
| [`@material/material-color-utilities`](https://github.com/material-foundation/material-color-utilities) | Apache-2.0 | 配色生成工具 |

## 许可证

Kaori 以 **GNU General Public License v3.0 或任何更高版本（GPL-3.0-or-later）** 开源发布，完整协议文本见 [LICENSE](LICENSE)。
