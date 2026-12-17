package com.example.game.model

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * 10-level Sawtooth Difficulty Curve grouped into two 5-stage arcs:
 *
 * Arc 1 («Солнечные холмы», Levels 1–5):
 *   L1 (30% ONBOARDING) -> L2 (45% ONBOARDING) -> L3 (60% ONBOARDING) -> L4 (72% RISING) -> L5 (85% PEAK)
 *
 * Arc 2 («Высокогорье», Levels 6–10):
 *   L6 (35% RELIEF — deliberate mastery breather!) -> L7 (52% RISING) -> L8 (68% RISING) -> L9 (78% RISING) -> L10 (90% PEAK)
 *
 * Every level generates a rectangular pasture whose aspect ratio (worldHalfX / worldHalfZ)
 * matches the device's screen aspect ratio while preserving the same playable area.
 */
object LevelCatalog {

    const val TOTAL_LEVELS = 10
    const val DEFAULT_ASPECT_RATIO = 16f / 9f
    const val MIN_ASPECT_RATIO = 0.65f
    const val MAX_ASPECT_RATIO = 2.65f

    private val levelCache = HashMap<Long, LevelConfig>()

    val levels: List<LevelConfig> by lazy {
        List(TOTAL_LEVELS) { getLevel(it, DEFAULT_ASPECT_RATIO) }
    }

    fun clampAspectRatio(aspectRatio: Float): Float {
        if (!aspectRatio.isFinite() || aspectRatio <= 0f) return DEFAULT_ASPECT_RATIO
        return aspectRatio.coerceIn(MIN_ASPECT_RATIO, MAX_ASPECT_RATIO)
    }

    fun getLevel(index: Int, aspectRatio: Float = DEFAULT_ASPECT_RATIO): LevelConfig {
        val clampedIndex = index.coerceIn(0, TOTAL_LEVELS - 1)
        val clampedAspect = clampAspectRatio(aspectRatio)
        val aspectBucket = (clampedAspect * 100f).roundToInt()
        val cacheKey = (clampedIndex.toLong() shl 16) or (aspectBucket.toLong() and 0xFFFFL)
        synchronized(levelCache) {
            levelCache[cacheKey]?.let { return it }
        }
        val effectiveAspect = aspectBucket / 100f
        val created = when (clampedIndex) {
            0 -> createArc1L1QuietDawn(effectiveAspect)
            1 -> createArc1L2MeadowVoice(effectiveAspect)
            2 -> createArc1L3SunsetValley(effectiveAspect)
            3 -> createArc1L4StoneFord(effectiveAspect)
            4 -> createArc1L5WolfPassPeak(effectiveAspect)
            5 -> createArc2L6ClearGladeRelief(effectiveAspect)
            6 -> createArc2L7WindySlope(effectiveAspect)
            7 -> createArc2L8TwinStreams(effectiveAspect)
            8 -> createArc2L9DarkPinewood(effectiveAspect)
            else -> createArc2L10SunsetSummitPeak(effectiveAspect)
        }
        synchronized(levelCache) {
            if (levelCache.size > 60) levelCache.clear()
            levelCache[cacheKey] = created
        }
        return created
    }

