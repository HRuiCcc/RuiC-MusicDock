# 音乐坞移动版账号接入

## 本地登录

「打开官方 App 或浏览器」仅将用户交给平台。Android 用已知包名打开对应平台，未安装则使用 HTTPS 链接。iPhone 尝试 [Universal Links](https://developer.apple.com/documentation/uikit/uiapplication/openexternalurloptionskey/universallinksonly)，由系统与平台的关联配置决定是否打开 App。外部登录不产生音乐坞的访问令牌。

「在音乐坞内登录 / 查看」沿用桌面版打开平台官网的方式。入口依据仓库 `native/sites.json`，只允许指定 HTTPS 域名用于主页面。共享资源 `shared/account-ui.js` 只根据顶栏可见控件返回已登录、出现登录入口或无法判断这三种结果。只有用户点「官网登录」才尝试点击官网的登录入口。没有注入账号凭据、自动同意协议或把网页 Cookie 复制到音乐接口的逻辑。

Android 使用系统 [CookieManager](https://developer.android.com/reference/android/webkit/CookieManager) 管理站内会话，iPhone 使用 [WKWebsiteDataStore](https://developer.apple.com/documentation/webkit/wkwebsitedatastore/default())。普通偏好设置保存用于显示的上次识别时间。时间记录不能证明会话仍有效，也不作为任何 API 的授权依据。登录时使用系统为应用提供的同一个网站数据存储，同域名和共用登录服务可能共享登录状态。网站改版、限制嵌入页面、过期或用户在其他设备退出后，均可能需要重新登录。

## 平台正式授权

本版本没有任何第三方的 Client ID 或虚构的授权地址。代码支持 [原生 App 授权码流程及 PKCE](https://www.rfc-editor.org/rfc/rfc8252.html)，需逐个平台确认能否使用相应协议。若平台只支持专用 SDK、服务端密钥、不同回调类型或单独的合作接口，需按实际协议接入。

在平台完成原生应用注册后，为 `mobile/shared/accounts.json` 对应条目增加 `android` 或 `ios` 对象。两端允许使用不同注册信息。该文件会随安装包发布，只放公开信息。

| 字段 | 内容 |
|---|---|
| clientID | 平台分配给该端的公开客户端标识 |
| authorize | 已审核的 HTTPS 授权端点，不含查询参数或片段 |
| token | 已审核的 HTTPS 令牌端点，不跟随重定向 |
| scope | 平台明确允许的权限，空格分隔，可省略 |

两个端点的主机需通过应用内的域名白名单。增加域名前先核实平台的官方文档。当前回调为 `com.ruic.musicdock://oauth/<平台 id>`，例如网易云条目对应 `com.ruic.musicdock://oauth/netease`。注册时需要与平台登记地址完全一致。不要把客户端密钥、Cookie、用户密码或长期令牌打进应用。

授权请求只使用外部应用或浏览器，含随机 state 和 S256 质询。回调核对平台、路径、随机值、重复参数和十分钟有效期，请求在换取令牌前消耗。当前接收带有效期的 Bearer 授权，最长一年，到期后提示重新授权。未实现自动续签。用户可移除本机保存的令牌，服务端撤销需遵循平台说明。

安卓用 [Android Keystore](https://developer.android.com/privacy-and-security/keystore) 中的密钥和 AES-GCM 保护授权数据，iPhone 使用 [Keychain](https://developer.apple.com/documentation/security/storing-keys-in-the-keychain) 的本机解锁可访问条目。未把令牌接到私有歌单、会员播放或下载接口。

## 复测

- 使用 Node.js 运行 `node mobile/tests/account-ui.test.js` 检查五套模拟页头、手动触发、未知页面和错误域名。
- 在 Windows PowerShell 7 中为独立测试模拟器运行 `./mobile/tests/test-accounts.ps1 -Serial emulator-5582 -Adb adb`，按实际情况指定序列号和 adb 路径。构建依赖与 Android 主包相同。脚本只安装独立测试包 `com.ruic.musicdock.sessiontest`，没有联网权限，使用保留测试域名和模拟授权数据。依次执行写入、结束进程、恢复及清除、再次结束进程、检查清除结果。这也会运行 Java 核心测试。
- 在 Mac 上运行 `bash mobile/ios/build.sh`，包含 Swift 核心测试和 iOS 模拟器构建。Windows 本地运行的 Swift 测试只覆盖 Foundation 兼容代码。
- 在实际平台注册完成后，需用专用测试账号分别验证同意、取消、过期、重启、退出和重新授权。模拟登录与真实授权回调应分别记录。
