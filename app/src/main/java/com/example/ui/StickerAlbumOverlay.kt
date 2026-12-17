package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Forest
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.CardPackTier
import com.example.data.PackOpenOutcome
import com.example.data.PlayerProgress
import com.example.data.StarVaultTier
import com.example.data.StickerAlbumCatalog
import com.example.data.StickerCardDef
import com.example.data.StickerIconType
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.AmberSun
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.MeadowDeep
import com.example.ui.theme.MeadowForest
import com.example.ui.theme.MeadowLight
import com.example.ui.theme.ParchmentCream
import com.example.ui.theme.ParchmentWarm
import com.example.ui.theme.ShepherdDogCyanLight
import com.example.ui.theme.TimberCard
import com.example.ui.theme.TimberDark
import com.example.ui.theme.TimberFrame
import com.example.ui.theme.TimberOutline
import com.example.ui.theme.WarmOchre
import kotlinx.coroutines.delay

@Composable
fun StickerAlbumOverlay(
    progress: PlayerProgress,
    onOpenPack: (CardPackTier?) -> Unit,
    onOpenVault: (StarVaultTier) -> Unit,
    onUseWildSticker: (Int) -> Unit,
    onAdvancePrestige: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    val activeSets = remember(progress.prestigeLevel) {
        StickerAlbumCatalog.activeSets(progress.prestigeLevel)
    }
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Cards, 1 = Star Vaults
    var selectedSetIdx by remember(activeSets.size) { mutableIntStateOf(0) }
    var wildModeActive by remember(progress.wildStickers) { mutableStateOf(false) }

    val currentSet = activeSets.getOrElse(selectedSetIdx) { activeSets.first() }
    val ownedTotal = StickerAlbumCatalog.ownedUniqueCount(progress.ownedStickers, progress.prestigeLevel)
    val maxCards = StickerAlbumCatalog.activeCards(progress.prestigeLevel).size
    val albumComplete = StickerAlbumCatalog.isAlbumComplete(progress.ownedStickers, progress.prestigeLevel)

    val titleText = if (progress.prestigeLevel > 0) {
        stringResource(R.string.album_title_prestige, progress.prestigeLevel)
    } else {
        stringResource(R.string.album_title)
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
            title = titleText.uppercase(),
            accentColor = Color(0xFFFFE169),
            headerBannerRes = R.drawable.img_pasture_hero_1797412932869,
            crestType = BoardCrestType.ALBUM_STAR,
            compactHeader = true,
            modifier = Modifier
                .widthIn(max = 620.dp)
                .fillMaxWidth()
        ) {
            // Summary strip: collection progress + duplicate stars + wild stickers + pack CTA
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Карточки: $ownedTotal/$maxCards · ★ ${progress.duplicateStars}",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = ParchmentCream
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (progress.wildStickers > 0) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (wildModeActive) AmberGlow else Color(0xFF5C3E18))
                                .border(1.5.dp, AmberGlow, RoundedCornerShape(10.dp))
                                .clickable { wildModeActive = !wildModeActive }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("wild_sticker_toggle_button")
                        ) {
                            Text(
                                text = if (wildModeActive) "Выберите слот!" else "Джокер ×${progress.wildStickers}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = if (wildModeActive) TimberDark else AmberGlow
                            )
                        }
                    }

                    if (progress.totalPendingPacks > 0) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MeadowForest)
                                .border(1.5.dp, MeadowLight, RoundedCornerShape(10.dp))
                                .clickable { onOpenPack(null) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag("album_open_pack_button")
                        ) {
                            Text(
                                text = "Открыть пак (${progress.totalPendingPacks})",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = ParchmentCream
                            )
                        }
                    }
                }
            }

            // 2-tab switch: Album Cards | Star Vaults
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf(
                    stringResource(R.string.album_tab_cards),
                    stringResource(R.string.album_tab_vaults, progress.duplicateStars)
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
                            .testTag("album_tab_$idx")
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                            color = if (selected) ParchmentCream else ParchmentWarm
                        )
                    }
                }
            }

            if (albumComplete) {
                TactileGameButton(
                    text = stringResource(R.string.album_prestige_cta).uppercase(),
                    icon = Icons.Filled.EmojiEvents,
                    faceColor = AmberGlow,
                    rimColor = WarmOchre,
                    contentColor = TimberDark,
                    tag = "advance_prestige_button",
                    onClick = onAdvancePrestige,
                    compact = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (activeTab == 0) {
                // Set selector chips
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    activeSets.forEachIndexed { idx, set ->
                        val selected = idx == selectedSetIdx
                        val setOwned = set.cards.count { (progress.ownedStickers[it.id] ?: 0) > 0 }
                        val done = setOwned == set.cards.size
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    when {
                                        selected -> Color(0xFF6B4823)
                                        done -> Color(0xFF28472D)
                                        else -> Color(0xFF2E2014)
                                    }
                                )
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) AmberGlow else Color(0xFF5A3F25),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { selectedSetIdx = idx }
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                                .testTag("album_set_$idx")
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = set.title,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (selected) AmberGlow else ParchmentCream,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$setOwned/${set.cards.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (done) MeadowLight else ParchmentWarm
                                )
                            }
                        }
                    }
                }

                // Set reward banner
                val setRewardLine = buildString {
                    append("Награда сета: +${currentSet.rewardCoins} шерсти")
                    if (currentSet.rewardHorn > 0) append(" · +${currentSet.rewardHorn} Рог")
                    if (currentSet.rewardGallop > 0) append(" · +${currentSet.rewardGallop} Галоп")
                }
                Text(
                    text = setRewardLine,
                    style = MaterialTheme.typography.labelMedium,
                    color = AmberSun,
                    textAlign = TextAlign.Center
                )

                // 3x3 Sticker Card Grid
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    for (row in 0..2) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            for (col in 0..2) {
                                val card = currentSet.cards[row * 3 + col]
                                val count = progress.ownedStickers[card.id] ?: 0
                                val canApplyWild = wildModeActive && count == 0 && progress.wildStickers > 0
                                StickerCardTile(
                                    card = card,
                                    ownedCount = count,
                                    highlightForWild = canApplyWild,
                                    onClick = {
                                        if (canApplyWild) {
                                            onUseWildSticker(card.id)
                                            wildModeActive = false
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            } else {
                // Star Vaults tab
                Text(
                    text = stringResource(R.string.vault_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = ParchmentWarm,
                    textAlign = TextAlign.Center
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    StarVaultTier.entries.forEach { vault ->
                        val affordable = progress.duplicateStars >= vault.starCost
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (affordable) Color(0xFF47311B) else Color(0xFF2B1E13)
                                )
                                .border(
                                    width = if (affordable) 1.6.dp else 1.dp,
                                    color = if (affordable) AmberGlow else Color(0xFF5A4027),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .padding(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CardGiftcard,
                                contentDescription = null,
                                tint = when (vault) {
                                    StarVaultTier.SMALL -> ParchmentWarm
                                    StarVaultTier.MEDIUM -> ShepherdDogCyanLight
                                    StarVaultTier.GOLDEN -> AmberGlow
                                },
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = vault.title,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                                color = ParchmentCream,
                                textAlign = TextAlign.Center
                            )
                            val contents = buildString {
                                append(vault.rewardPack.title)
                                append("\n+${vault.rewardCoins} шерсти")
                                if (vault.rewardWildStickers > 0) append("\n+1 Джокер!")
                            }
                            Text(
                                text = contents,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (vault.rewardWildStickers > 0) AmberGlow else ParchmentWarm,
                                textAlign = TextAlign.Center
                            )
                            TactileGameButton(
                                text = "★ ${vault.starCost}",
                                faceColor = if (affordable) AmberSun else Color(0xFF3E2D1D),
                                rimColor = if (affordable) WarmOchre else Color(0xFF23180E),
                                contentColor = if (affordable) TimberDark else ParchmentWarm,
                                tag = "open_vault_${vault.name.lowercase()}",
                                onClick = { if (affordable) onOpenVault(vault) },
                                compact = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            TactileGameButton(
                text = stringResource(R.string.btn_close).uppercase(),
                faceColor = Color(0xFF4F3823),
                rimColor = Color(0xFF2D1E11),
                contentColor = ParchmentCream,
                tag = "close_album_button",
                onClick = onDismiss,
                compact = true,
                modifier = Modifier.width(160.dp)
            )
        }
    }
}

@Composable
private fun StickerCardTile(
    card: StickerCardDef,
    ownedCount: Int,
    highlightForWild: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val owned = ownedCount > 0
    val bgBrush = when {
        owned && card.isGold -> Brush.verticalGradient(listOf(Color(0xFF7D5817), Color(0xFF4E350B)))
        owned -> Brush.verticalGradient(listOf(Color(0xFF4C3721), Color(0xFF352414)))
        highlightForWild -> Brush.verticalGradient(listOf(Color(0xFF4C3C18), Color(0xFF33260F)))
        else -> Brush.verticalGradient(listOf(Color(0xFF261B12), Color(0xFF1D140D)))
    }
    val borderColor = when {
        highlightForWild -> AmberGlow
        owned && card.isGold -> Color(0xFFFFDE6B)
        owned -> Color(0xFF9C7242)
        card.isGold -> Color(0x66D4A13A)
        else -> Color(0xFF44311E)
    }

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .background(bgBrush)
            .border(if (highlightForWild || (owned && card.isGold)) 1.8.dp else 1.dp, borderColor, RoundedCornerShape(10.dp))
            .clickable(enabled = highlightForWild, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp)
            .testTag("sticker_card_${card.id}")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "★".repeat(card.rarityStars),
                    fontSize = 9.sp,
                    color = if (card.isGold) Color(0xFFFFE57F) else AmberSun
                )
                if (ownedCount > 1) {
                    Text(
                        text = "+${ownedCount - 1}",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MeadowLight
                    )
                } else if (card.isGold) {
                    Text(
                        text = "ЗОЛ",
                        fontSize = 8.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFFFFE57F)
                    )
                }
            }

            Box(contentAlignment = Alignment.Center) {
                CasualArtBadge(
                    imageRes = stickerArtDrawable(card.icon),
                    contentDescription = card.title,
                    size = 32.dp,
                    shape = RoundedCornerShape(8.dp),
                    borderColor = when {
                        owned && card.isGold -> Color(0xFFFFE57F)
                        owned -> AmberSun
                        highlightForWild -> AmberGlow
                        else -> Color(0x558B6944)
                    },
                    borderWidth = 1.4.dp,
                    alpha = if (owned || highlightForWild) 1f else 0.30f
                )
                if (!owned && !highlightForWild) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = ParchmentCream.copy(alpha = 0.78f),
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            Text(
                text = if (highlightForWild) "Вставить!" else card.title,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = if (owned || highlightForWild) FontWeight.Bold else FontWeight.Normal
                ),
                color = when {
                    highlightForWild -> AmberGlow
                    owned -> ParchmentCream
                    else -> Color(0x88E8DFC9)
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun PackOpenRevealModal(
    outcome: PackOpenOutcome,
    remainingPacks: Int,
    onOpenAnother: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    val cardScales = remember(outcome) { outcome.cards.map { Animatable(0.3f) } }
    LaunchedEffect(outcome) {
        cardScales.forEachIndexed { idx, anim ->
            delay(idx * 110L)
            anim.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xC8120B06))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(14.dp),
        contentAlignment = Alignment.Center
    ) {
        CarvedWoodBoard(
            title = outcome.packTier.title.uppercase(),
            accentColor = Color(0xFFFFE169),
            headerBannerRes = R.drawable.ui_banner_victory_1797477581479,
            crestType = BoardCrestType.PACK_GIFT,
            compactHeader = true,
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                outcome.cards.forEachIndexed { idx, res ->
                    val card = res.card
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .scale(cardScales[idx].value)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (card.isGold) Color(0xFF6B4B12) else Color(0xFF422E1C)
                            )
                            .border(
                                width = 1.6.dp,
                                color = if (card.isGold) Color(0xFFFFE57F) else AmberSun,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .padding(8.dp)
                    ) {
                        Text(
                            text = if (res.isNew) "НОВАЯ!" else "+${res.duplicateStarsEarned}★",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = if (res.isNew) MeadowLight else AmberGlow
                        )
                        CasualArtBadge(
                            imageRes = stickerArtDrawable(card.icon),
                            contentDescription = card.title,
                            size = 46.dp,
                            shape = RoundedCornerShape(10.dp),
                            borderColor = if (card.isGold) Color(0xFFFFE57F) else AmberSun,
                            borderWidth = 1.8.dp
                        )
                        Text(
                            text = "★".repeat(card.rarityStars),
                            fontSize = 10.sp,
                            color = AmberGlow
                        )
                        Text(
                            text = card.title,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = ParchmentCream,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (outcome.completedSetTitles.isNotEmpty()) {
                Text(
                    text = "Сет собран: ${outcome.completedSetTitles.joinToString(", ")}! Награда зачислена!",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = MeadowLight,
                    textAlign = TextAlign.Center
                )
            } else if (outcome.totalDuplicateStars > 0) {
                Text(
                    text = "Дубликаты превратились в +${outcome.totalDuplicateStars}★ для Звёздного сейфа",
                    style = MaterialTheme.typography.labelMedium,
                    color = AmberSun,
                    textAlign = TextAlign.Center
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (remainingPacks > 0) {
                    TactileGameButton(
                        text = "Ещё пак ($remainingPacks)",
                        faceColor = MeadowForest,
                        rimColor = MeadowDeep,
                        contentColor = ParchmentCream,
                        tag = "open_another_pack_button",
                        onClick = onOpenAnother,
                        compact = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                TactileGameButton(
                    text = "Отлично!",
                    faceColor = AmberSun,
                    rimColor = WarmOchre,
                    contentColor = TimberDark,
                    tag = "dismiss_pack_reveal_button",
                    onClick = onDismiss,
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

internal fun stickerIconVector(type: StickerIconType): ImageVector = when (type) {
    StickerIconType.SHEEP -> Icons.Filled.Pets
    StickerIconType.HORSE -> Icons.Filled.AutoAwesome
    StickerIconType.DOG -> Icons.Filled.Pets
    StickerIconType.LANTERN -> Icons.Filled.Lightbulb
    StickerIconType.PINE -> Icons.Filled.Forest
    StickerIconType.SUNSET -> Icons.Filled.WbSunny
    StickerIconType.WOLF -> Icons.Filled.Star
    StickerIconType.HORN -> Icons.Filled.NotificationsActive
    StickerIconType.CROWN -> Icons.Filled.EmojiEvents
}
