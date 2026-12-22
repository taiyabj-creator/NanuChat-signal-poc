package com.nanu.chat.signalpoc.ui.signal.actions

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ripple
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddReaction
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** One entry in the action bar. */
data class MessageAction(
  val id: String,
  val label: String,
  val icon: ImageVector,
  val enabled: Boolean = true,
  /** Delete and similar actions are tinted with the error color. */
  val destructive: Boolean = false,
  val onClick: () -> Unit
)

/**
 * Signal's action order. Build only the actions that apply to the message,
 * keeping this order. Reaction, Reply, and the first few stay inline; the rest
 * spill into overflow.
 *
 * @param isOutgoing controls Edit vs. Resend and Pin vs. Unpin, etc.
 * @param canEdit only your own, recent, non-deleted messages.
 */
fun defaultMessageActions(
  actions: MessageActionSet
): List<MessageAction> = buildList {
  actions.reply?.let(::add)
  if (actions.isOutgoing) actions.edit?.let(::add) else actions.resend?.let(::add)
  actions.save?.let(::add)
  actions.copy?.let(::add)
  actions.messageInfo?.let(::add)
  actions.multiSelect?.let(::add)
  if (actions.isPinned) actions.unpin?.let(::add) else actions.pin?.let(::add)
  if (actions.isStarred) actions.unstar?.let(::add) else actions.star?.let(::add)
  actions.delete?.let(::add)
}

/** Optional actions; null means "not applicable to this message". */
data class MessageActionSet(
  val isOutgoing: Boolean,
  val isPinned: Boolean = false,
  val isStarred: Boolean = false,
  val reply: MessageAction? = null,
  val edit: MessageAction? = null,
  val resend: MessageAction? = null,
  val save: MessageAction? = null,
  val copy: MessageAction? = null,
  val messageInfo: MessageAction? = null,
  val multiSelect: MessageAction? = null,
  val pin: MessageAction? = null,
  val unpin: MessageAction? = null,
  val star: MessageAction? = null,
  val unstar: MessageAction? = null,
  val delete: MessageAction? = null
)

object ActionBarDimens {
  val minButtonWidth = 80.dp
  val barHeight = 64.dp
  val cornerRadius = 18.dp
  val horizontalPadding = 8.dp
  val iconSize = 24.dp
  val labelSizeSp = 12
  val inlineLimit = 4
}

/**
 * WhatsApp's floating reaction pill, shown above the long-pressed bubble.
 *
 * The pill is white, softly shadowed, springs in from the bubble edge, and
 * offers the seven quick reactions plus "+" for the full picker. It lives in
 * the item's own layout (not an overlay), so every emoji is a real touch target
 * even when the pill overlaps the bubble.
 *
 * @param reactions all emoji already on the message (for display).
 * @param myReaction the current user's reaction on this message (empty if none).
 * @param onReaction called when an emoji (including "+") is tapped.
 */
@Composable
fun MessageActionBar(
  reactions: List<String> = emptyList(),
  myReaction: String = "",
  onReaction: (String) -> Unit = {},
  modifier: Modifier = Modifier
) {
  val scale = remember { Animatable(0.55f) }
  val alpha = remember { Animatable(0f) }
  LaunchedEffect(Unit) {
    launch {
      scale.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 700f))
    }
    alpha.animateTo(1f, tween(durationMillis = 110))
  }
  Box(
    modifier = modifier.graphicsLayer {
      scaleX = scale.value
      scaleY = scale.value
      this.alpha = alpha.value
    }
  ) {
    ReactionStrip(reactions = reactions, myReaction = myReaction, onReaction = onReaction)
  }
}

/**
 * WhatsApp's quick reactions, in its own order. The strip is a fixed set: it
 * never reorders itself based on what has already been reacted with, so every
 * message offers the same seven taps.
 */
val DefaultQuickReactions = listOf("❤️", "😂", "😮", "😢", "🙏", "👍", "🔥")

