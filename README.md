# Referral Hunter

A personal Telegram bot that spots free passes, promo codes and credits for AI services, and warns you when a link looks fake.

[Русская версия](README.ru.md)

<p>
  <img src="docs/images/list.png" width="240" alt="Feed with a fresh Claude invite in a bright orange block on top">
  <img src="docs/images/details.png" width="240" alt="A post with three links: an unknown site in grey, GitHub Copilot in orange and a cut-off link in outline">
  <img src="docs/images/dark.png" width="240" alt="Dark theme with a fresh Perplexity invite">
</p>

*Referral Catcher, the companion Android app. The app and the bot currently speak Russian. Posts in the screenshots are made up.*

Orange in the app marks what is new. A fresh link to an official site stays on top of the feed for three hours, and its colour fades to grey within a day. Links to unknown sites are always grey.

## Why

Guest passes and promo codes for AI tools run out quickly, and they are announced in places that are hard to follow at once. Threads and X have no free API for this, and scraping Threads is against its rules. Your phone, however, already receives a notification for every author you follow. Referral Hunter starts from there.

## How it works

```mermaid
flowchart LR
    A[Threads and X notifications] --> B[Referral Catcher<br>Android app]
    B -->|exported file| C[Bot core]
    D[Text or forwarded post] --> C
    C --> E[Links and promo codes]
    E --> F[Domain check]
    F --> G[Duplicate check]
    G --> H[Telegram message]
```

The bot sorts every post into one of four groups and always says why:

| Verdict | When |
|---|---|
| 🔥 Invite | An invite link on the official site of a service |
| 🎁 Offer | An official link with an offer, or a promo code |
| 👀 Check it yourself | Unknown site, cut-off text, contest, expired offer or no link |
| ⚠️ Careful | A lookalike domain, or a trick that breaks the service's rules |

It also:

- puts broken links back together: `claude[.]ai/referral/…`, line breaks, tracking parameters;
- recognises fake addresses such as `claude-free.example` or `claude.ai@evil.example` without opening them;
- reports each link once, even after a restart;
- answers only its owner.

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

Send the bot any post, or a `notifications.jsonl` file exported from the app.

## Build the Android app

You need JDK 17 and Android SDK 36. The app runs on Android 11 and newer.

```bash
cd android
./gradlew assembleRelease
```

The app reads notifications only from Threads and X. It has no internet permission, so nothing leaves the phone until you export it.

## Tests

```bash
cd bot && pytest
cd android && ./gradlew testDebugUnitTest
```

Bot tests talk to a fake Telegram server, and app tests draw the screens on a computer, so neither needs a token or a phone.

## Status

Working now: the Android app, the analysis core and the Telegram bot.

Next:

- [ ] Watch public Telegram channels and GitHub releases automatically
- [ ] Run on a server around the clock
- [ ] Send posts from the phone without exporting a file
- [ ] Test on 20 real posts (3 so far)

The full plan, including rejected options and the reasons, is in [docs/PLAN.md](docs/PLAN.md) (in Russian).

## Principles

- **No scraping where it is forbidden.** Threads and X posts come only from your own notifications.
- **No link sharing.** The code is public, but found links stay with the owner. Some services forbid mass distribution of guest passes.
- **No automatic redeeming** and no extra accounts.

## Contributing

Bug reports and pull requests are welcome. The most useful report is a post the bot judged wrongly: describe it in your own words and leave out names and working invite codes. To add a service, edit `services.py` and add a case to `tests/test_posts.py`.

## License

[MIT](LICENSE). This project is not affiliated with any of the services it mentions.

The Android app includes the [TikTok Sans](https://github.com/tiktok/TikTokSans) font under the [SIL Open Font License 1.1](android/licenses/TikTokSans-OFL.txt).

Built with [Claude Code](https://claude.com/claude-code).
