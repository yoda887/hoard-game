package com.example.game.engine

import com.example.R
import com.example.data.ActiveRunSnapshot
import com.example.data.ReplayFrame
import com.example.data.SheepSnapshot
import com.example.data.WolfSnapshot
import com.example.game.model.CameraZoomMode
import com.example.game.model.DefeatReason
import com.example.game.model.DogEntity
import com.example.game.model.DogMode
import com.example.game.model.DustPuff
import com.example.game.model.GamePhase
import com.example.game.model.GateSide
import com.example.game.model.HudSnapshot
import com.example.game.model.LevelCatalog
import com.example.game.model.LevelConfig
import com.example.game.model.MinimapEntity
import com.example.game.model.MinimapPen
import com.example.game.model.OnboardingHint
import com.example.game.model.PenZone
import com.example.game.model.ProjectedPenSign
import com.example.game.model.ProjectedScorePopup
import com.example.game.model.RingEffect
import com.example.game.model.RingEffectType
import com.example.game.model.ScorePopup
import com.example.game.model.SheepArchetype
import com.example.game.model.SheepEntity
import com.example.game.model.ShepherdEntity
import com.example.game.model.Vec2
import com.example.game.model.WolfBehavior
import com.example.game.model.WolfEntity
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

enum class SoundEvent {
    BARK,
    WHISTLE,
    SHEEP_PENNED,
    COMBO_X2,
    COMBO_X3,
    COMBO_MEGA,
    GOLDEN_HORN,
    SWIFT_GALLOP,
    WOLF_HOWL,
    WOLF_FLED,
    SHEEP_LOST,
    VICTORY,
    DEFEAT
}

/**
 * Real-time 3D pasture simulation for the mounted shepherd, herding dog, sheep flock, and wolf predator.
 * Features:
 * - Sunset dusk countdown with visual twilight progression
 * - Flock combo chains (x2/x3/x4) charging bonus boosters
 * - Two active boosters: Golden Horn (calms & pulls flock, scares wolves) & Swift Gallop (speed + aura)
 * - Organic contextual onboarding hints (zero rail arrows)
 * - Instant lossless snapshot export/restore for seamless weekday breaks
 * - Compact 4Hz trajectory & friction telemetry for first-3-sessions replay analysis
 */
