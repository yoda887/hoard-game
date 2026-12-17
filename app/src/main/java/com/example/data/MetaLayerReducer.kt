package com.example.data

import java.util.Calendar
import kotlin.random.Random

/**
 * Pure, unit-testable state transitions for the Meta-layer:
 * - 7-day progressive reward chain
 * - Seasonal Sticker Album packs, duplicate-to-star conversion, Star Vaults, Wild Stickers, Golden Blitz exchange & Prestige
 * - LiveOps seasonal event milestones & Valley Brotherhood cooperative chest rewards
 */
object MetaLayerReducer {

    fun canClaimSevenDayRewardToday(
        progress: PlayerProgress,
        cal: Calendar = Calendar.getInstance()
    ): Boolean {
        val today = WeeklyEventCatalog.todayDateKey(cal)
        return progress.lastSevenDayClaimDate != today
    }

    fun claimSevenDayReward(
        progress: PlayerProgress,
        cal: Calendar = Calendar.getInstance()
    ): Pair<PlayerProgress, SevenDayRewardDef>? {
        if (!canClaimSevenDayRewardToday(progress, cal)) return null
        val today = WeeklyEventCatalog.todayDateKey(cal)
        val step = progress.sevenDayStep.coerceIn(0, 6)
        val reward = SevenDayRewardCatalog.dayForIndex(step)
        val nextStep = if (step >= 6) 0 else step + 1

        val updated = addPack(progress, reward.pack).copy(
            woolCoins = progress.woolCoins + reward.coins,
            goldenHornCount = (progress.goldenHornCount + reward.horn).coerceAtMost(999),
            swiftGallopCount = (progress.swiftGallopCount + reward.gallop).coerceAtMost(999),
            wildStickers = (progress.wildStickers + reward.wildStickers).coerceAtMost(99),
            sevenDayStep = nextStep,
            lastSevenDayClaimDate = today
        )
        return updated to reward
    }

    fun addPack(progress: PlayerProgress, tier: CardPackTier?, count: Int = 1): PlayerProgress {
        if (tier == null || count <= 0) return progress
        return when (tier) {
            CardPackTier.BRONZE -> progress.copy(pendingBronzePacks = (progress.pendingBronzePacks + count).coerceAtMost(99))
            CardPackTier.SILVER -> progress.copy(pendingSilverPacks = (progress.pendingSilverPacks + count).coerceAtMost(99))
            CardPackTier.GOLD -> progress.copy(pendingGoldPacks = (progress.pendingGoldPacks + count).coerceAtMost(99))
        }
    }

    fun nextAvailablePackTier(progress: PlayerProgress): CardPackTier? = when {
        progress.pendingGoldPacks > 0 -> CardPackTier.GOLD
        progress.pendingSilverPacks > 0 -> CardPackTier.SILVER
        progress.pendingBronzePacks > 0 -> CardPackTier.BRONZE
        else -> null
    }

    fun openPack(
        progress: PlayerProgress,
        tier: CardPackTier,
        random: Random = Random.Default
    ): Pair<PlayerProgress, PackOpenOutcome>? {
        val decremented = when (tier) {
            CardPackTier.BRONZE -> {
                if (progress.pendingBronzePacks <= 0) return null
                progress.copy(pendingBronzePacks = progress.pendingBronzePacks - 1)
            }
            CardPackTier.SILVER -> {
                if (progress.pendingSilverPacks <= 0) return null
                progress.copy(pendingSilverPacks = progress.pendingSilverPacks - 1)
            }
            CardPackTier.GOLD -> {
                if (progress.pendingGoldPacks <= 0) return null
                progress.copy(pendingGoldPacks = progress.pendingGoldPacks - 1)
            }
        }

        val rolled = StickerAlbumCatalog.rollPackCards(
            tier = tier,
            prestigeLevel = decremented.prestigeLevel,
            ownedCounts = decremented.ownedStickers,
            random = random
        )
        val mutableOwned = decremented.ownedStickers.toMutableMap()
        var earnedDupStars = 0
        val results = mutableListOf<OpenedCardResult>()

        for (card in rolled) {
            val prevCount = mutableOwned[card.id] ?: 0
            val isNew = prevCount == 0
            mutableOwned[card.id] = prevCount + 1
            val dupStars = if (isNew) 0 else card.rarityStars
            earnedDupStars += dupStars
            results.add(OpenedCardResult(card = card, isNew = isNew, duplicateStarsEarned = dupStars))
        }

        val withCards = decremented.copy(
            ownedStickers = mutableOwned,
            duplicateStars = decremented.duplicateStars + earnedDupStars
        )
        val (afterSets, completedTitles) = settleCompletedSets(withCards)
        val outcome = PackOpenOutcome(
            packTier = tier,
            cards = results,
            totalDuplicateStars = earnedDupStars,
            completedSetTitles = completedTitles
        )
        return afterSets to outcome
    }

