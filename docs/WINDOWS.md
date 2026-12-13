# Windows 适配与部署说明

这份文档记录在本机（Windows 11 + Python 3.13）实际跑通 MusicDock 的过程，
以及为 Windows 做的改动。macOS / Linux 的原有行为没有改动。

## 一、怎么启动

所有 `.ps1` 脚本均以 UTF-8 BOM 保存，并在执行时显式设置控制台输入/输出、管道输出及 PowerShell 文件命令的默认编码为 UTF-8。仓库内的 `.bat` 启动器也会在调用 PowerShell 前完成相同初始化，避免中文路径、提示和重定向内容乱码。日常使用优先双击 `.bat`，不必手动拼 PowerShell 命令。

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

### 5. 双击后浏览器抢跑，看到「127.0.0.1 未发送任何数据」

安装包里的 exe 是窗口程序，冷启动要 2～4 秒（PyInstaller 解包 + 杀毒软件扫描 +
导入 FastAPI）。以前是「起服务后固定 1.2 秒就开浏览器」，浏览器比服务先到，
连上去没人应答，Chrome/Edge 就显示「未发送任何数据」的空白页；换个机器慢一点
这个窗口还会更宽。

现在的规则（`musicdock/cli.py`）：

- 浏览器由 `_open_when_ready()` 打开：轮询 `/api/health`，**服务回 200 才开**，
  最长等 60 秒；超时不静默，写日志并弹窗给出日志路径与末尾几行；
- 已经有实例在跑：不再起第二个进程，直接把界面叫到前面（实测第二次双击 0.23 秒）；
- 端口被别的程序占用：自动往后找空闲端口（最多 16 个），并在控制台/日志里写明
  「端口 8765 被别的程序占用，改用 8766」，不会再让用户对着白页发呆；
- 桌面版日志路径改为跟随 `MUSICDOCK_HOME`（默认 `~/.musicdock/musicdock.log`）。

实测（本机，`dist\MusicDock\MusicDock.exe` 与安装版各跑一遍）：冷启动 2.7 秒就绪，
浏览器在就绪后 0.3～0.4 秒打开，首页 200；8765 被占时自动起在 8766，浏览器也跟着
打开 8766。

## 三、本机已验证可用

| 项 | 结果 |
| --- | --- |
| 单元测试 | `pytest -q` → **56 passed**（含 6 项启动时序回归：就绪才开浏览器、复用实例、端口回退） |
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
- 端口被占用时自动改用后面的空闲端口（日志里会写明改成了哪个）；想固定端口就用
  `MUSICDOCK_PORT`，想知道谁占着用 `Get-NetTCPConnection -LocalPort 8765 -State Listen`。

## 五、自己打安装包

仓库里有 `packaging/`，用 PyInstaller 打桌面程序 + Inno Setup 封安装包：

```powershell
# 先装 Inno Setup 6（一次性）：winget install JRSoftware.InnoSetup
$utf8 = New-Object System.Text.UTF8Encoding($false)
[Console]::InputEncoding = $utf8
[Console]::OutputEncoding = $utf8
$OutputEncoding = $utf8
$PSDefaultParameterValues['*:Encoding'] = 'utf8'
& .\packaging\build_windows.ps1
```

产物：

| 路径 | 说明 |
| --- | --- |
| `dist\MusicDock\MusicDock.exe` | 免安装目录版，整个 `dist\MusicDock` 拷走就能双击运行 |
| `dist\installer\MusicDock-Setup-<版本>.exe` | 安装包，单用户安装（`PrivilegesRequired=lowest`，不弹 UAC） |

打包相关文件：

