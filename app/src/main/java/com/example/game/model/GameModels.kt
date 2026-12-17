package com.example.game.model

import kotlin.math.atan2
import kotlin.math.hypot

data class Vec2(val x: Float = 0f, val z: Float = 0f) {
    operator fun plus(o: Vec2) = Vec2(x + o.x, z + o.z)
    operator fun minus(o: Vec2) = Vec2(x - o.x, z - o.z)
    operator fun times(s: Float) = Vec2(x * s, z * s)
    fun length(): Float = hypot(x, z)
    fun lengthSq(): Float = x * x + z * z
    fun normalized(): Vec2 {
        val len = length()
        return if (len > 0.0001f) Vec2(x / len, z / len) else Vec2(0f, 0f)
    }
    fun angleRad(): Float = atan2(x, z)
}

enum class GateSide { NORTH, SOUTH, EAST, WEST }

data class PenZone(
    val id: Int,
    val centerX: Float,
    val centerZ: Float,
    val halfWidth: Float,
    val halfDepth: Float,
    val gateSide: GateSide,
    val gateHalfWidth: Float,
    val capacity: Int
) {
    fun contains(x: Float, z: Float, margin: Float = 0.35f): Boolean {
        return x >= centerX - halfWidth + margin &&
            x <= centerX + halfWidth - margin &&
            z >= centerZ - halfDepth + margin &&
            z <= centerZ + halfDepth - margin
    }

    fun gateCenter(): Vec2 = when (gateSide) {
        GateSide.NORTH -> Vec2(centerX, centerZ - halfDepth)
        GateSide.SOUTH -> Vec2(centerX, centerZ + halfDepth)
        GateSide.EAST -> Vec2(centerX + halfWidth, centerZ)
        GateSide.WEST -> Vec2(centerX - halfWidth, centerZ)
    }

    fun gateOutwardNormal(): Vec2 = when (gateSide) {
        GateSide.NORTH -> Vec2(0f, -1f)
        GateSide.SOUTH -> Vec2(0f, 1f)
        GateSide.EAST -> Vec2(1f, 0f)
        GateSide.WEST -> Vec2(-1f, 0f)
    }

    fun gatePillars(): Pair<Vec2, Vec2> = when (gateSide) {
        GateSide.NORTH -> Pair(Vec2(centerX - gateHalfWidth, centerZ - halfDepth), Vec2(centerX + gateHalfWidth, centerZ - halfDepth))
        GateSide.SOUTH -> Pair(Vec2(centerX - gateHalfWidth, centerZ + halfDepth), Vec2(centerX + gateHalfWidth, centerZ + halfDepth))
        GateSide.WEST -> Pair(Vec2(centerX - halfWidth, centerZ - gateHalfWidth), Vec2(centerX - halfWidth, centerZ + gateHalfWidth))
        GateSide.EAST -> Pair(Vec2(centerX + halfWidth, centerZ - gateHalfWidth), Vec2(centerX + halfWidth, centerZ + gateHalfWidth))
    }
}

enum class ObstacleType { PINE, ROCK, FLOW_SPLITTER }

data class WorldObstacle(
    val x: Float,
    val z: Float,
    val radius: Float,
    val scale: Float,
    val rotationDeg: Float,
    val type: ObstacleType
)

class ShepherdEntity(
    var x: Float = 0f,
    var z: Float = 0f,
    var vx: Float = 0f,
    var vz: Float = 0f,
    var yawDeg: Float = 0f,
    var gallopPhase: Float = 0f,
    var whistleCooldown: Float = 0f
)

enum class DogMode { MANUAL, RECALL, COLLECTING, DRIVING, COMBING, INTERCEPTING }

class DogEntity(
    var x: Float = 2f,
    var z: Float = 2f,
    var vx: Float = 0f,
    var vz: Float = 0f,
    var yawDeg: Float = 0f,
    var runPhase: Float = 0f,
    var barkCooldown: Float = 0f,
    var recallTimer: Float = 0f,
    var mode: DogMode = DogMode.DRIVING,
    var combAngle: Float = 0f
)