    private fun buildPerimeterPines(halfX: Float, halfZ: Float, seed: Int): List<WorldObstacle> {
        val rng = Random(seed)
        val result = mutableListOf<WorldObstacle>()
        val ringX = halfX + 1.8f
        val ringZ = halfZ + 1.8f

        // Space pines proportionally along both long and short edges of the rectangular pasture
        val horizCount = ((halfX * 2f) / 3.3f).roundToInt().coerceIn(8, 22)
        val vertCount = ((halfZ * 2f) / 3.3f).roundToInt().coerceIn(6, 16)

        for (i in 0 until horizCount) {
            val t = if (horizCount <= 1) 0f else (i.toFloat() / (horizCount - 1).toFloat()) * 2f - 1f
            val jitterN = (rng.nextFloat() - 0.5f) * 1.2f
            result.add(
                WorldObstacle(
                    x = t * ringX + jitterN,
                    z = -ringZ - rng.nextFloat() * 2.2f,
                    radius = 1.15f,
                    scale = 0.9f + rng.nextFloat() * 0.55f,
                    rotationDeg = rng.nextFloat() * 360f,
                    type = ObstacleType.PINE
                )
            )
            val jitterS = (rng.nextFloat() - 0.5f) * 1.2f
            result.add(
                WorldObstacle(
                    x = t * ringX + jitterS,
                    z = ringZ + rng.nextFloat() * 2.2f,
                    radius = 1.15f,
                    scale = 0.9f + rng.nextFloat() * 0.55f,
                    rotationDeg = rng.nextFloat() * 360f,
                    type = ObstacleType.PINE
                )
            )
        }

        for (i in 0 until vertCount) {
            val t = if (vertCount <= 1) 0f else (i.toFloat() / (vertCount - 1).toFloat()) * 2f - 1f
            val jitterW = (rng.nextFloat() - 0.5f) * 1.2f
            result.add(
                WorldObstacle(
                    x = -ringX - rng.nextFloat() * 2.2f,
                    z = t * ringZ + jitterW,
                    radius = 1.15f,
                    scale = 0.9f + rng.nextFloat() * 0.55f,
                    rotationDeg = rng.nextFloat() * 360f,
                    type = ObstacleType.PINE
                )
            )
            val jitterE = (rng.nextFloat() - 0.5f) * 1.2f
            result.add(
                WorldObstacle(
                    x = ringX + rng.nextFloat() * 2.2f,
                    z = t * ringZ + jitterE,
                    radius = 1.15f,
                    scale = 0.9f + rng.nextFloat() * 0.55f,
                    rotationDeg = rng.nextFloat() * 360f,
                    type = ObstacleType.PINE
                )
            )
        }

        val corners = listOf(
            Vec2(-halfX - 0.8f, -halfZ - 0.8f),
            Vec2(halfX + 0.8f, -halfZ - 0.8f),
            Vec2(-halfX - 0.8f, halfZ + 0.8f),
            Vec2(halfX + 0.8f, halfZ + 0.8f)
        )
        for (c in corners) {
            for (k in 0..2) {
                val angle = rng.nextFloat() * 6.283f
                val d = 1.2f + rng.nextFloat() * 1.8f
                result.add(
                    WorldObstacle(
                        x = c.x + cos(angle) * d,
                        z = c.z + sin(angle) * d,
                        radius = 1.1f,
                        scale = 1.0f + rng.nextFloat() * 0.5f,
                        rotationDeg = rng.nextFloat() * 360f,
                        type = ObstacleType.PINE
                    )
                )
            }
        }
        return result
    }

