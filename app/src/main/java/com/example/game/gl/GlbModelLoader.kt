package com.example.game.gl

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.opengl.GLES20
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

enum class GlbProceduralStyle {
    NONE,
    SHEPHERD,
    ALPINE_STONE,
    BORDER_COLLIE,
    ALPINE_WOLF,
    ALPINE_PINE,
    ALPINE_SHEEP,
    WOODEN_FENCE,
    WOODEN_GATE,
    ALPINE_GRASS,
    GOLDEN_HORN
}

/**
 * Parsed CPU-side primitive extracted from a glTF 2.0 binary (.glb) asset.
 * Interleaved vertex layout (15 floats / 60 bytes per vertex):
 * [px, py, pz,  nx, ny, nz,  u, v,  r, g, b,  zoneId, animWeight, detailWeight, materialId]
 */
data class GlbCpuPrimitive(
    val interleavedVertices: FloatArray,
    val vertexCount: Int,
    val indices: ShortArray?,
    val baseColorR: Float,
    val baseColorG: Float,
    val baseColorB: Float,
    val baseColorA: Float,
    val textureBytes: ByteArray?
)

data class GlbCpuModel(
    val primitives: List<GlbCpuPrimitive>,
    val hasAnyTexture: Boolean,
    val hasProceduralArt: Boolean
)

class GlbGpuPrimitive(
    val vertexVbo: Int,
    val indexVbo: Int,
    val vertexCount: Int,
    val indexCount: Int,
    val textureId: Int,
    val baseColorR: Float,
    val baseColorG: Float,
    val baseColorB: Float,
    val baseColorA: Float
)

class GlbGpuModel(
    val primitives: List<GlbGpuPrimitive>,
    val hasAnyTexture: Boolean,
    val hasProceduralArt: Boolean
) {
    fun release() {
        val vbos = IntArray(primitives.size * 2)
        val texs = IntArray(primitives.size)
        var vboCount = 0
        var texCount = 0
        for (p in primitives) {
            if (p.vertexVbo != 0) vbos[vboCount++] = p.vertexVbo
            if (p.indexVbo != 0) vbos[vboCount++] = p.indexVbo
            if (p.textureId != 0) texs[texCount++] = p.textureId
        }
        if (vboCount > 0) GLES20.glDeleteBuffers(vboCount, vbos, 0)
        if (texCount > 0) GLES20.glDeleteTextures(texCount, texs, 0)
    }
}

/**
 * Lightweight zero-dependency glTF 2.0 binary (.glb) parser & OpenGL ES 2.0 VBO uploader.
 * Supports:
 * - Multi-node hierarchies with baked transforms (matrix or TRS)
 * - POSITION, NORMAL (auto-computed smooth normals if absent), TEXCOORD_0
 * - UNSIGNED_BYTE / UNSIGNED_SHORT / UNSIGNED_INT indices (auto-converted for ES 2.0)
 * - Embedded PNG / JPEG / WebP baseColorTexture & baseColorFactor materials
 * - Automatic bounding-box centering (X/Z), grounding (minY = 0), and uniform height normalization
 * - Hand-painted procedural anatomical coloring + skeletal limb rigging for untextured shepherd.glb
 * - Alpine granite + moss coloring for untextured stone.glb
 */
object GlbModelLoader {

    const val FLOATS_PER_VERTEX = 15
    const val STRIDE_BYTES = FLOATS_PER_VERTEX * 4

    private const val GLB_MAGIC = 0x46546C67 // "glTF"
    private const val CHUNK_JSON = 0x4E4F534A // "JSON"
    private const val CHUNK_BIN = 0x004E4942 // "BIN\0"

    private const val COMP_UNSIGNED_BYTE = 5121
    private const val COMP_UNSIGNED_SHORT = 5123
    private const val COMP_UNSIGNED_INT = 5125
    private const val COMP_FLOAT = 5126

    fun loadCpuFromAssets(
        assets: AssetManager,
        assetPath: String,
        targetHeight: Float,
        yawOffsetDeg: Float = 0f,
        proceduralStyle: GlbProceduralStyle = GlbProceduralStyle.NONE
    ): GlbCpuModel? {
        val bytes = try {
            assets.open(assetPath).use { it.readBytes() }
        } catch (_: Throwable) {
            return null
        }
        return parseGlbBytes(bytes, targetHeight, yawOffsetDeg, proceduralStyle)
    }

    fun loadFromAssets(
        assets: AssetManager,
        assetPath: String,
        targetHeight: Float,
        yawOffsetDeg: Float = 0f,
        proceduralStyle: GlbProceduralStyle = GlbProceduralStyle.NONE
    ): GlbGpuModel? {
        val cpuModel = loadCpuFromAssets(assets, assetPath, targetHeight, yawOffsetDeg, proceduralStyle)
            ?: return null
        return uploadToGpu(cpuModel)
    }

