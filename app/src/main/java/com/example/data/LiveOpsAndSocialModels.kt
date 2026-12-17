package com.example.data

import java.util.Calendar
import kotlin.math.abs

/**
 * LiveOps remote configuration & event schedule model.
 * Silently fetched from Firestore (`liveops_config/current`) with bundled defaults so seasonal events,
 * Golden Blitz windows, and reward tuning can be updated without rebuilding the Android client.
 * Never exposes internal Tier/A-B terminology to the player UI.
 */
data class LiveEventMilestone(
    val pointsRequired: Int,
    val rewardCoins: Int,
    val rewardPack: CardPackTier? = null,
    val rewardHorn: Int = 0,
    val rewardGallop: Int = 0,
    val rewardWild: Int = 0
)

data class ActiveSeasonalEvent(
    val eventId: String,
    val title: String,
    val subtitle: String,
    val pointsPerSheep: Int,
    val comboBonusPoints: Int,
    val milestones: List<LiveEventMilestone>,
    val isGrandFestival: Boolean = false
)

data class GoldenBlitzWindow(
    val active: Boolean,
    val featuredGoldCardIds: List<Int>,
    val headline: String
)

data class LiveOpsConfig(
    val configVersion: Int = 1,
    val activeEventId: String = "autumn_wool_fair",
    val activeEventTitle: String = "Ярмарка золотой шерсти",
    val activeEventSubtitle: String = "Загоняйте овец и собирайте комбо ради сундуков ярмарки",
    val goldenBlitzEnabled: Boolean = true,
    val goldenBlitzCardIds: List<Int> = listOf(9, 17),
    val packDropBonusEnabled: Boolean = false,
    val eventPointsMultiplier: Float = 1.0f,
    val cohortBucket: String = "A"
)

data class ValleyMemberEntry(
    val id: String,
    val name: String,
    val score: Int,
    val sheepContributed: Int,
    val prestigeLevel: Int = 0,
    val isCurrentUser: Boolean = false
)

data class ValleyChestMilestone(
    val targetSheep: Int,
    val rewardCoins: Int,
    val rewardPack: CardPackTier,
    val rewardWild: Int = 0
)

data class DuplicateExchangeOffer(
    val offerId: String,
    val targetCard: StickerCardDef,
    val starCost: Int,
    val isGoldenBlitzOffer: Boolean,
    val traderName: String
)

object LiveOpsScheduler {

    /**
     * Bundled Tier 2 (weeks 3, 6, 9, 12) + Tier 3 (quarterly Grand Festival) rotation
     * driven cleanly by calendar week and remotely overridable via Firestore LiveOpsConfig.
     */
    private val rotatingEvents = listOf(
        ActiveSeasonalEvent(
            eventId = "autumn_wool_fair",
            title = "Ярмарка шерсти",
            subtitle = "Каждая овца в загоне приносит очки ярмарки и паки карточек",
            pointsPerSheep = 5,
            comboBonusPoints = 12,
            milestones = listOf(
                LiveEventMilestone(60, rewardCoins = 80, rewardPack = CardPackTier.BRONZE),
                LiveEventMilestone(160, rewardCoins = 150, rewardPack = CardPackTier.SILVER, rewardHorn = 1),
                LiveEventMilestone(320, rewardCoins = 320, rewardPack = CardPackTier.GOLD, rewardGallop = 1)
            )
        ),
        ActiveSeasonalEvent(
            eventId = "starlight_lanterns",
            title = "Огни долины",
            subtitle = "Успевайте до заката — собирайте очки для редких карточек",
            pointsPerSheep = 6,
            comboBonusPoints = 15,
            milestones = listOf(
                LiveEventMilestone(70, rewardCoins = 90, rewardPack = CardPackTier.BRONZE),
                LiveEventMilestone(180, rewardCoins = 180, rewardPack = CardPackTier.SILVER, rewardGallop = 1),
                LiveEventMilestone(360, rewardCoins = 380, rewardPack = CardPackTier.GOLD, rewardHorn = 2)
            )
        ),
        ActiveSeasonalEvent(
            eventId = "grand_shepherd_festival",
            title = "Праздник пастухов",
            subtitle = "Большой сезонный перегон: главная награда — Джокер и Золотой пак",
            pointsPerSheep = 6,
            comboBonusPoints = 18,
            milestones = listOf(
                LiveEventMilestone(80, rewardCoins = 120, rewardPack = CardPackTier.BRONZE),
                LiveEventMilestone(200, rewardCoins = 240, rewardPack = CardPackTier.SILVER, rewardHorn = 1, rewardGallop = 1),
                LiveEventMilestone(420, rewardCoins = 500, rewardPack = CardPackTier.GOLD, rewardWild = 1)
            ),
            isGrandFestival = true
        )
    )