    /**
     * Converts a canonical area-balanced level template into a rectangular pasture
     * whose width:depth ratio exactly matches [aspectRatio], keeping pens, obstacles,
     * and starting spawns cleanly positioned with safe clearances.
     */
    private fun buildRectangularLevel(
        index: Int,
        arcIndex: Int,
        role: LevelRole,
        targetDifficulty: Float,
        baseHalfSize: Float,
        aspectRatio: Float,
        sheepCount: Int,
        basePens: List<PenZone>,
        baseInteriorObstacles: List<WorldObstacle>,
        perimeterSeed: Int,
        wolfFirstSpawnSec: Float,
        wolfRespawnSec: Float,
        wolfSpeed: Float,
        maxSimultaneousWolves: Int,
        sunsetDurationSec: Float,
        threeStarTimeSec: Float,
        boostersUnlocked: Boolean,
        baseShepherdStart: Vec2,
        baseDogStart: Vec2
    ): LevelConfig {
        val scaleX = sqrt(aspectRatio)
        val scaleZ = 1f / scaleX
        val halfX = baseHalfSize * scaleX
        val halfZ = baseHalfSize * scaleZ

        val adaptedPens = basePens.map { pen ->
            val maxCenterX = (halfX - pen.halfWidth - 1.15f).coerceAtLeast(0f)
            val maxCenterZ = (halfZ - pen.halfDepth - 1.15f).coerceAtLeast(0f)
            pen.copy(
                centerX = (pen.centerX * scaleX).coerceIn(-maxCenterX, maxCenterX),
                centerZ = (pen.centerZ * scaleZ).coerceIn(-maxCenterZ, maxCenterZ)
            )
        }

        val shepherdStart = Vec2(
            (baseShepherdStart.x * scaleX).coerceIn(-halfX + 2.2f, halfX - 2.2f),
            (baseShepherdStart.z * scaleZ).coerceIn(-halfZ + 2.0f, halfZ - 2.0f)
        )
        val dogStart = Vec2(
            (baseDogStart.x * scaleX).coerceIn(-halfX + 2.0f, halfX - 2.0f),
            (baseDogStart.z * scaleZ).coerceIn(-halfZ + 1.8f, halfZ - 1.8f)
        )

        val adaptedInterior = baseInteriorObstacles.mapNotNull { obs ->
            val nx = (obs.x * scaleX).coerceIn(-halfX + obs.radius + 1.2f, halfX - obs.radius - 1.2f)
            val nz = (obs.z * scaleZ).coerceIn(-halfZ + obs.radius + 1.2f, halfZ - obs.radius - 1.2f)
            val overlapsPen = adaptedPens.any { p ->
                nx >= p.centerX - p.halfWidth - obs.radius - 1.35f &&
                    nx <= p.centerX + p.halfWidth + obs.radius + 1.35f &&
                    nz >= p.centerZ - p.halfDepth - obs.radius - 1.35f &&
                    nz <= p.centerZ + p.halfDepth + obs.radius + 1.35f
            }
            val blocksGate = adaptedPens.any { p ->
                val g = p.gateCenter()
                hypot(nx - g.x, nz - g.z) < obs.radius + 2.6f
            }
            val hitsSpawn = hypot(nx - shepherdStart.x, nz - shepherdStart.z) < obs.radius + 2.0f ||
                hypot(nx - dogStart.x, nz - dogStart.z) < obs.radius + 1.8f
            if (overlapsPen || blocksGate || hitsSpawn) {
                null
            } else {
                obs.copy(x = nx, z = nz)
            }
        }

        // Tactical Flow Splitter («Рассекатель потока») in front of narrow corral gates on Levels 3–10:
        // positioned ~0.9x gate half-width ahead of the threshold (never flush against the jamb) so flocks
        // split into two laminar streams and break doorway arches cleanly.
        val flowSplitters = if (index >= 2) {
            adaptedPens.mapNotNull { pen ->
                if (pen.gateHalfWidth > 2.55f) return@mapNotNull null
                val gate = pen.gateCenter()
                val outNorm = pen.gateOutwardNormal()
                val offset = (pen.gateHalfWidth * 0.94f).coerceIn(1.85f, 2.30f)
                val fx = gate.x + outNorm.x * offset
                val fz = gate.z + outNorm.z * offset
                val splitterRadius = 0.50f
                val insideBounds = fx > -halfX + splitterRadius + 1.2f &&
                    fx < halfX - splitterRadius - 1.2f &&
                    fz > -halfZ + splitterRadius + 1.2f &&
                    fz < halfZ - splitterRadius - 1.2f
                val hitsSpawn = hypot(fx - shepherdStart.x, fz - shepherdStart.z) < 2.2f ||
                    hypot(fx - dogStart.x, fz - dogStart.z) < 2.0f
                val overlapsOtherPen = adaptedPens.any { other ->
                    other.id != pen.id &&
                        fx >= other.centerX - other.halfWidth - 1.2f &&
                        fx <= other.centerX + other.halfWidth + 1.2f &&
                        fz >= other.centerZ - other.halfDepth - 1.2f &&
                        fz <= other.centerZ + other.halfDepth + 1.2f
                }
                if (insideBounds && !hitsSpawn && !overlapsOtherPen) {
                    WorldObstacle(
                        x = fx,
                        z = fz,
                        radius = splitterRadius,
                        scale = 1.0f,
                        rotationDeg = (pen.id * 45f) % 360f,
                        type = ObstacleType.FLOW_SPLITTER
                    )
                } else {
                    null
                }
            }
        } else {
            emptyList()
        }

        return LevelConfig(
            index = index,
            arcIndex = arcIndex,
            role = role,
            targetDifficulty = targetDifficulty,
            worldHalfX = halfX,
            worldHalfZ = halfZ,
            sheepCount = sheepCount,
            pens = adaptedPens,
            obstacles = adaptedInterior + flowSplitters + buildPerimeterPines(halfX, halfZ, perimeterSeed),
            wolfFirstSpawnSec = wolfFirstSpawnSec,
            wolfRespawnSec = wolfRespawnSec,
            wolfSpeed = wolfSpeed,
            maxSimultaneousWolves = maxSimultaneousWolves,
            sunsetDurationSec = sunsetDurationSec,
            threeStarTimeSec = threeStarTimeSec,
            boostersUnlocked = boostersUnlocked,
            shepherdStart = shepherdStart,
            dogStart = dogStart
        )
    }

