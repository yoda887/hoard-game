package com.example.game.gl

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Flat-shaded low-poly 3D mesh containing interleaved vertex attributes:
 * [posX, posY, posZ, normX, normY, normZ, r, g, b] (9 floats per vertex).
 */
class LowPolyMesh(
    val vertexBuffer: FloatBuffer,
    val vertexCount: Int
) {
    fun shareForRenderer(): LowPolyMesh = LowPolyMesh(vertexBuffer.duplicate(), vertexCount)
}

class MeshBuilder(initialCapacity: Int = 2048) {
    private var data = FloatArray(initialCapacity)
    private var count = 0

    fun addTriangle(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        r: Float, g: Float, b: Float
    ) {
        val ux = x1 - x0
        val uy = y1 - y0
        val uz = z1 - z0
        val vx = x2 - x0
        val vy = y2 - y0
        val vz = z2 - z0
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz)
        if (len > 0.00001f) {
            nx /= len; ny /= len; nz /= len
        } else {
            nx = 0f; ny = 1f; nz = 0f
        }
        pushVertex(x0, y0, z0, nx, ny, nz, r, g, b)
        pushVertex(x1, y1, z1, nx, ny, nz, r, g, b)
        pushVertex(x2, y2, z2, nx, ny, nz, r, g, b)
    }

    fun addQuad(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        r: Float, g: Float, b: Float
    ) {
        addTriangle(x0, y0, z0, x1, y1, z1, x2, y2, z2, r, g, b)
        addTriangle(x0, y0, z0, x2, y2, z2, x3, y3, z3, r, g, b)
    }

    fun addBox(
        cx: Float, cy: Float, cz: Float,
        sx: Float, sy: Float, sz: Float,
        r: Float, g: Float, b: Float
    ) {
        val hx = sx * 0.5f
        val hy = sy * 0.5f
        val hz = sz * 0.5f
        val x0 = cx - hx; val x1 = cx + hx
        val y0 = cy - hy; val y1 = cy + hy
        val z0 = cz - hz; val z1 = cz + hz

        // Top (+Y)
        addQuad(x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, r, g, b)
        // Bottom (-Y)
        addQuad(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r * 0.85f, g * 0.85f, b * 0.85f)
        // Front (+Z)
        addQuad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r, g, b)
        // Back (-Z)
        addQuad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, r, g, b)
        // Right (+X)
        addQuad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, r, g, b)
        // Left (-X)
        addQuad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r, g, b)
    }

    fun addCone(
        cx: Float, baseY: Float, cz: Float,
        radiusBottom: Float, height: Float, segments: Int,
        r: Float, g: Float, b: Float
    ) {
        val topY = baseY + height
        for (i in 0 until segments) {
            val a0 = (i.toFloat() / segments) * (2.0 * PI)
            val a1 = ((i + 1).toFloat() / segments) * (2.0 * PI)
            val x0 = cx + (cos(a0) * radiusBottom).toFloat()
            val z0 = cz + (sin(a0) * radiusBottom).toFloat()
            val x1 = cx + (cos(a1) * radiusBottom).toFloat()
            val z1 = cz + (sin(a1) * radiusBottom).toFloat()
            // Crisp shade variation per facet for tactile low-poly look
            val shade = if (i % 2 == 0) 1.0f else 0.90f
            addTriangle(x1, baseY, z1, x0, baseY, z0, cx, topY, cz, r * shade, g * shade, b * shade)
            addTriangle(cx, baseY, cz, x0, baseY, z0, x1, baseY, z1, r * 0.78f, g * 0.78f, b * 0.78f)
        }
    }

    fun addCylinder(
        cx: Float, baseY: Float, cz: Float,
        radiusBottom: Float, radiusTop: Float, height: Float, segments: Int,
        r: Float, g: Float, b: Float
    ) {
        val topY = baseY + height
        for (i in 0 until segments) {
            val a0 = (i.toFloat() / segments) * (2.0 * PI)
            val a1 = ((i + 1).toFloat() / segments) * (2.0 * PI)
            val bx0 = cx + (cos(a0) * radiusBottom).toFloat()
            val bz0 = cz + (sin(a0) * radiusBottom).toFloat()
            val bx1 = cx + (cos(a1) * radiusBottom).toFloat()
            val bz1 = cz + (sin(a1) * radiusBottom).toFloat()
            val tx0 = cx + (cos(a0) * radiusTop).toFloat()
            val tz0 = cz + (sin(a0) * radiusTop).toFloat()
            val tx1 = cx + (cos(a1) * radiusTop).toFloat()
            val tz1 = cz + (sin(a1) * radiusTop).toFloat()
            val shade = if (i % 2 == 0) 1.0f else 0.92f
            addQuad(bx1, baseY, bz1, bx0, baseY, bz0, tx0, topY, tz0, tx1, topY, tz1, r * shade, g * shade, b * shade)
            addTriangle(cx, topY, cz, tx1, topY, tz1, tx0, topY, tz0, r, g, b)
        }
    }

    fun addLowPolySphere(
        cx: Float, cy: Float, cz: Float,
        rx: Float, ry: Float, rz: Float,
        latSteps: Int, lonSteps: Int,
        r: Float, g: Float, b: Float
    ) {
        for (lat in 0 until latSteps) {
            val theta0 = (lat.toFloat() / latSteps) * PI - PI * 0.5
            val theta1 = ((lat + 1).toFloat() / latSteps) * PI - PI * 0.5
            val y0 = cy + (sin(theta0) * ry).toFloat()
            val y1 = cy + (sin(theta1) * ry).toFloat()
            val c0 = cos(theta0).toFloat()
            val c1 = cos(theta1).toFloat()
            for (lon in 0 until lonSteps) {
                val phi0 = (lon.toFloat() / lonSteps) * (2.0 * PI)
                val phi1 = ((lon + 1).toFloat() / lonSteps) * (2.0 * PI)
                val x00 = cx + c0 * cos(phi0).toFloat() * rx
                val z00 = cz + c0 * sin(phi0).toFloat() * rz
                val x01 = cx + c0 * cos(phi1).toFloat() * rx
                val z01 = cz + c0 * sin(phi1).toFloat() * rz
                val x10 = cx + c1 * cos(phi0).toFloat() * rx
                val z10 = cz + c1 * sin(phi0).toFloat() * rz
                val x11 = cx + c1 * cos(phi1).toFloat() * rx
                val z11 = cz + c1 * sin(phi1).toFloat() * rz
                val shade = if ((lat + lon) % 2 == 0) 1.0f else 0.92f
                if (lat > 0) {
                    addTriangle(x00, y0, z00, x01, y0, z01, x11, y1, z11, r * shade, g * shade, b * shade)
                }
                if (lat < latSteps - 1) {
                    addTriangle(x00, y0, z00, x11, y1, z11, x10, y1, z10, r * shade, g * shade, b * shade)
                }
            }
        }
    }

    fun addFlatRing(
        innerRadius: Float,
        outerRadius: Float,
        y: Float,
        segments: Int,
        r: Float, g: Float, b: Float
    ) {
        for (i in 0 until segments) {
            val a0 = (i.toFloat() / segments) * (2.0 * PI)
            val a1 = ((i + 1).toFloat() / segments) * (2.0 * PI)
            val c0 = cos(a0).toFloat(); val s0 = sin(a0).toFloat()
            val c1 = cos(a1).toFloat(); val s1 = sin(a1).toFloat()
            addQuad(
                c0 * innerRadius, y, s0 * innerRadius,
                c0 * outerRadius, y, s0 * outerRadius,
                c1 * outerRadius, y, s1 * outerRadius,
                c1 * innerRadius, y, s1 * innerRadius,
                r, g, b
            )
        }
    }

    fun addFlatDisc(
        radius: Float,
        y: Float,
        segments: Int,
        r: Float, g: Float, b: Float
    ) {
        for (i in 0 until segments) {
            val a0 = (i.toFloat() / segments) * (2.0 * PI)
            val a1 = ((i + 1).toFloat() / segments) * (2.0 * PI)
            val x0 = (cos(a0) * radius).toFloat()
            val z0 = (sin(a0) * radius).toFloat()
            val x1 = (cos(a1) * radius).toFloat()
            val z1 = (sin(a1) * radius).toFloat()
            addTriangle(0f, y, 0f, x1, y, z1, x0, y, z0, r, g, b)
        }
    }

    private fun ensureCapacity(extra: Int) {
        val needed = count + extra
        if (needed <= data.size) return
        var newCap = data.size * 2
        while (newCap < needed) newCap *= 2
        data = data.copyOf(newCap)
    }

    private fun pushVertex(
        x: Float, y: Float, z: Float,
        nx: Float, ny: Float, nz: Float,
        r: Float, g: Float, b: Float
    ) {
        ensureCapacity(9)
        var i = count
        data[i++] = x; data[i++] = y; data[i++] = z
        data[i++] = nx; data[i++] = ny; data[i++] = nz
        data[i++] = r; data[i++] = g; data[i++] = b
        count = i
    }

    fun build(): LowPolyMesh {
        val buf = ByteBuffer.allocateDirect(count * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        buf.put(data, 0, count)
        buf.position(0)
        return LowPolyMesh(buf, count / 9)
    }
}

