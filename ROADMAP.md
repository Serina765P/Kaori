# Kaori Roadmap

跨平台 Navidrome 客户端（Kotlin Multiplatform + Compose Multiplatform，目标平台：Android `minSdk 29` & Desktop JVM）。

## 视觉与工程基准
- **唯一设计基准**：Material 3 Expressive 柔和配色系统（v4.2 / Material 3 Expressive + `io.github.kyant0:backdrop`）。
- **核心视觉约束**（详见 `AGENTS.md` 与设计审计）：
  - **纯净分层底色**：禁止径向渐变光斑/霓虹光晕；严格使用 4 层 `AppSurfaces`（浅色 `#EEEDF5` 页 / `#FAF8FD` 卡片，深色 `#19191B` / `#2C2C2E`，AMOLED `#000000` / `#171717` / `#101010` / `#1F1F1F`），零 `tonalElevation`。
  - **固定填充 vs 模式强调**：主按钮/选中胶囊/深色开关与 FAB 固定使用 `primaryFixedDim` / `onPrimaryFixed`；文字/图标/进度条/液态玻璃底栏选中态/浅色开关使用模式相关 `primary`。
  - **分段分组卡片 + 形态反馈**：设置/偏好/详情等分组列表使用 `20.dp` 外圆角 / `4.dp` 内圆角 / `2.dp` 间距 + 按压圆角变形（`indication = null`）；高密度曲目/搜索/历史列表使用平铺无边框行 + 细分割线，拒绝“卡片套卡片”。
  - **精确液态玻璃光学参数**：玻璃仅用于悬浮导航与悬浮面板（禁止用在普通卡片）；底栏 `64.dp` / 气泡 `56.dp`、`blur 6.dp`、`refractionHeight 6.dp`、`refractionAmount 0.75f`、`surfaceAlpha 0.55f`、色散开启、弹簧拖拽与果冻拉伸；面板 `22.dp` 圆角、`refractionHeight 12.dp`、`refractionAmount 0.5f`、`surfaceAlpha 0.7f`。
  - **图标与字体克制**：使用统一 Rounded 图标集（不引入 `material-icons-extended`）；正文使用系统字体，圆角品牌字体仅用于品牌标题/版本号。
  - **零开发文档文案**：界面上禁止出现 `getAlbumList2`、`search3`、`primaryFixedDim`、色值调试串等内部实现术语。

---

## 阶段规划

### Phase 0 — 工程脚手架与配色系统 ✅
- KMP + CMP 工程结构（`shared` / `androidApp` / `desktopApp`）
- 13 套内置柔和配色生成（`@material/material-color-utilities` 2025 `SchemeTonalSpot` + 6 个校准参数）
- `AppSurfaces`、`AppAccents`、`NaviGlassTheme` 与基础自适应壳

### Phase 1 — OpenSubsonic 协议层与基础数据流 ✅
- `OpenSubsonicClient`（扩展探测、ping、ID3 接口、search3、lyrics fallback、star/unstar、40/44 不重试）
- `ServerConfig` 持久化（Android SharedPreferences / Desktop `~/.kaori/settings.json` 原子写入）
- 6 个 `commonTest` 单元与 MockEngine 测试

### Phase 1.5 — 实际可用性修复与基线收口 ✅
- 清理本机配置中密码末尾误入的 `\n`（不回显凭据）
- 修复 `ServerTextField` 与搜索框过滤 `\r`/`\n`，增加密码 / API Key 显隐切换与首尾空白提醒
- 主页/曲库/搜索在错误码 `40`/`44` 时提供“前往设置”引导，避免误点“重试”触发 Navidrome 限流
- 真实服务器模式下清除演示队列/`KaoriDemoData` 混入，移除写死 `0.34f` 假进度
- `CLIENT_NAME` 修正为 `"Kaori"`；`coverArtUrl` 支持会话级稳定 salt 以命中 Coil 缓存；`KaoriAppController` 提供 `close()` 释放协程作用域