    // --- ARC 1: 30% -> 45% -> 60% -> 72% -> 85% (PEAK) ---

    private fun createArc1L1QuietDawn(aspectRatio: Float): LevelConfig = buildRectangularLevel(
        index = 0,
        arcIndex = 1,
        role = LevelRole.ONBOARDING,
        targetDifficulty = 0.30f,
        baseHalfSize = 16.5f,
        aspectRatio = aspectRatio,
        sheepCount = 6,
        basePens = listOf(
            PenZone(0, 11.2f, -5.8f, 4.6f, 4.2f, GateSide.WEST, 2.45f, 6)
        ),
        baseInteriorObstacles = listOf(
            WorldObstacle(-11.0f, -9.0f, 1.3f, 1.05f, 35f, ObstacleType.ROCK),
            WorldObstacle(10.5f, 9.5f, 1.15f, 1.15f, 150f, ObstacleType.PINE),
            WorldObstacle(-10.0f, 10.0f, 1.1f, 1.1f, 70f, ObstacleType.PINE)
        ),
        perimeterSeed = 101,
        wolfFirstSpawnSec = 999f,
        wolfRespawnSec = 999f,
        wolfSpeed = 4.5f,
        maxSimultaneousWolves = 0,
        sunsetDurationSec = 75f,
        threeStarTimeSec = 45f,
        boostersUnlocked = false,
        baseShepherdStart = Vec2(-10.2f, 5.0f),
        baseDogStart = Vec2(-7.8f, 3.8f)
    )

    private fun createArc1L2MeadowVoice(aspectRatio: Float): LevelConfig = buildRectangularLevel(
        index = 1,
        arcIndex = 1,
        role = LevelRole.ONBOARDING,
        targetDifficulty = 0.45f,
        baseHalfSize = 20f,
        aspectRatio = aspectRatio,
        sheepCount = 10,
        basePens = listOf(
            PenZone(0, 11.0f, -10.5f, 4.6f, 4.2f, GateSide.WEST, 2.15f, 10)
        ),
        baseInteriorObstacles = listOf(
            WorldObstacle(-11.5f, -9.5f, 1.4f, 1.15f, 25f, ObstacleType.ROCK),
            WorldObstacle(-13.2f, -7.8f, 1.1f, 1.1f, 80f, ObstacleType.PINE),
            WorldObstacle(9.5f, 10.5f, 1.35f, 1.1f, 140f, ObstacleType.ROCK),
            WorldObstacle(12.2f, 9.2f, 1.1f, 1.25f, 200f, ObstacleType.PINE),
            WorldObstacle(-10.5f, 11.0f, 1.2f, 1.0f, 45f, ObstacleType.ROCK),
            WorldObstacle(0.5f, -12.0f, 1.1f, 1.15f, 110f, ObstacleType.PINE)
        ),
        perimeterSeed = 202,
        wolfFirstSpawnSec = 11f,
        wolfRespawnSec = 18f,
        wolfSpeed = 5.2f,
        maxSimultaneousWolves = 1,
        sunsetDurationSec = 95f,
        threeStarTimeSec = 68f,
        boostersUnlocked = false,
        baseShepherdStart = Vec2(-4.5f, 6.5f),
        baseDogStart = Vec2(-1.5f, 4.5f)
    )

