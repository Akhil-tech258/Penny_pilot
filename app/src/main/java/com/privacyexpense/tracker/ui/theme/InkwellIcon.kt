package com.privacyexpense.tracker.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun InkwellToggle(
    isDark: Boolean,
    enabled: Boolean = true,
    onToggle: (centerInRoot: Offset) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = PennyTheme.colors
    var centerInRoot by remember { mutableStateOf(Offset.Zero) }

    // 0f = light (nearly empty), 1f = dark (nearly full)
    val levelAnim = remember { Animatable(if (isDark) 1f else 0f) }
    val wobbleAnim = remember { Animatable(0f) }
    val dropAnim = remember { Animatable(0f) }
    var wasDark by remember { mutableStateOf(isDark) }

    LaunchedEffect(isDark) {
        val target = if (isDark) 1f else 0f
        if (isDark && !wasDark) {
            dropAnim.snapTo(0f)
            dropAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 320, easing = CubicBezierEasing(0.3f, 0f, 0.8f, 1f))
            )
        } else {
            dropAnim.snapTo(0f)
        }
        wasDark = isDark

        wobbleAnim.snapTo(1f)
        levelAnim.animateTo(
            targetValue = target,
            animationSpec = tween(durationMillis = 1400, easing = CubicBezierEasing(0.22f, 0.85f, 0.36f, 1.0f))
        )
        wobbleAnim.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 350)
        )
    }

    val cdText = if (isDark) "Switch to light theme" else "Switch to dark theme"

    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                centerInRoot = Offset(
                    x = pos.x + coords.size.width / 2f,
                    y = pos.y + coords.size.height / 2f
                )
            }
            .semantics { contentDescription = cdText }
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                onToggle(centerInRoot)
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(24.dp)) {
            val w = size.width
            val h = size.height
            val strokePx = 1.8.dp.toPx()

            // Bottle outer silhouette: lipped rim -> short neck -> wide rounded body -> flat base
            val rimTop = h * 0.14f
            val neckTop = h * 0.22f
            val shoulderTop = h * 0.36f
            val bodyBottom = h * 0.90f

            val neckLeft = w * 0.36f
            val neckRight = w * 0.64f
            val rimLeft = w * 0.30f
            val rimRight = w * 0.70f
            val bodyLeft = w * 0.14f
            val bodyRight = w * 0.86f

            val bottlePath = Path().apply {
                // Start at top-left of rim
                moveTo(rimLeft, rimTop)
                lineTo(rimRight, rimTop)
                lineTo(rimRight, neckTop)
                lineTo(neckRight, neckTop)
                lineTo(neckRight, shoulderTop)
                // Right shoulder curve to body
                cubicTo(
                    w * 0.82f, h * 0.40f,
                    bodyRight, h * 0.48f,
                    bodyRight, h * 0.56f
                )
                lineTo(bodyRight, bodyBottom - h * 0.08f)
                // Bottom-right rounded corner
                arcTo(
                    rect = Rect(bodyRight - w * 0.12f, bodyBottom - h * 0.16f, bodyRight, bodyBottom),
                    startAngleDegrees = 0f,
                    sweepAngleDegrees = 90f,
                    forceMoveTo = false
                )
                lineTo(bodyLeft + w * 0.06f, bodyBottom)
                // Bottom-left rounded corner
                arcTo(
                    rect = Rect(bodyLeft, bodyBottom - h * 0.16f, bodyLeft + w * 0.12f, bodyBottom),
                    startAngleDegrees = 90f,
                    sweepAngleDegrees = 90f,
                    forceMoveTo = false
                )
                lineTo(bodyLeft, h * 0.56f)
                // Left shoulder curve to neck
                cubicTo(
                    bodyLeft, h * 0.48f,
                    w * 0.18f, h * 0.40f,
                    neckLeft, shoulderTop
                )
                lineTo(neckLeft, neckTop)
                lineTo(rimLeft, neckTop)
                close()
            }

            // Fill interior ink clipped to bottle shape
            val fillFrac = 0.16f + (0.66f * levelAnim.value)
            val bodyHeight = bodyBottom - shoulderTop
            val surfaceY = bodyBottom - (bodyHeight * fillFrac)
            val wobble = wobbleAnim.value * h * 0.045f
            val phase = levelAnim.value * 4f * PI.toFloat()

            val inkPath = Path().apply {
                moveTo(bodyLeft - 2f, bodyBottom + 2f)
                lineTo(bodyLeft - 2f, surfaceY)
                val steps = 20
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    val x = bodyLeft + (bodyRight - bodyLeft) * t
                    val y = surfaceY + sin(t * 2f * PI.toFloat() + phase) * wobble
                    lineTo(x, y)
                }
                lineTo(bodyRight + 2f, bodyBottom + 2f)
                close()
            }

            val inkColor = if (colors.isDark) colors.gold else colors.textPrimary
            clipPath(bottlePath) {
                drawPath(path = inkPath, color = inkColor.copy(alpha = 0.88f))
            }

            // Falling ink drop when switching to dark
            if (isDark && dropAnim.value in 0.02f..0.95f) {
                val dropY = (h * 0.04f) + (surfaceY - h * 0.04f) * dropAnim.value
                drawCircle(
                    color = colors.gold,
                    radius = w * 0.055f,
                    center = Offset(w * 0.50f, dropY)
                )
            }

            // Bottle outline
            drawPath(
                path = bottlePath,
                color = colors.textPrimary,
                style = Stroke(
                    width = strokePx,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )

            // Gold highlight on shoulder and rim
            val highlightPath = Path().apply {
                moveTo(w * 0.25f, h * 0.49f)
                cubicTo(w * 0.22f, h * 0.54f, w * 0.22f, h * 0.62f, w * 0.22f, h * 0.69f)
            }
            drawPath(
                path = highlightPath,
                color = colors.gold,
                style = Stroke(width = strokePx * 0.75f, cap = StrokeCap.Round)
            )
            drawLine(
                color = colors.gold,
                start = Offset(rimLeft + w * 0.06f, rimTop + strokePx * 0.9f),
                end = Offset(rimRight - w * 0.06f, rimTop + strokePx * 0.9f),
                strokeWidth = strokePx * 0.65f,
                cap = StrokeCap.Round
            )
        }
    }
}
