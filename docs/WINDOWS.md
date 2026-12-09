# Windows 适配与部署说明

这份文档记录在本机（Windows 11 + Python 3.13）实际跑通 MusicDock 的过程，
以及为 Windows 做的改动。macOS / Linux 的原有行为没有改动。

## 一、怎么启动

三种方式，选一种：

| 方式 | 操作 |
| --- | --- |
| 双击（推荐） | 仓库根目录的 `MusicDock.bat`，先装依赖再起服务，然后自动打开浏览器 |
| 命令行 | `scripts\start.bat`，或 `.venv\Scripts\python.exe -m musicdock serve` |
| 首次安装 | `scripts\setup.bat`（或双击 `MusicDock.bat` 自动装） |

打开 <http://127.0.0.1:8765> 就是界面；接口文档在 <http://127.0.0.1:8765/docs>。

常驻目录：

| 内容 | 位置 | 改法 |
| --- | --- | --- |
| 虚拟环境 | `<仓库>\.venv` | 删掉重跑 `scripts\setup.bat` |
| 曲库数据库 / 缓存 / 日志 | `%USERPROFILE%\.musicdock` | 环境变量 `MUSICDOCK_HOME` |
| 下载目录 | `%USERPROFILE%\Music\MusicDock` | 设置页，或 `MUSICDOCK_MUSIC_DIR` |

## 二、这次为 Windows 改了什么

改动都是**先在 Windows 上复现问题、再改、再验证**，不是照猜的。

### 1. 「在资源管理器中显示」根本选不中文件

原实现拼命令行 `explorer /select,<路径>`，本机 Win11 实测：

- 路径**带空格**（例：`周杰伦 - 晴天 (Live 伴奏).mp3`）→ 窗口都不开；
- 路径**不带空格** → 只打开目录，文件没被选中。

改成直接调资源管理器自己用的 Shell 接口
`SHParseDisplayName` + `SHOpenFolderAndSelectItems`（`musicdock/platform_utils.py`），
命令行拼法只作为老系统的兜底。验证方式：用 `Shell.Application` 枚举资源管理器窗口，
读 `Document.SelectedItems()` —— 修复前 `sel=0`，修复后 `sel=1` 且名字正确。

顺带把按钮提示从「在 Finder 中显示」改成按平台显示「在资源管理器中显示」。

### 2. 删除正在播放/被占用的曲目会 500

Windows 没有「删了也照样能读」这一说：文件被播放器或杀毒软件打开时，
`unlink` 直接抛 `PermissionError (winerror=32 另一个程序正在使用此文件)`，
接口原来没接住，前端只看到 `Internal Server Error`，记录还留在曲库里。

现在：

- `remove_file()` 对「被占用」类错误做退避重试（最多 6 次，0.25s 递增）；
- 重试仍失败时返回 **409** 和一句人话：「文件正被其它程序占用（可能还在播放），请先停止播放再删除。」；
- 前端在删除前，如果这首正在播，会先 `closePlayer()` 把文件句柄放掉再发请求。

验证：占用文件上删除 → 409 + 记录保留；解锁后删除 → 200 + 文件消失 + 记录移除。

### 3. 下载落盘时的改名会被杀毒软件卡住

下载先写 `.part`，校验后再改名成正式文件。Windows 上刚写完的文件常被杀毒实时扫描
短暂锁住，`os.replace` 会失败。现在统一走 `replace_file()` 退避重试；
清理半截文件的 `unlink` 也改成失败不炸主流程。

### 4. 安装脚本与启动器

- `scripts/setup_windows.ps1`：直连 PyPI 失败时自动换清华镜像重试
  （也可用环境变量 `MUSICDOCK_PIP_INDEX` 指定）；
- 新增根目录 `MusicDock.bat`：双击即用，没装依赖会先装；
- 控制台输出保持中文正常（Python 走控制台 API，代码页 936/65001 都不乱码），
  重定向到文件时强制 UTF-8，日志用编辑器直接能看；
- `scripts/install_windows.bat` 的登录自启（`pythonw.exe` + `--log-file`）实测可用。

## 三、本机已验证可用

| 项 | 结果 |
| --- | --- |
| 单元测试 | `pytest -q` → **50 passed**（原 46 项 + 新增 4 项文件锁/重试测试） |
| 服务启动 | `/api/health` 200，11 个音源、曲库尺寸、下载目录都正确 |
| 聚合搜索 | 中文关键词 `晴天` 走网易云/酷我/5sing/Audius/Jamendo 等并行返回 |
| 下载链路 | Jamendo 无损/标准流 → 15MB MP3 落盘、写标签、入曲库、真实时长 633s |
| 本地播放 | `/api/library/{id}/stream` 支持 Range |
| 在资源管理器选中 | `sel=1`，文件名带空格与中文都正常 |
| 删除文件 | 正常删除；被占用时 409 而不是 500 |
| 登录自启 | `pythonw -m musicdock serve --no-open --log-file` 起得来，日志 UTF-8 |

## 四、已知边界（Windows 相关）

- **260 字符路径**：本机注册表 `LongPathsEnabled=1`，超长路径可用；换到没开长路径的
  机器上，下载目录别放太深。文件名本身已限制在 180 字节（UTF-8）内。
- **外网音源**要走代理：本机用户级环境变量已有 `HTTP(S)_PROXY=127.0.0.1:7897`，
  `httpx` 会读取；只开系统代理、不设环境变量的机器上，Audius / Jamendo / FMA /
  互联网档案馆 可能连不上（国内音源不受影响）。
- 网易云无损依赖第三方公开镜像，镜像 503 时会自动回落 320K/128K。
- 单用户本地工具，**没有鉴权**，只监听 `127.0.0.1`，不要改成 `0.0.0.0`。
- 端口被占用时先杀掉占用进程：`Get-NetTCPConnection -LocalPort 8765 -State Listen`。