    private fun createArc1L3SunsetValley(aspectRatio: Float): LevelConfig = buildRectangularLevel(
        index = 2,
        arcIndex = 1,
        role = LevelRole.ONBOARDING,
        targetDifficulty = 0.60f,
        baseHalfSize = 22f,
        aspectRatio = aspectRatio,
        sheepCount = 14,
        basePens = listOf(
            PenZone(0, -12.5f, -12.0f, 4.3f, 3.9f, GateSide.SOUTH, 2.05f, 7),
            PenZone(1, 12.5f, 12.0f, 4.3f, 3.9f, GateSide.NORTH, 2.05f, 7)
        ),
        baseInteriorObstacles = listOf(
            WorldObstacle(-1.2f, -1.0f, 1.55f, 1.3f, 30f, ObstacleType.ROCK),
            WorldObstacle(1.8f, 0.8f, 1.15f, 1.2f, 170f, ObstacleType.PINE),
            WorldObstacle(-13.5f, 4.5f, 1.3f, 1.15f, 65f, ObstacleType.ROCK),
            WorldObstacle(13.0f, -5.0f, 1.2f, 1.25f, 220f, ObstacleType.PINE),
            WorldObstacle(2.5f, -13.5f, 1.35f, 1.05f, 12f, ObstacleType.ROCK),
            WorldObstacle(-4.5f, 13.5f, 1.2f, 1.2f, 95f, ObstacleType.PINE)
        ),
        perimeterSeed = 303,
        wolfFirstSpawnSec = 10f,
        wolfRespawnSec = 15f,
        wolfSpeed = 5.7f,
        maxSimultaneousWolves = 1,
        sunsetDurationSec = 110f,
        threeStarTimeSec = 82f,
        boostersUnlocked = true,
        baseShepherdStart = Vec2(-4.5f, 5.0f),
        baseDogStart = Vec2(4.5f, -4.0f)
    )

    private fun createArc1L4StoneFord(aspectRatio: Float): LevelConfig = buildRectangularLevel(
        index = 3,
        arcIndex = 1,
        role = LevelRole.RISING,
        targetDifficulty = 0.72f,
        baseHalfSize = 22.5f,
        aspectRatio = aspectRatio,
        sheepCount = 16,
        basePens = listOf(
            PenZone(0, -13.5f, -11.0f, 4.5f, 3.9f, GateSide.EAST, 1.95f, 8),
            PenZone(1, 13.5f, 11.0f, 4.5f, 3.9f, GateSide.WEST, 1.95f, 8)
        ),
        baseInteriorObstacles = listOf(
            WorldObstacle(-5.5f, 0.0f, 1.5f, 1.25f, 40f, ObstacleType.ROCK),
            WorldObstacle(5.5f, 0.0f, 1.5f, 1.25f, 140f, ObstacleType.ROCK),
            WorldObstacle(0.0f, -6.5f, 1.2f, 1.15f, 80f, ObstacleType.PINE),
            WorldObstacle(0.0f, 6.5f, 1.2f, 1.15f, 220f, ObstacleType.PINE),
            WorldObstacle(-12.5f, 9.5f, 1.35f, 1.1f, 10f, ObstacleType.ROCK),
            WorldObstacle(12.5f, -9.5f, 1.35f, 1.1f, 290f, ObstacleType.ROCK)
        ),
        perimeterSeed = 404,
        wolfFirstSpawnSec = 9f,
        wolfRespawnSec = 14f,
        wolfSpeed = 6.0f,
        maxSimultaneousWolves = 1,
        sunsetDurationSec = 118f,
        threeStarTimeSec = 90f,
        boostersUnlocked = true,
        baseShepherdStart = Vec2(-3.0f, 4.0f),
        baseDogStart = Vec2(3.0f, -4.0f)
    )

