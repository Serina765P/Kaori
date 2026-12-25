# Project: Kaori — Cross-Platform Navidrome Client

## 1. Architecture & Tech Stack
- **Framework**: Kotlin Multiplatform (KMP) + Compose Multiplatform (CMP), targeting **Android (minSdk 29)** and **Desktop JVM (Windows / macOS / Linux)**.
- **UI & Design System**:
  - Material 3 Expressive (`org.jetbrains.compose.material3:material3` with `MaterialExpressiveTheme` and `@OptIn(ExperimentalMaterial3ExpressiveApi::class)`).
  - Liquid Glass: `io.github.kyant0:backdrop` (v2.0.x CMP) + `io.github.kyant0:shapes`.
  - Image Loading: Coil 3 (KMP) with disk & memory cache.
  - Network & Serialization: Ktor Client + `kotlinx.serialization`.
  - Audio Engine: `expect/actual` `AudioPlayerEngine` — Android uses Jetpack Media3 (`media3-exoplayer` + `media3-session`), Desktop uses `libmpv` (or `open-ani/mediamp`).
  - Persistence: Room KMP (or SQLDelight) + Multiplatform Settings.

## 2. Visual & Theme Rules (Material 3 Expressive & Pastel Design System)
1. **13 Built-in Pastel Palettes**:
   - Generated from `@material/material-color-utilities` (2025 spec `SchemeTonalSpot`) into Kotlin `ColorScheme` objects (no Android XML coupling).
   - Palette order & hues: `Periwinkle(269, default)`, `Iris(252)`, `Sky(228)`, `Lagoon(202)`, `Seafoam(178)`, `Mint(152)`, `Matcha(125)`, `Sand(90)`, `Apricot(62)`, `Coral(32)`, `Sakura(5)`, `Orchid(332)`, `Lilac(302)`.
   - Must support Light, Dark, AMOLED Pure Black (`#000000` page, `#171717` card, `#101010` inset, `#1F1F1F` modal), and Android 12+ Dynamic Color.
2. **Fixed Fill vs. Mode-Dependent Accent (`AppAccents`)**:
   - Primary buttons, selected chips/pills, active slider tracks, dark-mode switches/checkboxes/FABs MUST use `primaryFixedDim` / `onPrimaryFixed` (consistent across light & dark).
   - Links, accent text/icons, progress bars, **Liquid Glass bottom bar active item**, and light-mode switches/checkboxes MUST use mode-dependent `primary`.
3. **4-Layer Surface Hierarchy (`AppSurfaces`)**:
   - All screens/cards/inputs/modals MUST use semantic tokens: `pageContainerColor`, `cardContainerColor`, `insetContainerColor`, `insetActiveContainerColor`, `modalContainerColor`.
   - **NEVER use `tonalElevation`** (it blends `surfaceTint` and muddies the pastel palette); always use `shadowElevation` + subtle border where needed.
   - **NEVER call `isSystemInDarkTheme()`** inside UI components to branch surface colors; derive dark mode from `ColorScheme` luminance (`usesDarkSurfaces()`).
4. **Liquid Glass & Graceful Fallback**:
   - Use Backdrop (`io.github.kyant0:backdrop`) for floating bottom navigation bar, floating mini-player bar, and floating action/queue panels.
   - Provide independent user toggles for Liquid Glass Bottom Bar and Liquid Glass Panels. When disabled or unsupported (e.g., Android < 13 / software renderer), fall back cleanly to opaque Material surfaces with identical layout & spacing.
5. **Known Compose Pitfalls to Avoid**:
   - Every `BasicTextField` MUST explicitly set `cursorBrush = SolidColor(MaterialTheme.colorScheme.primary)`.
   - Every custom icon inside `ToggleFloatingActionButton` MUST explicitly pass `tint`.
   - Theme builders MUST populate all Material 3 `ColorScheme` roles (including `inverseSurface`, `inverseOnSurface`, `inversePrimary`) to prevent fallback to default purple.

