package com.example

import com.example.game.gl.GlbCpuPrimitive
import com.example.game.gl.GlbModelLoader
import com.example.game.gl.GlbProceduralStyle
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

class GlbModelLoaderTest {

    private fun resolveAsset(name: String): File =
        File("src/main/assets/models/$name").let {
            if (it.exists()) it else File("app/src/main/assets/models/$name")
        }

    private fun assertValidEmbedded512Png(name: String, prim: GlbCpuPrimitive) {
        val png = prim.textureBytes
        assertNotNull("$name must contain embedded PNG texture bytes", png)
        png!!
        assertTrue("$name embedded PNG is unexpectedly small (${png.size} bytes)", png.size > 4096)

        val pngSig = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
        )
        assertArrayEquals("$name textureBytes must start with PNG magic signature", pngSig, png.copyOfRange(0, 8))

        val ihdr = ByteBuffer.wrap(png, 16, 8).order(ByteOrder.BIG_ENDIAN)
        val width = ihdr.int
        val height = ihdr.int
        assertTrue(
            "$name embedded PNG must be square power-of-two >= 512 (got ${width}x${height})",
            width >= 512 && width == height && (width and (width - 1)) == 0
        )

        // Verify standalone editable PNG copy matches embedded PNG identically
        val stem = name.removeSuffix(".glb")
        val standalonePng = resolveAsset("textures/$stem.png")
        assertTrue("Expected standalone editable PNG at ${standalonePng.absolutePath}", standalonePng.exists())
        assertArrayEquals(
            "Standalone textures/$stem.png should match PNG embedded in $name",
            standalonePng.readBytes(),
            png
        )
    }

    private fun assertValidUvsAndWhiteVertexColors(name: String, prim: GlbCpuPrimitive) {
        var minU = Float.POSITIVE_INFINITY
        var maxU = Float.NEGATIVE_INFINITY
        var minV = Float.POSITIVE_INFINITY
        var maxV = Float.NEGATIVE_INFINITY
        val stride = GlbModelLoader.FLOATS_PER_VERTEX
        for (i in 0 until prim.vertexCount) {
            val o = i * stride
            val u = prim.interleavedVertices[o + 6]
            val v = prim.interleavedVertices[o + 7]
            val r = prim.interleavedVertices[o + 8]
            val g = prim.interleavedVertices[o + 9]
            val b = prim.interleavedVertices[o + 10]
            assertTrue("$name UV ($u, $v) out of [0, 1]", u in 0f..1f && v in 0f..1f)
            assertEquals("$name textured vertex R should stay 1.0", 1f, r, 0.001f)
            assertEquals("$name textured vertex G should stay 1.0", 1f, g, 0.001f)
            assertEquals("$name textured vertex B should stay 1.0", 1f, b, 0.001f)
            if (u < minU) minU = u; if (u > maxU) maxU = u
            if (v < minV) minV = v; if (v > maxV) maxV = v
        }
        assertTrue("$name UV U-span should cover atlas (${maxU - minU})", maxU - minU > 0.5f)
        assertTrue("$name UV V-span should cover atlas (${maxV - minV})", maxV - minV > 0.5f)
    }

    @Test
    fun parsesUploadedShepherdGlbWithEmbeddedPngUvAndAnimationRig() {
        val file = resolveAsset("shepherd.glb")
        assertTrue("Expected shepherd.glb asset to exist at ${file.absolutePath}", file.exists())

        val model = GlbModelLoader.parseGlbBytes(
            bytes = file.readBytes(),
            targetHeight = 2.85f,
            proceduralStyle = GlbProceduralStyle.SHEPHERD
        )
        assertNotNull("shepherd.glb should parse cleanly", model)
        model!!
        assertTrue("shepherd.glb should have an embedded PNG texture", model.hasAnyTexture)
        assertFalse("shepherd.glb should use embedded PNG instead of procedural vertex RGB", model.hasProceduralArt)

        assertEquals(1, model.primitives.size)
        val prim = model.primitives.first()
        assertTrue("shepherd.glb should have UV-unwrapped vertices", prim.vertexCount >= 2476)
        assertNotNull(prim.indices)
        assertTrue(
            "shepherd.glb should have valid retopologized triangle indices (got ${prim.indices!!.size})",
            prim.indices!!.size in 15000..45000 && prim.indices!!.size % 3 == 0
        )
        assertEquals(prim.vertexCount * GlbModelLoader.FLOATS_PER_VERTEX, prim.interleavedVertices.size)

        assertValidEmbedded512Png("shepherd.glb", prim)
        assertValidUvsAndWhiteVertexColors("shepherd.glb", prim)

        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        val zonesPresent = mutableSetOf<Int>()

        for (i in 0 until prim.vertexCount) {
            val o = i * GlbModelLoader.FLOATS_PER_VERTEX
            val x = prim.interleavedVertices[o]
            val y = prim.interleavedVertices[o + 1]
            val z = prim.interleavedVertices[o + 2]
            val nx = prim.interleavedVertices[o + 3]
            val ny = prim.interleavedVertices[o + 4]
            val nz = prim.interleavedVertices[o + 5]
            val zoneId = prim.interleavedVertices[o + 11].toInt()
            val animWeight = prim.interleavedVertices[o + 12]

            if (x < minX) minX = x; if (x > maxX) maxX = x
            if (y < minY) minY = y; if (y > maxY) maxY = y
            if (z < minZ) minZ = z; if (z > maxZ) maxZ = z

            val nLen = sqrt(nx * nx + ny * ny + nz * nz)
            assertTrue("Normal $i must be unit length, got $nLen", abs(nLen - 1f) < 0.02f)

            if (animWeight > 0.05f) {
                zonesPresent.add(zoneId)
            }
        }

        assertEquals(0f, minY, 0.01f)
        assertEquals(2.85f, maxY, 0.01f)
        assertEquals(0f, (minX + maxX) * 0.5f, 0.01f)
        assertEquals(0f, (minZ + maxZ) * 0.5f, 0.01f)

        // Verify all 7 skeletal zones are rigged (4 legs + tail + neck/head + rider/cloak)
        for (zone in 1..7) {
            assertTrue("Expected animation zone $zone to be rigged on shepherd.glb", zone in zonesPresent)
        }
    }

    @Test
    fun parsesUploadedStoneGlbWithEmbeddedPngAndValidUvs() {
        val file = resolveAsset("stone.glb")
        assertTrue("Expected stone.glb asset to exist at ${file.absolutePath}", file.exists())

        val model = GlbModelLoader.parseGlbBytes(
            bytes = file.readBytes(),
            targetHeight = 1.65f,
            proceduralStyle = GlbProceduralStyle.ALPINE_STONE
        )
        assertNotNull("stone.glb should parse cleanly", model)
        model!!
        assertTrue("stone.glb should have an embedded PNG texture", model.hasAnyTexture)

        val prim = model.primitives.first()
        assertTrue("stone.glb should have vertices", prim.vertexCount > 100)
        assertEquals(prim.vertexCount * GlbModelLoader.FLOATS_PER_VERTEX, prim.interleavedVertices.size)
        assertValidEmbedded512Png("stone.glb", prim)
        assertValidUvsAndWhiteVertexColors("stone.glb", prim)
    }

    @Test
    fun parsesUploadedDogGlbWithEmbeddedPngCollarMatIdAndAnimationRig() {
        val file = resolveAsset("dog.glb")
        assertTrue("Expected dog.glb asset to exist at ${file.absolutePath}", file.exists())

        val model = GlbModelLoader.parseGlbBytes(
            bytes = file.readBytes(),
            targetHeight = 1.15f,
            proceduralStyle = GlbProceduralStyle.BORDER_COLLIE
        )
        assertNotNull("dog.glb should parse cleanly", model)
        model!!
        assertTrue("dog.glb should have embedded PNG texture", model.hasAnyTexture)

        val prim = model.primitives.first()
        assertValidEmbedded512Png("dog.glb", prim)
        assertValidUvsAndWhiteVertexColors("dog.glb", prim)

        val zonesPresent = mutableSetOf<Int>()
        var collarVerts = 0

        for (i in 0 until prim.vertexCount) {
            val o = i * GlbModelLoader.FLOATS_PER_VERTEX
            val zoneId = prim.interleavedVertices[o + 11].toInt()
            val animWeight = prim.interleavedVertices[o + 12]
            val matId = prim.interleavedVertices[o + 14].toInt()

            if (animWeight > 0.05f) zonesPresent.add(zoneId)
            if (matId == 7) collarVerts++
        }

        assertTrue("Expected turquoise Border Collie collar specular matId=7", collarVerts > 10)
        for (zone in 1..6) {
            assertTrue("Expected dog animation zone $zone to be rigged", zone in zonesPresent)
        }
    }

    @Test
    fun parsesUploadedWolfGlbAlignedForwardWithEmbeddedPngEmissiveEyesAndAnimationRig() {
        val file = resolveAsset("wolf.glb")
        assertTrue("Expected wolf.glb asset to exist at ${file.absolutePath}", file.exists())

        val model = GlbModelLoader.parseGlbBytes(
            bytes = file.readBytes(),
            targetHeight = 1.28f,
            yawOffsetDeg = 29f,
            proceduralStyle = GlbProceduralStyle.ALPINE_WOLF
        )
        assertNotNull("wolf.glb should parse cleanly", model)
        model!!
        assertTrue("wolf.glb should have embedded PNG texture", model.hasAnyTexture)

        val prim = model.primitives.first()
        assertValidEmbedded512Png("wolf.glb", prim)
        assertValidUvsAndWhiteVertexColors("wolf.glb", prim)

        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        val zonesPresent = mutableSetOf<Int>()
        var emissiveEyeVerts = 0

        for (i in 0 until prim.vertexCount) {
            val o = i * GlbModelLoader.FLOATS_PER_VERTEX
            val x = prim.interleavedVertices[o]
            val z = prim.interleavedVertices[o + 2]
            val zoneId = prim.interleavedVertices[o + 11].toInt()
            val animWeight = prim.interleavedVertices[o + 12]
            val matId = prim.interleavedVertices[o + 14].toInt()

            if (x < minX) minX = x; if (x > maxX) maxX = x
            if (z < minZ) minZ = z; if (z > maxZ) maxZ = z
            if (animWeight > 0.05f) zonesPresent.add(zoneId)
            if (matId == 5) emissiveEyeVerts++
        }

        val xSpan = maxX - minX
        val zSpan = maxZ - minZ
        assertTrue("Aligned wolf should be much longer along +Z ($zSpan) than wide along X ($xSpan)", zSpan > xSpan * 2.0f)
        assertTrue("Expected glowing amber wolf eyes (matId=5)", emissiveEyeVerts >= 2)
        for (zone in 1..6) {
            assertTrue("Expected wolf animation zone $zone to be rigged", zone in zonesPresent)
        }
    }

    @Test
    fun parsesUploadedPineGlbWithEmbeddedPngAndWindSwayRig() {
        val file = resolveAsset("pine.glb")
        assertTrue("Expected pine.glb asset to exist at ${file.absolutePath}", file.exists())

        val model = GlbModelLoader.parseGlbBytes(
            bytes = file.readBytes(),
            targetHeight = 4.10f,
            proceduralStyle = GlbProceduralStyle.ALPINE_PINE
        )
        assertNotNull("pine.glb should parse cleanly", model)
        model!!
        assertTrue("pine.glb should have embedded PNG texture", model.hasAnyTexture)

        val prim = model.primitives.first()
        assertValidEmbedded512Png("pine.glb", prim)
        assertValidUvsAndWhiteVertexColors("pine.glb", prim)

        var foliageVerts = 0
        var swayingVerts = 0

        for (i in 0 until prim.vertexCount) {
            val o = i * GlbModelLoader.FLOATS_PER_VERTEX
            val animWeight = prim.interleavedVertices[o + 12]
            val matId = prim.interleavedVertices[o + 14].toInt()

            if (matId == 6) foliageVerts++
            if (animWeight > 0.10f) swayingVerts++
        }

        assertTrue("Expected evergreen foliage matId=6 vertices", foliageVerts > 1500)
        assertTrue("Expected upper boughs rigged for gentle wind sway", swayingVerts > 500)
    }

    @Test
    fun terrainReliefIsGentleAndFlattenedInsidePens() {
        val pen = com.example.game.model.PenZone(
            id = 0,
            centerX = 10f,
            centerZ = 0f,
            halfWidth = 4.5f,
            halfDepth = 4.5f,
            gateSide = com.example.game.model.GateSide.WEST,
            gateHalfWidth = 2.0f,
            capacity = 8
        )
        val pens = listOf(pen)

        // Inside pen & right at gate must stay completely flat (0.0f) so wooden fences never float
        assertEquals(0f, com.example.game.gl.GameMeshLibrary.sampleTerrainHeight(10f, 0f, 18f, 12f, pens), 0.001f)
        val gate = pen.gateCenter()
        assertEquals(0f, com.example.game.gl.GameMeshLibrary.sampleTerrainHeight(gate.x, gate.z, 18f, 12f, pens), 0.001f)

        // Across open meadow, terrain should have subtle, minimal relief (non-flat, bounded within ~ +/-0.65f)
        var minH = Float.POSITIVE_INFINITY
        var maxH = Float.NEGATIVE_INFINITY
        for (ix in -15..4) {
            for (iz in -10..10) {
                val h = com.example.game.gl.GameMeshLibrary.sampleTerrainHeight(ix.toFloat(), iz.toFloat(), 18f, 12f, pens)
                if (h < minH) minH = h
                if (h > maxH) maxH = h
            }
        }
        val reliefSpan = maxH - minH
        assertTrue("Expected subtle non-zero relief across open meadow, got span=$reliefSpan", reliefSpan in 0.35f..1.25f)
    }

    @Test
    fun parsesUploadedSheepGlbWithEmbeddedPngSingleTailAndAnimationRig() {
        val file = resolveAsset("sheep.glb")
        assertTrue("Expected sheep.glb asset to exist", file.exists())

        val model = GlbModelLoader.parseGlbBytes(
            bytes = file.readBytes(),
            targetHeight = 1.08f,
            proceduralStyle = GlbProceduralStyle.ALPINE_SHEEP
        )
        assertNotNull("sheep.glb should parse cleanly", model)
        model!!
        assertTrue("sheep.glb should have embedded PNG texture", model.hasAnyTexture)

        val prim = model.primitives.first()
        assertValidEmbedded512Png("sheep.glb", prim)
        assertValidUvsAndWhiteVertexColors("sheep.glb", prim)

        val zonesPresent = mutableSetOf<Int>()
        var minZ = Float.POSITIVE_INFINITY
        var tailTipX = 0f

        for (i in 0 until prim.vertexCount) {
            val o = i * GlbModelLoader.FLOATS_PER_VERTEX
            val x = prim.interleavedVertices[o]
            val z = prim.interleavedVertices[o + 2]
            val zoneId = prim.interleavedVertices[o + 11].toInt()
            val animWeight = prim.interleavedVertices[o + 12]

            if (z < minZ) {
                minZ = z
                tailTipX = x
            }
            if (animWeight > 0.05f) zonesPresent.add(zoneId)
        }

        // Verify the twin side-protrusion double-tail artifact is baked cleanly into sheep.glb: peak near X = 0
        assertTrue("Expected single centered sheep tail peak near X=0, got tailTipX=$tailTipX", abs(tailTipX) < 0.09f)
        for (zone in 1..5) {
            assertTrue("Expected sheep animation zone $zone to be rigged", zone in zonesPresent)
        }
    }

    @Test
    fun parsesUploadedFenceGateGrassAndHornGlbsWithEmbeddedPngTextures() {
        val cases = listOf(
            Triple("fence.glb", 1.20f, GlbProceduralStyle.WOODEN_FENCE),
            Triple("gate.glb", 2.55f, GlbProceduralStyle.WOODEN_GATE),
            Triple("grass.glb", 0.56f, GlbProceduralStyle.ALPINE_GRASS),
            Triple("horn.glb", 0.92f, GlbProceduralStyle.GOLDEN_HORN)
        )
        for ((name, h, style) in cases) {
            val file = resolveAsset(name)
            assertTrue("Expected $name to exist", file.exists())
            val model = GlbModelLoader.parseGlbBytes(file.readBytes(), targetHeight = h, proceduralStyle = style)
            assertNotNull("$name should parse cleanly", model)
            model!!
            assertTrue("$name should have embedded PNG texture", model.hasAnyTexture)
            val prim = model.primitives.first()
            assertValidEmbedded512Png(name, prim)
            assertValidUvsAndWhiteVertexColors(name, prim)
        }
    }

    @Test
    fun allTenGlbModelsHaveEmbeddedPngUvsZeroSpikesAndValidNormals() {
        val allModels = listOf(
            "dog.glb" to 1.15f,
            "fence.glb" to 1.20f,
            "gate.glb" to 2.55f,
            "grass.glb" to 0.56f,
            "horn.glb" to 0.92f,
            "pine.glb" to 4.10f,
            "sheep.glb" to 1.08f,
            "shepherd.glb" to 2.85f,
            "stone.glb" to 1.42f,
            "wolf.glb" to 1.28f
        )
        for ((name, targetH) in allModels) {
            val file = resolveAsset(name)
            assertTrue("Missing $name", file.exists())
            val model = GlbModelLoader.parseGlbBytes(file.readBytes(), targetHeight = targetH)
            assertNotNull("Failed to parse $name", model)
            assertTrue("$name must expose embedded PNG texture", model!!.hasAnyTexture)
            val prim = model.primitives.first()
            assertValidEmbedded512Png(name, prim)
            assertValidUvsAndWhiteVertexColors(name, prim)

            val indices = prim.indices
            assertNotNull("$name should have index buffer", indices)
            val v = prim.interleavedVertices
            val stride = GlbModelLoader.FLOATS_PER_VERTEX
            for (i in 0 until prim.vertexCount) {
                val o = i * stride
                val nLen = sqrt(v[o + 3] * v[o + 3] + v[o + 4] * v[o + 4] + v[o + 5] * v[o + 5])
                assertTrue("$name normal $i not unit length ($nLen)", abs(nLen - 1f) < 0.02f)
            }
            for (t in 0 until indices!!.size step 3) {
                val a = indices[t].toInt() and 0xFFFF
                val b = indices[t + 1].toInt() and 0xFFFF
                val c = indices[t + 2].toInt() and 0xFFFF
                assertTrue("$name index out of range", a < prim.vertexCount && b < prim.vertexCount && c < prim.vertexCount)
                fun dist(i: Int, j: Int): Float {
                    val dx = v[i * stride] - v[j * stride]
                    val dy = v[i * stride + 1] - v[j * stride + 1]
                    val dz = v[i * stride + 2] - v[j * stride + 2]
                    return sqrt(dx * dx + dy * dy + dz * dz)
                }
                val maxEdge = maxOf(dist(a, b), dist(b, c), dist(c, a))
                if (a == 0 || b == 0 || c == 0) {
                    assertTrue(
                        "$name has a stray vertex-0 spike triangle (maxEdge=$maxEdge, targetH=$targetH)",
                        maxEdge <= targetH * 0.25f
                    )
                }
            }
        }
    }
}
