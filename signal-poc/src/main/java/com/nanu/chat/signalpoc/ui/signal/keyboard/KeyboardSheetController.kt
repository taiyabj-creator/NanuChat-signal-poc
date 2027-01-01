package com.nanu.chat.signalpoc.ui.signal.keyboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter

/** Identifies one of our custom keyboards. Add one per sheet you ship. */
@Immutable
@JvmInline
value class KeyboardSheetKey(val value: String)

/** The keyboards a chat can offer in place of the system keyboard. */
object ChatKeyboards {
  val Emoji = KeyboardSheetKey("conversation.emoji")
  val Attachment = KeyboardSheetKey("conversation.attachment")
  val Sticker = KeyboardSheetKey("conversation.sticker")
}

/**
 * Single source of truth for "which keyboard is up".
 *
 * Stable so it can live in a ViewModel or be held by an Activity and passed
 * into composition.
 */
@Stable
class KeyboardSheetController(initialKeyboardHeightPx: Int = 0) {

  /** The sheet currently up, or null when none of ours is. */
  var current: KeyboardSheetKey? by mutableStateOf(null)
    private set

  /** Whether the system IME is up, read from the animation target. */
  var isSystemKeyboardVisible: Boolean by mutableStateOf(false)
    internal set

  /**
   * True while we asked for the IME in place of one of ours but it has not
   * settled yet. The sheet keeps its height during that gap.
   */
  var awaitingSystemKeyboard: Boolean by mutableStateOf(false)
    internal set

  /** Height our sheets should use. Replaced whenever a system IME is measured. */
  var keyboardHeightPx: Int by mutableIntStateOf(initialKeyboardHeightPx)
    internal set

  /**
   * How far the sheet has been dragged up past [keyboardHeightPx], as a
   * fraction of the available travel. WhatsApp lets you pull the emoji/GIF/
   * sticker panel up to inspect a taller grid; 0 means "keyboard height".
   */
  var expandFraction: Float by mutableFloatStateOf(0f)
    internal set

  /**
   * Pixels the sheet can grow before it reaches its maximum height. Set by
   * [KeyboardSheetScaffold] on every layout so drag gestures know their range.
   */
  internal var expandTravelPx: Float = 0f

  /** Drag handler: positive [deltaPx] grows the sheet (drag up). */
  fun dragSheetBy(deltaPx: Float) {
    if (expandTravelPx <= 0f) return
    expandFraction = (expandFraction - deltaPx / expandTravelPx).coerceIn(0f, 1f)
  }

  /** Snap the sheet back to keyboard height, used when it closes. */
  fun resetSheetHeight() {
    expandFraction = 0f
  }

  val isShowing: Boolean get() = current != null

  /**
   * True while a text field *inside* our sheet (the emoji search box) owns the
   * IME. In that case the sheet must stay up and slide above the IME instead of
   * being dismissed by the IME observer.
   */
  var sheetOwnsIme: Boolean by mutableStateOf(false)
    internal set

  fun show(key: KeyboardSheetKey) {
    reset(key)
  }

  fun hide() {
    sheetOwnsIme = false
    reset(null)
  }

  /** The in-sheet search field took focus: keep our sheet up above the IME. */
  fun keepSheetForIme() {
    sheetOwnsIme = true
  }

  /** The in-sheet search field gave up focus. */
  fun releaseSheetForIme() {
    sheetOwnsIme = false
  }

  /** Closes [key] if it is already up, otherwise swaps to it. */
  fun toggle(key: KeyboardSheetKey) {
    if (current == key) hide() else show(key)
  }

  /**
   * Puts our sheet away because the IME is coming up instead. Keeps the space
   * only if a sheet was actually up, so we never add phantom padding.
   */
  fun hideForSystemKeyboard() {
    reset(null, awaitingSystem = current != null)
  }

  private fun reset(key: KeyboardSheetKey?, awaitingSystem: Boolean = false) {
    awaitingSystemKeyboard = awaitingSystem
    // Every keyboard opens at the standard IME height; only an explicit drag
    // makes it taller.
    expandFraction = 0f
    current = key
  }
}

@Composable
fun rememberKeyboardSheetController(initialKeyboardHeightPx: Int = 0): KeyboardSheetController =
  remember { KeyboardSheetController(initialKeyboardHeightPx) }