    fun assignDeterministicCohort(seed: String): String {
        val hash = abs(seed.hashCode())
        return if (hash % 2 == 0) "A" else "B"
    }

    fun resolveActiveEvent(config: LiveOpsConfig, cal: Calendar = Calendar.getInstance()): ActiveSeasonalEvent {
        val weekOfYear = cal.get(Calendar.WEEK_OF_YEAR)
        val byId = rotatingEvents.find { it.eventId == config.activeEventId }
        val base = when {
            byId != null -> byId
            weekOfYear % 12 == 0 -> rotatingEvents[2] // Quarterly Grand Festival
            weekOfYear % 3 == 0 -> rotatingEvents[1]  // 3/6/9-week cadence highlight
            else -> rotatingEvents[0]
        }
        return base.copy(
            title = config.activeEventTitle.ifBlank { base.title },
            subtitle = config.activeEventSubtitle.ifBlank { base.subtitle }
        )
    }

    fun resolveGoldenBlitz(config: LiveOpsConfig, cal: Calendar = Calendar.getInstance()): GoldenBlitzWindow {
        val day = cal.get(Calendar.DAY_OF_WEEK)
        val scheduledDay = day == Calendar.WEDNESDAY || day == Calendar.SATURDAY || day == Calendar.SUNDAY
        val active = config.goldenBlitzEnabled && scheduledDay
        val featured = config.goldenBlitzCardIds.ifEmpty { listOf(9, 17) }
        return GoldenBlitzWindow(
            active = active,
            featuredGoldCardIds = featured,
            headline = if (active) {
                "Золотой обмен открыт! Сегодня можно выменять редкие золотые карты"
            } else {
                "Золотой обмен открывается по средам и выходным"
            }
        )
    }
}

/**
 * Solo-friendly + Cloud-enabled Valley Brotherhood («Братство долины»).
 * Works seamlessly for solo players without forced synchronous multiplayer, while merging real
 * Firestore league peers whenever the player signs in with Google.
 */
object ValleySocialCatalog {

    val chestMilestones: List<ValleyChestMilestone> = listOf(
        ValleyChestMilestone(targetSheep = 120, rewardCoins = 120, rewardPack = CardPackTier.BRONZE),
        ValleyChestMilestone(targetSheep = 280, rewardCoins = 260, rewardPack = CardPackTier.SILVER),
        ValleyChestMilestone(targetSheep = 500, rewardCoins = 520, rewardPack = CardPackTier.GOLD, rewardWild = 1)
    )

    private data class ValleyNeighborSeed(
        val id: String,
        val name: String,
        val baseSheep: Int,
        val baseScore: Int,
        val prestige: Int
    )

