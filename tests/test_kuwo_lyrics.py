import json
from types import SimpleNamespace

from musicdock.sources import kuwo


async def test_kuwo_timestamp_carries_rounded_seconds(monkeypatch):
    times = ["59.994", "59.996", "60", "119.999", "0"]
    lines = [{"time": t, "line": "example"} for t in times]

    async def fake_fetch(*args, **kwargs):
        return SimpleNamespace(text=json.dumps({"data": {"lrclist": lines}}))

    monkeypatch.setattr(kuwo, "fetch", fake_fetch)
    result = await kuwo.KuwoSource().lyrics(None, SimpleNamespace(source_id="case"))

    assert result.lrc.splitlines() == [
        "[00:59.99]example",
        "[01:00.00]example",
        "[01:00.00]example",
        "[02:00.00]example",
        "[00:00.00]example",
    ]