private val ShowMotion = spring<IntSize>(
  dampingRatio = Spring.DampingRatioNoBouncy,
  stiffness = 700f
)

private val HideMotion = spring<IntSize>(
  dampingRatio = Spring.DampingRatioNoBouncy,
  stiffness = 3800f
)

private const val SYSTEM_KEYBOARD_ARRIVAL_TIMEOUT_MS = 1_000L

/**
 * Hosts chat content plus at most one custom keyboard sheet.
 *
 * Use it as the root of the chat screen, above the navigation bar inset:
 *
 *   KeyboardSheetScaffold(
 *     controller = controller,
 *     keyboardContent = { key -> when (key) { ChatKeyboards.Emoji -> EmojiSheet(); ... } }
 *   ) { MessageList(...) }
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun KeyboardSheetScaffold(
  controller: KeyboardSheetController,
  modifier: Modifier = Modifier,
  keyboardContent: @Composable (KeyboardSheetKey) -> Unit,
  content: @Composable () -> Unit
) {
  val density = LocalDensity.current
  val ime = WindowInsets.ime
  val imeTarget = WindowInsets.imeAnimationTarget

  // 1. Follow the IME measurement so sheets match it exactly.
  LaunchedEffect(imeTarget, density) {
    snapshotFlow { imeTarget.getBottom(density) }
      .filter { it > 0 }
      .collect { measured -> controller.keyboardHeightPx = measured }
  }

  // 2. The IME taking over hides our sheet, unless we just handed off to it,
  //    or a field inside our sheet (emoji search) intentionally owns the IME.
  LaunchedEffect(imeTarget, density) {
    snapshotFlow { imeTarget.getBottom(density) > 0 }
      .collect { visible ->
        controller.isSystemKeyboardVisible = visible
        if (visible && !controller.awaitingSystemKeyboard && !controller.sheetOwnsIme) {
          controller.hide()
        }
      }
  }

  // 3. Do not wait forever for an IME that may never arrive.
  LaunchedEffect(controller.awaitingSystemKeyboard) {
    if (controller.awaitingSystemKeyboard) {
      delay(SYSTEM_KEYBOARD_ARRIVAL_TIMEOUT_MS)
      controller.awaitingSystemKeyboard = false
    }
  }

  // 4. Clear the hand-off flag only once the IME has actually arrived.
  LaunchedEffect(ime, imeTarget, density) {
    snapshotFlow { ime.getBottom(density) == imeTarget.getBottom(density) && imeTarget.getBottom(density) > 0 }
      .filter { it }
      .collect { controller.awaitingSystemKeyboard = false }
  }

  val fallbackHeight = with(density) {
    // Fixed fallback used only before any system IME has ever been measured.
    // A typical phone keyboard is roughly this tall.
    280.dp.roundToPx()
  }

  val heightPx = if (controller.keyboardHeightPx > 0) controller.keyboardHeightPx else fallbackHeight

  val sheetVisible = controller.current != null || controller.awaitingSystemKeyboard

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    // WhatsApp lets the panel grow to roughly two thirds of the screen when
    // dragged up, leaving the newest messages visible above it.
    val expandedHeightPx = with(density) { (maxHeight * 0.66f).toPx() }
    val travelPx = (expandedHeightPx - heightPx).coerceAtLeast(0f)
    controller.expandTravelPx = travelPx

    val sheetHeightPx = heightPx + travelPx * controller.expandFraction

    Column(modifier = Modifier.fillMaxSize()) {
      Box(modifier = Modifier.weight(1f)) { content() }

      AnimatedVisibility(
        visible = sheetVisible,
        enter = expandVertically(animationSpec = ShowMotion),
        exit = shrinkVertically(animationSpec = HideMotion)
      ) {
        // While an in-sheet field owns the IME, slide the sheet above the system
        // keyboard instead of letting the keyboard cover it.
        val imeOffsetPx = if (controller.sheetOwnsIme) ime.getBottom(density) else 0
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(with(density) { sheetHeightPx.toDp() })
            .offset { IntOffset(0, -imeOffsetPx) }
            .navigationBarsPadding()
            .sheetDragHandle(controller)
            .sheetGrowOnScroll(controller)
        ) {
          val key = controller.current
          if (key != null) {
            keyboardContent(key)
          }
        }
      }
    }
  }
}

/**
 * WhatsApp also grows the panel when you swipe up through the sticker/GIF grid
 * and shrinks it again on the way down. The child list scrolls first; whatever
 * scroll it cannot use (because it sits at its end) is converted into panel
 * height instead of being wasted on overscroll.
 */
