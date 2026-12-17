package com.example.game.engine

import com.example.game.model.DogEntity
import com.example.game.model.DogMode
import com.example.game.model.LevelConfig
import com.example.game.model.PenZone
import com.example.game.model.SheepArchetype
import com.example.game.model.SheepEntity
import com.example.game.model.ShepherdEntity
import com.example.game.model.WolfBehavior
import com.example.game.model.WolfEntity
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Strömbom (2014) + ANTS 2026 Hybrid Herding Kernel ("Lead When Possible, Herd When Necessary")
 * combined with Helbing-style Faster-is-Slower (FIS) gate bottleneck physics, Anti-Deadlock yielding,
 * Panic Contagion propagation, and semi-autonomous Border Collie FSM.
 *
 * Uses preallocated scratch arrays and [FlockSpatialHashGrid] to avoid per-frame allocations.
 */
class FlockBehaviorModel {

    companion object {
        const val SHEEP_BODY_RADIUS = 0.55f
        const val SHEEP_CONTACT_DIAMETER = 1.12f
        const val STROMBOM_RA = 1.15f
        const val DOG_SLOWDOWN_RADIUS = 3.0f * STROMBOM_RA // 3 * ra (~3.45f)
        const val DEEP_PEN_ENTRY_DEPTH = 1.15f // >= 1.0 body length inside pen past gate sill
        const val ANTI_DEADLOCK_JAM_THRESHOLD_SEC = 0.50f
        const val ANTI_DEADLOCK_YIELD_DURATION_SEC = 0.38f
    }

    val spatialGrid = FlockSpatialHashGrid(cellSize = 3.5f, maxEntities = 256, tableSizePowerOfTwo = 256)
    private val neighborBuf = IntArray(64)
    private val panicWaveBuf = IntArray(64)

    // Reusable output buffers to keep simulation step allocation-free
    var outDogVx: Float = 0f
        private set
    var outDogVz: Float = 0f
        private set

    var outSteerX: Float = 0f
        private set
    var outSteerZ: Float = 0f
        private set
    var outMaxSpeed: Float = 5.2f
        private set

    // Flock global center of mass (GCM) cached once per frame
    var gcmX: Float = 0f
        private set
    var gcmZ: Float = 0f
        private set
    var activeFlockCount: Int = 0
        private set
    var strombomCohesionRadius: Float = 4.2f
        private set

    /**
     * Rebuilds the zero-allocation spatial hash and computes active Global Center of Mass (GCM).
     */
    fun prepareFrame(sheep: List<SheepEntity>) {
        spatialGrid.rebuildActive(sheep)
        var sumX = 0f
        var sumZ = 0f
        var count = 0
        for (i in sheep.indices) {
            val s = sheep[i]
            if (!s.isPenned && !s.isLost) {
                sumX += s.x
                sumZ += s.z
                count++
            }
        }
        activeFlockCount = count
        if (count > 0) {
            gcmX = sumX / count
            gcmZ = sumZ / count
            // Strömbom f(N) cohesion envelope scales with sqrt(N)
            strombomCohesionRadius = (STROMBOM_RA * sqrt(count.toFloat()) * 1.95f).coerceIn(3.6f, 11.5f)
        } else {
            gcmX = 0f
            gcmZ = 0f
            strombomCohesionRadius = 4.0f
        }
    }

