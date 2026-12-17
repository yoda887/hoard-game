package com.example.game.engine

import com.example.data.LevelAttemptStats
import com.example.game.model.LevelRole

/**
 * Silent, bidirectional Dynamic Difficulty Adjustment (DDA) profile applied to a single level run.
 * Never surfaced to the player during play so every victory feels 100% earned.
 */
data class DdaAdjustment(
    val flowOffset: Float = 0f,          // -1.0 (gentle support) .. 0.0 (baseline) .. +1.0 (subtle challenge)
    val sunsetTimeScale: Float = 1f,     // >1 gives slightly more daylight; <1 slightly brisker sunset
    val wolfSpeedScale: Float = 1f,      // <1 softens wolf chase speed; >1 sharpens it
    val wolfSpawnDelayScale: Float = 1f, // >1 widens breathing room between wolf appearances
    val wolfLungeWindowSec: Float = 2.35f, // Reaction window before wolf scatters a sheep
    val gateFunnelScale: Float = 1f,     // >1 makes corral entrances slightly more forgiving
    val comboWindowScale: Float = 1f     // >1 extends combo chain timing window
)

/**
 * Computes bidirectional DDA parameters from empirical per-level attempt statistics
 * and recent win/loss streaks, keeping players in the flow channel without RNG unfairness.
 */
object DynamicDifficultyEngine {

    fun computeAdjustment(
        levelStats: LevelAttemptStats,
        globalConsecutiveLosses: Int,
        globalConsecutiveCleanWins: Int,
        levelRole: LevelRole
    ): DdaAdjustment {
        // Relief levels never ramp upward aggressively — they always preserve a rewarding breather.
        val lossPressure = maxOf(levelStats.consecutiveLosses, globalConsecutiveLosses)

        if (lossPressure >= 2) {
            // Smooth supportive ramp: kicks in gently at 2 losses, caps safely at 4+ losses
            val tier = (lossPressure - 1).coerceIn(1, 3)
            val offset = when (tier) {
                1 -> -0.35f
                2 -> -0.68f
                else -> -1.0f
            }
            return DdaAdjustment(
                flowOffset = offset,
                sunsetTimeScale = 1f + 0.06f * tier,        // 1.06x .. 1.18x daylight
                wolfSpeedScale = 1f - 0.045f * tier,        // 0.955x .. 0.865x wolf speed
                wolfSpawnDelayScale = 1f + 0.11f * tier,    // 1.11x .. 1.33x spawn spacing
                wolfLungeWindowSec = 2.35f + 0.28f * tier,  // 2.63s .. 3.19s reaction window
                gateFunnelScale = 1f + 0.09f * tier,        // 1.09x .. 1.27x corral gate funnel
                comboWindowScale = 1f + 0.07f * tier        // 1.07x .. 1.21x combo window
            )
        }

        if (levelRole != LevelRole.RELIEF && levelRole != LevelRole.ONBOARDING && globalConsecutiveCleanWins >= 2) {
            // Subtle upward mastery adjustment (capped conservatively at +9% so it never feels unfair)
            val tier = (globalConsecutiveCleanWins - 1).coerceIn(1, 2)
            val offset = if (tier == 1) 0.45f else 0.90f
            return DdaAdjustment(
                flowOffset = offset,
                sunsetTimeScale = 1f - 0.035f * tier,       // 0.965x .. 0.93x
                wolfSpeedScale = 1f + 0.045f * tier,        // 1.045x .. 1.09x
                wolfSpawnDelayScale = 1f - 0.07f * tier,    // 0.93x .. 0.86x
                wolfLungeWindowSec = 2.35f - 0.10f * tier,  // 2.25s .. 2.15s
                gateFunnelScale = 1f,
                comboWindowScale = 1f
            )
        }

        return DdaAdjustment()
    }

    /**
     * Flags empirical churn risk based on actual attempts per level rather than designer intuition.
     */
    fun isChurnRisk(stats: LevelAttemptStats): Boolean {
        if (stats.attempts < 3) return false
        val winRate = stats.victories.toFloat() / stats.attempts.toFloat()
        return winRate < 0.40f || stats.averageAttemptsPerWin() > 3.2f
    }
}
