<p align="center">
  <img src="assets/logo.svg" width="112" height="112" alt="RuiC-MusicDock logo">
</p>

<h1 align="center">RuiC-MusicDock</h1>

<p align="center">
  本地优先的液态玻璃音乐播放器<br>
  同步歌词 · 扫码登录 · 多音源搜索 · 无损优先下载
</p>

**[下载 macOS 安装包（DMG）](https://github.com/HRuiCcc/RuiC-MusicDock/releases/download/v2.1.1/MusicDock-2.1.1-macOS-arm64.dmg)** · [下载 Windows 安装版](https://github.com/HRuiCcc/RuiC-MusicDock/releases/download/v2.1.1/MusicDock-Setup-2.1.1.exe)** · [下载 Linux 安装包](https://github.com/HRuiCcc/RuiC-MusicDock/releases/download/v2.1.1/MusicDock-2.1.1-Linux-x64.tar.gz)** · [版本说明与校验值](https://github.com/HRuiCcc/RuiC-MusicDock/releases/tag/v2.1.1)

适用于 Apple 芯片 Mac（macOS 14 或更高版本）、Windows 10/11 和 Linux。打开对应安装包即可使用，从 2.0 升级时请先退出旧版。曲库和下载设置会保留，音乐平台需重新登录。

![音乐坞播放页](docs/screenshots/player.jpg)

音乐坞 2.1 的桌面版使用 Rust 和系统 WebView，应用约 3 MiB。播放页沿用 MOSS 的蓝金液态球、折射光斑和动态点阵，专辑封面融入球面，随歌曲切换。可从搜索、公开歌单、本地曲库或拖入的音频开始播放。原有下载队列、标签、歌词和曲库继续使用。

[Rust 桌面版与构建方法](native/README.md) · [桌面版使用、扫码登录与源码构建](docs/PLAYER.md)

扫码在网易云、QQ 音乐、酷我、酷狗或 5sing 的官方窗口完成。平台各自管理登录状态。音乐坞可导入网易云、QQ 音乐和酷我的公开歌单，下载服务继续使用公开音源，登录不会把会员权限带入下载队列。

## 功能

- **多音源聚合搜索**：网易云、酷我、5sing、Audius、ccMixter、维基共享资源、Jamendo、自由音乐档案（FMA），另外可手动开启互联网档案馆（默认关闭）。
- **逐源流式返回**：哪个音源先返回就先显示，不用等最慢的那个；单源超时 12 秒，不影响其它源。
- **无损优先**：网易云通过公开聚合镜像取 FLAC（无需登录），失败自动回落官方 320K；酷我直连最高 320K；ccMixter、维基支持 FLAC/OGG 原文件。
- **真正的完整文件**：下载前校验文件头，下载后读真实时长与码率，10 秒试听片段不会被当成整首收进曲库。
- **自动归档**：文件名统一为「歌手 - 歌名」，写入标题/艺术家/专辑/封面/歌词，同时落一份 `.lrc` 和一张同名封面图（音源没封面时，按歌手 + 歌名去 iTunes 补一张）。
- **下载队列**：2 并发、实时进度、速度、取消；SSE 推送，刷新页面不丢正在跑的任务视图。
- **本地曲库**：SQLite 记录，支持筛选、Range 播放、Finder 定位、下载封面、删除文件。
- **歌单导入**：网易云、酷我、QQ 音乐公开歌单，解析后批量入队。
- **跨源歌词**：优先用歌曲所在音源，缺失时按标题与时长去网易云匹配；播放页显示多行同步歌词，点击歌词可以跳转。也可打开可拖动的单行歌词条。
- **分享式链接**：`?q=关键词` 直接打开搜索结果。
- **响应式界面**：桌面与手机都能用；手机端保留音质标记。

## 界面

| 多音源搜索 | 扫码登录 |
| --- | --- |
| ![搜索结果](docs/screenshots/liquid-search.jpg) | ![扫码登录](docs/screenshots/scan.jpg) |

## 赞赏支持

<p align="center">
  <img src="assets/wechat-donate.png" width="300" alt="微信赞赏码" />
</p>

<p align="center">微信扫码赞赏</p>

## 支持音源

| 音源 | 搜索 | 下载 | 无损 | 歌词 | 歌单 | 说明 |
| --- | --- | --- | --- | --- | --- | --- |
| 网易云音乐 | ✅ | ✅ | ✅ FLAC（公开镜像） | ✅ | ✅ | 默认启用；部分版权曲目会搜索到翻唱/替代版本 |
| 酷我音乐 | ✅ | ✅ | 视曲库，最高 320K | ✅ | ✅ | 默认启用；移动端公开接口 |
| 5sing | ✅ | ✅ | 上传者音质 | — | — | 原创/翻唱/伴奏，无需登录 |
| Audius | ✅ | ✅ | — | — | — | 免费独立音乐，公开 API |
| ccMixter | ✅ | ✅ | ✅ FLAC | — | — | CC 授权，注意每首曲目的许可 |
| 维基共享资源 | ✅ | ✅ | ✅ FLAC/OGG | — | — | 公有领域 / CC 音频 |
| Jamendo | ✅ | ✅ | — | — | — | 默认启用；CC 授权独立音乐，免费流约 128–160kbps VBR |
| 自由音乐档案（FMA） | ✅ | ✅ | ✅ 部分 | — | — | 默认启用；CC 授权，多为 320K，少量无损，许可逐首不同 |
| 互联网档案馆 | ✅ | ✅ | ✅ 常有 FLAC | — | — | 默认关闭；公共版权 / 独立厂牌 / 现场录音，需能访问 archive.org |


### 海外音源

这批海外音源是对着 [musicdl](https://github.com/CharlesPikachu/musicdl) 的音源清单核对的，只接入**不需要账号、不碰 DRM、能拿到完整音频文件**的平台：

| 平台 | 接入方式 |
| --- | --- |
| Jamendo | 站内公开接口，带一个按路径现算的签名头即可，不用 client_id；有整首下载流 |
| Free Music Archive | 搜索页与曲目页都内嵌 JSON，`fileUrl` 是直链 |
| Internet Archive | 公开文件，常有 FLAC；条目检索要能访问 archive.org（默认关闭） |
| Audius / ccMixter / 维基共享资源 | 早已接入，公开 API 或直链 |

HTTP 请求统一走 `httpx`，默认读取系统代理：本机能连外网时，互联网档案馆、FMA 这些海外源会自动可用；连不上时只影响它自己，不拖累别的音源。

## Windows / Linux 桌面版（Rust 原生 + 系统 WebView）

2.1.1 的 Rust 后端已适配 Windows 和 Linux，直接使用系统 WebView（Windows WebView2 / Linux WebKitGTK）承载完整桌面界面（扫码登录、独立平台会话、播放、下载队列、拖放和音频标签读取）。整个应用只有约 4.8 MB，不需要 Python、Node.js、PyInstaller 或 Electron。

可直接下载 [Windows 安装版](https://github.com/HRuiCcc/RuiC-MusicDock/releases/download/v2.1.1/MusicDock-Setup-2.1.1.exe)、[Windows 便携版](https://github.com/HRuiCcc/RuiC-MusicDock/releases/download/v2.1.1/MusicDock-2.1.1-Windows-x64-portable.zip)、[Linux 压缩包](https://github.com/HRuiCcc/RuiC-MusicDock/releases/download/v2.1.1/MusicDock-2.1.1-Linux-x64.tar.gz) 或 [Linux .deb](https://github.com/HRuiCcc/RuiC-MusicDock/releases/download/v2.1.1/MusicDock-2.1.1-Linux-x64.deb)。

| 平台 | 构建命令 | 产物 |
| --- | --- | --- |
| Windows | `powershell -NoProfile -ExecutionPolicy Bypass -File packaging\build_desktop_windows.ps1` | `dist\installer\MusicDock-Setup-<version>.exe`（约 4.7 MB）、`dist\MusicDock-<version>-Windows-x64-portable.zip`（约 3.1 MB） |
| Linux | `./packaging/build_desktop_linux.sh` | `dist/MusicDock-<version>-Linux-<arch>.tar.gz`（解压后执行 `./install.sh` 加入应用菜单）、`dist/MusicDock-<version>-Linux-<arch>.deb` |

只需要 Rust 稳定版（<https://rustup.rs>，Windows 需 MSVC 生成工具或 MinGW-w64）；Linux 还需要 `build-essential pkg-config libcurl4-openssl-dev libgtk-3-dev libwebkit2gtk-4.1-dev`。运行时 Windows 10/11 需要系统 WebView2 Runtime（一般已随 Edge 安装），Linux 需要 `libgtk-3-0` 和 `libwebkit2gtk-4.1-0`。`.github/workflows/build-desktop.yml` 会在 Windows 和 Linux 上自动构建并上传产物。详细说明见 [docs/PLAYER.md](docs/PLAYER.md)。

## macOS 桌面版

[下载 v2.1.1](https://github.com/HRuiCcc/RuiC-MusicDock/releases/tag/v2.1.1) 后选择 DMG 安装，或解压 ZIP 后打开 MusicDock.app。应用可以独立运行，无需安装 Python 或 Node.js。

本版本采用本地临时签名，尚未通过 Apple 公证。如果 macOS 阻止打开，请核对下载来源和 SHA256SUMS.txt 中的校验值。确认可信后，到「系统设置 → 隐私与安全性」选择「仍要打开」。

源码构建请参阅 [Rust 桌面版说明](native/README.md)。

## 快速开始（浏览器版）

环境要求：Windows 10/11、macOS、Linux，Python 3.11+。不需要 ffmpeg，也不需要 Node.js。

### 一键安装

macOS / Linux：

```bash
cd RuiC-MusicDock
./scripts/setup.sh
./scripts/start.sh
```

Windows（双击或在终端执行都行）：

```bat
cd RuiC-MusicDock
scripts\setup.bat
scripts\start.bat
```

也可以双击仓库根目录的 `MusicDock.bat` 启动浏览器入口；若要运行独立桌面窗口，请使用上面的桌面版安装包。

打开 <http://127.0.0.1:8765>。

### 手动安装

macOS / Linux：

```bash
python3.12 -m venv .venv
source .venv/bin/activate
pip install -e ".[dev]"
musicdock serve
```

Windows（PowerShell）：先执行以下 UTF-8 初始化，再运行后续命令；也可以直接使用上面的一键脚本。

```powershell
$utf8 = New-Object System.Text.UTF8Encoding($false)
[Console]::InputEncoding = $utf8
[Console]::OutputEncoding = $utf8
$OutputEncoding = $utf8
$PSDefaultParameterValues['*:Encoding'] = 'utf8'

py -3.12 -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -e ".[dev]"
musicdock serve
```

`musicdock serve` 启动本地 Web 服务，默认会打开浏览器；不想自动打开就加 `--no-open`。

### 登录自启

macOS：

```bash
./scripts/install_launchd.sh
```

会写入 `~/Library/LaunchAgents/com.ruic.musicdock.plist`，以后登录即启动，崩溃自动拉起。取消：

```bash
./scripts/uninstall_launchd.sh
```

Windows（计划任务，登录即启动，失败自动重试）：

```bat
scripts\install_windows.bat
```

取消：

```bat
scripts\uninstall_windows.bat
```

日志在 `%USERPROFILE%\.musicdock\musicdock.log`。

默认只监听 `127.0.0.1`，不要直接暴露到公网。这是一个单用户本地工具，没有鉴权。

## 命令行

```bash
# 终端搜索（默认只搜 8 个默认音源）
musicdock search "晴天 周杰伦"

# 搜索并下载第一条结果
musicdock download "晴天 周杰伦"

# 指定音源、序号、音质
musicdock search "lofi" --sources audius,ccmixter
musicdock download "eyewall" --sources ccmixter --index 1 --quality lossless

# 启动服务
musicdock serve --port 8765
```

`download` 的质量参数：`lossless`（默认，无损优先）、`best`（同前）、`standard`（标准音质）。

## 无损是怎么拿到的

网易云的 FLAC 走公开聚合镜像 `GD 音乐台` 的无登录接口；这条链路拿不到时，自动回落到网易云官方播放地址的 320K，再不行才用官方外链的 128K。三条链路都失败才会报错。

```text
公开镜像 FLAC → 官方播放地址 320K → 官方外链 128K
```

- 镜像对并发敏感，代码里做了串行化、短缓存（6 分钟）和 503 退避。
- 设置页可以一键关闭镜像；关闭后只走官方公开接口，最高 320K。
- 下载服务不携带账号 Cookie，不破解 DRM，不绕过付费墙。没有公开音源的曲目会明确失败。
- 下载完成前用 `mutagen` 读真实时长，并检查码率与文件头；试听片段会被丢弃。

## ⚙️ 工作原理

```mermaid
flowchart LR
    U["浏览器 / CLI"] --> API["FastAPI<br/>搜索 · 下载 · 曲库 · SSE"]
    API --> S["聚合搜索<br/>asyncio 并发 + 单源超时"]
    S --> N["网易云<br/>官方搜索 + 播放地址"]
    S --> K["酷我<br/>r.s 搜索 + mobi 接口"]
    S --> F["5sing / Audius / ccMixter<br/>维基 / Jamendo / FMA"]
    S --> I["互联网档案馆<br/>条目检索 + 文件清单"]
    S --> Q["QQ / 酷狗<br/>搜索可用，直链受限"]
    N --> D{"需要无损?"}
    D -- "是" --> M["公开聚合镜像<br/>FLAC 直链"]
    D -- "否 / 镜像失败" --> O["官方公开接口<br/>320K / 128K"]
    M --> DL["下载管理器<br/>并发 · 进度 · 取消"]
    O --> DL
    K --> DL
    F --> DL
    I --> DL
    Q --> DL
    DL --> V["完整文件校验<br/>时长 / 码率 / 文件头"]
    V --> T["写标签 + 封面 + 歌词<br/>SQLite 曲库"]
    T --> L["本地文件<br/>Web 曲库播放"]
```

### 核心链路

1. **并发搜索**：每个音源一个协程，`asyncio.wait_for` 限制 12 秒，结果用 SSE 逐源推送；前端先渲染快的源，再逐步补齐。
2. **统一模型**：所有音源都归一成 `Track`（音源、ID、标题、歌手、专辑、时长、封面、可用音质），音质只保留 `flac / 320k / 192k / 128k` 四档。
3. **解析直链**：下载时才解析真实地址，客户端只回传 `uid`；各站内部参数（hash、vkey 等）留在服务端缓存里。
4. **完整性校验**：下载到临时文件后检查首字节容器格式、实际时长和码率，再决定是否入库；不完整或试听片段直接丢弃。
5. **归档**：写 ID3/FLAC/MP4/Vorbis 标签，嵌入封面和歌词，生成同名 `.lrc` 与封面图，最后写入 SQLite 并通知前端刷新曲库。

## 项目结构

```text
RuiC-MusicDock/
├── musicdock/
│   ├── api.py            # FastAPI 路由与 SSE
│   ├── search.py         # 聚合搜索、缓存、逐源流式返回
│   ├── download.py       # 下载队列、进度、校验、归档
│   ├── playlist.py       # 网易云 / 酷我 / QQ 歌单解析
│   ├── cover.py          # 封面取图、补齐与落盘
│   ├── lyrics.py         # 歌词与跨源兜底匹配
│   ├── tagging.py        # 标签、封面、歌词写入
│   ├── library.py        # SQLite 曲库与设置
│   ├── models.py         # Track / AudioTarget
│   ├── quality.py        # 音质归一化
│   └── sources/          # 十一个音源适配器 + 公开镜像
├── web/                  # 无构建步骤的 Web 前端（桌面版与浏览器版共用）
├── native/               # Rust 原生桌面版（macOS AppKit/WebKit，Windows/Linux 系统 WebView）
├── packaging/            # 桌面版打包脚本与图标
├── tests/                # 单元/API 测试
├── scripts/              # 安装、启动、launchd / Windows 计划任务
├── docs/screenshots/
└── assets/
```

## API

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/search?q=&sources=&limit=` | 一次性聚合搜索 |
| GET | `/api/search/stream?...` | SSE 逐源返回 |
| GET | `/api/lyrics/{uid}` | 歌词（含跨源兜底） |
| GET | `/api/preview/{uid}` | 试听代理，透传 Range |
| POST | `/api/downloads` | 入队，body `{items:[{uid}], quality}` |
| GET | `/api/downloads` | 活动任务 + 最近完成 |
| DELETE | `/api/downloads/{job_id}` | 取消任务 |
| GET | `/api/events` | SSE 下载/曲库事件 |
| GET | `/api/library?q=&limit=` | 本地曲库 |
| GET | `/api/library/{id}/stream` | 本地播放，支持 Range |
| GET | `/api/library/{id}/cover` | 下载专辑封面（优先读内嵌，其次远程） |
| GET | `/api/library/{id}/lyrics` | 本地歌词（同名 .lrc → 内嵌标签 → 在线兜底） |
| POST | `/api/library/{id}/reveal` | 在 Finder 中显示 |
| DELETE | `/api/library/{id}?delete_file=true` | 删除记录与文件 |
| POST | `/api/playlist` | 解析歌单，body `{url}` |
| GET/PUT | `/api/settings` | 设置读写 |
| GET | `/api/health` | 健康检查 |

交互式文档：`http://127.0.0.1:8765/docs`。

## 配置

| 环境变量 | 默认值 | 说明 |
| --- | --- | --- |
| `MUSICDOCK_HOME` | `~/.musicdock`（Windows：`%USERPROFILE%\.musicdock`） | 数据库、缓存、日志目录 |
| `MUSICDOCK_MUSIC_DIR` | `~/Music/MusicDock` | 默认下载目录（设置页可改） |
| `MUSICDOCK_HOST` | `127.0.0.1` | 监听地址 |
| `MUSICDOCK_PORT` | `8765` | 监听端口 |
| `MUSICDOCK_MIRRORS` | `1` | 设为 `0` 关闭公开无损镜像 |

运行期设置：保存目录、并发数（1–4，重启生效）、默认音质、无损镜像开关。

## 测试

```bash
source .venv/bin/activate
pytest -q
```

当前 58 项测试覆盖音质归一、文件名清洗（含 Windows 保留名）、歌单识别、设置读写、Range 播放、删除文件、下载参数校验、封面格式识别与落盘、歌词文件读取、跨平台文件管理器命令，以及三个海外音源的解析逻辑（Jamendo 取流顺序、FMA 行内 JSON 与封面、互联网档案馆文件筛选与码率估算）。

## 已知边界

- 网易云、QQ 音乐的版权曲目并不总是能搜到原版；没有公开音源的曲目会明确失败，不会伪造成功。
- 网易云无损依赖公开聚合镜像，第三方接口可能临时 503 或失效；已做重试与回落，但无法保证长期稳定。
- QQ 音乐、酷狗仍内置但默认关闭：未登录时大部分曲目没有公开直链，失败率明显偏高，所以没有列进上面的音源表。
- Jamendo 只给约 128–160kbps 的免费 VBR 流，没有无损；FMA、Jamendo 的曲目许可逐首不同（部分禁止商用或改编），下载前请核对该曲目页。
- 互联网档案馆默认关闭：检索要访问 archive.org，国内网络通常需要代理；MP3 码率随条目不同，界面按文件大小与时长估算。
- 歌单解析上限 300 首（网易云）。
- 单独运行的 Web 服务没有登录鉴权，请勿暴露到公网。
- 「在文件管理器中显示」按平台走：macOS 用 Finder、Windows 调 Shell 接口
  `SHOpenFolderAndSelectItems` 在资源管理器里选中文件、Linux 用 xdg-open；
  都没有时提示不支持。
- Windows 默认受 260 字符路径限制：下载目录太深 + 歌名太长时可能写入失败，建议把下载目录放在 `D:\Music\MusicDock` 这类短路径。

## 移动端（Android / iPhone）

Android 与 iPhone 轻量原生应用，直接连接音源：多音源聚合搜索、在线播放与本地音频导入、同步歌词、歌单导入、下载队列与离线曲库，并支持网易云、QQ 音乐、酷我、酷狗、5sing 的站内登录会话保存。

更多说明见 [移动端文档](mobile/README.md)。

## 致谢

- 感谢 GD 音乐台提供的公开聚合接口，以及网易云、酷我、5sing、Audius、ccMixter、维基共享资源、Jamendo、Free Music Archive、Internet Archive 等平台。
- 界面图标为项目内自绘 SVG，无外部图标依赖。
- 早期 Windows 桌面端与打包流程（pywebview 窗口、系统托盘、PyInstaller / Inno Setup 打包，现已由 Rust 原生桌面版取代）由 [@songllluv](https://github.com/songllluv) 贡献（[PR #5](https://github.com/HRuiCcc/RuiC-MusicDock/pull/5)）。

## 许可

[MIT](LICENSE)。音乐版权归各权利方所有；本项目只聚合公开可访问的接口，不存储、不分发任何音频内容。