    /**
     * Computes semi-autonomous Border Collie steering using the Strömbom (2014) Collecting / Driving /
     * 3ra-Slowdown / Combing state machine, plus proactive Wolf Interception when idle.
     *
     * Manual player joystick input ALWAYS takes full priority over autonomous assistance.
     */
    fun computeAutonomousDogVelocity(
        dt: Float,
        dog: DogEntity,
        shepherd: ShepherdEntity,
        sheep: List<SheepEntity>,
        wolves: List<WolfEntity>,
        openPens: List<PenZone>,
        level: LevelConfig,
        dogMaxSpeed: Float
    ) {
        outDogVx = 0f
        outDogVz = 0f

        // 1. Wolf Interception priority: rush telegraphing/sprinting wolves threatening the flock!
        var urgentWolf: WolfEntity? = null
        var bestWolfScore = Float.MAX_VALUE
        for (i in wolves.indices) {
            val w = wolves[i]
            if (!w.alive || w.behavior == WolfBehavior.FLEEING) continue
            val dDog = hypot(w.x - dog.x, w.z - dog.z)
            val isLunging = w.behavior == WolfBehavior.TELEGRAPHING || w.behavior == WolfBehavior.SPRINTING
            val interceptRange = if (isLunging) 16.0f else 11.0f
            if (dDog < interceptRange) {
                val score = dDog - (if (isLunging) 5.0f else 0f)
                if (score < bestWolfScore) {
                    bestWolfScore = score
                    urgentWolf = w
                }
            }
        }
        if (urgentWolf != null) {
            dog.mode = DogMode.INTERCEPTING
            val tx = urgentWolf.x + urgentWolf.vx * 0.16f
            val tz = urgentWolf.z + urgentWolf.vz * 0.16f
            val dx = tx - dog.x
            val dz = tz - dog.z
            val d = hypot(dx, dz).coerceAtLeast(0.01f)
            val spd = dogMaxSpeed * 1.06f
            outDogVx = (dx / d) * spd
            outDogVz = (dz / d) * spd
            return
        }

        // If no active sheep exist, orbit softly near shepherd
        if (activeFlockCount == 0) {
            dog.mode = DogMode.COMBING
            val dx = shepherd.x - dog.x
            val dz = shepherd.z - dog.z
            val d = hypot(dx, dz)
            if (d > 4.0f) {
                val spd = dogMaxSpeed * 0.55f
                outDogVx = (dx / d) * spd
                outDogVz = (dz / d) * spd
            }
            return
        }

        // Find nearest sheep (for 3ra slowdown) and furthest stray from GCM (for Strömbom collecting)
        var nearestSheepDist = Float.MAX_VALUE
        var furthestStray: SheepEntity? = null
        var furthestStrayDist = -1f
        var visibleCount = 0
        val sightRadius = 21.0f

        for (i in sheep.indices) {
            val s = sheep[i]
            if (s.isPenned || s.isLost) continue
            val dDog = hypot(s.x - dog.x, s.z - dog.z)
            if (dDog < nearestSheepDist) nearestSheepDist = dDog
            if (dDog <= sightRadius) {
                visibleCount++
                val dGcm = hypot(s.x - gcmX, s.z - gcmZ)
                // Favor collecting responsive sheep over stubborn rams if both are strays
                val effectiveDist = if (s.archetype == SheepArchetype.STUBBORN_RAM) dGcm * 0.72f else dGcm
                if (effectiveDist > furthestStrayDist) {
                    furthestStrayDist = effectiveDist
                    furthestStray = s
                }
            }
        }

        // 2. Combing fallback if no sheep are inside the dog's perception radius
        if (visibleCount == 0 || furthestStray == null) {
            dog.mode = DogMode.COMBING
            dog.combAngle += dt * 0.85f
            val sweepX = (gcmX + cos(dog.combAngle) * 5.0f).coerceIn(-level.worldHalfX + 2f, level.worldHalfX - 2f)
            val sweepZ = (gcmZ + sin(dog.combAngle) * 5.0f).coerceIn(-level.worldHalfZ + 2f, level.worldHalfZ - 2f)
            val dx = sweepX - dog.x
            val dz = sweepZ - dog.z
            val d = hypot(dx, dz).coerceAtLeast(0.01f)
            val spd = dogMaxSpeed * 0.74f
            outDogVx = (dx / d) * spd
            outDogVz = (dz / d) * spd
            return
        }

        // 3. Strömbom Collecting vs Driving decision
        var targetX: Float
        var targetZ: Float
        val trueStrayDist = hypot(furthestStray.x - gcmX, furthestStray.z - gcmZ)
        if (activeFlockCount >= 2 && trueStrayDist > strombomCohesionRadius) {
            dog.mode = DogMode.COLLECTING
            val ox = furthestStray.x - gcmX
            val oz = furthestStray.z - gcmZ
            val oLen = hypot(ox, oz).coerceAtLeast(0.01f)
            val collectOffset = 2.75f * STROMBOM_RA
            targetX = furthestStray.x + (ox / oLen) * collectOffset
            targetZ = furthestStray.z + (oz / oLen) * collectOffset
        } else {
            dog.mode = DogMode.DRIVING
            val bestPen = findNearestOpenPen(gcmX, gcmZ, openPens)
            val goalX = bestPen?.gateCenter()?.x ?: 0f
            val goalZ = bestPen?.gateCenter()?.z ?: 0f
            val bx = gcmX - goalX
            val bz = gcmZ - goalZ
            val bLen = hypot(bx, bz).coerceAtLeast(0.01f)
            val driveOffset = (strombomCohesionRadius * 0.78f + 2.15f * STROMBOM_RA).coerceIn(3.8f, 9.0f)
            targetX = gcmX + (bx / bLen) * driveOffset
            targetZ = gcmZ + (bz / bLen) * driveOffset
        }

        targetX = targetX.coerceIn(-level.worldHalfX + 1.5f, level.worldHalfX - 1.5f)
        targetZ = targetZ.coerceIn(-level.worldHalfZ + 1.5f, level.worldHalfZ - 1.5f)

        val toTx = targetX - dog.x
        val toTz = targetZ - dog.z
        val distToTarget = hypot(toTx, toTz)

        if (distToTarget < 0.75f) {
            outDogVx = 0f
            outDogVz = 0f
            return
        }

        // Gentle autonomous pace so manual joystick always feels noticeably snappier
        var desiredSpeed = dogMaxSpeed * (if (dog.mode == DogMode.COLLECTING) 0.78f else 0.64f)

        // Strömbom 3*ra cautious slowdown: decelerate smoothly near sheep to avoid splitting the flock!
        if (nearestSheepDist < DOG_SLOWDOWN_RADIUS) {
            val ratio = ((nearestSheepDist - 1.2f) / (DOG_SLOWDOWN_RADIUS - 1.2f)).coerceIn(0.24f, 1f)
            desiredSpeed *= ratio
        }

        // Keep reasonable leash to shepherd on huge fields when far away
        val shDist = hypot(shepherd.x - dog.x, shepherd.z - dog.z)
        if (shDist > 22.0f) {
            val pullX = (shepherd.x - dog.x) / shDist
            val pullZ = (shepherd.z - dog.z) / shDist
            val dirX = (toTx / distToTarget) * 0.55f + pullX * 0.45f
            val dirZ = (toTz / distToTarget) * 0.55f + pullZ * 0.45f
            val dl = hypot(dirX, dirZ).coerceAtLeast(0.01f)
            outDogVx = (dirX / dl) * desiredSpeed
            outDogVz = (dirZ / dl) * desiredSpeed
        } else {
            outDogVx = (toTx / distToTarget) * desiredSpeed
            outDogVz = (toTz / distToTarget) * desiredSpeed
        }
    }

