package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.ActiveSeasonalEvent
import com.example.data.MetaLayerReducer
import com.example.data.PlayerProgress
import com.example.data.SevenDayRewardCatalog
import com.example.data.WeeklyEventCatalog
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.AmberSun
import com.example.ui.theme.MeadowDeep
import com.example.ui.theme.MeadowForest
import com.example.ui.theme.MeadowLight
import com.example.ui.theme.ParchmentCream
import com.example.ui.theme.ParchmentWarm
import com.example.ui.theme.TimberCard
import com.example.ui.theme.TimberDark
import com.example.ui.theme.TimberFrame
import com.example.ui.theme.TimberOutline
import com.example.ui.theme.WarmOchre

/**
 * Player-facing Events & Rewards board:
 * - Tab 1: Progressive 7-Day Reward Calendar (with oversized Day 7 Shepherd's Grand Chest) + Active Seasonal Event milestones
 * - Tab 2: Mon-Sun Weekly Quests, active-day streak, and quiet optional reminder toggle
 */
@Composable
fun WeeklyRhythmOverlay(
    progress: PlayerProgress,
    activeEvent: ActiveSeasonalEvent,
    onClaimSevenDay: () -> Unit,
    onClaimEventMilestone: (Int) -> Unit,
    onToggleReminders: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    var activeTab by remember { mutableIntStateOf(0) } // 0 = 7 Days & Seasonal Event, 1 = Weekly Quests
    val canClaimToday = remember(progress.lastSevenDayClaimDate) {
        MetaLayerReducer.canClaimSevenDayRewardToday(progress)
    }
    val todayIdx = remember { WeeklyEventCatalog.currentDayIndex() }
    val todayQuest = remember { WeeklyEventCatalog.todayQuest() }
    val todayDone = WeeklyEventCatalog.isTodayCompleted(progress)
    val questRatio = if (todayDone) 1f else (progress.dailyQuestProgress.toFloat() / todayQuest.targetValue.coerceAtLeast(1)).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xA6140E08))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        CarvedWoodBoard(
            title = stringResource(R.string.events_board_title).uppercase(),
            accentColor = Color(0xFFFFE169),
            headerBannerRes = R.drawable.ui_banner_victory_1797477581479,
            crestType = BoardCrestType.EVENTS_TROPHY,
            compactHeader = true,
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf(
                    stringResource(R.string.events_tab_seven_days),
                    stringResource(R.string.events_tab_weekly)
                ).forEachIndexed { idx, label ->
                    val selected = activeTab == idx
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) TimberFrame else TimberCard)
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) AmberGlow else TimberOutline.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { activeTab = idx }
                            .padding(vertical = 8.dp)
                            .testTag("events_tab_$idx")
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                            color = if (selected) ParchmentCream else ParchmentWarm
                        )
                    }
                }
            }

            if (activeTab == 0) {
                // 7-Day Progressive Reward Strip (Days 1-6 + Grand Day 7 Chest)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SevenDayRewardCatalog.days.forEachIndexed { idx, dayDef ->
                        val claimed = idx < progress.sevenDayStep
                        val isCurrent = idx == progress.sevenDayStep
                        val readyNow = isCurrent && canClaimToday
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier
                                .weight(if (dayDef.isGrandPrize) 1.55f else 1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    when {
                                        claimed -> Color(0xFF28462C)
                                        readyNow -> Color(0xFF6B4817)
                                        dayDef.isGrandPrize -> Color(0xFF4D3411)
                                        else -> Color(0xFF2B1E13)
                                    }
                                )
                                .border(
                                    width = if (readyNow || dayDef.isGrandPrize) 1.5.dp else 1.dp,
                                    color = when {
                                        readyNow -> AmberGlow
                                        claimed -> MeadowLight
                                        dayDef.isGrandPrize -> AmberSun
                                        else -> Color(0xFF5A4027)
                                    },
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .padding(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (dayDef.isGrandPrize) "ДЕНЬ 7" else "Д${dayDef.dayNumber}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (dayDef.isGrandPrize || readyNow) AmberGlow else ParchmentWarm
                            )
                            Icon(
                                imageVector = when {
                                    claimed -> Icons.Filled.Check
                                    dayDef.isGrandPrize -> Icons.Filled.EmojiEvents
                                    else -> Icons.Filled.CardGiftcard
                                },
                                contentDescription = null,
                                tint = when {
                                    claimed -> MeadowLight
                                    dayDef.isGrandPrize -> Color(0xFFFFE57F)
                                    else -> AmberSun
                                },
                                modifier = Modifier.size(if (dayDef.isGrandPrize) 22.dp else 18.dp)
                            )
                            Text(
                                text = if (dayDef.isGrandPrize) "900 + Джокер" else "+${dayDef.coins}",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = ParchmentCream,
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        }
                    }
                }

                if (canClaimToday) {
                    val todayReward = SevenDayRewardCatalog.dayForIndex(progress.sevenDayStep)
                    val btnLabel = if (todayReward.isGrandPrize) {
                        "Забрать Сундук дня 7!"
                    } else {
                        "Забрать награду дня ${todayReward.dayNumber}"
                    }
                    TactileGameButton(
                        text = btnLabel,
                        icon = Icons.Filled.CardGiftcard,
                        faceColor = AmberSun,
                        rimColor = WarmOchre,
                        contentColor = TimberDark,
                        tag = "claim_seven_day_button",
                        onClick = onClaimSevenDay,
                        compact = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Text(
                        text = "Награда получена! Возвращайтесь завтра за днём ${progress.sevenDayStep + 1}.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MeadowLight,
                        textAlign = TextAlign.Center
                    )
                }

                // Active Seasonal Event connected directly to core herding runs
                Column(
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF3A2818))
                        .border(1.dp, Color(0xFF7D5832), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = activeEvent.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = AmberGlow
                        )
                        Text(
                            text = "${progress.eventPoints} очк.",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MeadowLight
                        )
                    }
                    Text(
                        text = activeEvent.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = ParchmentWarm
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        activeEvent.milestones.forEachIndexed { idx, ms ->
                            val claimed = (progress.claimedEventMilestonesMask and (1 shl idx)) != 0
                            val ready = !claimed && progress.eventPoints >= ms.pointsRequired
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        when {
                                            claimed -> Color(0xFF28462C)
                                            ready -> AmberSun
                                            else -> Color(0xFF261A10)
                                        }
                                    )
                                    .clickable(enabled = ready) { onClaimEventMilestone(idx) }
                                    .padding(horizontal = 6.dp, vertical = 5.dp)
                                    .testTag("event_milestone_$idx")
                            ) {
                                Text(
                                    text = when {
                                        claimed -> "✓ ${ms.pointsRequired}"
                                        ready -> "Забрать!"
                                        else -> "${ms.pointsRequired} · Пак"
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (ready) TimberDark else if (claimed) MeadowLight else ParchmentCream
                                )
                            }
                        }
                    }
                }
            } else {
                // Tab 2: Weekly Quests + Restrained Opt-in Reminder Bell
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF3D2A1A))
                        .border(1.dp, Color(0xFF7D5832), RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = "${todayQuest.shortDayLabel}: ${todayQuest.title}",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = AmberGlow
                    )
                    Text(
                        text = if (todayDone) stringResource(R.string.weekly_today_done) else todayQuest.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (todayDone) MeadowLight else ParchmentCream,
                        textAlign = TextAlign.Center
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFF1F140C))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(questRatio)
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (todayDone) MeadowLight else AmberSun)
                        )
                    }
                    val rewardSummary = buildString {
                        append("+${todayQuest.rewardCoins} шерсти · Пак карточек")
                        if (todayQuest.rewardHorn > 0) append(" · +${todayQuest.rewardHorn} Рог")
                        if (todayQuest.rewardGallop > 0) append(" · +${todayQuest.rewardGallop} Галоп")
                    }
                    Text(
                        text = rewardSummary,
                        style = MaterialTheme.typography.labelMedium,
                        color = AmberSun
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    WeeklyEventCatalog.weekQuests.forEach { quest ->
                        val completed = (progress.completedDaysMask and (1 shl quest.dayIndex)) != 0
                        val isToday = quest.dayIndex == todayIdx
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            completed -> MeadowForest
                                            isToday -> AmberSun.copy(alpha = 0.28f)
                                            quest.isWeekendSpecial -> Color(0xFF4B351E)
                                            else -> Color(0xFF23170E)
                                        }
                                    )
                                    .border(
                                        width = if (isToday) 2.dp else 1.dp,
                                        color = when {
                                            completed -> MeadowLight
                                            isToday -> AmberGlow
                                            quest.isWeekendSpecial -> AmberSun.copy(alpha = 0.7f)
                                            else -> Color(0xFF5A4027)
                                        },
                                        shape = CircleShape
                                    )
                            ) {
                                if (completed) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = ParchmentCream,
                                        modifier = Modifier.size(18.dp)
                                    )
                                } else if (quest.isWeekendSpecial) {
                                    Icon(
                                        imageVector = Icons.Filled.EmojiEvents,
                                        contentDescription = null,
                                        tint = AmberGlow,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Text(
                                        text = "${quest.dayIndex + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ParchmentWarm
                                    )
                                }
                            }
                            Text(
                                text = quest.shortDayLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (isToday) FontWeight.ExtraBold else FontWeight.Medium
                                ),
                                color = if (isToday) AmberGlow else ParchmentWarm
                            )
                        }
                    }
                }

                // Restrained, optional notification toggle (never forced on launch)
                TactileGameButton(
                    text = if (progress.remindersEnabled) {
                        stringResource(R.string.reminders_on_label, progress.preferredPlayHour)
                    } else {
                        stringResource(R.string.reminders_off_label)
                    },
                    icon = if (progress.remindersEnabled) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsOff,
                    faceColor = if (progress.remindersEnabled) Color(0xFF2E4D33) else Color(0xFF3E2D1D),
                    rimColor = if (progress.remindersEnabled) Color(0xFF1D3321) else Color(0xFF24190F),
                    contentColor = ParchmentCream,
                    tag = "toggle_reminders_button",
                    onClick = onToggleReminders,
                    compact = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            TactileGameButton(
                text = stringResource(R.string.btn_close).uppercase(),
                faceColor = TimberFrame,
                rimColor = TimberDark,
                contentColor = ParchmentCream,
                tag = "close_weekly_button",
                onClick = onDismiss,
                compact = true,
                modifier = Modifier.widthIn(min = 160.dp)
            )
        }
    }
}