/**
 * Pre-built library of stylized low-poly 3D game models.
 * Static meshes are cached once so GL surface recreation incurs zero geometry allocation.
 */
object GameMeshLibrary {

    private val cachedPineTreeMesh: LowPolyMesh by lazy { createPineTreeMesh() }
    private val cachedRockMesh: LowPolyMesh by lazy { createRockMesh() }
    private val cachedHorseRiderBodyMesh: LowPolyMesh by lazy { createHorseAndRiderBodyMesh() }
    private val cachedHorseLegMesh: LowPolyMesh by lazy { createHorseLegMesh() }
    private val cachedDogBodyMesh: LowPolyMesh by lazy { createDogBodyMesh() }
    private val cachedDogLegMesh: LowPolyMesh by lazy { createDogLegMesh() }
    private val cachedSheepBodyMesh: LowPolyMesh by lazy { createSheepBodyMesh() }
    private val cachedSheepLegMesh: LowPolyMesh by lazy { createSheepLegMesh() }
    private val cachedWolfBodyMesh: LowPolyMesh by lazy { createWolfBodyMesh() }
    private val cachedWolfEyesMesh: LowPolyMesh by lazy { createWolfEyesMesh() }
    private val cachedWolfLegMesh: LowPolyMesh by lazy { createWolfLegMesh() }
    private val cachedShadowDiscMesh: LowPolyMesh by lazy { createShadowDiscMesh() }
    private val cachedRingMesh: LowPolyMesh by lazy { createRingMesh() }
    private val cachedAlertMarkerMesh: LowPolyMesh by lazy { createAlertMarkerMesh() }
    private val cachedDustCubeMesh: LowPolyMesh by lazy { createDustCubeMesh() }
    private val cachedUnitWhiteBoxMesh: LowPolyMesh by lazy { createUnitWhiteBoxMesh() }
    private val cachedFlowSplitterMesh: LowPolyMesh by lazy { createFlowSplitterMesh() }
    private val cachedLungeConeMesh: LowPolyMesh by lazy { createLungeConeMesh() }

    fun buildPineTreeMesh(): LowPolyMesh = cachedPineTreeMesh.shareForRenderer()
    fun buildRockMesh(): LowPolyMesh = cachedRockMesh.shareForRenderer()
    fun buildHorseAndRiderBodyMesh(): LowPolyMesh = cachedHorseRiderBodyMesh.shareForRenderer()
    fun buildHorseLegMesh(): LowPolyMesh = cachedHorseLegMesh.shareForRenderer()
    fun buildDogBodyMesh(): LowPolyMesh = cachedDogBodyMesh.shareForRenderer()
    fun buildDogLegMesh(): LowPolyMesh = cachedDogLegMesh.shareForRenderer()
    fun buildSheepBodyMesh(): LowPolyMesh = cachedSheepBodyMesh.shareForRenderer()
    fun buildSheepLegMesh(): LowPolyMesh = cachedSheepLegMesh.shareForRenderer()
    fun buildWolfBodyMesh(): LowPolyMesh = cachedWolfBodyMesh.shareForRenderer()
    fun buildWolfEyesMesh(): LowPolyMesh = cachedWolfEyesMesh.shareForRenderer()
    fun buildWolfLegMesh(): LowPolyMesh = cachedWolfLegMesh.shareForRenderer()
    fun buildShadowDiscMesh(): LowPolyMesh = cachedShadowDiscMesh.shareForRenderer()
    fun buildRingMesh(): LowPolyMesh = cachedRingMesh.shareForRenderer()
    fun buildAlertMarkerMesh(): LowPolyMesh = cachedAlertMarkerMesh.shareForRenderer()
    fun buildDustCubeMesh(): LowPolyMesh = cachedDustCubeMesh.shareForRenderer()
    fun buildUnitWhiteBoxMesh(): LowPolyMesh = cachedUnitWhiteBoxMesh.shareForRenderer()
    fun buildFlowSplitterMesh(): LowPolyMesh = cachedFlowSplitterMesh.shareForRenderer()
    fun buildLungeConeMesh(): LowPolyMesh = cachedLungeConeMesh.shareForRenderer()

