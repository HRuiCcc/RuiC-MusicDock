"""MusicDock 桌面版入口（安装包里双击的那个 exe）。

双击后由 CLI 决定：已经有一个实例在跑，就只把浏览器叫到前面；否则起服务，等
/api/health 真的回 200 再打开浏览器（冷启动要几秒，抢跑会看到「未发送任何数据」
的白页）。打包成窗口程序（没有控制台），所以日志一律写到 $MUSICDOCK_HOME
（默认 ~/.musicdock）下的 musicdock.log，启动异常用系统消息框报出来，而不是闪一下
就没了。
"""

from __future__ import annotations

import ctypes
import sys
from pathlib import Path

APP_NAME = "MusicDock"


def _message_box(message: str, title: str = APP_NAME, error: bool = False) -> None:
    if not sys.platform.startswith("win"):
        print(message, file=sys.stderr)
        return
    flags = 0x10 if error else 0x40  # MB_ICONERROR / MB_ICONINFORMATION
    try:
        ctypes.windll.user32.MessageBoxW(None, message, title, flags)
    except Exception:
        print(message, file=sys.stderr)


def _log_tail(path: Path, lines: int = 12) -> str:
    """取日志最后几行，弹窗里直接能看出为什么起不来。"""
    try:
        text = path.read_text(encoding="utf-8", errors="replace")
    except OSError:
        return ""
    tail = [line for line in text.splitlines() if line.strip()][-lines:]
    return "\n".join(tail)


def main() -> int:
    try:
        from musicdock.config import HOME_DIR
    except Exception as exc:  # 连配置都导入不了，只能兜底弹窗
        _message_box(f"{APP_NAME} 启动失败：{type(exc).__name__}: {exc}", error=True)
        return 1

    log_path = Path(HOME_DIR) / "musicdock.log"
    try:
        log_path.parent.mkdir(parents=True, exist_ok=True)
        from musicdock.cli import main as cli_main

        code = cli_main(
            ["serve", "--log-file", str(log_path)],
            on_ready_timeout=lambda url, message: _message_box(
                f"{message}\n\n详细日志：{log_path}\n\n{_log_tail(log_path)}",
                error=True,
            ),
        )
    except Exception as exc:  # 打包后没有控制台，异常必须弹窗
        _message_box(
            f"{APP_NAME} 启动失败：{type(exc).__name__}: {exc}\n\n"
            f"详细日志：{log_path}\n\n{_log_tail(log_path)}",
            error=True,
        )
        return 1

    if code not in (0, None):
        _message_box(
            f"{APP_NAME} 没能启动（退出码 {code}）。\n\n"
            f"详细日志：{log_path}\n\n{_log_tail(log_path)}",
            error=True,
        )
    return int(code or 0)


if __name__ == "__main__":
    raise SystemExit(main())