/**
 * Heterogeneous flock archetypes from the Strömbom ANTS 2026 "Lead When Possible, Herd When Necessary" model.
 * Each archetype differentiates behavior purely through weight coefficients on the unified SheepEntity state.
 */
enum class SheepArchetype(
    val followerWeight: Float,
    val evaderWeight: Float,
    val cohesionWeight: Float,
    val socialInfluence: Float,
    val speedScale: Float,
    val scaleMultiplier: Float,
    val bonusScore: Int
) {
    STANDARD(
        followerWeight = 1.0f,
        evaderWeight = 1.0f,
        cohesionWeight = 1.0f,
        socialInfluence = 1.0f,
        speedScale = 1.0f,
        scaleMultiplier = 1.0f,
        bonusScore = 1
    ),
    LAMB(
        followerWeight = 1.15f,
        evaderWeight = 0.85f,
        cohesionWeight = 1.45f,
        socialInfluence = 0.55f,
        speedScale = 1.06f,
        scaleMultiplier = 0.74f,
        bonusScore = 1
    ),
    STUBBORN_RAM(
        followerWeight = 1.55f,
        evaderWeight = 0.36f,
        cohesionWeight = 0.72f,
        socialInfluence = 2.35f,
        speedScale = 0.92f,
        scaleMultiplier = 1.18f,
        bonusScore = 2
    ),
    GOLDEN_SHY(
        followerWeight = 1.25f,
        evaderWeight = 1.65f,
        cohesionWeight = 0.85f,
        socialInfluence = 0.85f,
        speedScale = 1.20f,
        scaleMultiplier = 0.98f,
        bonusScore = 3
    )
}

class SheepEntity(
    val id: Int,
    var x: Float,
    var z: Float,
    var vx: Float = 0f,
    var vz: Float = 0f,
    var yawDeg: Float = 0f,
    var hopPhase: Float = 0f,
    var isPenned: Boolean = false,
    var penId: Int = -1,
    var isLost: Boolean = false,
    var panicLevel: Float = 0f,
    var dangerTimer: Float = 0f,
    val woolTint: Float = 1f,
    val scale: Float = 1f,
    var wanderAngle: Float = 0f,
    var wanderTimer: Float = 1f,
    val archetype: SheepArchetype = SheepArchetype.STANDARD,
    var habituation: Float = 0f,
    var jamTimer: Float = 0f,
    var yieldTimer: Float = 0f,
    var contactPressure: Float = 0f
)

enum class WolfBehavior { PROWLING, TELEGRAPHING, SPRINTING, EXHAUSTED, FLEEING }

class WolfEntity(
    val id: Int,
    var x: Float,
    var z: Float,
    var vx: Float = 0f,
    var vz: Float = 0f,
    var yawDeg: Float = 0f,
    var runPhase: Float = 0f,
    var behavior: WolfBehavior = WolfBehavior.PROWLING,
    var fearMeter: Float = 0f,
    var targetSheepId: Int = -1,
    var lungeTimer: Float = 0f,
    var alive: Boolean = true,
    var stamina: Float = 1f,
    var telegraphTimer: Float = 0f,
    var telegraphDuration: Float = 1.0f,
    var exhaustTimer: Float = 0f,
    var targetDirX: Float = 0f,
    var targetDirZ: Float = 1f,
    var flankSign: Float = 1f,
    var hasTriggeredPanic: Boolean = false
)

enum class RingEffectType {
    BARK,
    WHISTLE,
    PENNED,
    WOLF_ALERT,
    GOLDEN_HORN,
    COMBO_BURST,
    PANIC_WAVE,
    INTERCEPT_BONUS,
    LEAD_AURA
}

class RingEffect(
    val x: Float,
    val z: Float,
    val type: RingEffectType,
    var age: Float = 0f,
    val maxAge: Float = 0.7f,
    val maxRadius: Float = 5.5f
)

class DustPuff(
    var x: Float,
    var y: Float,
    var z: Float,
    var vx: Float,
    var vy: Float,
    var vz: Float,
    var age: Float = 0f,
    val maxAge: Float = 0.55f,
    val baseScale: Float = 0.28f,
    val isGolden: Boolean = false
)

