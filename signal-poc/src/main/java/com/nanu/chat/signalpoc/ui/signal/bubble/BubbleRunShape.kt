package com.nanu.chat.signalpoc.ui.signal.bubble

import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * WhatsApp bubble geometry, measured from the shipping Android client.
 *
 * Every bubble has an ~11dp radius. The *first* bubble of a run carries a small
 * tail on the sender's top corner (incoming top-left, outgoing top-right): a
 * short spout that protrudes 7dp into the side gutter and merges into the body
 * about 11dp down. Later bubbles in the same run are plain rounded rectangles.
 *
 * The bubble's layout bounds always include a 7dp transparent gutter on the
 * sender's side so tailed and plain bubbles keep the same body alignment while
 * the tail can protrude into the gutter without drawing outside its bounds.
 */
object BubbleDimens {
  /** WhatsApp's bubble corner radius. */
  val cornerRadius = 11.dp

  /** How far the top-corner tail protrudes into the side gutter. */
  val tailWidth = 7.dp

  /** Gap between consecutive bubbles in one run. */
  val runInset = 3.dp

  /**
   * Total gap above the first bubble of a run (a different sender, a >5 minute
   * pause, or a day change). The LazyColumn's own [runInset] spacing is part
   * of this total, so the item only adds the remainder.
   */
  val runGap = 10.dp

  /** Breathing room on both sides of a day chip. */
  val headerGap = 10.dp

  /** Body copy inset from the bubble body edge. */
  val horizontalPaddingStart = 10.dp
  val horizontalPaddingEnd = 9.dp
  val horizontalPadding = horizontalPaddingStart

  // Measured against WhatsApp: its text view is ~28.7dp tall for one line
  // with line-to-line pitch ~27sp and only ~2dp bubble padding. Compose's
  // first line uses font metrics (~19dp) and adds the lineHeight only on
  // subsequent lines, so the vertical padding carries the remainder while
  // the bubble text style uses a 27sp lineHeight for multi-line parity.
  val topPadding = 7.5.dp
  val bottomPadding = 7.5.dp

  /** The footer overlaps the body slightly so time + ticks hug the corner. */
  val footerTopMargin = (-4).dp
  val footerBottomMargin = (-3).dp

  /** WhatsApp lets bubbles sit close to the screen edge (~10dp gutter). */
  val edgeMargin = 10.dp

  /**
   * Hard lane kept between a bubble and the opposite column. An incoming
   * bubble never reaches into the right lane, an outgoing one never reaches
   * into the left lane, so a long paragraph still leaves a visible channel
   * between the two sides instead of running into the other column.
   */
  val sideLane = 20.dp

  /**
   * Maximum width of the bubble container, including the 7dp sender-side tail
   * gutter: the visible body is therefore ~286dp, matching WhatsApp's measured
   * 286dp body cap on a 360dp-wide layout.
   */
  val maxTextWidth = 300.dp
}

/** Where a message sits inside a run of consecutive messages from one author. */
enum class BubbleRunPosition {
  Alone,
  Start,
  Middle,
  End
}

/** True when this message opens its run and therefore carries the top-corner tail. */
fun BubbleRunPosition.hasTail(): Boolean =
  this == BubbleRunPosition.Alone || this == BubbleRunPosition.Start

/**
 * Returns the shape for one message.
 *
 * [radiusPx] and [tailWidthPx] are supplied in pixels because [GenericShape]
 * receives the measured size in pixels. For incoming bubbles the body starts
 * at `x = tailWidthPx`; for outgoing bubbles the body ends at
 * `x = width - tailWidthPx`. That gutter is transparent for plain bubbles
 * (Middle/End) and filled by the spout for the first bubble in a run.
 */
