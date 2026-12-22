# NanuChat Android — Agent Instructions

## Versioning (mandatory)

Every feature addition, behaviour change, or bug fix must bump the app version in
`signal-poc/build.gradle` before the final build:

- **Feature** — bump `versionName` minor: `1.1` → `1.2`
- **Bug fix** — bump `versionName` patch: `1.1` → `1.1.1`
- Always increment `versionCode` by 1

The Settings → Help → Version row reads `BuildConfig.VERSION_NAME`, so the UI
updates automatically. Do not ship a build without a version bump.

## Build flavours

| Flavour | applicationId | Purpose |
|---------|---------------|---------|
| `primary` | `com.nanu.chat.signalpoc` | Dev/test client (Alice) |
| `clone`   | `com.nanu.chat.signalpoc.b` | Isolated test client (Bob) |
| `prod`    | `com.nanu.chat` | Signed release, fixed production server |

The production flavour must never display the backend URL in the UI. Server
settings are only shown for `primary` and `clone`.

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