    private fun createArc1L5WolfPassPeak(aspectRatio: Float): LevelConfig = buildRectangularLevel(
        index = 4,
        arcIndex = 1,
        role = LevelRole.PEAK,
        targetDifficulty = 0.85f,
        baseHalfSize = 24f,
        aspectRatio = aspectRatio,
        sheepCount = 18,
        basePens = listOf(
            PenZone(0, 0.0f, -15.5f, 4.8f, 3.8f, GateSide.SOUTH, 1.90f, 9),
            PenZone(1, 0.0f, 15.5f, 4.8f, 3.8f, GateSide.NORTH, 1.90f, 9)
        ),
        baseInteriorObstacles = listOf(
            WorldObstacle(-6.5f, -3.0f, 1.45f, 1.25f, 15f, ObstacleType.ROCK),
            WorldObstacle(-8.2f, -1.2f, 1.1f, 1.3f, 105f, ObstacleType.PINE),
            WorldObstacle(7.0f, 3.5f, 1.5f, 1.3f, 210f, ObstacleType.ROCK),
            WorldObstacle(8.8f, 1.8f, 1.15f, 1.2f, 300f, ObstacleType.PINE),
            WorldObstacle(-14.0f, -12.5f, 1.25f, 1.2f, 50f, ObstacleType.PINE),
            WorldObstacle(14.5f, 12.0f, 1.4f, 1.15f, 160f, ObstacleType.ROCK),
            WorldObstacle(0.0f, 0.0f, 1.25f, 1.0f, 75f, ObstacleType.ROCK)
        ),
        perimeterSeed = 505,
        wolfFirstSpawnSec = 8.5f,
        wolfRespawnSec = 13.5f,
        wolfSpeed = 6.3f,
        maxSimultaneousWolves = 2,
        sunsetDurationSec = 124f,
        threeStarTimeSec = 96f,
        boostersUnlocked = true,
        baseShepherdStart = Vec2(-3.5f, 4.5f),
        baseDogStart = Vec2(3.5f, -4.5f)
    )

    // --- ARC 2: Sharp Relief drop (35%) -> 52% -> 68% -> 78% -> 90% (PEAK) ---

    /**
     * Level 6: «Ясная поляна» — Deliberate Relief Level after Arc 1 Peak!
     * Wide open glade, generous gates, active boosters & combo fireworks so the player feels their mastery grow.
     */
    private fun createArc2L6ClearGladeRelief(aspectRatio: Float): LevelConfig = buildRectangularLevel(
        index = 5,
        arcIndex = 2,
        role = LevelRole.RELIEF,
        targetDifficulty = 0.35f,
        baseHalfSize = 19.0f,
        aspectRatio = aspectRatio,
        sheepCount = 10,
        basePens = listOf(
            PenZone(0, -10.5f, -8.5f, 4.6f, 4.0f, GateSide.EAST, 2.40f, 5),
            PenZone(1, 10.5f, -8.5f, 4.6f, 4.0f, GateSide.WEST, 2.40f, 5)
        ),
        baseInteriorObstacles = listOf(
            WorldObstacle(-12.5f, 10.0f, 1.2f, 1.15f, 20f, ObstacleType.PINE),
            WorldObstacle(12.5f, -10.0f, 1.2f, 1.15f, 175f, ObstacleType.PINE),
            WorldObstacle(0.0f, 11.5f, 1.3f, 1.0f, 90f, ObstacleType.ROCK)
        ),
        perimeterSeed = 606,
        wolfFirstSpawnSec = 22f,
        wolfRespawnSec = 26f,
        wolfSpeed = 4.9f,
        maxSimultaneousWolves = 1,
        sunsetDurationSec = 102f,
        threeStarTimeSec = 64f,
        boostersUnlocked = true,
        baseShepherdStart = Vec2(-3.0f, 6.5f),
        baseDogStart = Vec2(3.0f, 6.5f)
    )

