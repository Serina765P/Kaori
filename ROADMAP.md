# Kaori Roadmap v2

跨平台 Navidrome 客户端（KMP + CMP，Android `minSdk 29` & Desktop JVM 17）。以 GPL-3.0-or-later 开源。

## 基准与架构决策
- **视觉设计**：Material 3 Expressive 柔和配色系统（4 层语义表面、固定填充 `primaryFixedDim`、内建 `Google Sans Flex` 字重阶梯、液态玻璃悬浮导航与面板）。
- **导航与转场**：Android Material 3 原生 `FadeForwards` 与预测性返回手势语义。
- **播放与页面交互**：现代流媒体播放器布局范式（艺人页、三态搜索、歌单/曲库排序底栏、覆盖式队列/操作弹层、播放来源跳转）。
- **歌词动效**：物理弹簧逐字歌词动效（逐行滞后弹簧、按距离高斯模糊、逐字渐变扫光、缓慢漂移封面底图——纯自研 Compose 实现）。
- **本地数据库**：零插件风险 `expect/actual` SQLite（Android 内置 `SQLiteOpenHelper` + Desktop `org.xerial:sqlite-jdbc:3.55.0.0`），避开 KSP/Room 与 Kotlin `2.4.21` 风险。
- **日语注音**：`com.atilika.kuromoji:kuromoji-ipadic:0.9.0`（约 `12.8 MB`，Apache-2.0 + NAIST 声明，后台懒加载单例，排除重复 `META-INF/*.md`）。
- **歌词源支持**：Navidrome 服务端 + **网易云音乐**（`lrc`/`tlyric`/`romalrc`/`yrc` 逐字时间轴）+ **LRCLIB** + **LyricsPlus**（可选镜像）。

---

## 已完成基线（Phase 0 – Phase 5）
- KMP 工程、13 套配色、设计原语、液态玻璃、Google Sans Flex、`AudioPlayerEngine`（Media3 `1.11.2` + `mediamp-mpv` `0.5.3`）、原子 ReplayGain、系统通知上下曲与 `1000px` 锁屏封面、双端真实音频缓存、Android Keystore / Windows DPAPI 凭据加密、队列完整编辑、加入歌单、下拉刷新、滚动条、双端自定义图标。
- 当前 Debug APK / Windows `Kaori.exe` 可分发包、`174/174` 测试已通过。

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
