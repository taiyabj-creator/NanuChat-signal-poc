# NanuChat — Android Client

Jetpack Compose Android client for **NanuChat**, a self-hosted, end-to-end
encrypted 1:1 messenger for two people. The Go backend lives in the companion
repository `NanuChat`.

> **Legal notice:** The NanuChat Android Client is licensed under **GNU Affero
> General Public License version 3 only (AGPL-3.0-only)**. See
> **[LICENSE](LICENSE)**, **[NOTICE](NOTICE)** and
> **[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)**. It is provided **AS IS**,
> without warranty; read **[TERMS.md](TERMS.md)** before using or distributing
> the app. The public source repository is
> https://github.com/taiyabj-creator/NanuChat-signal-poc.

## Features

- **WhatsApp-parity Compose UI** in light and dark themes: custom 56dp chat
  header with full/short last-seen status, WhatsApp-style bubbles, official
  AndroidX emoji picker (categories, search, recents, skin tones) alongside
  GIF/sticker keyboard, in-app camera and media picker, voice recorder, media
  viewer, profile screen, calls tab and Settings. Theme mode is persisted and
  restored; system bars and call UI follow it.
- **End-to-end encryption** with `org.signal:libsignal-android` (X3DH, Double
  Ratchet, Kyber1024 prekeys). Private keys and session state live only in the
  device's SQLCipher-encrypted Room database; the passphrase is wrapped by
  Android Keystore.
- **Messaging** — text, images, video, documents, voice notes, audio, stickers,
  GIFs, shared location, live composer link previews (with URL normalisation
  and card tap-to-open), replies, edits, delete-for-me / delete-for-everyone,
  reactions (one per user), shared pin sync, view-once media with screenshot/
  recording protection, typing indicators, delivery/read ticks, unread state
  and presence.
- **Calls** — 1:1 voice/video calls with WebRTC signaling over the server
  WebSocket, foreground call service, ringback/ringtone, audio-output chooser,
  voice-to-video upgrade consent, auto-resend and reconnect resilience; the
  screen stays awake during video calls.
- **Multi-device** — primary device per account; secondary devices pair by
  scanning a short-lived QR code (or entering the token), receive history via
  Signal history envelopes, and share pins/receipts/privacy state. Backups are
  created and managed only on the primary device.
- **Privacy and security** — app lock opens with fingerprint/biometric or PIN
  first, reciprocal online/last-seen and read-receipt settings, account password
  change, view-once `FLAG_SECURE` protection, optional FCM push notifications
  with inline reply, and encrypted local + server backups protected by a
  password-derived key.
- **Media storage** — received media is copied to the public WhatsApp-style
  `Android/media/<applicationId>/NanuChat/Media/` folders (see below).

## Project layout

```
signal-poc/
  build.gradle                       Flavours, signing, version (current 1.35.1 / 72)
  src/main/java/com/nanu/chat/signalpoc/
    AppContainer.kt                  DI, session/theme/prefs wiring
    MainActivity.kt                  Compose host, navigation, lock
    crypto/SignalManager.kt          libsignal sessions and encryption
    data/ChatRepository.kt           sync, send/receive, acks, pins, reactions, edits
    data/ChatDatabase.kt             SQLCipher Room database and DAOs
    backup/                          BackupManager, scheduler, daily worker
    call/                            CallManager, CallService, call log/models
    fcm/                             Messaging service, notifications, reply receiver
    net/ApiClient.kt, WsClient.kt    REST + WebSocket transport
    store/                           Signal protocol store, Keystore passphrase
    ui/screen/                       Compose screens (Chat, Conversations, Calls, Settings, Legal…)
    ui/signal/                       Bubbles, keyboard, media viewer, profile
    ui/theme/                        WhatsApp-style light/dark palettes and wallpaper
    ui/util/                         LinkMetadata, DateTimeUtils, media/voice utilities
  src/main/res/                      Fonts, launcher icons, sounds, XML config
  src/main/assets/                   Emoji artwork and app resources
  src/prodRelease/AndroidManifest.xml
```

## Build flavours