    /**
     * Gentle rolling alpine meadow heightfield shared between the 3D terrain mesh and all grounded entities.
     * Produces subtle, tasteful height differences (~ +/-0.45 units) across open pasture while smoothly
     * flattening to 0.0 inside and immediately around corral pens & gates so fences sit perfectly flush.
     */
    fun sampleTerrainHeight(
        x: Float,
        z: Float,
        worldHalfX: Float,
        worldHalfZ: Float,
        pens: List<com.example.game.model.PenZone>
    ): Float {
        // Gentle multi-wave alpine meadow undulation (minimal, readable height relief)
        val wavePrimary = sin(x * 0.145f + 0.55f) * cos(z * 0.165f - 0.35f) * 0.34f
        val waveSecondary = sin(x * 0.23f - z * 0.19f + 1.15f) * 0.14f
        val waveDetail = cos((x + z) * 0.11f - 0.8f) * 0.08f
        val meadowWave = wavePrimary + waveSecondary + waveDetail

        // Smoothly flatten to 0.0 inside every pen and its gate approach so wooden corrals never float
        var penMask = 1.0f
        for (p in pens) {
            val dx = (kotlin.math.abs(x - p.centerX) - (p.halfWidth + 1.2f)).coerceAtLeast(0f)
            val dz = (kotlin.math.abs(z - p.centerZ) - (p.halfDepth + 1.2f)).coerceAtLeast(0f)
            val distFromPen = hypot(dx, dz)
            val t = (distFromPen / 3.4f).coerceIn(0f, 1f)
            val smooth = t * t * (3f - 2f * t)
            if (smooth < penMask) penMask = smooth

            val gate = p.gateCenter()
            val gDist = (hypot(x - gate.x, z - gate.z) - 2.2f).coerceAtLeast(0f)
            val gt = (gDist / 2.8f).coerceIn(0f, 1f)
            val gSmooth = gt * gt * (3f - 2f * gt)
            if (gSmooth < penMask) penMask = gSmooth
        }

        // Outer surrounding alpine foothills rise softly outside the playable boundary
        val overX = (kotlin.math.abs(x) - worldHalfX).coerceAtLeast(0f)
        val overZ = (kotlin.math.abs(z) - worldHalfZ).coerceAtLeast(0f)
        val outerLift = (overX + overZ) * 0.22f

        return meadowWave * penMask + outerLift
    }

