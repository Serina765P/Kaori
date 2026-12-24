# Kaori Roadmap

跨平台 Navidrome 客户端（Kotlin Multiplatform + Compose Multiplatform，目标平台：Android `minSdk 29` & Desktop JVM）。

## 视觉与工程基准
- **设计基准**：Material 3 Expressive 柔和配色系统（v4.2 / Material 3 Expressive + `io.github.kyant0:backdrop`）+ 现代流媒体 播放交互 + Navic 工程细节。
- **核心视觉约束**（详见 `AGENTS.md` 与 [README.md](README.md)）：
  - 纯净分层底色（4 层 `AppSurfaces`，零 `tonalElevation`，零径向光斑）。
  - 固定填充 `primaryFixedDim`/`onPrimaryFixed` vs 模式强调 `primary`。
  - 内建 `Google Sans Flex` 与明确字重阶梯（400/500/600/700/800 + `tnum`）。
  - 独立二级页覆盖层（右进左出 Emphasized 曲线、视差压暗、左缘滑动返回、Android 预测性返回）。
  - `SharedTransitionLayout` 播放栏 ↔ 全屏播放页共享元素无缝过渡（转场期间自动暂停实时玻璃着色器以保帧率）。
  - 所有用户可见中文文案短平自然，角色标签统一为“演唱”。

---

## 阶段状态

### Phase 0 — 工程脚手架与配色系统 ✅
### Phase 1 — OpenSubsonic 协议层与基础数据流 ✅
### Phase 1.5 — 实际可用性修复与基线收口 ✅
### Phase 2 — 对齐 BiliTools 设计语言与全页面重构 ✅
### Phase 3 — 跨平台音频引擎与真实播放控制 ✅
- `AudioPlayerEngine`（Android Media3 `1.11.2` + Desktop `open-ani/mediamp` `0.5.3` / `libmpv`）
- 并行 `Accept-Ranges` 探测、`Range` / `timeOffset` 拖动、原子 ReplayGain `initialVolume`（防爆音）
- Media3 `ForwardingPlayer` 系统通知上下曲与 `1000px` 高清锁屏封面
- `reportPlayback(ignoreScrobble=true)` + 统一在线/离线 `ScrobbleQueue`（40/44 中止保留）
- 队列完整编辑：下一首播放、加入队列、上移/下移重排、移除单曲、清空队列（含覆盖式 `QueueOverlaySheet` 与桌面 `QueuePanel`）
- 睡眠定时（15/30/45/60 分钟）

### Phase 4 — 正在播放、歌词、详情闭环与缓存 ✅
- 现代流媒体 风格 `NowPlayingScreen`（可点击“播放自专辑/歌单/艺人”、高清 `1000px` 封面、制作人/双语歌词预览/关于艺人、`···` 操作弹层、多艺人跳转弹层）
- 双语同步歌词（同时间戳自动成组同时高亮）+ **LRCLIB** 在线歌词回退 + 字号/对齐/译文开关/时间偏移微调
- 现代流媒体 风格多碟 `AlbumDetailScreen`（动态封面渐变、吸顶变色顶栏与悬浮播放圆钮、`discTitles` 与独立碟封面、`更多来自 <Artist> 的内容`）
- `ArtistDetailScreen`（无专辑自动隐藏空区块、角色标签在副标题防挤压）
- `PlaylistDetailScreen` + 歌单增删改、`readonly` 保护、曲目 **`加入歌单`** 弹层
- 本地全量目录（分页突破 500 张）+ 6 路并发演职员反查索引（JSON 原子快照持久化）
- 真实音频磁盘缓存（Android Media3 `SimpleCache` / Desktop 缓存优先 + 后台边播边存 LRU，初次默认可用空间 10%，钳制 `512 MB–8 GB`）+ Coil 3 封面磁盘/内存缓存
- 下拉刷新（`PullToRefreshBox`）、BiliTools 风格滚动条（`KaoriScrollbar`）、Android 预测性返回、Desktop 快捷键

### Phase 5 — 安全存储、图标、诊断与打包
- ✅ 凭据加密存储：Android Keystore `AES/GCM/NoPadding` + Desktop Windows DPAPI（`jna-platform 5.19.1`）/ macOS & Linux POSIX `0600` 本地密钥回退 + 旧明文自动无感迁移
- ✅ 自定义应用图标：Android 自适应矢量图标（含 Android 13+ monochrome）+ Desktop `kaori_icon.png` / `kaori_icon.ico`
- ✅ 脱敏诊断复制（`设置 → 关于`）
- ✅ Android Debug APK + Windows Desktop 可分发包（`createDistributable`）与 DPAPI / `libmpv` 冒烟验证
- ⏳ **仍未做 / 需对应环境**：
  - Android Release 签名 APK（待提供 Release keystore 与密码）
  - macOS DMG / Linux Deb 安装包（需在对应系统构建）
  - 显式离线下载管理页（当前为自动 LRU 流缓存）
  - Room KMP / SQLDelight 迁移（当前使用轻量原子 JSON 快照）
  - 真实设备与真实服务器端到端人工验收
