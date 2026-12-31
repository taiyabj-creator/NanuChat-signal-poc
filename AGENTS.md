# NanuChat Android — Agent Instructions

## Legal and documentation

- The Android client is licensed under **AGPL-3.0-only**: keep canonical
  `LICENSE`, `NOTICE`, `TERMS.md` and comprehensive `THIRD_PARTY_NOTICES.md`
  (including complete original libsignal acknowledgments) accurate and
  preserve upstream copyright notices. `TERMS.md` must remain AGPL-compatible
  and must not restrict AGPL rights. The server repository is separately
  proprietary; do not sync its license/terms over this repository.
- `README.md` is the current overview, features and build guide. Update it
  when flavours, dependencies, storage, features or build steps change.
- `docs/REMAINING-WORK.md` tracks current verification gaps/known follow-ups.
  Keep it accurate instead of letting old bug lists rot; the `.gitignore`
  excludes scratch reports and diagnostic files.

## Versioning (mandatory)

Every feature addition, behaviour change, or bug fix must bump the app version in
`signal-poc/build.gradle` before the final build:

- **Feature** — bump `versionName` minor: `1.1` → `1.2`
- **Bug fix** — bump `versionName` patch: `1.1` → `1.1.1`
- Always increment `versionCode` by 1

The Settings → About → Version row reads `BuildConfig.VERSION_NAME`, so the UI
updates automatically. Do not ship a build without a version bump. Current
version: `1.34.0` (`versionCode 70`).

## Build flavours

| Flavour | applicationId | Purpose |
|---------|---------------|---------|
| `primary` | `com.nanu.chat.signalpoc` | Dev/test client (Alice); default server `http://127.0.0.1:8081/api/v1` |
| `clone`   | `com.nanu.chat.signalpoc.b` | Isolated test client (Bob); server override via `-PnanuServerUrl=`, label via `-PnanuAppLabel=` |
| `prod`    | `com.nanu.chat` | Signed release, fixed production server in `DEFAULT_SERVER_URL` |

The production flavour must never display the backend URL in the UI. Server
settings are only shown for `primary` and `clone`.

Build with JDK 21 (`JAVA_HOME`), e.g. from the repository root:

```powershell
$env:JAVA_HOME='D:\WSL\tools\java\jdk-21.0.13+9'
.\gradlew.bat :signal-poc:assembleProdRelease :signal-poc:assembleCloneRelease `
  -PnanuServerUrl=https://140-245-231-162.sslip.io/api/v1 --console=plain
```

Do not edit source while Gradle is compiling; dual release builds are
incremental and slow. A/B/C flavour builds live under
`signal-poc/build/outputs/apk/<flavour>/release/`.

## Build secrets and ignored files

Never commit `google-services.json`, `local.properties`, `*.jks`/`*.keystore`,
release passwords, `giphy.api.key`, Firebase service-account JSON or server
credentials. The Gradle wrapper (`gradlew`, `gradlew.bat`,
`gradle/wrapper/gradle-wrapper.jar` and properties) is intentionally tracked
for reproducible public source builds. The build requires:

- `signal-poc/google-services.json` (own Firebase project) because the
  `com.google.gms.google-services` plugin is applied unconditionally
- `local.properties` with `sdk.dir` and optional `giphy.api.key`
- `nanuchat-release.jks` at repo root plus `RELEASE_STORE_PASSWORD` /
  `RELEASE_KEY_PASSWORD` project properties for release signing (your own
  keystore; never publish it)

## Architecture map

- `AppContainer.kt` — singleton DI, SharedPreferences session, persisted
  `themeMode`, wallpaper/chat theme, unread counts, API/Signal/DB/backup/call wiring
- `data/ChatRepository.kt` — sync/catch-up, send/receive, acks, retries, pins,
  reactions, edits, view-once state, typing, WebSocket/call frames
- `data/ChatDatabase.kt` — SQLCipher Room schema/DAOs
- `crypto/SignalManager.kt`, `store/` — libsignal sessions, Keystore-wrapped
  SQLCipher passphrase, Signal protocol store
- `net/ApiClient.kt`, `net/WsClient.kt` — token refresh, REST, WebSocket
- `backup/` — password-derived encrypted backups, local/server sync, daily
  worker (primary device only)
- `call/` — CallManager, CallService foreground service, audio routing, call log
- `fcm/` — messaging service, notifications, inline reply
- `ui/screen/` — Compose screens (`ChatScreen`, `ConversationsScreen`,
  `CallsScreen`, `SettingsScreen`, call/camera/media screens)
- `ui/signal/` — bubbles, wallpaper, emoji/GIF/sticker panels, media viewer
  (`SecureWindow`/FLAG_SECURE), chat profile
- `ui/theme/` — WhatsApp-style light/dark palettes, chat themes, wallpapers
- `ui/util/` — `LinkMetadata` (URL normalisation, UA fallback, OG fetch),
  `DateTimeUtils` (last-seen copy), media/voice helpers

## UI and behaviour rules

- **WhatsApp parity** in both light and dark themes is the visual contract:
  exact WhatsApp copy, spacing, bubble shapes, header measurements, menu rows
  and system-bar colours. Chat header is a custom 56dp measured WhatsApp header
  (48dp back/avatar slots, 48/48/40dp video/voice/menu, 128dp title, 18sp title,
  fixed 16dp status container); full `last seen …` line uses 8.8sp and
  collapses after ~2.2s to short clock/Yesterday/weekday/date.
- All colours/typography must come from theme tokens so light/dark both work.
  Persisted `themeMode` must drive the whole UI, including call screens and
  system bars.
- Chat overflow menu `WhatsAppChatMenu`: 208dp wide, 12dp corners, 48dp
  text-only rows, divider + right arrow before "More", labels/order:
  `View contact`, `Search`, `Media, links and docs`, `Mute/Unmute notifications`,
  `Disappearing messages`, `Chat theme`, `More`; all actions wired.
- Link previews: `LinkMetadata.normalizeUrl` (including upper-case schemes like
  `Https://`) must be applied in `firstUrl`, raw-link taps, card taps and
  composer preview taps. URL-only bubbles swap to rich card, mixed text keeps
  caption above card; card max width 190dp, square image, title, description,
  domain/footer. Composer shows live preview; reply composer hides view-once
  thumbnail.
- View-once media uses `FLAG_SECURE`/`SecureWindow` screenshot and recording
  protection; opens via onMediaOpened/markViewOnceOpened.
- Lock screen opens with fingerprint/biometric first, PIN fallback.
- Video calls keep the screen awake.
- Pins sync across sender, receiver and all linked devices.
- Calls: foreground `CallService`, ringback/ringtone, audio output chooser,
  voice→video upgrade consent, auto-resend/reconnect; respect persisted theme
  and system bars.

## Media storage

Received media is copied into the WhatsApp-style public tree:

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

`MediaFolders.kt` owns the paths; `ReceivedMedia` saves incoming attachments.
Stickers and GIFs must stay out of the gallery.

## Testing rules

- Only use designated test accounts and devices for live device checks; never
  clear the primary test device's app data or alter unrelated accounts (do not
  touch `rupur`).
- Production checks must not corrupt existing chat history; test messages left
  in a test chat are acceptable if documented.
- Verify UI changes against the WhatsApp clone reference in both light and dark
  where applicable, capture screenshots, and check versionName/versionCode on
  device.
- Current unverified follow-ups are listed in `docs/REMAINING-WORK.md`
  (e.g. view-once `FLAG_SECURE` capture behaviour, full two-account read-tick
  reciprocity, secondary `DailyBackupWorker` skip/server 403 path).
