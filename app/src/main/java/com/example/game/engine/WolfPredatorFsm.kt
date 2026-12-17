package com.example.game.engine

import com.example.game.model.DogEntity
import com.example.game.model.LevelConfig
import com.example.game.model.SheepEntity
import com.example.game.model.ShepherdEntity
import com.example.game.model.Vec2
import com.example.game.model.WolfBehavior
import com.example.game.model.WolfEntity
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * 4-Phase Tactical Wolf Predator State Machine:
 *   1. PROWLING     — flanks along an outer arc targeting the sheep furthest from shepherd & dog
 *   2. TELEGRAPHING — pauses 0.85–1.15s in crouch, flares eyes & directional lunge cone
 *   3. SPRINTING    — bursts ~20% faster than sheep on a limited stamina bar; touching strike range
 *                     unleashes a Panic Contagion Wave across spatial-hash neighbors
 *   4. EXHAUSTED    — failed lunge drains stamina into a 1.1–1.4s panting slowdown window for interception
 *   +  FLEEING      — routed off the pasture by Shepherd, Dog interception, Bark, or Golden Horn
 */
class WolfPredatorFsm {

    enum class StepEvent {
        NONE,
        TELEGRAPH_STARTED,
        PANIC_WAVE_TRIGGERED,
        INTERCEPTED_BY_DOG,
        SCARED_AWAY,
        SHEEP_LOST
    }

    data class StepResult(
        val event: StepEvent = StepEvent.NONE,
        val focusX: Float = 0f,
        val focusZ: Float = 0f,
        val lostSheep: SheepEntity? = null
    )

    companion object {
        const val TELEGRAPH_MIN_SEC = 0.85f
        const val TELEGRAPH_MAX_SEC = 1.15f
        const val EXHAUST_DURATION_SEC = 1.25f
        const val DOG_INTERCEPT_RADIUS = 3.45f
        const val PANIC_STRIKE_RADIUS = 4.60f
        const val BITE_HOLD_RADIUS = 2.15f
    }