### Phase 2 — 对齐 BiliTools 设计语言与全页面重构 ✅
- **2A. 设计原语移植**（高精度，由主协调子代理完成）：
  - 移除 `DecorativeBackdrop` 径向光斑，恢复纯净 `AppSurfaces.pageContainerColor`
  - 新增 `SegmentedListShapes`、`animateSegmentShape`、`pressFeedback`、`AppDialogDefaults`（深色 `0.48f` 遮罩 + `outlineVariant` 边框）
  - 重做 `LiquidBottomBar` 与 `GlassSurface`（精确光学参数、`colorControls`、折射 `alpha(0f)` 强调层、弹簧拖拽与 `LiquidPullAnimation` 果冻拉伸）
  - 新增 `MainCollapsingTopBar`（`56.dp → 96.dp`，纯布局阶段偏移，无滚动变色）与 `SubpageScaffold`（`600.dp` 居中）
  - 替换为统一 Material Icons Rounded 矢量集（含导航选中/未选中一致性）
- **2B. 页面重构**（可拆分派发 本地工具 `工具 V4.1 Flash`）：
  - `KaoriShell`：移动端全出血悬浮迷你播放条 + 液态玻璃底栏；桌面端简洁 NavigationRail + 悬浮播放条 + 指针悬停态
  - `SettingsScreen`：移除演示预览卡，重构为 BiliTools 风格分段 `ListItem` 组（48dp 圆形色块横滑、connected `ToggleButton`、无图标 `Switch`、滑块调节玻璃宽度/参数）
  - `HomeScreen`：纯净头部（无大写 kicker/写死问候）+ 横向专辑书架 + 简洁空/错/加载态（`LoadingIndicator`）
  - `LibraryScreen`：切换为 `LazyVerticalGrid` / `LazyColumn` 虚拟化列表、平铺密度区分、支持点击艺人/歌单/流派入口
  - `SearchScreen`：BiliTools 风格 `54.dp` / `16.dp` 圆角内嵌搜索框 + 平铺歌曲结果与专辑/艺人网格
  - `AlbumDetailScreen`：无边框平铺曲目列表 + 细分割线 + 音质徽章 + 播放/收藏操作
- **2C. 桌面端实跑截图验收**：对比 BiliTools 截图检查浅色、深色、AMOLED 纯黑与玻璃降级态。

### Phase 3 — 跨平台音频引擎与真实播放控制 ✅
- 定义 `expect/actual` `AudioPlayerEngine`（Play/Pause/Seek/Volume/Queue/StateFlow）
- Android：`media3-exoplayer` + `media3-session`（后台播放、通知栏控制、耳机线控）
- Desktop JVM：`libmpv`（优先探测本机 mpv / 评估跨平台打包方案）
- 流式与拖动：检测 `Content-Type` 与 `Accept-Ranges`（`bytes` 走 Range；`none` 走 `timeOffset` 重请求）
- 真实播放进度条（可拖动 + `WavyProgressIndicator` 可选）、队列操作（插播/下一首/移除/清空/循环/随机）
- `reportPlayback`（`ignoreScrobble=true`）与 `scrobble` 统一队列

### Phase 4 — 正在播放、歌词、详情闭环与离线缓存 ✅
- 全屏/侧栏“正在播放”页面（封面氛围极淡模糊背景 `0.22f`、逐行同步歌词 `getLyricsBySongId` + 旧接口回退）
- 艺人详情、歌单详情与管理、流派筛选、分页加载与下拉刷新
- Coil 3 `ImageLoader` 磁盘/内存缓存配置 + Room KMP / SQLDelight（离线曲目缓存元数据 + 待上报 scrobble 队列）
- Android 系统返回键处理（收起专辑详情/队列/正在播放）；Desktop 键盘快捷键与滚动条

### Phase 5 — 安全存储、诊断、发布打包（部分完成：Debug APK / 静态合规 / 截图终验 ✅）
- 凭据安全存储（Android Keystore / 桌面系统钥匙串优先，无钥匙串环境明确提示）
- 应用图标与窗口完善、错误横幅（`TopErrorMessageHost` 风格：可上滑关闭、一键复制、3s 自动消失）
- Windows MSI / macOS DMG / Linux Deb 与 Android APK 构建验收
