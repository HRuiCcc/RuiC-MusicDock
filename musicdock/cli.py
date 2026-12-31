"""命令行入口：启动服务、终端搜索、终端下载。"""

from __future__ import annotations

import argparse
import asyncio
import http.client
import json
import os
import socket
import sys
import threading
import time
import urllib.error
import urllib.request
import webbrowser
from pathlib import Path

from . import __version__
from .config import APP_CN, APP_NAME, HOST, PORT, ensure_dirs
from .download import DownloadManager
from .http import make_client
from .library import Library
from .lyrics import LyricsService
from .search import SearchService
from .sources import DEFAULT_KEYS
from .textutils import format_duration

# 启动期时序参数：等界面就绪再去叫浏览器，别让用户看到「未发送任何数据」的白页
HEALTH_TIMEOUT = 1.0  # 单次健康检查的超时
READY_WAIT = 60.0  # 冷启动最长等多久（解包 + 杀软扫描 + 导入依赖）
READY_POLL_INTERVAL = 0.15  # 健康检查间隔
PORT_SCAN_LIMIT = 16  # 端口被占时往后找几个端口


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="musicdock", description=f"{APP_NAME}（{APP_CN}）命令行"
    )
    parser.add_argument("--version", action="version", version=f"musicdock {__version__}")
    sub = parser.add_subparsers(dest="command")

    serve = sub.add_parser("serve", help="启动 Web 服务")
    serve.add_argument("--host", default=HOST)
    serve.add_argument("--port", type=int, default=PORT)
    serve.add_argument("--no-open", action="store_true", help="不自动打开浏览器")
    serve.add_argument(
        "--log-file",
        default="",
        help="把服务日志追加写入文件（Windows 计划任务自启时用）",
    )

    search = sub.add_parser("search", help="在终端搜索")
    search.add_argument("keyword")
    search.add_argument("--sources", default=",".join(DEFAULT_KEYS))
    search.add_argument("--limit", type=int, default=8)

    download = sub.add_parser("download", help="搜索并下载第一首（或指定序号）")
    download.add_argument("keyword")
    download.add_argument("--sources", default=",".join(DEFAULT_KEYS))
    download.add_argument("--limit", type=int, default=8)
    download.add_argument("--index", type=int, default=0, help="从 0 开始的结果序号")
    download.add_argument(
        "--quality", default="lossless", choices=["lossless", "best", "standard"]
    )
    return parser


def _force_utf8_stdio() -> None:
    """输出被重定向到文件/管道时统一成 UTF-8，直接连着控制台时不动。

    Windows 控制台默认代码页是 GBK：重定向出去的中文会变成 GBK 字节，别人按 UTF-8
    打开就是乱码，所以重定向场景要强制 UTF-8。直连控制台时不用管——Python 在
    Windows 上走控制台 API 输出，代码页是 936 还是 65001 都能正确显示中文；
    只有开了 PYTHONLEGACYWINDOWSSTDIO 这类老模式才是按代码页编码的字节流，
    那时再强改 UTF-8 反而会花屏。
    """
    for stream in (sys.stdout, sys.stderr):
        if stream is None:
            continue
        if _is_interactive_console(stream):
            continue
        reconfigure = getattr(stream, "reconfigure", None)
        if callable(reconfigure):
            try:
                reconfigure(encoding="utf-8", errors="replace")
            except (ValueError, OSError):
                pass


def _is_interactive_console(stream: object) -> bool:
    """判断这个流是不是直接连着控制台。"""
    isatty = getattr(stream, "isatty", None)
    if not callable(isatty):
        return False
    try:
        return bool(isatty())
    except (ValueError, OSError):
        return False


def _redirect_output(path: str) -> None:
    """把 stdout/stderr 接到文件；pythonw 启动时本来就没有控制台。"""
    target = Path(path).expanduser()
    target.parent.mkdir(parents=True, exist_ok=True)
    stream = open(target, "a", encoding="utf-8", buffering=1)
    sys.stdout = stream
    sys.stderr = stream


