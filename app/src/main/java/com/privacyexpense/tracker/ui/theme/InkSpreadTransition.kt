package com.privacyexpense.tracker.ui.theme

import android.animation.ValueAnimator
import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

private fun areSystemAnimationsEnabled(context: Context): Boolean {
    if (!ValueAnimator.areAnimatorsEnabled()) return false
    val scale = try {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    } catch (_: Exception) {
        1f
    }
    return scale > 0f
}

private data class InkSeeds(
    val p1: Float,
    val p2: Float,
    val p3: Float,
    val dropletAngles: List<Float>,
    val dropletLeads: List<Float>,
    val dropletSizes: List<Float>
) {
    companion object {
        fun random(): InkSeeds {
            val r = Random(System.nanoTime())
            return InkSeeds(
                p1 = r.nextFloat() * 6.28f,
                p2 = r.nextFloat() * 6.28f,
                p3 = r.nextFloat() * 6.28f,
                dropletAngles = List(8) { r.nextFloat() * 2f * PI.toFloat() },
                dropletLeads = List(8) { 0.04f + r.nextFloat() * 0.11f },
                dropletSizes = List(8) { 0.014f + r.nextFloat() * 0.022f }
            )
        }
    }
}

@Composable
fun InkSpreadTransitionContainer(
    isDarkTheme: Boolean,
    onCommitThemeChange: () -> Unit,
    content: @Composable (triggerInkTransition: (origin: Offset, action: () -> Unit) -> Unit) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val captureLayer: GraphicsLayer = rememberGraphicsLayer()

    var isAnimating by remember { mutableStateOf(false) }
    var shouldCapture by remember { mutableStateOf(true) }
    var originOffset by remember { mutableStateOf(Offset.Zero) }
    var seeds by remember { mutableStateOf(InkSeeds.random()) }
    val progressAnim = remember { Animatable(0f) }

    val triggerTransition: (Offset, () -> Unit) -> Unit = { origin, action ->
        if (!isAnimating) {
            if (!areSystemAnimationsEnabled(context)) {
                action()
            } else {
                originOffset = origin
                seeds = InkSeeds.random()
                scope.launch {
                    // Record one clean frame of the old theme before flipping
                    shouldCapture = true
                    withFrameNanos { }
                    shouldCapture = false
                    isAnimating = true
                    progressAnim.snapTo(0f)
                    action()
                    progressAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = 1400,
                            easing = CubicBezierEasing(0.22f, 0.85f, 0.36f, 1.0f)
                        )
                    )
                    isAnimating = false
                    shouldCapture = true
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Underlying live content
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    if (shouldCapture) {
                        captureLayer.record {
                            this@drawWithContent.drawContent()
                        }
                    }
                    drawContent()
                }
        ) {
            content(triggerTransition)
        }

        // Old screen layer masked out with BlendMode.DstOut inside the expanding liquid ink path
        if (isAnimating) {
            val edgeColor = if (isDarkTheme) AccentGold else Color(0xFF2B241D)
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
            ) {
                val w = size.width
                val h = size.height
                val cx = if (originOffset == Offset.Zero) w * 0.9f else originOffset.x
                val cy = if (originOffset == Offset.Zero) h * 0.1f else originOffset.y

                val maxRadius = maxOf(
                    hypot(cx, cy),
                    hypot(w - cx, cy),
                    hypot(cx, h - cy),
                    hypot(w - cx, h - cy)
                ) * 1.18f

                val p = progressAnim.value
                val baseRadius = maxRadius * p

                val inkPath = buildLiquidInkPath(
                    cx = cx,
                    cy = cy,
                    baseRadius = baseRadius,
                    progress = p,
                    maxRadius = maxRadius,
                    seeds = seeds
                )

                // Draw old screen, then punch out the expanding ink region cleanly with DstOut
                drawLayer(captureLayer)
                drawPath(
                    path = inkPath,
                    color = Color.Black,
                    blendMode = BlendMode.DstOut
                )

                // Visible liquid ink line sweeping across the screen as the theme changes behind it
                if (p in 0.005f..0.985f) {
                    val fade = (1f - (p - 0.85f).coerceAtLeast(0f) / 0.15f).coerceIn(0f, 1f)
                    drawPath(
                        path = inkPath,
                        color = AccentGold.copy(alpha = 0.30f * fade),
                        style = Stroke(width = 16.dp.toPx())
                    )
                    drawPath(
                        path = inkPath,
                        color = edgeColor.copy(alpha = 0.90f * fade),
                        style = Stroke(width = 4.5.dp.toPx())
                    )
                    drawPath(
                        path = inkPath,
                        color = AccentGold.copy(alpha = 0.85f * fade),
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }
        }
    }
}

private fun buildLiquidInkPath(
    cx: Float,
    cy: Float,
    baseRadius: Float,
    progress: Float,
    maxRadius: Float,
    seeds: InkSeeds
): Path {
    val path = Path()
    if (baseRadius <= 0.5f) {
        path.addOval(androidx.compose.ui.geometry.Rect(cx - 1f, cy - 1f, cx + 1f, cy + 1f))
        return path
    }

    val points = 96
    val tendrilStrength = (1f - progress * 0.45f) * 0.26f
    for (i in 0 until points) {
        val angle = (i.toFloat() / points) * 2f * PI.toFloat()
        val noise = 0.50f * sin(angle * 3f + seeds.p1 + progress * 1.8f) +
            0.30f * cos(angle * 7f + seeds.p2 - progress * 2.4f) +
            0.20f * sin(angle * 13f + seeds.p3 + progress * 3.1f)
        val r = baseRadius * (1f + noise * tendrilStrength)
        val x = cx + cos(angle) * r
        val y = cy + sin(angle) * r
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()

    // Small droplets ahead of the leading edge
    if (progress in 0.04f..0.90f) {
        val dropletEnvelope = sin(progress * PI.toFloat())
        for (i in seeds.dropletAngles.indices) {
            val angle = seeds.dropletAngles[i]
            val dist = baseRadius + maxRadius * seeds.dropletLeads[i] * dropletEnvelope
            val r = maxRadius * seeds.dropletSizes[i] * dropletEnvelope
            if (r > 2f) {
                val dx = cx + cos(angle) * dist
                val dy = cy + sin(angle) * dist
                path.addOval(androidx.compose.ui.geometry.Rect(dx - r, dy - r, dx + r, dy + r))
            }
        }
    }

    return path
}