class PastureSimulation(
    private val onSoundEvent: (SoundEvent) -> Unit,
    private val onPhaseChanged: (GamePhase) -> Unit,
    private val onBoosterChargeFull: () -> Unit = {}
) {
    val stateLock = Any()

    var fieldAspectRatio: Float = LevelCatalog.DEFAULT_ASPECT_RATIO
        private set
    var level: LevelConfig = LevelCatalog.getLevel(0, fieldAspectRatio)
        private set
    var levelVersion: Int = 0
        private set

    var phase: GamePhase = GamePhase.MENU
    var zoomMode: CameraZoomMode = CameraZoomMode.MEDIUM

    val shepherd = ShepherdEntity()
    val dog = DogEntity()
    val sheep = mutableListOf<SheepEntity>()
    val wolves = mutableListOf<WolfEntity>()
    val rings = mutableListOf<RingEffect>()
    val dust = mutableListOf<DustPuff>()
    val scorePopups = mutableListOf<ScorePopup>()

    val flockModel = FlockBehaviorModel()
    private val wolfFsm = WolfPredatorFsm()

    @Volatile
    var latestProjectedPenSigns: List<ProjectedPenSign> = emptyList()
    @Volatile
    var latestProjectedPopups: List<ProjectedScorePopup> = emptyList()

    var cameraShakeTimer: Float = 0f
        private set
    var cameraShakeDuration: Float = 0.25f
        private set
    var cameraShakeStrength: Float = 0f
        private set

    @Volatile
    var shepherdInputX: Float = 0f
    @Volatile
    var shepherdInputZ: Float = 0f
    @Volatile
    var dogInputX: Float = 0f
    @Volatile
    var dogInputZ: Float = 0f

    var elapsedSec: Float = 0f
        private set
    var sunsetRemainingSec: Float = 75f
        private set
    var sunsetDurationSec: Float = 75f
        private set
    var duskProgress: Float = 0f
        private set

    var menuOrbitTime: Float = 0f
        private set
    var wolvesChased: Int = 0
        private set
    var defeatReason: DefeatReason = DefeatReason.WOLVES
        private set

    // Combo chain & Boosters
    var comboCount: Int = 0
        private set
    var comboTimer: Float = 0f
        private set
    var maxCombo: Int = 0
        private set
    var goldenHornActiveTimer: Float = 0f
        private set
    var swiftGallopActiveTimer: Float = 0f
        private set
    var boosterCharge: Float = 0f
        private set

    // Organic onboarding action flags (cleared automatically when player demonstrates skill)
    private var hasUsedMovement: Boolean = false
    private var hasUsedBark: Boolean = false
    private var hasUsedBooster: Boolean = false

    // Early-session telemetry & 4Hz replay capture
    var firstInputElapsedSec: Float = -1f
        private set
    var firstSheepElapsedSec: Float = -1f
        private set
    var idleStalls: Int = 0
        private set
    private var currentIdleSec: Float = 0f
    private var countedCurrentIdle: Boolean = false
    private var recordReplayFrames: Boolean = false
    private var replaySampleAccum: Float = 0f
    private val replayFrames = mutableListOf<ReplayFrame>()

    var activeDda: DdaAdjustment = DdaAdjustment()
        private set

    private var wolfSpawnTimer: Float = 12f
    private var whistleGatherTimer: Float = 0f
    private var nextWolfId: Int = 1
    private var nextPopupId: Int = 1
    private var dustSpawnAccum: Float = 0f
    private var statusBannerRes: Int? = null
    private var statusBannerAlert: Boolean = false
    private var statusBannerTimer: Float = 0f

    private val rng = Random(42)

    init {
        loadLevel(0, GamePhase.MENU)
    }

    fun enableReplayRecording(enabled: Boolean) {
        synchronized(stateLock) {
            recordReplayFrames = enabled
        }
    }

    fun getRecordedReplayFrames(): List<ReplayFrame> {
        synchronized(stateLock) {
            return replayFrames.toList()
        }
    }

    fun setFieldAspectRatio(aspectRatio: Float) {
        val clamped = LevelCatalog.clampAspectRatio(aspectRatio)
        synchronized(stateLock) {
            if (abs(clamped - fieldAspectRatio) < 0.015f) return
            val oldHalfX = level.worldHalfX.coerceAtLeast(1f)
            val oldHalfZ = level.worldHalfZ.coerceAtLeast(1f)
            fieldAspectRatio = clamped

            if (phase == GamePhase.MENU || elapsedSec <= 0.05f) {
                loadLevel(level.index, phase, activeDda)
                return
            }

            val updatedLevel = LevelCatalog.getLevel(level.index, fieldAspectRatio)
            val rx = updatedLevel.worldHalfX / oldHalfX
            val rz = updatedLevel.worldHalfZ / oldHalfZ
            level = updatedLevel
            levelVersion++

            shepherd.x = (shepherd.x * rx).coerceIn(-level.worldHalfX + 0.9f, level.worldHalfX - 0.9f)
            shepherd.z = (shepherd.z * rz).coerceIn(-level.worldHalfZ + 0.9f, level.worldHalfZ - 0.9f)
            dog.x = (dog.x * rx).coerceIn(-level.worldHalfX + 0.6f, level.worldHalfX - 0.6f)
            dog.z = (dog.z * rz).coerceIn(-level.worldHalfZ + 0.6f, level.worldHalfZ - 0.6f)
            for (s in sheep) {
                if (s.isLost) continue
                if (s.isPenned) {
                    val pen = level.pens.getOrNull(s.penId)
                    if (pen != null) {
                        s.x = (s.x * rx).coerceIn(pen.centerX - pen.halfWidth + 0.85f, pen.centerX + pen.halfWidth - 0.85f)
                        s.z = (s.z * rz).coerceIn(pen.centerZ - pen.halfDepth + 0.85f, pen.centerZ + pen.halfDepth - 0.85f)
                    }
                } else {
                    s.x = (s.x * rx).coerceIn(-level.worldHalfX + 0.65f, level.worldHalfX - 0.65f)
                    s.z = (s.z * rz).coerceIn(-level.worldHalfZ + 0.65f, level.worldHalfZ - 0.65f)
                }
            }
            for (w in wolves) {
                if (!w.alive) continue
                w.x *= rx
                w.z *= rz
            }
        }
    }

    fun loadLevel(index: Int, targetPhase: GamePhase, dda: DdaAdjustment = DdaAdjustment()) {
        synchronized(stateLock) {
            level = LevelCatalog.getLevel(index, fieldAspectRatio)
            activeDda = dda
            levelVersion++
            phase = targetPhase
            elapsedSec = 0f
            sunsetDurationSec = (level.sunsetDurationSec * dda.sunsetTimeScale).coerceIn(45f, 180f)
            sunsetRemainingSec = sunsetDurationSec
            duskProgress = 0f
            wolvesChased = 0
            defeatReason = DefeatReason.WOLVES
            wolfSpawnTimer = level.wolfFirstSpawnSec * dda.wolfSpawnDelayScale
            comboCount = 0
            comboTimer = 0f
            maxCombo = 0
            goldenHornActiveTimer = 0f
            swiftGallopActiveTimer = 0f
            whistleGatherTimer = 0f
            boosterCharge = 0f
            statusBannerRes = null
            statusBannerTimer = 0f
            shepherdInputX = 0f
            shepherdInputZ = 0f
            dogInputX = 0f
            dogInputZ = 0f

            // Reset per-run telemetry
            firstInputElapsedSec = -1f
            firstSheepElapsedSec = -1f
            idleStalls = 0
            currentIdleSec = 0f
            countedCurrentIdle = false
            replaySampleAccum = 0f
            replayFrames.clear()

            shepherd.x = level.shepherdStart.x
            shepherd.z = level.shepherdStart.z
            shepherd.vx = 0f; shepherd.vz = 0f
            shepherd.yawDeg = 180f
            shepherd.gallopPhase = 0f
            shepherd.whistleCooldown = 0f

            dog.x = level.dogStart.x
            dog.z = level.dogStart.z
            dog.vx = 0f; dog.vz = 0f
            dog.yawDeg = 180f
            dog.runPhase = 0f
            dog.barkCooldown = 0f
            dog.recallTimer = 0f

            wolves.clear()
            rings.clear()
            dust.clear()
            scorePopups.clear()
            latestProjectedPenSigns = emptyList()
            latestProjectedPopups = emptyList()
            cameraShakeTimer = 0f
            cameraShakeStrength = 0f
            sheep.clear()

            spawnScatteredSheep()
        }
    }

    fun exportRunSnapshot(): ActiveRunSnapshot {
        synchronized(stateLock) {
            return ActiveRunSnapshot(
                levelIndex = level.index,
                elapsedSec = elapsedSec,
                sunsetRemainingSec = sunsetRemainingSec,
                sunsetDurationSec = sunsetDurationSec,
                wolvesChased = wolvesChased,
                comboCount = comboCount,
                comboTimer = comboTimer,
                maxCombo = maxCombo,
                goldenHornActiveTimer = goldenHornActiveTimer,
                swiftGallopActiveTimer = swiftGallopActiveTimer,
                boosterCharge = boosterCharge,
                shepherdX = shepherd.x,
                shepherdZ = shepherd.z,
                shepherdYawDeg = shepherd.yawDeg,
                dogX = dog.x,
                dogZ = dog.z,
                dogYawDeg = dog.yawDeg,
                dogRecallTimer = dog.recallTimer,
                wolfSpawnTimer = wolfSpawnTimer,
                sheep = sheep.map { s ->
                    SheepSnapshot(
                        id = s.id,
                        x = s.x,
                        z = s.z,
                        yawDeg = s.yawDeg,
                        isPenned = s.isPenned,
                        penId = s.penId,
                        isLost = s.isLost,
                        panicLevel = s.panicLevel,
                        woolTint = s.woolTint,
                        scale = s.scale
                    )
                },
                wolves = wolves.map { w ->
                    WolfSnapshot(
                        id = w.id,
                        x = w.x,
                        z = w.z,
                        yawDeg = w.yawDeg,
                        behaviorOrdinal = w.behavior.ordinal,
                        fearMeter = w.fearMeter,
                        lungeTimer = w.lungeTimer,
                        alive = w.alive
                    )
                },
                savedAtMillis = System.currentTimeMillis()
            )
        }
    }

    fun restoreRunSnapshot(snapshot: ActiveRunSnapshot, targetPhase: GamePhase = GamePhase.PAUSED) {
        synchronized(stateLock) {
            level = LevelCatalog.getLevel(snapshot.levelIndex, fieldAspectRatio)
            levelVersion++
            phase = targetPhase
            elapsedSec = snapshot.elapsedSec.coerceAtLeast(0f)
            sunsetDurationSec = snapshot.sunsetDurationSec.coerceAtLeast(30f)
            sunsetRemainingSec = snapshot.sunsetRemainingSec.coerceIn(1f, sunsetDurationSec)
            duskProgress = (1f - sunsetRemainingSec / sunsetDurationSec).coerceIn(0f, 1f)
            wolvesChased = snapshot.wolvesChased
            comboCount = snapshot.comboCount
            comboTimer = snapshot.comboTimer
            maxCombo = snapshot.maxCombo
            goldenHornActiveTimer = snapshot.goldenHornActiveTimer
            swiftGallopActiveTimer = snapshot.swiftGallopActiveTimer
            boosterCharge = snapshot.boosterCharge.coerceIn(0f, 1f)
            wolfSpawnTimer = snapshot.wolfSpawnTimer
            defeatReason = DefeatReason.WOLVES

            shepherdInputX = 0f; shepherdInputZ = 0f
            dogInputX = 0f; dogInputZ = 0f

            shepherd.x = snapshot.shepherdX.coerceIn(-level.worldHalfX + 0.9f, level.worldHalfX - 0.9f)
            shepherd.z = snapshot.shepherdZ.coerceIn(-level.worldHalfZ + 0.9f, level.worldHalfZ - 0.9f)
            shepherd.vx = 0f; shepherd.vz = 0f
            shepherd.yawDeg = snapshot.shepherdYawDeg
            shepherd.whistleCooldown = 0f

            dog.x = snapshot.dogX.coerceIn(-level.worldHalfX + 0.6f, level.worldHalfX - 0.6f)
            dog.z = snapshot.dogZ.coerceIn(-level.worldHalfZ + 0.6f, level.worldHalfZ - 0.6f)
            dog.vx = 0f; dog.vz = 0f
            dog.yawDeg = snapshot.dogYawDeg
            dog.barkCooldown = 0f
            dog.recallTimer = snapshot.dogRecallTimer

            sheep.clear()
            for (ss in snapshot.sheep) {
                sheep.add(
                    SheepEntity(
                        id = ss.id,
                        x = ss.x.coerceIn(-level.worldHalfX + 0.6f, level.worldHalfX - 0.6f),
                        z = ss.z.coerceIn(-level.worldHalfZ + 0.6f, level.worldHalfZ - 0.6f),
                        yawDeg = ss.yawDeg,
                        isPenned = ss.isPenned,
                        penId = ss.penId,
                        isLost = ss.isLost,
                        panicLevel = ss.panicLevel,
                        woolTint = ss.woolTint,
                        scale = ss.scale
                    )
                )
            }
            if (sheep.isEmpty()) {
                spawnScatteredSheep()
            }

            wolves.clear()
            val behaviors = WolfBehavior.entries
            for (ws in snapshot.wolves) {
                wolves.add(
                    WolfEntity(
                        id = ws.id,
                        x = ws.x,
                        z = ws.z,
                        yawDeg = ws.yawDeg,
                        behavior = behaviors.getOrElse(ws.behaviorOrdinal) { WolfBehavior.PROWLING },
                        fearMeter = ws.fearMeter,
                        lungeTimer = ws.lungeTimer,
                        alive = ws.alive
                    )
                )
            }
            nextWolfId = (wolves.maxOfOrNull { it.id } ?: 0) + 1
            rings.clear()
            dust.clear()
            scorePopups.clear()
            latestProjectedPenSigns = emptyList()
            latestProjectedPopups = emptyList()
        }
    }

    private fun spawnScatteredSheep() {
        val halfX = (level.worldHalfX - 2.4f).coerceAtLeast(4f)
        val halfZ = (level.worldHalfZ - 2.0f).coerceAtLeast(4f)
        val scaleX = sqrt(level.worldAspectRatio)
        val scaleZ = 1f / scaleX
        val localRng = Random(1000 + level.index * 77)
        var attempts = 0
        var id = 1
        val clusterCenters = when (level.index) {
            0 -> listOf(Vec2(-3.2f, -1.0f), Vec2(-5.4f, -4.2f), Vec2(-1.6f, 2.8f))
            1 -> listOf(Vec2(-8f, -5f), Vec2(1f, 8f), Vec2(-6f, 2f))
            2 -> listOf(Vec2(-8f, 6f), Vec2(8f, -6f), Vec2(0f, -9f), Vec2(0f, 9f))
            3 -> listOf(Vec2(-7f, -6f), Vec2(7f, 6f), Vec2(-6f, 7f), Vec2(6f, -7f))
            4 -> listOf(Vec2(-11f, -3f), Vec2(11f, 3f), Vec2(-9f, 10f), Vec2(10f, -10f))
            5 -> listOf(Vec2(-2.5f, -3.5f), Vec2(2.5f, -3.5f), Vec2(0f, 1.5f)) // Relief glade: cozy central clusters
            6 -> listOf(Vec2(-8f, -6f), Vec2(8f, 6f), Vec2(0f, -8f), Vec2(0f, 8f))
            7 -> listOf(Vec2(-5f, -9f), Vec2(5f, 9f), Vec2(-6f, 8f), Vec2(6f, -8f))
            8 -> listOf(Vec2(-10f, 6f), Vec2(10f, -6f), Vec2(0f, -11f), Vec2(0f, 11f))
            else -> listOf(Vec2(-11f, -4f), Vec2(11f, 4f), Vec2(-10f, 10f), Vec2(10f, -10f))
        }
        val spread = if (level.index == 0 || level.index == 5) 3.4f else 5.2f
        while (sheep.size < level.sheepCount && attempts < 550) {
            attempts++
            val cluster = clusterCenters[sheep.size % clusterCenters.size]
            val angle = localRng.nextFloat() * (2f * PI.toFloat())
            val dist = 1.0f + localRng.nextFloat() * spread
            val sx = (cluster.x * scaleX + cos(angle) * dist * scaleX.coerceAtMost(1.25f)).coerceIn(-halfX, halfX)
            val sz = (cluster.z * scaleZ + sin(angle) * dist * scaleZ.coerceAtLeast(0.75f)).coerceIn(-halfZ, halfZ)

            val insidePen = level.pens.any { p ->
                sx >= p.centerX - p.halfWidth - 1.5f && sx <= p.centerX + p.halfWidth + 1.5f &&
                    sz >= p.centerZ - p.halfDepth - 1.5f && sz <= p.centerZ + p.halfDepth + 1.5f
            }
            val hitsObstacle = level.obstacles.any { o -> hypot(sx - o.x, sz - o.z) < o.radius + 1.2f }
            val hitsSheep = sheep.any { o -> hypot(sx - o.x, sz - o.z) < 1.35f }
            if (!insidePen && !hitsObstacle && !hitsSheep) {
                val spawnSlot = sheep.size
                val archetype = chooseArchetypeForSlot(spawnSlot, level.sheepCount, level.index)
                val baseScale = 0.92f + localRng.nextFloat() * 0.16f
                sheep.add(
                    SheepEntity(
                        id = id++,
                        x = sx,
                        z = sz,
                        yawDeg = localRng.nextFloat() * 360f,
                        hopPhase = localRng.nextFloat() * 6.28f,
                        woolTint = 0.94f + localRng.nextFloat() * 0.08f,
                        scale = baseScale * archetype.scaleMultiplier,
                        wanderAngle = localRng.nextFloat() * 6.28f,
                        wanderTimer = 1f + localRng.nextFloat() * 2.5f,
                        archetype = archetype
                    )
                )
            }
        }
    }

    private fun chooseArchetypeForSlot(slot: Int, totalSheep: Int, levelIndex: Int): SheepArchetype {
        // Keep the first slots standard on Level 1 onboarding so early herding is super intuitive
        if (levelIndex == 0) {
            return when (slot) {
                totalSheep - 1 -> SheepArchetype.GOLDEN_SHY
                totalSheep - 2 -> SheepArchetype.LAMB
                else -> SheepArchetype.STANDARD
            }
        }
        return when {
            slot == totalSheep - 1 -> SheepArchetype.GOLDEN_SHY
            totalSheep >= 14 && slot == totalSheep - 2 -> SheepArchetype.GOLDEN_SHY
            slot % 6 == 3 -> SheepArchetype.STUBBORN_RAM
            slot % 5 == 4 -> SheepArchetype.LAMB
            else -> SheepArchetype.STANDARD
        }
    }

    fun triggerDogBark() {
        var didBark = false
        synchronized(stateLock) {
            if (phase != GamePhase.PLAYING || dog.barkCooldown > 0f) return
            dog.barkCooldown = 1.35f
            dog.recallTimer = 0f
            hasUsedBark = true
            didBark = true
            triggerCameraShake(strength = 0.22f, duration = 0.16f)
            rings.add(RingEffect(dog.x, dog.z, RingEffectType.BARK, maxAge = 0.65f, maxRadius = 7.8f))

            val penCounts = IntArray(level.pens.size)
            for (s in sheep) {
                if (s.isPenned && s.penId in penCounts.indices) penCounts[s.penId]++
            }
            val openPens = level.pens.filter { penCounts[it.id] < it.capacity || level.pens.size == 1 }

            // Compute active flock center so barking on a stray nudges it back into the herd
            var flockX = 0f; var flockZ = 0f; var flockN = 0
            for (s in sheep) {
                if (!s.isPenned && !s.isLost) {
                    flockX += s.x; flockZ += s.z; flockN++
                }
            }
            if (flockN > 0) {
                flockX /= flockN; flockZ /= flockN
            }

            for (s in sheep) {
                if (s.isPenned || s.isLost) continue
                val dx = s.x - dog.x
                val dz = s.z - dog.z
                val d = hypot(dx, dz)
                if (d < 9.5f && d > 0.05f) {
                    val nx = dx / d
                    val nz = dz / d
                    var pushDirX = nx
                    var pushDirZ = nz

                    // If an open corral gate lies generally ahead of the dog's bark, guide the surge cleanly toward it
                    val bestPen = openPens.minByOrNull { p ->
                        val g = p.gateCenter()
                        hypot(g.x - s.x, g.z - s.z)
                    }
                    if (bestPen != null) {
                        val g = bestPen.gateCenter()
                        val gx = g.x - s.x
                        val gz = g.z - s.z
                        val gLen = hypot(gx, gz)
                        if (gLen > 0.2f && gLen < 16f) {
                            val gnx = gx / gLen
                            val gnz = gz / gLen
                            val gateAlign = gnx * nx + gnz * nz
                            if (gateAlign > 0.15f) {
                                pushDirX = pushDirX * 0.66f + gnx * 0.34f
                                pushDirZ = pushDirZ * 0.66f + gnz * 0.34f
                            }
                        }
                    }

                    // Pull isolated strays slightly inward toward the main herd on bark
                    if (flockN >= 2) {
                        val fx = flockX - s.x
                        val fz = flockZ - s.z
                        val fLen = hypot(fx, fz)
                        if (fLen > 3.2f) {
                            val fnx = fx / fLen
                            val fnz = fz / fLen
                            if (fnx * nx + fnz * nz > -0.1f) {
                                pushDirX += fnx * 0.28f
                                pushDirZ += fnz * 0.28f
                            }
                        }
                    }

                    val pLen = hypot(pushDirX, pushDirZ).coerceAtLeast(0.01f)
                    val push = ((9.5f - d) / 9.5f) * 8.6f * s.archetype.evaderWeight
                    s.vx += (pushDirX / pLen) * push
                    s.vz += (pushDirZ / pLen) * push
                    // Sharp acoustic cue resets habituation
                    s.habituation = 0f
                    if (s.archetype == SheepArchetype.GOLDEN_SHY && d < 6.0f) {
                        s.panicLevel = (s.panicLevel + 0.45f).coerceAtMost(0.9f)
                    }
                }
            }

            for (w in wolves) {
                if (!w.alive || w.behavior == WolfBehavior.FLEEING) continue
                val d = hypot(w.x - dog.x, w.z - dog.z)
                if (d < 10.5f) {
                    val isPreStrikeIntercept =
                        (w.behavior == WolfBehavior.TELEGRAPHING || w.behavior == WolfBehavior.SPRINTING) &&
                            !w.hasTriggeredPanic
                    w.fearMeter += if (isPreStrikeIntercept) 1.0f else 0.72f
                    w.lungeTimer = 0f
                    if (isPreStrikeIntercept) {
                        awardWolfInterception(w)
                    } else if (w.fearMeter >= 1.0f) {
                        scareWolfAway(w)
                    }
                }
            }
        }
        if (didBark) onSoundEvent(SoundEvent.BARK)
    }

    fun triggerShepherdWhistle() {
        var didWhistle = false
        synchronized(stateLock) {
            if (phase != GamePhase.PLAYING || shepherd.whistleCooldown > 0f) return
            shepherd.whistleCooldown = 2.0f
            dog.recallTimer = 2.6f
            whistleGatherTimer = 2.8f
            didWhistle = true
            rings.add(RingEffect(shepherd.x, shepherd.z, RingEffectType.WHISTLE, maxAge = 0.8f, maxRadius = 9.5f))
            rings.add(RingEffect(shepherd.x, shepherd.z, RingEffectType.LEAD_AURA, maxAge = 1.4f, maxRadius = 6.2f))

            for (s in sheep) {
                if (s.isPenned || s.isLost) continue
                val d = hypot(s.x - shepherd.x, s.z - shepherd.z)
                if (d < 15.0f) {
                    s.panicLevel *= 0.22f
                    s.dangerTimer *= 0.35f
                    s.habituation = 0f
                }
            }
        }
        if (didWhistle) onSoundEvent(SoundEvent.WHISTLE)
    }

    /**
     * Booster 1: Golden Horn — emits a pasture-wide golden call that calms every sheep,
     * guides the flock smoothly toward the nearest open corral gate for 5s, and chases away prowling wolves.
     */
    fun triggerGoldenHorn(): Boolean {
        var activated = false
        synchronized(stateLock) {
            if (phase != GamePhase.PLAYING || goldenHornActiveTimer > 0.2f) return false
            goldenHornActiveTimer = GOLDEN_HORN_DURATION
            hasUsedBooster = true
            activated = true
            triggerCameraShake(strength = 0.30f, duration = 0.24f)
            rings.add(
                RingEffect(
                    x = shepherd.x,
                    z = shepherd.z,
                    type = RingEffectType.GOLDEN_HORN,
                    maxAge = 1.1f,
                    maxRadius = 18.0f
                )
            )
            for (s in sheep) {
                if (s.isPenned || s.isLost) continue
                s.panicLevel = 0f
                s.dangerTimer = 0f
            }
            for (w in wolves) {
                if (w.alive && w.behavior != WolfBehavior.FLEEING) {
                    scareWolfAway(w)
                }
            }
        }
        if (activated) onSoundEvent(SoundEvent.GOLDEN_HORN)
        return activated
    }

    /**
     * Booster 2: Swift Gallop — supercharges horse & dog speed (+35%) and herding aura (+25%)
     * for 6 seconds with golden hoof trails.
     */
    fun triggerSwiftGallop(): Boolean {
        var activated = false
        synchronized(stateLock) {
            if (phase != GamePhase.PLAYING || swiftGallopActiveTimer > 0.2f) return false
            swiftGallopActiveTimer = SWIFT_GALLOP_DURATION
            hasUsedBooster = true
            activated = true
            rings.add(RingEffect(shepherd.x, shepherd.z, RingEffectType.COMBO_BURST, maxAge = 0.7f, maxRadius = 6.5f))
            rings.add(RingEffect(dog.x, dog.z, RingEffectType.COMBO_BURST, maxAge = 0.7f, maxRadius = 5.0f))
            for (k in 0 until 6) {
                spawnDust(shepherd.x, shepherd.z, 0.34f, golden = true)
            }
        }
        if (activated) onSoundEvent(SoundEvent.SWIFT_GALLOP)
        return activated
    }

    private fun scareWolfAway(w: WolfEntity) {
        w.behavior = WolfBehavior.FLEEING
        w.fearMeter = 1f
        w.lungeTimer = 0f
        w.telegraphTimer = 0f
        wolvesChased++
        showBanner(R.string.wolf_fled_notice, isAlert = false, duration = 2.4f)
        onSoundEvent(SoundEvent.WOLF_FLED)
    }

    private fun awardWolfInterception(w: WolfEntity) {
        w.behavior = WolfBehavior.FLEEING
        w.fearMeter = 1f
        w.lungeTimer = 0f
        w.telegraphTimer = 0f
        wolvesChased++

        // Cancel panic contagion on nearby sheep & reward tactical interception with combo boost!
        for (s in sheep) {
            if (!s.isPenned && !s.isLost && hypot(s.x - w.x, s.z - w.z) < 10f) {
                s.panicLevel *= 0.25f
                s.dangerTimer = 0f
            }
        }
        comboCount = if (comboTimer > 0f) comboCount + 2 else 2
        comboTimer = COMBO_WINDOW_SEC * activeDda.comboWindowScale
        if (comboCount > maxCombo) maxCombo = comboCount
        if (level.boostersUnlocked) {
            boosterCharge = (boosterCharge + 0.45f).coerceAtMost(1.0f)
        }
        rings.add(RingEffect(w.x, w.z, RingEffectType.INTERCEPT_BONUS, maxAge = 0.95f, maxRadius = 5.6f))
        scorePopups.add(
            ScorePopup(
                id = nextPopupId++,
                x = w.x,
                z = w.z,
                label = "x$comboCount!",
                isCombo = true
            )
        )
        for (k in 0 until 5) {
            spawnDust(w.x, w.z, 0.32f, golden = true)
        }
        triggerCameraShake(strength = 0.24f, duration = 0.18f)
        showBanner(R.string.wolf_intercepted_notice, isAlert = false, duration = 2.4f)
        onSoundEvent(SoundEvent.COMBO_X2)
    }

    private fun triggerCameraShake(strength: Float, duration: Float) {
        if (strength >= cameraShakeStrength || cameraShakeTimer <= 0f) {
            cameraShakeStrength = strength
            cameraShakeDuration = duration
            cameraShakeTimer = duration
        }
    }

    private fun showBanner(resId: Int, isAlert: Boolean, duration: Float) {
        statusBannerRes = resId
        statusBannerAlert = isAlert
        statusBannerTimer = duration
    }

    fun step(rawDt: Float) {
        val dt = rawDt.coerceIn(0.001f, 0.05f)
        var pendingSound: SoundEvent? = null
        var pendingPhase: GamePhase? = null
        var earnedBonusBooster = false

        synchronized(stateLock) {
            if (phase == GamePhase.MENU) {
                menuOrbitTime += dt
                duskProgress = 0.12f
                for (s in sheep) {
                    s.hopPhase += dt * 1.4f
                }
                return
            }
            if (phase != GamePhase.PLAYING) {
                return
            }

            elapsedSec += dt
            sunsetRemainingSec = (sunsetRemainingSec - dt).coerceAtLeast(0f)
            duskProgress = (1f - sunsetRemainingSec / sunsetDurationSec.coerceAtLeast(1f)).coerceIn(0f, 1f)

            if (comboTimer > 0f) {
                comboTimer = (comboTimer - dt).coerceAtLeast(0f)
                if (comboTimer <= 0f) {
                    comboCount = 0
                }
            }
            if (goldenHornActiveTimer > 0f) {
                goldenHornActiveTimer = (goldenHornActiveTimer - dt).coerceAtLeast(0f)
            }
            if (swiftGallopActiveTimer > 0f) {
                swiftGallopActiveTimer = (swiftGallopActiveTimer - dt).coerceAtLeast(0f)
            }
            if (whistleGatherTimer > 0f) {
                whistleGatherTimer = (whistleGatherTimer - dt).coerceAtLeast(0f)
            }
            if (statusBannerTimer > 0f) {
                statusBannerTimer -= dt
                if (statusBannerTimer <= 0f) {
                    statusBannerRes = null
                }
            }
            if (dog.barkCooldown > 0f) dog.barkCooldown = (dog.barkCooldown - dt).coerceAtLeast(0f)
            if (shepherd.whistleCooldown > 0f) shepherd.whistleCooldown = (shepherd.whistleCooldown - dt).coerceAtLeast(0f)
            if (cameraShakeTimer > 0f) cameraShakeTimer = (cameraShakeTimer - dt).coerceAtLeast(0f)

            // Track early-session input & friction stalls
            val hasInput = hypot(shepherdInputX, shepherdInputZ) > 0.08f || hypot(dogInputX, dogInputZ) > 0.08f
            if (hasInput) {
                hasUsedMovement = true
                if (firstInputElapsedSec < 0f) firstInputElapsedSec = elapsedSec
                currentIdleSec = 0f
                countedCurrentIdle = false
            } else if (firstInputElapsedSec >= 0f) {
                currentIdleSec += dt
                if (currentIdleSec >= 6.0f && !countedCurrentIdle) {
                    idleStalls++
                    countedCurrentIdle = true
                }
            }

            // Rebuild zero-allocation Spatial Hash Grid & Global Center of Mass once per tick
            flockModel.prepareFrame(sheep)

            updateShepherd(dt)
            updateDog(dt)
            val (sheepSound, boosterEarnedNow) = updateSheepFlock(dt)
            if (sheepSound != null) pendingSound = sheepSound
            if (boosterEarnedNow) earnedBonusBooster = true

            val wolfSound = updateWolves(dt)
            if (wolfSound != null) pendingSound = wolfSound
            updateEffects(dt)

            // Sample 4Hz trajectory replay frames for first 3 sessions
            if (recordReplayFrames && replayFrames.size < 240) {
                replaySampleAccum += dt
                if (replaySampleAccum >= 0.25f) {
                    replaySampleAccum = 0f
                    val halfX = level.worldHalfX
                    val halfZ = level.worldHalfZ
                    fun normX(v: Float): Float = ((v + halfX) / (halfX * 2f)).coerceIn(0f, 1f)
                    fun normZ(v: Float): Float = ((v + halfZ) / (halfZ * 2f)).coerceIn(0f, 1f)
                    val activeWolf = wolves.firstOrNull { it.alive && it.behavior != WolfBehavior.FLEEING }
                    replayFrames.add(
                        ReplayFrame(
                            tSec = elapsedSec,
                            shepherdNormX = normX(shepherd.x),
                            shepherdNormZ = normZ(shepherd.z),
                            dogNormX = normX(dog.x),
                            dogNormZ = normZ(dog.z),
                            pennedCount = sheep.count { it.isPenned },
                            totalSheep = sheep.size,
                            wolfActive = activeWolf != null,
                            wolfNormX = activeWolf?.let { normX(it.x) } ?: 0.5f,
                            wolfNormZ = activeWolf?.let { normZ(it.z) } ?: 0.5f
                        )
                    )
                }
            }

            // Victory / Defeat checks
            val total = sheep.size
            val penned = sheep.count { it.isPenned }
            val lost = sheep.count { it.isLost }
            val active = total - penned - lost

            if (active == 0 && penned > 0) {
                phase = GamePhase.VICTORY
                pendingPhase = GamePhase.VICTORY
                pendingSound = SoundEvent.VICTORY
            } else if (lost > total / 2) {
                defeatReason = DefeatReason.WOLVES
                phase = GamePhase.DEFEAT
                pendingPhase = GamePhase.DEFEAT
                pendingSound = SoundEvent.DEFEAT
            } else if (sunsetRemainingSec <= 0f) {
                defeatReason = DefeatReason.NIGHTFALL
                phase = GamePhase.DEFEAT
                pendingPhase = GamePhase.DEFEAT
                pendingSound = SoundEvent.DEFEAT
            }
        }

        if (earnedBonusBooster) onBoosterChargeFull()
        pendingSound?.let { onSoundEvent(it) }
        pendingPhase?.let { onPhaseChanged(it) }
    }

    private fun updateShepherd(dt: Float) {
        val ix = shepherdInputX
        val iz = shepherdInputZ
        val mag = hypot(ix, iz).coerceAtMost(1f)
        val speedBoost = if (swiftGallopActiveTimer > 0f) 1.38f else 1.0f
        val maxSpeed = 8.4f * speedBoost
        val targetVx = if (mag > 0.06f) ix * maxSpeed else 0f
        val targetVz = if (mag > 0.06f) iz * maxSpeed else 0f

        val accel = if (mag > 0.06f) 8.8f else 9.5f
        shepherd.vx += (targetVx - shepherd.vx) * (accel * dt).coerceAtMost(1f)
        shepherd.vz += (targetVz - shepherd.vz) * (accel * dt).coerceAtMost(1f)

        shepherd.x += shepherd.vx * dt
        shepherd.z += shepherd.vz * dt

        val resolved = resolveWorldAndFenceCollision(shepherd.x, shepherd.z, radius = 0.85f, allowGateEntry = true)
        shepherd.x = resolved.x
        shepherd.z = resolved.z

        val speed = hypot(shepherd.vx, shepherd.vz)
        if (speed > 0.35f) {
            val desiredYaw = (atan2(shepherd.vx, shepherd.vz) * 180.0 / PI).toFloat()
            shepherd.yawDeg = lerpAngleDeg(shepherd.yawDeg, desiredYaw, (11f * dt).coerceAtMost(1f))
            shepherd.gallopPhase += dt * (4.2f + speed * 1.15f)
            dustSpawnAccum += dt * speed
            val threshold = if (swiftGallopActiveTimer > 0f) 0.72f else 1.35f
            if (dustSpawnAccum > threshold) {
                dustSpawnAccum = 0f
                spawnDust(shepherd.x, shepherd.z, if (swiftGallopActiveTimer > 0f) 0.34f else 0.30f, golden = swiftGallopActiveTimer > 0f)
            }
        } else {
            shepherd.gallopPhase += dt * 0.8f
        }
    }

    private fun updateDog(dt: Float) {
        val ix = dogInputX
        val iz = dogInputZ
        val mag = hypot(ix, iz).coerceAtMost(1f)

        var targetVx = 0f
        var targetVz = 0f
        val speedBoost = if (swiftGallopActiveTimer > 0f) 1.32f else 1.0f
        val dogMaxSpeed = 10.6f * speedBoost

        if (mag > 0.06f) {
            dog.recallTimer = 0f
            dog.mode = DogMode.MANUAL
            targetVx = ix * dogMaxSpeed
            targetVz = iz * dogMaxSpeed
        } else if (dog.recallTimer > 0f) {
            dog.recallTimer -= dt
            dog.mode = DogMode.RECALL
            val yawRad = (shepherd.yawDeg * PI / 180.0).toFloat()
            val flankX = shepherd.x + cos(yawRad) * 2.2f
            val flankZ = shepherd.z - sin(yawRad) * 2.2f
            val dx = flankX - dog.x
            val dz = flankZ - dog.z
            val dist = hypot(dx, dz)
            if (dist > 1.0f) {
                val spd = dogMaxSpeed * 1.08f
                targetVx = (dx / dist) * spd
                targetVz = (dz / dist) * spd
            } else {
                dog.recallTimer = 0f
            }
        } else {
            // Semi-autonomous Strömbom (2014) Border Collie FSM: Collecting / Driving / 3ra Slowdown / Combing / Intercepting
            val penCounts = IntArray(level.pens.size)
            for (s in sheep) {
                if (s.isPenned && s.penId in penCounts.indices) penCounts[s.penId]++
            }
            val openPens = level.pens.filter { penCounts[it.id] < it.capacity || level.pens.size == 1 }
            flockModel.computeAutonomousDogVelocity(
                dt = dt,
                dog = dog,
                shepherd = shepherd,
                sheep = sheep,
                wolves = wolves,
                openPens = openPens,
                level = level,
                dogMaxSpeed = dogMaxSpeed
            )
            targetVx = flockModel.outDogVx
            targetVz = flockModel.outDogVz
        }

        val accel = if (mag > 0.06f || dog.recallTimer > 0f || dog.mode == DogMode.INTERCEPTING) 13.0f else 9.5f
        dog.vx += (targetVx - dog.vx) * (accel * dt).coerceAtMost(1f)
        dog.vz += (targetVz - dog.vz) * (accel * dt).coerceAtMost(1f)

        dog.x += dog.vx * dt
        dog.z += dog.vz * dt

        // Soft physical body separation so a sprinting dog drives sheep cleanly instead of phasing through them
        val minDogSheepDist = 1.08f
        for (i in sheep.indices) {
            val s = sheep[i]
            if (s.isPenned || s.isLost) continue
            val dx = dog.x - s.x
            val dz = dog.z - s.z
            val dSq = dx * dx + dz * dz
            if (dSq < minDogSheepDist * minDogSheepDist && dSq > 0.0001f) {
                val d = sqrt(dSq)
                val push = (minDogSheepDist - d)
                dog.x += (dx / d) * push * 0.85f
                dog.z += (dz / d) * push * 0.85f
            }
        }

        val resolved = resolveWorldAndFenceCollision(dog.x, dog.z, radius = 0.50f, allowGateEntry = true)
        dog.x = resolved.x
        dog.z = resolved.z

        val speed = hypot(dog.vx, dog.vz)
        if (speed > 0.35f) {
            val desiredYaw = (atan2(dog.vx, dog.vz) * 180.0 / PI).toFloat()
            dog.yawDeg = lerpAngleDeg(dog.yawDeg, desiredYaw, (15f * dt).coerceAtMost(1f))
            dog.runPhase += dt * (5.5f + speed * 1.35f)
            if (speed > 6.5f && rng.nextFloat() < dt * (if (swiftGallopActiveTimer > 0f) 10f else 6f)) {
                spawnDust(dog.x, dog.z, 0.20f, golden = swiftGallopActiveTimer > 0f)
            }
        } else {
            val activeWolf = wolves.firstOrNull { it.alive && it.behavior != WolfBehavior.FLEEING }
            if (activeWolf != null) {
                val desiredYaw = (atan2(activeWolf.x - dog.x, activeWolf.z - dog.z) * 180.0 / PI).toFloat()
                dog.yawDeg = lerpAngleDeg(dog.yawDeg, desiredYaw, (6f * dt).coerceAtMost(1f))
            }
            dog.runPhase += dt * 1.6f
        }
    }

    private fun updateSheepFlock(dt: Float): Pair<SoundEvent?, Boolean> {
        var eventSound: SoundEvent? = null
        var boosterEarned = false
        val penCounts = IntArray(level.pens.size)
        for (s in sheep) {
            if (s.isPenned && s.penId in penCounts.indices) {
                penCounts[s.penId]++
            }
        }
        val auraBoost = if (swiftGallopActiveTimer > 0f) 1.25f else 1.0f

        val shSpeed = hypot(shepherd.vx, shepherd.vz)
        val shHeadingX = if (shSpeed > 0.35f) shepherd.vx / shSpeed else sin(shepherd.yawDeg * PI.toFloat() / 180f)
        val shHeadingZ = if (shSpeed > 0.35f) shepherd.vz / shSpeed else cos(shepherd.yawDeg * PI.toFloat() / 180f)
        val shActiveRatio = (shSpeed / 8.4f).coerceIn(0f, 1f)

        val dgSpeed = hypot(dog.vx, dog.vz)
        val dgHeadingX = if (dgSpeed > 0.35f) dog.vx / dgSpeed else sin(dog.yawDeg * PI.toFloat() / 180f)
        val dgHeadingZ = if (dgSpeed > 0.35f) dog.vz / dgSpeed else cos(dog.yawDeg * PI.toFloat() / 180f)
        val dgActiveRatio = (dgSpeed / 10.6f).coerceIn(0f, 1f)

        val openPens = level.pens.filter { penCounts[it.id] < it.capacity || level.pens.size == 1 }

        for (i in sheep.indices) {
            val s = sheep[i]
            if (s.isLost) continue

            if (s.isPenned) {
                // Lightweight peaceful grazing state (excluded from Spatial Hash Grid!)
                s.panicLevel = (s.panicLevel - dt * 1.5f).coerceAtLeast(0f)
                s.dangerTimer = 0f
                s.contactPressure = 0f
                s.jamTimer = 0f
                s.yieldTimer = 0f
                s.wanderTimer -= dt
                if (s.wanderTimer <= 0f) {
                    s.wanderTimer = 1.8f + rng.nextFloat() * 2.5f
                    s.wanderAngle = rng.nextFloat() * (2f * PI.toFloat())
                }
                var fx = cos(s.wanderAngle) * 0.65f
                var fz = sin(s.wanderAngle) * 0.65f
                for (j in sheep.indices) {
                    if (j == i) continue
                    val other = sheep[j]
                    if (!other.isPenned || other.penId != s.penId) continue
                    val dx = s.x - other.x
                    val dz = s.z - other.z
                    val d = hypot(dx, dz)
                    if (d < 1.35f && d > 0.01f) {
                        fx += (dx / d) * (1.35f - d) * 2.4f
                        fz += (dz / d) * (1.35f - d) * 2.4f
                    }
                }
                s.vx += (fx - s.vx) * (4f * dt).coerceAtMost(1f)
                s.vz += (fz - s.vz) * (4f * dt).coerceAtMost(1f)
                s.x += s.vx * dt
                s.z += s.vz * dt

                val pen = level.pens.getOrNull(s.penId)
                if (pen != null) {
                    val m = 0.85f
                    s.x = s.x.coerceIn(pen.centerX - pen.halfWidth + m, pen.centerX + pen.halfWidth - m)
                    s.z = s.z.coerceIn(pen.centerZ - pen.halfDepth + m, pen.centerZ + pen.halfDepth - m)
                }
                val spd = hypot(s.vx, s.vz)
                if (spd > 0.15f) {
                    s.yawDeg = lerpAngleDeg(s.yawDeg, (atan2(s.vx, s.vz) * 180.0 / PI).toFloat(), (5f * dt).coerceAtMost(1f))
                    s.hopPhase += dt * (2.2f + spd * 1.5f)
                }
                continue
            }

            // Spatial-hash Strömbom (2014) + ANTS 2026 Hybrid + Helbing Faster-is-Slower force solver
            flockModel.computeSheepForces(
                dt = dt,
                sheepIndex = i,
                sheep = sheep,
                shepherd = shepherd,
                dog = dog,
                wolves = wolves,
                openPens = openPens,
                level = level,
                auraBoost = auraBoost,
                whistleGatherTimer = whistleGatherTimer,
                goldenHornActiveTimer = goldenHornActiveTimer,
                gateFunnelScale = activeDda.gateFunnelScale,
                shSpeed = shSpeed,
                shHeadingX = shHeadingX,
                shHeadingZ = shHeadingZ,
                shActiveRatio = shActiveRatio,
                dgSpeed = dgSpeed,
                dgHeadingX = dgHeadingX,
                dgHeadingZ = dgHeadingZ,
                dgActiveRatio = dgActiveRatio
            )

            var steerX = flockModel.outSteerX
            var steerZ = flockModel.outSteerZ
            val maxSpeed = flockModel.outMaxSpeed

            // Gentle idle wander when unpressured
            s.wanderTimer -= dt
            if (s.wanderTimer <= 0f) {
                s.wanderTimer = 1.6f + rng.nextFloat() * 2.4f
                s.wanderAngle = rng.nextFloat() * (2f * PI.toFloat())
            }
            if (hypot(steerX, steerZ) < 0.8f) {
                steerX += cos(s.wanderAngle) * 0.85f
                steerZ += sin(s.wanderAngle) * 0.85f
            }

            s.vx += steerX * dt * 2.9f
            s.vz += steerZ * dt * 2.9f
            val drag = (1f - 3.0f * dt).coerceIn(0.5f, 0.99f)
            s.vx *= drag
            s.vz *= drag

            val spd = hypot(s.vx, s.vz)
            if (spd > maxSpeed) {
                s.vx = (s.vx / spd) * maxSpeed
                s.vz = (s.vz / spd) * maxSpeed
            }

            s.x += s.vx * dt
            s.z += s.vz * dt

            val resolved = resolveWorldAndFenceCollision(s.x, s.z, radius = FlockBehaviorModel.SHEEP_BODY_RADIUS, allowGateEntry = true)
            s.x = resolved.x
            s.z = resolved.z

            val finalSpeed = hypot(s.vx, s.vz)
            if (finalSpeed > 0.25f) {
                val targetYaw = (atan2(s.vx, s.vz) * 180.0 / PI).toFloat()
                s.yawDeg = lerpAngleDeg(s.yawDeg, targetYaw, (9f * dt).coerceAtMost(1f))
                s.hopPhase += dt * (4.0f + finalSpeed * 1.9f + s.panicLevel * 4.5f)
            } else {
                s.hopPhase += dt * 1.2f
            }

            // Deep Pen Entry Counting: only registers once sheep is >= 1.15 units inside past gate threshold!
            for (pen in level.pens) {
                val hasSpace = penCounts[pen.id] < pen.capacity || level.pens.size == 1
                if (hasSpace && flockModel.isDeepInsidePen(s.x, s.z, pen)) {
                    s.isPenned = true
                    s.penId = pen.id
                    s.panicLevel = 0f
                    s.dangerTimer = 0f
                    s.contactPressure = 0f
                    s.jamTimer = 0f
                    s.yieldTimer = 0f
                    penCounts[pen.id]++
                    if (firstSheepElapsedSec < 0f) firstSheepElapsedSec = elapsedSec

                    val comboIncrement = if (s.archetype == SheepArchetype.GOLDEN_SHY) 2 else 1
                    if (comboTimer > 0f) {
                        comboCount += comboIncrement
                    } else {
                        comboCount = comboIncrement
                    }
                    comboTimer = COMBO_WINDOW_SEC * activeDda.comboWindowScale
                    if (comboCount > maxCombo) maxCombo = comboCount

                    val isSpecial = s.archetype == SheepArchetype.GOLDEN_SHY || s.archetype == SheepArchetype.STUBBORN_RAM
                    val isCombo = comboCount >= 2 || isSpecial
                    val label = when {
                        s.archetype == SheepArchetype.GOLDEN_SHY -> "★ x$comboCount!"
                        comboCount >= 2 -> "x$comboCount!"
                        else -> "+1"
                    }
                    rings.add(
                        RingEffect(
                            x = s.x,
                            z = s.z,
                            type = if (isCombo) RingEffectType.COMBO_BURST else RingEffectType.PENNED,
                            maxAge = if (isCombo) 0.85f else 0.75f,
                            maxRadius = if (isCombo) 4.4f else 2.8f
                        )
                    )
                    val gate = pen.gateCenter()
                    scorePopups.add(
                        ScorePopup(
                            id = nextPopupId++,
                            x = (s.x + gate.x) * 0.5f,
                            z = (s.z + gate.z) * 0.5f,
                            label = label,
                            isCombo = isCombo
                        )
                    )
                    if (isCombo) {
                        triggerCameraShake(strength = 0.16f, duration = 0.14f)
                        for (k in 0 until 4) {
                            spawnDust(s.x, s.z, 0.28f, golden = true)
                        }
                        if (level.boostersUnlocked) {
                            val chargeAdd = when (s.archetype) {
                                SheepArchetype.GOLDEN_SHY -> 0.50f
                                SheepArchetype.STUBBORN_RAM -> 0.40f
                                else -> 0.34f
                            }
                            boosterCharge += chargeAdd
                            if (boosterCharge >= 1.0f) {
                                boosterCharge -= 1.0f
                                boosterEarned = true
                            }
                        }
                    }

                    showBanner(R.string.sheep_penned_notice, isAlert = false, duration = 1.5f)
                    eventSound = when {
                        comboCount >= 4 -> SoundEvent.COMBO_MEGA
                        comboCount == 3 -> SoundEvent.COMBO_X3
                        comboCount == 2 -> SoundEvent.COMBO_X2
                        else -> SoundEvent.SHEEP_PENNED
                    }
                    break
                }
            }
        }
        return Pair(eventSound, boosterEarned)
    }

    private fun updateWolves(dt: Float): SoundEvent? {
        var eventSound: SoundEvent? = null

        val activeUnpenned = sheep.any { !it.isPenned && !it.isLost }
        val activeWolfCount = wolves.count { it.alive }

        if (level.maxSimultaneousWolves > 0 && activeUnpenned && activeWolfCount < level.maxSimultaneousWolves) {
            wolfSpawnTimer -= dt
            if (wolfSpawnTimer <= 0f) {
                spawnWolf()
                wolfSpawnTimer = level.wolfRespawnSec * activeDda.wolfSpawnDelayScale
                eventSound = SoundEvent.WOLF_HOWL
            }
        }

        val iterator = wolves.iterator()
        while (iterator.hasNext()) {
            val w = iterator.next()
            if (!w.alive) {
                iterator.remove()
                continue
            }

            val result = wolfFsm.stepWolf(
                dt = dt,
                w = w,
                shepherd = shepherd,
                dog = dog,
                sheep = sheep,
                flockModel = flockModel,
                level = level,
                wolfSpeedScale = activeDda.wolfSpeedScale,
                wolfLungeWindowSec = activeDda.wolfLungeWindowSec,
                resolveCollision = { x, z, r ->
                    resolveWorldAndFenceCollision(x, z, radius = r, allowGateEntry = false)
                }
            )

            when (result.event) {
                WolfPredatorFsm.StepEvent.TELEGRAPH_STARTED -> {
                    rings.add(RingEffect(result.focusX, result.focusZ, RingEffectType.WOLF_ALERT, maxAge = 0.85f, maxRadius = 4.6f))
                    eventSound = SoundEvent.WOLF_HOWL
                }
                WolfPredatorFsm.StepEvent.PANIC_WAVE_TRIGGERED -> {
                    rings.add(RingEffect(result.focusX, result.focusZ, RingEffectType.PANIC_WAVE, maxAge = 0.95f, maxRadius = 8.4f))
                    triggerCameraShake(strength = 0.25f, duration = 0.20f)
                }
                WolfPredatorFsm.StepEvent.INTERCEPTED_BY_DOG -> {
                    awardWolfInterception(w)
                    eventSound = SoundEvent.COMBO_X2
                }
                WolfPredatorFsm.StepEvent.SCARED_AWAY -> {
                    scareWolfAway(w)
                    eventSound = SoundEvent.WOLF_FLED
                }
                WolfPredatorFsm.StepEvent.SHEEP_LOST -> {
                    triggerCameraShake(strength = 0.65f, duration = 0.38f)
                    rings.add(RingEffect(result.focusX, result.focusZ, RingEffectType.WOLF_ALERT, maxAge = 0.85f, maxRadius = 4.2f))
                    showBanner(R.string.wolf_attack_warning, isAlert = true, duration = 2.6f)
                    eventSound = SoundEvent.SHEEP_LOST
                }
                WolfPredatorFsm.StepEvent.NONE -> Unit
            }
        }

        return eventSound
    }

    private fun spawnWolf() {
        val edgeX = level.worldHalfX + 1.5f
        val edgeZ = level.worldHalfZ + 1.5f
        val candidates = listOf(
            Vec2(-edgeX, (rng.nextFloat() - 0.5f) * edgeZ * 1.4f),
            Vec2(edgeX, (rng.nextFloat() - 0.5f) * edgeZ * 1.4f),
            Vec2((rng.nextFloat() - 0.5f) * edgeX * 1.4f, -edgeZ),
            Vec2((rng.nextFloat() - 0.5f) * edgeX * 1.4f, edgeZ),
            Vec2(-edgeX, -edgeZ * 0.65f),
            Vec2(edgeX, edgeZ * 0.65f)
        )
        // Anti-RNG fairness: pick edge farthest from BOTH shepherd AND the nearest free sheep
        // so a wolf never ambush-spawns unfairly next to a lone stray sheep!
        val freeSheep = sheep.filter { !it.isPenned && !it.isLost }
        val spawnPos = candidates.maxByOrNull { cand ->
            val distShepherd = hypot(cand.x - shepherd.x, cand.z - shepherd.z)
            val minSheepDist = freeSheep.minOfOrNull { s -> hypot(cand.x - s.x, cand.z - s.z) } ?: 20f
            minOf(distShepherd * 0.85f, minSheepDist * 1.35f)
        } ?: candidates.first()
        wolves.add(
            WolfEntity(
                id = nextWolfId++,
                x = spawnPos.x,
                z = spawnPos.z,
                yawDeg = (atan2(-spawnPos.x, -spawnPos.z) * 180.0 / PI).toFloat()
            )
        )
        rings.add(RingEffect(spawnPos.x, spawnPos.z, RingEffectType.WOLF_ALERT, maxAge = 1.0f, maxRadius = 6.0f))
        triggerCameraShake(strength = 0.35f, duration = 0.28f)
        showBanner(R.string.wolf_warning, isAlert = true, duration = 3.5f)
    }

    private fun spawnDust(x: Float, z: Float, scale: Float, golden: Boolean = false) {
        if (dust.size > 48) return
        dust.add(
            DustPuff(
                x = x + (rng.nextFloat() - 0.5f) * 0.45f,
                y = 0.14f,
                z = z + (rng.nextFloat() - 0.5f) * 0.45f,
                vx = (rng.nextFloat() - 0.5f) * 0.6f,
                vy = 0.75f + rng.nextFloat() * 0.45f,
                vz = (rng.nextFloat() - 0.5f) * 0.6f,
                baseScale = scale,
                isGolden = golden
            )
        )
    }

    private fun updateEffects(dt: Float) {
        val rIter = rings.iterator()
        while (rIter.hasNext()) {
            val r = rIter.next()
            r.age += dt
            if (r.age >= r.maxAge) rIter.remove()
        }
        val dIter = dust.iterator()
        while (dIter.hasNext()) {
            val d = dIter.next()
            d.age += dt
            d.x += d.vx * dt
            d.y += d.vy * dt
            d.z += d.vz * dt
            if (d.age >= d.maxAge) dIter.remove()
        }
        val pIter = scorePopups.iterator()
        while (pIter.hasNext()) {
            val p = pIter.next()
            p.age += dt
            if (p.age >= p.maxAge) pIter.remove()
        }
    }

    private fun resolveWorldAndFenceCollision(
        rawX: Float,
        rawZ: Float,
        radius: Float,
        allowGateEntry: Boolean
    ): Vec2 {
        val limitX = level.worldHalfX - radius
        val limitZ = level.worldHalfZ - radius
        var x = rawX.coerceIn(-limitX, limitX)
        var z = rawZ.coerceIn(-limitZ, limitZ)

        for (o in level.obstacles) {
            val dx = x - o.x
            val dz = z - o.z
            val minD = o.radius + radius
            val dSq = dx * dx + dz * dz
            if (dSq < minD * minD && dSq > 0.0001f) {
                val d = kotlin.math.sqrt(dSq)
                x = o.x + (dx / d) * minD
                z = o.z + (dz / d) * minD
            }
        }

        for (pen in level.pens) {
            val res = collideWithPenFence(x, z, radius, pen, allowGateEntry)
            x = res.x
            z = res.z
        }
        return Vec2(x, z)
    }

    private fun collideWithPenFence(
        x: Float,
        z: Float,
        r: Float,
        pen: PenZone,
        allowGateEntry: Boolean
    ): Vec2 {
        var cx = x
        var cz = z
        val x0 = pen.centerX - pen.halfWidth
        val x1 = pen.centerX + pen.halfWidth
        val z0 = pen.centerZ - pen.halfDepth
        val z1 = pen.centerZ + pen.halfDepth
        val gw = pen.gateHalfWidth - r * 0.45f
        val wallThick = 0.25f + r

        if (!allowGateEntry) {
            if (cx > x0 - r && cx < x1 + r && cz > z0 - r && cz < z1 + r) {
                val dLeft = abs(cx - (x0 - r))
                val dRight = abs((x1 + r) - cx)
                val dTop = abs(cz - (z0 - r))
                val dBot = abs((z1 + r) - cz)
                when (minOf(dLeft, dRight, dTop, dBot)) {
                    dLeft -> cx = x0 - r
                    dRight -> cx = x1 + r
                    dTop -> cz = z0 - r
                    else -> cz = z1 + r
                }
            }
            return Vec2(cx, cz)
        }

        fun collideHWall(ax: Float, bx: Float, fz: Float) {
            if (cx >= ax - r * 0.5f && cx <= bx + r * 0.5f && abs(cz - fz) < wallThick) {
                cz = if (cz >= fz) fz + wallThick else fz - wallThick
            }
        }
        fun collideVWall(az: Float, bz: Float, fx: Float) {
            if (cz >= az - r * 0.5f && cz <= bz + r * 0.5f && abs(cx - fx) < wallThick) {
                cx = if (cx >= fx) fx + wallThick else fx - wallThick
            }
        }

        if (pen.gateSide == GateSide.NORTH) {
            collideHWall(x0, pen.centerX - gw, z0)
            collideHWall(pen.centerX + gw, x1, z0)
        } else {
            collideHWall(x0, x1, z0)
        }
        if (pen.gateSide == GateSide.SOUTH) {
            collideHWall(x0, pen.centerX - gw, z1)
            collideHWall(pen.centerX + gw, x1, z1)
        } else {
            collideHWall(x0, x1, z1)
        }
        if (pen.gateSide == GateSide.WEST) {
            collideVWall(z0, pen.centerZ - gw, x0)
            collideVWall(pen.centerZ + gw, z1, x0)
        } else {
            collideVWall(z0, z1, x0)
        }
        if (pen.gateSide == GateSide.EAST) {
            collideVWall(z0, pen.centerZ - gw, x1)
            collideVWall(pen.centerZ + gw, z1, x1)
        } else {
            collideVWall(z0, z1, x1)
        }

        return Vec2(cx, cz)
    }

    private fun computeContextualHint(activeWolves: List<WolfEntity>): OnboardingHint {
        if (phase != GamePhase.PLAYING) return OnboardingHint.NONE
        return when {
            level.index == 0 && !hasUsedMovement && elapsedSec >= 2.2f -> OnboardingHint.MOVE_JOYSTICKS
            level.index == 1 && !hasUsedBark && activeWolves.isNotEmpty() -> OnboardingHint.BARK_WOLF
            level.index == 2 && level.boostersUnlocked && !hasUsedBooster && duskProgress >= 0.35f -> OnboardingHint.TRY_BOOSTER
            else -> OnboardingHint.NONE
        }
    }

    fun buildHudSnapshot(): HudSnapshot {
        synchronized(stateLock) {
            val halfX = level.worldHalfX
            val halfZ = level.worldHalfZ
            fun normX(v: Float): Float = ((v + halfX) / (halfX * 2f)).coerceIn(0f, 1f)
            fun normZ(v: Float): Float = ((v + halfZ) / (halfZ * 2f)).coerceIn(0f, 1f)

            val penned = sheep.count { it.isPenned }
            val lost = sheep.count { it.isLost }
            val activeWolves = wolves.filter { it.alive && it.behavior != WolfBehavior.FLEEING }
            val nearestWolf = activeWolves.minByOrNull { hypot(it.x - shepherd.x, it.z - shepherd.z) }
            val wolfAngle = nearestWolf?.let { atan2(it.z - shepherd.z, it.x - shepherd.x) }

            val stars = when {
                lost == 0 && elapsedSec <= level.threeStarTimeSec -> 3
                lost <= 2 && sunsetRemainingSec > 10f -> 2
                else -> 1
            }

            val penCounts = IntArray(level.pens.size)
            for (s in sheep) {
                if (s.isPenned && s.penId in penCounts.indices) penCounts[s.penId]++
            }

            val remainingActive = (sheep.size - penned - lost).coerceAtLeast(0)
            val effectiveComboWin = (COMBO_WINDOW_SEC * activeDda.comboWindowScale).coerceAtLeast(1f)
            return HudSnapshot(
                levelIndex = level.index,
                levelRole = level.role,
                totalSheep = sheep.size,
                pennedSheep = penned,
                lostSheep = lost,
                remainingActiveSheep = remainingActive,
                wolvesChased = wolvesChased,
                activeWolfCount = activeWolves.size,
                wolfDirectionAngleRad = wolfAngle,
                wolfNearbyWarning = activeWolves.isNotEmpty(),
                elapsedSec = elapsedSec,
                sunsetRemainingSec = sunsetRemainingSec,
                sunsetDurationSec = sunsetDurationSec,
                duskProgress = duskProgress,
                comboCount = comboCount,
                comboTimerRatio = (comboTimer / effectiveComboWin).coerceIn(0f, 1f),
                maxCombo = maxCombo,
                boostersUnlocked = level.boostersUnlocked,
                goldenHornActiveRatio = (goldenHornActiveTimer / GOLDEN_HORN_DURATION).coerceIn(0f, 1f),
                swiftGallopActiveRatio = (swiftGallopActiveTimer / SWIFT_GALLOP_DURATION).coerceIn(0f, 1f),
                boosterCharge = boosterCharge.coerceIn(0f, 1f),
                barkCooldownRatio = (dog.barkCooldown / 1.35f).coerceIn(0f, 1f),
                whistleCooldownRatio = (shepherd.whistleCooldown / 2.0f).coerceIn(0f, 1f),
                defeatReason = defeatReason,
                contextualHint = computeContextualHint(activeWolves),
                statusBannerTextRes = statusBannerRes,
                statusBannerIsAlert = statusBannerAlert,
                starsEarned = stars,
                shepherdNorm = Vec2(normX(shepherd.x), normZ(shepherd.z)),
                dogNorm = Vec2(normX(dog.x), normZ(dog.z)),
                sheepDots = sheep.filter { !it.isLost }.map {
                    MinimapEntity(
                        normX = normX(it.x),
                        normZ = normZ(it.z),
                        panicked = it.panicLevel > 0.35f,
                        penned = it.isPenned
                    )
                },
                wolfDots = activeWolves.map {
                    MinimapEntity(normX = normX(it.x), normZ = normZ(it.z), panicked = true)
                },
                penBoxes = level.pens.map { p ->
                    MinimapPen(
                        normX = normX(p.centerX),
                        normZ = normZ(p.centerZ),
                        normHalfW = p.halfWidth / (halfX * 2f),
                        normHalfD = p.halfDepth / (halfZ * 2f),
                        count = penCounts[p.id],
                        capacity = p.capacity
                    )
                },
                fieldAspectRatio = level.worldAspectRatio,
                projectedPenSigns = latestProjectedPenSigns,
                projectedPopups = latestProjectedPopups
            )
        }
    }

    private fun lerpAngleDeg(current: Float, target: Float, t: Float): Float {
        var diff = (target - current) % 360f
        if (diff > 180f) diff -= 360f
        if (diff < -180f) diff += 360f
        return current + diff * t
    }

    companion object {
        const val COMBO_WINDOW_SEC = 4.8f
        const val GOLDEN_HORN_DURATION = 5.0f
        const val SWIFT_GALLOP_DURATION = 6.0f
    }
}