    fun parseGlbBytes(
        bytes: ByteArray,
        targetHeight: Float,
        yawOffsetDeg: Float = 0f,
        proceduralStyle: GlbProceduralStyle = GlbProceduralStyle.NONE
    ): GlbCpuModel? {
        if (bytes.size < 20) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = bb.int
        val version = bb.int
        val totalLength = bb.int
        if (magic != GLB_MAGIC || version != 2 || totalLength > bytes.size) return null

        var jsonText: String? = null
        var binOffset = -1
        var binLength = 0

        while (bb.position() + 8 <= totalLength) {
            val chunkLen = bb.int
            val chunkType = bb.int
            if (chunkLen < 0 || bb.position() + chunkLen > bytes.size) break
            when (chunkType) {
                CHUNK_JSON -> jsonText = String(bytes, bb.position(), chunkLen, Charsets.UTF_8)
                CHUNK_BIN -> {
                    binOffset = bb.position()
                    binLength = chunkLen
                }
            }
            bb.position(bb.position() + chunkLen)
        }

        val root = MiniJson.parseObject(jsonText ?: return null) ?: return null
        if (binOffset < 0 || binLength <= 0) return null

        val binBuf = ByteBuffer.wrap(bytes, binOffset, binLength).slice().order(ByteOrder.LITTLE_ENDIAN)
        val accessors = root.arr("accessors") ?: return null
        val bufferViews = root.arr("bufferViews") ?: return null
        val meshes = root.arr("meshes") ?: return null
        val materials = root.arr("materials")
        val textures = root.arr("textures")
        val images = root.arr("images")
        val nodes = root.arr("nodes")

        val meshInstances = mutableListOf<Pair<Int, FloatArray>>()
        val identity = mat4Identity()

        if (nodes != null && nodes.isNotEmpty()) {
            val scenes = root.arr("scenes")
            val sceneIdx = root.int("scene", 0)
            val rootNodeIndices = mutableListOf<Int>()
            val sceneNodes = scenes?.objAt(sceneIdx)?.arr("nodes")
            if (sceneNodes != null && sceneNodes.isNotEmpty()) {
                for (i in sceneNodes.indices) rootNodeIndices.add(sceneNodes.intAt(i))
            } else {
                for (i in nodes.indices) rootNodeIndices.add(i)
            }

            fun traverse(nodeIdx: Int, parentMat: FloatArray) {
                val node = nodes.objAt(nodeIdx) ?: return
                val localMat = buildNodeLocalMatrix(node)
                val worldMat = mat4Multiply(parentMat, localMat)
                val meshIdx = node.int("mesh", -1)
                if (meshIdx >= 0) {
                    meshInstances.add(meshIdx to worldMat)
                }
                val children = node.arr("children")
                if (children != null) {
                    for (c in children.indices) {
                        traverse(children.intAt(c), worldMat)
                    }
                }
            }

            for (rootIdx in rootNodeIndices) {
                traverse(rootIdx, identity)
            }
        }
        if (meshInstances.isEmpty()) {
            for (m in meshes.indices) {
                meshInstances.add(m to identity)
            }
        }

        class RawPrim(
            val positions: FloatArray,
            val normals: FloatArray?,
            val uvs: FloatArray?,
            val indices: IntArray?,
            val baseColor: FloatArray,
            val texBytes: ByteArray?
        )

        val rawPrims = mutableListOf<RawPrim>()
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY

        val yawMat = mat4RotateY(yawOffsetDeg)
        val tmpOut = FloatArray(3)

        for ((meshIdx, nodeMat) in meshInstances) {
            val meshObj = meshes.objAt(meshIdx) ?: continue
            val primsArr = meshObj.arr("primitives") ?: continue
            val combinedMat = mat4Multiply(yawMat, nodeMat)

            for (p in primsArr.indices) {
                val prim = primsArr.objAt(p) ?: continue
                if (prim.int("mode", 4) != 4) continue

                val attrs = prim.obj("attributes") ?: continue
                val posAccIdx = attrs.int("POSITION", -1)
                if (posAccIdx < 0) continue
                val pos = readFloatAccessor(accessors, bufferViews, binBuf, posAccIdx, 3) ?: continue
                val vertCount = pos.size / 3
                if (vertCount == 0) continue

                for (i in 0 until vertCount) {
                    val o = i * 3
                    mat4Transform(combinedMat, pos[o], pos[o + 1], pos[o + 2], 1f, tmpOut)
                    val x = tmpOut[0]; val y = tmpOut[1]; val z = tmpOut[2]
                    pos[o] = x; pos[o + 1] = y; pos[o + 2] = z
                    if (x < minX) minX = x; if (x > maxX) maxX = x
                    if (y < minY) minY = y; if (y > maxY) maxY = y
                    if (z < minZ) minZ = z; if (z > maxZ) maxZ = z
                }

                val normAccIdx = attrs.int("NORMAL", -1)
                val norms = if (normAccIdx >= 0) {
                    readFloatAccessor(accessors, bufferViews, binBuf, normAccIdx, 3)?.also { n ->
                        for (i in 0 until minOf(vertCount, n.size / 3)) {
                            val o = i * 3
                            mat4Transform(combinedMat, n[o], n[o + 1], n[o + 2], 0f, tmpOut)
                            val len = sqrt(tmpOut[0] * tmpOut[0] + tmpOut[1] * tmpOut[1] + tmpOut[2] * tmpOut[2])
                            if (len > 1e-5f) {
                                n[o] = tmpOut[0] / len
                                n[o + 1] = tmpOut[1] / len
                                n[o + 2] = tmpOut[2] / len
                            } else {
                                n[o] = 0f; n[o + 1] = 1f; n[o + 2] = 0f
                            }
                        }
                    }
                } else {
                    null
                }

                val uvAccIdx = attrs.int("TEXCOORD_0", -1)
                val uvs = if (uvAccIdx >= 0) {
                    readFloatAccessor(accessors, bufferViews, binBuf, uvAccIdx, 2)
                } else {
                    null
                }

                val idxAcc = prim.int("indices", -1)
                val indices = if (idxAcc >= 0) {
                    readIndexAccessor(accessors, bufferViews, binBuf, idxAcc)
                } else {
                    null
                }

                val baseColor = floatArrayOf(1f, 1f, 1f, 1f)
                var texBytes: ByteArray? = null
                val matIdx = prim.int("material", -1)
                if (matIdx >= 0 && materials != null) {
                    val mat = materials.objAt(matIdx)
                    val pbr = mat?.obj("pbrMetallicRoughness")
                    val factor = pbr?.arr("baseColorFactor")
                    if (factor != null && factor.size >= 4) {
                        baseColor[0] = factor.floatAt(0, 1f)
                        baseColor[1] = factor.floatAt(1, 1f)
                        baseColor[2] = factor.floatAt(2, 1f)
                        baseColor[3] = factor.floatAt(3, 1f)
                    }
                    val baseTexInfo = pbr?.obj("baseColorTexture")
                    if (baseTexInfo != null && textures != null && images != null) {
                        val texIdx = baseTexInfo.int("index", -1)
                        val imgIdx = if (texIdx >= 0) textures.objAt(texIdx)?.int("source", -1) ?: -1 else -1
                        val imgBvIdx = if (imgIdx >= 0) images.objAt(imgIdx)?.int("bufferView", -1) ?: -1 else -1
                        if (imgBvIdx >= 0) {
                            texBytes = readBufferViewBytes(bufferViews, bytes, binOffset, imgBvIdx)
                        }
                    }
                }

                rawPrims.add(RawPrim(pos, norms, uvs, indices, baseColor, texBytes))
            }
        }

        if (rawPrims.isEmpty() || !minY.isFinite() || !maxY.isFinite()) return null

        val centerX = (minX + maxX) * 0.5f
        val centerZ = (minZ + maxZ) * 0.5f
        val rawHeight = (maxY - minY).coerceAtLeast(1e-4f)
        val scale = targetHeight / rawHeight

        val cpuPrims = mutableListOf<GlbCpuPrimitive>()
        var anyTex = false
        var anyProceduralArt = false

        for (rp in rawPrims) {
            val vertCount = rp.positions.size / 3
            for (i in 0 until vertCount) {
                val o = i * 3
                rp.positions[o] = (rp.positions[o] - centerX) * scale
                rp.positions[o + 1] = (rp.positions[o + 1] - minY) * scale
                rp.positions[o + 2] = (rp.positions[o + 2] - centerZ) * scale
            }

            val uvs = rp.uvs
            val hasPrimTexture = rp.texBytes != null && uvs != null
            if (hasPrimTexture) anyTex = true

            if (!hasPrimTexture && proceduralStyle == GlbProceduralStyle.ALPINE_SHEEP) {
                GlbProceduralArt.refineSheepGeometry(rp.positions)
            }

            val finalNormals = rp.normals ?: computeSmoothNormals(rp.positions, rp.indices)

            val applyProceduralColor = !hasPrimTexture && proceduralStyle != GlbProceduralStyle.NONE
            if (applyProceduralColor) anyProceduralArt = true

            // Per-vertex anatomical colors & animation rigging channels.
            // When a model carries an embedded PNG texture, keep vertex colors white (1, 1, 1) so the
            // PNG controls 100% of RGB color, while still populating animData.w (matId) for specular & emissive cues.
            val colors = FloatArray(vertCount * 3) { 1f }
            val paintColors = if (applyProceduralColor) colors else FloatArray(vertCount * 3)
            val animData = FloatArray(vertCount * 4)

            when (proceduralStyle) {
                GlbProceduralStyle.SHEPHERD -> {
                    rigShepherdAnimation(rp.positions, animData)
                    paintShepherdAnatomy(rp.positions, finalNormals, paintColors, animData)
                }
                GlbProceduralStyle.BORDER_COLLIE -> {
                    rigDogAnimation(rp.positions, animData)
                    paintDogAnatomy(rp.positions, finalNormals, paintColors, animData)
                }
                GlbProceduralStyle.ALPINE_WOLF -> {
                    rigWolfAnimation(rp.positions, animData)
                    paintWolfAnatomy(rp.positions, finalNormals, paintColors, animData)
                }
                GlbProceduralStyle.ALPINE_PINE -> {
                    rigPineSway(rp.positions, targetHeight, animData)
                    paintAlpinePine(rp.positions, finalNormals, targetHeight, paintColors, animData)
                }
                GlbProceduralStyle.ALPINE_STONE -> {
                    paintAlpineStone(rp.positions, finalNormals, targetHeight, paintColors, animData)
                }
                GlbProceduralStyle.ALPINE_SHEEP -> {
                    GlbProceduralArt.rigSheepAnimation(rp.positions, animData)
                    GlbProceduralArt.paintSheepAnatomy(rp.positions, finalNormals, paintColors, animData)
                }
                GlbProceduralStyle.WOODEN_FENCE -> {
                    GlbProceduralArt.paintWoodenFence(rp.positions, finalNormals, targetHeight, paintColors, animData)
                }
                GlbProceduralStyle.WOODEN_GATE -> {
                    GlbProceduralArt.paintWoodenGate(rp.positions, finalNormals, targetHeight, paintColors, animData)
                }
                GlbProceduralStyle.ALPINE_GRASS -> {
                    GlbProceduralArt.rigGrassSway(rp.positions, targetHeight, animData)
                    GlbProceduralArt.paintAlpineGrass(rp.positions, finalNormals, targetHeight, paintColors, animData)
                }
                GlbProceduralStyle.GOLDEN_HORN -> {
                    GlbProceduralArt.paintGoldenHorn(rp.positions, finalNormals, paintColors, animData)
                }
                GlbProceduralStyle.NONE -> Unit
            }

            val indices = rp.indices
            if (indices != null && vertCount <= 65535) {
                val interleaved = packInterleaved(vertCount, rp.positions, finalNormals, uvs, colors, animData)
                val shortIndices = ShortArray(indices.size) { idx -> indices[idx].toShort() }
                cpuPrims.add(
                    GlbCpuPrimitive(
                        interleavedVertices = interleaved,
                        vertexCount = vertCount,
                        indices = shortIndices,
                        baseColorR = rp.baseColor[0],
                        baseColorG = rp.baseColor[1],
                        baseColorB = rp.baseColor[2],
                        baseColorA = rp.baseColor[3],
                        textureBytes = if (uvs != null) rp.texBytes else null
                    )
                )
            } else if (indices != null) {
                val expandedCount = indices.size
                val interleaved = FloatArray(expandedCount * FLOATS_PER_VERTEX)
                for (k in 0 until expandedCount) {
                    val vi = indices[k].coerceIn(0, vertCount - 1)
                    writeVertex(interleaved, k, vi, rp.positions, finalNormals, uvs, colors, animData)
                }
                cpuPrims.add(
                    GlbCpuPrimitive(
                        interleavedVertices = interleaved,
                        vertexCount = expandedCount,
                        indices = null,
                        baseColorR = rp.baseColor[0],
                        baseColorG = rp.baseColor[1],
                        baseColorB = rp.baseColor[2],
                        baseColorA = rp.baseColor[3],
                        textureBytes = if (uvs != null) rp.texBytes else null
                    )
                )
            } else {
                val interleaved = packInterleaved(vertCount, rp.positions, finalNormals, uvs, colors, animData)
                cpuPrims.add(
                    GlbCpuPrimitive(
                        interleavedVertices = interleaved,
                        vertexCount = vertCount,
                        indices = null,
                        baseColorR = rp.baseColor[0],
                        baseColorG = rp.baseColor[1],
                        baseColorB = rp.baseColor[2],
                        baseColorA = rp.baseColor[3],
                        textureBytes = if (uvs != null) rp.texBytes else null
                    )
                )
            }
        }

        return GlbCpuModel(cpuPrims, anyTex, anyProceduralArt)
    }

