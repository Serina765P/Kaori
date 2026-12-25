# Kaori Roadmap v2

跨平台 Navidrome 客户端（KMP + CMP，Android `minSdk 29` & Desktop JVM 17）。以 GPL-3.0-or-later 开源。

## 基准与架构决策
- **视觉设计**：Material 3 Expressive 柔和配色系统（4 层语义表面、固定填充 `primaryFixedDim`、内建 `Google Sans Flex` 字重阶梯、液态玻璃悬浮导航与面板）。
- **导航与转场**：短距离淡入淡出与预测性返回手势，进入、退出和手势取消分别配置。
- **播放与页面交互**：现代流媒体播放器布局范式（艺人页、三态搜索、歌单/曲库排序底栏、覆盖式队列/操作弹层、播放来源跳转）。
- **歌词动效**：稳定排版、逐行位置补偿与弹簧跟随，结合距离模糊、逐字扫光和缓慢漂移的封面底图。
- **本地数据库**：零插件风险 `expect/actual` SQLite（Android 内置 `SQLiteOpenHelper` + Desktop `org.xerial:sqlite-jdbc:3.55.0.0`），避开 KSP/Room 与 Kotlin `2.4.21` 风险。
- **日语注音**：`com.atilika.kuromoji:kuromoji-ipadic:0.9.0`（约 `12.8 MB`，Apache-2.0 + NAIST 声明，后台懒加载单例，排除重复 `META-INF/*.md`）。
- **歌词源支持**：Navidrome 服务端 + **网易云音乐**（`lrc`/`tlyric`/`romalrc`/`yrc` 逐字时间轴）+ **LRCLIB** + **LyricsPlus**（可选镜像）。

---

## 已完成基线（Phase 0 – Phase 5）
- KMP 工程、13 套配色、设计原语、液态玻璃、Google Sans Flex、`AudioPlayerEngine`（Media3 `1.11.2` + `mediamp-mpv` `0.5.3`）、原子 ReplayGain、系统通知上下曲与 `1000px` 锁屏封面、双端真实音频缓存、Android Keystore / Windows DPAPI 凭据加密、队列完整编辑、加入歌单、下拉刷新、滚动条、双端自定义图标。
- 已建立 Debug APK、Windows `Kaori.exe` 可分发包与跨平台单元测试构建流程。

---

## v2 升级路线

### Phase 6 — 秒开冷启动、永久封面缓存与 SQLite 迁移（高优） ✅
- **6A. 永久封面缓存与异步首帧**：
  - 在 `OpenSubsonicClient` / Coil 3 `ImageLoader` 中添加去 salt `Keyer<String>`（剥离 `s`/`t`/`u`/`p`/`apiKey`），并在 `ArtworkCover` 显式设置稳定 `memoryCacheKey`/`diskCacheKey`，彻底消除重启后封面 100% 重下。
  - `clearCoverCache()` 同步清空 Coil 活跃 `DiskCache` 与 `MemoryCache` journal；封面取色复用 Coil 缓存减少重复请求。
  - 首帧前仅同步读轻量 `settings.json`（消除重复读取）；`playback_session`、`library_catalog`、`contributor_index`、`scrobble_queue` 与缓存统计全部异步 `Dispatchers.IO` 加载。
  - `设置 → 缓存与索引` 明细化：展示**实际缓存目录路径**、**音频文件数/大小**、**封面文件数/大小**、系统可回收提示；去掉重复磁盘扫描 `LaunchedEffect`。
- **6B. 真实 SQLite 持久化层**：
  - 新增 `KaoriDatabase`（Android `SQLiteOpenHelper` + Desktop `sqlite-jdbc:3.55.0.0`）。
  - 表结构：`albums`、`artists`、`playlists`、`genres`、`tracks`、`track_credits`（`person_name`/`role` 索引）、`search_history`、`play_history`、`offline_tracks`、`meta`。
  - 启动时无感迁移现有 `library_catalog.json` / `contributor_index.json`（保留旧数据，不丢用户索引）。
  - 所有全量目录展示、演职员反查、最近搜索、最近播放、已点赞列表全部走索引 SQL 查询。

### Phase 7 — Material 3 原生预测性返回与渲染性能 ✅
- 二级页 push/pop 切换为 Material 3 `FadeForwards`（`300ms`，`easeInOutCubicEmphasized`，`±25%` 横向位移 + 淡入 `0..0.75` / 淡出 `0..0.25`），并提供可选 `SharedAxis` / `Zoom` 过渡风格。
- Android 预测性返回升级为 **`PredictiveBackPageTransitionsBuilder` 等价模型**：`scale 1.0 → 0.90`、跟随 `swipeEdge` 左右偏移、`0 → 32.dp` 动态圆角、松手提交 `300ms` 淡出。
- 压平 `KaoriShell` 中嵌套的双层 `layerBackdrop` 为单层。
- 消除 `NowPlayingScreen` 4Hz 整页重组：`positionMillis` 与 `backProgress` 下沉到叶子组件/lambda 读取。