    fun buildTerrainMesh(
        worldHalfX: Float,
        worldHalfZ: Float,
        pens: List<com.example.game.model.PenZone>
    ): LowPolyMesh {
        fun hash2(ix: Int, iz: Int, seed: Int = 0): Float {
            var h = ix * 374761393 + iz * 668265263 + seed * 1442695041
            h = (h xor (h ushr 13)) * 1274126177
            h = h xor (h ushr 16)
            return ((h and 0x7FFFFFFF).toFloat() / 0x7FFFFFFF.toFloat())
        }

        fun smoothValueNoise(x: Float, z: Float, scale: Float, seed: Int): Float {
            val sx = x * scale
            val sz = z * scale
            val x0 = kotlin.math.floor(sx).toInt()
            val z0 = kotlin.math.floor(sz).toInt()
            val fx = sx - x0
            val fz = sz - z0
            val u = fx * fx * (3f - 2f * fx)
            val v = fz * fz * (3f - 2f * fz)
            val n00 = hash2(x0, z0, seed)
            val n10 = hash2(x0 + 1, z0, seed)
            val n01 = hash2(x0, z0 + 1, seed)
            val n11 = hash2(x0 + 1, z0 + 1, seed)
            val nx0 = n00 + (n10 - n00) * u
            val nx1 = n01 + (n11 - n01) * u
            return nx0 + (nx1 - nx0) * v
        }

        fun buildAxisStops(half: Float, innerCells: Int, skirtCells: Int, skirtExtent: Float): FloatArray {
            val total = skirtCells + innerCells + skirtCells
            val stops = FloatArray(total + 1)
            var idx = 0
            for (i in 0 until skirtCells) {
                val t = i.toFloat() / skirtCells
                stops[idx++] = -(half + skirtExtent) + t * skirtExtent
            }
            for (i in 0 until innerCells) {
                val t = i.toFloat() / innerCells
                stops[idx++] = -half + t * (half * 2f)
            }
            for (i in 0..skirtCells) {
                val t = i.toFloat() / skirtCells
                stops[idx++] = half + t * skirtExtent
            }
            return stops
        }

        val innerX = 30
        val innerZ = 22
        val skirt = 4
        val xStops = buildAxisStops(worldHalfX, innerCells = innerX, skirtCells = skirt, skirtExtent = 12f)
        val zStops = buildAxisStops(worldHalfZ, innerCells = innerZ, skirtCells = skirt, skirtExtent = 12f)
        val cols = xStops.size
        val rows = zStops.size
        val cellsX = cols - 1
        val cellsZ = rows - 1
        val cellStepX = (worldHalfX * 2f) / innerX
        val cellStepZ = (worldHalfZ * 2f) / innerZ

        // Subtle organic vertex jitter inside the pasture (keeping rectangular border edges razor-sharp)
        val vx = FloatArray(cols * rows)
        val vz = FloatArray(cols * rows)
        for (ix in 0 until cols) {
            for (iz in 0 until rows) {
                val baseX = xStops[ix]
                val baseZ = zStops[iz]
                val isBorderX = ix == 0 || ix == cols - 1 || ix == skirt || ix == skirt + innerX
                val isBorderZ = iz == 0 || iz == rows - 1 || iz == skirt || iz == skirt + innerZ
                val jx = if (isBorderX) 0f else (hash2(ix, iz, 17) - 0.5f) * cellStepX * 0.42f
                val jz = if (isBorderZ) 0f else (hash2(ix, iz, 53) - 0.5f) * cellStepZ * 0.42f
                val k = ix * rows + iz
                vx[k] = baseX + jx
                vz[k] = baseZ + jz
            }
        }

        val mb = MeshBuilder((cellsX * cellsZ * 6 + 90 * 18 + (innerX + innerZ) * 16) * 9)

        fun heightAt(x: Float, z: Float): Float =
            sampleTerrainHeight(x, z, worldHalfX, worldHalfZ, pens)

        fun meadowColorForTriangle(
            mx: Float,
            my: Float,
            mz: Float,
            triSeed: Int,
            cellIx: Int,
            cellIz: Int
        ): Triple<Float, Float, Float> {
            val inPen = pens.any { p ->
                mx >= p.centerX - p.halfWidth && mx <= p.centerX + p.halfWidth &&
                    mz >= p.centerZ - p.halfDepth && mz <= p.centerZ + p.halfDepth
            }
            val nearGate = pens.any { p ->
                val g = p.gateCenter()
                hypot(mx - g.x, mz - g.z) < 3.1f
            }
            val outsidePlayable = kotlin.math.abs(mx) > worldHalfX || kotlin.math.abs(mz) > worldHalfZ

            // Multi-octave organic noise (broad sunlit clearings + medium grass patches + stochastic facet variation)
            val broadPatch = smoothValueNoise(mx, mz, 0.085f, seed = 101)
            val mediumClump = smoothValueNoise(mx, mz, 0.23f, seed = 211)
            val fineGrain = hash2(cellIx * 3 + triSeed, cellIz * 5 + triSeed * 7, seed = 307)
            val warmShift = smoothValueNoise(mx + 19.3f, mz - 11.7f, 0.14f, seed = 409)

            return when {
                inPen -> {
                    val v = (mediumClump * 0.05f) + (fineGrain - 0.5f) * 0.045f
                    Triple(0.67f + v, 0.55f + v * 0.85f, 0.34f + v * 0.5f)
                }
                nearGate -> {
                    val v = (mediumClump * 0.045f) + (fineGrain - 0.5f) * 0.04f
                    Triple(0.58f + v, 0.51f + v * 0.85f, 0.32f + v * 0.5f)
                }
                outsidePlayable -> {
                    val v = (broadPatch * 0.05f) + (fineGrain - 0.5f) * 0.04f
                    Triple(0.19f + v * 0.7f, 0.37f + v, 0.21f + v * 0.6f)
                }
                else -> {
                    val lush = broadPatch * 0.55f + mediumClump * 0.30f + fineGrain * 0.15f
                    val jitter = (fineGrain - 0.5f) * 0.055f
                    val sunGold = (warmShift - 0.5f) * 0.065f
                    // Gentle elevation tint: sun-warmed hillcrests & richer emerald hollows accent the relief
                    val elevTint = (my * 0.10f).coerceIn(-0.055f, 0.065f)
                    Triple(
                        (0.35f + lush * 0.12f + sunGold + jitter + elevTint * 0.95f).coerceIn(0.26f, 0.58f),
                        (0.56f + lush * 0.14f + sunGold * 0.35f + jitter + elevTint * 0.75f).coerceIn(0.45f, 0.78f),
                        (0.23f + (1f - lush) * 0.07f + jitter * 0.5f - elevTint * 0.25f).coerceIn(0.16f, 0.36f)
                    )
                }
            }
        }

        for (ix in 0 until cellsX) {
            for (iz in 0 until cellsZ) {
                val k00 = ix * rows + iz
                val k10 = (ix + 1) * rows + iz
                val k11 = (ix + 1) * rows + (iz + 1)
                val k01 = ix * rows + (iz + 1)

                val x00 = vx[k00]; val z00 = vz[k00]; val y00 = heightAt(x00, z00)
                val x10 = vx[k10]; val z10 = vz[k10]; val y10 = heightAt(x10, z10)
                val x11 = vx[k11]; val z11 = vz[k11]; val y11 = heightAt(x11, z11)
                val x01 = vx[k01]; val z01 = vz[k01]; val y01 = heightAt(x01, z01)

                // Randomize diagonal split per quad so grass facets look natural instead of striped
                val flipDiag = hash2(ix, iz, seed = 919) > 0.5f
                if (!flipDiag) {
                    val (r1, g1, b1) = meadowColorForTriangle(
                        (x00 + x01 + x11) / 3f, (y00 + y01 + y11) / 3f, (z00 + z01 + z11) / 3f, 0, ix, iz
                    )
                    val (r2, g2, b2) = meadowColorForTriangle(
                        (x00 + x11 + x10) / 3f, (y00 + y11 + y10) / 3f, (z00 + z11 + z10) / 3f, 1, ix, iz
                    )
                    mb.addTriangle(x00, y00, z00, x01, y01, z01, x11, y11, z11, r1, g1, b1)
                    mb.addTriangle(x00, y00, z00, x11, y11, z11, x10, y10, z10, r2 * 0.97f, g2 * 0.97f, b2 * 0.97f)
                } else {
                    val (r1, g1, b1) = meadowColorForTriangle(
                        (x00 + x01 + x10) / 3f, (y00 + y01 + y10) / 3f, (z00 + z01 + z10) / 3f, 0, ix, iz
                    )
                    val (r2, g2, b2) = meadowColorForTriangle(
                        (x10 + x01 + x11) / 3f, (y10 + y01 + y11) / 3f, (z10 + z01 + z11) / 3f, 1, ix, iz
                    )
                    mb.addTriangle(x00, y00, z00, x01, y01, z01, x10, y10, z10, r1, g1, b1)
                    mb.addTriangle(x10, y10, z10, x01, y01, z01, x11, y11, z11, r2 * 0.97f, g2 * 0.97f, b2 * 0.97f)
                }
            }
        }

        // Scatter organic low-poly grass tufts & wildflower flecks grounded onto the rolling meadow
        val tuftCount = 82
        val rngSeed = (worldHalfX * 13f + worldHalfZ * 29f).toInt()
        for (i in 0 until tuftCount) {
            val rx = (hash2(i, 1, rngSeed + 613) * 2f - 1f) * (worldHalfX - 1.4f)
            val rz = (hash2(i, 2, rngSeed + 719) * 2f - 1f) * (worldHalfZ - 1.4f)
            val insidePen = pens.any { p ->
                rx >= p.centerX - p.halfWidth - 0.8f && rx <= p.centerX + p.halfWidth + 0.8f &&
                    rz >= p.centerZ - p.halfDepth - 0.8f && rz <= p.centerZ + p.halfDepth + 0.8f
            }
            val nearGate = pens.any { p ->
                val g = p.gateCenter()
                hypot(rx - g.x, rz - g.z) < 3.4f
            }
            if (insidePen || nearGate) continue

            val groundY = heightAt(rx, rz)
            val tone = hash2(i, 3, 827)
            val gr = 0.28f + tone * 0.14f
            val gg = 0.54f + tone * 0.16f
            val gb = 0.19f + tone * 0.06f
            val baseAngle = hash2(i, 4, 941) * (2f * PI.toFloat())
            val tuftScale = 0.78f + hash2(i, 5, 1031) * 0.55f

            // 3 angled low-poly grass blades forming an organic tuft
            for (bIdx in 0 until 3) {
                val a = baseAngle + bIdx * 2.094f + (hash2(i, 10 + bIdx, 55) - 0.5f) * 0.5f
                val ca = cos(a)
                val sa = sin(a)
                val halfW = 0.13f * tuftScale
                val tipLean = 0.20f * tuftScale
                val h = (0.24f + (bIdx % 2) * 0.08f) * tuftScale
                val lx = rx - sa * halfW
                val lz = rz + ca * halfW
                val rbx = rx + sa * halfW
                val rbz = rz - ca * halfW
                val tx = rx + ca * tipLean
                val tz = rz + sa * tipLean
                val shade = 0.90f + bIdx * 0.06f
                mb.addTriangle(lx, groundY + 0.01f, lz, rbx, groundY + 0.01f, rbz, tx, groundY + h, tz, gr * shade, gg * shade, gb * shade)
                mb.addTriangle(rbx, groundY + 0.01f, rbz, lx, groundY + 0.01f, lz, tx, groundY + h, tz, gr * shade * 0.92f, gg * shade * 0.92f, gb * shade * 0.92f)
            }

            // ~22% of tufts carry a subtle alpine wildflower blossom (warm buttercup or white daisy)
            val flowerRoll = hash2(i, 6, 1213)
            if (flowerRoll > 0.78f) {
                val isYellow = flowerRoll > 0.88f
                val fr = if (isYellow) 0.96f else 0.96f
                val fg = if (isYellow) 0.84f else 0.95f
                val fb = if (isYellow) 0.28f else 0.86f
                mb.addBox(rx + 0.06f, groundY + 0.24f * tuftScale, rz - 0.04f, 0.11f, 0.07f, 0.11f, fr, fg, fb)
            }
        }

        // Contour-hugging mowed border trim following terrain relief along the exact rectangular perimeter
        val trimR = 0.46f; val trimG = 0.41f; val trimB = 0.28f
        val trimHalfW = 0.18f
        val trimLift = 0.04f
        fun addContourTrimStrip(ax: Float, az: Float, bx: Float, bz: Float, segs: Int, alongX: Boolean) {
            for (s in 0 until segs) {
                val t0 = s.toFloat() / segs
                val t1 = (s + 1).toFloat() / segs
                val x0 = ax + (bx - ax) * t0
                val z0 = az + (bz - az) * t0
                val x1 = ax + (bx - ax) * t1
                val z1 = az + (bz - az) * t1
                val y0 = heightAt(x0, z0) + trimLift
                val y1 = heightAt(x1, z1) + trimLift
                if (alongX) {
                    mb.addQuad(
                        x0, y0, z0 + trimHalfW,
                        x1, y1, z1 + trimHalfW,
                        x1, y1, z1 - trimHalfW,
                        x0, y0, z0 - trimHalfW,
                        trimR, trimG, trimB
                    )
                } else {
                    mb.addQuad(
                        x0 - trimHalfW, y0, z0,
                        x0 + trimHalfW, y0, z0,
                        x1 + trimHalfW, y1, z1,
                        x1 - trimHalfW, y1, z1,
                        trimR, trimG, trimB
                    )
                }
            }
        }
        addContourTrimStrip(-worldHalfX - trimHalfW, -worldHalfZ, worldHalfX + trimHalfW, -worldHalfZ, innerX, alongX = true)
        addContourTrimStrip(-worldHalfX - trimHalfW, worldHalfZ, worldHalfX + trimHalfW, worldHalfZ, innerX, alongX = true)
        addContourTrimStrip(-worldHalfX, -worldHalfZ - trimHalfW, -worldHalfX, worldHalfZ + trimHalfW, innerZ, alongX = false)
        addContourTrimStrip(worldHalfX, -worldHalfZ - trimHalfW, worldHalfX, worldHalfZ + trimHalfW, innerZ, alongX = false)

        return mb.build()
    }