fun bubbleShape(
  outgoing: Boolean,
  position: BubbleRunPosition,
  radiusPx: Float,
  tailWidthPx: Float
): Shape {
  val hasTail = position.hasTail()
  return GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    val gutter = tailWidthPx.coerceIn(0f, w / 3f)
    val bodyWidth = (w - gutter).coerceAtLeast(0f)
    val r = radiusPx.coerceAtMost(minOf(bodyWidth, h) / 2f).coerceAtLeast(0f)
    val tip = (gutter * 0.35f).coerceAtLeast(0f)
    val joinY = (radiusPx * 0.9f).coerceAtMost(h)
    val drawTail = hasTail && gutter > 0f && tip > 0f &&
      h >= joinY + r * 0.5f && bodyWidth >= r * 1.5f

    if (!outgoing) {
      val left = gutter
      val right = w
      if (!drawTail) {
        moveTo(left + r, 0f)
        lineTo(right - r, 0f)
        quadraticBezierTo(right, 0f, right, r)
        lineTo(right, h - r)
        quadraticBezierTo(right, h, right - r, h)
        lineTo(left + r, h)
        quadraticBezierTo(left, h, left, h - r)
        lineTo(left, r)
        quadraticBezierTo(left, 0f, left + r, 0f)
      } else {
        // Tail on the top-left: rounded tip at the gutter, spout curves down
        // into the body's left edge.
        moveTo(tip, 0f)
        lineTo(right - r, 0f)
        quadraticBezierTo(right, 0f, right, r)
        lineTo(right, h - r)
        quadraticBezierTo(right, h, right - r, h)
        lineTo(left + r, h)
        quadraticBezierTo(left, h, left, h - r)
        lineTo(left, joinY)
        quadraticBezierTo(left, tip, 0f, tip)
        quadraticBezierTo(0f, 0f, tip, 0f)
      }
    } else {
      val left = 0f
      val right = w - gutter
      if (!drawTail) {
        moveTo(left + r, 0f)
        lineTo(right - r, 0f)
        quadraticBezierTo(right, 0f, right, r)
        lineTo(right, h - r)
        quadraticBezierTo(right, h, right - r, h)
        lineTo(left + r, h)
        quadraticBezierTo(left, h, left, h - r)
        lineTo(left, r)
        quadraticBezierTo(left, 0f, left + r, 0f)
      } else {
        // Mirror image: tail on the top-right.
        moveTo(left + r, 0f)
        lineTo(w - tip, 0f)
        quadraticBezierTo(w, 0f, w, tip)
        quadraticBezierTo(right, tip, right, joinY)
        lineTo(right, h - r)
        quadraticBezierTo(right, h, right - r, h)
        lineTo(left + r, h)
        quadraticBezierTo(left, h, left, h - r)
        lineTo(left, r)
        quadraticBezierTo(left, 0f, left + r, 0f)
      }
    }
    close()
  }
}

/**
 * Assigns a [BubbleRunPosition] to every message in display order.
 *
 * A run breaks on: different author, different direction, a day change, more
 * than five minutes between messages, or any non-text message. A reply also
 * breaks the run because the quote visually separates the bubble.
 */
fun <T> assignRunPositions(
  items: List<T>,
  author: (T) -> Long,
  outgoing: (T) -> Boolean,
  timestamp: (T) -> Long,
  breaksRun: (T) -> Boolean = { false },
  dayChanged: (T, T) -> Boolean = { _, _ -> false },
  maxGapMs: Long = 5 * 60 * 1_000L
): List<BubbleRunPosition> {
  if (items.isEmpty()) return emptyList()

  val sameRun = BooleanArray(items.size)
  for (i in 1 until items.size) {
    val previous = items[i - 1]
    val current = items[i]
    sameRun[i] =
      author(previous) == author(current) &&
        outgoing(previous) == outgoing(current) &&
        !breaksRun(current) &&
        !dayChanged(previous, current) &&
        timestamp(current) - timestamp(previous) <= maxGapMs
  }

  return items.indices.map { index ->
    val hasBefore = index > 0 && sameRun[index]
    val hasAfter = index < items.lastIndex && sameRun[index + 1]
    when {
      hasBefore && hasAfter -> BubbleRunPosition.Middle
      hasBefore -> BubbleRunPosition.End
      hasAfter -> BubbleRunPosition.Start
      else -> BubbleRunPosition.Alone
    }
  }
}