@Composable
private fun Modifier.sheetGrowOnScroll(controller: KeyboardSheetController): Modifier {
  val connection = remember(controller) {
    object : NestedScrollConnection {
      override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource
      ): Offset {
        if (source != NestedScrollSource.Drag || available.y == 0f) return Offset.Zero
        val canGrow = available.y < 0f && controller.expandFraction < 1f
        val canShrink = available.y > 0f && controller.expandFraction > 0f
        if (!canGrow && !canShrink) return Offset.Zero

        val before = controller.expandFraction
        controller.dragSheetBy(-available.y)
        val applied = controller.expandFraction - before
        if (applied == 0f) return Offset.Zero
        return Offset(0f, -applied * controller.expandTravelPx)
      }
    }
  }
  return this.nestedScroll(connection)
}
@Composable
private fun Modifier.sheetDragHandle(controller: KeyboardSheetController): Modifier {
  val density = LocalDensity.current
  val handleHeightPx = with(density) { 62.dp.toPx() }
  return this.pointerInput(controller, handleHeightPx) {
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false)
      // Only the handle area resizes the sheet. Returning here without
      // consuming leaves the rest of the sheet (emoji grid, GIFs, stickers)
      // free to handle its own vertical drags.
      if (down.position.y > handleHeightPx) return@awaitEachGesture
      var overSlop = 0f
      val dragStart = awaitVerticalTouchSlopOrCancellation(down.id) { change, over ->
        change.consume()
        overSlop = over
      } ?: return@awaitEachGesture
      controller.dragSheetBy(overSlop)
      drag(dragStart.id) { change ->
        val dragAmount = change.position.y - change.previousPosition.y
        change.consume()
        controller.dragSheetBy(dragAmount)
      }
    }
  }
}

/**
 * The imperative side: what a screen calls when the user taps things.
 *
 * Mirrors ChatInputController.kt. Hold one per chat screen, next to the
 * controller.
 */
class ChatKeyboardDriver(
  private val controller: KeyboardSheetController,
  private val ime: () -> SoftwareKeyboard,
) {

  /** True once the IME has been up at least once since the last toggle. */
  private var wasKeyboardVisibleBeforeToggle: Boolean = false

  /**
   * Tap on the emoji/sticker button.
   *
   * @param showSoftKeyOnHide whether closing the sheet should bring the IME
   *   back. Pass `wasKeyboardVisibleBeforeToggle` to match Signal exactly.
   */
  fun toggleInput(key: KeyboardSheetKey, showSoftKeyOnHide: Boolean = wasKeyboardVisibleBeforeToggle) {
    // If our sheet is up but the IME is on top of it, the user is looking at
    // the IME, so act on the IME instead of the hidden sheet.
    if (controller.current == key && !controller.isSystemKeyboardVisible) {
      if (showSoftKeyOnHide) showSoftkey() else controller.hide()
    } else {
      wasKeyboardVisibleBeforeToggle = controller.isSystemKeyboardVisible
      controller.show(key)
      ime().hide()
    }
  }

  /** Tap on the text field: hand over to the IME and focus the field. */
  fun showSoftkey() {
    controller.hideForSystemKeyboard()
    ime().show()
  }

  /** Tap on the message list: put everything away. */
  fun hideAll() {
    wasKeyboardVisibleBeforeToggle = false
    controller.releaseSheetForIme()
    controller.hide()
    ime().hide()
  }
}

/** Minimal seam so the driver is testable without an Android host. */
interface SoftwareKeyboard {
  fun show()
  fun hide()
}

@Composable
fun rememberSoftwareKeyboard(): SoftwareKeyboard {
  val keyboard = LocalSoftwareKeyboardController.current
  return remember(keyboard) {
    object : SoftwareKeyboard {
      override fun show() = keyboard?.show() ?: Unit
      override fun hide() = keyboard?.hide() ?: Unit
    }
  }
}