"""Главный тест: пост -> что должен решить бот.

Примеры здесь выдуманы. Настоящие посты написаны другими людьми, поэтому лежат
в tests/private/real_posts.jsonl и в Git не попадают.
"""

import json
from dataclasses import dataclass
from pathlib import Path

import pytest

from referral_hunter.analyze import analyze
from referral_hunter.models import Post, Priority

HOT, GOOD, CHECK, RISKY = Priority.HOT, Priority.GOOD, Priority.CHECK, Priority.RISKY


@dataclass
class Case:
    name: str
    text: str
    priority: Priority | None  # None - промолчать
    services: tuple[str, ...] = ()
    truncated: bool = False


CASES = [
    # Устроены как настоящие, но текст выдуман
    Case("обещание без ссылки", "will post the link once it is live", None),
    Case(
        "длинный пост X, обрезан до сути",
        "Morning all,\nThis may sound silly—I have a whole pile of AI offers saved, I just can't decide "
        "which one goes first😆\n\nI was planning to write about getting a cheap domain and a mailbox for "
        "work, but everyone here has covered that topic this week🫠\n\nTo be fair, the last time I",
        CHECK,
        truncated=True,
    ),
    Case(
        "конкурс, обрезан",
        "🚨 LAST DAY TO WIN FREE CLAUDE PRO!\n\nBuild something with ChatGPT and submit your entry before",
        CHECK,
        ("Claude", "ChatGPT"),
        truncated=True,
    ),
    # Пропуска и приглашения
    Case("гостевой пропуск", "Free Claude pass https://claude.ai/referral/Qm4xT9wLpA", HOT, ("Claude",)),
    Case("пропуск без слов", "https://claude.ai/referral/Qm4xT9wLpA", HOT, ("Claude",)),
    Case("по-русски", "Раздаю пропуска, успевайте: claude.ai/referral/Qm4xT9wLpA", HOT, ("Claude",)),
    Case("ссылка разорвана", "Claude pass:\nhttps://claude.ai/referral/\nQm4xT9wLpA", HOT, ("Claude",)),
    Case("параметр ref", "Get Cursor credits https://cursor.com/signup?ref=Z9x8", HOT, ("Cursor",)),
    # Официальные акции
    Case(
        "акция на сайте",
        "Perplexity Pro free for students https://perplexity.ai/students",
        GOOD,
        ("Perplexity",),
    ),
    Case("домен без пути", "lovable.dev gives free credits this weekend", GOOD, ("Lovable",)),
    Case("промокод", "Replit promo code: SHIP2026", GOOD, ("Replit",)),
    Case(
        "студентам",
        "Copilot бесплатно студентам https://github.com/education/students",
        GOOD,
        ("GitHub Copilot",),
    ),
    # Проверить вручную
    Case("чужой сайт", "Free Gemini Advanced for a year: https://deals.example/gemini", CHECK, ("Gemini",)),
    Case("короткая ссылка", "Free ChatGPT Plus trial https://bit.ly/3xYz", CHECK, ("ChatGPT",)),
    Case("ссылка обрезана", "Free Claude pass https://claude.ai/refer…", CHECK, ("Claude",), truncated=True),
    Case("раздача без ссылки", "Giving away 3 OpenRouter credits packs, DM me", CHECK, ("OpenRouter",)),
    Case(
        "акция закончилась", "Expired: free Claude pass https://claude.ai/referral/Qm4x", CHECK, ("Claude",)
    ),
    Case(
        "артефакт на claude.ai", "Free Claude Pro https://claude.ai/public/artifacts/1a2b", CHECK, ("Claude",)
    ),
    # Рискованные
    Case("домен-подделка", "Free Claude Pro https://claude-free.example/pass", RISKY, ("Claude",)),
    Case("подмена букв", "Free ChatGPT https://chatgtp.com/promo", RISKY, ("ChatGPT",)),
    Case("обман через @", "Free pass https://claude.ai@evil.example/referral/1", RISKY, ("Claude",)),
    Case("баг сайта", "Buggy site gives unlimited ChatGPT Business links", RISKY, ("ChatGPT",)),
    Case("обход проверки", "Обход верификации: ChatGPT Plus бесплатно", RISKY, ("ChatGPT",)),
    Case("гайд по верификации", "Guide on verifying for 4 months of free ChatGPT Plus", RISKY, ("ChatGPT",)),
    Case("пройти проверку", "Как пройти верификацию студента: ChatGPT бесплатно", RISKY, ("ChatGPT",)),
    # Молчим
    Case("исправление ошибки", "Bug fix released for Claude", None),
    Case("больше не бесплатно", "Gemini 3 is not free anymore", None),
    Case("обычная проверка", "Free Claude for verified students https://claude.com/edu", GOOD, ("Claude",)),
    Case("новость", "Claude has a new release https://claude.ai/news", None),
    Case("обычное слово cursor", "Move the cursor, it feels free", None),
    Case("ничего", "Good morning everyone", None),
    Case("не про ИИ", "Free pizza today https://pizza.example/free", None),
    Case("пусто", "", None),
]


def private_cases() -> list[Case]:
    path = Path(__file__).parent / "private" / "real_posts.jsonl"
    if not path.exists():
        return []
    rows = [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]
    return [
        Case(
            row["name"],
            row["text"],
            Priority[row["priority"]] if row["priority"] else None,
            tuple(row["services"]),
            row["truncated"],
        )
        for row in rows
    ]


@pytest.mark.parametrize("case", CASES + private_cases(), ids=lambda c: c.name)
def test_post(case: Case):
    finding = analyze(Post(source="Threads", author="author", text=case.text, truncated=case.truncated))
    assert (finding.priority if finding else None) == case.priority
    if finding:
        assert finding.services == case.services
        assert finding.reasons, "бот должен объяснять своё решение"


@pytest.mark.parametrize(
    ("text", "contest"),
    [
        ("Win free Claude Pro! Submit your entry", True),
        ("Розыгрыш: ChatGPT Plus бесплатно", True),
        ("Free Claude pass for Windows users https://claude.ai/referral/A1b2", False),
        ("This is a win-win: free Claude credits", False),
    ],
)
def test_contest_is_not_shown_as_a_sure_thing(text, contest):
    finding = analyze(Post(source="X", author="author", text=text))
    assert any("конкурс" in reason for reason in finding.reasons) == contest
