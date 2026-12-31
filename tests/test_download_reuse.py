"""Playback and re-queueing must work offline, even after the search cache expires."""

from pathlib import Path

import pytest
from fastapi.testclient import TestClient

from musicdock.api import create_app
from musicdock.download import DownloadManager
from musicdock.library import Library
from musicdock.models import Track


@pytest.fixture
def client(tmp_path, monkeypatch):
    # Leave new jobs queued so that no worker contacts a provider.
    async def no_workers(self):
        pass

    monkeypatch.setattr(DownloadManager, "start", no_workers)
    monkeypatch.setattr("musicdock.api.Library", lambda: Library(tmp_path / "library.db"))
    with TestClient(create_app()) as client:
        yield client


def save(library, path: Path):
    path.write_bytes(b"ID3" + bytes(97))
    return library.add(
        uid="netease:1", source="netease", source_id="1", title="Test",
        artists=["Artist"], album="", quality="320k", ext="mp3", path=path,
        size=100, duration=1, cover_url="", provider="test", lyrics=False,
    )


def test_saved_file_without_search_cache(client, tmp_path):
    library = client.app.state.library
    item = save(library, tmp_path / "saved.mp3")
    response = client.get("/api/preview/netease:1", headers={"Range": "bytes=0-2"})
    assert response.status_code == 206
    assert response.headers["content-range"] == "bytes 0-2/100"
    assert response.content == b"ID3"
    for quality in ("standard", "lossless"):
        payload = {"items": [{"uid": "netease:1"}] * 2, "quality": quality}
        result = client.post("/api/downloads", json=payload).json()
        assert result["count"] == 0 and result["jobs"] == []
        assert [track["id"] for track in result["existing"]] == [item["id"]]
        assert "path" not in result["existing"][0]
    assert client.app.state.manager.queue.empty()


def test_mixed_batch_active_cancel_and_missing_file(client, tmp_path):
    library = client.app.state.library
    path = tmp_path / "file.mp3"
    save(library, path)
    tracks = [Track(name, "1", "Test") for name in ("netease", "kuwo")]
    client.app.state.search.remember(tracks)
    payload = {"items": [{"uid": t.uid} for t in tracks] * 2 + [{"uid": "expired:2"}]}
    first = client.post("/api/downloads", json=payload).json()
    assert first["count"] == 1 and first["jobs"][0]["track"]["uid"] == "kuwo:1"
    assert first["expired"] == ["expired:2"]
    second = client.post("/api/downloads", json=payload).json()
    assert second["count"] == 0 and second["pending"] == ["kuwo:1"]
    assert client.delete("/api/downloads/" + first["jobs"][0]["id"]).is_success
    path.unlink()
    retry = client.post("/api/downloads", json=payload).json()
    assert retry["count"] == 2 and not retry["existing"]
    save(library, path)
    assert library.stats()["count"] == 1


def test_latest_available_copy(client, tmp_path):
    library = client.app.state.library
    older = save(library, tmp_path / "old.mp3")
    path = tmp_path / "new.mp3"
    newer = save(library, path)

    def ids():
        return [t["id"] for t in client.get("/api/downloaded").json()["items"]]

    assert ids() == [newer["id"]]
    path.write_bytes(b"")
    assert ids() == [older["id"]]
    path.unlink()
    assert ids() == [older["id"]]
    Path(older["path"]).unlink()
    assert ids() == []
    assert client.get("/api/preview/netease:1").status_code == 404