@Composable
private fun ActionButton(action: MessageAction, contentColor: Color) {
  val tint = when {
    !action.enabled -> contentColor.copy(alpha = 0.38f)
    action.destructive -> MaterialTheme.colorScheme.error
    else -> contentColor
  }

  Column(
    modifier = Modifier
      .widthIn(min = ActionBarDimens.minButtonWidth)
      .clip(RoundedCornerShape(12.dp))
      .clickable(enabled = action.enabled, onClick = action.onClick)
      .padding(vertical = 8.dp, horizontal = 4.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center
  ) {
    Icon(
      imageVector = action.icon,
      contentDescription = action.label,
      tint = tint,
      modifier = Modifier.size(ActionBarDimens.iconSize)
    )
    Spacer(Modifier.size(4.dp))
    Text(
      text = action.label,
      color = tint,
      fontSize = ActionBarDimens.labelSizeSp.sp,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      textAlign = TextAlign.Center
    )
  }
}

@Composable
private fun OverflowButton(actions: List<MessageAction>, contentColor: Color) {
  var expanded by remember { mutableStateOf(false) }

  Box {
    Column(
      modifier = Modifier
        .widthIn(min = ActionBarDimens.minButtonWidth)
        .clip(RoundedCornerShape(12.dp))
        .clickable { expanded = true }
        .padding(vertical = 8.dp, horizontal = 4.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center
    ) {
      Icon(
        imageVector = Icons.Filled.MoreVert,
        contentDescription = "More",
        tint = contentColor,
        modifier = Modifier.size(ActionBarDimens.iconSize)
      )
      Spacer(Modifier.size(4.dp))
      Text(
        text = "More",
        color = contentColor,
        fontSize = ActionBarDimens.labelSizeSp.sp
      )
    }

    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
      actions.forEach { action ->
        DropdownMenuItem(
          text = { Text(action.label) },
          onClick = {
            expanded = false
            action.onClick()
          },
          enabled = action.enabled,
          leadingIcon = {
            Icon(
              imageVector = action.icon,
              contentDescription = null,
              tint = if (action.destructive) MaterialTheme.colorScheme.error else Color.Unspecified
            )
          }
        )
      }
    }
  }
}

@Composable
private fun ReactionStrip(reactions: List<String>, myReaction: String, onReaction: (String) -> Unit) {
  val quick = DefaultQuickReactions

  Row(
    modifier = Modifier
      .shadow(
        elevation = 8.dp,
        shape = RoundedCornerShape(27.dp),
        ambientColor = Color.Black.copy(alpha = 0.20f),
        spotColor = Color.Black.copy(alpha = 0.26f)
      )
      .clip(RoundedCornerShape(27.dp))
      .background(Color.White)
      .border(0.5.dp, Color.Black.copy(alpha = 0.06f), RoundedCornerShape(27.dp))
      .padding(horizontal = 4.dp, vertical = 3.dp),
    horizontalArrangement = Arrangement.spacedBy(0.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    quick.forEach { emoji ->
      val chosen = myReaction == emoji
      val interaction = remember { MutableInteractionSource() }
      val pressed by interaction.collectIsPressedAsState()
      val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.82f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 900f),
        label = "reactionPress"
      )
      Box(
        modifier = Modifier
          .size(40.dp)
          .clip(RoundedCornerShape(50))
          .background(if (chosen) Color(0xFFE7F6EE) else Color.Transparent)
          .clickable(
            interactionSource = interaction,
            indication = ripple(bounded = true, radius = 20.dp)
          ) { onReaction(emoji) },
        contentAlignment = Alignment.Center
      ) {
        Text(
          text = emoji,
          fontSize = 22.sp,
          modifier = Modifier.graphicsLayer {
            scaleX = pressScale
            scaleY = pressScale
          }
        )
      }
    }
    // Divider, then the full-picker entry, like WhatsApp.
    Box(
      modifier = Modifier
        .padding(horizontal = 2.dp)
        .size(width = 1.dp, height = 24.dp)
        .background(Color(0xFFE3E6E8))
    )
    val plusInteraction = remember { MutableInteractionSource() }
    Box(
      modifier = Modifier
        .size(40.dp)
        .clip(RoundedCornerShape(50))
        .background(Color(0xFFF2F4F5))
        .clickable(
          interactionSource = plusInteraction,
          indication = ripple(bounded = true, radius = 20.dp)
        ) { onReaction("+") },
      contentAlignment = Alignment.Center
    ) {
      Icon(
        imageVector = Icons.Filled.AddReaction,
        contentDescription = "More reactions",
        tint = Color(0xFF54656F),
        modifier = Modifier.size(22.dp)
      )
    }
  }
}