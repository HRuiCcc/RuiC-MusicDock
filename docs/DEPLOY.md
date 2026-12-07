# 部署说明

## 1. MusicDock（本项目）

### 依赖

- macOS / Linux
- Python 3.11+
- 无需 ffmpeg、Node.js、数据库服务

### 本机现状

```text
项目目录：~/Desktop/deepseek/RuiC-MusicDock
虚拟环境：~/.venvs/musicdock
数据库：~/.musicdock/library.db
下载目录：~/Music/MusicDock
地址：http://127.0.0.1:8765
```

### 首次安装

```bash
cd ~/Desktop/deepseek/RuiC-MusicDock
python3.12 -m venv .venv
source .venv/bin/activate
pip install -e ".[dev]"
```

或者直接运行 `./scripts/setup.sh`。

### 启动

```bash
./scripts/start.sh
# 或者
~/.venvs/musicdock/bin/python -m musicdock serve
```

默认会自动打开浏览器。只想在终端里跑：

```bash
musicdock serve --no-open
```

### 注册登录自启（macOS）

```bash
./scripts/install_launchd.sh
```

脚本会生成 `~/Library/LaunchAgents/com.ruic.musicdock.plist` 并 bootstrap。
日志：`~/.musicdock/musicdock.log`。

查看状态：

```bash
launchctl print gui/$(id -u)/com.ruic.musicdock | head -30
curl -s http://127.0.0.1:8765/api/health
```

取消：

```bash
./scripts/uninstall_launchd.sh
```

### 修改端口 / 下载目录

临时：

```bash
MUSICDOCK_PORT=9000 musicdock serve
MUSICDOCK_MUSIC_DIR="$HOME/Music/Another" musicdock serve
```

持久：改 `scripts/install_launchd.sh` 生成的 plist，或在设置页改下载目录。

### 升级

```bash
cd ~/Desktop/deepseek/RuiC-MusicDock
source .venv/bin/activate
pip install -e .
launchctl kickstart -k gui/$(id -u)/com.ruic.musicdock
```

### 注意

- 服务只监听 `127.0.0.1`，没有鉴权，不要做公网端口映射。
- 公开聚合镜像可能限流；503 时程序会退避并回落到官方接口。
- 如果系统代理环境变量包含 `NO_PROXY=[::1]`，httpx 0.29 会解析失败；代码里已在启动时归一化。

## 2. 验收清单

```bash
curl -s http://127.0.0.1:8765/api/health
curl -s 'http://127.0.0.1:8765/api/search?q=晴天&sources=netease&limit=2'
curl -s -r 0-1023 http://127.0.0.1:8765/api/library/1/stream -o /tmp/test.bin
```

- 首页：搜索框、音源状态、动态背景正常。
- 搜索：至少网易云、酷我、5sing 返回结果。
- 下载：无损曲目落到 `~/Music/MusicDock`，标签与封面写入。
- 曲库：播放、定位、删除正常。
- 歌单：网易云/酷我链接可解析出曲目。
