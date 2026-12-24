# Alias

Private hacker-style chat terminal for Ace, built with Kotlin + Compose (no WebView, no Play services). Every message goes through a Supabase relay (project `wwomsattpwhyddvweutj`, tables `alias_users`, `alias_threads`, `alias_messages`, `alias_requests`) and Pally answers from the relay.

## How it works

- First open: sign-up with a name and a 4-digit entry code. The terminal locks itself the moment the app leaves the foreground.
- A pinned **Pally** chat sits at the top of every user's chat list.
- **+ NEW CHAT** takes a contact name, nickname or emoji. The relay resolves it against Ace's WhatsApp (1:1 chats and groups) and the app then offers two modes: **TALK LIKE THEM** (match their exact texting style) or **TALK ABOUT THEM** (full, blunt, from chats and groups). The header switches modes any time.
- Group names count as matches; groups talk the way the group really talks, as `Name: text` speaker lines.
- Accent colours per thread: Yumna yellowish-orange, Hala Amr darkish red, Talya dark grey, the heart/pink contact pink; anyone else gets an auto-picked accent and doodle emoji.
- Chat settings: **DELETE CHAT**. App settings: **DELETE ALL CHATS**, **CHANGE ENTRY CODE**, sound on/off, lock now.
- Friends list shows everyone who signed up, online / last seen.
- Look: green-on-black terminal, matrix rain, scanlines, boot typewriter, beeps and clicks, chunky monospace type.
- No notifications (in-app only). No hidden eggs.

## Relay

The Pally automation **Alias relay** polls `alias_messages` rows that are not yet delivered, answers them (as Pally, or as/ about the resolved contact), resolves new threads, and handles friend send-requests through `alias_requests`: a request is messaged to Ace on WhatsApp and only sent after his yes.

Honest limits: the app polls Supabase every few seconds while open, but Pally's own schedule runs at most once an hour, so replies can take a while; the app shows a typing indicator and offers a retry after 3 minutes. Messages travel through Supabase in plain text (RLS allows the anon key for this private app), so anyone holding the app's anon key could read the tables. Needs internet.

## Build

GitHub Actions `Build APK` runs `gradle assembleDebug` and publishes `alias-arm64-<sha>.apk`, `alias-arm32-<sha>.apk`, `alias-<sha>.apk` and `alias.apk` on the `latest` release. `Gauntlet` runs an emulator UI pass (scripts/gauntlet.sh) and uploads screenshots and checks.
