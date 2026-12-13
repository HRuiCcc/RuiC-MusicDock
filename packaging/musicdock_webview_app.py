"""Windows 桌面窗口原型：FastAPI 本地服务 + WebView2（不启动系统浏览器）。"""

from __future__ import annotations

import ctypes
import sys
import threading
import time
from pathlib import Path

APP_TITLE = "MusicDock 音乐坞"


def _message_box(message: str, error: bool = True) -> None:
    if sys.platform.startswith("win"):
        ctypes.windll.user32.MessageBoxW(
            None, message, APP_TITLE, 0x10 if error else 0x40
        )
    else:
        print(message, file=sys.stderr)


def _start_server():
    """在后台线程启动 Uvicorn，返回服务对象、线程和本地 URL。"""
    from musicdock.cli import (
        PORT_SCAN_LIMIT,
        READY_WAIT,
        READY_POLL_INTERVAL,
        _base_url,
        _listening,
        _next_free_port,
        _probe_health,
    )
    from musicdock.config import APP_NAME, HOST, PORT

    url = _base_url(HOST, PORT)
    existing = _probe_health(url)
    if existing and str(existing.get("app") or "") == APP_NAME:
        return None, None, url

    port = PORT
    if _listening(HOST, port):
        fallback = _next_free_port(HOST, port, PORT_SCAN_LIMIT)
        if fallback is None:
            raise RuntimeError(
                f"端口 {PORT} 已被占用，后续 {PORT_SCAN_LIMIT} 个端口也不可用。"
            )
        port = fallback
        url = _base_url(HOST, port)

    import uvicorn

    config = uvicorn.Config(
        "musicdock.api:app", host=HOST, port=port, log_level="warning"
    )
    server = uvicorn.Server(config)
    thread = threading.Thread(
        target=server.run, name="MusicDock-API", daemon=True
    )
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


def main() -> int:
    try:
        from musicdock.config import ensure_dirs

        ensure_dirs()
        server, server_thread, url = _start_server()

        try:
            import webview
        except Exception as exc:
            raise RuntimeError(
                "Unable to load pywebview. Check that WebView2 Runtime is installed, "
                f"then reinstall the application.\n\n{type(exc).__name__}: {exc}"
            ) from exc

        window = webview.create_window(
            APP_TITLE,
            url,
            width=1280,
            height=820,
            min_size=(900, 620),
            background_color="#101411",
        )

        if server is not None:
            def stop_server() -> None:
                server.should_exit = True

            window.events.closed += stop_server

        webview.start(gui="edgechromium", debug=False)
        return 0
    except Exception as exc:
        _message_box(
            f"桌面窗口启动失败：{type(exc).__name__}: {exc}\n\n"
            "如果提示缺少 WebView2，请安装 Microsoft Edge WebView2 Runtime。"
        )
        return 1
    finally:
        if "server" in locals() and server is not None:
            server.should_exit = True
        if "server_thread" in locals() and server_thread is not None:
            server_thread.join(timeout=5)


if __name__ == "__main__":
    raise SystemExit(main())