| 文件 | 作用 |
| --- | --- |
| `packaging/musicdock_app.py` | 桌面入口：已启动就只开浏览器，否则起服务；没有控制台，异常用系统消息框报 |
| `packaging/MusicDock.spec` | PyInstaller 配置；`web/`、`assets/` 打进 `_internal`，`musicdock` 全量子模块显式收集（uvicorn 用字符串导入，静态分析看不到） |
| `packaging/MusicDock.iss` | Inno Setup 脚本：装到 `%LOCALAPPDATA%\Programs\MusicDock`，开始菜单三项（启动/停止/卸载）、可选桌面图标与开机自启 |
| `packaging/musicdock.ico` | 由 `assets/logo.svg` 渲染的多尺寸图标 |
| `packaging/Languages/ChineseSimplified.isl` | Inno Setup 官方简体中文语言文件（内嵌一份，编译时不联网） |

打包时踩到的两个坑：

1. **uvicorn 用字符串导入**：`uvicorn.run("musicdock.api:app")` 静态分析看不见，
   不写 `collect_submodules("musicdock")`，打出来能启动但一加载就报
   `Could not import module "musicdock.api"`。
2. **窗口程序没有 stdout**：`console=False` 时 `sys.stdout` 是 `None`，必须靠
   `--log-file` 落日志、靠 `MessageBoxW` 报错，否则崩了就是双击一下什么都没发生。

装完后的实测（本机）：

| 项 | 结果 |
| --- | --- |
| 静默安装 | 退出码 0，98 个文件 / 38 MB 落到 `%LOCALAPPDATA%\Programs\MusicDock` |
| 开始菜单 | `MusicDock 音乐坞.lnk`、`停止 MusicDock.lnk`、`卸载 MusicDock.lnk` 三项齐全 |
| 注册表 | 卸载项 `MusicDock 音乐坞 1.0.0` 正常写入 HKCU |
| 运行 | 双击后 `/api/health` 200、页面 200、搜索可用 |
| 单实例 | 再点一次：第二个进程立刻退出，全局只有 1 个 `MusicDock.exe` |
| 卸载 | 目录、开始菜单、注册表全部清干净 |

## 六、WebView2 桌面版与系统托盘

当前 Windows 桌面入口使用 PyWebView：
Python 仍在后台启动 FastAPI，界面由独立的原生窗口承载，不再调用系统默认浏览器。
Windows 渲染后端明确指定为 `edgechromium`，也就是 Microsoft Edge WebView2，
不是 IE/MSHTML，也不是启动完整 Edge 浏览器。

在 Windows 10/11 x64 上测试：

```powershell
# 先按项目原有方式准备 .venv
scripts\setup.bat

# 构建 WebView2 版本（需要 Inno Setup 6 才会额外生成 Setup.exe）
powershell -NoProfile -ExecutionPolicy Bypass -File packaging\build_windows.ps1
```

产物仍为 `dist\MusicDock\MusicDock.exe` 和可选安装包。此实验版本使用单独的
`packaging/MusicDock-WebView.spec`，不影响 macOS/Linux 共用的原始 PyInstaller spec。

**运行前提：** 目标 Windows 必须有 Microsoft Edge WebView2 Runtime，以及 pywebview
所需的 .NET / pythonnet 运行环境。Windows 11 通常已经具备 WebView2 Runtime，
但不能把“安装了 Edge 浏览器”当成绝对保证；缺少运行时会弹窗提示。首次原型暂时
使用 Evergreen Runtime，不把几十到上百 MB 的浏览器运行时复制进安装包。

窗口关闭按钮不会结束进程，而是隐藏到 Windows 通知区域。托盘菜单提供「打开音乐坞」和「退出音乐坞」：前者恢复窗口，后者调用窗口正常销毁流程并设置 Uvicorn 的 `should_exit`，等待服务线程退出。这里不再使用 `taskkill /F`；安装包也不再创建粗暴的「停止」快捷方式。

### 生成 dist 目录

仓库根目录下双击 `packaging\\build_dist.bat`，只构建免安装目录版，不需要安装 Inno Setup。脚本会安装/更新打包依赖并运行 PyInstaller，产物为 `dist\\MusicDock\\MusicDock.exe`。若要同时生成安装包，继续使用 `packaging\\build_windows.ps1`。

