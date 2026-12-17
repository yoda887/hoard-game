package com.example.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.game.gl.ModelShowcaseState
import com.example.game.gl.SavedModelScreenshot
import com.example.game.gl.ShowcaseCameraPreset
import com.example.game.gl.ShowcaseModelItem
import com.example.game.gl.ShowcaseScreenshotSaver
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.MeadowForest
import com.example.ui.theme.ParchmentCream
import com.example.ui.theme.ParchmentWarm
import com.example.ui.theme.TimberDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/**
 * Temporary interactive 3D Model Showcase overlay:
 * - Drag anywhere to orbit 360 deg / tilt, pinch or tap +/- to zoom in close
 * - 1-tap canonical camera poses (3/4, Front, Side, Back, Top)
 * - Clean HUD-free PNG screenshots (current angle OR automatic 4-view turnaround sheet) saved to Pictures/Pastukh3D/
 * - In-app lightbox preview of captured screenshots
 */
@Composable
fun ModelShowcaseOverlay(
    showcaseState: ModelShowcaseState,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedIdx by remember { mutableIntStateOf(showcaseState.selectedIndex) }
    var activePreset by remember { mutableStateOf<ShowcaseCameraPreset?>(ShowcaseCameraPreset.THREE_QUARTER) }
    var autoRotate by remember { mutableStateOf(showcaseState.autoRotate) }
    var animateModel by remember { mutableStateOf(showcaseState.animateModel) }
    var duskLighting by remember { mutableStateOf(showcaseState.duskLighting) }
    var isCapturing by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var galleryIndex by remember { mutableStateOf<Int?>(null) }
    val capturedShots = remember { mutableStateListOf<SavedModelScreenshot>() }
    val shutterFlash = remember { Animatable(0f) }

    BackHandler {
        if (galleryIndex != null) {
            galleryIndex = null
        } else {
            onDismiss()
        }
    }

    DisposableEffect(showcaseState) {
        showcaseState.active = true
        onDispose {
            showcaseState.active = false
        }
    }

    LaunchedEffect(statusBanner) {
        if (statusBanner != null && !isCapturing) {
            delay(2800L)
            statusBanner = null
        }
    }

    val models = ShowcaseModelItem.all
    val current = models[selectedIdx.coerceIn(0, models.lastIndex)]
    val savedTemplate = stringResource(R.string.viewer_saved_banner)
    val capturingFourMsg = stringResource(R.string.viewer_capturing_four)
    val failedMsg = stringResource(R.string.viewer_capture_failed)

    fun selectModel(index: Int) {
        val wrapped = ((index % models.size) + models.size) % models.size
        selectedIdx = wrapped
        showcaseState.selectedIndex = wrapped
        showcaseState.resetCamera()
        activePreset = ShowcaseCameraPreset.THREE_QUARTER
    }

    fun applyPosePreset(preset: ShowcaseCameraPreset) {
        autoRotate = false
        showcaseState.autoRotate = false
        showcaseState.applyPreset(preset)
        activePreset = preset
    }

    suspend fun captureSingleFrame(): Bitmap? = withTimeoutOrNull(2000L) {
        suspendCancellableCoroutine { cont ->
            showcaseState.requestCapture { bmp ->
                if (cont.isActive) cont.resume(bmp)
            }
        }
    }

    suspend fun flashShutter() {
        shutterFlash.snapTo(0.75f)
        shutterFlash.animateTo(0f, animationSpec = tween(durationMillis = 220))
    }

    fun takeCurrentAngleScreenshot() {
        if (isCapturing) return
        isCapturing = true
        scope.launch {
            try {
                val bmp = captureSingleFrame()
                if (bmp == null) {
                    statusBanner = failedMsg
                    return@launch
                }
                launch { flashShutter() }
                val yawInt = ((showcaseState.yawDeg % 360f) + 360f).roundToInt() % 360
                val poseSlug = activePreset?.fileSlug ?: "yaw${yawInt}"
                val poseLabel = activePreset?.label ?: "${yawInt}°"
                val saved = withContext(Dispatchers.IO) {
                    ShowcaseScreenshotSaver.savePng(context, bmp, current.fileSlug, poseSlug)
                }
                saved.onSuccess { (fileName, location) ->
                    capturedShots.add(
                        0,
                        SavedModelScreenshot(
                            displayName = fileName,
                            savedLocation = location,
                            bitmap = bmp,
                            poseLabel = "${current.displayName} · $poseLabel"
                        )
                    )
                    if (capturedShots.size > 24) {
                        capturedShots.removeAt(capturedShots.lastIndex)
                    }
                    statusBanner = String.format(savedTemplate, location)
                }.onFailure {
                    statusBanner = failedMsg
                }
            } finally {
                isCapturing = false
            }
        }
    }

    fun takeFourAngleTurnaroundSheet() {
        if (isCapturing) return
        isCapturing = true
        statusBanner = capturingFourMsg
        scope.launch {
            val savedAuto = showcaseState.autoRotate
            val savedYaw = showcaseState.yawDeg
            val savedPitch = showcaseState.pitchDeg
            try {
                showcaseState.autoRotate = false
                autoRotate = false
                val sequence = listOf(
                    ShowcaseCameraPreset.FRONT,
                    ShowcaseCameraPreset.RIGHT,
                    ShowcaseCameraPreset.BACK,
                    ShowcaseCameraPreset.THREE_QUARTER
                )
                val frames = mutableListOf<Pair<String, Bitmap>>()
                for (preset in sequence) {
                    showcaseState.applyPreset(preset)
                    // Wait 2 render frames so the GL thread renders the exact new angle cleanly
                    delay(45L)
                    val bmp = captureSingleFrame()
                    if (bmp != null) {
                        frames.add(preset.label to bmp)
                    }
                }
                if (frames.size < 4) {
                    statusBanner = failedMsg
                    return@launch
                }
                launch { flashShutter() }
                val sheetBmp = withContext(Dispatchers.Default) {
                    ShowcaseScreenshotSaver.composeFourViewSheet(frames, current.displayName)
                }
                val saved = withContext(Dispatchers.IO) {
                    ShowcaseScreenshotSaver.savePng(context, sheetBmp, current.fileSlug, "4views")
                }
                saved.onSuccess { (fileName, location) ->
                    capturedShots.add(
                        0,
                        SavedModelScreenshot(
                            displayName = fileName,
                            savedLocation = location,
                            bitmap = sheetBmp,
                            poseLabel = "${current.displayName} · 4 ракурса"
                        )
                    )
                    if (capturedShots.size > 24) {
                        capturedShots.removeAt(capturedShots.lastIndex)
                    }
                    statusBanner = String.format(savedTemplate, location)
                }.onFailure {
                    statusBanner = failedMsg
                }
            } finally {
                showcaseState.yawDeg = savedYaw
                showcaseState.pitchDeg = savedPitch
                showcaseState.autoRotate = savedAuto
                autoRotate = savedAuto
                isCapturing = false
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(showcaseState) {
                detectTransformGestures { _, pan, zoom, _ ->
                    if (isCapturing) return@detectTransformGestures
                    if (pan.x != 0f || pan.y != 0f) {
                        if (showcaseState.autoRotate) {
                            autoRotate = false
                            showcaseState.autoRotate = false
                        }
                        activePreset = null
                        showcaseState.dragBy(pan.x, pan.y)
                    }
                    if (zoom != 1f) {
                        showcaseState.zoomBy(zoom)
                    }
                }
            }
    ) {
        // Top HUD bar: model name, hint, lighting/animation/turntable toggles & close
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                color = TimberDark.copy(alpha = 0.82f),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.5.dp, AmberGlow.copy(alpha = 0.55f))
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Text(
                        text = "${current.displayName}  (${selectedIdx + 1}/${models.size})",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 17.sp
                        ),
                        color = ParchmentCream
                    )
                    Text(
                        text = "${current.assetName} · ${stringResource(R.string.model_viewer_hint)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ParchmentWarm.copy(alpha = 0.85f)
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ShowcaseIconToggle(
                    icon = Icons.Filled.Autorenew,
                    contentDescription = stringResource(R.string.cd_viewer_autorotate),
                    active = autoRotate,
                    tag = "viewer_autorotate_button",
                    onClick = {
                        autoRotate = !autoRotate
                        showcaseState.autoRotate = autoRotate
                    }
                )
                if (current.hasAnimation) {
                    ShowcaseIconToggle(
                        icon = if (animateModel) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = stringResource(R.string.cd_viewer_animate),
                        active = animateModel,
                        tag = "viewer_animate_button",
                        onClick = {
                            animateModel = !animateModel
                            showcaseState.animateModel = animateModel
                        }
                    )
                }
                ShowcaseIconToggle(
                    icon = if (duskLighting) Icons.Filled.NightsStay else Icons.Filled.WbSunny,
                    contentDescription = stringResource(R.string.cd_viewer_lighting),
                    active = duskLighting,
                    tag = "viewer_lighting_button",
                    onClick = {
                        duskLighting = !duskLighting
                        showcaseState.duskLighting = duskLighting
                    }
                )
                ShowcaseIconToggle(
                    icon = Icons.Filled.Refresh,
                    contentDescription = stringResource(R.string.cd_viewer_reset),
                    active = false,
                    tag = "viewer_reset_button",
                    onClick = {
                        showcaseState.resetCamera()
                        activePreset = ShowcaseCameraPreset.THREE_QUARTER
                    }
                )
                Surface(
                    color = Color(0xCC7B261C),
                    shape = CircleShape,
                    border = BorderStroke(1.5.dp, AmberGlow.copy(alpha = 0.7f))
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("viewer_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.btn_close),
                            tint = ParchmentCream,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }

        // Left side: Prev model + Screenshot Camera + 4-View Sheet + Latest Shot Thumbnail
        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(start = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                color = TimberDark.copy(alpha = 0.74f),
                shape = CircleShape,
                border = BorderStroke(1.4.dp, AmberGlow.copy(alpha = 0.5f))
            ) {
                IconButton(
                    onClick = { selectModel(selectedIdx - 1) },
                    modifier = Modifier.testTag("viewer_prev_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = stringResource(R.string.cd_viewer_prev),
                        tint = ParchmentCream,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            // Single-pose crisp PNG screenshot button
            Surface(
                color = if (isCapturing) Color(0xCC7D6022) else Color(0xFFE6A21E),
                shape = CircleShape,
                border = BorderStroke(1.8.dp, ParchmentCream.copy(alpha = 0.9f))
            ) {
                IconButton(
                    onClick = { takeCurrentAngleScreenshot() },
                    enabled = !isCapturing,
                    modifier = Modifier.testTag("viewer_capture_single_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PhotoCamera,
                        contentDescription = stringResource(R.string.cd_viewer_capture_single),
                        tint = Color(0xFF3A1D06),
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            // Automatic 4-angle turnaround sheet button
            Surface(
                onClick = { takeFourAngleTurnaroundSheet() },
                enabled = !isCapturing,
                color = TimberDark.copy(alpha = 0.84f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.4.dp, AmberGlow.copy(alpha = 0.65f)),
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("viewer_capture_four_button")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Filled.GridView,
                        contentDescription = stringResource(R.string.cd_viewer_capture_four),
                        tint = AmberGlow,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.viewer_capture_four_short),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 10.sp
                        ),
                        color = ParchmentCream
                    )
                }
            }

            // Latest captured shot thumbnail -> opens full-screen in-app shot viewer
            if (capturedShots.isNotEmpty()) {
                val latest = capturedShots.first()
                Surface(
                    onClick = { galleryIndex = 0 },
                    color = TimberDark,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.6.dp, AmberGlow),
                    modifier = Modifier.testTag("viewer_gallery_thumb_button")
                ) {
                    Box(modifier = Modifier.size(50.dp)) {
                        Image(
                            bitmap = latest.bitmap.asImageBitmap(),
                            contentDescription = stringResource(R.string.cd_viewer_gallery),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Surface(
                            color = Color(0xDD1A1109),
                            shape = CircleShape,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(2.dp)
                        ) {
                            Text(
                                text = capturedShots.size.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 10.sp
                                ),
                                color = AmberGlow,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }
        }

        // Right side: Next arrow + Zoom +/- stack
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(end = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                color = TimberDark.copy(alpha = 0.74f),
                shape = CircleShape,
                border = BorderStroke(1.4.dp, AmberGlow.copy(alpha = 0.5f))
            ) {
                IconButton(
                    onClick = { selectModel(selectedIdx + 1) },
                    modifier = Modifier.testTag("viewer_next_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.cd_viewer_next),
                        tint = ParchmentCream,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Surface(
                color = TimberDark.copy(alpha = 0.74f),
                shape = CircleShape,
                border = BorderStroke(1.4.dp, AmberGlow.copy(alpha = 0.45f))
            ) {
                IconButton(
                    onClick = { showcaseState.zoomBy(1.25f) },
                    modifier = Modifier.testTag("viewer_zoom_in_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = stringResource(R.string.cd_viewer_zoom_in),
                        tint = ParchmentCream,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Surface(
                color = TimberDark.copy(alpha = 0.74f),
                shape = CircleShape,
                border = BorderStroke(1.4.dp, AmberGlow.copy(alpha = 0.45f))
            ) {
                IconButton(
                    onClick = { showcaseState.zoomBy(0.80f) },
                    modifier = Modifier.testTag("viewer_zoom_out_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Remove,
                        contentDescription = stringResource(R.string.cd_viewer_zoom_out),
                        tint = ParchmentCream,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        // Bottom dock: status toast + quick pose presets + all 10 models strip
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedVisibility(
                visible = statusBanner != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    color = Color(0xDD1A2F1F),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.2.dp, AmberGlow.copy(alpha = 0.7f))
                ) {
                    Text(
                        text = statusBanner.orEmpty(),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = ParchmentCream,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            // Quick camera angle presets for crisp multi-pose screenshots
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(ShowcaseCameraPreset.all) { _, preset ->
                    val isPresetActive = activePreset == preset && !autoRotate
                    Surface(
                        onClick = { applyPosePreset(preset) },
                        color = if (isPresetActive) MeadowForest.copy(alpha = 0.92f) else TimberDark.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            width = 1.2.dp,
                            color = if (isPresetActive) AmberGlow else AmberGlow.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("viewer_pose_${preset.fileSlug}")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = ParchmentCream
                            )
                        }
                    }
                }
            }

            // All 10 models strip
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                itemsIndexed(models) { idx, item ->
                    val isSelected = idx == selectedIdx
                    Surface(
                        onClick = { selectModel(idx) },
                        color = if (isSelected) Color(0xFFE6A21E) else TimberDark.copy(alpha = 0.80f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            width = if (isSelected) 2.dp else 1.2.dp,
                            color = if (isSelected) ParchmentCream else AmberGlow.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier.testTag("viewer_model_chip_${item.name.lowercase()}")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = item.displayName,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.ExtraBold
                                ),
                                color = if (isSelected) Color(0xFF3A1D06) else ParchmentCream
                            )
                        }
                    }
                }
            }
        }

        // Camera shutter flash feedback
        if (shutterFlash.value > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = shutterFlash.value))
            )
        }

        // In-app lightbox to inspect captured screenshots right away
        val openIdx = galleryIndex
        if (openIdx != null && capturedShots.isNotEmpty()) {
            val safeIdx = openIdx.coerceIn(0, capturedShots.lastIndex)
            val shot = capturedShots[safeIdx]
            ScreenshotGalleryLightbox(
                shot = shot,
                index = safeIdx,
                total = capturedShots.size,
                onPrev = { galleryIndex = (safeIdx - 1 + capturedShots.size) % capturedShots.size },
                onNext = { galleryIndex = (safeIdx + 1) % capturedShots.size },
                onDelete = {
                    capturedShots.removeAt(safeIdx)
                    galleryIndex = if (capturedShots.isEmpty()) null else safeIdx.coerceAtMost(capturedShots.lastIndex)
                },
                onClose = { galleryIndex = null }
            )
        }
    }
}

@Composable
private fun ScreenshotGalleryLightbox(
    shot: SavedModelScreenshot,
    index: Int,
    total: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xEE10141A))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(14.dp)
    ) {
        Image(
            bitmap = shot.bitmap.asImageBitmap(),
            contentDescription = shot.poseLabel,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 56.dp, horizontal = 52.dp)
        )

        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                color = TimberDark.copy(alpha = 0.88f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.2.dp, AmberGlow.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Text(
                        text = "${shot.poseLabel}  (${index + 1}/$total)",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = ParchmentCream
                    )
                    Text(
                        text = shot.savedLocation,
                        style = MaterialTheme.typography.labelSmall,
                        color = ParchmentWarm.copy(alpha = 0.82f)
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    color = TimberDark.copy(alpha = 0.84f),
                    shape = CircleShape,
                    border = BorderStroke(1.2.dp, AmberGlow.copy(alpha = 0.45f))
                ) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("viewer_gallery_delete_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_viewer_delete_shot),
                            tint = ParchmentCream,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Surface(
                    color = Color(0xCC7B261C),
                    shape = CircleShape,
                    border = BorderStroke(1.4.dp, AmberGlow.copy(alpha = 0.7f))
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("viewer_gallery_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.btn_close),
                            tint = ParchmentCream,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }

        if (total > 1) {
            Surface(
                color = TimberDark.copy(alpha = 0.80f),
                shape = CircleShape,
                border = BorderStroke(1.2.dp, AmberGlow.copy(alpha = 0.5f)),
                modifier = Modifier.align(Alignment.CenterStart)
            ) {
                IconButton(onClick = onPrev, modifier = Modifier.testTag("viewer_gallery_prev_button")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = stringResource(R.string.cd_viewer_prev),
                        tint = ParchmentCream,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            Surface(
                color = TimberDark.copy(alpha = 0.80f),
                shape = CircleShape,
                border = BorderStroke(1.2.dp, AmberGlow.copy(alpha = 0.5f)),
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                IconButton(onClick = onNext, modifier = Modifier.testTag("viewer_gallery_next_button")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.cd_viewer_next),
                        tint = ParchmentCream,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ShowcaseIconToggle(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        color = if (active) MeadowForest.copy(alpha = 0.90f) else TimberDark.copy(alpha = 0.76f),
        shape = CircleShape,
        border = BorderStroke(
            width = 1.4.dp,
            color = if (active) AmberGlow else AmberGlow.copy(alpha = 0.45f)
        )
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.testTag(tag)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = ParchmentCream,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