    fun buildPensMesh(pens: List<com.example.game.model.PenZone>): LowPolyMesh {
        val mb = MeshBuilder()
        val woodR = 0.52f; val woodG = 0.35f; val woodB = 0.20f
        val postR = 0.42f; val postG = 0.27f; val postB = 0.15f
        val goldR = 0.94f; val goldG = 0.72f; val goldB = 0.24f

        fun addFenceRun(ax: Float, az: Float, bx: Float, bz: Float) {
            val dx = bx - ax
            val dz = bz - az
            val len = hypot(dx, dz)
            if (len < 0.2f) return
            val segments = (len / 2.2f).toInt().coerceAtLeast(1)
            for (i in 0..segments) {
                val t = i.toFloat() / segments
                val px = ax + dx * t
                val pz = az + dz * t
                mb.addBox(px, 0.58f, pz, 0.24f, 1.16f, 0.24f, postR, postG, postB)
            }
            val cx = (ax + bx) * 0.5f
            val cz = (az + bz) * 0.5f
            val isHorizontal = kotlin.math.abs(dx) >= kotlin.math.abs(dz)
            val rx = if (isHorizontal) len else 0.14f
            val rz = if (isHorizontal) 0.14f else len
            mb.addBox(cx, 0.84f, cz, rx, 0.15f, rz, woodR, woodG, woodB)
            mb.addBox(cx, 0.44f, cz, rx, 0.15f, rz, woodR * 0.94f, woodG * 0.94f, woodB * 0.94f)
        }

        fun addGatePillar(x: Float, z: Float) {
            mb.addBox(x, 1.05f, z, 0.34f, 2.10f, 0.34f, postR, postG, postB)
            mb.addBox(x, 2.16f, z, 0.42f, 0.20f, 0.42f, goldR, goldG, goldB)
        }

        fun addGateArch(cx: Float, cz: Float, span: Float, alongX: Boolean) {
            val bx = if (alongX) span else 0.24f
            val bz = if (alongX) 0.24f else span
            mb.addBox(cx, 2.02f, cz, bx, 0.22f, bz, woodR, woodG, woodB)
            // Small wooden signboard plaque centered on top of the gate beam
            val sx = if (alongX) 1.35f else 0.30f
            val sz = if (alongX) 0.30f else 1.35f
            mb.addBox(cx, 2.34f, cz, sx, 0.48f, sz, postR * 0.92f, postG * 0.92f, postB * 0.92f)
        }

        for (pen in pens) {
            val x0 = pen.centerX - pen.halfWidth
            val x1 = pen.centerX + pen.halfWidth
            val z0 = pen.centerZ - pen.halfDepth
            val z1 = pen.centerZ + pen.halfDepth
            val gw = pen.gateHalfWidth

            // North wall (z0)
            if (pen.gateSide == com.example.game.model.GateSide.NORTH) {
                addFenceRun(x0, z0, pen.centerX - gw, z0)
                addFenceRun(pen.centerX + gw, z0, x1, z0)
                addGatePillar(pen.centerX - gw, z0)
                addGatePillar(pen.centerX + gw, z0)
                addGateArch(pen.centerX, z0, gw * 2.12f, alongX = true)
                mb.addBox(pen.centerX, 0.04f, z0, gw * 1.95f, 0.06f, 0.5f, goldR, goldG, goldB)
            } else {
                addFenceRun(x0, z0, x1, z0)
            }

            // South wall (z1)
            if (pen.gateSide == com.example.game.model.GateSide.SOUTH) {
                addFenceRun(x0, z1, pen.centerX - gw, z1)
                addFenceRun(pen.centerX + gw, z1, x1, z1)
                addGatePillar(pen.centerX - gw, z1)
                addGatePillar(pen.centerX + gw, z1)
                addGateArch(pen.centerX, z1, gw * 2.12f, alongX = true)
                mb.addBox(pen.centerX, 0.04f, z1, gw * 1.95f, 0.06f, 0.5f, goldR, goldG, goldB)
            } else {
                addFenceRun(x0, z1, x1, z1)
            }

            // West wall (x0)
            if (pen.gateSide == com.example.game.model.GateSide.WEST) {
                addFenceRun(x0, z0, x0, pen.centerZ - gw)
                addFenceRun(x0, pen.centerZ + gw, x0, z1)
                addGatePillar(x0, pen.centerZ - gw)
                addGatePillar(x0, pen.centerZ + gw)
                addGateArch(x0, pen.centerZ, gw * 2.12f, alongX = false)
                mb.addBox(x0, 0.04f, pen.centerZ, 0.5f, 0.06f, gw * 1.95f, goldR, goldG, goldB)
            } else {
                addFenceRun(x0, z0, x0, z1)
            }

            // East wall (x1)
            if (pen.gateSide == com.example.game.model.GateSide.EAST) {
                addFenceRun(x1, z0, x1, pen.centerZ - gw)
                addFenceRun(x1, pen.centerZ + gw, x1, z1)
                addGatePillar(x1, pen.centerZ - gw)
                addGatePillar(x1, pen.centerZ + gw)
                addGateArch(x1, pen.centerZ, gw * 2.12f, alongX = false)
                mb.addBox(x1, 0.04f, pen.centerZ, 0.5f, 0.06f, gw * 1.95f, goldR, goldG, goldB)
            } else {
                addFenceRun(x1, z0, x1, z1)
            }
        }
        return mb.build()
    }

