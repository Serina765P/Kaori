Kaori {{VERSION}}，构建号 {{BUILD_NUMBER}}。

### 下载

- Android 10 及以上：大多数手机和平板选择 `arm64-v8a`；32 位 ARM 系统选择 `armeabi-v7a`；Intel / AMD Android 设备或模拟器选择 `x86_64`。
- Windows x64：选择 MSI 安装包，或解压 ZIP 后运行 `Kaori.exe`。两者均附带运行环境，无需另装 Java。

Android 三个安装包使用同一证书签名。Windows 安装包暂未进行数字签名，首次运行可能出现 SmartScreen 提示。可使用 `SHA256SUMS.txt` 核对下载文件。

### 使用说明

Kaori 连接你自己的 Navidrome / OpenSubsonic 服务器，不提供音乐内容。支持曲库浏览、歌单管理、音频缓存、多源歌词、日语注音与回放增益。

Android 当前使用 16-bit PCM 输出以保证增益处理经过统一音频链路，不提供高解析音频的原样直通保证。

### 构建来源

此版本由 GitHub Actions 从 [{{COMMIT}}](https://github.com/{{REPOSITORY}}/tree/{{COMMIT}}) 构建。版本、构建号与工作流记录见附件 `build-info.json`，源码可从本页的 Source code 附件下载。