    /**
     * Evaluates all social, herding, leading, Faster-is-Slower gate contact, anti-deadlock,
     * and wolf panic forces for sheep at index [sheepIndex] using [spatialGrid].
     * Writes results into [outSteerX], [outSteerZ], and [outMaxSpeed].
     */
    fun computeSheepForces(
        dt: Float,
        sheepIndex: Int,
        sheep: List<SheepEntity>,
        shepherd: ShepherdEntity,
        dog: DogEntity,
        wolves: List<WolfEntity>,
        openPens: List<PenZone>,
        level: LevelConfig,
        auraBoost: Float,
        whistleGatherTimer: Float,
        goldenHornActiveTimer: Float,
        gateFunnelScale: Float,
        shSpeed: Float,
        shHeadingX: Float,
        shHeadingZ: Float,
        shActiveRatio: Float,
        dgSpeed: Float,
        dgHeadingX: Float,
        dgHeadingZ: Float,
        dgActiveRatio: Float
    ) {
        val s = sheep[sheepIndex]
        val arch = s.archetype

        var steerX = 0f
        var steerZ = 0f

        // Pre-evaluate shepherd & dog distances
        val sdx = s.x - shepherd.x
        val sdz = s.z - shepherd.z
        val sDist = hypot(sdx, sdz)
        val shepherdRadius = (4.8f + shActiveRatio * 3.4f) * auraBoost
        val shPressure = if (sDist < shepherdRadius && sDist > 0.05f) {
            (shepherdRadius - sDist) / shepherdRadius
        } else 0f

        val ddx = s.x - dog.x
        val ddz = s.z - dog.z
        val dDist = hypot(ddx, ddz)
        val dogRadius = (4.6f + dgActiveRatio * 3.2f) * auraBoost
        val dgPressure = if (dDist < dogRadius && dDist > 0.05f) {
            (dogRadius - dDist) / dogRadius
        } else 0f

        // Habituation (Strömbom ANTS 2026): sustained monotonous pressure gently dampens evasion
        val rawPress = (shPressure + dgPressure).coerceIn(0f, 1.4f)
        if (rawPress > 0.18f && whistleGatherTimer <= 0f && goldenHornActiveTimer <= 0f && s.panicLevel < 0.35f) {
            s.habituation = (s.habituation + dt * 0.085f).coerceAtMost(0.58f)
        } else {
            s.habituation = (s.habituation - dt * 0.24f).coerceAtLeast(0f)
        }
        val habituationScale = 1f - s.habituation * 0.42f

        val combinedPressure = rawPress
        val pincerBonus = if (shPressure > 0.12f && dgPressure > 0.12f) 1.20f else 1.0f

        // Identify nearest open pen gate for Faster-is-Slower bottleneck detection & perimeter sliding
        val nearestPen = findNearestOpenPen(s.x, s.z, openPens)
        val nearestGate = nearestPen?.gateCenter()
        val distToNearestGate = if (nearestGate != null) hypot(nearestGate.x - s.x, nearestGate.z - s.z) else 999f
        val nearNarrowGate = nearestPen != null && distToNearestGate < 3.8f

        // 1. Spatial-Hash Neighborhood: Cohesion, Alignment, Lamb-Adult Tether, Helbing Contact & Panic Contagion
        val queryRadius = 7.2f
        val nCount = spatialGrid.queryRadius(s.x, s.z, queryRadius, neighborBuf, excludeIndex = sheepIndex)

        val sepRadius = if (combinedPressure > 0.15f) 1.38f else 1.56f
        // Panic suppresses social cohesion so wolf contagion scatters the flock realistically
        val panicCohesionDamp = (1f - s.panicLevel * 0.68f).coerceIn(0.28f, 1f)
        val cohStrength = (1.62f + combinedPressure * 1.32f) * arch.cohesionWeight * panicCohesionDamp
        val alignStrength = (0.30f + combinedPressure * 0.28f) * panicCohesionDamp

        var cohX = 0f
        var cohZ = 0f
        var cohWeightSum = 0f
        var alignX = 0f
        var alignZ = 0f
        var contactAccum = 0f

        var closestAdultDist = Float.MAX_VALUE
        var closestAdultX = 0f
        var closestAdultZ = 0f

        for (k in 0 until nCount) {
            val other = sheep[neighborBuf[k]]
            val dx = other.x - s.x
            val dz = other.z - s.z
            val d = hypot(dx, dz)

            // Social influence weighted cohesion (Stubborn Ram pulls surrounding flock strongly!)
            val influence = other.archetype.socialInfluence
            cohX += other.x * influence
            cohZ += other.z * influence
            cohWeightSum += influence
            alignX += other.vx * influence
            alignZ += other.vz * influence

            // Lamb maternal tether: stick tightly to closest adult sheep
            if (arch == SheepArchetype.LAMB && other.archetype != SheepArchetype.LAMB && d < closestAdultDist) {
                closestAdultDist = d
                closestAdultX = other.x
                closestAdultZ = other.z
            }

            // Personal-space separation + Helbing body-contact normal/tangential friction (Faster-is-Slower)
            if (d < sepRadius && d > 0.005f) {
                val nx = dx / d
                val nz = dz / d
                val sep = (sepRadius - d) / sepRadius
                steerX -= nx * sep * 5.0f
                steerZ -= nz * sep * 5.0f

                if (d < SHEEP_CONTACT_DIAMETER) {
                    val overlap = (SHEEP_CONTACT_DIAMETER - d) / SHEEP_CONTACT_DIAMETER
                    contactAccum += overlap
                    // Physical body pushback
                    val bodyPush = overlap * (if (nearNarrowGate) 11.5f else 6.8f)
                    steerX -= nx * bodyPush
                    steerZ -= nz * bodyPush

                    // Tangential sliding friction (Helbing FIS): slows sideways slipping when jammed at a gate!
                    if (nearNarrowGate) {
                        val tx = -nz
                        val tz = nx
                        val relVt = (other.vx - s.vx) * tx + (other.vz - s.vz) * tz
                        val friction = overlap * 3.8f
                        steerX += tx * relVt * friction
                        steerZ += tz * relVt * friction
                    }
                }
            }

            // Spatial-hash Panic Contagion Wave: panicked neighbors transmit decaying alarm
            if (other.panicLevel > 0.52f && d < 5.6f) {
                val waveTransfer = ((5.6f - d) / 5.6f) * (other.panicLevel - 0.42f) * 1.35f * dt
                if (waveTransfer > 0f) {
                    s.panicLevel = (s.panicLevel + waveTransfer).coerceAtMost(0.95f)
                }
            }
        }

        s.contactPressure = contactAccum.coerceIn(0f, 1.5f)

        var localFlockX = gcmX
        var localFlockZ = gcmZ
        if (cohWeightSum > 0.01f) {
            localFlockX = cohX / cohWeightSum
            localFlockZ = cohZ / cohWeightSum
            val toCohX = localFlockX - s.x
            val toCohZ = localFlockZ - s.z
            val cDist = hypot(toCohX, toCohZ)
            if (cDist > 1.15f) {
                steerX += (toCohX / cDist) * cohStrength
                steerZ += (toCohZ / cDist) * cohStrength
            }
            steerX += (alignX / cohWeightSum) * alignStrength
            steerZ += (alignZ / cohWeightSum) * alignStrength
        }

        // Lamb pull toward nearest adult sheep
        if (arch == SheepArchetype.LAMB && closestAdultDist < Float.MAX_VALUE && closestAdultDist > 1.25f) {
            val lx = closestAdultX - s.x
            val lz = closestAdultZ - s.z
            val pull = ((closestAdultDist - 1.25f) / 4.5f).coerceIn(0.35f, 1.3f) * 4.2f
            steerX += (lx / closestAdultDist) * pull
            steerZ += (lz / closestAdultDist) * pull
        }

        // 2. Hybrid Role 1 — Mounted Shepherd ("Lead When Possible" + Calm Rear Drive)
        var herdSteerX = 0f
        var herdSteerZ = 0f

        val rnxSh = if (sDist > 0.05f) sdx / sDist else 0f
        val rnzSh = if (sDist > 0.05f) sdz / sDist else 1f
        // aheadDot > 0 means sheep is in FRONT of shepherd's riding direction; < 0 means sheep is BEHIND shepherd
        val aheadDotSh = rnxSh * shHeadingX + rnzSh * shHeadingZ

        // Lead Attraction: Shepherd attracts follower sheep & stubborn rams cleanly when leading ahead/beside
        // or calling with Whistle — calming panic and pulling them smoothly through narrow passages!
        val leadRadius = (if (whistleGatherTimer > 0f) 15.0f else 10.5f) * auraBoost
        val isCalmShepherdLead = sDist < leadRadius && sDist > 2.35f && (
            whistleGatherTimer > 0f ||
                (arch == SheepArchetype.STUBBORN_RAM && aheadDotSh < 0.55f) ||
                (arch == SheepArchetype.GOLDEN_SHY && shActiveRatio < 0.72f && aheadDotSh < 0.35f) ||
                (shSpeed > 0.6f && aheadDotSh < 0.22f)
            )

        if (isCalmShepherdLead) {
            // Trailing follow pocket just behind or slightly beside the moving shepherd
            val followPointX = if (whistleGatherTimer > 0f) {
                shepherd.x + shHeadingX * 3.4f
            } else {
                shepherd.x - shHeadingX * 2.2f
            }
            val followPointZ = if (whistleGatherTimer > 0f) {
                shepherd.z + shHeadingZ * 3.4f
            } else {
                shepherd.z - shHeadingZ * 2.2f
            }
            val fx = followPointX - s.x
            val fz = followPointZ - s.z
            val fDist = hypot(fx, fz)
            if (fDist > 1.35f) {
                val distFactor = ((leadRadius - sDist) / leadRadius).coerceIn(0.28f, 1f)
                val whistleBoost = if (whistleGatherTimer > 0f) 1.55f else 1.0f
                val leadForce = distFactor * 4.4f * arch.followerWeight * whistleBoost
                steerX += (fx / fDist) * leadForce
                steerZ += (fz / fDist) * leadForce
            }
        }

        // Calm Rear Drive when Shepherd rides directly behind the flock
        if (shPressure > 0f && (!isCalmShepherdLead || aheadDotSh >= 0.22f)) {
            val forwardBlend = if (shSpeed > 0.5f && aheadDotSh > -0.20f) {
                (0.32f + shActiveRatio * 0.24f) * ((aheadDotSh + 0.20f) / 1.20f).coerceIn(0f, 1f)
            } else 0f
            var dirX = rnxSh * (1f - forwardBlend) + shHeadingX * forwardBlend
            var dirZ = rnzSh * (1f - forwardBlend) + shHeadingZ * forwardBlend
            val dLen = hypot(dirX, dirZ).coerceAtLeast(0.01f)
            dirX /= dLen
            dirZ /= dLen

            val motionScale = 0.58f + shActiveRatio * 0.62f
            // Stubborn rams still feel moderate horse presence, while golden shy sheep bolt faster if charged hard
            val shepherdDriveArchetypeScale = when (arch) {
                SheepArchetype.STUBBORN_RAM -> 0.72f
                SheepArchetype.GOLDEN_SHY -> if (shActiveRatio > 0.75f) 1.35f else 0.85f
                else -> 1.0f
            }
            val push = (shPressure * shPressure * 11.8f + shPressure * 3.8f) *
                motionScale * pincerBonus * shepherdDriveArchetypeScale * habituationScale
            herdSteerX += dirX * push
            herdSteerZ += dirZ * push
        }

        // Calming aura of the Shepherd reduces panic steadily
        if (sDist < 8.4f && s.panicLevel > 0f) {
            s.panicLevel = (s.panicLevel - dt * (if (whistleGatherTimer > 0f) 1.65f else 0.95f)).coerceAtLeast(0f)
        }

        // 3. Hybrid Role 2 — Border Collie ("Herd When Necessary": crisp repulsion + inward bunching)
        if (dgPressure > 0f) {
            val rnx = ddx / dDist
            val rnz = ddz / dDist
            val aheadDot = rnx * dgHeadingX + rnz * dgHeadingZ

            val forwardBlend = if (dgSpeed > 0.6f && aheadDot > -0.15f) {
                val closeBoost = if (dDist < 2.2f && aheadDot > 0.25f) 0.22f else 0f
                (0.28f + dgActiveRatio * 0.24f + closeBoost) * ((aheadDot + 0.15f) / 1.15f).coerceIn(0f, 1f)
            } else 0f
            var dirX = rnx * (1f - forwardBlend) + dgHeadingX * forwardBlend
            var dirZ = rnz * (1f - forwardBlend) + dgHeadingZ * forwardBlend

            // Border Collie "eye" bunching: push isolated strays inward toward flock center
            if (activeFlockCount >= 2) {
                val toFlockX = localFlockX - s.x
                val toFlockZ = localFlockZ - s.z
                val toFlockDist = hypot(toFlockX, toFlockZ)
                if (toFlockDist > 2.0f) {
                    val fnx = toFlockX / toFlockDist
                    val fnz = toFlockZ / toFlockDist
                    if (fnx * rnx + fnz * rnz > -0.25f) {
                        val bunchWeight = 0.36f * ((toFlockDist - 2.0f) / 6.0f).coerceIn(0.35f, 1f)
                        dirX += fnx * bunchWeight
                        dirZ += fnz * bunchWeight
                    }
                }
            }

            val dLen = hypot(dirX, dirZ).coerceAtLeast(0.01f)
            dirX /= dLen
            dirZ /= dLen

            val motionScale = 0.72f + dgActiveRatio * 0.56f
            // Archetype evaderWeight makes Stubborn Rams shrug off the dog and Golden Shy sheep bolt swiftly!
            val push = (dgPressure * dgPressure * 14.4f + dgPressure * 4.8f) *
                motionScale * pincerBonus * arch.evaderWeight * habituationScale
            herdSteerX += dirX * push
            herdSteerZ += dirZ * push

            // Sharp dog rush spooks Golden Shy sheep into panic!
            if (arch == SheepArchetype.GOLDEN_SHY && dgPressure > 0.55f && dgActiveRatio > 0.65f) {
                s.panicLevel = (s.panicLevel + dt * 1.4f).coerceAtMost(0.85f)
            }
        }

        // 3b. Smooth Perimeter Boundary Slide
        val herdMag = hypot(herdSteerX, herdSteerZ)
        if (herdMag > 0.5f) {
            val edgeMargin = 2.0f
            val guideX = nearestGate?.x ?: 0f
            val guideZ = nearestGate?.z ?: 0f

            if ((s.x < -level.worldHalfX + edgeMargin && herdSteerX < 0f) ||
                (s.x > level.worldHalfX - edgeMargin && herdSteerX > 0f)
            ) {
                val slideSignZ = if (guideZ >= s.z) 1f else -1f
                herdSteerZ += slideSignZ * abs(herdSteerX) * 0.65f
                herdSteerX *= 0.25f
            }
            if ((s.z < -level.worldHalfZ + edgeMargin && herdSteerZ < 0f) ||
                (s.z > level.worldHalfZ - edgeMargin && herdSteerZ > 0f)
            ) {
                val slideSignX = if (guideX >= s.x) 1f else -1f
                herdSteerX += slideSignX * abs(herdSteerZ) * 0.65f
                herdSteerZ *= 0.25f
            }
        }
        steerX += herdSteerX
        steerZ += herdSteerZ

        // 4. Wolf Terror Scatter
        var wolfFearHere = 0f
        for (i in wolves.indices) {
            val w = wolves[i]
            if (!w.alive || w.behavior == WolfBehavior.FLEEING) continue
            val wdx = s.x - w.x
            val wdz = s.z - w.z
            val wDist = hypot(wdx, wdz)
            val fearRadius = when (w.behavior) {
                WolfBehavior.SPRINTING -> 9.5f
                WolfBehavior.TELEGRAPHING -> 4.6f // crouched low stalking: sheep notice late unless player intercepts!
                WolfBehavior.EXHAUSTED -> 6.2f
                else -> 7.4f
            }
            if (wDist < fearRadius && wDist > 0.05f) {
                val f = (fearRadius - wDist) / fearRadius
                wolfFearHere = maxOf(wolfFearHere, f)
                val terrorScale = if (w.behavior == WolfBehavior.SPRINTING) 20.5f else 16.5f
                steerX += (wdx / wDist) * (f * terrorScale * arch.evaderWeight.coerceAtLeast(0.65f))
                steerZ += (wdz / wDist) * (f * terrorScale * arch.evaderWeight.coerceAtLeast(0.65f))
            }
        }
        if (wolfFearHere > 0.05f) {
            s.panicLevel = (s.panicLevel + dt * 2.2f).coerceAtMost(1f)
            s.habituation = 0f
        } else {
            s.panicLevel = (s.panicLevel - dt * 0.45f).coerceAtLeast(0f)
            s.dangerTimer = (s.dangerTimer - dt * 1.2f).coerceAtLeast(0f)
        }

        // 5. Golden Horn pasture-wide lure toward nearest open corral gate
        if (goldenHornActiveTimer > 0f && nearestPen != null && nearestGate != null) {
            val outNorm = nearestPen.gateOutwardNormal()
            val goalX = if (distToNearestGate < 3.5f) nearestPen.centerX else nearestGate.x + outNorm.x * 2.0f
            val goalZ = if (distToNearestGate < 3.5f) nearestPen.centerZ else nearestGate.z + outNorm.z * 2.0f
            val gx = goalX - s.x
            val gz = goalZ - s.z
            val gl = hypot(gx, gz).coerceAtLeast(0.1f)
            steerX += (gx / gl) * (6.8f * arch.followerWeight.coerceAtMost(1.3f))
            steerZ += (gz / gl) * (6.8f * arch.followerWeight.coerceAtMost(1.3f))
        }

        // 6. Narrow Gate Funneling + Faster-is-Slower (FIS) Pressure Penalty + Anti-Deadlock Yield
        if (s.yieldTimer > 0f) {
            s.yieldTimer = (s.yieldTimer - dt).coerceAtLeast(0f)
        }

        for (i in openPens.indices) {
            val pen = openPens[i]
            val gate = pen.gateCenter()
            val outNorm = pen.gateOutwardNormal()
            val gdx = gate.x - s.x
            val gdz = gate.z - s.z
            val gDist = hypot(gdx, gdz)
            val sideDot = (s.x - gate.x) * outNorm.x + (s.z - gate.z) * outNorm.z
            val funnelRange = 5.8f * gateFunnelScale

            if (gDist < funnelRange && sideDot > -1.35f) {
                val toCenterX = pen.centerX - s.x
                val toCenterZ = pen.centerZ - s.z
                val tcLen = hypot(toCenterX, toCenterZ).coerceAtLeast(0.1f)
                val inDirX = -outNorm.x
                val inDirZ = -outNorm.z

                // Track forward progress into the pen to detect doorway arches / deadlocks
                val inwardVel = s.vx * inDirX + s.vz * inDirZ
                if (gDist < 3.4f && s.contactPressure > 0.25f && inwardVel < 0.65f) {
                    s.jamTimer += dt
                    if (s.jamTimer >= ANTI_DEADLOCK_JAM_THRESHOLD_SEC && s.yieldTimer <= 0f) {
                        // Anti-Deadlock: yield briefly so a neighboring sheep clears the arch!
                        s.yieldTimer = ANTI_DEADLOCK_YIELD_DURATION_SEC
                        s.jamTimer = 0f
                    }
                } else {
                    s.jamTimer = (s.jamTimer - dt * 1.4f).coerceAtLeast(0f)
                }

                // Faster-is-Slower (FIS): excessive herding pressure + crowding at a narrow gate creates
                // a comical temporary fluffy jam unless pressure eases or the flow splitter breaks the arch
                val fisCrowding = if (gDist < 3.2f && s.contactPressure > 0.30f && combinedPressure > 0.45f) {
                    (1f - (s.contactPressure * 0.42f + combinedPressure * 0.24f)).coerceIn(0.28f, 1f)
                } else 1f

                if (s.yieldTimer > 0f) {
                    // Brief polite step-aside yield to dissolve the jam cleanly
                    val tangentSign = if ((s.id % 2) == 0) 1f else -1f
                    steerX = steerX * 0.35f + (-inDirZ * tangentSign - inDirX * 0.35f) * 3.2f
                    steerZ = steerZ * 0.35f + (inDirX * tangentSign - inDirZ * 0.35f) * 3.2f
                } else {
                    val pull = ((funnelRange - gDist) / funnelRange) * (5.2f * gateFunnelScale) * fisCrowding
                    steerX += (toCenterX / tcLen) * pull
                    steerZ += (toCenterZ / tcLen) * pull
                }
            }
        }

        // Compute effective max speed with archetype speedScale + FIS bottleneck damping
        var baseMaxSpeed = when {
            s.panicLevel > 0.35f -> 7.4f
            goldenHornActiveTimer > 0f -> 6.3f
            pincerBonus > 1.05f -> 6.2f
            combinedPressure > 0.25f -> 5.8f
            else -> 5.1f
        } * arch.speedScale

        if (nearNarrowGate && s.contactPressure > 0.32f && combinedPressure > 0.48f) {
            // Faster-is-Slower speed throttling under heavy doorway crush
            val jamThrottle = (1f - s.contactPressure * 0.34f).coerceIn(0.45f, 1f)
            baseMaxSpeed *= jamThrottle
        }
        if (s.yieldTimer > 0f) {
            baseMaxSpeed *= 0.58f
        }

        outSteerX = steerX
        outSteerZ = steerZ
        outMaxSpeed = baseMaxSpeed
    }

