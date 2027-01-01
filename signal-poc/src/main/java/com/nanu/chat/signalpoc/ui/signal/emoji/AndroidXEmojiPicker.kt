package com.nanu.chat.signalpoc.ui.signal.emoji

import android.content.Context
import android.view.ContextThemeWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.util.Consumer
import androidx.emoji2.emojipicker.EmojiPickerView
import androidx.emoji2.emojipicker.EmojiViewItem
import androidx.emoji2.emojipicker.RecentEmojiProvider
import com.nanu.chat.signalpoc.R
import com.nanu.chat.signalpoc.ui.theme.LocalNanuPalette

private const val PickerGridColumns = 9

/**
 * Wraps the official `androidx.emoji2:emoji2-emojipicker` view for Compose.
 *
 * The picker owns the category header, vertical emoji grid, skin-tone popup and
 * its sticky skin-tone preference. Recents are bridged to [EmojiRecents] so
 * they stay shared with the rest of NanuChat. Picks are reported through
 * [onPick] only; [RecentEmojiProvider.recordSelection] persists the recent.
 */
@Composable
fun AndroidXEmojiPicker(
  onPick: (String) -> Unit,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val darkTheme = LocalNanuPalette.current.isDark
  val currentOnPick = rememberUpdatedState(onPick)
  val pickerTheme = if (darkTheme) {
    R.style.NanuEmojiPickerTheme_Dark
  } else {
    R.style.NanuEmojiPickerTheme_Light
  }

  // Recreate the classic View when the app switches light/dark so its
  // ContextThemeWrapper picks up the matching colour attributes.
  key(darkTheme) {
    AndroidView(
      modifier = modifier,
      factory = { hostContext ->
        val themedContext = ContextThemeWrapper(hostContext, pickerTheme)
        EmojiPickerView(themedContext).apply {
          emojiGridColumns = PickerGridColumns
          setRecentEmojiProvider(NanuRecentEmojiProvider(themedContext.applicationContext))
          setOnEmojiPickedListener(
            Consumer<EmojiViewItem> { item -> currentOnPick.value(item.emoji) }
          )
        }
      },
      update = { view ->
        view.emojiGridColumns = PickerGridColumns
      }
    )
  }
}

/** Bridges the picker's recent-emoji hook to NanuChat's persisted history. */
private class NanuRecentEmojiProvider(private val context: Context) : RecentEmojiProvider {
  override suspend fun getRecentEmojiList(): List<String> = EmojiRecents.load(context)

  override fun recordSelection(emoji: String) {
    EmojiRecents.record(context, emoji)
  }
}