    private fun createPineTreeMesh(): LowPolyMesh {
        val mb = MeshBuilder()
        mb.addCylinder(0f, 0f, 0f, 0.25f, 0.17f, 1.0f, 6, 0.40f, 0.24f, 0.13f)
        mb.addCone(0f, 0.85f, 0f, 1.28f, 1.65f, 7, 0.14f, 0.40f, 0.20f)
        mb.addCone(0f, 1.85f, 0f, 1.00f, 1.45f, 7, 0.19f, 0.50f, 0.24f)
        mb.addCone(0f, 2.75f, 0f, 0.70f, 1.25f, 7, 0.26f, 0.60f, 0.29f)
        return mb.build()
    }

    private fun createRockMesh(): LowPolyMesh {
        val mb = MeshBuilder()
        mb.addLowPolySphere(0f, 0.45f, 0f, 1.06f, 0.74f, 0.94f, 4, 6, 0.56f, 0.53f, 0.48f)
        mb.addLowPolySphere(0.55f, 0.28f, 0.35f, 0.58f, 0.46f, 0.54f, 3, 5, 0.45f, 0.43f, 0.39f)
        mb.addLowPolySphere(-0.48f, 0.25f, -0.25f, 0.52f, 0.40f, 0.48f, 3, 5, 0.63f, 0.60f, 0.54f)
        return mb.build()
    }

    /**
     * Shepherd riding a chestnut horse (+Z is forward).
     * Strict 4-color character palette with bold crimson cloak, golden hat band, and clear face/eye contrast.
     */
    private fun createHorseAndRiderBodyMesh(): LowPolyMesh {
        val mb = MeshBuilder()
        val coatR = 0.62f; val coatG = 0.29f; val coatB = 0.13f
        val darkR = 0.18f; val darkG = 0.11f; val darkB = 0.07f
        val cloakR = 0.84f; val cloakG = 0.22f; val cloakB = 0.17f
        val goldR = 0.97f; val goldG = 0.76f; val goldB = 0.26f
        val skinR = 0.95f; val skinG = 0.80f; val skinB = 0.64f

        // Horse torso (slightly chunkier stylized silhouette)
        mb.addBox(0f, 1.06f, 0.0f, 0.72f, 0.66f, 1.60f, coatR, coatG, coatB)
        mb.addBox(0f, 1.09f, 0.80f, 0.62f, 0.56f, 0.28f, coatR * 1.04f, coatG * 1.04f, coatB * 1.04f)
        mb.addBox(0f, 1.07f, -0.78f, 0.64f, 0.58f, 0.26f, coatR * 0.94f, coatG * 0.94f, coatB * 0.94f)
        // Neck & head with white blaze for crisp top-down orientation read
        mb.addBox(0f, 1.54f, 0.74f, 0.36f, 0.66f, 0.42f, coatR, coatG, coatB)
        mb.addBox(0f, 1.90f, 1.00f, 0.32f, 0.36f, 0.58f, coatR * 0.96f, coatG * 0.96f, coatB * 0.96f)
        mb.addBox(0f, 1.99f, 1.12f, 0.10f, 0.10f, 0.36f, 0.96f, 0.94f, 0.88f)
        mb.addBox(0f, 1.82f, 1.30f, 0.24f, 0.24f, 0.22f, darkR, darkG, darkB)
        // Ears, mane, tail, saddle
        mb.addBox(-0.11f, 2.15f, 0.84f, 0.09f, 0.19f, 0.09f, coatR, coatG, coatB)
        mb.addBox(0.11f, 2.15f, 0.84f, 0.09f, 0.19f, 0.09f, coatR, coatG, coatB)
        mb.addBox(0f, 1.64f, 0.54f, 0.12f, 0.64f, 0.18f, darkR, darkG, darkB)
        mb.addBox(0f, 0.92f, -0.98f, 0.18f, 0.64f, 0.20f, darkR, darkG, darkB)
        mb.addBox(0f, 1.42f, -0.02f, 0.78f, 0.15f, 0.60f, darkR * 1.4f, darkG * 1.4f, darkB * 1.4f)

        // Shepherd rider: bold flared crimson poncho + golden shoulder trim
        mb.addBox(0f, 1.84f, -0.04f, 0.64f, 0.68f, 0.50f, cloakR, cloakG, cloakB)
        mb.addBox(0f, 1.62f, -0.32f, 0.58f, 0.48f, 0.22f, cloakR * 0.88f, cloakG * 0.88f, cloakB * 0.88f)
        mb.addBox(0f, 2.16f, -0.02f, 0.56f, 0.09f, 0.44f, goldR, goldG, goldB)

        // Rider head + crisp dark eyes for face focal contrast
        mb.addBox(0f, 2.34f, 0.02f, 0.36f, 0.34f, 0.34f, skinR, skinG, skinB)
        mb.addBox(-0.09f, 2.37f, 0.19f, 0.06f, 0.06f, 0.04f, darkR, darkG, darkB)
        mb.addBox(0.09f, 2.37f, 0.19f, 0.06f, 0.06f, 0.04f, darkR, darkG, darkB)

        // Wide-brimmed hat with high-contrast golden hatband (reads instantly from high camera altitude)
        mb.addCylinder(0f, 2.47f, 0f, 0.46f, 0.43f, 0.08f, 8, darkR * 1.25f, darkG * 1.25f, darkB * 1.25f)
        mb.addCylinder(0f, 2.55f, 0f, 0.27f, 0.25f, 0.09f, 8, goldR, goldG, goldB)
        mb.addCylinder(0f, 2.64f, 0f, 0.24f, 0.18f, 0.19f, 8, darkR * 1.35f, darkG * 1.35f, darkB * 1.35f)

        // Shepherd crook with glowing golden hook tip
        mb.addBox(0.40f, 1.98f, 0.24f, 0.08f, 1.36f, 0.08f, 0.54f, 0.36f, 0.18f)
        mb.addBox(0.40f, 2.65f, 0.36f, 0.09f, 0.12f, 0.26f, goldR, goldG, goldB)

        return mb.build()
    }

