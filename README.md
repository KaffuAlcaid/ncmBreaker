# NCM Breaker

网易云音乐下载、歌单备份同步与本地 NCM 转换工具，提供桌面图形界面与命令行。

**[下载 Windows 版](https://github.com/KaffuAlcaid/ncmBreaker/releases/download/v0.6.0/NcmBreaker-0.6.0-windows-x86_64.zip)** · [下载 Linux 版](https://github.com/KaffuAlcaid/ncmBreaker/releases/download/v0.6.0/NcmBreaker-0.6.0-linux-x86_64.tar.gz) · [通用 JAR](https://github.com/KaffuAlcaid/ncmBreaker/releases/download/v0.6.0/NcmBreaker-0.6.0.jar) · [独立命令行 JAR](https://github.com/KaffuAlcaid/ncmBreaker/releases/download/v0.6.0/NcmBreaker-0.6.0-cli.jar) · [全部版本](https://github.com/KaffuAlcaid/ncmBreaker/releases)

![NCM Breaker 音乐下载与歌单管理](docs/screenshots/music-download.png)

## 主要功能

- **搜索与试听**：搜索歌曲、歌单、专辑或歌手，双击歌曲即可试听
- **批量下载**：一次下载整张专辑或整个歌单，可选无损、Hi-Res 等音质并设置最低音质
- **歌单同步**：导入和导出 `.xlsx` 歌单，订阅后可在登录时自动补齐新增和缺失的歌曲
- **共享曲库**：同一首歌只需保存一份，每个歌单都有独立的 M3U8 播放列表
- **本地转换**：拖入文件夹或一键查找网易云下载目录，批量提取 NCM 中的原始音频
- **曲库整理**：按歌手、专辑或自定义模板归档，可内嵌或单独保存双语歌词和罗马音
- **曲库体检**：查找重复文件和不同音质版本，批量补齐标签、封面和歌词
- **网易云关联**：下载和转换 MP3、FLAC 时可保留歌曲关联信息，已有文件也可补写
- **下载管理**：按批次查看进度，支持全局限速、后台定时下载和重启后继续任务

## 开始使用

Windows 解压后运行 `NcmBreaker.exe`（首次运行若遇 Windows SmartScreen 拦截提示，点击“更多信息”→“仍要运行”），Linux 运行 `NcmBreaker/bin/NcmBreaker`。发行包已内置运行环境，无需另行安装 Java。

1. **在线下载**：在右上角扫码登录，打开“音乐下载”。从个人歌单中勾选歌曲，或粘贴网易云链接、短链或分享口令，选择音质和保存目录后开始下载。
2. **本地转换**：在“本地转换”中添加或拖入 `.ncm` 文件及目录，可通过“转换设置”调整命名模板、封面与歌词选项（联网补全资料与获取歌词需先登录）。
3. **数据与迁移**：升级或迁移时，请保留程序目录下的 `session` 和 `config` 文件夹。前者保存登录状态，后者保存偏好设置和任务记录。

<details>
<summary>更多界面预览（本地转换、增量对比与整理设置）</summary>

### 本地 NCM 批量转换

![本地 NCM 批量转换](docs/screenshots/local-convert.png)

### 歌单下载差异对比

<img src="docs/screenshots/incremental-sync.png" alt="歌单下载差异对比" width="760">

### 归档命名与歌词设置

<img src="docs/screenshots/conversion-options.png" alt="转换与归档设置" width="540">

</details>

<details>
<summary>使用通用 JAR 与命令行（CLI）</summary>

需要安装 Java 17 或更高版本（macOS、Linux 或跨平台环境均可直接运行）：

- **通用 JAR（`NcmBreaker-0.6.0.jar`）**：不带参数或传入 `--gui` 时打开图形界面，传入文件或目录时在命令行中运行
- **独立命令行 JAR（`NcmBreaker-0.6.0-cli.jar`）**：零第三方依赖的轻量离线包，仅包含 NCM 容器检测与无损流提取功能，适合服务器、NAS 或批处理脚本

### 基本用法

```text
# 启动图形界面（仅通用 JAR 支持）
java -jar NcmBreaker-0.6.0.jar

# 仅检测并打印 NCM 容器结构、元数据、音频与封面信息（不写出文件）
java -jar NcmBreaker-0.6.0-cli.jar --inspect "音乐目录"

# 转换单个或多个文件/目录到指定输出目录（自动递归扫描子目录）
java -jar NcmBreaker-0.6.0-cli.jar -o "输出目录" "歌曲1.ncm" "音乐目录"
```

### 参数与行为说明

| 参数 | 说明 |
| --- | --- |
| `<文件或目录>...` | 可同时传入多个 `.ncm` 文件或目录，程序会递归扫描子目录 |
| `-o, --output <目录>` | 指定输出目录，默认为当前工作目录下的 `output`，目录不存在时自动创建 |
| `--inspect` | 仅解析并输出容器类型、头部标记、歌曲/歌手/专辑、内部音频与封面格式及字节数 |
| `--gui` | 显式启动桌面图形界面（仅通用 JAR 支持） |
| `-h, --help` | 显示命令行帮助信息 |
| `--` | 将以 `-` 开头的文件名或目录名放在此标记之后，例如 `-- "-test.ncm"` |

- **离线转换**：命令行直接提取 NCM 中的原始 MP3、FLAC、M4A、OGG 或 WAV 音频，无需联网或重新编码
- **资料补全与归档**：如需联网补全标签、歌词和封面，或按自定义模板归档，请使用图形界面
- **重名保护**：目标目录已存在同名音频文件时自动追加序号（如 `歌曲 (1).flac`），不会覆盖已有文件

### 退出状态码

| 状态码 | 含义 |
| --- | --- |
| `0` | 全部完成 |
| `1` | 参数错误或未找到 `.ncm` 文件 |
| `2` | 读取输入失败，或有文件未能通过检测或完成转换 |

</details>

## 文档与反馈

- [NCM 加密流程](https://github.com/KaffuAlcaid/ncmBreaker/blob/master/docs/ncm-classic-encryption.md)：容器结构、密钥、元数据和音频的组织方式
- [NCM 解密流程](https://github.com/KaffuAlcaid/ncmBreaker/blob/master/docs/ncm-classic-decryption.md)：检测、解密与音频恢复过程
- [反馈问题](https://github.com/KaffuAlcaid/ncmBreaker/issues/new)：请附系统、程序版本、操作步骤和提示信息

## 许可与致谢

采用 [MIT License](https://github.com/KaffuAlcaid/ncmBreaker/blob/master/LICENSE)，由 [KaffuAlcaid](https://github.com/KaffuAlcaid) 开发维护

NCM Breaker 是独立开发的开源项目，与网易云音乐及其关联方无隶属或合作关系。请在适用法律法规和服务协议允许的范围内，处理合法取得且有权转换的文件

感谢以下项目提供的参考：

- [charlotte-xiao/NCM2MP3](https://github.com/charlotte-xiao/NCM2MP3)：NCM 格式与算法分析
- [LwhJesse/Netease-Playlist-Exporter](https://github.com/LwhJesse/Netease-Playlist-Exporter)：歌单获取与数据导出
- [H0NG1Y/netease-163key-tagger](https://github.com/H0NG1Y/netease-163key-tagger)：网易云音乐关联标签（163key）的读写与客户端识别验证