    private fun packInterleaved(
        vertCount: Int,
        positions: FloatArray,
        normals: FloatArray,
        uvs: FloatArray?,
        colors: FloatArray,
        animData: FloatArray
    ): FloatArray {
        val out = FloatArray(vertCount * FLOATS_PER_VERTEX)
        for (i in 0 until vertCount) {
            writeVertex(out, i, i, positions, normals, uvs, colors, animData)
        }
        return out
    }

    private fun writeVertex(
        out: FloatArray,
        dstIdx: Int,
        srcIdx: Int,
        positions: FloatArray,
        normals: FloatArray,
        uvs: FloatArray?,
        colors: FloatArray,
        animData: FloatArray
    ) {
        val vOff = dstIdx * FLOATS_PER_VERTEX
        val pOff = srcIdx * 3
        val aOff = srcIdx * 4
        out[vOff] = positions[pOff]
        out[vOff + 1] = positions[pOff + 1]
        out[vOff + 2] = positions[pOff + 2]
        out[vOff + 3] = normals[pOff]
        out[vOff + 4] = normals[pOff + 1]
        out[vOff + 5] = normals[pOff + 2]
        if (uvs != null && srcIdx * 2 + 1 < uvs.size) {
            out[vOff + 6] = uvs[srcIdx * 2]
            out[vOff + 7] = uvs[srcIdx * 2 + 1]
        }
        out[vOff + 8] = colors[pOff]
        out[vOff + 9] = colors[pOff + 1]
        out[vOff + 10] = colors[pOff + 2]
        out[vOff + 11] = animData[aOff]
        out[vOff + 12] = animData[aOff + 1]
        out[vOff + 13] = animData[aOff + 2]
        out[vOff + 14] = animData[aOff + 3]
    }

    /**
     * Assigns smooth skeletal animation zones & joint weights to shepherd.glb (normalized height = 2.85):
     * - Zone 1..4: 4 independent horse legs (FL, FR, RL, RR) swinging around real shoulder/hip pivots
     * - Zone 5: Flowing horse tail (z < -0.88) with graceful swish & speed trail
     * - Zone 6: Horse neck & head (z > +0.52) with rhythmic gallop nod & idle breathing
     * - Zone 7: Shepherd rider, crimson cloak, hat & crook (y > 1.54) with dynamic lean & cloak flutter
     */
    private fun rigShepherdAnimation(positions: FloatArray, animData: FloatArray) {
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
                // 1. Horse tail hanging behind the rump (z < -0.86)
                z < -0.86f && y < 1.62f -> {
                    zone = 5f
                    val distBack = ((-0.86f - z) / 0.56f).coerceIn(0f, 1f)
                    val distDown = ((1.48f - y) / 1.05f).coerceIn(0f, 1f)
                    weight = smoothstep(0f, 1f, maxOf(distBack, distDown * 0.85f))
                    detail = distDown
                }

                // 2. Four horse legs below hip/shoulder joints (y < 0.96, excluding tail)
                y < 0.96f -> {
                    val legFlex = smoothstep(0.96f, 0.22f, y)
                    val kneeFactor = smoothstep(0.58f, 0.08f, y)
                    if (z >= -0.10f) {
                        zone = if (x < 0f) 1f else 2f // Front-Left / Front-Right
                    } else {
                        zone = if (x < 0f) 3f else 4f // Rear-Left / Rear-Right
                    }
                    weight = legFlex
                    detail = kneeFactor
                }

                // 3. Horse neck & head jutting forward (+Z > 0.52)
                z > 0.52f && y > 1.05f -> {
                    zone = 6f
                    val reach = smoothstep(0.52f, 1.25f, z)
                    val lift = smoothstep(1.15f, 2.05f, y)
                    weight = (reach * 0.72f + lift * 0.28f).coerceIn(0f, 1f)
                    detail = smoothstep(0.85f, 1.40f, z)
                }

                // 4. Shepherd rider, crimson cloak, hat & crook above the saddle (y > 1.54)
                y > 1.54f && z <= 0.56f -> {
                    zone = 7f
                    weight = smoothstep(1.54f, 2.55f, y)
                    // Back/lower hem of the crimson cloak flutters gently with speed
                    val cloakHem = smoothstep(-0.12f, -0.52f, z) * smoothstep(2.25f, 1.62f, y)
                    detail = cloakHem
                }
            }

