package com.example.game.gl

import android.graphics.Bitmap
import java.util.concurrent.atomic.AtomicReference

/**
 * Canonical camera presets for quick multi-angle 3D inspection & screenshots.
 */
enum class ShowcaseCameraPreset(
    val label: String,
    val fileSlug: String,
    val yawDeg: Float,
    val pitchDeg: Float
) {
    THREE_QUARTER("3/4", "3q", 35f, 15f),
    FRONT("Спереди", "front", 0f, 10f),
    RIGHT("Сбоку", "side", 90f, 9f),
    BACK("Сзади", "back", 180f, 12f),
    TOP("Сверху", "top", 25f, 52f);

    companion object {
        val all: List<ShowcaseCameraPreset> = entries
    }
}

/**
 * Catalog of all 10 .glb models available in the temporary close-up 3D Model Showcase.
 */
enum class ShowcaseModelItem(
    val displayName: String,
    val assetName: String,
    val targetHeight: Float,
    val hasAnimation: Boolean
) {
    SHEPHERD("Пастух", "shepherd.glb", 2.85f, true),
    WOLF("Волк", "wolf.glb", 1.28f, true),
    DOG("Овчарка", "dog.glb", 1.15f, true),
    SHEEP("Овца", "sheep.glb", 1.08f, true),
    PINE("Сосна", "pine.glb", 4.10f, true),
    STONE("Камень", "stone.glb", 1.42f, false),
    FENCE("Забор", "fence.glb", 1.20f, false),
    GATE("Ворота", "gate.glb", 2.55f, false),
    GRASS("Трава", "grass.glb", 0.56f, true),
    HORN("Рог", "horn.glb", 0.92f, false);

    val fileSlug: String
        get() = assetName.removeSuffix(".glb")

    companion object {
        val all: List<ShowcaseModelItem> = entries
    }
}

/**
 * Thread-safe camera, presentation & frame-capture state shared between the Compose UI
 * and the OpenGL render thread for the temporary close-up 3D Model Showcase mode.
 */
class ModelShowcaseState {
    @Volatile var active: Boolean = false
    @Volatile var selectedIndex: Int = 0
    @Volatile var yawDeg: Float = ShowcaseCameraPreset.THREE_QUARTER.yawDeg
    @Volatile var pitchDeg: Float = ShowcaseCameraPreset.THREE_QUARTER.pitchDeg
    @Volatile var zoom: Float = 1.0f
    @Volatile var autoRotate: Boolean = true
    @Volatile var animateModel: Boolean = true
    @Volatile var duskLighting: Boolean = false

    private val pendingCaptureRef = AtomicReference<((Bitmap?) -> Unit)?>(null)

    val currentItem: ShowcaseModelItem
        get() = ShowcaseModelItem.all[selectedIndex.coerceIn(0, ShowcaseModelItem.all.lastIndex)]

    fun resetCamera() {
        applyPreset(ShowcaseCameraPreset.THREE_QUARTER)
        zoom = 1.0f
    }

    fun applyPreset(preset: ShowcaseCameraPreset) {
        yawDeg = preset.yawDeg
        pitchDeg = preset.pitchDeg
    }

    fun dragBy(dxPx: Float, dyPx: Float) {
        yawDeg = (yawDeg + dxPx * 0.42f) % 360f
        pitchDeg = (pitchDeg + dyPx * 0.28f).coerceIn(-18f, 62f)
    }

    fun zoomBy(factor: Float) {
        zoom = (zoom * factor).coerceIn(0.45f, 2.6f)
    }

    /** Queues a clean HUD-free OpenGL framebuffer capture on the very next rendered showcase frame. */
    fun requestCapture(onCaptured: (Bitmap?) -> Unit) {
        pendingCaptureRef.set(onCaptured)
    }

    internal fun consumePendingCapture(): ((Bitmap?) -> Unit)? = pendingCaptureRef.getAndSet(null)
}
