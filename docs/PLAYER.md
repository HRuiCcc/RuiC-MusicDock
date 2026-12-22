# 音乐坞 2.1 桌面版

macOS、Windows 和 Linux 均可从[发布页](https://github.com/HRuiCcc/RuiC-MusicDock/releases/tag/v2.1.1)直接下载安装包；Apple 芯片 Mac 也可按 [Rust 桌面版说明](../native/README.md) 构建。

Windows 和 Linux 版使用 Rust 原生窗口 + 系统 WebView（Windows WebView2 / Linux WebKitGTK），保留完整的扫码登录、独立平台会话和文件拖放/标签读取能力，不再依赖 Python、Node.js、PyInstaller 或 Electron，应用目录约 4.8 MB。

## 使用

打开后会载入《潮汐来信》，这是一首附带同步短诗的原创器乐示例。点播放才会出声。搜索结果、歌单或曲库里点播放，就会换成选中的歌曲。底部封面可以回到播放页。

- 液态球里只显示专辑封面，边缘随球面流动。歌名、歌手和专辑显示在底部播放栏。播放时使用本地音频频谱驱动球体。播放页右侧自动滚动歌词。点击有时间标记的歌词可定位。没有时间标记的歌词可手动滚动。
- 「曲库 → 播放文件」支持多选，也可以直接拖入。可将音频和同名 LRC 一起选中。桌面版会尝试读取音频标签和内嵌歌词。临时打开的文件不会复制到曲库。
- 「搜索 → 音源」可以开关音源、查看返回情况。点击下载图标下载单首，勾选多首后可以批量下载。下载队列在右上角。原有数据库与设置继续使用，默认下载目录为 `~/Music/MusicDock`。
- 点击「扫码登录」选择网易云音乐、QQ 音乐、酷狗音乐或 5sing。平台窗口会尝试自动唤起官方扫码界面。酷我音乐需先自行阅读并确认平台协议，再选微信或 QQ。二维码过期可在平台界面刷新，或点工具栏「重新扫码」。官网改版时可在打开的官网内手动点登录。
- 各平台使用独立的本机浏览器会话。登录确认由平台在手机上完成。想移除本机会话，可在平台列表点「清除」。登录后可以在官网查看个人内容，在网易云、QQ 音乐、酷我公开歌单页点「导入当前歌单」，随后播放或下载所选歌曲。此操作只传递公开歌单编号。没有私有歌单、会员权限或收藏夹的自动同步。搜索、试听和下载仍使用原来的公开接口。音源不提供歌词或音频时会显示相应提示。
- 使用浏览器版时，可在系统浏览器打开平台官网、复制公开歌单链接。桌面版提供完整的扫码窗口。

## 从源码运行桌面版（Windows / Linux）

只需要 Rust 稳定版（<https://rustup.rs>）。Windows 的 Rust 需要 MSVC 生成工具（安装 Visual Studio Build Tools 的“使用 C++ 的桌面开发”）或 MinGW-w64 工具链；Linux 还需要 C 编译器和 libcurl / GTK3 / WebKitGTK 开发包：

```sh
sudo apt-get install -y build-essential pkg-config libcurl4-openssl-dev libgtk-3-dev libwebkit2gtk-4.1-dev
```

```sh
cd 仓库根目录
cargo build --manifest-path native/Cargo.toml --release --locked
# Windows 还需要把 WebView2Loader.dll 放到 musicdock.exe 同目录（打包脚本会自动处理）
./native/target/release/musicdock
```

原生窗口直接显示本机回环服务（每次启动随机访问路径）的界面；窗口退出即结束进程。`--serve` 仍可用于调试，会输出带会话权限的本机网址。Windows 运行需要系统 WebView2 Runtime（Windows 10/11 通常自带），Linux 运行需要 `libgtk-3-0` 和 `libwebkit2gtk-4.1-0`。

## 测试和打包

```sh
cargo test --manifest-path native/Cargo.toml --locked
```

Windows（需要 Rust 和 Inno Setup 6；缺少 Inno Setup 时脚本会尝试通过 winget 安装）：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File packaging\build_desktop_windows.ps1
```

产出 `dist\native\MusicDock\`（约 4.8 MB，包含 `MusicDock.exe`、`WebView2Loader.dll` 和 `web/`）、`dist\MusicDock-<版本>-Windows-x64-portable.zip` 和 `dist\installer\MusicDock-Setup-<版本>.exe`（安装程序，单用户安装、无需管理员权限）。

Linux（需要 Rust、`build-essential`、`pkg-config`、`libcurl4-openssl-dev`、`libgtk-3-dev`、`libwebkit2gtk-4.1-dev`）：

```bash
./packaging/build_desktop_linux.sh
```

产出 `dist/native/MusicDock/`、`dist/MusicDock-<版本>-Linux-<arch>.tar.gz` 与同版本 `.deb`（有 `dpkg-deb` 时）。tar 包解压后运行 `./install.sh` 会把应用和图标安装到 `~/.local/share/musicdock` 并注册桌面菜单入口，`./uninstall.sh` 负责卸载且保留曲库与下载的歌曲。

`.github/workflows/build-desktop.yml` 会在 GitHub Actions 的 Windows 和 Ubuntu 运行器上分别构建并上传产物；推送 `v*` 标签时还会把产物附加到 Release。Windows 构建和安装流程已实测；Linux 已在 Ubuntu 运行器上通过测试与打包（界面运行建议在目标发行版上再验证）。macOS 的原生 AppKit/WebKit 入口继续使用 `native/build.sh` 与 `native/package.sh`。
