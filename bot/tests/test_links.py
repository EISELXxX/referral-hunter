import time

import pytest

from referral_hunter.links import find_links
from test_posts import SHARED


def urls(text: str) -> list[str]:
    return [link.url for link in find_links(text)]


FULL = "https://claude.ai/referral/Qm4xT9wLpA"


@pytest.mark.parametrize("case", SHARED["links"], ids=lambda c: c["text"])
def test_finds_links(case):
    assert urls(case["text"]) == case["urls"]


def test_restored_and_cut_links_are_marked():
    assert find_links("https://claude.ai/referral/\nQm4xT9wLpA")[0].restored
    assert not find_links(FULL)[0].restored
    assert not find_links("https://claude.ai/refer…")[0].complete


@pytest.mark.parametrize("junk", [" ", "a.", "/ ", "claude . ", "https://claude.ai/", "\n", "-"])
def test_huge_text_does_not_freeze_the_bot(junk):
    started = time.perf_counter()
    find_links(junk * 20_000)
    assert time.perf_counter() - started < 1