def main(argv: list[str] | None = None, on_ready_timeout=None) -> int:
    _force_utf8_stdio()
    ensure_dirs()
    parser = build_parser()
    args = parser.parse_args(argv)
    if args.command in {None, "serve"}:
        return _serve(
            getattr(args, "host", HOST),
            getattr(args, "port", PORT),
            getattr(args, "no_open", False),
            getattr(args, "log_file", ""),
            on_ready_timeout=on_ready_timeout,
        )
    if args.command == "search":
        return asyncio.run(_search(args.keyword, args.sources, args.limit))
    if args.command == "download":
        return asyncio.run(
            _download(args.keyword, args.sources, args.limit, args.index, args.quality)
        )
    parser.print_help()
    return 1


def _display_host(host: str) -> str:
    """把监听地址换成浏览器能打开的地址。"""
    return "127.0.0.1" if host in {"", "0.0.0.0", "::", "[::]"} else host


def _base_url(host: str, port: int) -> str:
    return f"http://{_display_host(host)}:{port}"


def _probe_health(url: str, timeout: float = HEALTH_TIMEOUT) -> dict | None:
    """问一下 /api/health；连不上、超时、返回的不是 MusicDock 都算「没有实例」。"""
    try:
        with urllib.request.urlopen(f"{url}/api/health", timeout=timeout) as response:
            if response.status != 200:
                return None
            payload = json.loads(response.read().decode("utf-8", "replace"))
            return payload if isinstance(payload, dict) else None
    except (urllib.error.URLError, http.client.HTTPException, OSError, ValueError):
        return None


def _listening(host: str, port: int, timeout: float = 0.3) -> bool:
    """端口上是否已经有人在监听（不看它是否健康）。"""
    try:
        with socket.create_connection((_display_host(host), port), timeout=timeout):
            return True
    except OSError:
        return False


def _next_free_port(host: str, port: int, limit: int = PORT_SCAN_LIMIT) -> int | None:
    """往后找一个没人监听的端口；找不到返回 None。"""
    for candidate in range(port + 1, port + 1 + limit):
        if not _listening(host, candidate):
            return candidate
    return None


def _open_when_ready(url: str, on_timeout=None, wait: float = READY_WAIT) -> None:
    """等界面真的能打开，再去叫浏览器。

    以前是「起服务后固定 1.2 秒开浏览器」，但安装包里的 exe 冷启动要 2～4 秒
    （PyInstaller 解包 + 杀毒软件扫描 + 导入 FastAPI），浏览器会在服务还没开始
    监听时就去连 127.0.0.1，看到的是「未发送任何数据」的白页。改成轮询健康检查：
    服务回 200 才开浏览器。
    """
    deadline = time.monotonic() + wait
    while time.monotonic() < deadline:
        if _probe_health(url):
            webbrowser.open(url)
            return
        time.sleep(READY_POLL_INTERVAL)
    message = f"{APP_NAME} 已启动，但 {wait:.0f} 秒内界面仍未响应：{url}"
    print(message)
    if on_timeout is not None:
        try:
            on_timeout(url, message)
        except Exception:  # 回调只负责提示，不能把服务带崩
            pass


def _serve(
    host: str,
    port: int,
    no_open: bool,
    log_file: str = "",
    on_ready_timeout=None,
) -> int:
    if log_file:
        _redirect_output(log_file)
    elif sys.stdout is None:  # pythonw 启动：没有控制台，日志丢到空设备
        _redirect_output(os.devnull)

    import uvicorn

    url = _base_url(host, port)
    running = _probe_health(url)
    if running and str(running.get("app") or "") == APP_NAME:
        # 已经是常驻服务：不重复起进程，只把界面打开
        print(f"{APP_NAME} 已经在运行：{url}")
        if not no_open:
            webbrowser.open(url)
        return 0

    if _listening(host, port):
        fallback = _next_free_port(host, port)
        if fallback is None:
            print(
                f"端口 {port} 被别的程序占用，最近 {PORT_SCAN_LIMIT} 个端口也不可用。"
                f"请关掉占用 {port} 的程序，或用 MUSICDOCK_PORT 指定其他端口。"
            )
            return 3
        print(f"端口 {port} 被别的程序占用，改用 {fallback}。")
        port = fallback
        url = _base_url(host, port)

    print(f"{APP_NAME} · {APP_CN}  v{__version__}")
    print(f"服务地址：{url}")
    if log_file:
        print(f"日志文件：{Path(log_file).expanduser()}")
    if not no_open:
        threading.Thread(
            target=_open_when_ready, args=(url, on_ready_timeout), daemon=True
        ).start()
    try:
        uvicorn.run("musicdock.api:app", host=host, port=port, log_level="info")
    except KeyboardInterrupt:
        print("\n已停止。")
    except (OSError, SystemExit) as exc:
        # 端口在检查完之后被抢走、或者应用启动失败，都会走到这里
        print(f"启动失败：{type(exc).__name__}: {exc}")
        return 1
    return 0


