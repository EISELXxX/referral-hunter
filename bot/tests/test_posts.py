"""Главный тест: пост -> что должен решить бот.

Примеры лежат в shared/cases.json, по ним же проверяется приложение. Все они выдуманы.
Настоящие посты написаны другими людьми, поэтому лежат в tests/private/real_posts.jsonl
и в Git не попадают.
"""

import json
import time
from dataclasses import asdict
from pathlib import Path

import pytest

from referral_hunter.analyze import analyze
from referral_hunter.models import Finding, Post, Priority
from referral_hunter.offers import names_service

SHARED = json.loads((Path(__file__).parents[2] / "shared" / "cases.json").read_text(encoding="utf-8"))


def private_cases() -> list[dict]:
    path = Path(__file__).parent / "private" / "real_posts.jsonl"
    if not path.exists():
        return []
    return [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]


@pytest.mark.parametrize("case", SHARED["posts"] + private_cases(), ids=lambda c: c["name"])
def test_post(case: dict):
    post = Post(source="Threads", author="author", text=case["text"], truncated=case.get("truncated", False))
    finding = analyze(post)
    if case["priority"] is None:
        assert finding is None
        return
    assert finding.reasons, "бот должен объяснять своё решение"
    answer = asdict(finding) | {
        "priority": finding.priority.name,
        "links": tuple(c.link.url for c in finding.links),
    }
    # В настоящих постах записаны только решение и сервисы.
    fields = ("priority", "services", "links", "codes", "code_links", "reasons", "conditions")
    expected = {f: case[f] for f in fields if f in case}
    assert {f: v if f == "priority" else list(v) for f, v in answer.items() if f in expected} == expected


def decide(text: str) -> Finding | None:
    return analyze(Post(source="Threads", author="author", text=text))


@pytest.mark.parametrize("text", SHARED["offers"])
def test_offer_is_found(text: str):
    assert decide(text) is not None


@pytest.mark.parametrize("text", SHARED["not_offers"])
def test_ordinary_post_is_silent(text: str):
    assert decide(text) is None


def test_spaces_after_promo_code_do_not_freeze_the_bot():
    started = time.perf_counter()
    analyze(Post(source="", author="", text="промокод" + " " * 800 + "x"))
    assert time.perf_counter() - started < 1


def test_quick_check_never_hides_a_finding():
    """Остаются только подделки: в общем потоке о них и так не сообщаем."""
    texts = [case["text"] for case in SHARED["posts"] + SHARED["links"]] + SHARED["offers"]
    found = [text for text in texts if (f := decide(text)) and f.priority is not Priority.RISKY]
    assert len(found) > 70
    assert [text for text in found if not names_service(text)] == []