    private val localValleyNeighbors = listOf(
        ValleyNeighborSeed("nbr_1", "Алёна", 62, 680, 1),
        ValleyNeighborSeed("nbr_2", "Тарас", 54, 590, 0),
        ValleyNeighborSeed("nbr_3", "Мила", 45, 510, 0),
        ValleyNeighborSeed("nbr_4", "Степан", 38, 420, 0),
        ValleyNeighborSeed("nbr_5", "Дарина", 29, 340, 0),
        ValleyNeighborSeed("nbr_6", "Егор", 21, 250, 0),
        ValleyNeighborSeed("nbr_7", "Олеся", 14, 175, 0)
    )

    /**
     * Builds a compact 8-shepherd weekly league combining real cloud peers (if available)
     * with cozy async valley neighbors so solo players always have an achievable, lively brotherhood.
     */
    fun buildCompactLeague(
        playerName: String,
        playerScore: Int,
        playerSheep: Int,
        playerPrestige: Int,
        cloudPeers: List<ValleyMemberEntry>,
        dayOfWeekIndex: Int // 0 = Mon .. 6 = Sun
    ): List<ValleyMemberEntry> {
        val weekScale = (0.45f + dayOfWeekIndex * 0.11f).coerceIn(0.45f, 1.15f)
        val self = ValleyMemberEntry(
            id = "self",
            name = playerName.ifBlank { "Вы" },
            score = playerScore,
            sheepContributed = playerSheep,
            prestigeLevel = playerPrestige,
            isCurrentUser = true
        )
        val combinedPeers = mutableListOf<ValleyMemberEntry>()
        combinedPeers.addAll(cloudPeers.filterNot { it.isCurrentUser }.take(7))

        val neededNeighbors = (7 - combinedPeers.size).coerceAtLeast(0)
        for (i in 0 until neededNeighbors) {
            val n = localValleyNeighbors[i]
            combinedPeers.add(
                ValleyMemberEntry(
                    id = n.id,
                    name = n.name,
                    score = (n.baseScore * weekScale).toInt(),
                    sheepContributed = (n.baseSheep * weekScale).toInt(),
                    prestigeLevel = n.prestige,
                    isCurrentUser = false
                )
            )
        }

        return (combinedPeers + self).sortedByDescending { it.score }
    }

    /**
     * Builds solo-and-brotherhood duplicate exchange offers:
     * - 2 missing regular cards (1★–4★) exchangeable with duplicate stars
     * - Featured Gold card offers whenever Golden Blitz is active!
     */
    fun buildExchangeOffers(
        ownedCounts: Map<Int, Int>,
        prestigeLevel: Int,
        goldenBlitz: GoldenBlitzWindow
    ): List<DuplicateExchangeOffer> {
        val activeCards = StickerAlbumCatalog.activeCards(prestigeLevel)
        val offers = mutableListOf<DuplicateExchangeOffer>()
        val traders = listOf("Караван Алёны", "Лавка Тараса", "Сундук Милы")

        if (goldenBlitz.active) {
            goldenBlitz.featuredGoldCardIds.forEachIndexed { idx, cardId ->
                val card = StickerAlbumCatalog.allCardsById[cardId]
                if (card != null && (ownedCounts[card.id] ?: 0) == 0 && (!card.isGold || !StickerAlbumCatalog.sets[card.setId].requiresPrestige || prestigeLevel > 0)) {
                    offers.add(
                        DuplicateExchangeOffer(
                            offerId = "blitz_${card.id}",
                            targetCard = card,
                            starCost = card.rarityStars * 4,
                            isGoldenBlitzOffer = true,
                            traderName = "Золотой караван"
                        )
                    )
                }
            }
        }

        val missingRegular = activeCards.filter { !it.isGold && (ownedCounts[it.id] ?: 0) == 0 }
        missingRegular.take(3).forEachIndexed { idx, card ->
            offers.add(
                DuplicateExchangeOffer(
                    offerId = "reg_${card.id}",
                    targetCard = card,
                    starCost = (card.rarityStars * 3).coerceAtLeast(4),
                    isGoldenBlitzOffer = false,
                    traderName = traders[idx % traders.size]
                )
            )
        }
        return offers
    }
}
