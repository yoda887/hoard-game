package com.example.game.gl

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Hand-painted procedural vertex textures & skeletal animation rigging for custom untextured .glb models:
 * - sheep.glb (fluffy alpine fleece, dark face/ears/hooves, glossy eyes, 4 bouncy legs + head/ears)
 * - fence.glb (weathered alpine cedar rails, sturdy oak posts, wrought-iron fasteners)
 * - gate.glb (stone plinths, oak archway pillars, pitched cedar shingle roof, glowing golden lanterns)
 * - grass.glb (emerald-to-sunlit-lime meadow blades with wind sway)
 * - horn.glb (gleaming burnished golden shepherd's bugle with royal crimson wrap)
 */
internal object GlbProceduralArt {

    /**
     * Fixes the AI-generated split double-tail artifact on the rear of sheep.glb (height = 1.08, +Z forward):
     * Smoothly rounds the twin side rear lobes into a plump woolen rump and sculpts one single adorable
     * centered fluffy cottonball tail on the X = 0 midline. Must be called before smooth normal computation.
     */
    fun refineSheepGeometry(positions: FloatArray) {
        val vertCount = positions.size / 3
        for (i in 0 until vertCount) {
            val p = i * 3
            val x = positions[p]
            val y = positions[p + 1]
            val z = positions[p + 2]

            // Only touch the rear woolen rump above the hind legs (z < -0.32, y > 0.28)
            if (z < -0.32f && y > 0.28f) {
                val nx = x / 0.41f
                val ny = (y - 0.56f) / 0.35f
                val radSq = nx * nx + ny * ny
                val dome = sqrt((1.0f - radSq).coerceAtLeast(0f))
                // Smooth plump woolen rump boundary along -Z
                val rumpMinZ = -0.18f - 0.305f * dome

                var newZ = z
                if (newZ < rumpMinZ) {
                    // Gently pull split side protrusions back onto the round woolen rump
                    val blend = smoothstep(-0.34f, -0.44f, z) * smoothstep(0.28f, 0.40f, y)
                    newZ = newZ + (rumpMinZ - newZ) * (0.92f * blend)
                }

                // Sculpt ONE cute centered cottonball tail right on the midline (x = 0, y = 0.54)
                val tx = x / 0.105f
                val ty = (y - 0.54f) / 0.115f
                val tDistSq = tx * tx + ty * ty
                if (tDistSq < 1.0f && newZ < -0.38f) {
                    val lobe = (1.0f - tDistSq)
                    val tailPush = 0.082f * lobe * lobe
                    newZ -= tailPush
                }

                positions[p + 2] = newZ
            }
        }
    }

    /**
     * Rigs sheep.glb (normalized height = 1.08, +Z forward):
     * - Zone 1..4: 4 bouncy little hooves/legs (y < 0.34)
     * - Zone 5: Cute nodding head & floppy ears (z > 0.30, y > 0.44)
     */
    fun rigSheepAnimation(positions: FloatArray, animData: FloatArray) {
        val vertCount = positions.size / 3
        for (i in 0 until vertCount) {
            val p = i * 3
            val a = i * 4
            val x = positions[p]
            val y = positions[p + 1]
            val z = positions[p + 2]

            var zone = 0f
            var weight = 0f
            var detail = 0f

            when {
                y < 0.34f -> {
                    val legFlex = smoothstep(0.34f, 0.08f, y)
                    val hoofLift = smoothstep(0.22f, 0.03f, y)
                    zone = if (z >= -0.05f) {
                        if (x < 0f) 1f else 2f // FL / FR
                    } else {
                        if (x < 0f) 3f else 4f // RL / RR
                    }
                    weight = legFlex
                    detail = hoofLift
                }
                z > 0.30f && y > 0.44f -> {
                    zone = 5f
                    val reach = smoothstep(0.30f, 0.50f, z)
                    val lift = smoothstep(0.46f, 0.92f, y)
                    weight = maxOf(reach, lift * 0.65f) * smoothstep(0.28f, 0.36f, z)
                    // Floppy outer ears bounce playfully while hopping
                    detail = smoothstep(0.16f, 0.34f, abs(x)) * smoothstep(0.58f, 0.86f, y)
                }
            }

            animData[a] = zone
            animData[a + 1] = weight
            animData[a + 2] = detail
        }
    }

    /**
     * Hand-painted Alpine Sheep palette for untextured sheep.glb (height = 1.08, +Z forward):
     * Bright creamy wool fleece (so per-sheep wool tint & panic blush still blend naturally),
     * dark espresso-charcoal face, glossy catchlight eyes, cute floppy dark ears, and dark hooves.
     */
    fun paintSheepAnatomy(
        positions: FloatArray,
        normals: FloatArray,
        colors: FloatArray,
        animData: FloatArray
    ) {
        val vertCount = positions.size / 3
        for (i in 0 until vertCount) {
            val p = i * 3
            val a = i * 4
            val x = positions[p]
            val y = positions[p + 1]
            val z = positions[p + 2]
            val ny = normals[p + 1]
            val nz = normals[p + 2]

            val woolCurl = sin(x * 24.0f + y * 21.0f) * cos(z * 23.0f - y * 17.0f) * 0.035f

            var r: Float
            var g: Float
            var b: Float
            val matId: Float

            val isEyes = z in 0.39f..0.51f && y in 0.77f..0.88f && abs(x) in 0.042f..0.125f && nz > 0.14f
            val isWoolForelock = y > 0.88f && z in 0.20f..0.44f && (ny > 0.30f || z < 0.37f)
            val isFaceSnout = !isWoolForelock && z > 0.36f && y in 0.52f..0.95f && abs(x) < 0.175f
            val isFloppyEars = z in 0.25f..0.44f && y in 0.62f..0.90f && abs(x) > 0.175f
            val isLegsHooves = y < 0.27f

            when {
                isEyes -> {
                    r = 0.08f; g = 0.07f; b = 0.07f; matId = 3f // Glossy dark catchlight eyes
                }
                isFaceSnout -> {
                    // Warm dark cocoa face with slightly darker velvet nose tip
                    val noseTip = smoothstep(0.46f, 0.54f, z)
                    r = 0.25f - noseTip * 0.09f
                    g = 0.20f - noseTip * 0.07f
                    b = 0.18f - noseTip * 0.06f
                    matId = 0f
                }
                isFloppyEars -> {
                    // Soft dark outer ear, subtle warm rosy inner ear
                    if (ny < -0.15f && nz > 0.1f) {
                        r = 0.54f; g = 0.36f; b = 0.33f
                    } else {
                        r = 0.24f; g = 0.19f; b = 0.17f
                    }
                    matId = 0f
                }
                isLegsHooves -> {
                    val hoofDark = smoothstep(0.14f, 0.04f, y)
                    r = 0.26f - hoofDark * 0.11f
                    g = 0.21f - hoofDark * 0.09f
                    b = 0.19f - hoofDark * 0.08f
                    matId = 0f
                }
                else -> {
                    // Cozy sunlit cream-ivory alpine wool cloud
                    val sunCrown = smoothstep(0.35f, 0.98f, y) * 0.05f
                    val underBellyAo = if (y in 0.24f..0.46f && ny < -0.25f) 0.86f else 1.0f
                    r = (0.95f + sunCrown + woolCurl) * underBellyAo
                    g = (0.93f + sunCrown + woolCurl * 0.9f) * underBellyAo
                    b = (0.88f + sunCrown * 0.6f + woolCurl * 0.7f) * underBellyAo
                    matId = 2f // Soft woven/woolly micro-texture
                }
            }

            colors[p] = r.coerceIn(0.06f, 1.0f)
            colors[p + 1] = g.coerceIn(0.06f, 1.0f)
            colors[p + 2] = b.coerceIn(0.06f, 1.0f)
            animData[a + 3] = matId
        }
    }

    /**
     * Hand-painted weathered Alpine Cedar & Oak Corral Fence for untextured fence.glb (height = 1.20, X span = 1.72).
     */
    fun paintWoodenFence(
        positions: FloatArray,
        normals: FloatArray,
        targetHeight: Float,
        colors: FloatArray,
        animData: FloatArray
    ) {
        val vertCount = positions.size / 3
        val hSafe = targetHeight.coerceAtLeast(0.5f)
        for (i in 0 until vertCount) {
            val p = i * 3
            val a = i * 4
            val x = positions[p]
            val y = positions[p + 1]
            val z = positions[p + 2]
            val ny = normals[p + 1]

            val hRatio = (y / hSafe).coerceIn(0f, 1f)
            // Vertical posts sit at left, center, and right of each fence panel
            val isPost = abs(x) > 0.56f || abs(x) < 0.16f
            val isRailJoint = (abs(abs(x) - 0.64f) < 0.09f || abs(x) < 0.12f) &&
                (y in 0.34f..0.46f || y in 0.78f..0.92f) && z > 0.08f

            var r: Float
            var g: Float
            var b: Float
            val matId: Float

            if (isRailJoint) {
                // Dark wrought-iron nails / bracket pins
                r = 0.22f; g = 0.21f; b = 0.22f; matId = 3f
            } else if (isPost) {
                // Sturdy dark-stained oak fence posts with vertical wood grain
                val grain = sin(x * 36.0f + z * 34.0f) * 0.038f + sin(y * 7.5f) * 0.02f
                val topWeather = smoothstep(0.82f, 1.0f, hRatio) * 0.08f
                r = 0.44f + topWeather + grain
                g = 0.29f + topWeather * 0.75f + grain * 0.75f
                b = 0.17f + topWeather * 0.55f + grain * 0.5f
                matId = 0f
            } else {
                // Warm honey-cedar horizontal planks with horizontal grain & sunlit top edges
                val grain = sin(y * 42.0f + z * 20.0f) * 0.04f + sin(x * 8.0f) * 0.02f
                val sunTop = smoothstep(0.35f, 0.85f, ny) * 0.08f
                r = 0.58f + sunTop + grain
                g = 0.39f + sunTop * 0.8f + grain * 0.75f
                b = 0.22f + sunTop * 0.5f + grain * 0.5f
                matId = 0f
            }

            // Grounded moss/earth contact darkening at base of posts
            val baseAo = 0.74f + smoothstep(0.0f, 0.22f, hRatio) * 0.26f
            colors[p] = (r * baseAo).coerceIn(0.06f, 1.0f)
            colors[p + 1] = (g * baseAo).coerceIn(0.06f, 1.0f)
            colors[p + 2] = (b * baseAo).coerceIn(0.06f, 1.0f)
            animData[a + 3] = matId
        }
    }

    /**
     * Hand-painted Alpine Timber Corral Gate Archway for untextured gate.glb (height = 2.50, X span = 2.53):
     * Grounded granite plinths, carved oak archway pillars with brass straps, glowing warm lanterns,
     * and cozy terracotta-cedar pitched wooden shingle roof with golden ridge crest.
     */
    fun paintWoodenGate(
        positions: FloatArray,
        normals: FloatArray,
        targetHeight: Float,
        colors: FloatArray,
        animData: FloatArray
    ) {
        val vertCount = positions.size / 3
        val hSafe = targetHeight.coerceAtLeast(1.0f)
        for (i in 0 until vertCount) {
            val p = i * 3
            val a = i * 4
            val x = positions[p]
            val y = positions[p + 1]
            val z = positions[p + 2]
            val ny = normals[p + 1]

            val hRatio = (y / hSafe).coerceIn(0f, 1f)
            val grain = sin(x * 22.0f + y * 19.0f + z * 25.0f) * 0.035f

            var r: Float
            var g: Float
            var b: Float
            val matId: Float

            val isBasePlinth = hRatio < 0.115f
            val isHangingLantern = hRatio in 0.49f..0.64f && abs(z) > 0.26f && abs(x) > 0.56f
            val isBrassHardware = (hRatio in 0.44f..0.50f && abs(x) > 0.80f) || hRatio > 0.93f
            val isRoofShingles = hRatio > 0.65f && (ny > 0.12f || abs(z) > 0.20f)
            val isSignPlaque = hRatio in 0.64f..0.84f && abs(x) < 0.68f && abs(z) < 0.24f

            when {
                isHangingLantern -> {
                    // Warm glowing amber corral gate lanterns
                    r = 1.00f; g = 0.80f; b = 0.28f; matId = 5f
                }
                isBrassHardware -> {
                    // Burnished golden finial / pillar brackets
                    r = 0.96f; g = 0.76f; b = 0.24f; matId = 3f
                }
                isBasePlinth -> {
                    // Chiseled alpine granite stone plinths & threshold
                    val stoneTone = 0.49f + grain
                    r = stoneTone * 1.02f; g = stoneTone; b = stoneTone * 0.94f; matId = 4f
                }
                isSignPlaque -> {
                    // Warm carved honey-pine overhead arch beam / signboard
                    r = 0.62f + grain; g = 0.44f + grain * 0.8f; b = 0.24f + grain * 0.5f; matId = 0f
                }
                isRoofShingles -> {
                    // Cozy alpine cedar-terracotta pitched roof shingles
                    val shingleRow = sin(y * 28.0f + abs(z) * 18.0f) * 0.04f
                    val sunLift = smoothstep(0.2f, 0.85f, ny) * 0.09f
                    r = 0.62f + sunLift + shingleRow
                    g = 0.30f + sunLift * 0.65f + shingleRow * 0.6f
                    b = 0.18f + sunLift * 0.45f + shingleRow * 0.4f
                    matId = 0f
                }
                else -> {
                    // Sturdy dark-stained oak gate pillars & eaves underside
                    val underEaveAo = if (hRatio in 0.58f..0.72f && ny < -0.2f) 0.80f else 1.0f
                    r = (0.43f + grain) * underEaveAo
                    g = (0.27f + grain * 0.75f) * underEaveAo
                    b = (0.15f + grain * 0.5f) * underEaveAo
                    matId = 0f
                }
            }

            if (matId == 5f) {
                colors[p] = r; colors[p + 1] = g; colors[p + 2] = b
            } else {
                val baseAo = 0.78f + smoothstep(0.0f, 0.14f, hRatio) * 0.22f
                colors[p] = (r * baseAo).coerceIn(0.06f, 1.0f)
                colors[p + 1] = (g * baseAo).coerceIn(0.06f, 1.0f)
                colors[p + 2] = (b * baseAo).coerceIn(0.06f, 1.0f)
            }
            animData[a + 3] = matId
        }
    }

    /**
     * Rigs grass.glb for gentle meadow breeze ripples while keeping the base tuft firmly planted.
     */
    fun rigGrassSway(positions: FloatArray, targetHeight: Float, animData: FloatArray) {
        val vertCount = positions.size / 3
        val hSafe = targetHeight.coerceAtLeast(0.15f)
        for (i in 0 until vertCount) {
            val p = i * 3
            val a = i * 4
            val x = positions[p]
            val y = positions[p + 1]
            val z = positions[p + 2]
            val hRatio = (y / hSafe).coerceIn(0f, 1f)
            val sway = hRatio * hRatio
            val spread = (sqrt(x * x + z * z) / (hSafe * 0.75f)).coerceIn(0f, 1f)
            animData[a] = 1f
            animData[a + 1] = sway
            animData[a + 2] = spread
        }
    }

    /**
     * Hand-painted lush Alpine Meadow Grass cluster for untextured grass.glb (height = 0.55):
     * Shaded mossy root clump fading smoothly up into vibrant sunlit emerald and warm golden-lime blade tips.
     */
    fun paintAlpineGrass(
        positions: FloatArray,
        normals: FloatArray,
        targetHeight: Float,
        colors: FloatArray,
        animData: FloatArray
    ) {
        val vertCount = positions.size / 3
        val hSafe = targetHeight.coerceAtLeast(0.15f)
        for (i in 0 until vertCount) {
            val p = i * 3
            val a = i * 4
            val x = positions[p]
            val y = positions[p + 1]
            val z = positions[p + 2]
            val ny = normals[p + 1]

            val hRatio = (y / hSafe).coerceIn(0f, 1f)
            val bladeVar = (sin(x * 31.0f + z * 27.0f) * 0.5f + 0.5f) * 0.08f - 0.04f
            val sunCatch = smoothstep(-0.1f, 0.75f, ny) * 0.07f

            val rootR = 0.16f; val rootG = 0.36f; val rootB = 0.13f
            val midR = 0.31f; val midG = 0.60f; val midB = 0.19f
            val tipR = 0.54f; val tipG = 0.76f; val tipB = 0.26f

            val r: Float
            val g: Float
            val b: Float
            if (hRatio < 0.55f) {
                val t = hRatio / 0.55f
                r = rootR + (midR - rootR) * t + bladeVar * 0.6f + sunCatch * 0.5f
                g = rootG + (midG - rootG) * t + bladeVar + sunCatch * 0.7f
                b = rootB + (midB - rootB) * t + bladeVar * 0.3f
            } else {
                val t = (hRatio - 0.55f) / 0.45f
                r = midR + (tipR - midR) * t + bladeVar * 0.7f + sunCatch * 0.8f
                g = midG + (tipG - midG) * t + bladeVar + sunCatch * 0.7f
                b = midB + (tipB - midB) * t + bladeVar * 0.4f
            }

            colors[p] = r.coerceIn(0.06f, 1.0f)
            colors[p + 1] = g.coerceIn(0.06f, 1.0f)
            colors[p + 2] = b.coerceIn(0.06f, 1.0f)
            animData[a + 3] = 6f // Foliage needle/blade micro-shading
        }
    }

    /**
     * Hand-painted Shepherd's Golden Rally Horn for untextured horn.glb (height = 1.10, X span = 1.48):
     * Gleaming burnished gold & warm brass acoustic bell, ornate golden rim & mouthpiece,
     * royal alpine crimson leather/cord wrap around the grip curve, and darkened inner bell resonance cavity.
     */
    fun paintGoldenHorn(
        positions: FloatArray,
        normals: FloatArray,
        colors: FloatArray,
        animData: FloatArray
    ) {
        val vertCount = positions.size / 3
        for (i in 0 until vertCount) {
            val p = i * 3
            val a = i * 4
            val x = positions[p]
            val y = positions[p + 1]
            val z = positions[p + 2]
            val nx = normals[p]
            val ny = normals[p + 1]

            val sheenVar = sin(x * 19.0f + y * 23.0f) * 0.03f

            var r: Float
            var g: Float
            var b: Float
            val matId: Float

            // Wide acoustic bell is on the -X side (x < -0.25), tapered mouthpiece on +X side (x > +0.48)
            val isBellCavity = x < -0.50f && nx < -0.35f && abs(z) < 0.24f && y in 0.40f..0.95f
            val isBellRim = x in -0.75f..-0.58f && !isBellCavity
            val isCrimsonWrap = x in 0.04f..0.34f && y < 0.56f
            val isMouthpiece = x > 0.54f
            val isDecorativeBand = (x in -0.30f..-0.22f) || (x in 0.34f..0.41f)

            when {
                isBellCavity -> {
                    // Deep burnished bronze interior of the horn bell
                    r = 0.42f; g = 0.25f; b = 0.08f; matId = 3f
                }
                isCrimsonWrap -> {
                    // Royal crimson braided grip cord matching the shepherd's cloak
                    val cordRidge = sin(x * 58.0f) * 0.06f
                    r = 0.84f + cordRidge; g = 0.17f + cordRidge * 0.3f; b = 0.14f + cordRidge * 0.3f
                    matId = 2f
                }
                isBellRim || isMouthpiece || isDecorativeBand -> {
                    // High-polish radiant gold rings & mouthpiece
                    r = 1.00f; g = 0.85f + sheenVar; b = 0.28f; matId = 3f
                }
                else -> {
                    // Rich warm burnished alpine gold-brass body
                    val topGlint = smoothstep(-0.2f, 0.8f, ny) * 0.08f
                    r = 0.96f + topGlint * 0.4f + sheenVar
                    g = 0.74f + topGlint + sheenVar * 0.8f
                    b = 0.20f + topGlint * 0.6f
                    matId = 3f
                }
            }

            colors[p] = r.coerceIn(0.08f, 1.0f)
            colors[p + 1] = g.coerceIn(0.08f, 1.0f)
            colors[p + 2] = b.coerceIn(0.08f, 1.0f)
            animData[a + 3] = matId
        }
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge0 == edge1) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
