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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.SwapHoriz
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.DuplicateExchangeOffer
import com.example.data.GoldenBlitzWindow
import com.example.data.PlayerProgress
import com.example.data.ValleyMemberEntry
import com.example.data.ValleySocialCatalog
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
 * Player-facing Valley Brotherhood («Братство долины»):
 * - Cooperative Weekly Valley Chest (3 milestones fed by sheep penned)
 * - Compact 8-shepherd weekly league
 * - Duplicate Card Exchange & Golden Blitz window (works smoothly for solo and cloud players alike)
 */
@Composable
fun BrotherhoodOverlay(
    progress: PlayerProgress,
    valleyLeague: List<ValleyMemberEntry>,
    goldenBlitz: GoldenBlitzWindow,
    onClaimChestMilestone: (Int) -> Unit,
    onExchangeCard: (DuplicateExchangeOffer) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Chest & League, 1 = Exchange
    val totalValleySheep = remember(valleyLeague) { valleyLeague.sumOf { it.sheepContributed } }
    val offers = remember(progress.ownedStickers, progress.prestigeLevel, goldenBlitz) {
        ValleySocialCatalog.buildExchangeOffers(progress.ownedStickers, progress.prestigeLevel, goldenBlitz)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xAD140E08))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        CarvedWoodBoard(
            title = stringResource(R.string.brotherhood_title).uppercase(),
            accentColor = Color(0xFFFFE169),
            headerBannerRes = R.drawable.img_pasture_hero_1797412932869,
            crestType = BoardCrestType.BROTHERHOOD_SHIELD,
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
                    stringResource(R.string.brotherhood_tab_chest),
                    stringResource(R.string.brotherhood_tab_exchange)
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
                            .testTag("brotherhood_tab_$idx")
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
                // Cooperative Valley Chest
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF3B2818))
                        .border(1.dp, Color(0xFF7D5832), RoundedCornerShape(12.dp))
                        .padding(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.brotherhood_chest_title),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = AmberGlow
                        )
                        Text(
                            text = "$totalValleySheep / 500 овец",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MeadowLight
                        )
                    }

                    val ratio = (totalValleySheep / 500f).coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFF1F140C))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(ratio)
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(MeadowLight)
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ValleySocialCatalog.chestMilestones.forEachIndexed { idx, ms ->
                            val claimed = (progress.claimedValleyChestMask and (1 shl idx)) != 0
                            val ready = !claimed && totalValleySheep >= ms.targetSheep
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        when {
                                            claimed -> Color(0xFF28462C)
                                            ready -> AmberSun
                                            else -> Color(0xFF291C11)
                                        }
                                    )
                                    .border(
                                        1.dp,
                                        if (ready) AmberGlow else Color(0xFF6B4C2C),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable(enabled = ready) { onClaimChestMilestone(idx) }
                                    .padding(horizontal = 6.dp, vertical = 6.dp)
                                    .testTag("valley_chest_milestone_$idx")
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (claimed) Icons.Filled.Check else Icons.Filled.CardGiftcard,
                                            contentDescription = null,
                                            tint = if (ready) TimberDark else if (claimed) MeadowLight else AmberGlow,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "${ms.targetSheep}",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                                            color = if (ready) TimberDark else ParchmentCream
                                        )
                                    }
                                    Text(
                                        text = when {
                                            claimed -> "Открыт"
                                            ready -> "Забрать!"
                                            ms.rewardWild > 0 -> "Пак + Джокер"
                                            else -> "+${ms.rewardCoins} · Пак"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (ready) TimberDark else ParchmentWarm,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                // Compact Weekly League Leaderboard
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    valleyLeague.take(6).forEachIndexed { rankIdx, member ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (member.isCurrentUser) Color(0xFF533A1C) else Color(0xFF2A1D12)
                                )
                                .border(
                                    width = if (member.isCurrentUser) 1.2.dp else 0.dp,
                                    color = if (member.isCurrentUser) AmberGlow else Color.Transparent,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "#${rankIdx + 1}",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                                    color = if (rankIdx < 3) AmberGlow else ParchmentWarm
                                )
                                Text(
                                    text = member.name,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (member.isCurrentUser) FontWeight.ExtraBold else FontWeight.Medium
                                    ),
                                    color = if (member.isCurrentUser) AmberGlow else ParchmentCream,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (member.prestigeLevel > 0) {
                                    Icon(
                                        imageVector = Icons.Filled.EmojiEvents,
                                        contentDescription = null,
                                        tint = AmberGlow,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            Text(
                                text = "${member.score} очк. · ${member.sheepContributed} овец",
                                style = MaterialTheme.typography.labelSmall,
                                color = ParchmentWarm
                            )
                        }
                    }
                }
            } else {
                // Exchange & Golden Blitz tab
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (goldenBlitz.active) Color(0xFF5E4212) else Color(0xFF332316))
                        .border(
                            1.2.dp,
                            if (goldenBlitz.active) Color(0xFFFFE57F) else Color(0xFF6B4C2C),
                            RoundedCornerShape(10.dp)
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "${goldenBlitz.headline} · Ваши звёзды дубликатов: ★ ${progress.duplicateStars}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (goldenBlitz.active) Color(0xFFFFE57F) else ParchmentWarm,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (offers.isEmpty()) {
                    Text(
                        text = "Все доступные карточки уже в вашем альбоме!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MeadowLight,
                        textAlign = TextAlign.Center
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        offers.take(4).forEach { offer ->
                            val canAfford = progress.duplicateStars >= offer.starCost
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (offer.isGoldenBlitzOffer) Color(0xFF4F3810) else Color(0xFF332316))
                                    .border(
                                        1.dp,
                                        if (offer.isGoldenBlitzOffer) Color(0xFFFFE57F) else Color(0xFF6A4C2E),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${offer.targetCard.title} (${"★".repeat(offer.targetCard.rarityStars)})",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = if (offer.isGoldenBlitzOffer) Color(0xFFFFE57F) else ParchmentCream
                                    )
                                    Text(
                                        text = offer.traderName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ParchmentWarm
                                    )
                                }
                                TactileGameButton(
                                    text = "★ ${offer.starCost}",
                                    icon = Icons.Filled.SwapHoriz,
                                    faceColor = if (canAfford) MeadowForest else Color(0xFF3E2D1D),
                                    rimColor = if (canAfford) MeadowDeep else Color(0xFF23180E),
                                    contentColor = if (canAfford) ParchmentCream else ParchmentWarm,
                                    tag = "exchange_offer_${offer.offerId}",
                                    onClick = { if (canAfford) onExchangeCard(offer) },
                                    compact = true,
                                    modifier = Modifier.width(108.dp)
                                )
                            }
                        }
                    }
                }
            }

            TactileGameButton(
                text = stringResource(R.string.btn_close).uppercase(),
                faceColor = Color(0xFF4F3823),
                rimColor = Color(0xFF2D1E11),
                contentColor = ParchmentCream,
                tag = "close_brotherhood_button",
                onClick = onDismiss,
                compact = true,
                modifier = Modifier.width(160.dp)
            )
        }
    }
}
