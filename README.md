# NanuChat — Android Client

Jetpack Compose Android client for **NanuChat**, a self-hosted, end-to-end
encrypted 1:1 messenger for two people. The Go backend lives in the companion
repository `NanuChat`.

> **Legal notice:** NanuChat is experimental, self-hosted software provided
> **AS IS**, without warranty. Users and self-hosters bear full legal
> responsibility for their own use, compliance with local laws and all message
> content. Read **[TERMS.md](TERMS.md)** before using or distributing the app.

## Features

- **WhatsApp-parity Compose UI** in light and dark themes: custom 56dp chat
  header with full/short last-seen status, WhatsApp-style bubbles, emoji/GIF/
  sticker keyboard, in-app camera and media picker, voice recorder, media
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
  build.gradle                       Flavours, signing, version (current 1.33.0 / 69)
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
    ui/screen/                       Compose screens (Chat, Conversations, Calls, Settings…)
    ui/signal/                       Bubbles, keyboard, media viewer, profile
    ui/theme/                        WhatsApp-style light/dark palettes and wallpaper
    ui/util/                         LinkMetadata, DateTimeUtils, media/voice utilities
  src/main/res/                      Fonts, launcher icons, sounds, XML config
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

The current version is **1.33.0** (`versionCode 69`).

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

### Gradle wrapper note

The Gradle wrapper scripts (`gradlew`, `gradlew.bat`) and
`gradle/wrapper/gradle-wrapper.jar` are currently ignored by `.gitignore` and
are present only in local checkouts. On a fresh clone, generate them with a
matching local Gradle installation (`gradle wrapper`) before running the
commands below.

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

## Documentation and legal

- [TERMS.md](TERMS.md) — AS-IS disclaimer, limitation of liability, indemnity and user/self-hoster responsibility
- [AGENTS.md](AGENTS.md) — build, versioning, UI parity, media and testing rules for contributors/agents
- [docs/REMAINING-WORK.md](docs/REMAINING-WORK.md) — current known verification gaps and follow-ups
- Server repository: `NanuChat` (Go backend, API/security/encryption docs, deployment guide)

## License and legal

No license file is currently present in this repository. Until a license is
added, no rights are granted beyond applicable law and the terms in
[TERMS.md](TERMS.md). All use is subject to [TERMS.md](TERMS.md), including the
AS-IS warranty disclaimer, limitation of liability, indemnification and the
statement that users and self-hosters are solely responsible for their own use,
local-law compliance and all message content.
