# 音乐坞 MusicDock 2.1.1 移动端测试版

基于 [HRuiCcc/RuiC-MusicDock 的 main 分支 8d96ec7](https://github.com/HRuiCcc/RuiC-MusicDock/commit/8d96ec794bc572bf80e8efccb98e344bb28c8be0) 开发。上游最近的桌面发行版为 [v2.1.0](https://github.com/HRuiCcc/RuiC-MusicDock/releases/tag/v2.1.0)。移动端在独立分支 `mobile/lightweight` 开发，未向上游发布。

| 平台 | 最低版本 | 技术方案 | 验证状态 |
|---|---|---|---|
| Android | 8.0 / API 26 | Java、MediaPlayer、MediaSession、OpenGL ES | 已构建并安装到 Android 15 模拟器 |
| iPhone | iOS 16 | SwiftUI、AVPlayer、MediaPlayer、GLKit | Swift 核心测试、完整源码语法、工程结构检查通过。尚未在 Xcode 编译、运行或签名 |

两个应用都直接连接音源，独立运行。播放与搜索使用原生界面，仅在站内登录或清理会话时使用系统网页组件。没有打包 Python、浏览器内核、第三方播放器或字体。应用无麦克风、通讯录或全盘存储权限。静态界面不会持续重绘液态球。播放页可见、播放中并开启动态效果时，球体最多每秒刷新 20 次。画面使用上游 `web/liquid.js` 中的着色器，边缘适配竖屏，按时间变化，未使用麦克风或音频频谱驱动。

## 登录与保存

进入「设置 → 账号与登录」，选择网易云音乐、QQ 音乐、酷我音乐、酷狗音乐或 5sing 音乐。

- 选择「在音乐坞内登录 / 查看」打开平台的 HTTPS 官网。点底部「官网登录」尝试打开平台的登录窗口，网站改版时也可以直接点网页里的登录按钮。网页采用桌面布局，可双指缩放。扫码、短信或其他验证方式以平台页面为准。
- 登录成功后等待网页显示个人账号，再点「完成」。安卓由 WebView 保存平台允许持久化的 Cookie 并在退出页面时写盘，iOS 由 WKWebView 默认持久化网站数据存储管理。平台决定登录有效期，临时会话可能需要再次登录。
- 音乐坞检查官网页头可见的账号或登录控件，记录上一次识别到的登录时间。进入官网会重新检查。若平台更改页面或限制内置网页，登录状态以官网显示为准。不会提取密码、读取登录表单或把网页 Cookie 交给搜索和下载模块。
- 选择「打开官方 App 或浏览器」，安卓优先尝试对应应用的入口，iPhone 优先尝试通用链接。不可用时交给系统浏览器。外部的登录状态由对应应用管理。切回音乐坞不会自动取得账号权限。
- 要退出单个平台，在其官网操作退出。「清除站内登录」清除五个平台共用网页存储中的站点数据及登录记录，不影响外部 App、浏览器、独立授权或本地音乐。官网可能共用单点登录服务，账号切换时请核对当前用户。

此包没有五个平台颁发的应用注册信息。「授权音乐坞」仅对已配置、支持授权码与 PKCE 的平台显示。技术说明见 [授权配置与验证](AUTH.md)。

## 手机上怎么用

- 在「正在播放」点播放试听《潮汐来信》。为了减小安装包，只附项目的缩略封面和歌词。音频在播放或下载时从固定提交的 GitHub raw 地址获取。网络不通时可直接导入本地歌曲。
- 在「搜索」输入歌名或歌手。默认开启 8 个音源，互联网档案馆可另行开启。每次最多 4 个音源并发，结果按返回顺序出现。点「全部 ▾」按来源筛选。切换音质后重新搜索，直链型音源会在搜索时选取音质。无损优先取决于平台提供的文件、网络和系统支持的格式。
- 点右上角的加号列表图标，粘贴网易云、酷我、QQ 音乐的公开歌单完整链接。每次最多显示 300 首。歌单、搜索、试听与下载仍使用公开接口，未接入私有歌单、会员权限或第三方无损镜像。
- 点曲目试听，点歌词跳转。点液态球查看整份同步歌词。播放面板支持上一首、下一首、列表循环、单曲循环、随机播放、后台播放和系统媒体键。设置里可以关闭动画。
- 点下载箭头或「多选」批量保存。下载队列最多同时处理 2 首，可取消和重试。任务在应用进程内执行，系统回收进程或强退会中断未完成任务，批量下载时请保持应用在前台。只保存已获授权的内容。
- 在「曲库」点「导入音频」，可以多选，同时选同名 UTF-8 LRC 文件。音频会复制到应用私有空间。应用读取本地标签，按平台返回情况另存封面和歌词，不改写音频文件的标签。点击曲目右侧「…」导出或删除。卸载、清除数据前请先导出，手机和电脑曲库相互独立。

## 构建 Android

在 Windows PowerShell 7 安装 JDK 17、Android Platform 35 和 Build Tools 35.0.0 后，设置 `JAVA_HOME` 与 `ANDROID_HOME`。也可传入 `-Jdk`、`-Platform` 和 `-Tools` 三个目录。本次开发机可直接复用本地工具缓存。进入 mobile 目录运行

```powershell
./android/build.ps1
```

脚本用 AAPT2、javac、D8 和 zipalign 生成 `android/build/unsigned.apk`，用本机 Android 调试证书签出 `MusicDock-2.1.1-Android-test.apk` 并执行 apksigner 验签。无需 Gradle 下载依赖。测试签名仅适合试用。对外发行时请用自有发布证书，签名不一致时无法覆盖更新。另有 Android Studio 入口 `android/settings.gradle`，建议 Gradle 8.9 和 JDK 17。本次测试走 PowerShell 构建路径。

## 构建 iPhone

保留 `ios` 和 `shared` 的相对位置。Mac 上用 Xcode 16 或更高版本打开 `ios/MusicDock.xcodeproj`，选择 MusicDock scheme 和 iPhone 模拟器后运行。装到真机时，在 Signing & Capabilities 选择自己的开发团队，必要时换为可用的 Bundle ID。IPA 需要 Apple 签名和配置文件，模拟器产物不能直接安装在 iPhone 上。

```sh
bash ios/build.sh
```

此命令在 Mac 上执行核心测试并构建未签名的 iOS 模拟器应用，输出到 `ios/build/MusicDock-iOS-simulator.zip`。仓库根目录还提供手动 workflow `.github/workflows/build-mobile.yml`。只有推到有权限的仓库并手动触发后才会运行。

## 隐私、体积及测试

未引入广告或统计 SDK。搜索词直接发给已选的音源。5sing 的两个公开接口仅支持本次验证可用的 HTTP 访问，查询内容可能明文传输，可在设置中关闭。其余音源使用 HTTPS。页面展示的搜索条数与试听、下载可用性并不等同。手机端只展示有时间标记的歌词，未覆盖桌面端的跨源回填、音频标签写入和全部编解码器。

- `tests/TrackTest.java` 与 Android 源码一起经 D8 编译，在模拟器 ART 环境运行。覆盖网易云、酷我、ccMixter 格式解析、LRC 重复时间戳与偏移、序列化及非法地址。
- `tests/CoreTests.swift`、`ios/Sources.swift` 和 `ios/Account.swift` 组成独立测试程序。验证音质选择、曲目去重、歌单链接、歌词和地址处理。还测试了平台白名单、授权回调、取消、超时及令牌响应。使用 Windows Swift 6.1.2 运行，未覆盖 Apple 专有框架和 CryptoKit 分支。
- 安装开发用的 openstep-parser 2.0.3 后，运行 `python tests/check_project.py` 可检查 Xcode 目标、文件引用、图标、Info.plist 和网络配置。
- 共享资源来自同一仓库的 `web/liquid.js`、`web/tide.svg`、`web/tide.lrc` 和 `assets/logo.svg`，许可见根目录 LICENSE。