    fun openStarVault(
        progress: PlayerProgress,
        vault: StarVaultTier
    ): PlayerProgress? {
        if (progress.duplicateStars < vault.starCost) return null
        return addPack(progress, vault.rewardPack).copy(
            duplicateStars = progress.duplicateStars - vault.starCost,
            woolCoins = progress.woolCoins + vault.rewardCoins,
            goldenHornCount = (progress.goldenHornCount + vault.rewardHorn).coerceAtMost(999),
            swiftGallopCount = (progress.swiftGallopCount + vault.rewardGallop).coerceAtMost(999),
            wildStickers = (progress.wildStickers + vault.rewardWildStickers).coerceAtMost(99)
        )
    }

    fun applyWildSticker(
        progress: PlayerProgress,
        cardId: Int
    ): Pair<PlayerProgress, List<String>>? {
        if (progress.wildStickers <= 0) return null
        val card = StickerAlbumCatalog.allCardsById[cardId] ?: return null
        val set = StickerAlbumCatalog.sets.find { it.id == card.setId } ?: return null
        if (set.requiresPrestige && progress.prestigeLevel <= 0) return null
        if ((progress.ownedStickers[cardId] ?: 0) > 0) return null

        val nextOwned = progress.ownedStickers.toMutableMap().apply { put(cardId, 1) }
        val updated = progress.copy(
            ownedStickers = nextOwned,
            wildStickers = progress.wildStickers - 1
        )
        return settleCompletedSets(updated)
    }

    fun executeDuplicateExchange(
        progress: PlayerProgress,
        offer: DuplicateExchangeOffer
    ): Pair<PlayerProgress, List<String>>? {
        if (progress.duplicateStars < offer.starCost) return null
        if ((progress.ownedStickers[offer.targetCard.id] ?: 0) > 0) return null

        val nextOwned = progress.ownedStickers.toMutableMap().apply { put(offer.targetCard.id, 1) }
        val updated = progress.copy(
            ownedStickers = nextOwned,
            duplicateStars = progress.duplicateStars - offer.starCost
        )
        return settleCompletedSets(updated)
    }

    fun advancePrestigeCycle(progress: PlayerProgress): PlayerProgress? {
        if (!StickerAlbumCatalog.isAlbumComplete(progress.ownedStickers, progress.prestigeLevel)) {
            return null
        }
        return progress.copy(
            prestigeLevel = (progress.prestigeLevel + 1).coerceAtMost(20),
            woolCoins = progress.woolCoins + StickerAlbumCatalog.ALBUM_COMPLETION_COINS,
            wildStickers = (progress.wildStickers + StickerAlbumCatalog.ALBUM_COMPLETION_WILD).coerceAtMost(99),
            ownedStickers = emptyMap(),
            claimedSetRewardsMask = 0,
            pendingGoldPacks = (progress.pendingGoldPacks + 1).coerceAtMost(99)
        )
    }

    fun claimEventMilestone(
        progress: PlayerProgress,
        event: ActiveSeasonalEvent,
        milestoneIndex: Int
    ): PlayerProgress? {
        val milestone = event.milestones.getOrNull(milestoneIndex) ?: return null
        val bit = 1 shl milestoneIndex
        if ((progress.claimedEventMilestonesMask and bit) != 0) return null
        if (progress.eventPoints < milestone.pointsRequired) return null

        return addPack(progress, milestone.rewardPack).copy(
            woolCoins = progress.woolCoins + milestone.rewardCoins,
            goldenHornCount = (progress.goldenHornCount + milestone.rewardHorn).coerceAtMost(999),
            swiftGallopCount = (progress.swiftGallopCount + milestone.rewardGallop).coerceAtMost(999),
            wildStickers = (progress.wildStickers + milestone.rewardWild).coerceAtMost(99),
            claimedEventMilestonesMask = progress.claimedEventMilestonesMask or bit
        )
    }

    fun claimValleyChestMilestone(
        progress: PlayerProgress,
        totalValleySheep: Int,
        milestoneIndex: Int
    ): PlayerProgress? {
        val milestone = ValleySocialCatalog.chestMilestones.getOrNull(milestoneIndex) ?: return null
        val bit = 1 shl milestoneIndex
        if ((progress.claimedValleyChestMask and bit) != 0) return null
        if (totalValleySheep < milestone.targetSheep) return null

        return addPack(progress, milestone.rewardPack).copy(
            woolCoins = progress.woolCoins + milestone.rewardCoins,
            wildStickers = (progress.wildStickers + milestone.rewardWild).coerceAtMost(99),
            claimedValleyChestMask = progress.claimedValleyChestMask or bit
        )
    }

    private fun settleCompletedSets(progress: PlayerProgress): Pair<PlayerProgress, List<String>> {
        var current = progress
        val newlyCompleted = mutableListOf<String>()
        for (set in StickerAlbumCatalog.activeSets(progress.prestigeLevel)) {
            val bit = 1 shl set.id
            if ((current.claimedSetRewardsMask and bit) == 0 && StickerAlbumCatalog.isSetComplete(set, current.ownedStickers)) {
                newlyCompleted.add(set.title)
                current = current.copy(
                    woolCoins = current.woolCoins + set.rewardCoins,
                    goldenHornCount = (current.goldenHornCount + set.rewardHorn).coerceAtMost(999),
                    swiftGallopCount = (current.swiftGallopCount + set.rewardGallop).coerceAtMost(999),
                    claimedSetRewardsMask = current.claimedSetRewardsMask or bit
                )
            }
        }
        return current to newlyCompleted
    }
}