    fun stepWolf(
        dt: Float,
        w: WolfEntity,
        shepherd: ShepherdEntity,
        dog: DogEntity,
        sheep: List<SheepEntity>,
        flockModel: FlockBehaviorModel,
        level: LevelConfig,
        wolfSpeedScale: Float,
        wolfLungeWindowSec: Float,
        resolveCollision: (Float, Float, Float) -> Vec2
    ): StepResult {
        if (!w.alive) return StepResult()

        if (w.behavior == WolfBehavior.FLEEING) {
            val normEdgeX = abs(w.x) / level.worldHalfX.coerceAtLeast(1f)
            val normEdgeZ = abs(w.z) / level.worldHalfZ.coerceAtLeast(1f)
            val escapeX = if (normEdgeX >= normEdgeZ) (if (w.x >= 0) 1f else -1f) else (w.x - shepherd.x)
            val escapeZ = if (normEdgeZ > normEdgeX) (if (w.z >= 0) 1f else -1f) else (w.z - shepherd.z)
            val len = hypot(escapeX, escapeZ).coerceAtLeast(0.01f)
            val fleeSpeed = level.wolfSpeed * 1.48f
            w.vx += ((escapeX / len) * fleeSpeed - w.vx) * (7f * dt).coerceAtMost(1f)
            w.vz += ((escapeZ / len) * fleeSpeed - w.vz) * (7f * dt).coerceAtMost(1f)
            w.x += w.vx * dt
            w.z += w.vz * dt
            if (abs(w.x) > level.worldHalfX + 5.5f || abs(w.z) > level.worldHalfZ + 5.5f) {
                w.alive = false
            }
            updateWolfPose(w, dt)
            return StepResult()
        }

        // Check Shepherd/Dog intimidation & Proactive Dog Interception
        val distShepherd = hypot(w.x - shepherd.x, w.z - shepherd.z)
        val distDog = hypot(w.x - dog.x, w.z - dog.z)

        // Dog Interception: intercepting during TELEGRAPHING or SPRINTING before panic wave fires!
        val canIntercept = (w.behavior == WolfBehavior.TELEGRAPHING || w.behavior == WolfBehavior.SPRINTING) &&
            !w.hasTriggeredPanic &&
            distDog < DOG_INTERCEPT_RADIUS
        if (canIntercept) {
            w.behavior = WolfBehavior.FLEEING
            w.fearMeter = 1f
            w.lungeTimer = 0f
            w.telegraphTimer = 0f
            return StepResult(StepEvent.INTERCEPTED_BY_DOG, w.x, w.z)
        }

        val exhaustVulnerability = if (w.behavior == WolfBehavior.EXHAUSTED) 1.55f else 1.0f
        if (distShepherd < 5.6f) {
            w.fearMeter += dt * 0.92f * exhaustVulnerability
            w.lungeTimer = (w.lungeTimer - dt * 1.8f).coerceAtLeast(0f)
        }
        if (distDog < 4.6f) {
            w.fearMeter += dt * 0.84f * exhaustVulnerability
            w.lungeTimer = (w.lungeTimer - dt * 1.6f).coerceAtLeast(0f)
        }
        if (distShepherd > 7.5f && distDog > 6.5f) {
            w.fearMeter = (w.fearMeter - dt * 0.16f).coerceAtLeast(0f)
        }
        if (w.fearMeter >= 1.0f) {
            w.behavior = WolfBehavior.FLEEING
            w.fearMeter = 1f
            w.lungeTimer = 0f
            return StepResult(StepEvent.SCARED_AWAY, w.x, w.z)
        }

        // Pick most exposed / isolated active sheep (furthest from shepherd & dog, favoring outskirts of GCM)
        val target = selectMostExposedSheep(w, shepherd, dog, sheep, flockModel)
        if (target == null) {
            w.behavior = WolfBehavior.FLEEING
            return StepResult()
        }
        w.targetSheepId = target.id

        val dx = target.x - w.x
        val dz = target.z - w.z
        val dist = hypot(dx, dz).coerceAtLeast(0.01f)
        val nx = dx / dist
        val nz = dz / dist

        val baseWolfSpeed = level.wolfSpeed * wolfSpeedScale
        var desiredX = 0f
        var desiredZ = 0f
        var event = StepEvent.NONE
        var eventX = w.x
        var eventZ = w.z
        var lostSheep: SheepEntity? = null

        when (w.behavior) {
            WolfBehavior.PROWLING -> {
                w.hasTriggeredPanic = false
                w.lungeTimer = (w.lungeTimer - dt * 1.1f).coerceAtLeast(0f)
                w.stamina = (w.stamina + dt * 0.34f).coerceAtMost(1f)

                // Flank along an outer arc around the target before committing to a lunge
                val tanX = -nz * w.flankSign
                val tanZ = nx * w.flankSign
                val flankBlend = if (dist > 6.5f) 0.44f else 0.22f
                val moveX = nx * (1f - flankBlend) + tanX * flankBlend
                val moveZ = nz * (1f - flankBlend) + tanZ * flankBlend
                val mLen = hypot(moveX, moveZ).coerceAtLeast(0.01f)
                val prowlSpeed = baseWolfSpeed * 0.94f
                desiredX = (moveX / mLen) * prowlSpeed
                desiredZ = (moveZ / mLen) * prowlSpeed

                // Subtle caution away from Shepherd while prowling
                if (distShepherd < 6.4f && distShepherd > 0.05f) {
                    desiredX += ((w.x - shepherd.x) / distShepherd) * 4.2f
                    desiredZ += ((w.z - shepherd.z) / distShepherd) * 4.2f
                }

                // Transition to TELEGRAPHING when within ambush pocket with enough stamina
                if (dist <= 9.6f && w.stamina >= 0.65f) {
                    w.behavior = WolfBehavior.TELEGRAPHING
                    w.telegraphDuration = (TELEGRAPH_MIN_SEC + (w.id % 3) * 0.14f).coerceIn(TELEGRAPH_MIN_SEC, TELEGRAPH_MAX_SEC)
                    w.telegraphTimer = w.telegraphDuration
                    w.targetDirX = nx
                    w.targetDirZ = nz
                    event = StepEvent.TELEGRAPH_STARTED
                    eventX = w.x
                    eventZ = w.z
                }
            }

            WolfBehavior.TELEGRAPHING -> {
                w.telegraphTimer -= dt
                // Smoothly track target direction while crouched in place
                w.targetDirX = nx
                w.targetDirZ = nz
                w.yawDeg = (atan2(nx, nz) * 180.0 / PI).toFloat()
                // Nearly stationary crouch with subtle stalking creep
                desiredX = nx * (baseWolfSpeed * 0.12f)
                desiredZ = nz * (baseWolfSpeed * 0.12f)

                if (w.telegraphTimer <= 0f) {
                    w.behavior = WolfBehavior.SPRINTING
                    w.telegraphTimer = 0f
                }
            }

            WolfBehavior.SPRINTING -> {
                // Burst ~20% faster than panicked sheep (7.4f -> ~8.9f), bounded by limited stamina bar
                val sprintSpeed = maxOf(baseWolfSpeed * 1.48f, 8.90f)
                desiredX = nx * sprintSpeed
                desiredZ = nz * sprintSpeed
                w.targetDirX = nx
                w.targetDirZ = nz

                // Drain stamina over ~2.15s sprint burst so failed lunges force EXHAUSTED recovery
                w.stamina = (w.stamina - dt * 0.46f).coerceAtLeast(0f)

                // Panic Contagion Wave on close approach to target sheep!
                if (dist < PANIC_STRIKE_RADIUS && !w.hasTriggeredPanic) {
                    w.hasTriggeredPanic = true
                    flockModel.triggerPanicContagionWave(target.x, target.z, sheep)
                    event = StepEvent.PANIC_WAVE_TRIGGERED
                    eventX = target.x
                    eventZ = target.z
                }

                val lungeWindow = wolfLungeWindowSec.coerceAtLeast(1.65f)
                if (dist < BITE_HOLD_RADIUS) {
                    w.lungeTimer += dt
                    target.dangerTimer = (w.lungeTimer / lungeWindow).coerceIn(0f, 1f)
                    if (w.lungeTimer >= lungeWindow) {
                        target.isLost = true
                        w.behavior = WolfBehavior.FLEEING
                        w.lungeTimer = 0f
                        lostSheep = target
                        event = StepEvent.SHEEP_LOST
                        eventX = target.x
                        eventZ = target.z
                    }
                } else {
                    w.lungeTimer = (w.lungeTimer - dt * 0.85f).coerceAtLeast(0f)
                }

                // Stamina exhausted without catching prey -> enter EXHAUSTED panting window!
                if (w.behavior == WolfBehavior.SPRINTING && w.stamina <= 0f) {
                    w.behavior = WolfBehavior.EXHAUSTED
                    w.exhaustTimer = EXHAUST_DURATION_SEC
                    w.lungeTimer = 0f
                }
            }

            WolfBehavior.EXHAUSTED -> {
                w.exhaustTimer -= dt
                w.stamina = (w.stamina + dt * 0.42f).coerceAtMost(0.75f)
                w.lungeTimer = 0f
                // Slow panting drift — prime interception window for player & dog
                val pantSpeed = baseWolfSpeed * 0.36f
                desiredX = nx * pantSpeed
                desiredZ = nz * pantSpeed

                if (distShepherd < 5.5f && distShepherd > 0.05f) {
                    desiredX += ((w.x - shepherd.x) / distShepherd) * 2.5f
                    desiredZ += ((w.z - shepherd.z) / distShepherd) * 2.5f
                }

                if (w.exhaustTimer <= 0f) {
                    w.behavior = WolfBehavior.PROWLING
                    w.flankSign = -w.flankSign
                    w.hasTriggeredPanic = false
                }
            }

            WolfBehavior.FLEEING -> Unit
        }

        val accel = if (w.behavior == WolfBehavior.SPRINTING) 9.5f else 6.5f
        w.vx += (desiredX - w.vx) * (accel * dt).coerceAtMost(1f)
        w.vz += (desiredZ - w.vz) * (accel * dt).coerceAtMost(1f)
        w.x += w.vx * dt
        w.z += w.vz * dt

        val resolved = resolveCollision(w.x, w.z, 0.65f)
        w.x = resolved.x
        w.z = resolved.z

        updateWolfPose(w, dt)
        return StepResult(event, eventX, eventZ, lostSheep)
    }