class ScorePopup(
    val id: Int,
    val x: Float,
    val z: Float,
    val label: String = "+1",
    val isCombo: Boolean = false,
    var age: Float = 0f,
    val maxAge: Float = 1.15f
)

data class ProjectedPenSign(
    val penId: Int,
    val screenX: Float,
    val screenY: Float,
    val count: Int,
    val capacity: Int,
    val visible: Boolean
)

data class ProjectedScorePopup(
    val id: Int,
    val screenX: Float,
    val screenY: Float,
    val progress: Float,
    val label: String = "+1",
    val isCombo: Boolean = false
)

enum class DefeatReason { WOLVES, NIGHTFALL }

enum class OnboardingHint { NONE, MOVE_JOYSTICKS, BARK_WOLF, TRY_BOOSTER }

enum class LevelRole { ONBOARDING, RISING, PEAK, RELIEF }

data class LevelConfig(
    val index: Int,
    val arcIndex: Int,
    val role: LevelRole,
    val targetDifficulty: Float, // 0.30..0.90 Sawtooth curve intensity
    val worldHalfX: Float,
    val worldHalfZ: Float,
    val sheepCount: Int,
    val pens: List<PenZone>,
    val obstacles: List<WorldObstacle>,
    val wolfFirstSpawnSec: Float,
    val wolfRespawnSec: Float,
    val wolfSpeed: Float,
    val maxSimultaneousWolves: Int,
    val sunsetDurationSec: Float,
    val threeStarTimeSec: Float,
    val boostersUnlocked: Boolean,
    val shepherdStart: Vec2,
    val dogStart: Vec2
) {
    val worldAspectRatio: Float
        get() = worldHalfX / worldHalfZ.coerceAtLeast(1f)
}

enum class CameraZoomMode { CLOSE, MEDIUM, WIDE }

enum class GamePhase { MENU, PLAYING, PAUSED, VICTORY, DEFEAT }

data class MinimapEntity(
    val normX: Float,
    val normZ: Float,
    val panicked: Boolean = false,
    val penned: Boolean = false
)

data class MinimapPen(
    val normX: Float,
    val normZ: Float,
    val normHalfW: Float,
    val normHalfD: Float,
    val count: Int,
    val capacity: Int
)

data class HudSnapshot(
    val levelIndex: Int = 0,
    val levelRole: LevelRole = LevelRole.ONBOARDING,
    val totalSheep: Int = 6,
    val pennedSheep: Int = 0,
    val lostSheep: Int = 0,
    val remainingActiveSheep: Int = 6,
    val wolvesChased: Int = 0,
    val activeWolfCount: Int = 0,
    val wolfDirectionAngleRad: Float? = null,
    val wolfNearbyWarning: Boolean = false,
    val elapsedSec: Float = 0f,
    val sunsetRemainingSec: Float = 70f,
    val sunsetDurationSec: Float = 70f,
    val duskProgress: Float = 0f,
    val comboCount: Int = 0,
    val comboTimerRatio: Float = 0f,
    val maxCombo: Int = 0,
    val boostersUnlocked: Boolean = false,
    val goldenHornActiveRatio: Float = 0f,
    val swiftGallopActiveRatio: Float = 0f,
    val boosterCharge: Float = 0f,
    val barkCooldownRatio: Float = 0f,
    val whistleCooldownRatio: Float = 0f,
    val defeatReason: DefeatReason = DefeatReason.WOLVES,
    val contextualHint: OnboardingHint = OnboardingHint.NONE,
    val statusBannerTextRes: Int? = null,
    val statusBannerIsAlert: Boolean = false,
    val starsEarned: Int = 3,
    val shepherdNorm: Vec2 = Vec2(0.5f, 0.5f),
    val dogNorm: Vec2 = Vec2(0.55f, 0.55f),
    val sheepDots: List<MinimapEntity> = emptyList(),
    val wolfDots: List<MinimapEntity> = emptyList(),
    val penBoxes: List<MinimapPen> = emptyList(),
    val fieldAspectRatio: Float = 16f / 9f,
    val projectedPenSigns: List<ProjectedPenSign> = emptyList(),
    val projectedPopups: List<ProjectedScorePopup> = emptyList()
)