### Phase 8 — 逐字歌词动效、日语注音与多源歌词 ✅
- **8A. 多源歌词与逐字模型**：
  - `LyricLine` 扩展 `words: List<LyricWord>`（逐字起止时间）、`translation`、`romaji`。
  - 新增 **网易云音乐** `NeteaseLyricsClient`（`lrc` + `tlyric` 中文译文 + `romalrc` 罗马音 + `yrc` 逐字时间轴）。
  - 新增可选 **LyricsPlus** 镜像客户端。
  - 歌词页内一键切换/重试歌词源（`服务器` / `网易云音乐` / `LRCLIB` / `LyricsPlus`），设置页可调整源优先级。
- **8B. 日语假名注音（Furigana）**：
  - 接入 `com.atilika.kuromoji:kuromoji-ipadic:0.9.0`（排除重复 `META-INF/*.md`，R8 `-keep`，关于页补充 NAIST/ICOT 声明，后台懒加载单例）。
  - 片假名→平假名、汉字/送假名对齐拆分，自研 `RubyText` 在汉字上方居中绘制假名。
  - 歌词页快捷开关 + `设置 → 歌词` `日语注音` 开关。
- **8C. 物理弹簧歌词动画**：
  - 逐行滞后弹簧滚动（`posY`: `mass 0.9 / damping 15 / stiffness 90`；缩放 `mass 2 / damping 25 / stiffness 100`，激活 `1.0` / 非激活 `0.97`）。
  - 按距离高斯模糊（激活/拖动时 `0`，远处递增上限 `5.dp`）。
  - 有逐字时间轴时渲染**卡拉 OK 渐变扫光**（`wordFadeWidth = 0.5 * height`）；无逐字时保持平滑双语整行高亮。
  - 缓慢漂移/旋转的封面主色网格氛围底图（隐藏/AMOLED 纯黑时自动暂停）。

### Phase 9 — 艺人页、三态搜索、排序底栏与功能补完 ✅
- **9A. 艺人页**：全出血头像渐变大标题、收藏/随机/大播放圆钮、吸顶下划线子标签（`音乐` / `专辑` / `参与作品`）、`已点赞的歌曲` 入口、`热门` 编号列表（含 `查看更多`）、`作品` 分类筛选（`全部`/`专辑`/`单曲`/`EP`）、`相关艺人` 圆头像横排与 `参与的专辑` 横架。
- **9B. 三态搜索页**：
  - 空态聚焦：`最近搜索`（SQLite 持久化，可删单条/清空）。
  - 输入中：历史/实时联想词（`↖` 补全）+ 顶部即时命中歌曲。
  - 提交后：分类过滤芯片（`全部`/`歌曲`/`专辑`/`艺人`/`歌单`/`演职员`）+ `+`/`✓` 与 `···`。
- **9C. 曲库与产品功能补完**：
  - **`排序方式` 底部弹层**（`最近播放` / `最近添加` / `按字母顺序` / `创作者` / `年份`）。
  - 曲库顶部固定 **`已点赞的歌曲`** 与 **`已缓存`**（真实盘上已缓存音频列表）两个独立二级页。
  - 首页顶部筛选芯片（`全部` / `专辑` / `歌单`）+ **`最近播放`** 横向书架（基于 SQLite `play_history`）。
  - 曲目行支持左/右滑快捷“下一首播放 / 加入队列”操作提示，专辑/歌单增加音质/大小信息详情。

### Phase 10 — 全面构建、测试、实渲染截图验收与交付 ✅
- 全量单元测试（新增 SQLite、网易云 `yrc` 解析、Furigana 分词对齐、Coil 去 salt 键、历史/收藏/排序测试）。
- Desktop 与 Android Debug APK 双端构建 + `kuromoji` APK 打包与 R8 规则核对 + Windows 可分发包更新。
- 关键页面（动态歌词+日语注音、艺人页、三态搜索、排序底栏、缓存明细）离屏截图逐项核验。

### Phase 11 — 移动端体验打磨

