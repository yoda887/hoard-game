package com.example.game.engine

import com.example.game.model.SheepEntity
import kotlin.math.floor

/**
 * Zero-allocation flat-array Spatial Hash Grid for O(N) flock neighbor lookups.
 *
 * Replaces O(N^2) pairwise loops and avoids per-frame list/iterator churn:
 * every active (unpenned, non-lost) sheep is inserted into a bucketed cell array
 * keyed by integer grid coordinates, and neighbor queries write matching indices
 * directly into a caller-owned reusable [IntArray].
 */
class FlockSpatialHashGrid(
    val cellSize: Float = 3.5f,
    maxEntities: Int = 256,
    tableSizePowerOfTwo: Int = 256
) {
    private val invCellSize = 1f / cellSize
    private val tableSize = tableSizePowerOfTwo.coerceAtLeast(64)
    private val tableMask = tableSize - 1

    private val bucketHead = IntArray(tableSize) { -1 }
    private val entryNext = IntArray(maxEntities) { -1 }
    private val entryCellX = IntArray(maxEntities)
    private val entryCellZ = IntArray(maxEntities)
    private val entryPosX = FloatArray(maxEntities)
    private val entryPosZ = FloatArray(maxEntities)
    private val entrySheepIndex = IntArray(maxEntities)

    var activeCount: Int = 0
        private set

    fun clear() {
        bucketHead.fill(-1)
        activeCount = 0
    }

    /**
     * Rebuilds the spatial index using ONLY active (unpenned and non-lost) sheep.
     * Penned sheep are excluded so they never burden active herding/panic queries.
     */
    fun rebuildActive(sheep: List<SheepEntity>) {
        clear()
        val limit = minOf(sheep.size, entrySheepIndex.size)
        for (i in 0 until limit) {
            val s = sheep[i]
            if (s.isPenned || s.isLost) continue
            val slot = activeCount++
            val cx = cellCoord(s.x)
            val cz = cellCoord(s.z)
            val bucket = hashCell(cx, cz)

            entrySheepIndex[slot] = i
            entryCellX[slot] = cx
            entryCellZ[slot] = cz
            entryPosX[slot] = s.x
            entryPosZ[slot] = s.z
            entryNext[slot] = bucketHead[bucket]
            bucketHead[bucket] = slot
        }
    }

    /**
     * Queries all active sheep indices within [radius] of ([x], [z]), writing indices into [outIndices].
     * Returns the number of matching sheep written. Allocates zero heap objects.
     */
    fun queryRadius(
        x: Float,
        z: Float,
        radius: Float,
        outIndices: IntArray,
        excludeIndex: Int = -1
    ): Int {
        val rSq = radius * radius
        val minCx = cellCoord(x - radius)
        val maxCx = cellCoord(x + radius)
        val minCz = cellCoord(z - radius)
        val maxCz = cellCoord(z + radius)
        val maxOut = outIndices.size
        var found = 0

        for (cz in minCz..maxCz) {
            for (cx in minCx..maxCx) {
                var slot = bucketHead[hashCell(cx, cz)]
                while (slot != -1) {
                    if (entryCellX[slot] == cx && entryCellZ[slot] == cz) {
                        val idx = entrySheepIndex[slot]
                        if (idx != excludeIndex) {
                            val dx = entryPosX[slot] - x
                            val dz = entryPosZ[slot] - z
                            if (dx * dx + dz * dz <= rSq) {
                                if (found < maxOut) {
                                    outIndices[found++] = idx
                                }
                            }
                        }
                    }
                    slot = entryNext[slot]
                }
            }
        }
        return found
    }

    private fun cellCoord(v: Float): Int = floor(v * invCellSize).toInt()

    private fun hashCell(cx: Int, cz: Int): Int {
        val h = (cx * 73856093) xor (cz * 19349663)
        return h and tableMask
    }
}
