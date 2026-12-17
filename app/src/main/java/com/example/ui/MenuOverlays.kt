package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.CloudSyncStatus
import com.example.data.PlayerProgress
import com.example.data.VictoryRewardSummary
import com.example.data.WeeklyEventCatalog
import com.example.game.model.CameraZoomMode
import com.example.game.model.DefeatReason
import com.example.game.model.HudSnapshot
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.AmberSun
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.MeadowDeep
import com.example.ui.theme.MeadowForest
import com.example.ui.theme.MeadowLight
import com.example.ui.theme.ParchmentCream
import com.example.ui.theme.ParchmentWarm
import com.example.ui.theme.TimberCard
import com.example.ui.theme.TimberDark
import com.example.ui.theme.TimberFrame
import com.example.ui.theme.TimberOutline
import com.example.ui.theme.TimberSurface
import com.example.ui.theme.WarmOchre
import kotlinx.coroutines.delay

/**
 * Landscape-first Casual Mobile Start Screen (shown to returning players after first victory).
 * Minimal text, 4 progressive levels with star badges, wool coins, and Weekly Rhythm button.
 */
@Composable
fun TitleMenuOverlay(
    selectedLevel: Int,
    progress: PlayerProgress,
    isMuted: Boolean,
    hasDailyClaimable: Boolean,
    hasBrotherhoodBadge: Boolean,
    onToggleMute: () -> Unit,
    onOpenWeekly: () -> Unit,
    onOpenAlbum: () -> Unit,
    onOpenBrotherhood: () -> Unit,
    onOpenModelViewer: () -> Unit,
    onSelectLevel: (Int) -> Unit,
    onStartGame: () -> Unit
) {
    val levelNames = listOf(
        R.string.level_1_name,
        R.string.level_2_name,
        R.string.level_3_name,
        R.string.level_4_name,
        R.string.level_5_name,
        R.string.level_6_name,
        R.string.level_7_name,
        R.string.level_8_name,
        R.string.level_9_name,
        R.string.level_10_name
    )
    val maxUnlocked = progress.unlockedLevel.coerceIn(0, levelNames.lastIndex)
    val todayDone = WeeklyEventCatalog.isTodayCompleted(progress)

    val pulseTransition = rememberInfiniteTransition(label = "cta_pulse")
    val ctaScale by pulseTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.035f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cta_scale"
    )

    Box(modifier = Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(id = R.drawable.img_pasture_hero_1797412932869),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0x8818120B),
                        0.40f to Color(0x2018120B),
                        0.72f to Color(0x5518120B),
                        1.0f to Color(0xD918120B)
                    )
                )
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 14.dp)
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 2.dp)
            ) {
                Text(
                    text = stringResource(R.string.app_name).uppercase(),
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 36.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.5.sp,
                        shadow = Shadow(
                            color = Color(0xEE140C05),
                            offset = Offset(0f, 5f),
                            blurRadius = 12f
                        )
                    ),
                    color = ParchmentCream
                )
                if (progress.woolCoins > 0) {
                    Text(
                        text = "${progress.woolCoins} шерсти · ${progress.goldenHornCount} рог · ${progress.swiftGallopCount} галоп",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            shadow = Shadow(Color(0xEE140E08), Offset(0f, 2f), 6f)
                        ),
                        color = ParchmentWarm
                    )
                }
            }

            // Casual 2D medallions for meta hubs + clean wood-and-gold vector sound toggle
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.align(Alignment.TopEnd)
            ) {
                if (progress.firstVictoryDone) {
                    CasualMedallionButton(
                        imageRes = R.drawable.ui_icon_weekly_1797477573434,
                        contentDescription = stringResource(R.string.cd_weekly_events),
                        borderColor = if (todayDone && !hasDailyClaimable) MeadowLight else AmberGlow,
                        tag = "title_weekly_button",
                        size = 50.dp,
                        showDot = hasDailyClaimable,
                        onClick = onOpenWeekly
                    )
                    CasualMedallionButton(
                        imageRes = R.drawable.ui_icon_album_1797477578606,
                        contentDescription = stringResource(R.string.cd_sticker_album),
                        borderColor = AmberGlow,
                        tag = "title_album_button",
                        size = 50.dp,
                        showDot = progress.totalPendingPacks > 0 || progress.wildStickers > 0,
                        onClick = onOpenAlbum
                    )
                    CasualMedallionButton(
                        imageRes = R.drawable.ui_icon_brotherhood_1797477575900,
                        contentDescription = stringResource(R.string.cd_brotherhood),
                        borderColor = MeadowLight,
                        tag = "title_brotherhood_button",
                        size = 50.dp,
                        showDot = hasBrotherhoodBadge,
                        onClick = onOpenBrotherhood
                    )
                }
                Surface(
                    color = TimberDark.copy(alpha = 0.78f),
                    shape = CircleShape,
                    border = BorderStroke(1.5.dp, AmberGlow.copy(alpha = 0.70f))
                ) {
                    IconButton(
                        onClick = onOpenModelViewer,
                        modifier = Modifier.testTag("title_model_viewer_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ViewInAr,
                            contentDescription = stringResource(R.string.cd_model_viewer),
                            tint = AmberGlow,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Surface(
                    color = TimberDark.copy(alpha = 0.72f),
                    shape = CircleShape,
                    border = BorderStroke(1.4.dp, AmberGlow.copy(alpha = 0.45f))
                ) {
                    IconButton(
                        onClick = onToggleMute,
                        modifier = Modifier.testTag("title_sound_button")
                    ) {
                        Icon(
                            imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = stringResource(R.string.cd_sound),
                            tint = ParchmentCream,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                val count = maxUnlocked + 1
                                val prev = (selectedLevel - 1 + count) % count
                                onSelectLevel(prev)
                            },
                            modifier = Modifier.testTag("prev_level_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = stringResource(R.string.cd_prev_level),
                                tint = ParchmentCream,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.widthIn(min = 175.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.level_badge, selectedLevel + 1).uppercase(),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    shadow = Shadow(Color(0xEE140E08), Offset(0f, 2f), 6f)
                                ),
                                color = ParchmentWarm
                            )
                            Text(
                                text = stringResource(levelNames[selectedLevel.coerceIn(0, levelNames.lastIndex)]),
                                style = MaterialTheme.typography.titleLarge.copy(
                                    shadow = Shadow(Color(0xEE140E08), Offset(0f, 3f), 8f)
                                ),
                                color = ParchmentCream,
                                textAlign = TextAlign.Center
                            )
                            val earnedStars = progress.levelStars.getOrElse(selectedLevel) { 0 }
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                for (s in 1..3) {
                                    Icon(
                                        imageVector = if (s <= earnedStars) Icons.Filled.Star else Icons.Filled.StarOutline,
                                        contentDescription = null,
                                        tint = if (s <= earnedStars) AmberGlow else Color(0x66E8DFC9),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = {
                                val count = maxUnlocked + 1
                                val next = (selectedLevel + 1) % count
                                onSelectLevel(next)
                            },
                            modifier = Modifier.testTag("next_level_arrow_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = stringResource(R.string.cd_next_level),
                                tint = ParchmentCream,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        levelNames.indices.forEach { idx ->
                            val active = idx == selectedLevel
                            val unlocked = idx <= maxUnlocked
                            Box(
                                modifier = Modifier
                                    .size(width = if (active) 20.dp else 7.dp, height = 7.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        when {
                                            active -> AmberGlow
                                            unlocked -> Color.White.copy(alpha = 0.50f)
                                            else -> Color.White.copy(alpha = 0.18f)
                                        }
                                    )
                            )
                        }
                    }
                }

                TactileGameButton(
                    text = stringResource(R.string.btn_play).uppercase(),
                    icon = Icons.Filled.PlayArrow,
                    faceColor = AmberSun,
                    rimColor = WarmOchre,
                    contentColor = TimberDark,
                    tag = "start_game_button",
                    onClick = onStartGame,
                    modifier = Modifier
                        .widthIn(min = 210.dp)
                        .scale(ctaScale)
                )
            }
        }
    }
}

@Composable
fun PauseOverlay(
    isMuted: Boolean,
    zoomMode: CameraZoomMode,
    progress: PlayerProgress,
    cloudStatus: CloudSyncStatus,
    onToggleMute: () -> Unit,
    onCycleCamera: () -> Unit,
    onOpenModelViewer: () -> Unit,
    onSignInGoogle: () -> Unit,
    onSignOutGoogle: () -> Unit,
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onMenu: () -> Unit
) {
    BackHandler(onBack = onResume)

    val zoomLabel = when (zoomMode) {
        CameraZoomMode.CLOSE -> stringResource(R.string.zoom_close)
        CameraZoomMode.MEDIUM -> stringResource(R.string.zoom_medium)
        CameraZoomMode.WIDE -> stringResource(R.string.zoom_wide)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99140E08))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(14.dp),
        contentAlignment = Alignment.Center
    ) {
        CarvedWoodBoard(
            title = stringResource(R.string.pause_title).uppercase(),
            accentColor = Color(0xFFFFE169),
            headerBannerRes = R.drawable.ui_wood_banner_night,
            crestType = BoardCrestType.PAUSE_CAMP,
            compactHeader = true,
            modifier = Modifier
                .widthIn(max = 510.dp)
                .fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.pause_saved_hint),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    shadow = Shadow(Color(0xCC221006), Offset(0f, 2f), 4f)
                ),
                color = Color(0xFFFFF4DF),
                textAlign = TextAlign.Center
            )

            TactileGameButton(
                text = stringResource(R.string.btn_continue).uppercase(),
                icon = Icons.Filled.PlayArrow,
                faceColor = Color(0xFFFFBE26),
                rimColor = Color(0xFFB5690C),
                contentColor = Color(0xFF4A2508),
                tag = "resume_button",
                onClick = onResume,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TactileGameButton(
                    text = stringResource(if (isMuted) R.string.pause_sound_off else R.string.pause_sound_on),
                    icon = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    faceColor = Color(0xFF5D3D22),
                    rimColor = Color(0xFF331D0D),
                    contentColor = ParchmentCream,
                    tag = "sound_toggle_button",
                    onClick = onToggleMute,
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
                TactileGameButton(
                    text = stringResource(R.string.pause_camera_zoom, zoomLabel),
                    faceColor = Color(0xFF5D3D22),
                    rimColor = Color(0xFF331D0D),
                    contentColor = ParchmentCream,
                    tag = "camera_zoom_button",
                    onClick = onCycleCamera,
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TactileGameButton(
                    text = stringResource(R.string.btn_restart),
                    icon = Icons.Filled.Refresh,
                    faceColor = MeadowForest,
                    rimColor = MeadowDeep,
                    contentColor = ParchmentCream,
                    tag = "restart_button",
                    onClick = onRestart,
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
                TactileGameButton(
                    text = stringResource(R.string.btn_main_menu),
                    faceColor = Color(0xFF4B301B),
                    rimColor = Color(0xFF29170B),
                    contentColor = ParchmentWarm,
                    tag = "menu_button",
                    onClick = onMenu,
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
            }

            TactileGameButton(
                text = stringResource(R.string.btn_model_viewer),
                icon = Icons.Filled.ViewInAr,
                faceColor = Color(0xFF36546E),
                rimColor = Color(0xFF1B2E40),
                contentColor = ParchmentCream,
                tag = "pause_model_viewer_button",
                onClick = onOpenModelViewer,
                compact = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (progress.firstVictoryDone) {
                val isSynced = cloudStatus is CloudSyncStatus.Synced
                TactileGameButton(
                    text = when (cloudStatus) {
                        is CloudSyncStatus.Synced -> stringResource(R.string.cloud_sign_out)
                        is CloudSyncStatus.Syncing -> stringResource(R.string.cloud_syncing)
                        else -> stringResource(R.string.cloud_save_google)
                    },
                    icon = if (isSynced) Icons.Filled.CloudDone else Icons.Filled.CloudUpload,
                    faceColor = if (isSynced) Color(0xFF38633E) else Color(0xFF445A76),
                    rimColor = if (isSynced) Color(0xFF1F3823) else Color(0xFF253245),
                    contentColor = ParchmentCream,
                    tag = "pause_google_sync_button",
                    onClick = if (isSynced) onSignOutGoogle else onSignInGoogle,
                    compact = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
fun ResultOverlay(
    isVictory: Boolean,
    hud: HudSnapshot,
    reward: VictoryRewardSummary,
    progress: PlayerProgress,
    cloudStatus: CloudSyncStatus,
    onSignInGoogle: () -> Unit,
    onOpenWeekly: () -> Unit,
    onOpenPackFromVictory: () -> Unit,
    onNextLevel: () -> Unit,
    onRestart: () -> Unit,
    onMenu: () -> Unit
) {
    BackHandler(onBack = onMenu)

    val starScales = remember { listOf(Animatable(0.2f), Animatable(0.2f), Animatable(0.2f)) }
    LaunchedEffect(isVictory) {
        if (isVictory) {
            starScales.forEachIndexed { i, anim ->
                delay(i * 140L)
                anim.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }
        }
    }

    val titleRes = when {
        isVictory && reward.isFirstVictory -> R.string.victory_first_title
        isVictory -> R.string.victory_title
        hud.defeatReason == DefeatReason.NIGHTFALL -> R.string.defeat_nightfall_title
        else -> R.string.defeat_title
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xA8120C07))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(14.dp),
        contentAlignment = Alignment.Center
    ) {
        CarvedWoodBoard(
            title = stringResource(titleRes).uppercase(),
            accentColor = if (isVictory) Color(0xFFFFE169) else Color(0xFFFF614C),
            headerBannerRes = when {
                isVictory -> R.drawable.ui_banner_victory_1797477581479
                else -> R.drawable.ui_wood_banner_night
            },
            ribbonArtRes = if (!isVictory && hud.defeatReason == DefeatReason.NIGHTFALL) {
                R.drawable.ui_wood_ribbon_night
            } else {
                null
            },
            crestType = when {
                isVictory -> BoardCrestType.VICTORY_CROWN
                hud.defeatReason == DefeatReason.NIGHTFALL -> BoardCrestType.NIGHT_MOON
                else -> BoardCrestType.WOLF_ALERT
            },
            compactHeader = isVictory,
            bannerTint = if (!isVictory && hud.defeatReason != DefeatReason.NIGHTFALL) {
                Color(0x424B0F08)
            } else {
                Color.Transparent
            },
            modifier = Modifier
                .widthIn(max = if (isVictory) 540.dp else 580.dp)
                .fillMaxWidth()
        ) {
            if (isVictory) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (i in 0..2) {
                        val earned = (i + 1) <= hud.starsEarned
                        Icon(
                            imageVector = if (earned) Icons.Filled.Star else Icons.Filled.StarOutline,
                            contentDescription = null,
                            tint = if (earned) Color(0xFFFFDF6B) else Color(0x66FFE8C2),
                            modifier = Modifier
                                .size(if (i == 1) 42.dp else 34.dp)
                                .scale(starScales[i].value)
                        )
                    }
                }

                // First meaningful reward breakdown inside Session 1 & every victory
                val totalCoins = reward.baseCoins + reward.comboBonusCoins + reward.dailyQuestBonusCoins
                val rewardLine = buildString {
                    append("+$totalCoins шерсти")
                    if (reward.maxCombo >= 2) append(" · Комбо x${reward.maxCombo}")
                    if (reward.bonusHornAwarded > 0) append(" · +${reward.bonusHornAwarded} Рог")
                    if (reward.bonusGallopAwarded > 0) append(" · +${reward.bonusGallopAwarded} Галоп")
                }
                Text(
                    text = rewardLine,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        shadow = Shadow(Color(0xCC221006), Offset(0f, 2f), 4f)
                    ),
                    color = Color(0xFFFFE580),
                    textAlign = TextAlign.Center
                )

                if (reward.awardedPackTier != null || reward.eventPointsEarned > 0) {
                    val metaLine = buildString {
                        reward.awardedPackTier?.let { append("+1 ${it.title}") }
                        if (reward.eventPointsEarned > 0) {
                            if (isNotEmpty()) append(" · ")
                            append("+${reward.eventPointsEarned} очк. события")
                        }
                    }
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            shadow = Shadow(Color(0xCC221006), Offset(0f, 2f), 4f)
                        ),
                        color = Color(0xFFC8F49E),
                        textAlign = TextAlign.Center
                    )
                }

                if (reward.dailyQuestCompletedNow) {
                    Text(
                        text = stringResource(R.string.weekly_today_done),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            shadow = Shadow(Color(0xCC221006), Offset(0f, 2f), 4f)
                        ),
                        color = Color(0xFFC8F49E)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TactileGameButton(
                        text = stringResource(R.string.btn_next_level).uppercase(),
                        icon = Icons.Filled.EmojiEvents,
                        faceColor = Color(0xFFFFBE26),
                        rimColor = Color(0xFFB5690C),
                        contentColor = Color(0xFF4A2508),
                        tag = "next_level_button",
                        onClick = onNextLevel,
                        compact = progress.totalPendingPacks > 0,
                        modifier = Modifier.weight(1.25f)
                    )
                    if (progress.totalPendingPacks > 0) {
                        TactileGameButton(
                            text = "Пак (${progress.totalPendingPacks})",
                            icon = Icons.Filled.CardGiftcard,
                            faceColor = MeadowForest,
                            rimColor = MeadowDeep,
                            contentColor = ParchmentCream,
                            tag = "victory_open_pack_button",
                            onClick = onOpenPackFromVictory,
                            compact = true,
                            modifier = Modifier.weight(0.9f)
                        )
                    }
                }

                // Optional post-first-victory Google Cloud Save + Weekly Rhythm button (never blocks next level!)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (cloudStatus) {
                        is CloudSyncStatus.Synced -> {
                            TactileGameButton(
                                text = stringResource(R.string.cloud_synced_badge, cloudStatus.accountLabel),
                                icon = Icons.Filled.CloudDone,
                                faceColor = Color(0xFF38633E),
                                rimColor = Color(0xFF1F3823),
                                contentColor = Color(0xFFC8F49E),
                                tag = "victory_cloud_synced_button",
                                onClick = {},
                                compact = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        is CloudSyncStatus.Syncing -> {
                            TactileGameButton(
                                text = stringResource(R.string.cloud_syncing),
                                icon = Icons.Filled.CloudUpload,
                                faceColor = Color(0xFF445A76),
                                rimColor = Color(0xFF253245),
                                contentColor = ParchmentCream,
                                tag = "victory_google_signin_button",
                                onClick = {},
                                compact = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        else -> {
                            TactileGameButton(
                                text = stringResource(R.string.cloud_save_google),
                                icon = Icons.Filled.CloudUpload,
                                faceColor = Color(0xFF445A76),
                                rimColor = Color(0xFF253245),
                                contentColor = ParchmentCream,
                                tag = "victory_google_signin_button",
                                onClick = onSignInGoogle,
                                compact = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    TactileGameButton(
                        text = stringResource(R.string.weekly_title),
                        icon = Icons.Filled.CalendarMonth,
                        faceColor = Color(0xFF5D3D22),
                        rimColor = Color(0xFF331D0D),
                        contentColor = Color(0xFFFFE580),
                        tag = "victory_weekly_button",
                        onClick = onOpenWeekly,
                        compact = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (cloudStatus is CloudSyncStatus.Error) {
                    Text(
                        text = cloudStatus.message,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFFBE8A),
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                if (hud.defeatReason != DefeatReason.NIGHTFALL) {
                    CasualArtBadge(
                        imageRes = R.drawable.ui_icon_wolf_1797477578179,
                        contentDescription = null,
                        size = 56.dp,
                        borderColor = CrimsonAlert,
                        borderWidth = 2.4.dp
                    )
                }
                val defeatMessage = when {
                    hud.remainingActiveSheep == 1 -> stringResource(R.string.defeat_near_miss_one)
                    hud.remainingActiveSheep in 2..2 -> stringResource(R.string.defeat_near_miss_few, hud.remainingActiveSheep)
                    hud.defeatReason == DefeatReason.NIGHTFALL -> stringResource(R.string.defeat_nightfall_subtitle)
                    else -> stringResource(R.string.defeat_subtitle)
                }
                Text(
                    text = defeatMessage,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        lineHeight = 23.sp,
                        fontWeight = FontWeight.Bold,
                        shadow = Shadow(
                            color = Color(0xD9241005),
                            offset = Offset(0f, 2.5f),
                            blurRadius = 4f
                        )
                    ),
                    color = if (hud.remainingActiveSheep in 1..2) Color(0xFFFFE485) else Color(0xFFFFF6E6),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (!isVictory && !progress.firstVictoryDone) 16.dp else 0.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TactileGameButton(
                    text = stringResource(R.string.btn_restart),
                    icon = Icons.Filled.Refresh,
                    faceColor = if (isVictory) MeadowForest else Color(0xFFFFBE26),
                    rimColor = if (isVictory) MeadowDeep else Color(0xFFB5690C),
                    contentColor = if (isVictory) ParchmentCream else Color(0xFF4A2508),
                    tag = "result_restart_button",
                    onClick = onRestart,
                    compact = isVictory,
                    modifier = Modifier.weight(if (!isVictory && progress.firstVictoryDone) 1.4f else 1f)
                )
                if (progress.firstVictoryDone) {
                    TactileGameButton(
                        text = stringResource(R.string.btn_main_menu),
                        faceColor = Color(0xFF4B301B),
                        rimColor = Color(0xFF29170B),
                        contentColor = Color(0xFFFFF0D4),
                        tag = "result_menu_button",
                        onClick = onMenu,
                        compact = isVictory,
                        modifier = Modifier.weight(if (!isVictory) 0.85f else 1f)
                    )
                }
            }
        }
    }
}
