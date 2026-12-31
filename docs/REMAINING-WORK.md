# NanuChat — Remaining Work and Verification Gaps

Status as of 29 December 2026 (Android `1.33.0` / `versionCode 69`).

The earlier P0–P3 backlog (emoji skin-tone variants, single reaction per user,
delete for me/everyone, notification grouping/unread badge, pin banner, chat
profile menu, media pager, etc.) is implemented in the current build; keep this
file focused on what is still open or not yet fully verified on device.

## Not yet verified on-device

- [ ] **View-once capture protection** — confirm `FLAG_SECURE` blocks
      screenshots and screen recording on the media viewer and clears/reveals
      correctly after the view-once item is opened/consumed.
- [ ] **Read-tick reciprocity** — verify full two-account read-tick behaviour
      when either account disables read receipts or hides online/last seen
      (both sender and receiver tick states, all linked devices).
- [ ] **Secondary-device backup gating** — confirm `DailyBackupWorker` skips on
      secondary devices and the server returns `403 NOT_PRIMARY_DEVICE` for
      upload/list/download/delete when attempted manually.
- [ ] **Primary device offline capture check** — Alice's test device was
      offline during the last pass; re-run any device checks that need both
      accounts simultaneously.
- [ ] **Bluetooth audio routing** — hardware unavailable during earlier call
      checks; verify Bluetooth headset routing when hardware is available.

## Follow-ups / polish

- [ ] Server backup list/restore directly from Settings (upload exists; verify
      restore entry points on both local and server backups).
- [ ] Confirm disappearing-message behaviour end-to-end across linked devices.
- [ ] Re-check WhatsApp header/menu/link-card parity after any future theme or
      typography change; keep light and dark captures for both.
- [ ] Keep `TERMS.md` in sync between the Android and server repositories when
      either copy changes.