    /**
     * Triggers an immediate Panic Contagion Wave originating at ([originX], [originZ]) and radiating
     * across nearby active sheep via [spatialGrid] with distance decay.
     */
    fun triggerPanicContagionWave(
        originX: Float,
        originZ: Float,
        sheep: List<SheepEntity>,
        radius: Float = 8.2f,
        peakPanic: Float = 0.95f
    ): Int {
        val count = spatialGrid.queryRadius(originX, originZ, radius, panicWaveBuf)
        var affected = 0
        for (k in 0 until count) {
            val s = sheep[panicWaveBuf[k]]
            val dx = s.x - originX
            val dz = s.z - originZ
            val d = hypot(dx, dz)
            if (d <= radius) {
                val decay = (1f - d / radius).coerceIn(0.15f, 1f)
                val impulse = peakPanic * decay
                if (impulse > s.panicLevel) {
                    s.panicLevel = impulse.coerceAtMost(1f)
                }
                s.habituation = 0f
                if (d > 0.05f) {
                    val push = decay * 4.6f * s.archetype.evaderWeight.coerceAtLeast(0.65f)
                    s.vx += (dx / d) * push
                    s.vz += (dz / d) * push
                }
                affected++
            }
        }
        return affected
    }

    /**
     * Deep Pen Entry Counting: counts a sheep as penned only once it is fully inside the pen walls
     * AND at least [DEEP_PEN_ENTRY_DEPTH] (~1.05–1.2 body lengths) past the gate threshold sill,
     * preventing doorway flickering or false edge counts.
     */
    fun isDeepInsidePen(x: Float, z: Float, pen: PenZone): Boolean {
        if (!pen.contains(x, z, margin = 0.55f)) return false
        val gate = pen.gateCenter()
        val outNorm = pen.gateOutwardNormal()
        // Dot with inward normal (-outNorm) gives how deep inside past the gate threshold the sheep is
        val depthPastGate = (gate.x - x) * outNorm.x + (gate.z - z) * outNorm.z
        val requiredDepth = minOf(DEEP_PEN_ENTRY_DEPTH, minOf(pen.halfWidth, pen.halfDepth) * 0.65f)
        return depthPastGate >= requiredDepth
    }

    private fun findNearestOpenPen(x: Float, z: Float, openPens: List<PenZone>): PenZone? {
        var best: PenZone? = null
        var bestDist = Float.MAX_VALUE
        for (i in openPens.indices) {
            val p = openPens[i]
            val g = p.gateCenter()
            val d = hypot(g.x - x, g.z - z)
            if (d < bestDist) {
                bestDist = d
                best = p
            }
        }
        return best
    }
}
