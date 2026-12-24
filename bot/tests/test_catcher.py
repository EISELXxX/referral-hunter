import json

from referral_hunter.__main__ import main
from referral_hunter.catcher import read_export


def record(**changes):
    base = {
        "app": "Threads",
        "tag": "newstab|1_text_post_app_favorite_user_post&2",
        "postedAt": 1798118309955,
        "isGroupSummary": False,
        "title": "ai.deals",
        "body": "Free Claude pass https://claude.ai/referral/A1b2C3",
        "looksTruncated": False,
        "fields": {},
    }
    return json.dumps(base | changes, ensure_ascii=False)


def test_reads_export_of_android_app():
    posts = list(
        read_export(
            [
                record(body="Replied to jane.doe: will post the link once it is live"),
                record(body="Liked your reply: thx so much"),
                record(title="", body="", isGroupSummary=True),
                record(app="X", tag="", fields={"channelId": "1-tweet_notifications_silent_v2"}),
                record(app="X", tag="", fields={"channelId": "1-recommendations"}),
                "",
                "{broken",
            ]
        )
    )
    assert [(p.source, p.text) for p in posts] == [
        ("Threads", "will post the link once it is live"),
        ("X", "Free Claude pass https://claude.ai/referral/A1b2C3"),
    ]
    assert posts[0].posted_at.year == 2026


def test_command_prints_new_findings_once(tmp_path, capsys):
    export = tmp_path / "notifications.jsonl"
    export.write_text("\n".join([record(), record(), record(body="hello")]), encoding="utf-8")
    db = str(tmp_path / "found.db")

    main([str(export), "--db", db])
    first = capsys.readouterr().out
    assert first.count("🔥 Приглашение: Claude") == 1
    assert "ai.deals в Threads\n\nhttps://claude.ai/referral/A1b2C3\n" in first

    main([str(export), "--db", db])
    assert "Новых находок нет" in capsys.readouterr().out