    private fun createHorseLegMesh(): LowPolyMesh {
        val mb = MeshBuilder()
        mb.addBox(0f, -0.36f, 0f, 0.19f, 0.72f, 0.19f, 0.54f, 0.24f, 0.11f)
        mb.addBox(0f, -0.76f, 0f, 0.21f, 0.15f, 0.21f, 0.15f, 0.10f, 0.07f)
        return mb.build()
    }

    /**
     * Border Collie herding dog (+Z forward).
     * Exaggerated high-contrast black/white silhouette + cyan herding collar matching Dog controls + bright eyes.
     */
    private fun createDogBodyMesh(): LowPolyMesh {
        val mb = MeshBuilder()
        val blackR = 0.11f; val blackG = 0.12f; val blackB = 0.15f
        val whiteR = 0.98f; val whiteG = 0.98f; val whiteB = 0.96f
        val collarR = 0.24f; val collarG = 0.80f; val collarB = 0.95f

        // Slightly enlarged stylized torso (+14% silhouette presence)
        mb.addBox(0f, 0.48f, 0f, 0.44f, 0.38f, 0.88f, blackR, blackG, blackB)
        // Snow-white fluffy chest ruff & top shoulder saddle stripe for grayscale pop
        mb.addBox(0f, 0.46f, 0.38f, 0.42f, 0.36f, 0.24f, whiteR, whiteG, whiteB)
        // Vibrant sky-cyan herding scarf (unifies Dog visual identity with Dog joystick & bark ring)
        mb.addBox(0f, 0.58f, 0.42f, 0.48f, 0.13f, 0.18f, collarR, collarG, collarB)
        // Oversized expressive head
        mb.addBox(0f, 0.76f, 0.54f, 0.36f, 0.32f, 0.38f, blackR, blackG, blackB)
        // Bright white eyes with dark pupils + white snout blaze
        mb.addBox(-0.12f, 0.80f, 0.74f, 0.08f, 0.08f, 0.05f, whiteR, whiteG, whiteB)
        mb.addBox(0.12f, 0.80f, 0.74f, 0.08f, 0.08f, 0.05f, whiteR, whiteG, whiteB)
        mb.addBox(-0.12f, 0.80f, 0.77f, 0.04f, 0.04f, 0.02f, blackR, blackG, blackB)
        mb.addBox(0.12f, 0.80f, 0.77f, 0.04f, 0.04f, 0.02f, blackR, blackG, blackB)
        mb.addBox(0f, 0.68f, 0.78f, 0.18f, 0.16f, 0.22f, whiteR, whiteG, whiteB)
        mb.addBox(0f, 0.71f, 0.90f, 0.09f, 0.08f, 0.07f, 0.07f, 0.07f, 0.08f)
        // Crisp upright ears
        mb.addBox(-0.14f, 0.98f, 0.48f, 0.10f, 0.18f, 0.09f, blackR, blackG, blackB)
        mb.addBox(0.14f, 0.98f, 0.48f, 0.10f, 0.18f, 0.09f, blackR, blackG, blackB)
        // Bold tail with bright snow-white tip
        mb.addBox(0f, 0.62f, -0.54f, 0.13f, 0.14f, 0.38f, blackR, blackG, blackB)
        mb.addBox(0f, 0.67f, -0.78f, 0.15f, 0.15f, 0.18f, whiteR, whiteG, whiteB)
        return mb.build()
    }

    private fun createDogLegMesh(): LowPolyMesh {
        val mb = MeshBuilder()
        mb.addBox(0f, -0.17f, 0f, 0.12f, 0.34f, 0.12f, 0.96f, 0.96f, 0.94f)
        return mb.build()
    }

    /**
     * Fluffy cream-white sheep (+Z forward).
     * Highest luminance value (~0.96) on the pasture for effortless grayscale readability + expressive eyes on dark face.
     */
    private fun createSheepBodyMesh(): LowPolyMesh {
        val mb = MeshBuilder()
        val woolR = 0.99f; val woolG = 0.98f; val woolB = 0.94f
        val faceR = 0.16f; val faceG = 0.15f; val faceB = 0.14f
        val eyeR = 0.99f; val eyeG = 0.99f; val eyeB = 0.98f

        // Plump cloud-like wool puffs
        mb.addLowPolySphere(0f, 0.54f, 0f, 0.52f, 0.43f, 0.58f, 4, 6, woolR, woolG, woolB)
        mb.addLowPolySphere(0.19f, 0.58f, 0.12f, 0.32f, 0.30f, 0.32f, 3, 5, woolR * 0.98f, woolG * 0.98f, woolB * 0.98f)
        mb.addLowPolySphere(-0.19f, 0.57f, -0.10f, 0.32f, 0.30f, 0.32f, 3, 5, woolR * 0.97f, woolG * 0.97f, woolB * 0.97f)
        mb.addLowPolySphere(0f, 0.64f, -0.19f, 0.34f, 0.30f, 0.32f, 3, 5, woolR, woolG, woolB)
        // Crown wool tuft
        mb.addBox(0f, 0.82f, 0.46f, 0.26f, 0.16f, 0.22f, woolR, woolG, woolB)
        // High-contrast charcoal face + floppy ears
        mb.addBox(0f, 0.64f, 0.58f, 0.29f, 0.28f, 0.34f, faceR, faceG, faceB)
        mb.addBox(-0.22f, 0.65f, 0.50f, 0.16f, 0.09f, 0.11f, faceR, faceG, faceB)
        mb.addBox(0.22f, 0.65f, 0.50f, 0.16f, 0.09f, 0.11f, faceR, faceG, faceB)
        // Crisp bright eyes + dark pupils (focal contrast in the face zone!)
        mb.addBox(-0.09f, 0.68f, 0.76f, 0.08f, 0.08f, 0.04f, eyeR, eyeG, eyeB)
        mb.addBox(0.09f, 0.68f, 0.76f, 0.08f, 0.08f, 0.04f, eyeR, eyeG, eyeB)
        mb.addBox(-0.09f, 0.68f, 0.785f, 0.04f, 0.04f, 0.02f, faceR, faceG, faceB)
        mb.addBox(0.09f, 0.68f, 0.785f, 0.04f, 0.04f, 0.02f, faceR, faceG, faceB)
        return mb.build()
    }