async def _search(keyword: str, sources: str, limit: int) -> int:
    keys = [item.strip() for item in sources.split(",") if item.strip()]
    service = SearchService()
    async with make_client() as client:
        payload = await service.search_all(client, keyword, keys, limit)
    rows: list[dict] = []
    for result in payload["results"].values():
        rows.extend(result["tracks"])
    if not rows:
        print("没有找到结果。")
        return 2
    print(f"\n搜索「{keyword}」，共 {len(rows)} 条：\n")
    header = f"{'#':>3}  {'音源':<10} {'标题':<32} {'歌手':<18} {'时长':>6} {'音质':<6}"
    print(header)
    print("-" * 92)
    for index, track in enumerate(rows):
        title = _ellipsis(track["title"], 30)
        artists = _ellipsis(track["artist_text"], 16)
        print(
            f"{index:>3}  {track['source']:<10} {title:<32} {artists:<18} "
            f"{format_duration(track['duration']):>6} {track['max_quality_label']:<6}"
        )
    print()
    return 0


async def _download(
    keyword: str, sources: str, limit: int, index: int, quality: str
) -> int:
    keys = [item.strip() for item in sources.split(",") if item.strip()]
    library = Library()
    search_service = SearchService()
    manager = DownloadManager(
        library=library,
        search=search_service,
        lyrics=LyricsService(),
        concurrency=int(library.settings().get("concurrency", "2") or 2),
    )
    await manager.start()
    try:
        async with make_client() as client:
            payload = await search_service.search_all(client, keyword, keys, limit)
        tracks = []
        for result in payload["results"].values():
            for item in result["tracks"]:
                track = search_service.get(item["uid"])
                if track:
                    tracks.append(track)
        if not tracks:
            print("没有找到结果。")
            return 2
        if index < 0 or index >= len(tracks):
            print(f"序号超出范围（0-{len(tracks) - 1}）。")
            return 2
        track = tracks[index]
        print(f"准备下载：{track.artist_text} - {track.title}（{track.max_quality_label}）")
        jobs = manager.enqueue([track], quality)
        if not jobs:
            print("已下载或已在下载队列，跳过重复任务。")
            return 0
        job_id = jobs[0]["id"]
        last_line = ""
        while True:
            job = manager.jobs.get(job_id)
            if not job:
                break
            if job.status in {"done", "failed", "canceled"}:
                break
            if job.status == "downloading":
                total = job.bytes_total or 0
                percent = (job.bytes_done / total * 100) if total else 0
                line = (
                    f"\r下载中 {percent:5.1f}%  "
                    f"{job.bytes_done / 1024 / 1024:6.1f}MB  "
                    f"{job.speed / 1024 / 1024:5.1f}MB/s"
                )
            else:
                line = f"\r{job.status}…"
            if line != last_line:
                print(line, end="", flush=True)
                last_line = line
            await asyncio.sleep(0.4)
        print()
        job = manager.jobs.get(job_id)
        if not job:
            print("任务丢失。")
            return 1
        if job.status == "done":
            print(f"完成：{job.path}（{job.quality_label}）")
            if job.note:
                print(f"提示：{job.note}")
            return 0
        print(f"失败：{job.error}")
        return 1
    finally:
        await manager.stop()


def _ellipsis(text: str, width: int) -> str:
    text = text or ""
    return text if len(text) <= width else text[: width - 1] + "…"


if __name__ == "__main__":
    sys.exit(main())
