# NCM Breaker

网易云音乐下载、歌单备份同步与本地 NCM 转换工具，提供桌面图形界面与命令行。

**[下载 Windows 版](https://github.com/KaffuAlcaid/ncmBreaker/releases/download/v0.6.0/NcmBreaker-0.6.0-windows-x86_64.zip)** · [下载 Linux 版](https://github.com/KaffuAlcaid/ncmBreaker/releases/download/v0.6.0/NcmBreaker-0.6.0-linux-x86_64.tar.gz) · [通用 JAR](https://github.com/KaffuAlcaid/ncmBreaker/releases/download/v0.6.0/NcmBreaker-0.6.0.jar) · [独立命令行 JAR](https://github.com/KaffuAlcaid/ncmBreaker/releases/download/v0.6.0/NcmBreaker-0.6.0-cli.jar) · [全部版本](https://github.com/KaffuAlcaid/ncmBreaker/releases)

![NCM Breaker 音乐下载与歌单管理](docs/screenshots/music-download.png)

## 主要功能

- **音乐、歌单与歌手下载**：支持搜索歌曲、歌单、专辑、歌手（浏览热门歌曲与全部专辑），或直接粘贴网易云链接、手机分享口令及 `163cn.tv` 短链；可选标准、极高、无损 FLAC、Hi-Res、高清臻音、超清母带、沉浸环绕声、臻音全景声等音质（支持无所选音质时自动回退最高可用音质、在线 NCM 容器自动脱壳及 MD5 校验），并提供内置流式试听
- **歌单订阅与增量同步**：支持读写 `.xlsx` 备份歌单，订阅后可在登录时自动补齐新增和缺失的歌曲、升级音质；共享曲库可跨歌单复用同一份音频，为每个歌单生成独立的 M3U8 播放列表
- **本地 NCM 批量转换**：支持拖拽文件、递归扫描目录或一键探测网易云下载目录，支持列表筛选与排序，多线程并发无损提取原始 MP3 / FLAC / M4A / OGG / WAV 音频，支持联网补全元数据及转换后清理源 `.ncm` 文件
- **标签、歌词与曲库整理**：支持写入音乐标签与封面、导出独立封面、保存 `.lrc` 或内嵌歌词（可选双语译文与罗马音）、生成 `.m3u8` 播放列表，并支持按 `歌手/专辑`、歌单或自定义模板归档重命名
- **曲库体检**：检查重复文件、不同音质版本和缺失的歌曲资料，匹配后可批量补全标签、封面和歌词；下载和转换 MP3、FLAC 时可保留网易云音乐关联信息，已有文件可在体检中按需补写
- **队列与后台下载**：支持按歌曲或批次管理任务、实时速度统计、全局限速、最低音质限制、系统托盘和定时下载；重启程序后可通过“继续上次任务”恢复未完成队列

## 开始使用

Windows 解压后运行 `NcmBreaker.exe`（首次运行若遇 Windows SmartScreen 拦截提示，点击“更多信息”→“仍要运行”），Linux 运行 `NcmBreaker/bin/NcmBreaker`。发行包已内置运行环境，无需另行安装 Java。

1. **在线下载**：右上角扫码登录后，在“音乐下载”中浏览个人歌单，或搜索 / 粘贴链接获取内容，勾选曲目后选择目标音质与归档选项；歌单可通过“导入歌单”和“导出歌单”读写 `.xlsx`。
2. **本地转换**：在“本地转换”中添加或拖入 `.ncm` 文件及目录，可通过“转换设置”调整命名模板、封面与歌词选项（联网补全资料与获取歌词需先登录）。
3. **数据与迁移**：程序直连网易云接口，登录状态仅保存在同目录 `session/session.json`，偏好与任务记录保存在 `config/`；升级版本时保留 `session` 和 `config` 文件夹即可。
4. **检查更新**：启动时每 24 小时最多自动检查一次，可在“关于”中关闭。手动检查优先查询 GitHub，不受该间隔限制。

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

- **通用 JAR（`NcmBreaker-0.6.0.jar`）**：包含完整桌面图形界面与命令行功能；无参数（或传入 `--gui`）启动图形界面，传入路径或选项时以无界面命令行模式运行。
- **独立命令行 JAR（`NcmBreaker-0.6.0-cli.jar`）**：零第三方依赖的轻量离线包，仅包含 NCM 容器检测与无损流提取功能，适合服务器、NAS 或批处理脚本。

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
| `<文件或目录>...` | 支持同时传入多个 `.ncm` 文件或文件夹；传入文件夹时自动递归扫描子目录 |
| `-o, --output <目录>` | 指定输出目录（不存在时自动创建）；省略时默认输出到当前工作目录下的 `output` |
| `--inspect` | 仅解析并输出容器类型、头部标记、歌曲/歌手/专辑、内部音频与封面格式及字节数 |
| `--gui` | 显式启动桌面图形界面（仅通用 JAR 支持） |
| `-h, --help` | 显示命令行帮助信息 |
| `--` | 选项结束标记；若文件名或目录名以 `-` 开头，置于 `--` 之后（如 `-- "-test.ncm"`） |

- **离线无损提取**：CLI 直接解密还原容器内的原始 MP3 / FLAC / M4A / OGG / WAV 音频，不依赖网络；若需联网补全标签、歌词、封面或按目录模板归档，请使用图形界面。
- **重名保护**：目标目录已存在同名音频文件时自动追加序号（如 `歌曲 (1).flac`），不覆盖已有文件。
- **退出状态码**：`0` 全部完成；`1` 参数错误或未找到 `.ncm` 文件；`2` 读取异常或存在转换失败文件（可用于脚本判断执行结果）。

</details>

## 文档与反馈

- [NCM 加密流程](https://github.com/KaffuAlcaid/ncmBreaker/blob/master/docs/ncm-classic-encryption.md)：容器结构、密钥、元数据和音频的组织方式
- [NCM 解密流程](https://github.com/KaffuAlcaid/ncmBreaker/blob/master/docs/ncm-classic-decryption.md)：检测、解密与音频恢复过程
- [反馈问题](https://github.com/KaffuAlcaid/ncmBreaker/issues/new)：请附系统、程序版本、操作步骤和提示信息

## 许可与致谢

采用 [MIT License](https://github.com/KaffuAlcaid/ncmBreaker/blob/master/LICENSE)，由 [KaffuAlcaid](https://github.com/KaffuAlcaid) 开发维护。

NCM Breaker 是独立开发的开源项目，与网易云音乐及其关联方无隶属或合作关系。请在适用法律法规和服务协议允许的范围内，处理合法取得且有权转换的文件。

感谢 [charlotte-xiao/NCM2MP3](https://github.com/charlotte-xiao/NCM2MP3) 对 NCM 格式和算法的分析，以及 [LwhJesse/Netease-Playlist-Exporter](https://github.com/LwhJesse/Netease-Playlist-Exporter) 提供的歌单获取与数据导出思路。