    private fun createArc2L7WindySlope(aspectRatio: Float): LevelConfig = buildRectangularLevel(
        index = 6,
        arcIndex = 2,
        role = LevelRole.RISING,
        targetDifficulty = 0.52f,
        baseHalfSize = 21.5f,
        aspectRatio = aspectRatio,
        sheepCount = 14,
        basePens = listOf(
            PenZone(0, 12.5f, -11.5f, 4.5f, 4.0f, GateSide.SOUTH, 2.10f, 7),
            PenZone(1, -12.5f, 11.5f, 4.5f, 4.0f, GateSide.NORTH, 2.10f, 7)
        ),
        baseInteriorObstacles = listOf(
            WorldObstacle(-7.0f, -4.5f, 1.4f, 1.2f, 55f, ObstacleType.ROCK),
            WorldObstacle(7.0f, 4.5f, 1.4f, 1.2f, 235f, ObstacleType.ROCK),
            WorldObstacle(0.0f, 0.0f, 1.15f, 1.25f, 120f, ObstacleType.PINE),
            WorldObstacle(-12.0f, -11.5f, 1.2f, 1.15f, 15f, ObstacleType.PINE),
            WorldObstacle(12.0f, 11.5f, 1.2f, 1.15f, 195f, ObstacleType.PINE)
        ),
        perimeterSeed = 707,
        wolfFirstSpawnSec = 11f,
        wolfRespawnSec = 16f,
        wolfSpeed = 5.6f,
        maxSimultaneousWolves = 1,
        sunsetDurationSec = 112f,
        threeStarTimeSec = 82f,
        boostersUnlocked = true,
        baseShepherdStart = Vec2(-4.0f, -3.5f),
        baseDogStart = Vec2(4.0f, 3.5f)
    )

    private fun createArc2L8TwinStreams(aspectRatio: Float): LevelConfig = buildRectangularLevel(
        index = 7,
        arcIndex = 2,
        role = LevelRole.RISING,
        targetDifficulty = 0.68f,
        baseHalfSize = 23.0f,
        aspectRatio = aspectRatio,
        sheepCount = 16,
        basePens = listOf(
            PenZone(0, -14.5f, 0.0f, 4.1f, 4.6f, GateSide.EAST, 2.00f, 8),
            PenZone(1, 14.5f, 0.0f, 4.1f, 4.6f, GateSide.WEST, 2.00f, 8)
        ),
        baseInteriorObstacles = listOf(
            WorldObstacle(-4.2f, -7.5f, 1.35f, 1.2f, 45f, ObstacleType.ROCK),
            WorldObstacle(4.2f, 7.5f, 1.35f, 1.2f, 210f, ObstacleType.ROCK),
            WorldObstacle(-9.5f, 2.0f, 1.15f, 1.25f, 100f, ObstacleType.PINE),
            WorldObstacle(9.5f, -2.0f, 1.15f, 1.25f, 270f, ObstacleType.PINE),
            WorldObstacle(0.0f, -1.5f, 1.3f, 1.05f, 15f, ObstacleType.ROCK)
        ),
        perimeterSeed = 808,
        wolfFirstSpawnSec = 9.5f,
        wolfRespawnSec = 14.5f,
        wolfSpeed = 6.0f,
        maxSimultaneousWolves = 2,
        sunsetDurationSec = 122f,
        threeStarTimeSec = 92f,
        boostersUnlocked = true,
        baseShepherdStart = Vec2(0.0f, 6.0f),
        baseDogStart = Vec2(0.0f, -6.0f)
    )

