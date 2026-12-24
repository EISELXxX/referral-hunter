import time

import pytest

from referral_hunter.links import find_links


def urls(text: str) -> list[str]:
    return [link.url for link in find_links(text)]


FULL = "https://claude.ai/referral/Qm4xT9wLpA"


@pytest.mark.parametrize(
    "text",
    [
        FULL,
        "claude.ai/referral/Qm4xT9wLpA",
        "https://claude.ai/referral/\nQm4xT9wLpA",
        "https://claude.ai/referral/ Qm4xT9wLpA",
        "https://claude.ai\n/referral/Qm4xT9wLpA",
        "claude . ai / referral / Qm4xT9wLpA",
        "claude[.]ai/referral/Qm4xT9wLpA",
        "hxxps://claude(dot)ai/referral/Qm4xT9wLpA",
        f"({FULL}).",
        f"{FULL}?utm_source=threads&fbclid=1#top",
        "https://l.threads.com/?u=https%3A%2F%2Fclaude.ai%2Freferral%2FQm4xT9wLpA&e=1",
    ],
)
def test_restores_same_link(text):
    assert urls(text) == [FULL]


@pytest.mark.parametrize(
    ("text", "expected"),
    [
        ("https://claude.ai/\nChatGPT тоже раздают", ["https://claude.ai"]),
        ("https://claude.ai/referral/\nУспевайте", ["https://claude.ai/referral"]),
        (f"{FULL}\nuse2026now", [FULL]),
        ("claude.ai / chatgpt.com", ["https://claude.ai", "https://chatgpt.com"]),
        ("ask jane.doe or me@mail.com/x, version 2.0", []),
    ],
)
def test_does_not_glue_unrelated_text(text, expected):
    assert urls(text) == expected


def test_keeps_referral_parameter_and_letter_case():
    assert urls("https://CURSOR.com/signup?utm_medium=x&ref=AbC") == ["https://cursor.com/signup?ref=AbC"]


def test_restored_and_cut_links_are_marked():
    assert find_links("https://claude.ai/referral/\nQm4xT9wLpA")[0].restored
    assert not find_links(FULL)[0].restored
    assert not find_links("https://claude.ai/refer…")[0].complete


@pytest.mark.parametrize("junk", [" ", "a.", "/ ", "claude . ", "https://claude.ai/", "\n"])
def test_huge_text_does_not_freeze_the_bot(junk):
    started = time.perf_counter()
    find_links(junk * 20_000)
    assert time.perf_counter() - started < 1


def test_broken_address_is_ignored():
    assert urls("https://[bad https://") == []
