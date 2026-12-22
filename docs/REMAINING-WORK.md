# NanuChat — remaining work, by priority

Status legend: `[ ]` todo · `[~]` in progress · `[x]` done & device-verified

## P0 — broken behaviour users hit every session

### 1. Emoji keyboard
- [ ] Tapping an emoji inserts every skin-tone variant (e.g. 🤙 → 6 emoji).
      Root cause: `emoji_data.json` stores variants as an **array per cell**;
      the loader concatenates them into one string.
- [ ] Cursor position wrong / text inserted at the end instead of at the caret;
      backspace ignores the caret.
- [ ] Categories share one scroll state, so scrolling one page scrolls all.
- [ ] No way to slide between categories or to reach skin-tone variants.

### 2. Reactions
- [ ] One reaction per user per message (currently every emoji is kept).
- [ ] Message must deselect after the reaction is sent.
- [ ] Quick-reaction strip reorders itself from existing reactions; it must be
      the fixed default set.
- [ ] Reacting needs a notification to the message author.
- [ ] Single pick from the full picker must close the picker (partly works).

### 3. Delete
- [ ] Delete icon must offer "Delete for me" / "Delete for everyone" for the
      sender, with a confirmation for both.

## P1 — notifications, presence, unread state

- [ ] One notification per sender, prefixed with the number of new messages;
      no duplicate banners for the same conversation.
- [ ] Notifications cleared when the chat opens (id mismatch today).
- [ ] Unread count badge on the conversation row; cleared once read.
- [ ] No notifications while that chat is on screen (exists) including reactions.
- [ ] Leaving the app (not killing it) must mark the user offline.

## P2 — media

- [ ] Full-screen media pager (swipe between photos).
- [ ] Multi-select photos when sending.
- [ ] Standard / HD quality choice when sending, WhatsApp-style.

## P3 — navigation & misc

- [ ] Pin actually works + visible pinned banner; pinned messages list.
- [ ] Tapping the peer name opens a WhatsApp-style menu with the options that
      exist in NanuChat (view profile, media, search, mute, …).
- [ ] Swipe-to-reply should focus the composer and open the keyboard.
- [ ] Server backup: list + restore directly from the server (upload exists).