    private fun createArc2L9DarkPinewood(aspectRatio: Float): LevelConfig = buildRectangularLevel(
        index = 8,
        arcIndex = 2,
        role = LevelRole.RISING,
        targetDifficulty = 0.78f,
        baseHalfSize = 23.5f,
        aspectRatio = aspectRatio,
        sheepCount = 18,
        basePens = listOf(
            PenZone(0, -13.0f, -13.0f, 4.4f, 4.0f, GateSide.SOUTH, 1.92f, 9),
            PenZone(1, 13.0f, 13.0f, 4.4f, 4.0f, GateSide.NORTH, 1.92f, 9)
        ),
        baseInteriorObstacles = listOf(
            WorldObstacle(-6.5f, -5.5f, 1.2f, 1.3f, 30f, ObstacleType.PINE),
            WorldObstacle(6.5f, -5.5f, 1.2f, 1.3f, 120f, ObstacleType.PINE),
            WorldObstacle(-6.5f, 5.5f, 1.2f, 1.3f, 210f, ObstacleType.PINE),
            WorldObstacle(6.5f, 5.5f, 1.2f, 1.3f, 310f, ObstacleType.PINE),
            WorldObstacle(0.0f, 0.0f, 1.55f, 1.25f, 75f, ObstacleType.ROCK),
            WorldObstacle(-14.0f, 0.0f, 1.3f, 1.1f, 155f, ObstacleType.ROCK),
            WorldObstacle(14.0f, 0.0f, 1.3f, 1.1f, 25f, ObstacleType.ROCK)
        ),
        perimeterSeed = 909,
        wolfFirstSpawnSec = 8.5f,
        wolfRespawnSec = 13.0f,
        wolfSpeed = 6.3f,
        maxSimultaneousWolves = 2,
        sunsetDurationSec = 126f,
        threeStarTimeSec = 98f,
        boostersUnlocked = true,
        baseShepherdStart = Vec2(-4.0f, 3.0f),
        baseDogStart = Vec2(4.0f, -3.0f)
    )

    private fun createArc2L10SunsetSummitPeak(aspectRatio: Float): LevelConfig = buildRectangularLevel(
        index = 9,
        arcIndex = 2,
        role = LevelRole.PEAK,
        targetDifficulty = 0.90f,
        baseHalfSize = 24.5f,
        aspectRatio = aspectRatio,
        sheepCount = 20,
        basePens = listOf(
            PenZone(0, 0.0f, -16.2f, 4.9f, 3.9f, GateSide.SOUTH, 1.88f, 10),
            PenZone(1, 0.0f, 16.2f, 4.9f, 3.9f, GateSide.NORTH, 1.88f, 10)
        ),
        baseInteriorObstacles = listOf(
            WorldObstacle(-8.0f, -3.5f, 1.45f, 1.25f, 20f, ObstacleType.ROCK),
            WorldObstacle(8.0f, 3.5f, 1.45f, 1.25f, 200f, ObstacleType.ROCK),
            WorldObstacle(-3.5f, 8.0f, 1.15f, 1.3f, 95f, ObstacleType.PINE),
            WorldObstacle(3.5f, -8.0f, 1.15f, 1.3f, 275f, ObstacleType.PINE),
            WorldObstacle(-14.5f, -11.5f, 1.25f, 1.2f, 50f, ObstacleType.PINE),
            WorldObstacle(14.5f, 11.5f, 1.25f, 1.2f, 140f, ObstacleType.PINE),
            WorldObstacle(0.0f, 0.0f, 1.35f, 1.15f, 60f, ObstacleType.ROCK)
        ),
        perimeterSeed = 1010,
        wolfFirstSpawnSec = 8.0f,
        wolfRespawnSec = 12.0f,
        wolfSpeed = 6.6f,
        maxSimultaneousWolves = 2,
        sunsetDurationSec = 132f,
        threeStarTimeSec = 104f,
        boostersUnlocked = true,
        baseShepherdStart = Vec2(-4.5f, 4.5f),
        baseDogStart = Vec2(4.5f, -4.5f)
    )
}
