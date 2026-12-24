from dataclasses import replace

from referral_hunter.analyze import analyze
from referral_hunter.models import Post
from referral_hunter.store import Store

POST = Post(source="Threads", author="ai.deals", text="Free Claude pass https://claude.ai/referral/A1b2C3")


def test_same_link_is_reported_once_even_after_restart(tmp_path):
    path = tmp_path / "found.db"
    with Store(path) as store:
        first = store.only_new(analyze(POST))
        assert first
        store.save(first)
    with Store(path) as store:
        again = replace(POST, author="other", text="same! http://www.claude.ai/referral/A1b2C3/?utm_source=x")
        assert store.only_new(analyze(again)) is None


def test_finding_is_not_lost_until_saved(tmp_path):
    with Store(tmp_path / "found.db") as store:
        assert store.only_new(analyze(POST))
        assert store.only_new(analyze(POST)), "сообщение могло не отправиться, поэтому запись ещё новая"


def test_only_new_links_of_a_post_remain(tmp_path):
    with Store(tmp_path / "found.db") as store:
        store.save(analyze(POST))
        both = replace(POST, text=POST.text + " https://claude.ai/referral/Z9y8X7")
        fresh = store.only_new(analyze(both))
        assert [c.link.url for c in fresh.links] == ["https://claude.ai/referral/Z9y8X7"]


def test_posts_without_links_are_compared_by_text(tmp_path):
    post = Post(source="X", author="a", text="Giving away free Claude passes, DM me")
    with Store(tmp_path / "found.db") as store:
        store.save(analyze(post))
        assert store.only_new(analyze(replace(post, text=post.text.upper()))) is None
        assert store.only_new(analyze(replace(post, text="Free Claude pass tomorrow")))


def test_history_shows_newest_first(tmp_path):
    with Store(tmp_path / "found.db") as store:
        store.save(analyze(POST))
        store.save(analyze(replace(POST, text="Replit promo code: SHIP2026")))
        assert [row["target"] for row in store.history()] == ["SHIP2026", "https://claude.ai/referral/A1b2C3"]
