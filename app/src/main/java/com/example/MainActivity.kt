package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.MetaLayerReducer
import com.example.data.ValleySocialCatalog
import com.example.game.gl.PastureGLSurfaceView
import com.example.game.model.GamePhase
import com.example.notifications.ShepherdReminderScheduler
import com.example.ui.BrotherhoodOverlay
import com.example.ui.GameHudOverlay
import com.example.ui.GameViewModel
import com.example.ui.ModelShowcaseOverlay
import com.example.ui.PackOpenRevealModal
import com.example.ui.PauseOverlay
import com.example.ui.ResultOverlay
import com.example.ui.StickerAlbumOverlay
import com.example.ui.TitleMenuOverlay
import com.example.ui.WeeklyRhythmOverlay
import com.example.ui.theme.PastukhTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PastukhTheme {
                PastukhApp()
            }
        }
    }
}

@Composable
private fun PastukhApp(
    viewModel: GameViewModel = viewModel()
) {
    val phase by viewModel.phase.collectAsStateWithLifecycle()
    val selectedLevel by viewModel.selectedLevelIndex.collectAsStateWithLifecycle()
    val hud by viewModel.hud.collectAsStateWithLifecycle()
    val isMuted by viewModel.isMuted.collectAsStateWithLifecycle()
    val zoomMode by viewModel.zoomMode.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val lastReward by viewModel.lastVictoryReward.collectAsStateWithLifecycle()
    val cloudStatus by viewModel.cloudStatus.collectAsStateWithLifecycle()
    val showWeeklySheet by viewModel.showWeeklySheet.collectAsStateWithLifecycle()
    val showAlbumSheet by viewModel.showAlbumSheet.collectAsStateWithLifecycle()
    val showBrotherhoodSheet by viewModel.showBrotherhoodSheet.collectAsStateWithLifecycle()
    val lastPackOutcome by viewModel.lastPackOutcome.collectAsStateWithLifecycle()
    val activeEvent by viewModel.activeEvent.collectAsStateWithLifecycle()
    val goldenBlitz by viewModel.goldenBlitz.collectAsStateWithLifecycle()
    val valleyLeague by viewModel.valleyLeague.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Restrained Android 13+ notification permission launcher — ONLY triggered on explicit user opt-in!
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.setRemindersEnabled(granted)
    }

    val onToggleReminders: () -> Unit = {
        if (progress.remindersEnabled) {
            viewModel.setRemindersEnabled(false)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !ShepherdReminderScheduler.hasNotificationPermission(context)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.setRemindersEnabled(true)
        }
    }

    val glView = remember(viewModel.simulation) {
        PastureGLSurfaceView(context, viewModel.simulation)
    }
    var showModelViewer by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, glView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glView.onResume()
                Lifecycle.Event.ON_PAUSE -> {
                    glView.onPause()
                    viewModel.saveActiveRunAndPause()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            glView.onPause()
        }
    }

    BackHandler(enabled = phase == GamePhase.PLAYING) {
        viewModel.pauseGame()
    }

    val hasDailyClaimable = MetaLayerReducer.canClaimSevenDayRewardToday(progress) ||
        activeEvent.milestones.indices.any { idx ->
            (progress.claimedEventMilestonesMask and (1 shl idx)) == 0 &&
                progress.eventPoints >= activeEvent.milestones[idx].pointsRequired
        }
    val totalValleySheep = valleyLeague.sumOf { it.sheepContributed }
    val hasBrotherhoodBadge = goldenBlitz.active ||
        ValleySocialCatalog.chestMilestones.indices.any { idx ->
            (progress.claimedValleyChestMask and (1 shl idx)) == 0 &&
                totalValleySheep >= ValleySocialCatalog.chestMilestones[idx].targetSheep
        }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { glView },
            modifier = Modifier.fillMaxSize()
        )

        if (showModelViewer) {
            ModelShowcaseOverlay(
                showcaseState = glView.showcaseState,
                onDismiss = { showModelViewer = false }
            )
        } else when (phase) {
            GamePhase.MENU -> {
                TitleMenuOverlay(
                    selectedLevel = selectedLevel,
                    progress = progress,
                    isMuted = isMuted,
                    hasDailyClaimable = hasDailyClaimable,
                    hasBrotherhoodBadge = hasBrotherhoodBadge,
                    onToggleMute = viewModel::toggleMute,
                    onOpenWeekly = { viewModel.openWeeklySheet(true) },
                    onOpenAlbum = { viewModel.openAlbumSheet(true) },
                    onOpenBrotherhood = { viewModel.openBrotherhoodSheet(true) },
                    onOpenModelViewer = { showModelViewer = true },
                    onSelectLevel = viewModel::selectLevel,
                    onStartGame = viewModel::startSelectedLevel
                )
            }

            GamePhase.PLAYING -> {
                GameHudOverlay(
                    hud = hud,
                    goldenHornCount = progress.goldenHornCount,
                    swiftGallopCount = progress.swiftGallopCount,
                    onShepherdJoystick = viewModel::setShepherdJoystick,
                    onDogJoystick = viewModel::setDogJoystick,
                    onBark = viewModel::triggerBark,
                    onWhistle = viewModel::triggerWhistle,
                    onGoldenHorn = viewModel::triggerGoldenHorn,
                    onSwiftGallop = viewModel::triggerSwiftGallop,
                    onPause = viewModel::pauseGame
                )
            }

            GamePhase.PAUSED -> {
                PauseOverlay(
                    isMuted = isMuted,
                    zoomMode = zoomMode,
                    progress = progress,
                    cloudStatus = cloudStatus,
                    onToggleMute = viewModel::toggleMute,
                    onCycleCamera = viewModel::cycleCameraZoom,
                    onOpenModelViewer = { showModelViewer = true },
                    onSignInGoogle = { viewModel.signInWithGoogle(context) },
                    onSignOutGoogle = { viewModel.signOutGoogle(context) },
                    onResume = viewModel::resumeGame,
                    onRestart = viewModel::restartLevel,
                    onMenu = viewModel::returnToMenu
                )
            }

            GamePhase.VICTORY -> {
                ResultOverlay(
                    isVictory = true,
                    hud = hud,
                    reward = lastReward,
                    progress = progress,
                    cloudStatus = cloudStatus,
                    onSignInGoogle = { viewModel.signInWithGoogle(context) },
                    onOpenWeekly = { viewModel.openWeeklySheet(true) },
                    onOpenPackFromVictory = { viewModel.openNextCardPack() },
                    onNextLevel = viewModel::startNextLevel,
                    onRestart = viewModel::restartLevel,
                    onMenu = viewModel::returnToMenu
                )
            }

            GamePhase.DEFEAT -> {
                ResultOverlay(
                    isVictory = false,
                    hud = hud,
                    reward = lastReward,
                    progress = progress,
                    cloudStatus = cloudStatus,
                    onSignInGoogle = { viewModel.signInWithGoogle(context) },
                    onOpenWeekly = { viewModel.openWeeklySheet(true) },
                    onOpenPackFromVictory = { viewModel.openNextCardPack() },
                    onNextLevel = viewModel::startNextLevel,
                    onRestart = viewModel::restartLevel,
                    onMenu = viewModel::returnToMenu
                )
            }
        }

        if (showWeeklySheet) {
            WeeklyRhythmOverlay(
                progress = progress,
                activeEvent = activeEvent,
                onClaimSevenDay = viewModel::claimSevenDayReward,
                onClaimEventMilestone = viewModel::claimEventMilestone,
                onToggleReminders = onToggleReminders,
                onDismiss = { viewModel.openWeeklySheet(false) }
            )
        }

        if (showAlbumSheet) {
            StickerAlbumOverlay(
                progress = progress,
                onOpenPack = viewModel::openNextCardPack,
                onOpenVault = viewModel::openStarVault,
                onUseWildSticker = viewModel::useWildStickerOnCard,
                onAdvancePrestige = viewModel::advancePrestigeCycle,
                onDismiss = { viewModel.openAlbumSheet(false) }
            )
        }

        if (showBrotherhoodSheet) {
            BrotherhoodOverlay(
                progress = progress,
                valleyLeague = valleyLeague,
                goldenBlitz = goldenBlitz,
                onClaimChestMilestone = viewModel::claimValleyChestMilestone,
                onExchangeCard = viewModel::exchangeDuplicateCard,
                onDismiss = { viewModel.openBrotherhoodSheet(false) }
            )
        }

        lastPackOutcome?.let { outcome ->
            PackOpenRevealModal(
                outcome = outcome,
                remainingPacks = progress.totalPendingPacks,
                onOpenAnother = { viewModel.openNextCardPack() },
                onDismiss = viewModel::dismissPackOutcome
            )
        }
    }
}
