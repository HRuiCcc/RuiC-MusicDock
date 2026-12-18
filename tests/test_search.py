"""聚合搜索重排序：模糊查询（错别字/字序/部分记忆）也要把接近的曲目排前面。"""

from musicdock.models import Track
from musicdock.search import _fuzzy_similarity, _rerank


def _track(source_id: str, title: str, artists: list[str] | None = None) -> Track:
    return Track(
        source="test",
        source_id=source_id,
        title=title,
        artists=artists or ["未知艺术家"],
    )


def test_typo_query_ranks_closest_title_first():
    tracks = [
        _track("1", "夜曲", ["周杰伦"]),
        _track("2", "青花瓷", ["周杰伦"]),
        _track("3", "稻香", ["周杰伦"]),
    ]
    # 「青花磁」是错别字，整串 token 无法子串命中任何标题
    ranked = _rerank(tracks, "青花磁")
    assert ranked[0].title == "青花瓷"


def test_reordered_query_ranks_matching_track_first():
    tracks = [
        _track("1", "晴天", ["林俊杰"]),
        _track("2", "晴天", ["周杰伦"]),
    ]
    # 无空格时整串是一个 token，字序颠倒后只能靠模糊相似度区分歌手
    ranked = _rerank(tracks, "周杰伦晴天")
    assert ranked[0].artists == ["周杰伦"]


def test_exact_match_still_beats_fuzzy_and_penalty_versions():
    tracks = [
        _track("1", "青花瓷（伴奏）", ["周杰伦"]),
        _track("2", "青花瓷的故事", ["某人"]),
        _track("3", "青花瓷", ["周杰伦"]),
    ]
    ranked = _rerank(tracks, "青花瓷")
    assert ranked[0].source_id == "3"
    # 伴奏版仍排在正式版之后
    assert ranked[-1].source_id == "1"


def test_english_typo_ranks_closest_title_first():
    tracks = [
        _track("1", "Yesterday Once More"),
        _track("2", "Bohemian Rhapsody"),
        _track("3", "Hotel California"),
    ]
    ranked = _rerank(tracks, "Bohemain Rhapsody")
    assert ranked[0].title == "Bohemian Rhapsody"


def test_fuzzy_similarity_bounds():
    assert _fuzzy_similarity("", "青花瓷") == 0.0
    assert _fuzzy_similarity("青花瓷", "") == 0.0
    assert _fuzzy_similarity("青花瓷", "青花瓷") == 1.0
    assert 0.0 < _fuzzy_similarity("青花磁", "青花瓷") < 1.0
