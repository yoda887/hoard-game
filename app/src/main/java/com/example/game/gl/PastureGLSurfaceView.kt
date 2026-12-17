package com.example.game.gl

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.util.Log
import android.view.TextureView
import com.example.game.engine.PastureSimulation

import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * TextureView-backed OpenGL ES 2.0 viewport with a dedicated EGL14 render thread.
 *
 * Unlike SurfaceView / GLSurfaceView, TextureView composites directly inside the Activity's
 * hardware-accelerated layer without registering a separate BLASTBufferQueue in ViewRootImpl's
 * SurfaceSyncGroup — eliminating Android 14+ 1000ms SurfaceSyncGroup transaction timeouts during
 * cold startup, landscape orientation transitions, and edge-to-edge inset changes.
 */
class PastureGLSurfaceView(
    context: Context,
    simulation: PastureSimulation,
    val showcaseState: ModelShowcaseState = ModelShowcaseState()
) : TextureView(context), TextureView.SurfaceTextureListener {

    private val pastureRenderer = PastureGLRenderer(
        simulation = simulation,
        assets = context.applicationContext.assets,
        showcaseState = showcaseState
    )
    private val stateLock = ReentrantLock()
    private val stateCondition = stateLock.newCondition()

    private var isPausedState: Boolean = false
    private var renderThread: GLRenderThread? = null
    private var pendingSurface: SurfaceTexture? = null
    private var pendingWidth: Int = 1
    private var pendingHeight: Int = 1
    private var pendingStartRunnable: Runnable? = null

    init {
        isOpaque = true
        surfaceTextureListener = this
    }

    fun onResume() {
        stateLock.withLock {
            isPausedState = false
            stateCondition.signalAll()
        }
    }

    fun onPause() {
        stateLock.withLock {
            isPausedState = true
            stateCondition.signalAll()
        }
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        pendingStartRunnable?.let { removeCallbacks(it) }
        pendingSurface = surface
        pendingWidth = width.coerceAtLeast(1)
        pendingHeight = height.coerceAtLeast(1)

        // Defer EGL14 context creation until after ViewRootImpl's initial SurfaceSyncGroup frame
        // commits so HWUI RenderThread never contends with secondary GL startup on Frame 0.
        val startRunnable = Runnable {
            pendingStartRunnable = null
            if (!isAvailable || surfaceTexture !== surface || pendingSurface !== surface) {
                return@Runnable
            }
            val w = pendingWidth.coerceAtLeast(1)
            val h = pendingHeight.coerceAtLeast(1)
            stateLock.withLock {
                renderThread?.requestExitLocked()
                val thread = GLRenderThread(surface, w, h)
                renderThread = thread
                thread.start()
                stateCondition.signalAll()
            }
        }
        pendingStartRunnable = startRunnable
        postOnAnimation(startRunnable)
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        val w = width.coerceAtLeast(1)
        val h = height.coerceAtLeast(1)
        if (pendingSurface === surface) {
            pendingWidth = w
            pendingHeight = h
        }
        stateLock.withLock {
            renderThread?.updateSizeLocked(w, h)
            stateCondition.signalAll()
        }
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        pendingStartRunnable?.let { removeCallbacks(it) }
        pendingStartRunnable = null
        if (pendingSurface === surface) {
            pendingSurface = null
        }
        stateLock.withLock {
            val thread = renderThread
            renderThread = null
            if (thread != null && !thread.hasFinished) {
                thread.ownsSurfaceRelease = true
                thread.requestExitLocked()
                stateCondition.signalAll()
                // Render thread will release the SurfaceTexture right after eglDestroySurface
                // so the main thread never blocks waiting for GL teardown.
                return false
            }
        }
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
        // Frame presented to HWUI compositor
    }

    private inner class GLRenderThread(
        private val surfaceTexture: SurfaceTexture,
        initialWidth: Int,
        initialHeight: Int
    ) : Thread("PastureGLThread") {

        var hasFinished = false
        var ownsSurfaceRelease = false

        private var shouldExit = false
        private var sizeChanged = true
        private var surfaceWidth = initialWidth
        private var surfaceHeight = initialHeight

        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

        fun updateSizeLocked(width: Int, height: Int) {
            if (width != surfaceWidth || height != surfaceHeight) {
                surfaceWidth = width
                surfaceHeight = height
                sizeChanged = true
            }
        }

        fun requestExitLocked() {
            shouldExit = true
        }

        override fun run() {
            try {
                if (!initEgl()) {
                    Log.e(TAG, "Failed to initialize EGL14 context for TextureView")
                    return
                }
                pastureRenderer.onSurfaceCreated(null, null)

                while (true) {
                    var widthToApply = 0
                    var heightToApply = 0
                    var applySize = false

                    stateLock.withLock {
                        while (isPausedState && !shouldExit) {
                            try {
                                stateCondition.await()
                            } catch (_: InterruptedException) {
                                // Re-check exit/pause flags
                            }
                        }
                        if (shouldExit) return
                        if (sizeChanged) {
                            widthToApply = surfaceWidth
                            heightToApply = surfaceHeight
                            sizeChanged = false
                            applySize = true
                        }
                    }

                    if (applySize && widthToApply > 0 && heightToApply > 0) {
                        pastureRenderer.onSurfaceChanged(null, widthToApply, heightToApply)
                    }

                    val frameStartNs = System.nanoTime()
                    pastureRenderer.onDrawFrame(null)

                    if (!EGL14.eglSwapBuffers(eglDisplay, eglSurface)) {
                        val err = EGL14.eglGetError()
                        if (err == EGL14.EGL_CONTEXT_LOST) {
                            Log.w(TAG, "EGL context lost, exiting GL render loop")
                            break
                        }
                    }

                    // Smooth 60 FPS pacing when emulator swapInterval returns immediately
                    val elapsedNs = System.nanoTime() - frameStartNs
                    val remainingNs = TARGET_FRAME_NS - elapsedNs
                    if (remainingNs > 500_000L) {
                        stateLock.withLock {
                            if (!shouldExit && !isPausedState && !sizeChanged) {
                                try {
                                    stateCondition.await(remainingNs, TimeUnit.NANOSECONDS)
                                } catch (_: InterruptedException) {
                                    // Continue loop
                                }
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Unexpected error in PastureGLThread", t)
            } finally {
                runCatching { pastureRenderer.releaseGpuResources() }
                releaseEgl()
                val shouldReleaseSurface = stateLock.withLock {
                    hasFinished = true
                    ownsSurfaceRelease
                }
                if (shouldReleaseSurface) {
                    runCatching { surfaceTexture.release() }
                }
            }
        }

        private fun initEgl(): Boolean {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (eglDisplay == EGL14.EGL_NO_DISPLAY) return false

            val version = IntArray(2)
            if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return false

            val config = chooseEglConfig(eglDisplay) ?: return false

            val contextAttribs = intArrayOf(
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
                EGL14.EGL_NONE
            )
            eglContext = EGL14.eglCreateContext(
                eglDisplay,
                config,
                EGL14.EGL_NO_CONTEXT,
                contextAttribs,
                0
            )
            if (eglContext == EGL14.EGL_NO_CONTEXT) return false

            val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreateWindowSurface(
                eglDisplay,
                config,
                surfaceTexture,
                surfaceAttribs,
                0
            )
            if (eglSurface == EGL14.EGL_NO_SURFACE) return false

            if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                return false
            }
            EGL14.eglSwapInterval(eglDisplay, 1)
            return true
        }

        private fun chooseEglConfig(display: EGLDisplay): EGLConfig? {
            val candidates = arrayOf(
                intArrayOf(
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_DEPTH_SIZE, 16,
                    EGL14.EGL_NONE
                ),
                intArrayOf(
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_DEPTH_SIZE, 16,
                    EGL14.EGL_NONE
                ),
                intArrayOf(
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                    EGL14.EGL_RED_SIZE, 5,
                    EGL14.EGL_GREEN_SIZE, 6,
                    EGL14.EGL_BLUE_SIZE, 5,
                    EGL14.EGL_DEPTH_SIZE, 16,
                    EGL14.EGL_NONE
                )
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            for (attribs in candidates) {
                if (EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, numConfigs, 0) &&
                    numConfigs[0] > 0 && configs[0] != null
                ) {
                    return configs[0]
                }
            }
            return null
        }

        private fun releaseEgl() {
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(
                    eglDisplay,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_CONTEXT
                )
                if (eglSurface != EGL14.EGL_NO_SURFACE) {
                    EGL14.eglDestroySurface(eglDisplay, eglSurface)
                }
                if (eglContext != EGL14.EGL_NO_CONTEXT) {
                    EGL14.eglDestroyContext(eglDisplay, eglContext)
                }
                EGL14.eglTerminate(eglDisplay)
            }
            eglSurface = EGL14.EGL_NO_SURFACE
            eglContext = EGL14.EGL_NO_CONTEXT
            eglDisplay = EGL14.EGL_NO_DISPLAY
            EGL14.eglReleaseThread()
        }
    }

    companion object {
        private const val TAG = "PastureGLSurfaceView"
        private const val TARGET_FRAME_NS = 16_666_667L
    }
}
