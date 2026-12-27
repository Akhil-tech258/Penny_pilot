package com.privacyexpense.tracker.ui.games

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.privacyexpense.tracker.ui.theme.PennyTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private const val PIGGY_PREFS_NAME = "piggy_stack_prefs"
private const val KEY_HIGH_SCORE = "piggy_stack_high_score"

@Composable
fun PiggyStackScreen(
    vibrationEnabled: Boolean,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val colors = PennyTheme.colors
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    val piggyPrefs = remember {
        context.getSharedPreferences(PIGGY_PREFS_NAME, Context.MODE_PRIVATE)
    }
    val engine = remember {
        PiggyStackEngine(initialHighScore = piggyPrefs.getInt(KEY_HIGH_SCORE, 0))
    }
    val feedback = remember(vibrationEnabled) {
        PiggyStackFeedback(context = context, vibrationEnabled = vibrationEnabled, scope = scope)
    }

    var frameTick by remember { mutableIntStateOf(0) }
    var hudScore by remember { mutableIntStateOf(engine.score) }
    var hudHighScore by remember { mutableIntStateOf(engine.highScore) }
    var hudChances by remember { mutableIntStateOf(engine.chancesLeft) }
    var hudGameOver by remember { mutableStateOf(engine.isGameOver) }
    var lastSavedHighScore by remember { mutableIntStateOf(engine.highScore) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> engine.isPaused = true
                Lifecycle.Event.ON_RESUME -> engine.isPaused = false
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (engine.isPaused) {
                    lastNanos = 0L
                } else {
                    if (lastNanos != 0L) {
                        val dt = (now - lastNanos) / 1_000_000_000f
                        val events = engine.step(dt)
                        hudScore = engine.score
                        hudHighScore = engine.highScore
                        hudChances = engine.chancesLeft
                        hudGameOver = engine.isGameOver
                        if (events.scored) {
                            feedback.playCoinIn()
                            if (engine.highScore > lastSavedHighScore) {
                                lastSavedHighScore = engine.highScore
                                piggyPrefs.edit().putInt(KEY_HIGH_SCORE, lastSavedHighScore).apply()
                            }
                        } else if (events.bouncedOffPig) {
                            feedback.playBounce()
                        }
                    }
                    lastNanos = now
                }
                frameTick++
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Full-screen game canvas
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { size ->
                    with(density) {
                        engine.setViewport(
                            wDp = size.width.toDp().value,
                            hDp = size.height.toDp().value
                        )
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures {
                        engine.dropCoin()
                    }
                }
        ) {
            // Read frameTick so Canvas invalidates every frame
            @Suppress("UNUSED_VARIABLE")
            val tick = frameTick

            val dpPx = density.density
            fun dpToPx(v: Float): Float = v * dpPx

            // Floor line
            val floorPx = dpToPx(engine.floorY)
            drawLine(
                color = colors.borderSubtle,
                start = Offset(dpToPx(20f), floorPx),
                end = Offset(size.width - dpToPx(20f), floorPx),
                strokeWidth = dpToPx(2f),
                cap = StrokeCap.Round
            )

            // Landed missed coins on floor
            engine.landedCoins.forEach { landed ->
                drawSpinningCoin(
                    cx = dpToPx(landed.x),
                    cy = dpToPx(landed.y),
                    radiusPx = dpToPx(PiggyStackEngine.COIN_RADIUS_DP),
                    spinRad = landed.angle,
                    goldColor = colors.gold,
                    outlineColor = colors.onGold,
                    isDark = colors.isDark
                )
            }

            // Piggy bank
            drawPiggyBank(
                cx = dpToPx(engine.pigX),
                cy = dpToPx(engine.pigY),
                rx = dpToPx(PiggyStackEngine.PIG_BODY_RX_DP),
                ry = dpToPx(PiggyStackEngine.PIG_BODY_RY_DP),
                slotHalfWidthPx = dpToPx(PiggyStackEngine.SLOT_HALF_WIDTH_DP),
                squash = engine.pigSquash,
                isBlinking = engine.isPigBlinking,
                emotion = engine.pigEmotion,
                peachColor = colors.peach,
                goldColor = colors.gold,
                outlineColor = colors.onPeach,
                slotInnerColor = if (colors.isDark) Color(0xFF0A0908) else Color(0xFF2B241D)
            )

            // Active swinging / falling / bouncing coin
            if (!engine.isGameOver) {
                drawSpinningCoin(
                    cx = dpToPx(engine.coinX),
                    cy = dpToPx(engine.coinY),
                    radiusPx = dpToPx(PiggyStackEngine.COIN_RADIUS_DP),
                    spinRad = engine.coinSpin,
                    goldColor = colors.gold,
                    outlineColor = colors.onGold,
                    isDark = colors.isDark
                )
            }

            // Sparks
            engine.sparks.forEach { s ->
                val alpha = (s.life / s.maxLife).coerceIn(0f, 1f)
                val sparkColor = (if (s.isGold) colors.gold else colors.peach).copy(alpha = alpha)
                drawCircle(
                    color = sparkColor,
                    radius = dpToPx(s.radius) * (0.5f + 0.5f * alpha),
                    center = Offset(dpToPx(s.x), dpToPx(s.y))
                )
            }
        }

        // Top HUD bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.surface)
                        .border(1.dp, colors.borderSubtle, CircleShape)
                ) {
                    Text(
                        text = "←",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Piggy Stack",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Best: $hudHighScore",
                        fontSize = 12.sp,
                        color = colors.textSecondary
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                // 3 chances dots
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (i in 0 until PiggyStackEngine.MAX_CHANCES) {
                        val active = i < hudChances
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(if (active) colors.gold else colors.borderSubtle)
                                .border(
                                    1.dp,
                                    if (active) colors.onGold.copy(alpha = 0.45f) else colors.borderSubtle,
                                    CircleShape
                                )
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "$hudScore",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.gold
                    )
                }
            }
        }

        // Subtle tap hint before first score
        if (!hudGameOver && hudScore == 0 && hudChances == PiggyStackEngine.MAX_CHANCES) {
            Text(
                text = "Tap anywhere to drop the coin into the slot",
                fontSize = 12.sp,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp)
            )
        }

        // Game Over overlay
        if (hudGameOver) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.scrim)
                    .clickable(enabled = true, onClick = {}),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 32.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(20.dp))
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Piggy Full!",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.textPrimary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Coins stacked: $hudScore",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.gold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "High Score: $hudHighScore",
                        fontSize = 13.sp,
                        color = colors.textSecondary
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Button(
                        onClick = {
                            engine.reset()
                            hudScore = 0
                            hudChances = PiggyStackEngine.MAX_CHANCES
                            hudGameOver = false
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.peach,
                            contentColor = colors.onPeach
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(text = "Play Again", fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onBack,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(text = "Back to Settings", color = colors.textPrimary)
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawSpinningCoin(
    cx: Float,
    cy: Float,
    radiusPx: Float,
    spinRad: Float,
    goldColor: Color,
    outlineColor: Color,
    isDark: Boolean
) {
    val scaleX = abs(cos(spinRad)).coerceAtLeast(0.18f)
    val rimColor = lerp(goldColor, outlineColor, 0.25f)
    val shineColor = if (isDark) Color(0xFFFFF3CC) else Color(0xFFFFF8E1)

    scale(scaleX = scaleX, scaleY = 1f, pivot = Offset(cx, cy)) {
        // Outer coin disc
        drawCircle(
            color = goldColor,
            radius = radiusPx,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = outlineColor.copy(alpha = 0.55f),
            radius = radiusPx,
            center = Offset(cx, cy),
            style = Stroke(width = radiusPx * 0.10f)
        )
        // Inner embossed ring
        drawCircle(
            color = rimColor.copy(alpha = 0.45f),
            radius = radiusPx * 0.72f,
            center = Offset(cx, cy),
            style = Stroke(width = radiusPx * 0.08f)
        )
        // Center highlight bar
        drawLine(
            color = shineColor.copy(alpha = 0.75f),
            start = Offset(cx, cy - radiusPx * 0.36f),
            end = Offset(cx, cy + radiusPx * 0.36f),
            strokeWidth = radiusPx * 0.14f,
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawPiggyBank(
    cx: Float,
    cy: Float,
    rx: Float,
    ry: Float,
    slotHalfWidthPx: Float,
    squash: Float,
    isBlinking: Boolean,
    emotion: PigEmotion,
    peachColor: Color,
    goldColor: Color,
    outlineColor: Color,
    slotInnerColor: Color
) {
    val squashWave = sin(squash * PI.toFloat()).coerceAtLeast(0f)
    val sx = 1f + 0.14f * squashWave
    val sy = 1f - 0.14f * squashWave
    val darkerPeach = lerp(peachColor, outlineColor, 0.18f)

    scale(scaleX = sx, scaleY = sy, pivot = Offset(cx, cy + ry)) {
        // Little feet
        val footW = rx * 0.24f
        val footH = ry * 0.32f
        drawRoundRect(
            color = darkerPeach,
            topLeft = Offset(cx - rx * 0.55f, cy + ry * 0.72f),
            size = Size(footW, footH),
            cornerRadius = CornerRadius(footW * 0.4f, footW * 0.4f)
        )
        drawRoundRect(
            color = darkerPeach,
            topLeft = Offset(cx + rx * 0.31f, cy + ry * 0.72f),
            size = Size(footW, footH),
            cornerRadius = CornerRadius(footW * 0.4f, footW * 0.4f)
        )

        // Curly tail on the left
        val tailPath = Path().apply {
            moveTo(cx - rx * 0.94f, cy)
            cubicTo(
                cx - rx * 1.18f, cy - ry * 0.25f,
                cx - rx * 1.24f, cy + ry * 0.25f,
                cx - rx * 1.05f, cy + ry * 0.12f
            )
        }
        drawPath(
            path = tailPath,
            color = darkerPeach,
            style = Stroke(width = rx * 0.08f, cap = StrokeCap.Round)
        )

        // Ears
        val earPathLeft = Path().apply {
            moveTo(cx - rx * 0.55f, cy - ry * 0.62f)
            lineTo(cx - rx * 0.72f, cy - ry * 1.08f)
            lineTo(cx - rx * 0.26f, cy - ry * 0.85f)
            close()
        }
        val earPathRight = Path().apply {
            moveTo(cx + rx * 0.55f, cy - ry * 0.62f)
            lineTo(cx + rx * 0.72f, cy - ry * 1.08f)
            lineTo(cx + rx * 0.26f, cy - ry * 0.85f)
            close()
        }
        drawPath(earPathLeft, color = darkerPeach)
        drawPath(earPathRight, color = darkerPeach)

        // Body
        drawOval(
            color = peachColor,
            topLeft = Offset(cx - rx, cy - ry),
            size = Size(rx * 2f, ry * 2f)
        )
        drawOval(
            color = outlineColor.copy(alpha = 0.40f),
            topLeft = Offset(cx - rx, cy - ry),
            size = Size(rx * 2f, ry * 2f),
            style = Stroke(width = rx * 0.045f)
        )

        // Top coin slot (wide: 32dp each side of center)
        val slotW = slotHalfWidthPx * 2f
        val slotH = ry * 0.19f
        val slotTop = cy - ry * 0.84f
        drawRoundRect(
            color = slotInnerColor,
            topLeft = Offset(cx - slotHalfWidthPx, slotTop),
            size = Size(slotW, slotH),
            cornerRadius = CornerRadius(slotH * 0.5f, slotH * 0.5f)
        )
        drawRoundRect(
            color = goldColor.copy(alpha = 0.65f),
            topLeft = Offset(cx - slotHalfWidthPx, slotTop),
            size = Size(slotW, slotH),
            cornerRadius = CornerRadius(slotH * 0.5f, slotH * 0.5f),
            style = Stroke(width = rx * 0.03f)
        )

        // Eyes + Expressions
        val eyeY = cy - ry * 0.12f
        val eyeOffsetX = rx * 0.38f
        val eyeRadius = rx * 0.075f
        val strokeW = rx * 0.048f

        when {
            emotion == PigEmotion.HAPPY -> {
                // Happy ^ ^ arcs + rosy cheeks
                for (sign in listOf(-1f, 1f)) {
                    val ex = cx + sign * eyeOffsetX
                    val arcPath = Path().apply {
                        moveTo(ex - eyeRadius * 1.2f, eyeY + eyeRadius * 0.3f)
                        quadraticTo(ex, eyeY - eyeRadius * 1.3f, ex + eyeRadius * 1.2f, eyeY + eyeRadius * 0.3f)
                    }
                    drawPath(arcPath, color = outlineColor, style = Stroke(width = strokeW, cap = StrokeCap.Round))
                    drawCircle(
                        color = Color(0xFFE57373).copy(alpha = 0.45f),
                        radius = rx * 0.11f,
                        center = Offset(cx + sign * rx * 0.56f, cy + ry * 0.12f)
                    )
                }
            }

            emotion == PigEmotion.ANGRY -> {
                // Furrowed angled eyebrows + narrowed eyes
                for (sign in listOf(-1f, 1f)) {
                    val ex = cx + sign * eyeOffsetX
                    drawCircle(color = outlineColor, radius = eyeRadius * 0.85f, center = Offset(ex, eyeY + eyeRadius * 0.15f))
                    drawLine(
                        color = outlineColor,
                        start = Offset(ex - sign * eyeRadius * 1.4f, eyeY - eyeRadius * 1.35f),
                        end = Offset(ex + sign * eyeRadius * 1.2f, eyeY - eyeRadius * 0.55f),
                        strokeWidth = strokeW * 1.1f,
                        cap = StrokeCap.Round
                    )
                }
            }

            emotion == PigEmotion.DIZZY -> {
                // X X eyes
                for (sign in listOf(-1f, 1f)) {
                    val ex = cx + sign * eyeOffsetX
                    val r = eyeRadius * 1.05f
                    drawLine(outlineColor, Offset(ex - r, eyeY - r), Offset(ex + r, eyeY + r), strokeWidth = strokeW, cap = StrokeCap.Round)
                    drawLine(outlineColor, Offset(ex - r, eyeY + r), Offset(ex + r, eyeY - r), strokeWidth = strokeW, cap = StrokeCap.Round)
                }
            }

            emotion == PigEmotion.NERVOUS -> {
                // Wide surprised O eyes
                for (sign in listOf(-1f, 1f)) {
                    val ex = cx + sign * eyeOffsetX
                    drawCircle(color = Color.White.copy(alpha = 0.9f), radius = eyeRadius * 1.45f, center = Offset(ex, eyeY))
                    drawCircle(color = outlineColor, radius = eyeRadius * 0.72f, center = Offset(ex, eyeY))
                }
            }

            isBlinking -> {
                drawLine(
                    color = outlineColor,
                    start = Offset(cx - eyeOffsetX - eyeRadius, eyeY),
                    end = Offset(cx - eyeOffsetX + eyeRadius, eyeY),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = outlineColor,
                    start = Offset(cx + eyeOffsetX - eyeRadius, eyeY),
                    end = Offset(cx + eyeOffsetX + eyeRadius, eyeY),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
            }

            else -> {
                drawCircle(color = outlineColor, radius = eyeRadius, center = Offset(cx - eyeOffsetX, eyeY))
                drawCircle(color = outlineColor, radius = eyeRadius, center = Offset(cx + eyeOffsetX, eyeY))
            }
        }

        // Snout
        val snoutRx = rx * 0.28f
        val snoutRy = ry * 0.24f
        val snoutCy = cy + ry * 0.20f
        drawOval(
            color = darkerPeach,
            topLeft = Offset(cx - snoutRx, snoutCy - snoutRy),
            size = Size(snoutRx * 2f, snoutRy * 2f)
        )
        drawCircle(
            color = outlineColor.copy(alpha = 0.65f),
            radius = snoutRx * 0.16f,
            center = Offset(cx - snoutRx * 0.36f, snoutCy)
        )
        drawCircle(
            color = outlineColor.copy(alpha = 0.65f),
            radius = snoutRx * 0.16f,
            center = Offset(cx + snoutRx * 0.36f, snoutCy)
        )

        // Mouth under snout reflecting emotion
        val mouthCy = snoutCy + snoutRy + ry * 0.12f
        val mouthW = rx * 0.20f
        when (emotion) {
            PigEmotion.HAPPY -> {
                val smilePath = Path().apply {
                    moveTo(cx - mouthW, mouthCy - ry * 0.03f)
                    quadraticTo(cx, mouthCy + ry * 0.18f, cx + mouthW, mouthCy - ry * 0.03f)
                }
                drawPath(smilePath, color = outlineColor, style = Stroke(width = strokeW, cap = StrokeCap.Round))
            }
            PigEmotion.ANGRY -> {
                val frownPath = Path().apply {
                    moveTo(cx - mouthW * 0.9f, mouthCy + ry * 0.10f)
                    quadraticTo(cx, mouthCy - ry * 0.10f, cx + mouthW * 0.9f, mouthCy + ry * 0.10f)
                }
                drawPath(frownPath, color = outlineColor, style = Stroke(width = strokeW, cap = StrokeCap.Round))
            }
            PigEmotion.NERVOUS -> {
                drawCircle(
                    color = outlineColor,
                    radius = rx * 0.065f,
                    center = Offset(cx, mouthCy + ry * 0.04f),
                    style = Stroke(width = strokeW * 0.85f)
                )
            }
            PigEmotion.DIZZY -> {
                val wavyPath = Path().apply {
                    moveTo(cx - mouthW * 0.85f, mouthCy + ry * 0.05f)
                    quadraticTo(cx - mouthW * 0.3f, mouthCy - ry * 0.06f, cx, mouthCy + ry * 0.05f)
                    quadraticTo(cx + mouthW * 0.3f, mouthCy + ry * 0.14f, cx + mouthW * 0.85f, mouthCy + ry * 0.03f)
                }
                drawPath(wavyPath, color = outlineColor, style = Stroke(width = strokeW, cap = StrokeCap.Round))
            }
            PigEmotion.IDLE -> {
                val gentleSmile = Path().apply {
                    moveTo(cx - mouthW * 0.65f, mouthCy)
                    quadraticTo(cx, mouthCy + ry * 0.09f, cx + mouthW * 0.65f, mouthCy)
                }
                drawPath(gentleSmile, color = outlineColor.copy(alpha = 0.75f), style = Stroke(width = strokeW * 0.85f, cap = StrokeCap.Round))
            }
        }
    }
}

/**
 * Compact Piggy icon button shown on every main screen to jump directly into Piggy Stack.
 */
@Composable
fun PiggyMiniIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = PennyTheme.colors
    Box(
        modifier = modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(colors.surface)
            .border(1.5.dp, colors.gold.copy(alpha = 0.75f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(30.dp)) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.54f
            val rx = size.width * 0.40f
            val ry = size.height * 0.32f
            val darkerPeach = lerp(colors.peach, colors.onPeach, 0.20f)

            // Ears
            val earLeft = Path().apply {
                moveTo(cx - rx * 0.55f, cy - ry * 0.55f)
                lineTo(cx - rx * 0.72f, cy - ry * 1.10f)
                lineTo(cx - rx * 0.22f, cy - ry * 0.82f)
                close()
            }
            val earRight = Path().apply {
                moveTo(cx + rx * 0.55f, cy - ry * 0.55f)
                lineTo(cx + rx * 0.72f, cy - ry * 1.10f)
                lineTo(cx + rx * 0.22f, cy - ry * 0.82f)
                close()
            }
            drawPath(earLeft, color = darkerPeach)
            drawPath(earRight, color = darkerPeach)

            // Head/Body
            drawOval(color = colors.peach, topLeft = Offset(cx - rx, cy - ry), size = Size(rx * 2f, ry * 2f))
            drawOval(
                color = colors.onPeach.copy(alpha = 0.45f),
                topLeft = Offset(cx - rx, cy - ry),
                size = Size(rx * 2f, ry * 2f),
                style = Stroke(width = 1.4.dp.toPx())
            )

            // Coin slot on top
            drawLine(
                color = colors.onPeach,
                start = Offset(cx - rx * 0.32f, cy - ry * 0.78f),
                end = Offset(cx + rx * 0.32f, cy - ry * 0.78f),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )

            // Eyes
            drawCircle(color = colors.onPeach, radius = rx * 0.10f, center = Offset(cx - rx * 0.36f, cy - ry * 0.12f))
            drawCircle(color = colors.onPeach, radius = rx * 0.10f, center = Offset(cx + rx * 0.36f, cy - ry * 0.12f))

            // Snout
            val sRx = rx * 0.30f
            val sRy = ry * 0.25f
            val sCy = cy + ry * 0.22f
            drawOval(color = darkerPeach, topLeft = Offset(cx - sRx, sCy - sRy), size = Size(sRx * 2f, sRy * 2f))
            drawCircle(color = colors.onPeach.copy(alpha = 0.7f), radius = sRx * 0.17f, center = Offset(cx - sRx * 0.36f, sCy))
            drawCircle(color = colors.onPeach.copy(alpha = 0.7f), radius = sRx * 0.17f, center = Offset(cx + sRx * 0.36f, sCy))
        }
    }
}