    private fun selectMostExposedSheep(
        w: WolfEntity,
        shepherd: ShepherdEntity,
        dog: DogEntity,
        sheep: List<SheepEntity>,
        flockModel: FlockBehaviorModel
    ): SheepEntity? {
        var best: SheepEntity? = null
        var bestScore = -Float.MAX_VALUE
        for (i in sheep.indices) {
            val s = sheep[i]
            if (s.isPenned || s.isLost) continue
            val dWolf = hypot(s.x - w.x, s.z - w.z)
            val dShepherd = hypot(s.x - shepherd.x, s.z - shepherd.z)
            val dDog = hypot(s.x - dog.x, s.z - dog.z)
            val dGcm = hypot(s.x - flockModel.gcmX, s.z - flockModel.gcmZ)
            // Higher score = farther from defenders + isolated from flock - reasonable travel distance
            val defenderSafety = minOf(dShepherd, dDog * 1.08f)
            val score = defenderSafety * 1.15f + dGcm * 0.65f - dWolf * 0.55f
            if (score > bestScore) {
                bestScore = score
                best = s
            }
        }
        return best
    }

    private fun updateWolfPose(w: WolfEntity, dt: Float) {
        val spd = hypot(w.vx, w.vz)
        if (spd > 0.2f && w.behavior != WolfBehavior.TELEGRAPHING) {
            val targetYaw = (atan2(w.vx, w.vz) * 180.0 / PI).toFloat()
            var diff = (targetYaw - w.yawDeg) % 360f
            if (diff > 180f) diff -= 360f
            if (diff < -180f) diff += 360f
            w.yawDeg += diff * (10f * dt).coerceAtMost(1f)
            w.runPhase += dt * (5.0f + spd * 1.4f)
        } else if (w.behavior == WolfBehavior.EXHAUSTED) {
            w.runPhase += dt * 4.5f
        }
    }
}