    private fun createSheepLegMesh(): LowPolyMesh {
        val mb = MeshBuilder()
        mb.addBox(0f, -0.16f, 0f, 0.11f, 0.32f, 0.11f, 0.16f, 0.15f, 0.14f)
        return mb.build()
    }

    /**
     * Bold dark-silhouette predator wolf (+Z forward).
     * Lowest luminance value (~0.16) on the pasture so it separates immediately in grayscale;
     * emissive glowing amber eyes are rendered separately unlit for twilight/sunlight piercing visibility.
     */
    private fun createWolfBodyMesh(): LowPolyMesh {
        val mb = MeshBuilder()
        val furR = 0.20f; val furG = 0.21f; val furB = 0.25f
        val darkR = 0.11f; val darkG = 0.12f; val darkB = 0.15f
        val muzzleR = 0.68f; val muzzleG = 0.68f; val muzzleB = 0.70f

        // Sleek low-slung torso + exaggerated dark shoulder mane silhouette
        mb.addBox(0f, 0.56f, -0.05f, 0.48f, 0.40f, 1.12f, furR, furG, furB)
        mb.addBox(0f, 0.68f, 0.34f, 0.60f, 0.48f, 0.44f, darkR, darkG, darkB)
        // Contrasting pale underside & muzzle jaw accent
        mb.addBox(0f, 0.38f, 0.0f, 0.34f, 0.12f, 0.84f, muzzleR * 0.76f, muzzleR * 0.76f, muzzleR * 0.80f)
        // Angular predator head & sharp snout
        mb.addBox(0f, 0.76f, 0.70f, 0.38f, 0.32f, 0.44f, furR, furG, furB)
        mb.addBox(0f, 0.66f, 1.02f, 0.20f, 0.16f, 0.30f, darkR, darkG, darkB)
        mb.addBox(0f, 0.59f, 1.04f, 0.16f, 0.06f, 0.22f, muzzleR, muzzleR, muzzleR)
        // Tall razor-pointed ears
        mb.addBox(-0.15f, 1.04f, 0.62f, 0.10f, 0.24f, 0.09f, darkR, darkG, darkB)
        mb.addBox(0.15f, 1.04f, 0.62f, 0.10f, 0.24f, 0.09f, darkR, darkG, darkB)
        // Thick silhouette tail
        mb.addBox(0f, 0.58f, -0.82f, 0.20f, 0.20f, 0.58f, darkR, darkG, darkB)
        return mb.build()
    }

    /**
     * Pinpoint emissive amber-gold wolf eyes rendered unlit so threats pop in any lighting.
     */
    private fun createWolfEyesMesh(): LowPolyMesh {
        val mb = MeshBuilder()
        val eyeR = 1.0f; val eyeG = 0.74f; val eyeB = 0.12f
        mb.addBox(-0.13f, 0.82f, 0.92f, 0.10f, 0.08f, 0.07f, eyeR, eyeG, eyeB)
        mb.addBox(0.13f, 0.82f, 0.92f, 0.10f, 0.08f, 0.07f, eyeR, eyeG, eyeB)
        return mb.build()
    }

    private fun createWolfLegMesh(): LowPolyMesh {
        val mb = MeshBuilder()
        mb.addBox(0f, -0.22f, 0f, 0.12f, 0.44f, 0.12f, 0.22f, 0.23f, 0.27f)
        return mb.build()
    }

    private fun createShadowDiscMesh(): LowPolyMesh {
        val mb = MeshBuilder()
        mb.addFlatDisc(1.0f, 0.03f, 14, 0.08f, 0.12f, 0.09f)
        return mb.build()
    }

    private fun createRingMesh(): LowPolyMesh {
        val mb = MeshBuilder()
        mb.addFlatRing(0.84f, 1.0f, 0.05f, 24, 1.0f, 1.0f, 1.0f)
        return mb.build()
    }

    private fun createAlertMarkerMesh(): LowPolyMesh {
        val mb = MeshBuilder()
        // Exclamation mark floating above panicked sheep or lunging wolf
        mb.addBox(0f, 0.50f, 0f, 0.14f, 0.42f, 0.14f, 1.0f, 0.26f, 0.22f)
        mb.addBox(0f, 0.12f, 0f, 0.14f, 0.14f, 0.14f, 1.0f, 0.26f, 0.22f)
        return mb.build()
    }

    private fun createDustCubeMesh(): LowPolyMesh {
        val mb = MeshBuilder()
        mb.addBox(0f, 0f, 0f, 1f, 1f, 1f, 0.88f, 0.84f, 0.72f)
        return mb.build()
    }

    private fun createUnitWhiteBoxMesh(): LowPolyMesh {
        val mb = MeshBuilder()
        mb.addBox(0f, 0f, 0f, 1f, 1f, 1f, 1f, 1f, 1f)
        return mb.build()
    }

    /**
     * Cylindrical stone-and-timber Flow Splitter bollard placed before narrow corral gates
     * to split incoming sheep into two laminar lanes and prevent Faster-is-Slower jams.
     */
    private fun createFlowSplitterMesh(): LowPolyMesh {
        val mb = MeshBuilder()
        // Alpine cobblestone plinth base
        mb.addCylinder(0f, 0.0f, 0f, 0.56f, 0.48f, 0.24f, 12, 0.62f, 0.60f, 0.55f)
        // Warm carved oak bollard shaft
        mb.addCylinder(0f, 0.22f, 0f, 0.42f, 0.38f, 0.72f, 12, 0.64f, 0.44f, 0.26f)
        // Forged iron reinforcing band
        mb.addCylinder(0f, 0.54f, 0f, 0.43f, 0.43f, 0.11f, 12, 0.28f, 0.30f, 0.33f)
        // Rounded wooden cap with warm sunlit top
        mb.addCylinder(0f, 0.94f, 0f, 0.40f, 0.26f, 0.16f, 12, 0.76f, 0.56f, 0.34f)
        return mb.build()
    }

    /**
     * Flat translucent directional lunge telegraph wedge (+Z forward) drawn on the ground
     * when a wolf crouches in TELEGRAPHING phase before sprinting.
     */
    private fun createLungeConeMesh(): LowPolyMesh {
        val mb = MeshBuilder()
        val y = 0.06f
        val zNear = 0.45f
        val zFar = 7.4f
        val wNear = 0.32f
        val wFar = 2.05f
        // Main translucent wedge
        mb.addQuad(-wNear, y, zNear, wNear, y, zNear, wFar, y, zFar, -wFar, y, zFar, 1.0f, 0.28f, 0.18f)
        // Bright centerline lunge stripe
        mb.addQuad(-0.14f, y + 0.01f, zNear, 0.14f, y + 0.01f, zNear, 0.34f, y + 0.01f, zFar, -0.34f, y + 0.01f, zFar, 1.0f, 0.78f, 0.22f)
        return mb.build()
    }
}
