"""Windows 桌面入口：FastAPI + WebView2，支持最小化到系统托盘。"""
from __future__ import annotations
import ctypes
import sys
import threading
import time
from pathlib import Path

APP_TITLE = "MusicDock 音乐坞"

def _message_box(message: str, error: bool = True) -> None:
    if sys.platform.startswith("win"):
        ctypes.windll.user32.MessageBoxW(None, message, APP_TITLE, 0x10 if error else 0x40)
    else:
        print(message, file=sys.stderr)

def _start_server():
    from musicdock.cli import (
        PORT_SCAN_LIMIT, READY_WAIT, READY_POLL_INTERVAL,
        _base_url, _listening, _next_free_port, _probe_health,
    )
    from musicdock.config import APP_NAME, HOST, PORT
    url = _base_url(HOST, PORT)
    existing = _probe_health(url)
    if existing and str(existing.get("app") or "") == APP_NAME:
        return None, None, url
    port = PORT
    if _listening(HOST, port):
        port = _next_free_port(HOST, port, PORT_SCAN_LIMIT)
        if port is None:
            raise RuntimeError(f"端口 {PORT} 已被占用，后续 {PORT_SCAN_LIMIT} 个端口也不可用。")
        url = _base_url(HOST, port)
    import uvicorn
    server = uvicorn.Server(uvicorn.Config(
        "musicdock.api:app", host=HOST, port=port, log_level="warning",
        # PyInstaller frozen builds may fail to resolve Uvicorn's default
        # formatter configuration. The desktop app does not need that setup.
        log_config=None,
    ))
    thread = threading.Thread(target=server.run, name="MusicDock-API", daemon=True)
    thread.start()
    deadline = time.monotonic() + READY_WAIT
    while time.monotonic() < deadline:
        if _probe_health(url):
            return server, thread, url
        if not thread.is_alive():
            raise RuntimeError("本地服务线程提前退出，请检查 ~/.musicdock/musicdock.log。")
        time.sleep(READY_POLL_INTERVAL)
    server.should_exit = True
    raise TimeoutError(f"等待本地服务就绪超时：{url}")

def _start_tray(window, request_exit):
    import pystray
    from PIL import Image
    base = Path(getattr(sys, "_MEIPASS", Path(__file__).resolve().parent))
    image = Image.open(base / "assets" / "musicdock.ico").convert("RGBA")
    def show_app(icon, item):
        window.show()
        window.restore()
        window.bring_to_front()
    def quit_app(icon, item):
        request_exit()
        icon.stop()
    tray = pystray.Icon(
        "MusicDock", image, "音乐坞",
        menu=pystray.Menu(
            pystray.MenuItem("打开音乐坞", show_app, default=True),
            pystray.Menu.SEPARATOR,
            pystray.MenuItem("退出音乐坞", quit_app),
        ),
    )
    tray.run_detached()
    return tray

def main() -> int:
    server = server_thread = tray = window = None
    exit_requested = threading.Event()
    try:
        from musicdock.config import ensure_dirs
        ensure_dirs()
        server, server_thread, url = _start_server()
        try:
            import webview
        except Exception as exc:
            raise RuntimeError(
                "无法导入 pywebview Python 模块。请检查程序打包是否完整，"
                "以及 pywebview 依赖是否正确安装。\n\n"
                f"{type(exc).__name__}: {exc}"
            ) from exc
        window = webview.create_window(
            APP_TITLE, url, width=1280, height=820, min_size=(900, 620),
            background_color="#101411",
        )
        def request_exit():
            exit_requested.set()
            if server is not None:
                server.should_exit = True
            if window is not None:
                window.destroy()
        def on_closing():
            if exit_requested.is_set():
                return None
            window.hide()
            return False
        window.events.closing += on_closing
        tray = _start_tray(window, request_exit)
        webview.start(gui="edgechromium", debug=False)
        return 0
    except Exception as exc:
        _message_box(
            f"桌面窗口启动失败：{type(exc).__name__}: {exc}\n\n"
            "请根据上面的具体错误信息检查启动环境或程序文件。"
        )
        return 1
    finally:
        if server is not None:
            server.should_exit = True
        if tray is not None:
            try:
                tray.stop()
            except Exception:
                pass
        if server_thread is not None:
            server_thread.join(timeout=5)

if __name__ == "__main__":
    raise SystemExit(main())