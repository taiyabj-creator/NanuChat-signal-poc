package com.nanu.chat.signalpoc.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** WhatsApp delivery glyph states drawn as thin vector ticks, never font glyphs. */
enum class WaTickKind { Clock, Single, Double, Failed }

fun waTickKind(
    status: String,
    readAt: Long?,
    deliveredAt: Long? = null
): WaTickKind? = when (status) {
    "pending" -> WaTickKind.Clock
    "failed" -> WaTickKind.Failed
    "delivered" -> WaTickKind.Double
    "sent" -> if (readAt != null || deliveredAt != null) WaTickKind.Double else WaTickKind.Single
    else -> null
}

/**
 * WhatsApp's clock / single tick / double tick / failed glyph. The double tick
 * is two offset thin checks with round caps, matching the shipping client
 * (measured 17 x 11 dp, 1.6 dp stroke).
 */
@Composable
fun WaStatusTicks(
    kind: WaTickKind,
    tint: Color,
    modifier: Modifier = Modifier
) {
    when (kind) {
        WaTickKind.Clock -> Canvas(
            modifier = modifier.size(12.dp)
        ) {
            val u = 1.dp.toPx()
            val stroke = Stroke(width = 1.35f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = 4.6f * u
            drawCircle(color = tint, radius = radius, center = center, style = stroke)
            drawLine(
                color = tint,
                start = center,
                end = Offset(center.x, center.y - 2.6f * u),
                strokeWidth = 1.35f * u,
                cap = StrokeCap.Round
            )
            drawLine(
                color = tint,
                start = center,
                end = Offset(center.x + 2.0f * u, center.y + 0.8f * u),
                strokeWidth = 1.35f * u,
                cap = StrokeCap.Round
            )
        }

        WaTickKind.Single -> Canvas(
            modifier = modifier.size(width = 13.dp, height = 11.dp)
        ) {
            val u = 1.dp.toPx()
            val path = Path().apply {
                moveTo(1.2f * u, 5.9f * u)
                lineTo(4.3f * u, 8.9f * u)
                lineTo(11.3f * u, 1.7f * u)
            }
            drawPath(
                path = path,
                color = tint,
                style = Stroke(
                    width = 1.65f * u,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }

        WaTickKind.Double -> Canvas(
            modifier = modifier.size(width = 17.dp, height = 11.dp)
        ) {
            val u = 1.dp.toPx()
            val stroke = Stroke(
                width = 1.65f * u,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
            val left = Path().apply {
                moveTo(0.9f * u, 5.9f * u)
                lineTo(3.9f * u, 8.8f * u)
                lineTo(10.5f * u, 1.5f * u)
            }
            val right = Path().apply {
                moveTo(6.3f * u, 5.9f * u)
                lineTo(9.3f * u, 8.8f * u)
                lineTo(15.9f * u, 1.5f * u)
            }
            drawPath(left, color = tint, style = stroke)
            drawPath(right, color = tint, style = stroke)
        }

        WaTickKind.Failed -> Canvas(
            modifier = modifier.size(12.dp)
        ) {
            val u = 1.dp.toPx()
            val center = Offset(size.width / 2f, size.height / 2f)
            val stroke = Stroke(width = 1.35f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawCircle(color = tint, radius = 4.6f * u, center = center, style = stroke)
            drawLine(
                color = tint,
                start = Offset(center.x, center.y - 2.5f * u),
                end = Offset(center.x, center.y + 0.6f * u),
                strokeWidth = 1.35f * u,
                cap = StrokeCap.Round
            )
            drawCircle(
                color = tint,
                radius = 0.75f * u,
                center = Offset(center.x, center.y + 2.5f * u)
            )
        }
    }
}