            animData[a] = zone
            animData[a + 1] = weight
            animData[a + 2] = detail
        }
    }

    /**
     * Hand-painted anatomical palette for shepherd.glb (normalized height = 2.85, +Z forward, +Y up):
     * Chestnut horse with dark hooves, snowy fetlocks, white forehead blaze, dark mane & tail,
     * leather saddle, vibrant alpine crimson cloak with golden embroidered collar & hem trim,
     * warm skin face, wide-brimmed felt hat with gleaming golden hatband, and carved oak/gold crook.
     */
    private fun paintShepherdAnatomy(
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
            val nz = normals[p + 2]

            // Subtle deterministic organic brush variation per vertex
            val grain = (sin(x * 19.7f + y * 23.1f + z * 17.3f) * 0.5f + 0.5f) * 0.06f - 0.03f

            var r: Float
            var g: Float
            var b: Float
            var matId = 1f // 1=horse coat, 2=wool cloak, 3=gold metal, 0=matte wood/leather/skin

            val isCrookZone = x < -0.24f && z > 0.14f && y > 1.38f && z < 0.58f
            val isRiderZone = y > 1.56f && z < 0.48f && !isCrookZone
            val isHorseHeadNeck = z > 0.48f && y > 1.05f

            when {
                // Wooden Shepherd's Crook on left side + gleaming golden curved hook at top
                isCrookZone -> {
                    if (y > 2.46f) {
                        r = 0.98f; g = 0.78f; b = 0.24f; matId = 3f // Burnished gold crook tip
                    } else {
                        r = 0.50f; g = 0.32f; b = 0.16f; matId = 0f // Carved oak staff
                    }
                }

                // Wide-brimmed Shepherd Hat with high-contrast Golden Hatband
                isRiderZone && y > 2.46f -> {
                    if (y in 2.60f..2.70f && z in -0.46f..0.18f && abs(x) < 0.30f) {
                        r = 0.98f; g = 0.78f; b = 0.24f; matId = 3f // Golden hatband
                    } else {
                        r = 0.25f; g = 0.16f; b = 0.11f; matId = 0f // Dark weathered felt hat
                    }
                }

                // Shepherd Head, Sunlit Face & Warm Brown Hair/Beard
                isRiderZone && y > 2.24f && abs(x) < 0.26f && z in -0.44f..0.24f -> {
                    val isFrontFace = z > -0.14f && nz > -0.15f
                    if (isFrontFace) {
                        // Subtle dark eyes/brows indentation for crisp face contrast
                        val isEyeBand = y in 2.36f..2.43f && abs(x) in 0.04f..0.12f && z > 0.02f
                        if (isEyeBand) {
                            r = 0.22f; g = 0.15f; b = 0.11f; matId = 0f
                        } else {
                            r = 0.94f; g = 0.77f; b = 0.61f; matId = 0f // Warm skin
                        }
                    } else {
                        r = 0.30f; g = 0.19f; b = 0.12f; matId = 0f // Brown hair under hat
                    }
                }

                // Shepherd Regal Crimson Alpine Cloak + Golden Collar & Hem Trim
                isRiderZone && y > 1.62f -> {
                    val isGoldTrim = (y in 2.15f..2.26f) || (y in 1.62f..1.70f)
                    if (isGoldTrim) {
                        r = 0.97f; g = 0.76f; b = 0.24f; matId = 3f // Embroidered golden trim
                    } else {
                        // Rich crimson with deeper shadow folds
                        val foldShade = (0.90f + ny * 0.10f).coerceIn(0.78f, 1.05f)
                        r = 0.86f * foldShade; g = 0.19f * foldShade; b = 0.16f * foldShade; matId = 2f
                    }
                }

                // Horse Head, Neck, Dark Mane, White Forehead Blaze & Velvet Muzzle
                isHorseHeadNeck -> {
                    val isBlaze = z > 0.96f && y > 1.68f && abs(x) < 0.085f && (nz > 0.25f || ny > 0.35f)
                    val isMuzzle = z > 1.24f && y < 1.90f
                    val isMane = z in 0.48f..0.94f && y > 1.72f && abs(x) < 0.12f && nz < 0.25f
                    val isBridle = (z in 1.10f..1.18f && y in 1.62f..1.94f) ||
                        (z in 0.84f..0.92f && y in 1.72f..2.05f && abs(x) > 0.10f)
                    when {
                        isBlaze -> {
                            r = 0.97f; g = 0.95f; b = 0.90f; matId = 1f // Crisp white forehead blaze
                        }
                        isMuzzle -> {
                            r = 0.24f; g = 0.15f; b = 0.11f; matId = 0f // Dark velvet nose
                        }
                        isMane -> {
                            r = 0.18f; g = 0.11f; b = 0.07f; matId = 0f // Espresso mane
                        }
                        isBridle -> {
                            r = 0.28f; g = 0.17f; b = 0.10f; matId = 0f // Leather bridle
                        }
                        else -> {
                            r = 0.66f; g = 0.32f; b = 0.15f; matId = 1f // Warm chestnut neck & head
                        }
                    }
                }

                // Flowing Espresso Horse Tail
                z < -0.88f && y < 1.60f -> {
                    r = 0.19f; g = 0.11f; b = 0.07f; matId = 0f
                }

                // Dark Hooves + Light Socks/Fetlocks
                y < 0.17f -> {
                    r = 0.16f; g = 0.12f; b = 0.09f; matId = 0f // Dark hooves
                }
                y < 0.30f -> {
                    r = 0.88f; g = 0.82f; b = 0.72f; matId = 1f // Cream fetlock socks
                }

                // Leather Saddle & Rider Boots along horse's mid-back
                y in 1.24f..1.66f && z in -0.52f..0.28f && (y > 1.44f || abs(x) > 0.33f) -> {
                    val isBuckle = y in 1.40f..1.48f && abs(x) > 0.36f && z in -0.18f..0.06f
                    if (isBuckle) {
                        r = 0.95f; g = 0.74f; b = 0.24f; matId = 3f // Brass stirrup/buckle
                    } else {
                        r = 0.30f; g = 0.18f; b = 0.10f; matId = 0f // Dark oiled saddle leather
                    }
                }

                // Warm Chestnut Horse Body & Legs (subtle lighter chest/belly sheen)
                else -> {
                    val bellyWarmth = smoothstep(1.30f, 0.80f, y) * (0.5f - ny * 0.5f).coerceIn(0f, 1f)
                    r = 0.66f + bellyWarmth * 0.08f
                    g = 0.31f + bellyWarmth * 0.06f
                    b = 0.14f + bellyWarmth * 0.04f
                    matId = 1f
                }
            }

            // Soft baked ambient occlusion under belly, inner legs, and beneath hat brim
            val underBellyAo = if (y in 0.72f..1.05f && ny < -0.25f) 0.78f else 1.0f
            val innerLegAo = if (y < 0.95f && abs(x) < 0.13f) 0.86f else 1.0f
            val brimShadowAo = if (isRiderZone && y in 2.38f..2.50f && ny < 0.1f) 0.84f else 1.0f
            val ao = underBellyAo * innerLegAo * brimShadowAo

            colors[p] = ((r + grain) * ao).coerceIn(0.05f, 1.0f)
            colors[p + 1] = ((g + grain * 0.8f) * ao).coerceIn(0.05f, 1.0f)
            colors[p + 2] = ((b + grain * 0.6f) * ao).coerceIn(0.05f, 1.0f)
            animData[a + 3] = matId
        }
    }

    /**
     * Hand-painted Alpine Granite + Olive Moss coloring for untextured stone.glb.
     */
    private fun paintAlpineStone(
        positions: FloatArray,
        normals: FloatArray,
        targetHeight: Float,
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

            val hRatio = (y / targetHeight.coerceAtLeast(0.1f)).coerceIn(0f, 1f)
            val patchNoise = sin(x * 3.8f + z * 2.9f) * cos(z * 4.1f - x * 2.3f)
            val fineGrain = (sin(x * 17.3f + y * 19.1f + z * 13.7f) * 0.5f + 0.5f) * 0.08f - 0.04f

            // Base warm limestone-granite gradient (darker grounded base, sunlit upper facets)
            val baseTone = 0.44f + hRatio * 0.22f + ny * 0.08f + fineGrain
            var r = baseTone * 1.03f
            var g = baseTone * 1.00f
            var b = baseTone * 0.94f

            // Organic olive-green alpine moss nestled on upward-facing top surfaces
            val mossFactor = smoothstep(0.55f, 0.82f, ny) * smoothstep(-0.15f, 0.45f, patchNoise) * smoothstep(0.30f, 0.72f, hRatio)
            if (mossFactor > 0.01f) {
                val mossR = 0.44f + fineGrain * 0.5f
                val mossG = 0.54f + fineGrain * 0.6f
                val mossB = 0.24f + fineGrain * 0.3f
                r = r + (mossR - r) * mossFactor
                g = g + (mossG - g) * mossFactor
                b = b + (mossB - b) * mossFactor
            }

            // Grounded contact darkening near base
            val baseAo = 0.78f + smoothstep(0.0f, 0.26f, hRatio) * 0.22f
            colors[p] = (r * baseAo).coerceIn(0.08f, 1.0f)
            colors[p + 1] = (g * baseAo).coerceIn(0.08f, 1.0f)
            colors[p + 2] = (b * baseAo).coerceIn(0.08f, 1.0f)
            animData[a + 3] = 4f // Alpine stone material ID
        }
    }

    /**
     * Assigns smooth skeletal animation zones & joint weights to dog.glb (normalized height = 1.15, +Z forward):
     * - Zone 1..4: 4 agile Border Collie legs (FL, FR, RL, RR) swinging around shoulder/hip pivots
     * - Zone 5: Fluffy wagging tail behind rump (z < -0.40)
     * - Zone 6: Alert head, neck & perky ears (y > 0.66, z > 0.08)
     */
    private fun rigDogAnimation(positions: FloatArray, animData: FloatArray) {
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
                // 1. Fluffy tail curving out behind the rump
                z < -0.40f && y > 0.16f -> {
                    zone = 5f
                    val distBack = ((-0.40f - z) / 0.17f).coerceIn(0f, 1f)
                    weight = smoothstep(0f, 1f, distBack)
                    detail = smoothstep(0.50f, 0.22f, y)
                }

                // 2. Four nimble legs below shoulder/hip joints (y < 0.48)
                y < 0.48f -> {
                    val legFlex = smoothstep(0.48f, 0.12f, y)
                    val pawLift = smoothstep(0.30f, 0.04f, y)
                    zone = if (z >= -0.04f) {
                        if (x < 0f) 1f else 2f // Front-Left / Front-Right
                    } else {
                        if (x < 0f) 3f else 4f // Rear-Left / Rear-Right
                    }
                    weight = legFlex
                    detail = pawLift
                }

                // 3. Alert neck, head & perky ears
                y > 0.66f && z > 0.08f -> {
                    zone = 6f
                    val lift = smoothstep(0.66f, 0.98f, y)
                    val reach = smoothstep(0.10f, 0.48f, z)
                    weight = maxOf(lift, reach * 0.85f) * smoothstep(0.06f, 0.22f, z)
                    detail = smoothstep(0.96f, 1.14f, y) // Ear tips perk & bounce
                }
            }

            animData[a] = zone
            animData[a + 1] = weight
            animData[a + 2] = detail
        }
    }

    /**
     * Hand-painted Border Collie coat for untextured dog.glb (normalized height = 1.15, +Z forward):
     * Glossy charcoal-black coat, crisp snowy-white chest ruff, belly, facial blaze, socks & tail tip,
     * warm caramel cheek/brow pips, vivid turquoise collar (matId = 7) with gleaming golden bell (matId = 3).
     */
    private fun paintDogAnatomy(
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

            val grain = (sin(x * 27.3f + y * 31.7f + z * 23.1f) * 0.5f + 0.5f) * 0.05f - 0.025f

            var r: Float
            var g: Float
            var b: Float
            var matId = 1f // 1=satin fur, 3=gold bell, 7=turquoise collar, 0=matte nose/pads

            // Slanted collar band sitting snugly around the Collie's neck
            val collarCenterY = 0.72f - (z - 0.22f) * 0.34f
            val isCollarBand = z in 0.12f..0.44f && y in (collarCenterY - 0.052f)..(collarCenterY + 0.048f)
            val isGoldenBell = abs(x) < 0.068f && z > 0.31f && y in (collarCenterY - 0.065f)..(collarCenterY + 0.035f)
            val isWetNose = z > 0.50f && y in 0.81f..0.95f && abs(x) < 0.075f
            val isEyes = y in 0.90f..0.99f && z in 0.35f..0.49f && abs(x) in 0.06f..0.15f && nz > 0.12f
            val isFacialBlaze = y in 0.78f..1.05f && z > 0.34f && abs(x) < 0.058f && (nz > 0.10f || ny > 0.35f)
            val isTanCheeks = y in 0.81f..0.92f && z in 0.22f..0.46f && abs(x) > 0.105f
            val isChestRuff = z > 0.14f && y in 0.35f..0.67f && (nz > 0.16f || abs(x) < 0.135f)
            val isWhiteBelly = y in 0.26f..0.48f && z in -0.28f..0.22f && ny < -0.18f && abs(x) < 0.14f
            val isWhiteSocks = y < 0.19f
            val isWhiteTailTip = z < -0.49f && y < 0.40f
            val isInnerEar = y > 1.00f && z > 0.30f && nz > 0.28f && abs(x) in 0.06f..0.17f

            when {
                isGoldenBell -> {
                    r = 0.99f; g = 0.80f; b = 0.22f; matId = 3f // Gleaming golden collar bell
                }
                isCollarBand -> {
                    r = 0.10f; g = 0.78f; b = 0.86f; matId = 7f // Vivid turquoise herding collar
                }
                isWetNose -> {
                    r = 0.11f; g = 0.10f; b = 0.12f; matId = 3f // Glossy wet nose
                }
                isEyes -> {
                    r = 0.10f; g = 0.08f; b = 0.07f; matId = 3f // Bright catchlight eyes
                }
                isInnerEar -> {
                    r = 0.78f; g = 0.56f; b = 0.50f; matId = 0f // Warm soft inner ear
                }
                isFacialBlaze || isChestRuff || isWhiteBelly || isWhiteTailTip -> {
                    r = 0.96f; g = 0.95f; b = 0.91f; matId = 1f // Crisp snowy Border Collie white
                }
                isWhiteSocks -> {
                    if (y < 0.035f) {
                        r = 0.24f; g = 0.21f; b = 0.20f; matId = 0f // Grounded dark paw pads
                    } else {
                        r = 0.94f; g = 0.92f; b = 0.87f; matId = 1f // Crisp white socks
                    }
                }
                isTanCheeks -> {
                    r = 0.78f; g = 0.50f; b = 0.25f; matId = 1f // Classic tri-color tan cheeks
                }
                else -> {
                    // Rich slate-black Border Collie coat (lifted slightly so sunlit facets read cleanly)
                    val backLift = smoothstep(0.45f, 0.85f, y) * 0.04f
                    r = 0.17f + backLift
                    g = 0.18f + backLift
                    b = 0.22f + backLift
                    matId = 1f
                }
            }

            val underBellyAo = if (y in 0.26f..0.48f && ny < -0.25f) 0.84f else 1.0f
            val innerLegAo = if (y < 0.45f && abs(x) < 0.07f) 0.88f else 1.0f
            val ao = underBellyAo * innerLegAo

            colors[p] = ((r + grain) * ao).coerceIn(0.06f, 1.0f)
            colors[p + 1] = ((g + grain * 0.85f) * ao).coerceIn(0.06f, 1.0f)
            colors[p + 2] = ((b + grain * 0.8f) * ao).coerceIn(0.06f, 1.0f)
            animData[a + 3] = matId
        }
    }

    /**
     * Assigns smooth skeletal animation zones & joint weights to wolf.glb (after yaw alignment to +Z, height = 1.28):
     * - Zone 1..4: 4 powerful loping wolf legs (FL, FR, RL, RR)
     * - Zone 5: Bushy streaming predator tail (z < -0.46)
     * - Zone 6: Prowling wolf head, neck ruff & ears (y > 0.72, z > 0.18)
     */
    private fun rigWolfAnimation(positions: FloatArray, animData: FloatArray) {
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
                // 1. Bushy tail extending behind rear haunches
                z < -0.46f && y > 0.18f -> {
                    zone = 5f
                    val distBack = ((-0.46f - z) / 0.29f).coerceIn(0f, 1f)
                    weight = smoothstep(0f, 1f, distBack)
                    detail = smoothstep(0.58f, 0.24f, y)
                }

                // 2. Four muscular legs below shoulder/hip pivots (y < 0.56)
                y < 0.56f -> {
                    val legFlex = smoothstep(0.56f, 0.14f, y)
                    val pawLift = smoothstep(0.35f, 0.05f, y)
                    zone = if (z >= -0.02f) {
                        if (x < 0f) 1f else 2f // Front-Left / Front-Right
                    } else {
                        if (x < 0f) 3f else 4f // Rear-Left / Rear-Right
                    }
                    weight = legFlex
                    detail = pawLift
                }

                // 3. Prowling neck, snarling snout & pointed ears
                y > 0.72f && z > 0.18f -> {
                    zone = 6f
                    val lift = smoothstep(0.72f, 1.12f, y)
                    val reach = smoothstep(0.22f, 0.68f, z)
                    weight = maxOf(lift * 0.85f, reach) * smoothstep(0.14f, 0.30f, z)
                    detail = smoothstep(0.54f, 0.75f, z) // Snout thrust forward on lunge
                }
            }

            animData[a] = zone
            animData[a + 1] = weight
            animData[a + 2] = detail
        }
    }

    /**
     * Hand-painted Alpine Timber Wolf palette for untextured wolf.glb (yaw-aligned to +Z, height = 1.28):
     * Cool slate-charcoal timber coat, darker spiky dorsal ridge & ear tips, frosty silver-ash cheek ruff,
     * chest mane & underbelly, dark sturdy paws, and piercing emissive glowing amber eyes (matId = 5).
     */
    private fun paintWolfAnatomy(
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

            val furStreak = (sin(x * 29.0f + y * 21.0f + z * 19.0f) * 0.5f + 0.5f) * 0.06f - 0.03f

            var r: Float
            var g: Float
            var b: Float
            var matId = 1f // 1=wolf fur, 5=emissive amber predator eyes, 0=matte nose/paws

            val isGlowingEyes = y in 0.96f..1.08f && z in 0.48f..0.67f &&
                abs(x - 0.02f) in 0.042f..0.155f && nz > 0.14f
            val isBlackNose = z > 0.67f && y in 0.85f..0.99f && abs(x - 0.02f) < 0.09f
            val isEarTips = y > 1.13f && z > 0.40f
            val isDarkDorsal = y > 0.68f && ny > 0.32f && abs(x) < 0.15f && z in -0.45f..0.52f
            val isDarkTailTip = z < -0.62f
            val isDarkPaws = y < 0.16f
            val isSilverRuff = (z in 0.18f..0.68f && y in 0.48f..0.91f &&
                (ny < 0.04f || (y < 0.75f && nz > 0.24f))) ||
                (y in 0.34f..0.58f && z in -0.36f..0.28f && ny < -0.16f)

            when {
                isGlowingEyes -> {
                    // Unlit emissive blazing amber wolf eyes — unmistakable predator cue even at dusk!
                    r = 1.00f; g = 0.74f; b = 0.10f; matId = 5f
                }
                isBlackNose -> {
                    r = 0.10f; g = 0.10f; b = 0.12f; matId = 0f
                }
                isEarTips || isDarkTailTip -> {
                    r = 0.18f; g = 0.19f; b = 0.23f; matId = 1f
                }
                isDarkPaws -> {
                    r = 0.22f; g = 0.23f; b = 0.27f; matId = 0f
                }
                isDarkDorsal -> {
                    // Darker timber wolf saddle & hackles along spine
                    r = 0.23f; g = 0.25f; b = 0.30f; matId = 1f
                }
                isSilverRuff -> {
                    // Frosty silver-ash cheek ruff, throat & underbelly
                    r = 0.74f; g = 0.76f; b = 0.80f; matId = 1f
                }
                else -> {
                    // Rich alpine timber-wolf slate-grey coat with subtle warm ochre flank undertone
                    val flankBlend = smoothstep(0.85f, 0.45f, y)
                    r = 0.37f + flankBlend * 0.07f
                    g = 0.40f + flankBlend * 0.06f
                    b = 0.45f + flankBlend * 0.04f
                    matId = 1f
                }
            }

            if (matId == 5f) {
                // Keep emissive eyes pure and crisp without AO darkening
                colors[p] = r; colors[p + 1] = g; colors[p + 2] = b
            } else {
                val underBellyAo = if (y in 0.30f..0.56f && ny < -0.25f) 0.82f else 1.0f
                val innerLegAo = if (y < 0.50f && abs(x) < 0.08f) 0.86f else 1.0f
                val ao = underBellyAo * innerLegAo
                colors[p] = ((r + furStreak) * ao).coerceIn(0.06f, 1.0f)
                colors[p + 1] = ((g + furStreak * 0.9f) * ao).coerceIn(0.06f, 1.0f)
                colors[p + 2] = ((b + furStreak * 0.85f) * ao).coerceIn(0.06f, 1.0f)
            }
            animData[a + 3] = matId
        }
    }

    /**
     * Assigns smooth wind-sway rigging to pine.glb so trunks remain firmly rooted while upper boughs sway gently.
     */
    private fun rigPineSway(positions: FloatArray, targetHeight: Float, animData: FloatArray) {
        val vertCount = positions.size / 3
        val hSafe = targetHeight.coerceAtLeast(0.5f)
        for (i in 0 until vertCount) {
            val p = i * 3
            val a = i * 4
            val x = positions[p]
            val y = positions[p + 1]
            val z = positions[p + 2]
            val hRatio = ((y - hSafe * 0.18f) / (hSafe * 0.82f)).coerceIn(0f, 1f)
            val swayWeight = hRatio * hRatio
            val radialTip = (sqrt(x * x + z * z) / (hSafe * 0.34f)).coerceIn(0f, 1f)
            animData[a] = 1f
            animData[a + 1] = swayWeight
            animData[a + 2] = radialTip
        }
    }

    /**
     * Hand-painted Alpine Spruce/Pine coloring for untextured pine.glb (normalized height = 4.10):
     * Warm furrowed reddish-brown bark trunk near center base, layered deep-spruce & sunlit emerald-moss boughs.
     */
    private fun paintAlpinePine(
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

            val rHoriz = sqrt(x * x + z * z)
            val hRatio = (y / hSafe).coerceIn(0f, 1f)
            val isTrunk = hRatio < 0.172f || (hRatio < 0.28f && rHoriz < hSafe * 0.084f)

            var r: Float
            var g: Float
            var b: Float
            val matId: Float

            if (isTrunk) {
                val barkGrain = sin(x * 24.0f + z * 24.0f) * 0.045f + sin(y * 15.0f) * 0.02f
                val rootAo = 0.72f + smoothstep(0.0f, 0.14f, hRatio) * 0.28f
                r = (0.42f + barkGrain) * rootAo
                g = (0.26f + barkGrain * 0.7f) * rootAo
                b = (0.14f + barkGrain * 0.4f) * rootAo
                matId = 0f
            } else {
                // Expected conical envelope radius at height y to highlight sunlit outer bough tips
                val crownH = ((hRatio - 0.16f) / 0.84f).coerceIn(0f, 1f)
                val maxR = hSafe * 0.34f * (1.0f - crownH * 0.86f).coerceAtLeast(0.08f)
                val outerTip = (rHoriz / maxR).coerceIn(0f, 1.15f)
                val sunLift = smoothstep(-0.25f, 0.75f, ny)
                val tierBand = sin(crownH * 19.0f) * 0.5f + 0.5f
                val needleNoise = (sin(x * 16.3f + y * 13.7f + z * 19.1f) * 0.5f + 0.5f) * 0.07f - 0.035f

                // Blend from deep spruce underside -> rich emerald body -> sunlit warm alpine tips
                val freshness = (crownH * 0.42f + outerTip * 0.32f + sunLift * 0.34f + tierBand * 0.10f).coerceIn(0f, 1f)
                val deepR = 0.09f; val deepG = 0.27f; val deepB = 0.15f
                val midR = 0.16f; val midG = 0.45f; val midB = 0.20f
                val tipR = 0.34f; val tipG = 0.64f; val tipB = 0.26f

                if (freshness < 0.55f) {
                    val t = freshness / 0.55f
                    r = deepR + (midR - deepR) * t + needleNoise * 0.6f
                    g = deepG + (midG - deepG) * t + needleNoise
                    b = deepB + (midB - deepB) * t + needleNoise * 0.4f
                } else {
                    val t = (freshness - 0.55f) / 0.45f
                    r = midR + (tipR - midR) * t + needleNoise * 0.7f
                    g = midG + (tipG - midG) * t + needleNoise
                    b = midB + (tipB - midB) * t + needleNoise * 0.5f
                }
                // Soft inner-canopy shadow darkening
                val canopyAo = 0.76f + (outerTip * 0.14f + sunLift * 0.14f).coerceIn(0f, 0.24f)
                r *= canopyAo
                g *= canopyAo
                b *= canopyAo
                matId = 6f // Alpine evergreen needle micro-shading
            }

            colors[p] = r.coerceIn(0.05f, 1.0f)
            colors[p + 1] = g.coerceIn(0.05f, 1.0f)
            colors[p + 2] = b.coerceIn(0.05f, 1.0f)
            animData[a + 3] = matId
        }
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge0 == edge1) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun uploadToGpu(cpuModel: GlbCpuModel): GlbGpuModel {
        val gpuPrims = mutableListOf<GlbGpuPrimitive>()
        for (p in cpuModel.primitives) {
            val vboIds = IntArray(if (p.indices != null) 2 else 1)
            GLES20.glGenBuffers(vboIds.size, vboIds, 0)

            val vertexVbo = vboIds[0]
            val vBuf = ByteBuffer.allocateDirect(p.interleavedVertices.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
            vBuf.put(p.interleavedVertices).position(0)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vertexVbo)
            GLES20.glBufferData(
                GLES20.GL_ARRAY_BUFFER,
                p.interleavedVertices.size * 4,
                vBuf,
                GLES20.GL_STATIC_DRAW
            )
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

            var indexVbo = 0
            var indexCount = 0
            if (p.indices != null) {
                indexVbo = vboIds[1]
                indexCount = p.indices.size
                val iBuf = ByteBuffer.allocateDirect(p.indices.size * 2)
                    .order(ByteOrder.nativeOrder())
                    .asShortBuffer()
                iBuf.put(p.indices).position(0)
                GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, indexVbo)
                GLES20.glBufferData(
                    GLES20.GL_ELEMENT_ARRAY_BUFFER,
                    p.indices.size * 2,
                    iBuf,
                    GLES20.GL_STATIC_DRAW
                )
                GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
            }

            val textureId = p.textureBytes?.let { uploadTexture(it) } ?: 0

            gpuPrims.add(
                GlbGpuPrimitive(
                    vertexVbo = vertexVbo,
                    indexVbo = indexVbo,
                    vertexCount = p.vertexCount,
                    indexCount = indexCount,
                    textureId = textureId,
                    baseColorR = p.baseColorR,
                    baseColorG = p.baseColorG,
                    baseColorB = p.baseColorB,
                    baseColorA = p.baseColorA
                )
            )
        }
        return GlbGpuModel(gpuPrims, cpuModel.hasAnyTexture, cpuModel.hasProceduralArt)
    }

    private fun uploadTexture(imageBytes: ByteArray): Int {
        val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size) ?: return 0
        val texIds = IntArray(1)
        GLES20.glGenTextures(1, texIds, 0)
        val texId = texIds[0]
        if (texId == 0) {
            bitmap.recycle()
            return 0
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        bitmap.recycle()
        return texId
    }

    private fun computeSmoothNormals(positions: FloatArray, indices: IntArray?): FloatArray {
        val normals = FloatArray(positions.size)
        val triCount = if (indices != null) indices.size / 3 else positions.size / 9
        val vertCount = positions.size / 3

        for (t in 0 until triCount) {
            val i0 = (indices?.get(t * 3) ?: (t * 3)).coerceIn(0, vertCount - 1)
            val i1 = (indices?.get(t * 3 + 1) ?: (t * 3 + 1)).coerceIn(0, vertCount - 1)
            val i2 = (indices?.get(t * 3 + 2) ?: (t * 3 + 2)).coerceIn(0, vertCount - 1)
            val p0 = i0 * 3
            val p1 = i1 * 3
            val p2 = i2 * 3

            val ux = positions[p1] - positions[p0]
            val uy = positions[p1 + 1] - positions[p0 + 1]
            val uz = positions[p1 + 2] - positions[p0 + 2]
            val vx = positions[p2] - positions[p0]
            val vy = positions[p2 + 1] - positions[p0 + 1]
            val vz = positions[p2 + 2] - positions[p0 + 2]

            val nx = uy * vz - uz * vy
            val ny = uz * vx - ux * vz
            val nz = ux * vy - uy * vx

            normals[p0] += nx; normals[p0 + 1] += ny; normals[p0 + 2] += nz
            normals[p1] += nx; normals[p1 + 1] += ny; normals[p1 + 2] += nz
            normals[p2] += nx; normals[p2 + 1] += ny; normals[p2 + 2] += nz
        }

        for (i in 0 until vertCount) {
            val o = i * 3
            val nx = normals[o]
            val ny = normals[o + 1]
            val nz = normals[o + 2]
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 1e-6f) {
                normals[o] = nx / len
                normals[o + 1] = ny / len
                normals[o + 2] = nz / len
            } else {
                normals[o] = 0f
                normals[o + 1] = 1f
                normals[o + 2] = 0f
            }
        }
        return normals
    }

    private fun buildNodeLocalMatrix(node: JsonObj): FloatArray {
        val matrixArr = node.arr("matrix")
        if (matrixArr != null && matrixArr.size == 16) {
            return FloatArray(16) { i -> matrixArr.floatAt(i, 0f) }
        }
        var m = mat4Identity()
        val t = node.arr("translation")
        if (t != null && t.size >= 3) {
            val tm = mat4Identity()
            tm[12] = t.floatAt(0, 0f)
            tm[13] = t.floatAt(1, 0f)
            tm[14] = t.floatAt(2, 0f)
            m = mat4Multiply(m, tm)
        }
        val r = node.arr("rotation")
        if (r != null && r.size >= 4) {
            m = mat4Multiply(
                m,
                quaternionToMatrix(
                    r.floatAt(0, 0f),
                    r.floatAt(1, 0f),
                    r.floatAt(2, 0f),
                    r.floatAt(3, 1f)
                )
            )
        }
        val s = node.arr("scale")
        if (s != null && s.size >= 3) {
            val sm = mat4Identity()
            sm[0] = s.floatAt(0, 1f)
            sm[5] = s.floatAt(1, 1f)
            sm[10] = s.floatAt(2, 1f)
            m = mat4Multiply(m, sm)
        }
        return m
    }

    private fun mat4Identity(): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        0f, 0f, 0f, 1f
    )

    private fun mat4RotateY(deg: Float): FloatArray {
        if (deg == 0f) return mat4Identity()
        val rad = deg * PI / 180.0
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        return floatArrayOf(
            c, 0f, -s, 0f,
            0f, 1f, 0f, 0f,
            s, 0f, c, 0f,
            0f, 0f, 0f, 1f
        )
    }

    private fun mat4Multiply(lhs: FloatArray, rhs: FloatArray): FloatArray {
        val out = FloatArray(16)
        for (col in 0 until 4) {
            val c4 = col * 4
            val r0 = rhs[c4]
            val r1 = rhs[c4 + 1]
            val r2 = rhs[c4 + 2]
            val r3 = rhs[c4 + 3]
            for (row in 0 until 4) {
                out[c4 + row] =
                    lhs[row] * r0 +
                    lhs[4 + row] * r1 +
                    lhs[8 + row] * r2 +
                    lhs[12 + row] * r3
            }
        }
        return out
    }

    private fun mat4Transform(m: FloatArray, x: Float, y: Float, z: Float, w: Float, out: FloatArray) {
        out[0] = m[0] * x + m[4] * y + m[8] * z + m[12] * w
        out[1] = m[1] * x + m[5] * y + m[9] * z + m[13] * w
        out[2] = m[2] * x + m[6] * y + m[10] * z + m[14] * w
    }

    private fun quaternionToMatrix(x: Float, y: Float, z: Float, w: Float): FloatArray {
        val xx = x * x; val yy = y * y; val zz = z * z
        val xy = x * y; val xz = x * z; val yz = y * z
        val wx = w * x; val wy = w * y; val wz = w * z
        return floatArrayOf(
            1f - 2f * (yy + zz), 2f * (xy + wz), 2f * (xz - wy), 0f,
            2f * (xy - wz), 1f - 2f * (xx + zz), 2f * (yz + wx), 0f,
            2f * (xz + wy), 2f * (yz - wx), 1f - 2f * (xx + yy), 0f,
            0f, 0f, 0f, 1f
        )
    }

    private fun readFloatAccessor(
        accessors: JsonArr,
        bufferViews: JsonArr,
        binBuf: ByteBuffer,
        accessorIdx: Int,
        components: Int
    ): FloatArray? {
        val acc = accessors.objAt(accessorIdx) ?: return null
        if (acc.int("componentType", 0) != COMP_FLOAT) return null
        val bvIdx = acc.int("bufferView", -1)
        if (bvIdx < 0) return null
        val bv = bufferViews.objAt(bvIdx) ?: return null
        val count = acc.int("count", 0)
        if (count <= 0) return null

        val baseOffset = bv.int("byteOffset", 0) + acc.int("byteOffset", 0)
        val stride = bv.int("byteStride", 0).let { if (it > 0) it else components * 4 }
        val out = FloatArray(count * components)
        val limit = binBuf.capacity()

        for (i in 0 until count) {
            val pos = baseOffset + i * stride
            if (pos + components * 4 > limit) break
            for (c in 0 until components) {
                out[i * components + c] = binBuf.getFloat(pos + c * 4)
            }
        }
        return out
    }

    private fun readIndexAccessor(
        accessors: JsonArr,
        bufferViews: JsonArr,
        binBuf: ByteBuffer,
        accessorIdx: Int
    ): IntArray? {
        val acc = accessors.objAt(accessorIdx) ?: return null
        val compType = acc.int("componentType", 0)
        val bvIdx = acc.int("bufferView", -1)
        if (bvIdx < 0) return null
        val bv = bufferViews.objAt(bvIdx) ?: return null
        val count = acc.int("count", 0)
        if (count <= 0) return null

        val elemBytes = when (compType) {
            COMP_UNSIGNED_BYTE -> 1
            COMP_UNSIGNED_SHORT -> 2
            COMP_UNSIGNED_INT -> 4
            else -> return null
        }
        val baseOffset = bv.int("byteOffset", 0) + acc.int("byteOffset", 0)
        val stride = bv.int("byteStride", 0).let { if (it > 0) it else elemBytes }
        val out = IntArray(count)
        val limit = binBuf.capacity()

        for (i in 0 until count) {
            val pos = baseOffset + i * stride
            if (pos + elemBytes > limit) break
            out[i] = when (compType) {
                COMP_UNSIGNED_BYTE -> binBuf.get(pos).toInt() and 0xFF
                COMP_UNSIGNED_SHORT -> binBuf.getShort(pos).toInt() and 0xFFFF
                COMP_UNSIGNED_INT -> binBuf.getInt(pos)
                else -> 0
            }
        }
        return out
    }

    private fun readBufferViewBytes(
        bufferViews: JsonArr,
        fullGlbBytes: ByteArray,
        binOffset: Int,
        bvIdx: Int
    ): ByteArray? {
        val bv = bufferViews.objAt(bvIdx) ?: return null
        val off = binOffset + bv.int("byteOffset", 0)
        val len = bv.int("byteLength", 0)
        if (len <= 0 || off < 0 || off + len > fullGlbBytes.size) return null
        return fullGlbBytes.copyOfRange(off, off + len)
    }

    private class JsonObj(private val map: Map<String, Any?>) {
        fun obj(key: String): JsonObj? = map[key] as? JsonObj
        fun arr(key: String): JsonArr? = map[key] as? JsonArr
        fun int(key: String, default: Int): Int = (map[key] as? Number)?.toInt() ?: default
    }

    private class JsonArr(private val list: List<Any?>) {
        val size: Int get() = list.size
        val indices: IntRange get() = list.indices
        fun isNotEmpty(): Boolean = list.isNotEmpty()
        fun objAt(i: Int): JsonObj? = list.getOrNull(i) as? JsonObj
        fun intAt(i: Int, default: Int = 0): Int = (list.getOrNull(i) as? Number)?.toInt() ?: default
        fun floatAt(i: Int, default: Float = 0f): Float = (list.getOrNull(i) as? Number)?.toFloat() ?: default
    }

    private object MiniJson {
        fun parseObject(src: String): JsonObj? = runCatching {
            Parser(src).parseValue() as? JsonObj
        }.getOrNull()

        private class Parser(private val s: String) {
            private var i = 0
            private val n = s.length

            private fun skipWs() {
                while (i < n && (s[i] == ' ' || s[i] == '\n' || s[i] == '\r' || s[i] == '\t' || s[i] == '\u0000')) i++
            }

            fun parseValue(): Any? {
                skipWs()
                if (i >= n) return null
                return when (s[i]) {
                    '{' -> parseObj()
                    '[' -> parseArr()
                    '"' -> parseStr()
                    't' -> { i += 4; true }
                    'f' -> { i += 5; false }
                    'n' -> { i += 4; null }
                    else -> parseNum()
                }
            }

            private fun parseObj(): JsonObj {
                i++
                val map = LinkedHashMap<String, Any?>()
                skipWs()
                if (i < n && s[i] == '}') { i++; return JsonObj(map) }
                while (i < n) {
                    skipWs()
                    val key = parseStr()
                    skipWs()
                    if (i < n && s[i] == ':') i++
                    map[key] = parseValue()
                    skipWs()
                    if (i < n && s[i] == ',') { i++; continue }
                    if (i < n && s[i] == '}') { i++; break }
                    break
                }
                return JsonObj(map)
            }

            private fun parseArr(): JsonArr {
                i++
                val list = ArrayList<Any?>()
                skipWs()
                if (i < n && s[i] == ']') { i++; return JsonArr(list) }
                while (i < n) {
                    list.add(parseValue())
                    skipWs()
                    if (i < n && s[i] == ',') { i++; continue }
                    if (i < n && s[i] == ']') { i++; break }
                    break
                }
                return JsonArr(list)
            }

            private fun parseStr(): String {
                i++
                val sb = StringBuilder()
                while (i < n) {
                    val c = s[i++]
                    if (c == '"') break
                    if (c == '\\' && i < n) {
                        when (val esc = s[i++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> if (i + 4 <= n) {
                                sb.append(s.substring(i, i + 4).toInt(16).toChar())
                                i += 4
                            }
                            else -> sb.append(esc)
                        }
                    } else {
                        sb.append(c)
                    }
                }
                return sb.toString()
            }

            private fun parseNum(): Number {
                val start = i
                if (i < n && s[i] == '-') i++
                while (i < n && s[i] in '0'..'9') i++
                var isFloat = false
                if (i < n && s[i] == '.') {
                    isFloat = true; i++
                    while (i < n && s[i] in '0'..'9') i++
                }
                if (i < n && (s[i] == 'e' || s[i] == 'E')) {
                    isFloat = true; i++
                    if (i < n && (s[i] == '+' || s[i] == '-')) i++
                    while (i < n && s[i] in '0'..'9') i++
                }
                val token = s.substring(start, i)
                return if (isFloat) token.toDouble() else token.toLong()
            }
        }
    }
}