## 3. Navidrome / OpenSubsonic API Rules
- Target Subsonic API 1.16.1 + OpenSubsonic extensions.
- Call `getOpenSubsonicExtensions` (unauthenticated) first to detect server capabilities.
- Support both Salt+MD5 token auth and Navidrome API keys (`nds_*`). Never store plaintext credentials in logs or diagnostics; use empty/placeholder values in sample configs.
- **NEVER auto-retry** on Subsonic error codes `40` or `44` (Navidrome rate-limits after 5 failures / 20s).
- Prefer ID3 endpoints (`getArtists`, `getArtist`, `getAlbum`, `getAlbumList2`, `search3`, `getGenres`, `getPlaylists`, `getLyricsBySongId`).
- Streaming & Seeking: inspect `Content-Type` and `Accept-Ranges`. Use HTTP Range when `Accept-Ranges: bytes`; send a new request with `timeOffset` (seconds) when `Accept-Ranges: none` (transcoded stream).
- Playback reporting: use `reportPlayback` with `ignoreScrobble=true` for Now Playing, and `scrobble` for play counts (unified online/offline queue to prevent double counting).

## 4. Coding & Verification Discipline
- Follow strict unidirectional data flow (UDF) with immutable UI state and `StateFlow`.
- Keep platform-specific code strictly inside `androidMain` and `desktopMain`.
- After every milestone, run Gradle build/check tasks (`./gradlew :shared:compileCommonMainKotlinMetadata`, desktop run/compile check, and unit tests) and report any unresolved issues honestly.
- **Public Repository Hygiene**: Never commit private server addresses, real library data, credentials, or internal agent/model workflow logs to tracked files or commit messages. If a gitignored `.local/` folder exists in the workspace, read `.local/README.md` for local-only guidance and never copy its private contents into tracked files.

## 5. 提交规范（约定式提交 / Conventional Commits）
- 遵循 [约定式提交 1.0.0](https://www.conventionalcommits.org/zh-hans/v1.0.0/)。
- 提交信息必须使用**简体中文**书写；类型（type）、范围（scope）、`!` 与 `BREAKING CHANGE` 关键字保持英文。
- 格式：`<类型>(<可选范围>)!: <描述>`，按需空一行写正文，再空一行写脚注：
  ```
  <类型>(<可选范围>): <描述>

  [可选正文]

  [可选脚注]
  ```
- 类型：`feat` 新功能、`fix` 修复缺陷、`docs` 文档、`style` 格式调整、`refactor` 重构、`perf` 性能优化、`test` 测试、`build` 构建/依赖、`ci` 持续集成、`chore` 杂项维护、`revert` 回滚。
- 范围可选，使用小写英文模块名，如 `player`、`theme`、`api`、`ui`。
- 描述使用简体中文，简短祈使语气，不加句号；冒号后必须有一个英文空格。
- 破坏性变更：在类型/范围后加 `!`，或在脚注中写 `BREAKING CHANGE: <中文描述>`（`BREAKING CHANGE` 必须大写）。
- 正文与脚注使用简体中文；脚注令牌遵循 git trailer 约定，如 `Refs: #123`、`Co-authored-by: ...`。
- 每个提交只包含一类逻辑变更，避免混合提交。

示例：
- `feat(theme): 新增 13 套内置柔和配色`
- `fix(player): 修复传输流拖动时的偏移问题`
- `docs: 补充 OpenSubsonic 扩展探测说明`
- `refactor!: 重构 AudioPlayerEngine 接口`

  `BREAKING CHANGE: 桌面端播放器接口已调整，需同步更新实现`

## 6. 版本与发行规范

- 首个正式版本为 `0.1.0`，以后每次正式发布仅递增末位；除非维护者明确要求，否则保持 `0.1`。统一版本文件为根目录 `version.properties`，具体流程见 `docs/RELEASING.md`。
- Android 内部版本号由唯一构建工作流 `.github/workflows/build.yml` 的 `github.run_number` 从 1 递增，三个 ABI 使用相同编号。失败或取消的运行占用编号；重跑同一次运行复用编号，新触发分配新号。不得重置工作流计数导致升级号倒退。
- 当前仅发行 Android `armeabi-v7a`、`arm64-v8a`、`x86_64` 三份独立 APK 与 Windows x64 MSI / ZIP，不产出 Android 通用 APK、App Bundle、Windows ARM、macOS 或 Linux 发行包。
- Android 正式版必须使用长期保存的维护者签名；身份信息创建前需核对。私钥和密码留在仓库之外，CI 只通过 Actions Secrets 读取，证书 SHA-256 指纹单独核验。Windows 暂不签名。
- `main` 的测试构建与正式发布共用长期签名、应用 ID 和构建计数，允许较新构建保留数据覆盖安装。所有 PR 和非 `main` 的手动构建使用调试签名，不读取长期密钥。正式发布通过 `main` 的手动工作流触发；全部测试和产物校验通过、附件完整后才公开 Release。
