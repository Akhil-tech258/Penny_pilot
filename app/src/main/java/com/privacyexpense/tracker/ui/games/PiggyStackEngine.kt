package com.privacyexpense.tracker.ui.games

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

enum class CoinState {
    SWINGING,
    FALLING,
    BOUNCING
}

enum class PigEmotion {
    IDLE,
    HAPPY,
    ANGRY,
    NERVOUS,
    DIZZY
}

data class SparkParticle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var life: Float,
    var maxLife: Float,
    var radius: Float,
    var isGold: Boolean
)

data class LandedCoin(
    val x: Float,
    val y: Float,
    val angle: Float
)

data class PiggyGameEvents(
    val scored: Boolean = false,
    val bouncedOffPig: Boolean = false,
    val missedSettled: Boolean = false,
    val gameOver: Boolean = false
)

/**
 * Frame-time driven physics and game state for Piggy Stack.
 * All spatial coordinates and velocities are in dp / dp-per-second so gameplay
 * feels identical across screen densities.
 */
class PiggyStackEngine(
    initialHighScore: Int = 0,
    private val random: Random = Random.Default
) {
    companion object {
        const val COIN_RADIUS_DP = 26f
        const val SLOT_HALF_WIDTH_DP = 32f
        const val PIG_BODY_RX_DP = 68f
        const val PIG_BODY_RY_DP = 48f
        const val MAX_CHANCES = 3
        const val PIG_MOVE_AFTER_COINS = 5
        const val GRAVITY_DP = 2100f
        const val MAX_DT_SECONDS = 0.05f
    }

    var widthDp: Float = 360f
        private set
    var heightDp: Float = 640f
        private set

    var score: Int = 0
        private set
    var highScore: Int = initialHighScore
        private set
    var chancesLeft: Int = MAX_CHANCES
        private set
    var isGameOver: Boolean = false
        private set
    var isPaused: Boolean = false

    // Coin state
    var coinState: CoinState = CoinState.SWINGING
        private set
    var coinX: Float = 180f
        private set
    var coinY: Float = 96f
        private set
    var coinVx: Float = 0f
        private set
    var coinVy: Float = 0f
        private set
    var coinSpin: Float = 0f
        private set
    private var coinSpinVel: Float = 2.6f
    private var swingPhase: Float = 0f
    private var bounceTime: Float = 0f
    private var hasBouncedOffPig: Boolean = false

    // Pig state
    var pigX: Float = 180f
        private set
    var pigY: Float = 470f
        private set
    var pigSquash: Float = 0f
        private set
    var isPigBlinking: Boolean = false
        private set
    var pigEmotion: PigEmotion = PigEmotion.IDLE
        private set
    private var pigMovePhase: Float = 0f
    private var blinkCooldown: Float = 2.4f
    private var blinkRemaining: Float = 0f
    private var emotionTimer: Float = 0f

    val sparks = mutableListOf<SparkParticle>()
    val landedCoins = mutableListOf<LandedCoin>()

    val floorY: Float
        get() = (heightDp - 44f).coerceAtLeast(320f)

    val slotY: Float
        get() = pigY - PIG_BODY_RY_DP * 0.78f

    fun setViewport(wDp: Float, hDp: Float) {
        if (wDp <= 0f || hDp <= 0f) return
        val firstInit = widthDp == 360f && heightDp == 640f && score == 0 && chancesLeft == MAX_CHANCES
        widthDp = wDp
        heightDp = hDp
        pigY = (hDp * 0.74f).coerceIn(280f, floorY - PIG_BODY_RY_DP - 18f)
        if (firstInit || score < PIG_MOVE_AFTER_COINS) {
            pigX = wDp * 0.5f
        } else {
            pigX = pigX.coerceIn(PIG_BODY_RX_DP + 16f, wDp - PIG_BODY_RX_DP - 16f)
        }
        if (coinState == CoinState.SWINGING) {
            coinY = (hDp * 0.16f).coerceIn(72f, 130f)
            updateSwingingPosition()
        }
    }

    fun reset() {
        score = 0
        chancesLeft = MAX_CHANCES
        isGameOver = false
        isPaused = false
        pigMovePhase = 0f
        pigX = widthDp * 0.5f
        pigSquash = 0f
        pigEmotion = PigEmotion.IDLE
        emotionTimer = 0f
        sparks.clear()
        landedCoins.clear()
        spawnNextCoin()
    }

    fun dropCoin(): Boolean {
        if (isGameOver || isPaused || coinState != CoinState.SWINGING) return false
        coinState = CoinState.FALLING
        coinVx = 0f
        coinVy = 60f
        coinSpinVel = 9.5f
        hasBouncedOffPig = false
        bounceTime = 0f
        return true
    }

    fun step(rawDtSeconds: Float): PiggyGameEvents {
        if (isPaused || rawDtSeconds <= 0f) return PiggyGameEvents()
        val dt = rawDtSeconds.coerceAtMost(MAX_DT_SECONDS)
        var scored = false
        var bouncedOffPig = false
        var missedSettled = false
        var becameGameOver = false

        // Pig blink timer
        if (blinkRemaining > 0f) {
            blinkRemaining -= dt
            if (blinkRemaining <= 0f) {
                isPigBlinking = false
                blinkCooldown = 2.0f + random.nextFloat() * 2.4f
            }
        } else {
            blinkCooldown -= dt
            if (blinkCooldown <= 0f) {
                isPigBlinking = true
                blinkRemaining = 0.14f
            }
        }

        // Pig squash decay
        if (pigSquash > 0f) {
            pigSquash = max(0f, pigSquash - dt * 3.6f)
        }

        // Pig emotion timer
        if (emotionTimer > 0f) {
            emotionTimer = max(0f, emotionTimer - dt)
        }

        // Pig movement starts after 5 coins
        if (!isGameOver && score >= PIG_MOVE_AFTER_COINS) {
            val extra = score - PIG_MOVE_AFTER_COINS
            val pigSpeed = 1.4f + min(extra * 0.13f, 2.2f)
            pigMovePhase += pigSpeed * dt
            val maxAmp = max(0f, widthDp * 0.5f - PIG_BODY_RX_DP - 22f)
            val amp = min(maxAmp, 92f)
            pigX = widthDp * 0.5f + amp * sin(pigMovePhase)
        } else {
            pigX = widthDp * 0.5f
        }

        // Update sparks
        val sparkIter = sparks.iterator()
        while (sparkIter.hasNext()) {
            val s = sparkIter.next()
            s.life -= dt
            if (s.life <= 0f) {
                sparkIter.remove()
            } else {
                s.vy += GRAVITY_DP * 0.45f * dt
                s.x += s.vx * dt
                s.y += s.vy * dt
            }
        }

        if (isGameOver) {
            // Update passive emotion when no timed emotion is active
        if (isGameOver) {
            pigEmotion = PigEmotion.DIZZY
        } else if (emotionTimer <= 0f) {
            pigEmotion = when {
                coinState == CoinState.FALLING && coinY > pigY - 190f -> PigEmotion.NERVOUS
                chancesLeft == 1 -> PigEmotion.ANGRY
                else -> PigEmotion.IDLE
            }
        }

        return PiggyGameEvents()
        }

        when (coinState) {
            CoinState.SWINGING -> {
                val swingSpeed = 2.35f + min(score * 0.08f, 1.85f)
                swingPhase += swingSpeed * dt
                coinSpin += coinSpinVel * dt
                updateSwingingPosition()
            }

            CoinState.FALLING -> {
                coinVy += GRAVITY_DP * dt
                val prevY = coinY
                coinY += coinVy * dt
                coinSpin += coinSpinVel * dt

                // Check slot entry as coin crosses slotY
                val passedSlotBand = prevY <= slotY + 12f && coinY >= slotY - 4f
                if (passedSlotBand && abs(coinX - pigX) <= SLOT_HALF_WIDTH_DP) {
                    // Scored!
                    score += 1
                    if (score > highScore) {
                        highScore = score
                    }
                    pigSquash = 1f
                    pigEmotion = PigEmotion.HAPPY
                    emotionTimer = 0.85f
                    spawnSparks(pigX, slotY)
                    spawnNextCoin()
                    scored = true
                } else {
                    // Check collision with pig body outside the slot
                    val rx = PIG_BODY_RX_DP + COIN_RADIUS_DP * 0.62f
                    val ry = PIG_BODY_RY_DP + COIN_RADIUS_DP * 0.62f
                    val dx = coinX - pigX
                    val dy = coinY - pigY
                    val normDist = (dx * dx) / (rx * rx) + (dy * dy) / (ry * ry)
                    if (normDist <= 1f && coinY >= slotY - COIN_RADIUS_DP * 0.35f) {
                        bounceCoinOffPig(dx, dy)
                        pigEmotion = PigEmotion.ANGRY
                        emotionTimer = 1.15f
                        bouncedOffPig = true
                    } else if (coinY + COIN_RADIUS_DP >= floorY) {
                        coinY = floorY - COIN_RADIUS_DP
                        coinVy = -abs(coinVy) * 0.42f
                        coinVx = (random.nextFloat() - 0.5f) * 140f
                        coinState = CoinState.BOUNCING
                        pigEmotion = PigEmotion.ANGRY
                        emotionTimer = 1.15f
                        bounceTime = 0f
                    }
                }
            }

            CoinState.BOUNCING -> {
                bounceTime += dt
                coinVy += GRAVITY_DP * dt
                coinX += coinVx * dt
                coinY += coinVy * dt
                coinSpin += coinSpinVel * dt

                // Keep inside horizontal walls
                val minX = COIN_RADIUS_DP + 6f
                val maxX = (widthDp - COIN_RADIUS_DP - 6f).coerceAtLeast(minX)
                if (coinX < minX) {
                    coinX = minX
                    coinVx = abs(coinVx) * 0.65f
                } else if (coinX > maxX) {
                    coinX = maxX
                    coinVx = -abs(coinVx) * 0.65f
                }

                // Floor bounce
                if (coinY + COIN_RADIUS_DP >= floorY) {
                    coinY = floorY - COIN_RADIUS_DP
                    if (abs(coinVy) > 130f && bounceTime < 1.1f) {
                        coinVy = -abs(coinVy) * 0.42f
                        coinVx *= 0.76f
                        coinSpinVel *= 0.7f
                    } else {
                        // Settled on floor
                        landedCoins.add(LandedCoin(coinX, coinY, coinSpin))
                        if (landedCoins.size > 6) {
                            landedCoins.removeAt(0)
                        }
                        chancesLeft = max(0, chancesLeft - 1)
                        missedSettled = true
                        if (chancesLeft <= 0) {
                            isGameOver = true
                            pigEmotion = PigEmotion.DIZZY
                            becameGameOver = true
                        } else {
                            spawnNextCoin()
                        }
                    }
                }
            }
        }

        // Update passive emotion when no timed emotion is active
        if (isGameOver) {
            pigEmotion = PigEmotion.DIZZY
        } else if (emotionTimer <= 0f) {
            pigEmotion = when {
                coinState == CoinState.FALLING && coinY > pigY - 190f -> PigEmotion.NERVOUS
                chancesLeft == 1 -> PigEmotion.ANGRY
                else -> PigEmotion.IDLE
            }
        }

        return PiggyGameEvents(
            scored = scored,
            bouncedOffPig = bouncedOffPig,
            missedSettled = missedSettled,
            gameOver = becameGameOver
        )
    }

    private fun updateSwingingPosition() {
        val margin = COIN_RADIUS_DP + 20f
        val maxAmp = max(24f, widthDp * 0.5f - margin)
        val amp = min(maxAmp, widthDp * 0.36f)
        coinX = widthDp * 0.5f + amp * sin(swingPhase)
        coinY = (heightDp * 0.16f).coerceIn(72f, 130f)
    }

    private fun bounceCoinOffPig(dx: Float, dy: Float) {
        val len = hypot(dx, dy).coerceAtLeast(1f)
        var nx = dx / len
        var ny = dy / len
        if (abs(nx) < 0.25f) {
            nx = if (dx >= 0f) 0.35f else -0.35f
            val reLen = hypot(nx, ny)
            nx /= reLen
            ny /= reLen
        }
        val speed = hypot(coinVx, coinVy).coerceIn(360f, 920f)
        val dot = coinVx * nx + coinVy * ny
        coinVx = (coinVx - 2f * dot * nx) * 0.55f + nx * speed * 0.38f
        coinVy = ((coinVy - 2f * dot * ny) * 0.50f).coerceAtMost(-180f)
        coinSpinVel = if (coinVx >= 0f) 11f else -11f
        coinState = CoinState.BOUNCING
        hasBouncedOffPig = true
        bounceTime = 0f
        // Push slightly outside ellipse to prevent re-triggering
        coinX += nx * 8f
        coinY += ny * 8f
    }

    private fun spawnNextCoin() {
        coinState = CoinState.SWINGING
        coinVx = 0f
        coinVy = 0f
        coinSpinVel = 2.6f
        hasBouncedOffPig = false
        bounceTime = 0f
        updateSwingingPosition()
    }

    private fun spawnSparks(cx: Float, cy: Float) {
        val count = 14
        for (i in 0 until count) {
            val angle = -PI.toFloat() * (0.1f + 0.8f * (i.toFloat() / (count - 1))) +
                (random.nextFloat() - 0.5f) * 0.28f
            val speed = 150f + random.nextFloat() * 230f
            val maxLife = 0.32f + random.nextFloat() * 0.25f
            sparks.add(
                SparkParticle(
                    x = cx + (random.nextFloat() - 0.5f) * 18f,
                    y = cy,
                    vx = cos(angle) * speed,
                    vy = sin(angle) * speed - 40f,
                    life = maxLife,
                    maxLife = maxLife,
                    radius = 2.4f + random.nextFloat() * 2.6f,
                    isGold = i % 2 == 0
                )
            )
        }
    }
}