| Flavour | applicationId | Purpose | Default server URL |
|---------|---------------|---------|--------------------|
| `primary` | `com.nanu.chat.signalpoc` | Dev/test client (Alice) | `http://127.0.0.1:8081/api/v1` (adb reverse) |
| `clone` | `com.nanu.chat.signalpoc.b` | Isolated test client (Bob) | `http://127.0.0.1:8081/api/v1` (override with `-PnanuServerUrl=`) |
| `prod` | `com.nanu.chat` | Signed release, fixed production server | `https://<maintainer-server>/api/v1` in `build.gradle` |

The production flavour never displays the backend URL in the UI; server
settings are only shown for `primary` and `clone`. For your own self-hosted
deployment, change `DEFAULT_SERVER_URL` in `signal-poc/build.gradle` (or pass
`-PnanuServerUrl=` for dev flavours).

The current version is **1.35.1** (`versionCode 72`).

## Prerequisites

- JDK 21 (the Gradle build uses `JAVA_HOME` pointing at JDK 21; bytecode target is 17)
- Android SDK with API 35 platform/build-tools
- `signal-poc/google-services.json` from **your own** Firebase project
  (git-ignored). The `com.google.gms.google-services` plugin is applied
  unconditionally, so the build needs this file; the release package name is
  `com.nanu.chat` and the dev packages are `com.nanu.chat.signalpoc` and
  `com.nanu.chat.signalpoc.b`.
- `local.properties` (git-ignored) with `sdk.dir=...` and optionally
  `giphy.api.key=<key>` (without a Giphy key the GIF tab stays hidden).
- For release builds: `nanuchat-release.jks` in the repository root (git-ignored)
  and `-PRELEASE_STORE_PASSWORD=... -PRELEASE_KEY_PASSWORD=...` (or your own
  keystore configured in `signal-poc/build.gradle`). Never commit keystores or
  passwords.

### Gradle wrapper

The Gradle wrapper files (`gradlew`, `gradlew.bat`,
`gradle/wrapper/gradle-wrapper.jar` and
`gradle/wrapper/gradle-wrapper.properties`) are included in the repository so a
fresh clone can build with Gradle 8.9 without a separately installed Gradle.
The wrapper scripts require JDK 21 and the Android SDK in `local.properties`.
No keystore, passwords, `google-services.json` or `local.properties` are
committed; supply your own as described above.

## Build and test

From the repository root:

```powershell
$env:JAVA_HOME = 'D:\WSL\tools\java\jdk-21.0.13+9'   # or your JDK 21 path

# Dev debug builds (both flavours)
.\gradlew.bat :signal-poc:assemblePrimaryDebug :signal-poc:assembleCloneDebug --console=plain

# Release builds pointed at your server
.\gradlew.bat :signal-poc:assembleProdRelease :signal-poc:assembleCloneRelease `
  -PnanuServerUrl=https://your-host/api/v1 --console=plain

# Unit tests
.\gradlew.bat :signal-poc:testDebugUnitTest --console=plain

# Install on a connected device
adb install -r signal-poc\build\outputs\apk\prod\release\signal-poc-prod-release.apk
adb install -r signal-poc\build\outputs\apk\clone\release\signal-poc-clone-release.apk
```

The clone flavour accepts `-PnanuAppLabel="..."` to change its launcher label.
Signing credentials come from project properties (`RELEASE_STORE_PASSWORD`,
`RELEASE_KEY_PASSWORD`) or Gradle/gradle.properties in your local environment.

## Media storage

Received media is copied into a public WhatsApp-style tree:

```
Android/media/<applicationId>/NanuChat/Media/
  NanuChat Images/        (indexed by the gallery)
  NanuChat GIFs/          (.nomedia, hidden from the gallery)
  NanuChat Stickers/      (.nomedia, hidden from the gallery)
  NanuChat Voice Notes/
  NanuChat Audio/
  NanuChat Video/
  NanuChat Documents/