- [x] 从全屏播放器返回时，悬浮播放器按底栏的布局定位。全屏播放器支持跟手下拉，短拉回弹，达到距离或速度阈值时收起。
- [x] 搜索先显示本地索引命中，远端结果随后补充。后台自动索引默认开启，保留已保存的设置。
- [x] 专辑 → 艺人 → 另一张专辑按顺序入栈。返回时逐页回到来源页面。
- [x] 自动滚动将正在播放的歌词行对齐可视区域中心，保持非当前行的模糊效果。手动滚动时恢复清晰。日语假名默认在全曲重复显示，可在设置中关闭重复标注。歌词来源、注音和译文集中在歌词选项菜单。
- [x] 冷启动将目录水合、索引和缓存维护推迟到首屏渲染后，歌词客户端和音频缓存按需初始化。
- [x] 曲库固定展示已点赞和已缓存入口，其他条目按专辑、艺人或歌单的实际播放来源混合排序。默认列表，支持网格和分类筛选，刷新和重启保留布局选择。移除流派分区。
- [x] Android 切歌和更换播放地址时先停止旧音频输出，新曲准备前设置增益，同曲重载沿用当前有效增益。清空队列后忽略过期的播放快照。
- [x] README 展示项目标志与头图。
- [ ] Android 真机复测全屏返回、下拉手势、歌词自动跟随、冷启动帧率和切歌或拖动进度时的响度。

### Phase 12 — 播放可靠性与跨窗口体验

- [x] 切歌与进度跳转期间保持有效回放增益，覆盖快速连续操作和过期回调。Android 在媒体服务内保存并恢复每曲目标音量；桌面先暂停旧输出，以暂停状态装载后再应用增益。结束事件按播放请求校验身份。
- [x] 歌词匹配依次使用歌手、表演者与精确专辑内曲目；保留专辑版本信息，校验时长及伴奏、现场、混音版本，增加合成逐字歌词链路回归。
- [x] 横竖屏共用悬浮导航、详情转场与预测性返回，紧凑窗口保留完整操作；播放条根据宽度调整信息与进度布局。
- [x] 进入、返回和手势取消分别使用 220ms、170ms、180ms，页面横向位移缩至 8%。
- [x] 歌词使用稳定字号与行高，逐行补偿位置后弹簧跟随；保留视口外行避免缺行，支持手动接管、远距离跳转与关闭动画。
- [x] 曲库艺人不再显示虚假的置顶标记；搜索播放后清除输入焦点，返回结果不自动唤起键盘，明确搜索请求才重新编辑。
- [x] 队列面板支持点击外部、返回或 Esc 关闭，展开时阻断背景点击与滚动。
- [x] 音质标记可打开音频信息，展示已有的源文件格式、码率、采样率、位深与增益数据，提供播放设置入口。
- [x] 完成双端构建与自动化回归。桌面 266 项、Android host 255 项测试通过，生成 Debug APK 与 Windows 可分发包；离屏验证小窗口布局、键盘焦点、队列输入和歌词多帧，正式回归覆盖跟随动画中的触摸接管与关闭动画。
- [ ] Android 真机与桌面原生后端复测连续切歌、进度跳转和响度；确认歌词听感同步、触控手势及动态缩窗的流畅度。自动化测试与合成时间轴不替代设备验收。

### Phase 13 — 歌词缩放收尾与 Android 输出增益

- [x] 缩小歌词缩放弹簧的结束阈值，使用临界阻尼避免收尾补到目标值时突然变大；保留滚动与触摸接管逻辑。
- [x] Android 在始终启用的 PCM 处理器中应用有效音量，保留音频焦点压低音量的行为；seek、flush、reset 与格式切换不清除目标增益。底层输出使用统一音量，避免重复衰减。
- [x] Android 输出统一为 16-bit PCM，关闭压缩直通、硬件 offload 与 tunneling，保证采样处理不被绕过。这是播放可靠性取舍，不提供高解析音频的原样直通保证，功耗可能增加。
- [x] 软件内开源致谢移除不再使用的转场参数参考项，同步歌词交互思路的来源说明。
- [x] 主歌词注音分块按正文基线对齐，行高同时容纳正文上下边界与注音，避免 Google Sans 和汉字回退字体的下沿留白差异造成偏移；无注音与翻译的单段落排版保持原样。
- [x] 桌面 272 项、Android host 271 项测试通过，完成 APK 与 Windows 可分发包构建。新增回归覆盖混排正文基线、缩放末帧差值、PCM 增益跨 seek/flush/reset 保留、音量动态调整、格式转换与禁止绕过处理链。
- [ ] 在发生过异常的 Android 设备复测连续点击进度条、缓存与网络播放、暂停后跳转及音频焦点切换；数值 PCM 测试不代表已复现设备故障。

### Phase 14 — 首次正式发行与自动发布

- [x] 统一 Android、桌面安装包和应用内版本信息，记录正式版本与构建号的独立递增规则。
- [x] 建立 Android 三 ABI 与 Windows x64 的 GitHub Actions 构建、测试、产物校验和发布流程。
- [x] README 使用应用标志，补充下载方式与发行平台说明。
- [x] 核对 Android 签名身份，创建并保存长期密钥，配置 Actions Secrets 与证书指纹；主分支测试版与正式版共用签名以支持覆盖安装。
- [x] 完成首次云端构建、签名与安装包校验，发布 [`0.1.0`](https://github.com/Serina765P/Kaori/releases/tag/v0.1.0)，Android 构建号为 `4`。
