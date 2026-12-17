package com.example.game.gl

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import com.example.game.engine.PastureSimulation
import com.example.game.model.CameraZoomMode
import com.example.game.model.DogMode
import com.example.game.model.GamePhase
import com.example.game.model.GateSide
import com.example.game.model.ObstacleType
import com.example.game.model.ProjectedPenSign
import com.example.game.model.ProjectedScorePopup
import com.example.game.model.RingEffectType
import com.example.game.model.SheepArchetype
import com.example.game.model.WolfBehavior
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * OpenGL ES 2.0 3D top-down diorama renderer for Pastukh 3D.
 * Renders dynamic golden-hour -> sunset -> twilight directional lighting,
 * glowing corral gate lanterns that brighten at dusk, low-poly terrain & animated characters,
 * optional .glb 3D models from assets/models/ (with embedded textures & VBOs),
 * booster auras, combo rings, and dynamic camera altitude scaling with shepherd-dog separation.
 */
class PastureGLRenderer(
    private val simulation: PastureSimulation,
    private val assets: AssetManager,
    private val showcaseState: ModelShowcaseState = ModelShowcaseState()
) : GLSurfaceView.Renderer {

    private var program = 0
    private var aPosition = 0
    private var aNormal = 0
    private var aColor = 0
    private var uMvpMatrix = 0
    private var uModelMatrix = 0
    private var uTintColor = 0
    private var uUnlit = 0
    private var uRimStrength = 0
    private var uSunDir = 0
    private var uSunColor = 0
    private var uSkyTop = 0
    private var uSkyBottom = 0

    // Textured + procedurally shaded + articulated VBO shader program for .glb 3D assets
    private var glbProgram = 0
    private var gPosition = 0
    private var gNormal = 0
    private var gTexCoord = 0
    private var gColor = 0
    private var gAnimData = 0
    private var gMvpMatrix = 0
    private var gModelMatrix = 0
    private var gTintColor = 0
    private var gUseTexture = 0
    private var gTexture = 0
    private var gRimStrength = 0
    private var gAnimEnabled = 0
    private var gAnimPhase = 0
    private var gAnimSpeed = 0
    private var gIdleTime = 0
    private var gSunDir = 0
    private var gSunColor = 0
    private var gSkyTop = 0
    private var gSkyBottom = 0

    // Cached per-frame sunset lighting values shared across both shader programs
    private var curSunDirX = 0.5f; private var curSunDirY = 0.8f; private var curSunDirZ = 0.3f
    private var curSunColR = 1.0f; private var curSunColG = 0.95f; private var curSunColB = 0.80f
    private var curSkyTopR = 0.56f; private var curSkyTopG = 0.62f; private var curSkyTopB = 0.58f
    private var curSkyBotR = 0.28f; private var curSkyBotG = 0.30f; private var curSkyBotB = 0.28f

    private val projMatrix = FloatArray(16)
    private val showcaseProjMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val legMatrix = FloatArray(16)
    private var showcaseElapsedSec = 0f

    // Static reusable meshes
    private lateinit var pineMesh: LowPolyMesh
    private lateinit var rockMesh: LowPolyMesh
    private lateinit var horseRiderBodyMesh: LowPolyMesh
    private lateinit var horseLegMesh: LowPolyMesh
    private lateinit var dogBodyMesh: LowPolyMesh
    private lateinit var dogLegMesh: LowPolyMesh
    private lateinit var sheepBodyMesh: LowPolyMesh
    private lateinit var sheepLegMesh: LowPolyMesh
    private lateinit var wolfBodyMesh: LowPolyMesh
    private lateinit var wolfEyesMesh: LowPolyMesh
    private lateinit var wolfLegMesh: LowPolyMesh
    private lateinit var shadowDiscMesh: LowPolyMesh
    private lateinit var ringMesh: LowPolyMesh
    private lateinit var alertMesh: LowPolyMesh
    private lateinit var dustMesh: LowPolyMesh
    private lateinit var unitBarMesh: LowPolyMesh
    private lateinit var flowSplitterMesh: LowPolyMesh
    private lateinit var lungeConeMesh: LowPolyMesh

    private val projVecIn = FloatArray(4)
    private val projVecOut = FloatArray(4)

    // Optional .glb 3D models auto-loaded from app/src/main/assets/models/
    private var shepherdGlbModel: GlbGpuModel? = null
    private var dogGlbModel: GlbGpuModel? = null
    private var sheepGlbModel: GlbGpuModel? = null
    private var wolfGlbModel: GlbGpuModel? = null
    private var pineGlbModel: GlbGpuModel? = null
    private var rockGlbModel: GlbGpuModel? = null
    private var fenceGlbModel: GlbGpuModel? = null
    private var gateGlbModel: GlbGpuModel? = null
    private var grassGlbModel: GlbGpuModel? = null
    private var hornGlbModel: GlbGpuModel? = null

    // Background-parsed CPU GLB cache so onSurfaceCreated never stalls initial window sync
    @Volatile private var glbCpuLoadStarted = false
    @Volatile private var glbCpuLoadDone = false
    @Volatile private var shepherdCpuCache: GlbCpuModel? = null
    @Volatile private var dogCpuCache: GlbCpuModel? = null
    @Volatile private var sheepCpuCache: GlbCpuModel? = null
    @Volatile private var wolfCpuCache: GlbCpuModel? = null
    @Volatile private var pineCpuCache: GlbCpuModel? = null
    @Volatile private var rockCpuCache: GlbCpuModel? = null
    @Volatile private var fenceCpuCache: GlbCpuModel? = null
    @Volatile private var gateCpuCache: GlbCpuModel? = null
    @Volatile private var grassCpuCache: GlbCpuModel? = null
    @Volatile private var hornCpuCache: GlbCpuModel? = null
    private var uploadedShepherd = false
    private var uploadedDog = false
    private var uploadedSheep = false
    private var uploadedWolf = false
    private var uploadedPine = false
    private var uploadedRock = false
    private var uploadedFence = false
    private var uploadedGate = false
    private var uploadedGrass = false
    private var uploadedHorn = false

    private data class GrassClusterSpot(
        val x: Float,
        val y: Float,
        val z: Float,
        val scale: Float,
        val rotDeg: Float,
        val windPhase: Float
    )

    // Level-specific meshes rebuilt on level change
    private var terrainMesh: LowPolyMesh? = null
    private var pensMesh: LowPolyMesh? = null
    private var grassClusterSpots: List<GrassClusterSpot> = emptyList()
    private var builtLevelVersion = -1

    // Smooth camera state
    private var viewportWidth = 1
    private var viewportHeight = 1
    private var viewportAspect = 16f / 9f
    private var camTargetX = 0f
    private var camTargetZ = 0f
    private var camHeight = 20f
    private var lastFrameNano = 0L

    @Volatile
    var isFirstFrameRendered: Boolean = false
        private set

    fun releaseGpuResources() {
        shepherdGlbModel?.release(); shepherdGlbModel = null
        dogGlbModel?.release(); dogGlbModel = null
        sheepGlbModel?.release(); sheepGlbModel = null
        wolfGlbModel?.release(); wolfGlbModel = null
        pineGlbModel?.release(); pineGlbModel = null
        rockGlbModel?.release(); rockGlbModel = null
        fenceGlbModel?.release(); fenceGlbModel = null
        gateGlbModel?.release(); gateGlbModel = null
        grassGlbModel?.release(); grassGlbModel = null
        hornGlbModel?.release(); hornGlbModel = null
        if (program != 0) {
            GLES20.glDeleteProgram(program)
            program = 0
        }
        if (glbProgram != 0) {
            GLES20.glDeleteProgram(glbProgram)
            glbProgram = 0
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        isFirstFrameRendered = false
        GLES20.glClearColor(0.18f, 0.30f, 0.22f, 1.0f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        program = createShaderProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        aPosition = GLES20.glGetAttribLocation(program, "aPosition")
        aNormal = GLES20.glGetAttribLocation(program, "aNormal")
        aColor = GLES20.glGetAttribLocation(program, "aColor")
        uMvpMatrix = GLES20.glGetUniformLocation(program, "uMvpMatrix")
        uModelMatrix = GLES20.glGetUniformLocation(program, "uModelMatrix")
        uTintColor = GLES20.glGetUniformLocation(program, "uTintColor")
        uUnlit = GLES20.glGetUniformLocation(program, "uUnlit")
        uRimStrength = GLES20.glGetUniformLocation(program, "uRimStrength")
        uSunDir = GLES20.glGetUniformLocation(program, "uSunDir")
        uSunColor = GLES20.glGetUniformLocation(program, "uSunColor")
        uSkyTop = GLES20.glGetUniformLocation(program, "uSkyTop")
        uSkyBottom = GLES20.glGetUniformLocation(program, "uSkyBottom")

        glbProgram = createShaderProgram(GLB_VERTEX_SHADER, GLB_FRAGMENT_SHADER)
        gPosition = GLES20.glGetAttribLocation(glbProgram, "aPosition")
        gNormal = GLES20.glGetAttribLocation(glbProgram, "aNormal")
        gTexCoord = GLES20.glGetAttribLocation(glbProgram, "aTexCoord")
        gColor = GLES20.glGetAttribLocation(glbProgram, "aColor")
        gAnimData = GLES20.glGetAttribLocation(glbProgram, "aAnimData")
        gMvpMatrix = GLES20.glGetUniformLocation(glbProgram, "uMvpMatrix")
        gModelMatrix = GLES20.glGetUniformLocation(glbProgram, "uModelMatrix")
        gTintColor = GLES20.glGetUniformLocation(glbProgram, "uTintColor")
        gUseTexture = GLES20.glGetUniformLocation(glbProgram, "uUseTexture")
        gTexture = GLES20.glGetUniformLocation(glbProgram, "uTexture")
        gRimStrength = GLES20.glGetUniformLocation(glbProgram, "uRimStrength")
        gAnimEnabled = GLES20.glGetUniformLocation(glbProgram, "uAnimEnabled")
        gAnimPhase = GLES20.glGetUniformLocation(glbProgram, "uAnimPhase")
        gAnimSpeed = GLES20.glGetUniformLocation(glbProgram, "uAnimSpeed")
        gIdleTime = GLES20.glGetUniformLocation(glbProgram, "uIdleTime")
        gSunDir = GLES20.glGetUniformLocation(glbProgram, "uSunDir")
        gSunColor = GLES20.glGetUniformLocation(glbProgram, "uSunColor")
        gSkyTop = GLES20.glGetUniformLocation(glbProgram, "uSkyTop")
        gSkyBottom = GLES20.glGetUniformLocation(glbProgram, "uSkyBottom")

        pineMesh = GameMeshLibrary.buildPineTreeMesh()
        rockMesh = GameMeshLibrary.buildRockMesh()
        horseRiderBodyMesh = GameMeshLibrary.buildHorseAndRiderBodyMesh()
        horseLegMesh = GameMeshLibrary.buildHorseLegMesh()
        dogBodyMesh = GameMeshLibrary.buildDogBodyMesh()
        dogLegMesh = GameMeshLibrary.buildDogLegMesh()
        sheepBodyMesh = GameMeshLibrary.buildSheepBodyMesh()
        sheepLegMesh = GameMeshLibrary.buildSheepLegMesh()
        wolfBodyMesh = GameMeshLibrary.buildWolfBodyMesh()
        wolfEyesMesh = GameMeshLibrary.buildWolfEyesMesh()
        wolfLegMesh = GameMeshLibrary.buildWolfLegMesh()
        shadowDiscMesh = GameMeshLibrary.buildShadowDiscMesh()
        ringMesh = GameMeshLibrary.buildRingMesh()
        alertMesh = GameMeshLibrary.buildAlertMarkerMesh()
        dustMesh = GameMeshLibrary.buildDustCubeMesh()
        unitBarMesh = GameMeshLibrary.buildUnitWhiteBoxMesh()
        flowSplitterMesh = GameMeshLibrary.buildFlowSplitterMesh()
        lungeConeMesh = GameMeshLibrary.buildLungeConeMesh()

        // Reset GPU handles for the new EGL context and trigger one-time async CPU GLB parsing
        shepherdGlbModel?.release(); shepherdGlbModel = null; uploadedShepherd = false
        dogGlbModel?.release(); dogGlbModel = null; uploadedDog = false
        sheepGlbModel?.release(); sheepGlbModel = null; uploadedSheep = false
        wolfGlbModel?.release(); wolfGlbModel = null; uploadedWolf = false
        pineGlbModel?.release(); pineGlbModel = null; uploadedPine = false
        rockGlbModel?.release(); rockGlbModel = null; uploadedRock = false
        fenceGlbModel?.release(); fenceGlbModel = null; uploadedFence = false
        gateGlbModel?.release(); gateGlbModel = null; uploadedGate = false
        grassGlbModel?.release(); grassGlbModel = null; uploadedGrass = false
        hornGlbModel?.release(); hornGlbModel = null; uploadedHorn = false
        ensureGlbCpuAssetsLoading()

        builtLevelVersion = -1
        lastFrameNano = System.nanoTime()
    }

    private fun ensureGlbCpuAssetsLoading() {
        if (glbCpuLoadStarted) return
        glbCpuLoadStarted = true
        Thread({
            shepherdCpuCache = GlbModelLoader.loadCpuFromAssets(
                assets,
                "models/shepherd.glb",
                targetHeight = 2.85f,
                proceduralStyle = GlbProceduralStyle.SHEPHERD
            )
            rockCpuCache = GlbModelLoader.loadCpuFromAssets(
                assets,
                "models/stone.glb",
                targetHeight = 1.42f,
                proceduralStyle = GlbProceduralStyle.ALPINE_STONE
            ) ?: GlbModelLoader.loadCpuFromAssets(
                assets,
                "models/rock.glb",
                targetHeight = 1.42f,
                proceduralStyle = GlbProceduralStyle.ALPINE_STONE
            )
            dogCpuCache = GlbModelLoader.loadCpuFromAssets(
                assets,
                "models/dog.glb",
                targetHeight = 1.15f,
                proceduralStyle = GlbProceduralStyle.BORDER_COLLIE
            )
            sheepCpuCache = GlbModelLoader.loadCpuFromAssets(
                assets,
                "models/sheep.glb",
                targetHeight = 1.08f,
                proceduralStyle = GlbProceduralStyle.ALPINE_SHEEP
            )
            wolfCpuCache = GlbModelLoader.loadCpuFromAssets(
                assets,
                "models/wolf.glb",
                targetHeight = 1.28f,
                yawOffsetDeg = 29f,
                proceduralStyle = GlbProceduralStyle.ALPINE_WOLF
            )
            pineCpuCache = GlbModelLoader.loadCpuFromAssets(
                assets,
                "models/pine.glb",
                targetHeight = 4.10f,
                proceduralStyle = GlbProceduralStyle.ALPINE_PINE
            )
            fenceCpuCache = GlbModelLoader.loadCpuFromAssets(
                assets,
                "models/fence.glb",
                targetHeight = 1.20f,
                proceduralStyle = GlbProceduralStyle.WOODEN_FENCE
            )
            gateCpuCache = GlbModelLoader.loadCpuFromAssets(
                assets,
                "models/gate.glb",
                targetHeight = 2.55f,
                proceduralStyle = GlbProceduralStyle.WOODEN_GATE
            )
            grassCpuCache = GlbModelLoader.loadCpuFromAssets(
                assets,
                "models/grass.glb",
                targetHeight = 0.56f,
                proceduralStyle = GlbProceduralStyle.ALPINE_GRASS
            )
            hornCpuCache = GlbModelLoader.loadCpuFromAssets(
                assets,
                "models/horn.glb",
                targetHeight = 0.92f,
                proceduralStyle = GlbProceduralStyle.GOLDEN_HORN
            )
            glbCpuLoadDone = true
        }, "GlbAssetLoader").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
            start()
        }
    }

    /** Uploads at most one ready GLB model per frame so GPU frames stay silky smooth. */
    private fun uploadNextReadyGlbModel() {
        if (!uploadedShepherd) {
            val cpu = shepherdCpuCache
            if (cpu != null) {
                shepherdGlbModel = GlbModelLoader.uploadToGpu(cpu)
                uploadedShepherd = true
                return
            } else if (glbCpuLoadDone) {
                uploadedShepherd = true
            }
        }
        if (!uploadedRock) {
            val cpu = rockCpuCache
            if (cpu != null) {
                rockGlbModel = GlbModelLoader.uploadToGpu(cpu)
                uploadedRock = true
                return
            } else if (glbCpuLoadDone) {
                uploadedRock = true
            }
        }
        if (!uploadedDog) {
            val cpu = dogCpuCache
            if (cpu != null) {
                dogGlbModel = GlbModelLoader.uploadToGpu(cpu)
                uploadedDog = true
                return
            } else if (glbCpuLoadDone) {
                uploadedDog = true
            }
        }
        if (!uploadedSheep) {
            val cpu = sheepCpuCache
            if (cpu != null) {
                sheepGlbModel = GlbModelLoader.uploadToGpu(cpu)
                uploadedSheep = true
                return
            } else if (glbCpuLoadDone) {
                uploadedSheep = true
            }
        }
        if (!uploadedWolf) {
            val cpu = wolfCpuCache
            if (cpu != null) {
                wolfGlbModel = GlbModelLoader.uploadToGpu(cpu)
                uploadedWolf = true
                return
            } else if (glbCpuLoadDone) {
                uploadedWolf = true
            }
        }
        if (!uploadedPine) {
            val cpu = pineCpuCache
            if (cpu != null) {
                pineGlbModel = GlbModelLoader.uploadToGpu(cpu)
                uploadedPine = true
                return
            } else if (glbCpuLoadDone) {
                uploadedPine = true
            }
        }
        if (!uploadedFence) {
            val cpu = fenceCpuCache
            if (cpu != null) {
                fenceGlbModel = GlbModelLoader.uploadToGpu(cpu)
                uploadedFence = true
                return
            } else if (glbCpuLoadDone) {
                uploadedFence = true
            }
        }
        if (!uploadedGate) {
            val cpu = gateCpuCache
            if (cpu != null) {
                gateGlbModel = GlbModelLoader.uploadToGpu(cpu)
                uploadedGate = true
                return
            } else if (glbCpuLoadDone) {
                uploadedGate = true
            }
        }
        if (!uploadedGrass) {
            val cpu = grassCpuCache
            if (cpu != null) {
                grassGlbModel = GlbModelLoader.uploadToGpu(cpu)
                uploadedGrass = true
                return
            } else if (glbCpuLoadDone) {
                uploadedGrass = true
            }
        }
        if (!uploadedHorn) {
            val cpu = hornCpuCache
            if (cpu != null) {
                hornGlbModel = GlbModelLoader.uploadToGpu(cpu)
                uploadedHorn = true
                return
            } else if (glbCpuLoadDone) {
                uploadedHorn = true
            }
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewportWidth, viewportHeight)
        val aspect = viewportWidth.toFloat() / viewportHeight.toFloat()
        viewportAspect = aspect
        Matrix.perspectiveM(projMatrix, 0, 44f, aspect, 1.5f, 240f)
        simulation.setFieldAspectRatio(aspect)
    }

    override fun onDrawFrame(gl: GL10?) {
        if (program == 0) return
        uploadNextReadyGlbModel()
        val now = System.nanoTime()
        val dt = ((now - lastFrameNano) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.05f)
        lastFrameNano = now

        if (showcaseState.active) {
            // Upload any remaining ready GLBs quickly so switching models in showcase is instantaneous
            repeat(4) { uploadNextReadyGlbModel() }
            drawShowcaseFrame(dt)
            isFirstFrameRendered = true
            return
        }

        simulation.step(dt)

        synchronized(simulation.stateLock) {
            val dusk = simulation.duskProgress.coerceIn(0f, 1f)
            applySunsetAtmosphere(dusk)

            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
            GLES20.glUseProgram(program)
            uploadSunsetUniforms(dusk)

            if (builtLevelVersion != simulation.levelVersion) {
                terrainMesh = GameMeshLibrary.buildTerrainMesh(
                    simulation.level.worldHalfX,
                    simulation.level.worldHalfZ,
                    simulation.level.pens
                )
                pensMesh = GameMeshLibrary.buildPensMesh(simulation.level.pens)
                grassClusterSpots = buildGrassClusterSpots()
                builtLevelVersion = simulation.levelVersion
                camTargetX = simulation.shepherd.x
                camTargetZ = simulation.shepherd.z
            }

            updateCamera(dt)

            // 1. Opaque world geometry (Terrain + Wooden Pens + Meadow Grass + Pines + Rocks)
            GLES20.glDepthMask(true)
            terrainMesh?.let {
                Matrix.setIdentityM(modelMatrix, 0)
                drawMesh(it, modelMatrix, 1f, 1f, 1f, 1f, unlit = false)
            }
            drawPens()
            drawMeadowGrass()

            for (obs in simulation.level.obstacles) {
                val obsGroundY = terrainY(obs.x, obs.z) - 0.06f
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, obs.x, obsGroundY, obs.z)
                Matrix.rotateM(modelMatrix, 0, obs.rotationDeg, 0f, 1f, 0f)
                Matrix.scaleM(modelMatrix, 0, obs.scale, obs.scale, obs.scale)
                if (obs.type == ObstacleType.FLOW_SPLITTER) {
                    drawMesh(flowSplitterMesh, modelMatrix, 1f, 1f, 1f, 1f, unlit = false, rimStrength = 0.20f)
                    continue
                }
                val customGlb = if (obs.type == ObstacleType.PINE) pineGlbModel else rockGlbModel
                if (customGlb != null) {
                    val (r, g, b) = if (customGlb.hasAnyTexture || customGlb.hasProceduralArt) {
                        Triple(1f, 1f, 1f)
                    } else if (obs.type == ObstacleType.PINE) {
                        Triple(0.24f, 0.54f, 0.26f)
                    } else {
                        Triple(0.60f, 0.58f, 0.53f)
                    }
                    val mode = if (obs.type == ObstacleType.PINE) ANIM_PINE else ANIM_NONE
                    val phase = obs.x * 0.37f + obs.z * 0.53f
                    drawGlbModel(
                        model = customGlb,
                        modelMat = modelMatrix,
                        tintR = r,
                        tintG = g,
                        tintB = b,
                        alpha = 1f,
                        rimStrength = 0.08f,
                        animMode = mode,
                        animPhase = phase
                    )
                } else {
                    val mesh = if (obs.type == ObstacleType.PINE) pineMesh else rockMesh
                    drawMesh(mesh, modelMatrix, 1f, 1f, 1f, 1f, unlit = false)
                }
            }

            // 2. Ground shadows & selection/booster indicator rings
            GLES20.glDepthMask(false)
            for (obs in simulation.level.obstacles) {
                if (obs.type == ObstacleType.FLOW_SPLITTER) {
                    drawShadow(obs.x, obs.z, obs.radius * 1.32f)
                }
            }
            val gallopActive = simulation.swiftGallopActiveTimer > 0f
            drawShadow(simulation.shepherd.x, simulation.shepherd.z, 1.05f)
            drawGroundRing(
                simulation.shepherd.x,
                simulation.shepherd.z,
                if (gallopActive) 1.65f else 1.35f,
                if (gallopActive) 1.0f else 0.94f,
                if (gallopActive) 0.84f else 0.68f,
                if (gallopActive) 0.24f else 0.22f,
                if (gallopActive) 0.85f else 0.55f
            )

            drawShadow(simulation.dog.x, simulation.dog.z, 0.62f)
            val dogIntercepting = simulation.dog.mode == DogMode.INTERCEPTING
            drawGroundRing(
                simulation.dog.x,
                simulation.dog.z,
                if (gallopActive || dogIntercepting) 1.25f else 0.95f,
                if (gallopActive) 1.0f else if (dogIntercepting) 0.22f else 0.28f,
                if (gallopActive) 0.86f else if (dogIntercepting) 0.96f else 0.78f,
                if (gallopActive) 0.34f else if (dogIntercepting) 1.0f else 0.94f,
                if (gallopActive || dogIntercepting) 0.88f else 0.68f
            )

            // Warm golden ground glow at corral gates (brightens with sunset & during Golden Horn!)
            val hornActive = simulation.goldenHornActiveTimer > 0f
            val gateGlowAlpha = (0.24f + dusk * 0.42f + if (hornActive) 0.30f else 0f).coerceIn(0f, 0.92f)
            val gatePulse = 1.0f + sin(simulation.elapsedSec * (if (hornActive) 8f else 3.2f)) * 0.08f
            for (pen in simulation.level.pens) {
                val gate = pen.gateCenter()
                drawGroundRing(gate.x, gate.z, pen.gateHalfWidth * 1.05f * gatePulse, 1.0f, 0.80f, 0.26f, gateGlowAlpha)
            }

            for (s in simulation.sheep) {
                if (s.isLost) continue
                drawShadow(s.x, s.z, 0.62f * s.scale)
                if (!s.isPenned && s.archetype == SheepArchetype.GOLDEN_SHY) {
                    val shimmer = 0.88f + sin(simulation.elapsedSec * 6.5f + s.id) * 0.10f
                    drawGroundRing(s.x, s.z, 0.98f * shimmer, 1.0f, 0.84f, 0.24f, 0.56f)
                }
                if (s.dangerTimer > 0.05f) {
                    val pulse = 0.85f + sin(simulation.elapsedSec * 14f) * 0.20f
                    drawGroundRing(s.x, s.z, 1.15f * pulse, 0.96f, 0.22f, 0.18f, 0.85f)
                }
            }
            for (w in simulation.wolves) {
                if (!w.alive) continue
                drawShadow(w.x, w.z, 0.78f)
                if (w.behavior == WolfBehavior.TELEGRAPHING) {
                    // Directional lunge warning cone on the ground before the wolf sprints!
                    val wolfY = terrainY(w.x, w.z)
                    val coneYaw = (atan2(w.targetDirX, w.targetDirZ) * 180.0 / PI).toFloat()
                    val telegraphPulse = 0.48f + 0.28f * abs(sin(simulation.elapsedSec * 16f))
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, w.x, wolfY, w.z)
                    Matrix.rotateM(modelMatrix, 0, coneYaw, 0f, 1f, 0f)
                    drawMesh(lungeConeMesh, modelMatrix, 1f, 1f, 1f, telegraphPulse, unlit = true)
                    drawGroundRing(w.x, w.z, 1.48f, 1.0f, 0.28f, 0.14f, 0.88f)
                } else if (w.behavior == WolfBehavior.EXHAUSTED) {
                    // Cyan-amber vulnerability ring showing wolf is panting & open for interception
                    val pantPulse = 0.95f + sin(simulation.elapsedSec * 6f) * 0.08f
                    drawGroundRing(w.x, w.z, 1.32f * pantPulse, 0.32f, 0.86f, 0.96f, 0.65f)
                } else if (w.behavior != WolfBehavior.FLEEING) {
                    val pulse = 0.95f + sin(simulation.elapsedSec * 10f) * 0.12f
                    drawGroundRing(w.x, w.z, 1.28f * pulse, 0.92f, 0.20f, 0.20f, 0.70f)
                }
            }

            // Expanding bark, whistle, penned, wolf alert, combo burst, panic wave, interception & lead aura rings
            for (ring in simulation.rings) {
                val p = (ring.age / ring.maxAge).coerceIn(0f, 1f)
                val radius = 0.6f + p * ring.maxRadius
                val alpha = (1f - p) * 0.88f
                val (rr, rg, rb) = when (ring.type) {
                    RingEffectType.BARK -> Triple(0.32f, 0.85f, 0.98f)
                    RingEffectType.WHISTLE -> Triple(0.98f, 0.82f, 0.30f)
                    RingEffectType.PENNED -> Triple(0.36f, 0.92f, 0.44f)
                    RingEffectType.WOLF_ALERT -> Triple(0.96f, 0.24f, 0.20f)
                    RingEffectType.GOLDEN_HORN -> Triple(1.0f, 0.86f, 0.30f)
                    RingEffectType.COMBO_BURST -> Triple(1.0f, 0.76f, 0.18f)
                    RingEffectType.PANIC_WAVE -> Triple(0.98f, 0.34f, 0.14f)
                    RingEffectType.INTERCEPT_BONUS -> Triple(0.24f, 0.94f, 0.98f)
                    RingEffectType.LEAD_AURA -> Triple(0.96f, 0.88f, 0.42f)
                }
                drawGroundRing(ring.x, ring.z, radius, rr, rg, rb, alpha)
            }

            // 3. Opaque Animated Characters + Glowing Gate Lanterns & Golden Horn
            GLES20.glDepthMask(true)
            drawGateLanterns(dusk, hornActive)
            drawGoldenHorn(hornActive)
            drawShepherd()
            drawDog()
            drawSheep()
            drawWolves()

            // 4. Floating Dust & Golden Booster Sparkles
            for (d in simulation.dust) {
                val life = (d.age / d.maxAge).coerceIn(0f, 1f)
                val sc = d.baseScale * (1f + life * 0.85f) * (1f - life * 0.65f)
                val dustBaseY = terrainY(d.x, d.z)
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, d.x, dustBaseY + d.y, d.z)
                Matrix.rotateM(modelMatrix, 0, life * 90f, 0.4f, 1f, 0.2f)
                Matrix.scaleM(modelMatrix, 0, sc, sc, sc)
                if (d.isGolden) {
                    drawMesh(unitBarMesh, modelMatrix, 1.0f, 0.86f, 0.30f, (1f - life) * 0.90f, unlit = true)
                } else {
                    drawMesh(dustMesh, modelMatrix, 1f, 1f, 1f, (1f - life) * 0.72f, unlit = false)
                }
            }

            // 5. Project 3D gate plaques & combo/score popups
            if (simulation.phase == GamePhase.PLAYING) {
                updateProjectedOverlays()
            }
        }
        isFirstFrameRendered = true
    }

    private fun applySunsetAtmosphere(dusk: Float) {
        // Interpolate backdrop clear color: warm alpine day -> coral sunset -> twilight indigo
        val (r, g, b) = if (dusk < 0.55f) {
            val t = dusk / 0.55f
            Triple(lerp(0.18f, 0.28f, t), lerp(0.30f, 0.21f, t), lerp(0.22f, 0.18f, t))
        } else {
            val t = (dusk - 0.55f) / 0.45f
            Triple(lerp(0.28f, 0.09f, t), lerp(0.21f, 0.11f, t), lerp(0.18f, 0.22f, t))
        }
        GLES20.glClearColor(r, g, b, 1.0f)
    }

    private fun uploadSunsetUniforms(dusk: Float) {
        // Sun lowers smoothly across the pasture as sunset approaches
        val sunY = lerp(0.80f, 0.22f, dusk)
        val sunX = lerp(0.52f, 0.86f, dusk)
        val sunZ = lerp(0.34f, -0.20f, dusk)
        val len = kotlin.math.sqrt(sunX * sunX + sunY * sunY + sunZ * sunZ).coerceAtLeast(0.01f)
        curSunDirX = sunX / len
        curSunDirY = sunY / len
        curSunDirZ = sunZ / len
        GLES20.glUniform3f(uSunDir, curSunDirX, curSunDirY, curSunDirZ)

        // Sun color: bright golden afternoon -> rich orange sunset -> cool dim moonlit dusk
        val (sr, sg, sb) = if (dusk < 0.60f) {
            val t = dusk / 0.60f
            Triple(lerp(1.02f, 1.15f, t), lerp(0.95f, 0.64f, t), lerp(0.80f, 0.34f, t))
        } else {
            val t = (dusk - 0.60f) / 0.40f
            Triple(lerp(1.15f, 0.48f, t), lerp(0.64f, 0.46f, t), lerp(0.34f, 0.68f, t))
        }
        curSunColR = sr; curSunColG = sg; curSunColB = sb
        GLES20.glUniform3f(uSunColor, sr, sg, sb)

        // Sky hemisphere fill
        val (tr, tg, tb) = if (dusk < 0.60f) {
            val t = dusk / 0.60f
            Triple(lerp(0.56f, 0.64f, t), lerp(0.62f, 0.44f, t), lerp(0.58f, 0.42f, t))
        } else {
            val t = (dusk - 0.60f) / 0.40f
            Triple(lerp(0.64f, 0.28f, t), lerp(0.44f, 0.34f, t), lerp(0.42f, 0.56f, t))
        }
        curSkyTopR = tr; curSkyTopG = tg; curSkyTopB = tb
        GLES20.glUniform3f(uSkyTop, tr, tg, tb)

        curSkyBotR = lerp(0.28f, 0.16f, dusk)
        curSkyBotG = lerp(0.30f, 0.18f, dusk)
        curSkyBotB = lerp(0.28f, 0.28f, dusk)
        GLES20.glUniform3f(uSkyBottom, curSkyBotR, curSkyBotG, curSkyBotB)
    }

    private fun buildGrassClusterSpots(): List<GrassClusterSpot> {
        val lvl = simulation.level
        val spots = ArrayList<GrassClusterSpot>(36)
        val seedBase = (lvl.worldHalfX * 19f + lvl.worldHalfZ * 37f).toInt()
        fun hash01(i: Int, salt: Int): Float {
            var h = i * 374761393 + salt * 668265263 + seedBase * 1442695041
            h = (h xor (h ushr 13)) * 1274126177
            h = h xor (h ushr 16)
            return ((h and 0x7FFFFFFF).toFloat() / 0x7FFFFFFF.toFloat())
        }
        var attempt = 0
        while (spots.size < 34 && attempt < 160) {
            attempt++
            val gx = (hash01(attempt, 11) * 2f - 1f) * (lvl.worldHalfX - 1.8f)
            val gz = (hash01(attempt, 23) * 2f - 1f) * (lvl.worldHalfZ - 1.8f)
            val nearPen = lvl.pens.any { p ->
                gx >= p.centerX - p.halfWidth - 1.2f && gx <= p.centerX + p.halfWidth + 1.2f &&
                    gz >= p.centerZ - p.halfDepth - 1.2f && gz <= p.centerZ + p.halfDepth + 1.2f
            }
            if (nearPen) continue
            val nearGate = lvl.pens.any { p ->
                val g = p.gateCenter()
                hypot(gx - g.x, gz - g.z) < 3.6f
            }
            if (nearGate) continue
            val nearObs = lvl.obstacles.any { obs ->
                hypot(gx - obs.x, gz - obs.z) < obs.radius + 0.9f
            }
            if (nearObs) continue
            val tooClose = spots.any { s -> hypot(gx - s.x, gz - s.z) < 2.4f }
            if (tooClose) continue

            spots.add(
                GrassClusterSpot(
                    x = gx,
                    y = terrainY(gx, gz) - 0.04f,
                    z = gz,
                    scale = 0.78f + hash01(attempt, 37) * 0.56f,
                    rotDeg = hash01(attempt, 51) * 360f,
                    windPhase = gx * 0.55f + gz * 0.43f
                )
            )
        }
        return spots
    }

    private fun drawPens() {
        val fenceGlb = fenceGlbModel
        val gateGlb = gateGlbModel
        if (fenceGlb == null || gateGlb == null) {
            pensMesh?.let {
                Matrix.setIdentityM(modelMatrix, 0)
                drawMesh(it, modelMatrix, 1f, 1f, 1f, 1f, unlit = false)
            }
            return
        }

        fun drawFenceRunGlb(ax: Float, az: Float, bx: Float, bz: Float) {
            val dx = bx - ax
            val dz = bz - az
            val len = hypot(dx, dz)
            if (len < 0.25f) return
            val panelNominalW = 1.72f
            val panelCount = kotlin.math.round(len / panelNominalW).toInt().coerceAtLeast(1)
            val panelSpan = len / panelCount
            val scaleX = (panelSpan / panelNominalW) * 1.04f
            val alongX = abs(dx) >= abs(dz)
            for (s in 0 until panelCount) {
                val t = (s + 0.5f) / panelCount
                val mx = ax + dx * t
                val mz = az + dz * t
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, mx, terrainY(mx, mz) - 0.03f, mz)
                if (!alongX) Matrix.rotateM(modelMatrix, 0, 90f, 0f, 1f, 0f)
                Matrix.scaleM(modelMatrix, 0, scaleX, 1.0f, 1.0f)
                drawGlbModel(fenceGlb, modelMatrix, 1f, 1f, 1f, 1f, rimStrength = 0.08f)
            }
        }

        for (pen in simulation.level.pens) {
            val x0 = pen.centerX - pen.halfWidth
            val x1 = pen.centerX + pen.halfWidth
            val z0 = pen.centerZ - pen.halfDepth
            val z1 = pen.centerZ + pen.halfDepth
            val gw = pen.gateHalfWidth

            // North wall (z0)
            if (pen.gateSide == GateSide.NORTH) {
                drawFenceRunGlb(x0, z0, pen.centerX - gw, z0)
                drawFenceRunGlb(pen.centerX + gw, z0, x1, z0)
            } else {
                drawFenceRunGlb(x0, z0, x1, z0)
            }
            // South wall (z1)
            if (pen.gateSide == GateSide.SOUTH) {
                drawFenceRunGlb(x0, z1, pen.centerX - gw, z1)
                drawFenceRunGlb(pen.centerX + gw, z1, x1, z1)
            } else {
                drawFenceRunGlb(x0, z1, x1, z1)
            }
            // West wall (x0)
            if (pen.gateSide == GateSide.WEST) {
                drawFenceRunGlb(x0, z0, x0, pen.centerZ - gw)
                drawFenceRunGlb(x0, pen.centerZ + gw, x0, z1)
            } else {
                drawFenceRunGlb(x0, z0, x0, z1)
            }
            // East wall (x1)
            if (pen.gateSide == GateSide.EAST) {
                drawFenceRunGlb(x1, z0, x1, pen.centerZ - gw)
                drawFenceRunGlb(x1, pen.centerZ + gw, x1, z1)
            } else {
                drawFenceRunGlb(x1, z0, x1, z1)
            }

            // Sculpted alpine wooden archway gate at gate opening
            val gate = pen.gateCenter()
            val gateScaleX = ((gw * 2f) / 2.08f).coerceIn(0.86f, 1.85f)
            val rotY = if (pen.gateSide == GateSide.EAST || pen.gateSide == GateSide.WEST) 90f else 0f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, gate.x, terrainY(gate.x, gate.z) - 0.04f, gate.z)
            if (rotY != 0f) Matrix.rotateM(modelMatrix, 0, rotY, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, gateScaleX, 1.02f, 1.02f)
            drawGlbModel(gateGlb, modelMatrix, 1f, 1f, 1f, 1f, rimStrength = 0.14f)
        }
    }

    private fun drawMeadowGrass() {
        val glb = grassGlbModel ?: return
        for (spot in grassClusterSpots) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, spot.x, spot.y, spot.z)
            Matrix.rotateM(modelMatrix, 0, spot.rotDeg, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, spot.scale, spot.scale, spot.scale)
            drawGlbModel(
                model = glb,
                modelMat = modelMatrix,
                tintR = 1f,
                tintG = 1f,
                tintB = 1f,
                alpha = 1f,
                rimStrength = 0.06f,
                animMode = ANIM_PINE,
                animPhase = spot.windPhase
            )
        }
    }

    private fun drawGoldenHorn(hornActive: Boolean) {
        val glb = hornGlbModel ?: return
        val t = simulation.elapsedSec

        // 1. Ceremonial Golden Horn crest floating gracefully above the primary corral gate
        val mainPen = simulation.level.pens.firstOrNull()
        if (mainPen != null) {
            val gate = mainPen.gateCenter()
            val crestScale = if (hornActive) 0.92f + sin(t * 10f) * 0.08f else 0.58f
            val bob = sin(t * (if (hornActive) 6.5f else 2.2f)) * (if (hornActive) 0.16f else 0.07f)
            val spin = t * (if (hornActive) 135f else 32f)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, gate.x, terrainY(gate.x, gate.z) + 2.95f + bob, gate.z)
            Matrix.rotateM(modelMatrix, 0, spin, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, crestScale, crestScale, crestScale)
            drawGlbModel(glb, modelMatrix, 1f, 1f, 1f, 1f, rimStrength = if (hornActive) 0.42f else 0.24f)
        }

        // 2. Radiant Rally Horn sounding directly above the shepherd while Golden Horn booster is active!
        if (hornActive) {
            val sh = simulation.shepherd
            val pulse = 1.05f + sin(t * 12f) * 0.10f
            val bob = sin(t * 7.5f) * 0.14f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, sh.x, terrainY(sh.x, sh.z) + 3.45f + bob, sh.z)
            Matrix.rotateM(modelMatrix, 0, sh.yawDeg + sin(t * 6f) * 18f, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, pulse, pulse, pulse)
            drawGlbModel(glb, modelMatrix, 1.08f, 1.02f, 0.92f, 1f, rimStrength = 0.48f)
        }
    }

    private fun drawGateLanterns(dusk: Float, hornActive: Boolean) {
        // When sculpted gate.glb is loaded, its built-in emissive amber lanterns handle gate illumination cleanly
        if (gateGlbModel != null) return
        val glow = (0.35f + dusk * 0.65f + if (hornActive) 0.25f else 0f).coerceIn(0.35f, 1.0f)
        val flicker = 0.94f + sin(simulation.elapsedSec * 9f) * 0.06f
        for (pen in simulation.level.pens) {
            val (p1, p2) = pen.gatePillars()
            for (pillar in listOf(p1, p2)) {
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, pillar.x, 2.38f, pillar.z)
                val s = 0.28f + dusk * 0.12f
                Matrix.scaleM(modelMatrix, 0, s, s * 1.15f, s)
                drawMesh(
                    unitBarMesh,
                    modelMatrix,
                    1.0f * flicker,
                    lerp(0.76f, 0.88f, glow) * flicker,
                    lerp(0.26f, 0.40f, glow),
                    1.0f,
                    unlit = true
                )
            }
        }
    }

    private fun projectWorldToScreen(wx: Float, wy: Float, wz: Float): Triple<Float, Float, Boolean> {
        projVecIn[0] = wx
        projVecIn[1] = wy
        projVecIn[2] = wz
        projVecIn[3] = 1f
        Matrix.multiplyMV(projVecOut, 0, vpMatrix, 0, projVecIn, 0)
        val w = projVecOut[3]
        if (w <= 0.1f) return Triple(0f, 0f, false)
        val ndcX = projVecOut[0] / w
        val ndcY = projVecOut[1] / w
        val sx = (ndcX + 1f) * 0.5f
        val sy = (1f - ndcY) * 0.5f
        val visible = sx in -0.05f..1.05f && sy in -0.05f..1.05f
        return Triple(sx, sy, visible)
    }

    private fun updateProjectedOverlays() {
        val penCounts = IntArray(simulation.level.pens.size)
        for (s in simulation.sheep) {
            if (s.isPenned && s.penId in penCounts.indices) penCounts[s.penId]++
        }
        val signs = simulation.level.pens.map { pen ->
            val gate = pen.gateCenter()
            val (sx, sy, vis) = projectWorldToScreen(gate.x, terrainY(gate.x, gate.z) + 2.75f, gate.z)
            ProjectedPenSign(
                penId = pen.id,
                screenX = sx,
                screenY = sy,
                count = penCounts[pen.id],
                capacity = pen.capacity,
                visible = vis
            )
        }
        val popups = simulation.scorePopups.mapNotNull { pop ->
            val p = (pop.age / pop.maxAge).coerceIn(0f, 1f)
            val (sx, sy, vis) = projectWorldToScreen(pop.x, terrainY(pop.x, pop.z) + 1.4f + p * 2.6f, pop.z)
            if (vis) ProjectedScorePopup(pop.id, sx, sy, p, pop.label, pop.isCombo) else null
        }
        simulation.latestProjectedPenSigns = signs
        simulation.latestProjectedPopups = popups
    }

    private fun updateCamera(dt: Float) {
        if (simulation.phase == GamePhase.MENU) {
            val angle = simulation.menuOrbitTime * 0.20f
            val radiusX = simulation.level.worldHalfX * 0.94f
            val radiusZ = simulation.level.worldHalfZ * 1.32f
            val eyeX = cos(angle) * radiusX
            val eyeZ = sin(angle) * radiusZ
            val eyeY = maxOf(18.5f, simulation.level.worldHalfZ * 1.52f)
            Matrix.setLookAtM(viewMatrix, 0, eyeX, eyeY, eyeZ, 0f, 0f, -0.8f, 0f, 1f, 0f)
            Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)
            return
        }

        val sh = simulation.shepherd
        val dg = simulation.dog
        val dx = abs(sh.x - dg.x)
        val dz = abs(sh.z - dg.z)
        val sep = hypot(dx, dz)

        val desiredX = sh.x * 0.54f + dg.x * 0.46f + sh.vx * 0.14f
        val desiredZ = sh.z * 0.54f + dg.z * 0.46f + sh.vz * 0.14f

        val baseHeight = when (simulation.zoomMode) {
            CameraZoomMode.CLOSE -> 16.5f
            CameraZoomMode.MEDIUM -> 21.0f
            CameraZoomMode.WIDE -> 27.0f
        }
        val safeAspect = viewportAspect.coerceIn(0.65f, 2.65f)
        val spanHeight = maxOf(
            sep * 0.96f,
            dz * 1.55f,
            dx * (1.55f / safeAspect)
        )
        val extraAltitude = (spanHeight - 5.0f).coerceAtLeast(0f) * 1.15f
        val desiredHeight = (baseHeight + extraAltitude).coerceIn(baseHeight, 58.0f)

        val smoothPos = (5.0f * dt).coerceAtMost(1f)
        val smoothAlt = (3.8f * dt).coerceAtMost(1f)
        camTargetX += (desiredX - camTargetX) * smoothPos
        camTargetZ += (desiredZ - camTargetZ) * smoothPos
        camHeight += (desiredHeight - camHeight) * smoothAlt

        val pitchFactor = (0.64f - ((camHeight - 20f) / 140f).coerceIn(0f, 0.16f))
        val zBack = camHeight * pitchFactor

        var shakeX = 0f
        var shakeZ = 0f
        if (simulation.cameraShakeTimer > 0f && simulation.cameraShakeDuration > 0f) {
            val decay = (simulation.cameraShakeTimer / simulation.cameraShakeDuration).coerceIn(0f, 1f)
            val amp = simulation.cameraShakeStrength * decay * decay
            val t = simulation.elapsedSec * 46f
            shakeX = sin(t) * amp
            shakeZ = cos(t * 1.3f) * amp
        }

        Matrix.setLookAtM(
            viewMatrix, 0,
            camTargetX + shakeX, camHeight, camTargetZ + zBack + shakeZ,
            camTargetX + shakeX * 0.5f, 0f, camTargetZ + shakeZ * 0.5f,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)
    }

    private fun terrainY(x: Float, z: Float): Float = GameMeshLibrary.sampleTerrainHeight(
        x = x,
        z = z,
        worldHalfX = simulation.level.worldHalfX,
        worldHalfZ = simulation.level.worldHalfZ,
        pens = simulation.level.pens
    )

    private fun applyTerrainSlopeTilt(mat: FloatArray, x: Float, z: Float) {
        val eps = 0.65f
        val dhdx = (terrainY(x + eps, z) - terrainY(x - eps, z)) / (2f * eps)
        val dhdz = (terrainY(x, z + eps) - terrainY(x, z - eps)) / (2f * eps)
        val pitchDeg = (-kotlin.math.atan(dhdz) * (180.0 / Math.PI)).toFloat().coerceIn(-18f, 18f)
        val rollDeg = (kotlin.math.atan(dhdx) * (180.0 / Math.PI)).toFloat().coerceIn(-18f, 18f)
        if (abs(pitchDeg) > 0.05f) Matrix.rotateM(mat, 0, pitchDeg, 1f, 0f, 0f)
        if (abs(rollDeg) > 0.05f) Matrix.rotateM(mat, 0, rollDeg, 0f, 0f, 1f)
    }

    private fun drawShepherd() {
        val sh = simulation.shepherd
        val speed = hypot(sh.vx, sh.vz)
        val bounce = if (speed > 0.3f) abs(sin(sh.gallopPhase)) * 0.14f else 0f
        val groundY = terrainY(sh.x, sh.z)

        val glb = shepherdGlbModel
        if (glb != null) {
            val speedRatio = (speed / 8.5f).coerceIn(0f, 1.35f)
            val gallopPitch = if (speed > 0.25f) sin(sh.gallopPhase) * (3.6f * speedRatio.coerceAtMost(1.2f)) else 0f
            val gallopRoll = if (speed > 0.25f) cos(sh.gallopPhase) * (1.8f * speedRatio.coerceAtMost(1.2f)) else 0f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, sh.x, groundY + bounce, sh.z)
            Matrix.rotateM(modelMatrix, 0, sh.yawDeg, 0f, 1f, 0f)
            if (speed > 0.25f) {
                Matrix.rotateM(modelMatrix, 0, gallopPitch, 1f, 0f, 0f)
                Matrix.rotateM(modelMatrix, 0, gallopRoll, 0f, 0f, 1f)
            }
            val (tr, tg, tb) = if (glb.hasAnyTexture || glb.hasProceduralArt) {
                Triple(1f, 1f, 1f)
            } else {
                Triple(0.92f, 0.72f, 0.50f)
            }
            drawGlbModel(
                model = glb,
                modelMat = modelMatrix,
                tintR = tr,
                tintG = tg,
                tintB = tb,
                alpha = 1f,
                rimStrength = 0.26f,
                animMode = ANIM_SHEPHERD,
                animPhase = sh.gallopPhase,
                animSpeed = speedRatio
            )
            return
        }

        val legSwing = if (speed > 0.3f) sin(sh.gallopPhase) * 34f else 0f
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, sh.x, groundY + bounce, sh.z)
        Matrix.rotateM(modelMatrix, 0, sh.yawDeg, 0f, 1f, 0f)
        drawMesh(horseRiderBodyMesh, modelMatrix, 1f, 1f, 1f, 1f, unlit = false, rimStrength = 0.24f)

        drawLeg(modelMatrix, -0.24f, 0.80f, 0.56f, legSwing, horseLegMesh)
        drawLeg(modelMatrix, 0.24f, 0.80f, 0.56f, -legSwing * 0.85f, horseLegMesh)
        drawLeg(modelMatrix, -0.24f, 0.80f, -0.54f, -legSwing, horseLegMesh)
        drawLeg(modelMatrix, 0.24f, 0.80f, -0.54f, legSwing * 0.85f, horseLegMesh)
    }

    private fun drawDog() {
        val dg = simulation.dog
        val speed = hypot(dg.vx, dg.vz)
        val bounce = if (speed > 0.3f) abs(sin(dg.runPhase)) * 0.12f else 0f
        val groundY = terrainY(dg.x, dg.z)

        val glb = dogGlbModel
        if (glb != null) {
            val speedRatio = (speed / 10.5f).coerceIn(0f, 1.35f)
            val pitch = if (speed > 0.25f) sin(dg.runPhase) * (4.8f * speedRatio.coerceAtMost(1.2f)) else 0f
            val roll = if (speed > 0.25f) cos(dg.runPhase) * (2.2f * speedRatio.coerceAtMost(1.2f)) else 0f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, dg.x, groundY + bounce, dg.z)
            Matrix.rotateM(modelMatrix, 0, dg.yawDeg, 0f, 1f, 0f)
            if (speed > 0.25f) {
                Matrix.rotateM(modelMatrix, 0, pitch, 1f, 0f, 0f)
                Matrix.rotateM(modelMatrix, 0, roll, 0f, 0f, 1f)
            }
            val (tr, tg, tb) = if (glb.hasAnyTexture || glb.hasProceduralArt) {
                Triple(1f, 1f, 1f)
            } else {
                Triple(0.86f, 0.92f, 0.96f)
            }
            drawGlbModel(
                model = glb,
                modelMat = modelMatrix,
                tintR = tr,
                tintG = tg,
                tintB = tb,
                alpha = 1f,
                rimStrength = 0.28f,
                animMode = ANIM_DOG,
                animPhase = dg.runPhase,
                animSpeed = speedRatio
            )
            return
        }

        val legSwing = if (speed > 0.3f) sin(dg.runPhase) * 42f else 0f
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, dg.x, groundY + bounce, dg.z)
        Matrix.rotateM(modelMatrix, 0, dg.yawDeg, 0f, 1f, 0f)
        drawMesh(dogBodyMesh, modelMatrix, 1f, 1f, 1f, 1f, unlit = false, rimStrength = 0.28f)

        drawLeg(modelMatrix, -0.15f, 0.34f, 0.29f, legSwing, dogLegMesh)
        drawLeg(modelMatrix, 0.15f, 0.34f, 0.29f, -legSwing, dogLegMesh)
        drawLeg(modelMatrix, -0.15f, 0.34f, -0.29f, -legSwing, dogLegMesh)
        drawLeg(modelMatrix, 0.15f, 0.34f, -0.29f, legSwing, dogLegMesh)
    }

    private fun drawSheep() {
        val glb = sheepGlbModel
        for (s in simulation.sheep) {
            if (s.isLost) continue
            val speed = hypot(s.vx, s.vz)
            val lambBounce = if (s.archetype == SheepArchetype.LAMB) 1.32f else 1.0f
            val hop = if (speed > 0.25f) abs(sin(s.hopPhase)) * (0.14f + s.panicLevel * 0.14f) * lambBounce else 0f
            val groundY = terrainY(s.x, s.z)

            // Distinct pastoral color coding per archetype so players read flock composition instantly
            val (archR, archG, archB) = when (s.archetype) {
                SheepArchetype.GOLDEN_SHY -> Triple(1.16f, 0.96f, 0.42f)
                SheepArchetype.STUBBORN_RAM -> Triple(0.88f, 0.78f, 0.66f)
                SheepArchetype.LAMB -> Triple(1.04f, 1.04f, 1.06f)
                SheepArchetype.STANDARD -> Triple(1.0f, 1.0f, 1.0f)
            }
            val tintR = s.woolTint * archR * (if (s.panicLevel > 0.45f) 1.06f else 1.0f)
            val tintG = s.woolTint * archG * (if (s.panicLevel > 0.45f) 0.90f else if (s.isPenned) 1.02f else 1.0f)
            val tintB = s.woolTint * archB * (if (s.panicLevel > 0.45f) 0.88f else 1.0f)

            // Tactile fluffy squish when squeezed in a Faster-is-Slower gate bottleneck
            val squeeze = (s.contactPressure * 0.10f).coerceIn(0f, 0.12f)
            val ramBroad = if (s.archetype == SheepArchetype.STUBBORN_RAM) 1.07f else 1.0f
            val sxScale = s.scale * ramBroad * (1f - squeeze)
            val syScale = s.scale * (1f + squeeze * 1.15f)
            val szScale = s.scale * (1f + squeeze * 0.35f)

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, s.x, groundY + hop, s.z)
            Matrix.rotateM(modelMatrix, 0, s.yawDeg, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, sxScale, syScale, szScale)

            if (glb != null) {
                val speedRatio = (speed / 6.2f).coerceIn(0f, 1.35f)
                if (speed > 0.25f) {
                    Matrix.rotateM(modelMatrix, 0, sin(s.hopPhase) * (4.6f * speedRatio.coerceAtMost(1.2f)), 1f, 0f, 0f)
                    Matrix.rotateM(modelMatrix, 0, cos(s.hopPhase) * (2.0f * speedRatio.coerceAtMost(1.2f)), 0f, 0f, 1f)
                }
                val rim = if (s.archetype == SheepArchetype.GOLDEN_SHY) 0.46f else 0.26f
                drawGlbModel(
                    model = glb,
                    modelMat = modelMatrix,
                    tintR = tintR,
                    tintG = tintG,
                    tintB = tintB,
                    alpha = 1f,
                    rimStrength = rim,
                    animMode = ANIM_SHEEP,
                    animPhase = s.hopPhase,
                    animSpeed = speedRatio
                )
            } else {
                val legSwing = if (speed > 0.25f) sin(s.hopPhase) * 38f else 0f
                drawMesh(sheepBodyMesh, modelMatrix, tintR, tintG, tintB, 1f, unlit = false, rimStrength = 0.26f)
                drawLeg(modelMatrix, -0.17f, 0.32f, 0.24f, legSwing, sheepLegMesh)
                drawLeg(modelMatrix, 0.17f, 0.32f, 0.24f, -legSwing, sheepLegMesh)
                drawLeg(modelMatrix, -0.17f, 0.32f, -0.24f, -legSwing, sheepLegMesh)
                drawLeg(modelMatrix, 0.17f, 0.32f, -0.24f, legSwing, sheepLegMesh)
            }

            if (s.panicLevel > 0.5f || s.dangerTimer > 0.05f) {
                val bob = sin(simulation.elapsedSec * 12f) * 0.08f
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, s.x, groundY + 1.40f + bob, s.z)
                drawMesh(alertMesh, modelMatrix, 1f, 1f, 1f, 1f, unlit = true)
            }
        }
    }

    private fun drawWolves() {
        val glb = wolfGlbModel
        for (w in simulation.wolves) {
            if (!w.alive) continue
            val speed = hypot(w.vx, w.vz)
            val bounce = if (speed > 0.3f && w.behavior != WolfBehavior.TELEGRAPHING) abs(sin(w.runPhase)) * 0.15f else 0f
            val groundY = terrainY(w.x, w.z)
            val (tintR, tintG, tintB) = when (w.behavior) {
                WolfBehavior.FLEEING -> Triple(1.25f, 1.25f, 1.25f)
                WolfBehavior.TELEGRAPHING -> Triple(1.26f, 0.88f, 0.82f)
                WolfBehavior.SPRINTING -> Triple(1.16f, 0.94f, 0.90f)
                WolfBehavior.EXHAUSTED -> Triple(0.84f, 0.92f, 1.04f)
                WolfBehavior.PROWLING -> Triple(1.0f, 1.0f, 1.0f)
            }

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, w.x, groundY + bounce, w.z)
            Matrix.rotateM(modelMatrix, 0, w.yawDeg, 0f, 1f, 0f)

            // Distinct silhouette postures for Telegraphing crouch & Exhausted panting
            when (w.behavior) {
                WolfBehavior.TELEGRAPHING -> {
                    Matrix.scaleM(modelMatrix, 0, 1.06f, 0.78f, 1.12f)
                }
                WolfBehavior.EXHAUSTED -> {
                    val pant = 1f + sin(simulation.elapsedSec * 9f) * 0.06f
                    Matrix.scaleM(modelMatrix, 0, pant, 0.90f, 0.98f)
                }
                else -> Unit
            }

            if (glb != null) {
                val speedRatio = (speed / 8.8f).coerceIn(0f, 1.35f)
                if (speed > 0.25f && w.behavior != WolfBehavior.TELEGRAPHING) {
                    Matrix.rotateM(modelMatrix, 0, sin(w.runPhase) * (5.2f * speedRatio.coerceAtMost(1.2f)), 1f, 0f, 0f)
                    Matrix.rotateM(modelMatrix, 0, cos(w.runPhase) * (2.0f * speedRatio.coerceAtMost(1.2f)), 0f, 0f, 1f)
                }
                val (wr, wg, wb) = if (glb.hasAnyTexture || glb.hasProceduralArt) {
                    Triple(tintR, tintG, tintB)
                } else {
                    Triple(0.32f * tintR, 0.34f * tintG, 0.39f * tintB)
                }
                drawGlbModel(
                    model = glb,
                    modelMat = modelMatrix,
                    tintR = wr,
                    tintG = wg,
                    tintB = wb,
                    alpha = 1f,
                    rimStrength = if (w.behavior == WolfBehavior.TELEGRAPHING) 0.42f else 0.24f,
                    animMode = ANIM_WOLF,
                    animPhase = w.runPhase,
                    animSpeed = speedRatio
                )
            } else {
                val legSwing = if (speed > 0.3f) sin(w.runPhase) * 44f else 0f
                drawMesh(wolfBodyMesh, modelMatrix, tintR, tintG, tintB, 1f, unlit = false, rimStrength = 0.22f)
                val eyePulse = if (w.behavior == WolfBehavior.TELEGRAPHING) 1.2f else 0.92f + sin(simulation.elapsedSec * 10f) * 0.08f
                drawMesh(wolfEyesMesh, modelMatrix, eyePulse, eyePulse, 1f, 1f, unlit = true)

                drawLeg(modelMatrix, -0.18f, 0.42f, 0.36f, legSwing, wolfLegMesh)
                drawLeg(modelMatrix, 0.18f, 0.42f, 0.36f, -legSwing * 0.8f, wolfLegMesh)
                drawLeg(modelMatrix, -0.18f, 0.42f, -0.38f, -legSwing, wolfLegMesh)
                drawLeg(modelMatrix, 0.18f, 0.42f, -0.38f, legSwing * 0.8f, wolfLegMesh)
            }

            if (w.fearMeter > 0.04f && w.behavior != WolfBehavior.FLEEING) {
                val barW = 1.45f
                val fillRatio = w.fearMeter.coerceIn(0f, 1f)
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, w.x, groundY + 1.62f, w.z)
                Matrix.scaleM(modelMatrix, 0, barW + 0.12f, 0.18f, 0.16f)
                drawMesh(unitBarMesh, modelMatrix, 0.14f, 0.10f, 0.08f, 0.88f, unlit = true)

                val fillW = (barW * fillRatio).coerceAtLeast(0.06f)
                val offsetX = -barW * 0.5f + fillW * 0.5f
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, w.x + offsetX, groundY + 1.64f, w.z + 0.04f)
                Matrix.scaleM(modelMatrix, 0, fillW, 0.14f, 0.14f)
                drawMesh(unitBarMesh, modelMatrix, 0.36f, 0.86f, 0.98f, 1f, unlit = true)
            }
        }
    }

    private fun drawLeg(
        parentMatrix: FloatArray,
        ox: Float, oy: Float, oz: Float,
        pitchDeg: Float,
        mesh: LowPolyMesh
    ) {
        System.arraycopy(parentMatrix, 0, legMatrix, 0, 16)
        Matrix.translateM(legMatrix, 0, ox, oy, oz)
        Matrix.rotateM(legMatrix, 0, pitchDeg, 1f, 0f, 0f)
        drawMesh(mesh, legMatrix, 1f, 1f, 1f, 1f, unlit = false)
    }

    private fun drawShadow(x: Float, z: Float, radius: Float) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, terrainY(x, z) + 0.05f, z)
        applyTerrainSlopeTilt(modelMatrix, x, z)
        Matrix.scaleM(modelMatrix, 0, radius, 1f, radius)
        drawMesh(shadowDiscMesh, modelMatrix, 1f, 1f, 1f, 0.34f, unlit = true)
    }

    private fun drawGroundRing(
        x: Float, z: Float, radius: Float,
        r: Float, g: Float, b: Float, alpha: Float
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, terrainY(x, z) + 0.065f, z)
        applyTerrainSlopeTilt(modelMatrix, x, z)
        Matrix.scaleM(modelMatrix, 0, radius, 1f, radius)
        drawMesh(ringMesh, modelMatrix, r, g, b, alpha, unlit = true)
    }

    private fun drawMesh(
        mesh: LowPolyMesh,
        model: FloatArray,
        tintR: Float,
        tintG: Float,
        tintB: Float,
        alpha: Float,
        unlit: Boolean,
        rimStrength: Float = 0f
    ) {
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, model, 0)
        GLES20.glUniformMatrix4fv(uMvpMatrix, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(uModelMatrix, 1, false, model, 0)
        GLES20.glUniform4f(uTintColor, tintR, tintG, tintB, alpha)
        GLES20.glUniform1f(uUnlit, if (unlit) 1.0f else 0.0f)
        GLES20.glUniform1f(uRimStrength, rimStrength)

        val strideBytes = 9 * 4
        val buf = mesh.vertexBuffer

        buf.position(0)
        GLES20.glEnableVertexAttribArray(aPosition)
        GLES20.glVertexAttribPointer(aPosition, 3, GLES20.GL_FLOAT, false, strideBytes, buf)

        buf.position(3)
        GLES20.glEnableVertexAttribArray(aNormal)
        GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, strideBytes, buf)

        buf.position(6)
        GLES20.glEnableVertexAttribArray(aColor)
        GLES20.glVertexAttribPointer(aColor, 3, GLES20.GL_FLOAT, false, strideBytes, buf)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, mesh.vertexCount)
    }

    private fun drawGlbModel(
        model: GlbGpuModel,
        modelMat: FloatArray,
        tintR: Float,
        tintG: Float,
        tintB: Float,
        alpha: Float,
        rimStrength: Float = 0.22f,
        animMode: Int = ANIM_NONE,
        animPhase: Float = 0f,
        animSpeed: Float = 0f
    ) {
        if (glbProgram == 0) return
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMat, 0)

        GLES20.glUseProgram(glbProgram)
        GLES20.glUniformMatrix4fv(gMvpMatrix, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(gModelMatrix, 1, false, modelMat, 0)
        GLES20.glUniform1f(gRimStrength, rimStrength)
        GLES20.glUniform1f(gAnimEnabled, animMode.toFloat())
        GLES20.glUniform1f(gAnimPhase, animPhase)
        GLES20.glUniform1f(gAnimSpeed, animSpeed)
        GLES20.glUniform1f(gIdleTime, if (showcaseState.active) showcaseElapsedSec else simulation.elapsedSec)
        GLES20.glUniform3f(gSunDir, curSunDirX, curSunDirY, curSunDirZ)
        GLES20.glUniform3f(gSunColor, curSunColR, curSunColG, curSunColB)
        GLES20.glUniform3f(gSkyTop, curSkyTopR, curSkyTopG, curSkyTopB)
        GLES20.glUniform3f(gSkyBottom, curSkyBotR, curSkyBotG, curSkyBotB)

        val strideBytes = GlbModelLoader.STRIDE_BYTES
        for (prim in model.primitives) {
            GLES20.glUniform4f(
                gTintColor,
                prim.baseColorR * tintR,
                prim.baseColorG * tintG,
                prim.baseColorB * tintB,
                prim.baseColorA * alpha
            )
            val hasTex = prim.textureId != 0
            GLES20.glUniform1f(gUseTexture, if (hasTex) 1.0f else 0.0f)
            if (hasTex) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, prim.textureId)
                GLES20.glUniform1i(gTexture, 0)
            }

            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, prim.vertexVbo)
            GLES20.glEnableVertexAttribArray(gPosition)
            GLES20.glVertexAttribPointer(gPosition, 3, GLES20.GL_FLOAT, false, strideBytes, 0)
            GLES20.glEnableVertexAttribArray(gNormal)
            GLES20.glVertexAttribPointer(gNormal, 3, GLES20.GL_FLOAT, false, strideBytes, 3 * 4)
            if (gTexCoord >= 0) {
                GLES20.glEnableVertexAttribArray(gTexCoord)
                GLES20.glVertexAttribPointer(gTexCoord, 2, GLES20.GL_FLOAT, false, strideBytes, 6 * 4)
            }
            if (gColor >= 0) {
                GLES20.glEnableVertexAttribArray(gColor)
                GLES20.glVertexAttribPointer(gColor, 3, GLES20.GL_FLOAT, false, strideBytes, 8 * 4)
            }
            if (gAnimData >= 0) {
                GLES20.glEnableVertexAttribArray(gAnimData)
                GLES20.glVertexAttribPointer(gAnimData, 4, GLES20.GL_FLOAT, false, strideBytes, 11 * 4)
            }

            if (prim.indexVbo != 0 && prim.indexCount > 0) {
                GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, prim.indexVbo)
                GLES20.glDrawElements(GLES20.GL_TRIANGLES, prim.indexCount, GLES20.GL_UNSIGNED_SHORT, 0)
                GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
            } else {
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, prim.vertexCount)
            }

            GLES20.glDisableVertexAttribArray(gPosition)
            GLES20.glDisableVertexAttribArray(gNormal)
            if (gTexCoord >= 0) GLES20.glDisableVertexAttribArray(gTexCoord)
            if (gColor >= 0) GLES20.glDisableVertexAttribArray(gColor)
            if (gAnimData >= 0) GLES20.glDisableVertexAttribArray(gAnimData)
            if (hasTex) {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
            }
        }

        // Restore default array buffer binding & procedural vertex-color shader program
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
        GLES20.glUseProgram(program)
    }

    /**
     * Temporary close-up 3D studio turntable renderer so every .glb model & embedded PNG texture
     * can be inspected from all angles with live lighting and skeletal animation.
     */
    private fun drawShowcaseFrame(dt: Float) {
        showcaseElapsedSec += dt
        if (showcaseState.autoRotate) {
            showcaseState.yawDeg = (showcaseState.yawDeg + dt * 24f) % 360f
        }

        val item = showcaseState.currentItem
        val dusk = if (showcaseState.duskLighting) 0.88f else 0.08f
        if (showcaseState.duskLighting) {
            GLES20.glClearColor(0.09f, 0.11f, 0.18f, 1.0f)
        } else {
            GLES20.glClearColor(0.16f, 0.22f, 0.28f, 1.0f)
        }
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)
        uploadSunsetUniforms(dusk)

        val h = item.targetHeight
        val focusY = h * 0.48f
        val baseDist = (h * 2.02f).coerceAtLeast(1.75f)
        val dist = baseDist / showcaseState.zoom.coerceIn(0.45f, 2.6f)
        val yawRad = showcaseState.yawDeg * PI / 180.0
        val pitchRad = showcaseState.pitchDeg * PI / 180.0

        val camX = (dist * cos(pitchRad) * sin(yawRad)).toFloat()
        val camY = (focusY + dist * sin(pitchRad)).toFloat()
        val camZ = (dist * cos(pitchRad) * cos(yawRad)).toFloat()

        Matrix.perspectiveM(showcaseProjMatrix, 0, 38f, viewportAspect, 0.10f, 90f)
        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, 0f, focusY, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, showcaseProjMatrix, 0, viewMatrix, 0)

        // Turntable ground shadow + golden reference ring at y = 0
        val pedestalR = (h * 0.56f).coerceIn(0.65f, 2.20f)
        GLES20.glDepthMask(false)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, 0f, 0.005f, 0f)
        Matrix.scaleM(modelMatrix, 0, pedestalR, 1f, pedestalR)
        drawMesh(shadowDiscMesh, modelMatrix, 0.12f, 0.14f, 0.18f, 0.52f, unlit = true)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, 0f, 0.012f, 0f)
        Matrix.scaleM(modelMatrix, 0, pedestalR * 1.06f, 1f, pedestalR * 1.06f)
        drawMesh(ringMesh, modelMatrix, 0.96f, 0.78f, 0.32f, 0.52f, unlit = true)

        GLES20.glDepthMask(true)
        val glbModel = when (item) {
            ShowcaseModelItem.SHEPHERD -> shepherdGlbModel
            ShowcaseModelItem.WOLF -> wolfGlbModel
            ShowcaseModelItem.DOG -> dogGlbModel
            ShowcaseModelItem.SHEEP -> sheepGlbModel
            ShowcaseModelItem.PINE -> pineGlbModel
            ShowcaseModelItem.STONE -> rockGlbModel
            ShowcaseModelItem.FENCE -> fenceGlbModel
            ShowcaseModelItem.GATE -> gateGlbModel
            ShowcaseModelItem.GRASS -> grassGlbModel
            ShowcaseModelItem.HORN -> hornGlbModel
        }

        if (glbModel != null) {
            val animEnabled = showcaseState.animateModel && item.hasAnimation
            val animMode = if (!animEnabled) {
                ANIM_NONE
            } else {
                when (item) {
                    ShowcaseModelItem.SHEPHERD -> ANIM_SHEPHERD
                    ShowcaseModelItem.WOLF -> ANIM_WOLF
                    ShowcaseModelItem.DOG -> ANIM_DOG
                    ShowcaseModelItem.SHEEP -> ANIM_SHEEP
                    ShowcaseModelItem.PINE, ShowcaseModelItem.GRASS -> ANIM_PINE
                    else -> ANIM_NONE
                }
            }
            val animPhase = if (animEnabled) showcaseElapsedSec * 5.2f else 0f
            val animSpeed = if (animEnabled) 0.72f else 0f

            Matrix.setIdentityM(modelMatrix, 0)
            drawGlbModel(
                model = glbModel,
                modelMat = modelMatrix,
                tintR = 1f,
                tintG = 1f,
                tintB = 1f,
                alpha = 1f,
                rimStrength = 0.20f,
                animMode = animMode,
                animPhase = animPhase,
                animSpeed = animSpeed
            )
        }

        showcaseState.consumePendingCapture()?.let { callback ->
            val captured = captureShowcaseFramebuffer()
            callback(captured)
        }
    }

    private fun captureShowcaseFramebuffer(): Bitmap? {
        val w = viewportWidth
        val h = viewportHeight
        if (w <= 0 || h <= 0) return null
        return runCatching {
            val raw = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
            GLES20.glFinish()
            GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, raw)
            raw.rewind()
            val bytes = ByteArray(w * h * 4)
            raw.get(bytes)

            val pixels = IntArray(w * h)
            for (y in 0 until h) {
                val srcRow = (h - 1 - y) * w * 4
                val dstRow = y * w
                for (x in 0 until w) {
                    val s = srcRow + x * 4
                    val r = bytes[s].toInt() and 0xFF
                    val g = bytes[s + 1].toInt() and 0xFF
                    val b = bytes[s + 2].toInt() and 0xFF
                    pixels[dstRow + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        }.getOrNull()
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun createShaderProgram(vertexSrc: String, fragmentSrc: String): Int {
        val vShader = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vShader)
        GLES20.glAttachShader(prog, fShader)
        GLES20.glLinkProgram(prog)
        GLES20.glDeleteShader(vShader)
        GLES20.glDeleteShader(fShader)
        return prog
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        return shader
    }

    companion object {
        private const val ANIM_NONE = 0
        private const val ANIM_SHEPHERD = 1
        private const val ANIM_DOG = 2
        private const val ANIM_WOLF = 3
        private const val ANIM_PINE = 4
        private const val ANIM_SHEEP = 5

        private const val VERTEX_SHADER = """
            uniform mat4 uMvpMatrix;
            uniform mat4 uModelMatrix;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            attribute vec3 aColor;
            varying vec3 vNormalWorld;
            varying vec3 vColor;
            void main() {
                gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
                vNormalWorld = normalize((uModelMatrix * vec4(aNormal, 0.0)).xyz);
                vColor = aColor;
            }
        """

        private const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform vec4 uTintColor;
            uniform float uUnlit;
            uniform float uRimStrength;
            uniform vec3 uSunDir;
            uniform vec3 uSunColor;
            uniform vec3 uSkyTop;
            uniform vec3 uSkyBottom;
            varying vec3 vNormalWorld;
            varying vec3 vColor;
            void main() {
                vec3 baseColor = vColor * uTintColor.rgb;
                if (uUnlit > 0.5) {
                    gl_FragColor = vec4(baseColor, uTintColor.a);
                    return;
                }
                vec3 sunDir = normalize(uSunDir);
                vec3 n = normalize(vNormalWorld);
                float ndl = max(dot(n, sunDir), 0.0);
                float hemi = n.y * 0.5 + 0.5;
                vec3 skyFill = mix(uSkyBottom, uSkyTop, hemi);
                vec3 sunLight = uSunColor * ndl * 0.78;
                // Subtle top-down Fresnel silhouette rim lift on active characters for instant readability
                float rim = pow(clamp(1.0 - max(n.y, 0.0), 0.0, 1.0), 1.8) * uRimStrength;
                vec3 rimGlow = (uSkyTop * 0.55 + uSunColor * 0.45) * rim;
                vec3 litColor = baseColor * (skyFill * 0.80 + sunLight) + rimGlow;
                gl_FragColor = vec4(litColor, uTintColor.a);
            }
        """

        private const val GLB_VERTEX_SHADER = """
            uniform mat4 uMvpMatrix;
            uniform mat4 uModelMatrix;
            uniform float uAnimEnabled;
            uniform float uAnimPhase;
            uniform float uAnimSpeed;
            uniform float uIdleTime;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            attribute vec2 aTexCoord;
            attribute vec3 aColor;
            attribute vec4 aAnimData;
            varying vec3 vNormalWorld;
            varying vec2 vTexCoord;
            varying vec3 vVertexColor;
            varying vec3 vLocalPos;
            varying float vMatId;

            vec3 rotateAroundPivotX(vec3 p, vec3 pivot, float angle) {
                vec3 d = p - pivot;
                float c = cos(angle);
                float s = sin(angle);
                return pivot + vec3(d.x, d.y * c - d.z * s, d.y * s + d.z * c);
            }

            void main() {
                vec3 pos = aPosition;
                vec3 norm = aNormal;

                if (uAnimEnabled > 0.5) {
                    float zone = aAnimData.x;
                    float w = aAnimData.y;
                    float det = aAnimData.z;
                    float spd = clamp(uAnimSpeed, 0.0, 1.35);

                    if (uAnimEnabled < 1.5) {
                        // Mode 1: Shepherd & Chestnut Horse (4-beat gallop, flowing tail, head nod, cloak flutter)
                        float breath = sin(uIdleTime * 2.2) * (1.0 - min(spd, 1.0) * 0.65);

                        if (zone > 0.5 && zone < 4.5) {
                            float phaseOffset = 0.0;
                            vec3 pivot = vec3(0.0, 0.96, 0.40);
                            if (zone > 1.5 && zone < 2.5) {
                                phaseOffset = 0.85;
                            } else if (zone > 2.5 && zone < 3.5) {
                                phaseOffset = 3.14159;
                                pivot = vec3(0.0, 0.98, -0.68);
                            } else if (zone > 3.5) {
                                phaseOffset = 3.98;
                                pivot = vec3(0.0, 0.98, -0.68);
                            }
                            float stride = sin(uAnimPhase + phaseOffset);
                            float angle = stride * 0.54 * spd * w;
                            pos = rotateAroundPivotX(pos, pivot, angle);
                            float lift = max(0.0, cos(uAnimPhase + phaseOffset)) * 0.11 * spd * det;
                            pos.y += lift;
                        } else if (zone > 4.5 && zone < 5.5) {
                            vec3 pivot = vec3(0.0, 1.38, -0.88);
                            float liftAngle = (-0.28 * spd + sin(uAnimPhase * 1.0) * 0.14 * spd) * w;
                            pos = rotateAroundPivotX(pos, pivot, liftAngle);
                            float swish = sin(uIdleTime * 2.9 + uAnimPhase * 0.65) * (0.08 + 0.11 * spd) * w;
                            pos.x += swish;
                        } else if (zone > 5.5 && zone < 6.5) {
                            vec3 pivot = vec3(0.0, 1.44, 0.52);
                            float nod = (sin(uAnimPhase - 0.55) * 0.16 * spd + breath * 0.045) * w;
                            pos = rotateAroundPivotX(pos, pivot, nod);
                            pos.y += breath * 0.018 * w;
                        } else if (zone > 6.5) {
                            vec3 pivot = vec3(0.0, 1.56, -0.10);
                            float lean = (0.14 * spd + sin(uAnimPhase - 0.3) * 0.055 * spd + breath * 0.025) * w;
                            pos = rotateAroundPivotX(pos, pivot, lean);
                            pos.y += breath * 0.020 * w;
                            float flutter = sin(uIdleTime * 10.5 + aPosition.x * 7.0) * 0.045 * spd * det;
                            pos.z -= (0.08 * spd * det) + flutter * 0.4;
                            pos.x += flutter;
                        } else {
                            pos.y += breath * 0.016 * smoothstep(0.75, 1.45, pos.y);
                        }
                    } else if (uAnimEnabled < 2.5) {
                        // Mode 2: Border Collie Dog (bounding 4-leg stride, happy nonstop tail wag, perky head/ears)
                        float pant = sin(uIdleTime * 4.2) * (1.0 - min(spd, 1.0) * 0.55);

                        if (zone > 0.5 && zone < 4.5) {
                            float phaseOffset = 0.0;
                            vec3 pivot = vec3(0.0, 0.48, 0.24);
                            if (zone > 1.5 && zone < 2.5) {
                                phaseOffset = 0.65;
                            } else if (zone > 2.5 && zone < 3.5) {
                                phaseOffset = 3.14159;
                                pivot = vec3(0.0, 0.48, -0.32);
                            } else if (zone > 3.5) {
                                phaseOffset = 3.78;
                                pivot = vec3(0.0, 0.48, -0.32);
                            }
                            float stride = sin(uAnimPhase + phaseOffset);
                            float angle = stride * 0.64 * spd * w;
                            pos = rotateAroundPivotX(pos, pivot, angle);
                            float lift = max(0.0, cos(uAnimPhase + phaseOffset)) * 0.08 * spd * det;
                            pos.y += lift;
                        } else if (zone > 4.5 && zone < 5.5) {
                            // Cheerful rapid tail wag even at idle, lifting horizontally when sprinting
                            vec3 pivot = vec3(0.0, 0.44, -0.40);
                            float liftAngle = (-0.28 - 0.34 * spd + sin(uAnimPhase) * 0.14 * spd) * w;
                            pos = rotateAroundPivotX(pos, pivot, liftAngle);
                            float wag = sin(uIdleTime * (8.2 + spd * 5.0)) * (0.085 + 0.065 * spd) * w;
                            pos.x += wag;
                        } else if (zone > 5.5 && zone < 6.5) {
                            // Alert head bob, happy pant & perky ear bounce
                            vec3 pivot = vec3(0.0, 0.68, 0.18);
                            float nod = (sin(uAnimPhase - 0.45) * 0.14 * spd + pant * 0.05) * w;
                            pos = rotateAroundPivotX(pos, pivot, nod);
                            pos.y += (pant * 0.012 + abs(sin(uAnimPhase)) * 0.028 * spd * det) * w;
                        } else {
                            pos.y += pant * 0.012 * smoothstep(0.32, 0.72, pos.y);
                        }
                    } else if (uAnimEnabled < 3.5) {
                        // Mode 3: Alpine Timber Wolf (wide predatory lope, streaming tail, prowling snout lunge)
                        float breath = sin(uIdleTime * 2.8) * (1.0 - min(spd, 1.0) * 0.60);

                        if (zone > 0.5 && zone < 4.5) {
                            float phaseOffset = 0.0;
                            vec3 pivot = vec3(0.0, 0.56, 0.30);
                            if (zone > 1.5 && zone < 2.5) {
                                phaseOffset = 0.55;
                            } else if (zone > 2.5 && zone < 3.5) {
                                phaseOffset = 3.14159;
                                pivot = vec3(0.0, 0.56, -0.35);
                            } else if (zone > 3.5) {
                                phaseOffset = 3.68;
                                pivot = vec3(0.0, 0.56, -0.35);
                            }
                            float stride = sin(uAnimPhase + phaseOffset);
                            float angle = stride * 0.68 * spd * w;
                            pos = rotateAroundPivotX(pos, pivot, angle);
                            float lift = max(0.0, cos(uAnimPhase + phaseOffset)) * 0.095 * spd * det;
                            pos.y += lift;
                        } else if (zone > 4.5 && zone < 5.5) {
                            // Bushy predator tail streams straight out behind while hunting
                            vec3 pivot = vec3(0.0, 0.52, -0.47);
                            float stream = (-0.42 * spd + sin(uAnimPhase * 0.9) * 0.14 * spd) * w;
                            pos = rotateAroundPivotX(pos, pivot, stream);
                            float whip = sin(uIdleTime * 3.1 + uAnimPhase * 0.5) * (0.045 + 0.075 * spd) * w;
                            pos.x += whip;
                        } else if (zone > 5.5 && zone < 6.5) {
                            // Low predatory prowl dip & forward snout lunge
                            vec3 pivot = vec3(0.0, 0.78, 0.26);
                            float prowl = (0.12 * spd + sin(uAnimPhase - 0.5) * 0.16 * spd + breath * 0.045) * w;
                            pos = rotateAroundPivotX(pos, pivot, prowl);
                            pos.z += 0.045 * spd * det;
                            pos.y += breath * 0.015 * w;
                        } else {
                            pos.y += breath * 0.014 * smoothstep(0.40, 0.88, pos.y);
                        }
                    } else if (uAnimEnabled < 4.5) {
                        // Mode 4: Alpine Pine & Meadow Grass gentle asynchronous mountain breeze sway
                        float breezeX = sin(uIdleTime * 1.45 + uAnimPhase) * 0.13 * w;
                        float breezeZ = cos(uIdleTime * 1.15 + uAnimPhase * 1.37) * 0.085 * w;
                        float tipFlutter = sin(uIdleTime * 3.2 + uAnimPhase + aPosition.y * 2.0) * 0.025 * det * w;
                        pos.x += breezeX + tipFlutter;
                        pos.z += breezeZ;
                    } else if (uAnimEnabled < 5.5) {
                        // Mode 5: Alpine Sheep (bouncy 4-leg hop, cute nodding head, floppy ears & calm grazing breath)
                        float breath = sin(uIdleTime * 2.6 + uAnimPhase * 0.2) * (1.0 - min(spd, 1.0) * 0.65);

                        if (zone > 0.5 && zone < 4.5) {
                            float phaseOffset = 0.0;
                            vec3 pivot = vec3(0.0, 0.32, 0.16);
                            if (zone > 1.5 && zone < 2.5) {
                                phaseOffset = 0.55;
                            } else if (zone > 2.5 && zone < 3.5) {
                                phaseOffset = 3.14159;
                                pivot = vec3(0.0, 0.32, -0.28);
                            } else if (zone > 3.5) {
                                phaseOffset = 3.68;
                                pivot = vec3(0.0, 0.32, -0.28);
                            }
                            float stride = sin(uAnimPhase + phaseOffset);
                            float angle = stride * 0.62 * spd * w;
                            pos = rotateAroundPivotX(pos, pivot, angle);
                            float lift = max(0.0, cos(uAnimPhase + phaseOffset)) * 0.065 * spd * det;
                            pos.y += lift;
                        } else if (zone > 4.5 && zone < 5.5) {
                            // Cute head bob & floppy bouncing ears
                            vec3 pivot = vec3(0.0, 0.62, 0.30);
                            float nod = (sin(uAnimPhase - 0.35) * 0.15 * spd + breath * 0.065) * w;
                            pos = rotateAroundPivotX(pos, pivot, nod);
                            pos.y += abs(sin(uAnimPhase)) * 0.042 * spd * det;
                        } else {
                            // Soft fluffy fleece bounce & breathing
                            pos.y += breath * 0.015 * smoothstep(0.28, 0.85, pos.y);
                        }
                    }
                }

                gl_Position = uMvpMatrix * vec4(pos, 1.0);
                vNormalWorld = normalize((uModelMatrix * vec4(norm, 0.0)).xyz);
                vTexCoord = aTexCoord;
                vVertexColor = aColor;
                vLocalPos = aPosition;
                vMatId = aAnimData.w;
            }
        """

        private const val GLB_FRAGMENT_SHADER = """
            precision mediump float;
            uniform vec4 uTintColor;
            uniform float uUseTexture;
            uniform sampler2D uTexture;
            uniform float uRimStrength;
            uniform vec3 uSunDir;
            uniform vec3 uSunColor;
            uniform vec3 uSkyTop;
            uniform vec3 uSkyBottom;
            varying vec3 vNormalWorld;
            varying vec2 vTexCoord;
            varying vec3 vVertexColor;
            varying vec3 vLocalPos;
            varying float vMatId;
            void main() {
                vec4 texSample = vec4(1.0);
                if (uUseTexture > 0.5) {
                    texSample = texture2D(uTexture, vTexCoord);
                }
                vec3 baseColor = texSample.rgb * vVertexColor * uTintColor.rgb;
                float outAlpha = texSample.a * uTintColor.a;

                // Emissive glowing amber predator eyes & corral gate lanterns (matId == 5) stay bright even in twilight!
                if (vMatId > 4.5 && vMatId < 5.5) {
                    gl_FragColor = vec4(clamp(baseColor * 1.12, 0.0, 1.0), outAlpha);
                    return;
                }

                vec3 sunDir = normalize(uSunDir);
                vec3 n = normalize(vNormalWorld);
                float ndl = max(dot(n, sunDir), 0.0);
                float hemi = n.y * 0.5 + 0.5;
                vec3 skyFill = mix(uSkyBottom, uSkyTop, hemi);
                vec3 sunLight = uSunColor * ndl * 0.84;

                // Material specular sheen (works with both PNG textures and procedural vertex colors);
                // procedural RGB color grain only applies when no PNG texture is bound.
                float specBoost = 0.0;
                if (vMatId > 0.5 && vMatId < 1.5) {
                    if (uUseTexture < 0.5) {
                        float coat = sin(vLocalPos.x * 38.0 + vLocalPos.z * 22.0) * 0.028;
                        baseColor *= (1.0 + coat);
                    }
                    vec3 halfVec = normalize(sunDir + vec3(0.0, 0.82, 0.57));
                    specBoost = pow(max(dot(n, halfVec), 0.0), 18.0) * 0.16;
                } else if (vMatId > 1.5 && vMatId < 2.5) {
                    if (uUseTexture < 0.5) {
                        float weave = sin(vLocalPos.x * 52.0) * sin(vLocalPos.y * 52.0) * 0.035;
                        baseColor *= (1.0 + weave);
                    }
                } else if (vMatId > 2.5 && vMatId < 3.5) {
                    vec3 halfVec = normalize(sunDir + vec3(0.0, 0.82, 0.57));
                    specBoost = pow(max(dot(n, halfVec), 0.0), 26.0) * 0.42;
                } else if (vMatId > 3.5 && vMatId < 4.5) {
                    if (uUseTexture < 0.5) {
                        float mineral = sin(vLocalPos.x * 29.0 + vLocalPos.y * 31.0) * cos(vLocalPos.z * 27.0) * 0.055;
                        baseColor *= (1.0 + mineral);
                    }
                } else if (vMatId > 5.5 && vMatId < 6.5) {
                    if (uUseTexture < 0.5) {
                        float needles = sin(vLocalPos.x * 26.0 + vLocalPos.y * 22.0) * cos(vLocalPos.z * 26.0) * 0.055;
                        baseColor *= (1.0 + needles);
                    }
                } else if (vMatId > 6.5) {
                    vec3 halfVec = normalize(sunDir + vec3(0.0, 0.82, 0.57));
                    specBoost = pow(max(dot(n, halfVec), 0.0), 22.0) * 0.28;
                }

                float rim = pow(clamp(1.0 - max(n.y, 0.0), 0.0, 1.0), 1.8) * uRimStrength;
                vec3 rimGlow = (uSkyTop * 0.55 + uSunColor * 0.45) * rim;
                vec3 litColor = baseColor * (skyFill * 0.80 + sunLight) + uSunColor * specBoost + rimGlow;
                gl_FragColor = vec4(litColor, outAlpha);
            }
        """
    }
}
