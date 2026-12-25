# 构建与发布

## 发行范围

- Android 10 及以上：分别构建 `armeabi-v7a`、`arm64-v8a`、`x86_64` APK，不构建通用 APK 或 App Bundle。
- Windows x64：提供 MSI 安装包和带运行环境的 ZIP，暂不进行数字签名。
- 暂不发布 Windows ARM、macOS 或 Linux 安装包。

## 版本规则

首个正式版本为 `0.1.0`。后续发布保持 `0.1`，仅末位递增：`0.1.1`、`0.1.2`……只有维护者明确决定调整版本系列时，才修改根目录 `version.properties` 中的 `version.major` 或 `version.minor`。`version.patch` 是该系列的起始末位，通常保留为 `0`；发布管道会读取同系列已有的 `vX.Y.Z` 标签，取最大末位加一。不要手工占用正式版本标签。

Android 内部版本号独立计数，使用 `.github/workflows/build.yml` 的 `github.run_number`，从 `1` 开始。每次 push、PR 或手动触发的新运行分配一个编号；失败、取消的运行也占用编号，因此发布版本的构建号允许有间隔。三个 APK 使用同一个 `versionCode`，不附加 ABI 偏移。Windows 和应用关于页使用同次构建的版本信息。

GitHub 的“重新运行任务”属于同一次运行，沿用构建号；需要新构建号时，重新触发工作流。正式发布会检查构建号大于已发布版本，阻止旧构建覆盖新版本。保留这个工作流的文件路径及运行历史；如需重建工作流，应先迁移计数规则，避免安卓升级版本号倒退。

开发构建使用 `0.1.Z-dev.N`，其中 `Z` 为下一个正式版末位，`N` 为构建号；不创建正式版本标签。MSI 的产品版本只能使用数字，因此其内部版本为 `0.1.Z`，文件名和应用内版本保留开发标识。`main` 的测试 APK 与正式版使用同一长期证书和应用 ID，构建号更高时可保留数据覆盖安装；切换版本按构建号判断，测试版切回较旧正式版可能被系统视为降级。PR 和其他分支的 APK 使用调试签名，不能覆盖长期签名的安装。

本地构建不分配 CI 编号。可通过 `-Pkaori.versionName=0.1.0 -Pkaori.versionCode=1` 显式指定；默认使用版本文件和构建号 `1`。Android、Windows 及共享层的版本均从根构建配置传入，避免多处手改。

## 自动构建

提交到 `main`、向 `main` 提交 PR，或手动运行工作流，均会执行：

1. 计算统一版本并生成 `build-info.json`。
2. 编译共享元数据、运行 Android host 和桌面单元测试。
3. 在 Linux runner 构建三份 Android APK，在 Windows runner 构建 x64 MSI 与 ZIP。Linux runner 只用于构建 Android，不产出 Linux 应用。
4. 校验 APK 清单、ABI 与签名；校验 MSI 版本及 x64 架构，确认便携包包含运行环境。
5. 将安装包保存到 Actions Artifacts，保留 14 天；测试报告保留 7 天。

`main` 的 push 与手动构建均使用长期签名生成 Release 类型 APK，保留开发版本号；所有 PR 和非 `main` 的手动构建使用 Debug 类型 APK，不读取签名 Secrets。运行所需工具为 JDK 21、Android SDK `platforms;android-37.2` 与 `build-tools;37.0.0`，Windows 打包还需要 WiX 3；工作流使用 Windows 2022 runner 提供的 WiX。第三方 Actions 固定到提交 SHA，Gradle 通过项目 Wrapper 运行。

## Android 正式签名

正式密钥由维护者生成并长期保存，证书身份信息需在创建前确认。证书可使用公开昵称与项目名，无需包含真实姓名、住址或电子邮件。建议 RSA 4096 位、SHA-256 签名，有效期 30 年。首次发版后必须保留同一密钥，否则已安装的用户无法直接升级。

密钥库与恢复凭据放在仓库以外的专用目录，并另存一份可恢复备份；不要只保存在 CI。Windows 上可使用当前用户 DPAPI 加密本机凭据，但这种文件不能替代可在另一台机器恢复的密码备份。密钥库、密码和 Base64 内容不得进入 Git、日志或 Release 附件。

配置以下仓库 Actions Secrets：

| Secret | 内容 |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | 正式密钥库的 Base64 内容 |
| `ANDROID_KEYSTORE_PASSWORD` | 密钥库密码 |
| `ANDROID_KEY_ALIAS` | 签名条目别名 |
| `ANDROID_KEY_PASSWORD` | 私钥密码 |

同时配置仓库 Actions Variable `ANDROID_SIGNING_CERT_SHA256`，内容为正式证书的 SHA-256 指纹。指纹可以公开，用于防止误用其他签名；管道要求三份正式 APK 均与其一致。

长期签名只在 runner 临时目录还原，完成后删除；不缓存使用长期签名的 Gradle 构建状态。缺少签名时，Release 打包直接失败，不生成未签名发行包。所有 PR 构建均不读取长期密钥，正式发布仅允许从 `main` 手动触发。

本地正式构建使用下列环境变量：

```text
KAORI_KEYSTORE_PATH
KAORI_KEYSTORE_PASSWORD
KAORI_KEY_ALIAS
KAORI_KEY_PASSWORD
```

不要把密码写在命令行参数或 `gradle.properties` 中。

## 发布正式版

1. 确认待发布提交已进入 `main`，更新 [发布说明模板](releases/template.md)。
2. 打开 GitHub Actions 的“构建与发布”，选择 `main`，勾选“发布正式版”，运行工作流。也可执行 `gh workflow run build.yml --ref main -f publish=true`。
3. 两个平台的测试、打包及校验全部通过后，管道建立对应 `v0.1.Z` 的 Release 草稿并上传附件。
4. 核对附件齐全后，管道自动公开 Release 并标为最新版本。普通构建不创建 Release。

每个 Release 包含三个 APK、一个 MSI、一个 ZIP、`build-info.json` 和 `SHA256SUMS.txt`。GitHub 同时提供标签对应的源码压缩包。构建信息记录确切源代码提交、工作流运行与构建号，校验文件涵盖五个安装包及构建信息。

若上传中途失败，草稿保留，管道不会公开不完整版本。先检查和清理失败草稿及其标签，再重新触发发布；不要在旧运行中覆盖已经公开的附件。公开版本的修复应发布下一个末位版本。
