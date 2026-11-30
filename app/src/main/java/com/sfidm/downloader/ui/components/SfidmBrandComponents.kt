package com.sfidm.downloader.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Vector Canvas recreation of the SFIDM diagonal cyber-circuit arrow logo (1000067612.jpg).
 */
@Composable
fun SfidmLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 32.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        fun sx(v: Float) = (v / 108f) * w
        fun sy(v: Float) = (v / 108f) * h

        // Deep blue shadow/outline behind the arrowhead
        val shadowPath = Path().apply {
            moveTo(sx(22f), sy(48f))
            lineTo(sx(20f), sy(88f))
            lineTo(sx(60f), sy(86f))
            lineTo(sx(48f), sy(74f))
            lineTo(sx(88f), sy(34f))
            lineTo(sx(74f), sy(20f))
            lineTo(sx(34f), sy(60f))
            close()
        }
        drawPath(
            path = shadowPath,
            color = Color(0xFF0A2458)
        )

        // Main diagonal cyan-to-royal-blue gradient arrow
        val arrowPath = Path().apply {
            moveTo(sx(26f), sy(52f))
            lineTo(sx(25f), sy(83f))
            lineTo(sx(56f), sy(82f))
            lineTo(sx(45f), sy(71f))
            lineTo(sx(86f), sy(30f))
            lineTo(sx(78f), sy(22f))
            lineTo(sx(37f), sy(63f))
            close()
        }
        drawPath(
            path = arrowPath,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF00F5D4),
                    Color(0xFF00BBF9),
                    Color(0xFF1D4ED8)
                ),
                start = Offset(sx(86f), sy(22f)),
                end = Offset(sx(25f), sy(83f))
            )
        )

        // Upper-left speed streaks
        val streakBrush = Brush.linearGradient(
            colors = listOf(Color(0xFF00F5D4), Color(0xFF0284C7)),
            start = Offset(sx(85f), sy(18f)),
            end = Offset(sx(28f), sy(75f))
        )

        // Streak 1 (outer upper-left long)
        drawLine(
            brush = streakBrush,
            start = Offset(sx(34f), sy(44f)),
            end = Offset(sx(50f), sy(28f)),
            strokeWidth = sx(3.4f),
            cap = StrokeCap.Butt
        )
        // Streak 2 (outer upper-left dash)
        drawLine(
            brush = streakBrush,
            start = Offset(sx(54f), sy(24f)),
            end = Offset(sx(63f), sy(15f)),
            strokeWidth = sx(3.4f),
            cap = StrokeCap.Butt
        )
        // Streak 3 (inner upper-left long)
        drawLine(
            brush = streakBrush,
            start = Offset(sx(42f), sy(50f)),
            end = Offset(sx(71f), sy(21f)),
            strokeWidth = sx(3.6f),
            cap = StrokeCap.Butt
        )

        // Lower-right speed streaks
        // Streak 4 (inner lower-right long)
        drawLine(
            brush = streakBrush,
            start = Offset(sx(54f), sy(62f)),
            end = Offset(sx(83f), sy(33f)),
            strokeWidth = sx(3.6f),
            cap = StrokeCap.Butt
        )
        // Streak 5 (outer lower-right long)
        drawLine(
            brush = streakBrush,
            start = Offset(sx(60f), sy(69f)),
            end = Offset(sx(76f), sy(53f)),
            strokeWidth = sx(3.4f),
            cap = StrokeCap.Butt
        )
        // Streak 6 (outer lower-right dash)
        drawLine(
            brush = streakBrush,
            start = Offset(sx(80f), sy(49f)),
            end = Offset(sx(89f), sy(40f)),
            strokeWidth = sx(3.4f),
            cap = StrokeCap.Butt
        )

        // Inner glowing circuit trace along shaft
        val circuitPath = Path().apply {
            moveTo(sx(79f), sy(27f))
            lineTo(sx(62f), sy(44f))
            lineTo(sx(56f), sy(44f))
            lineTo(sx(38f), sy(62f))
        }
        drawPath(
            path = circuitPath,
            color = Color(0xFFA7F3D0),
            style = Stroke(
                width = sx(2.0f),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

/**
 * Live glowing cyan speed waveform sparkline for the bottom Total Speed pill (1000067613.jpg).
 */
@Composable
fun SpeedSparkline(
    samples: List<Long>,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val points = if (samples.size >= 2) samples else listOf(0L, 0L, 0L, 0L, 0L, 0L)
        val maxVal = (points.maxOrNull() ?: 0L).coerceAtLeast(1L)
        val stepX = w / (points.size - 1).coerceAtLeast(1)

        val linePath = Path()
        val fillPath = Path()

        points.forEachIndexed { idx, value ->
            val x = idx * stepX
            val normalized = if (points.all { it == 0L }) {
                0.15f
            } else {
                (value.toFloat() / maxVal.toFloat()).coerceIn(0.1f, 0.92f)
            }
            val y = h - (normalized * h)
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, h)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
            if (idx == points.lastIndex) {
                fillPath.lineTo(x, h)
                fillPath.close()
            }
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0.35f),
                    Color.Transparent
                )
            )
        )

        drawPath(
            path = linePath,
            color = accentColor,
            style = Stroke(
                width = 2.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}
