package com.privacyexpense.tracker.ui.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class PiggyStackEngineTest {

    @Test
    fun `coin aligned within 32dp slot scores and triggers sparks and squash`() {
        val engine = PiggyStackEngine(initialHighScore = 0, random = Random(42))
        engine.setViewport(360f, 640f)

        // Advance until swinging coin is near center (within 5dp of pigX)
        var aligned = false
        for (i in 0 until 300) {
            engine.step(0.016f)
            if (abs(engine.coinX - engine.pigX) <= 4f) {
                aligned = true
                break
            }
        }
        assertTrue("Coin should pass near center while swinging", aligned)
        assertTrue(engine.dropCoin())

        var scored = false
        for (i in 0 until 120) {
            val ev = engine.step(0.016f)
            if (ev.scored) {
                scored = true
                break
            }
        }
        assertTrue("Coin inside 32dp slot should score", scored)
        assertEquals(1, engine.score)
        assertEquals(1, engine.highScore)
        assertEquals(PiggyStackEngine.MAX_CHANCES, engine.chancesLeft)
        assertTrue("Pig should squash on score", engine.pigSquash > 0.5f)
        assertTrue("Sparks should spawn on score", engine.sparks.isNotEmpty())
        assertEquals("Pig should look HAPPY after catching coin", PigEmotion.HAPPY, engine.pigEmotion)
    }

    @Test
    fun `coin outside slot bounces off pig and costs a chance`() {
        val engine = PiggyStackEngine(initialHighScore = 2, random = Random(7))
        engine.setViewport(360f, 640f)

        // Wait until coin swings outside the 32dp slot but still over the 68dp pig body
        var positionedOnEdge = false
        for (i in 0 until 300) {
            engine.step(0.016f)
            val dx = abs(engine.coinX - engine.pigX)
            if (dx in (PiggyStackEngine.SLOT_HALF_WIDTH_DP + 6f)..(PiggyStackEngine.PIG_BODY_RX_DP - 4f)) {
                positionedOnEdge = true
                break
            }
        }
        assertTrue("Coin should swing over pig shoulder outside slot", positionedOnEdge)
        assertTrue(engine.dropCoin())

        var bounced = false
        var settled = false
        for (i in 0 until 300) {
            val ev = engine.step(0.016f)
            if (ev.bouncedOffPig) bounced = true
            if (ev.missedSettled) {
                settled = true
                break
            }
        }
        assertTrue("Coin hitting pig outside slot should bounce", bounced)
        assertTrue("Missed coin should eventually settle on floor", settled)
        assertEquals(0, engine.score)
        assertEquals(2, engine.highScore)
        assertEquals(PiggyStackEngine.MAX_CHANCES - 1, engine.chancesLeft)
        assertEquals(1, engine.landedCoins.size)
    }

    @Test
    fun `three misses end the game and reset restores chances`() {
        val engine = PiggyStackEngine(initialHighScore = 4, random = Random(9))
        engine.setViewport(360f, 640f)

        repeat(3) {
            // Wait until coin is well outside slot
            for (i in 0 until 300) {
                engine.step(0.016f)
                if (abs(engine.coinX - engine.pigX) > PiggyStackEngine.SLOT_HALF_WIDTH_DP + 15f) break
            }
            assertTrue(engine.dropCoin())
            for (i in 0 until 350) {
                val ev = engine.step(0.016f)
                if (ev.missedSettled) break
            }
        }

        assertEquals(0, engine.chancesLeft)
        assertTrue(engine.isGameOver)
        assertFalse("Cannot drop coin after game over", engine.dropCoin())

        engine.reset()
        assertFalse(engine.isGameOver)
        assertEquals(PiggyStackEngine.MAX_CHANCES, engine.chancesLeft)
        assertEquals(0, engine.score)
        assertEquals(4, engine.highScore)
    }

    @Test
    fun `pig stays centered before 5 coins and moves after 5 coins`() {
        val engine = PiggyStackEngine(initialHighScore = 0, random = Random(12))
        engine.setViewport(360f, 640f)
        val center = 180f

        // Score 5 coins
        repeat(5) {
            assertEquals(center, engine.pigX, 0.01f)
            for (i in 0 until 300) {
                engine.step(0.016f)
                if (abs(engine.coinX - engine.pigX) <= 4f) break
            }
            engine.dropCoin()
            for (i in 0 until 120) {
                if (engine.step(0.016f).scored) break
            }
        }

        assertEquals(5, engine.score)
        // Step forward; pig should now oscillate away from center
        repeat(20) { engine.step(0.016f) }
        assertNotEquals("Pig should move after 5 coins", center, engine.pigX, 0.5f)
    }

    @Test
    fun `paused engine ignores frame steps`() {
        val engine = PiggyStackEngine()
        engine.setViewport(360f, 640f)
        engine.step(0.016f)
        val xBeforePause = engine.coinX

        engine.isPaused = true
        engine.step(0.05f)
        assertEquals(xBeforePause, engine.coinX, 0.001f)
        assertFalse(engine.dropCoin())
    }
}
