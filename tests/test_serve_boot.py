"""启动时序的回归测试（对应 issue #3：双击后浏览器抢跑，看到「未发送任何数据」）。

三条不变量：
1. 浏览器只在 /api/health 真的回 200 之后才打开；
2. 已经有一个实例在跑时，不起第二个进程，直接把界面打开；
3. 端口被别的程序占用时，自动换一个端口，而不是让用户对着白页发呆。
"""

from __future__ import annotations

import http.server
import json
import os
import socket
import subprocess
import sys
import threading
import time

from musicdock import cli


def _free_port() -> int:
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as probe:
        probe.bind(("127.0.0.1", 0))
        return int(probe.getsockname()[1])


def _wait_health(port: int, timeout: float = 30.0) -> dict | None:
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        payload = cli._probe_health(cli._base_url("127.0.0.1", port), timeout=0.5)
        if payload:
            return payload
        time.sleep(0.1)
    return None


def _wait_opened(opened: list[str], timeout: float = 10.0) -> list[str]:
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline and not opened:
        time.sleep(0.05)
    return opened


class _HealthHandler(http.server.BaseHTTPRequestHandler):
    """假的 MusicDock：只回 /api/health，够测启动时序。"""

    def do_GET(self):  # noqa: N802 - BaseHTTPRequestHandler 的命名约定
        if self.path != "/api/health":
            self.send_error(404)
            return
        body = json.dumps({"app": "MusicDock", "version": "test"}).encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *args):  # 别往测试输出里塞访问日志
        pass


def test_probe_health_returns_none_when_nothing_listens():
    port = _free_port()
    assert cli._probe_health(cli._base_url("127.0.0.1", port), timeout=0.3) is None


def test_next_free_port_skips_a_listening_port():
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as busy:
        busy.bind(("127.0.0.1", 0))
        busy.listen(8)
        port = int(busy.getsockname()[1])
        assert cli._listening("127.0.0.1", port)
        fallback = cli._next_free_port("127.0.0.1", port, limit=4)
        assert fallback is not None and fallback != port
        assert not cli._listening("127.0.0.1", fallback)


def test_open_when_ready_waits_for_health(monkeypatch):
    """服务先冷 0.6 秒才就绪：浏览器必须等它，不能到点就抢跑。"""
    opened: list[str] = []
    monkeypatch.setattr(cli.webbrowser, "open", lambda url: opened.append(url))
    started = time.monotonic()

    def slow_health(url, timeout=cli.HEALTH_TIMEOUT):
        if time.monotonic() - started < 0.6:
            return None
        return {"app": "MusicDock"}

    monkeypatch.setattr(cli, "_probe_health", slow_health)
    monkeypatch.setattr(cli, "READY_POLL_INTERVAL", 0.05)

    cli._open_when_ready("http://127.0.0.1:8765", wait=10)

    assert opened == ["http://127.0.0.1:8765"]
    assert time.monotonic() - started >= 0.5


def test_open_when_ready_reports_timeout(monkeypatch):
    opened: list[str] = []
    seen: list[str] = []
    monkeypatch.setattr(cli.webbrowser, "open", lambda url: opened.append(url))
    monkeypatch.setattr(cli, "_probe_health", lambda url, timeout=cli.HEALTH_TIMEOUT: None)
    monkeypatch.setattr(cli, "READY_POLL_INTERVAL", 0.02)

    cli._open_when_ready(
        "http://127.0.0.1:8765",
        on_timeout=lambda url, message: seen.append(message),
        wait=0.4,
    )

    assert opened == []
    assert seen and "127.0.0.1:8765" in seen[0]


def test_serve_reuses_running_instance(monkeypatch, tmp_path):
    """已有实例：直接开界面、返回 0，不再起第二个进程。"""
    port = _free_port()
    env = {
        **os.environ,
        "MUSICDOCK_HOME": str(tmp_path / "home"),
        "MUSICDOCK_MUSIC_DIR": str(tmp_path / "music"),
    }
    process = subprocess.Popen(
        [
            sys.executable,
            "-m",
            "musicdock",
            "serve",
            "--host",
            "127.0.0.1",
            "--port",
            str(port),
            "--no-open",
        ],
        env=env,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    )
    try:
        assert _wait_health(port) is not None, "子进程没能把服务起起来"
        opened: list[str] = []
        monkeypatch.setattr(cli.webbrowser, "open", lambda url: opened.append(url))

        assert cli._serve("127.0.0.1", port, no_open=False) == 0
        assert opened == [cli._base_url("127.0.0.1", port)]
    finally:
        process.terminate()
        try:
            process.wait(timeout=15)
        except subprocess.TimeoutExpired:
            process.kill()


def test_serve_moves_to_free_port_when_port_taken(monkeypatch, tmp_path, capsys):
    """端口被别的程序占着：换端口启动，并且照样只在就绪后才开浏览器。"""
    monkeypatch.setenv("MUSICDOCK_HOME", str(tmp_path / "home"))
    monkeypatch.setenv("MUSICDOCK_MUSIC_DIR", str(tmp_path / "music"))

    def fake_uvicorn_run(app_path, host, port, log_level="info"):
        server = http.server.ThreadingHTTPServer((host, port), _HealthHandler)
        threading.Thread(target=server.serve_forever, daemon=True).start()

    monkeypatch.setattr("uvicorn.run", fake_uvicorn_run)
    opened: list[str] = []
    monkeypatch.setattr(cli.webbrowser, "open", lambda url: opened.append(url))

    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as busy:
        busy.bind(("127.0.0.1", 0))
        busy.listen(8)
        port = int(busy.getsockname()[1])

        assert cli._serve("127.0.0.1", port, no_open=False) == 0

    assert _wait_opened(opened), "端口被占时浏览器没被打开"
    fallback_port = int(opened[0].rsplit(":", 1)[1])
    assert fallback_port != port
    assert f"改用 {fallback_port}" in capsys.readouterr().out
