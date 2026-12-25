# Referral Hunter

An Android app and a Telegram bot that spot free passes, promo codes and credits for AI services, and warn you when a link looks fake.

[Русская версия](README.ru.md)

<p>
  <img src="docs/images/list.png" width="240" alt="Feed with a fresh Claude invite in a bright orange block on top">
  <img src="docs/images/details.png" width="240" alt="A post marked Careful: the app explains that the site only resembles Claude and offers no button to open it">
  <img src="docs/images/dark.png" width="240" alt="Dark theme with a fresh Perplexity invite">
</p>

*Referral Catcher, the Android app. The app and the bot currently speak Russian. Posts in the screenshots are made up.*

Orange in the app marks what is new. A fresh invite or promo code stays on top of the feed for three hours, and its colour fades to grey within a day. Unknown sites, fakes and expired offers are always grey.

## Why

Guest passes and promo codes for AI tools run out quickly, and they are announced in places that are hard to follow at once. Threads and X have no free API for this, and scraping Threads is against its rules. Your phone, however, already receives a notification for every author you follow. Referral Hunter starts from there.

## How it works

```mermaid
flowchart LR
    A[Threads and X notifications] --> B[Android app]
    S[Text shared from any app] --> B
    B --> R[Same rules<br>links, promo codes, domain check]
    W[New public posts on Bluesky] --> C[Telegram bot]
    D[Post sent to the bot] --> C
    C --> R
    R --> V[Verdict and the reasons]
```

Both sort every post into one of four groups and always say why:

| Verdict | When |
|---|---|
| 🔥 Invite | An invite link on the official site of a service |
| 🎁 Offer | An official link with an offer, or a promo code |
| 👀 Check it yourself | Unknown site, cut-off text, contest, expired offer or no link |
| ⚠️ Careful | A lookalike domain, or a trick that breaks the service's rules |

They also:

- put broken links back together: `claude[.]ai/referral/…`, line breaks, tracking parameters;
- recognise fake addresses such as `claude-free.example` or `claude.ai@evil.example` without opening them;
- tell you when a service is only open to people over 18.

The app does all this on the phone. Every few hours it also reads 12 official blogs of the services and shows the posts that contain an offer. To check a text from another app, share it or select it and pick “Проверить раздачу” (“Check the offer”).

From a post or copied comments the app collects every code at once. Claude and Grok codes become ready links, the rest are copied with a tap. Numbered instructions are shown step by step. You can also share screenshots of the comments: the text is recognised on the phone itself.

The bot also watches every new public post on Bluesky through its [official open stream](https://bsky.network/docs/jetstream). Invites, official offers and promo codes arrive at once. Doubtful posts are collected into a silent digest of ten. Each link is reported once, even after a restart, and the bot answers only its owner.

The rules exist in Python and in Kotlin. Both are tested against the same examples in [`shared/cases.json`](shared/cases.json), so they cannot drift apart unnoticed.

Services covered: Claude, ChatGPT, Gemini, Grok, Perplexity, Cursor, Windsurf, Lovable, Replit, Adaption, OpenRouter and GitHub Copilot. The list lives in [`services.py`](bot/src/referral_hunter/services.py).

## Run the bot

You need Python 3.12 or newer. The bot has no runtime dependencies.

1. Create a bot with [@BotFather](https://t.me/BotFather) and copy its token.
2. Install the project:

   ```bash
   git clone https://github.com/EISELXxX/referral-hunter.git
   cd referral-hunter/bot
   python -m venv .venv
   source .venv/bin/activate      # Windows: .venv\Scripts\activate
   pip install -e ".[dev]"
   cp .env.example .env           # Windows: copy .env.example .env
   ```

3. Put the token into `.env`. Git ignores this file.
4. Link the bot to your chat, then start it:

   ```bash
   python -m referral_hunter.bot connect
   python -m referral_hunter.bot run
   ```

On Windows you can double-click `start.cmd` instead of step 4.

While the bot runs, it follows Bluesky and uses about 200 MB of traffic per hour. To turn this off, set `BLUESKY=0` in `.env`.

Send the bot any post, or a `notifications.jsonl` file exported from the app. `/status` shows whether it is watching, `/digest` sends the digest now, and `/history` lists the latest finds.

## Build the Android app

You need JDK 17 and Android SDK 36. The app runs on Android 11 and newer.

```bash
cd android
./gradlew assembleRelease
```

The app reads notifications only from Threads and X. It uses the internet only to download the official blogs listed in [`Blogs.kt`](android/app/src/main/java/dev/referralhunter/catcher/Blogs.kt), and you can turn that off in the settings. Notifications and screenshots stay on the phone until you export them.

## Tests

```bash
cd bot && pytest
cd android && ./gradlew testDebugUnitTest
```

Bot tests talk to fake Telegram and Bluesky servers, and app tests draw the screens on a computer, so neither needs a token or a phone.

## Status

Working now: the Android app that judges posts by itself, and the Telegram bot that watches Bluesky while your computer is on. The rules are tested on 33 real posts and 88 made-up ones.

In three hours of the real stream the bot found nine doubtful posts, two of them useful, and no fresh invites. Bluesky alone is a weak source, so more are planned.

Next:

- [x] Official blogs of the services as the second source, read by the app itself
- [ ] A server, so that the bot does not need a computer
- [ ] Finds delivered straight to the app instead of Telegram

The full plan, including rejected options and the reasons, is in [docs/PLAN.md](docs/PLAN.md) (in Russian).

## Principles

- **No scraping where it is forbidden.** Threads and X posts come only from your own notifications. Bluesky is read through its official stream. Telegram channels are left out because Telegram's terms do not allow it.
- **No copies of other people's posts.** For posts found on Bluesky the bot keeps only the link.
- **No link sharing.** The code is public, but found links stay with the owner. Some services forbid mass distribution of guest passes.
- **No automatic redeeming** and no extra accounts.

## Contributing

Bug reports and pull requests are welcome. The most useful report is a post the bot judged wrongly: describe it in your own words and leave out names and working invite codes. To add a service, edit `services.py` and `Services.kt`, then add a case to `shared/cases.json`.

## License

[MIT](LICENSE). This project is not affiliated with any of the services it mentions.

The Android app includes the [TikTok Sans](https://github.com/tiktok/TikTokSans) font under the [SIL Open Font License 1.1](android/licenses/TikTokSans-OFL.txt). Screenshots are read by [Tesseract](https://github.com/tesseract-ocr/tesseract), see the [notices](android/licenses/Tesseract-NOTICE.txt).

Built with [Claude Code](https://claude.com/claude-code).