```

`data/MediaFolders.kt` owns the paths; `data/AttachmentStore.kt` saves incoming
attachments. Stickers and GIFs must stay out of the gallery.

## Storage and privacy model

- **On-device database** — SQLCipher-encrypted Room DB (`ChatDatabase`) plus the
  Signal protocol store; the database passphrase is wrapped by an Android
  Keystore key.
- **Attachments** — media is encrypted end-to-end (Tink StreamingAead) and
  uploaded as opaque blobs; downloads are decrypted locally and saved to the
  media folders above.
- **Backups** — encrypted local backups and optional server sync (primary
  device only; server rejects secondary devices with `403 NOT_PRIMARY_DEVICE`).
  Backup keys derive from the account password and are wrapped by Keystore
  where cached.
- **Link previews** — previews are fetched directly by the client from the
  destination website (mobile Chrome/WhatsApp/facebookexternalhit user-agent
  fallbacks) and cached in memory; the previewed URL is therefore visible to
  that website, not to the NanuChat server. Cards are bounded to 190dp with a
  square image, title, description, domain/footer and tap-to-open normalised
  URLs.
- **Push notifications** — optional Firebase Cloud Messaging; a device token is
  registered with the server on sign-in and removed on logout. No analytics or
  advertising SDKs are included.
- **Lock** — biometric/fingerprint is offered before PIN fallback on app open;
  view-once media applies `FLAG_SECURE` to block screenshots and screen
  recording.

## Public source distribution

The public source repository is:

**https://github.com/taiyabj-creator/NanuChat-signal-poc**

Each released APK is built from a tagged source commit in this repository; the
tag matching the `versionName` reported by the app (and the release notes)
provides the Corresponding Source required by AGPL-3.0-only. Release builds
must be reproducible from the checked-in wrapper and Gradle configuration with
the user-supplied prerequisites above (JDK 21, Android SDK, your own
`google-services.json`, optional Giphy key, and your own signing keystore for a
signed build). The production server URL is compiled into the `prod` flavour as
documented in `signal-poc/build.gradle`; no private signing keys, passwords,
Firebase service-account JSON or production credentials are part of source
distribution.

The app includes a user-accessible legal screen at **Settings → About →
Open-source licenses** showing the AGPL license, copyright/modification notice,
public source link, SQLCipher Community Edition attribution, third-party
notices, and the complete original libsignal acknowledgments. The legal
documents are bundled from the repository root into the APK's `assets/legal/`
directory at build time; the libsignal acknowledgment asset is packaged
directly from `org.signal:libsignal-android`.

## Documentation and legal

- [LICENSE](LICENSE) — canonical GNU Affero General Public License v3 (AGPL-3.0-only)
- [NOTICE](NOTICE) — copyright, modification notice, source link and component attributions
- [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) — complete third-party notices, license texts, unverified audio flags and the verbatim libsignal acknowledgments
- [TERMS.md](TERMS.md) — AGPL-compatible AS-IS disclaimer and user responsibility
- [AGENTS.md](AGENTS.md) — build, versioning, UI parity, media and testing rules for contributors/agents
- [docs/REMAINING-WORK.md](docs/REMAINING-WORK.md) — current known verification gaps and follow-ups
- Server repository: `NanuChat` (proprietary Go backend; see that repository's `LICENSE` and `TERMS.md`)

## Unresolved asset provenance

The provenance of `signal-poc/src/main/res/raw/call_ringtone.mp3` (SHA-256
`08b4329d...2509c`) and `signal-poc/src/main/res/raw/call_ringback.wav`
(SHA-256 `19a96e27...044bb`) has not been verified. They are flagged in
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and must be replaced with
original assets or documented with a compatible license before public
distribution.

## License and legal

The NanuChat Android Client is free software licensed under **GNU Affero
General Public License, version 3 only (AGPL-3.0-only)**. You may copy, modify
and distribute it under the terms of that license. It is provided **AS IS**,
without warranty; see [LICENSE](LICENSE), [NOTICE](NOTICE) and
[TERMS.md](TERMS.md). Third-party components (including libsignal, Signal
Android emoji artwork and SQLCipher Community Edition) remain under their own
licenses and are attributed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
