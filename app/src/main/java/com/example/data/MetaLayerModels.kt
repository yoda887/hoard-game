package com.example.data

import kotlin.random.Random

/**
 * Tier of a collectible sticker pack earned from the core herding loop, 7-day calendar,
 * weekly quests, star vaults, or valley cooperative chest.
 */
enum class CardPackTier(
    val title: String,
    val cardCount: Int,
    val guaranteedMinStars: Int
) {
    BRONZE("Бронзовый пак", cardCount = 2, guaranteedMinStars = 1),
    SILVER("Серебряный пак", cardCount = 3, guaranteedMinStars = 3),
    GOLD("Золотой пак", cardCount = 4, guaranteedMinStars = 4)
}

enum class StickerIconType {
    SHEEP,
    HORSE,
    DOG,
    LANTERN,
    PINE,
    SUNSET,
    WOLF,
    HORN,
    CROWN
}

data class StickerCardDef(
    val id: Int,
    val setId: Int,
    val slotIndex: Int, // 0..8 inside a 9-card set
    val title: String,
    val rarityStars: Int, // 1..5
    val isGold: Boolean = false,
    val icon: StickerIconType = StickerIconType.SHEEP
)

data class StickerSetDef(
    val id: Int,
    val title: String,
    val subtitle: String,
    val rewardCoins: Int,
    val rewardHorn: Int,
    val rewardGallop: Int,
    val requiresPrestige: Boolean = false,
    val cards: List<StickerCardDef>
)

enum class StarVaultTier(
    val title: String,
    val starCost: Int,
    val rewardCoins: Int,
    val rewardPack: CardPackTier,
    val rewardHorn: Int,
    val rewardGallop: Int,
    val rewardWildStickers: Int
) {
    SMALL(
        title = "Малый сейф",
        starCost = 15,
        rewardCoins = 90,
        rewardPack = CardPackTier.BRONZE,
        rewardHorn = 1,
        rewardGallop = 0,
        rewardWildStickers = 0
    ),
    MEDIUM(
        title = "Средний сейф",
        starCost = 35,
        rewardCoins = 220,
        rewardPack = CardPackTier.SILVER,
        rewardHorn = 1,
        rewardGallop = 1,
        rewardWildStickers = 0
    ),
    GOLDEN(
        title = "Золотой сейф",
        starCost = 70,
        rewardCoins = 450,
        rewardPack = CardPackTier.GOLD,
        rewardHorn = 2,
        rewardGallop = 2,
        rewardWildStickers = 1
    )
}

data class SevenDayRewardDef(
    val dayNumber: Int, // 1..7
    val title: String,
    val coins: Int,
    val horn: Int = 0,
    val gallop: Int = 0,
    val pack: CardPackTier? = null,
    val wildStickers: Int = 0,
    val isGrandPrize: Boolean = false
)

data class OpenedCardResult(
    val card: StickerCardDef,
    val isNew: Boolean,
    val duplicateStarsEarned: Int
)

data class PackOpenOutcome(
    val packTier: CardPackTier,
    val cards: List<OpenedCardResult>,
    val totalDuplicateStars: Int,
    val completedSetTitles: List<String> = emptyList()
)

/**
 * Progressive 7-day return reward chain.
 * Day 7 grand chest strictly exceeds the combined value of Days 1–6 so skipping a day carries real weight.
 */
object SevenDayRewardCatalog {

    val days: List<SevenDayRewardDef> = listOf(
        SevenDayRewardDef(
            dayNumber = 1,
            title = "День 1",
            coins = 40,
            pack = CardPackTier.BRONZE
        ),
        SevenDayRewardDef(
            dayNumber = 2,
            title = "День 2",
            coins = 60,
            horn = 1
        ),
        SevenDayRewardDef(
            dayNumber = 3,
            title = "День 3",
            coins = 80,
            gallop = 1,
            pack = CardPackTier.BRONZE
        ),
        SevenDayRewardDef(
            dayNumber = 4,
            title = "День 4",
            coins = 110,
            pack = CardPackTier.SILVER
        ),
        SevenDayRewardDef(
            dayNumber = 5,
            title = "День 5",
            coins = 130,
            horn = 1,
            gallop = 1
        ),
        SevenDayRewardDef(
            dayNumber = 6,
            title = "День 6",
            coins = 160,
            pack = CardPackTier.SILVER
        ),
        SevenDayRewardDef(
            dayNumber = 7,
            title = "Сундук пастуха",
            coins = 900,
            horn = 3,
            gallop = 3,
            pack = CardPackTier.GOLD,
            wildStickers = 1,
            isGrandPrize = true
        )
    )

    fun dayForIndex(zeroBasedDay: Int): SevenDayRewardDef =
        days[zeroBasedDay.coerceIn(0, days.lastIndex)]
}

/**
 * Seasonal Sticker Album («Альбом пастуха»):
 * 3 base sets of 9 cards (27 cards) + 1 Prestige bonus set («Золотое руно», 9 cards).
 */
object StickerAlbumCatalog {

    const val ALBUM_COMPLETION_COINS = 1500
    const val ALBUM_COMPLETION_WILD = 1

    val sets: List<StickerSetDef> = listOf(
        StickerSetDef(
            id = 0,
            title = "Долина рассвета",
            subtitle = "Утренние луга и первые стада",
            rewardCoins = 250,
            rewardHorn = 2,
            rewardGallop = 0,
            requiresPrestige = false,
            cards = listOf(
                StickerCardDef(1, 0, 0, "Белый ягнёнок", 1, false, StickerIconType.SHEEP),
                StickerCardDef(2, 0, 1, "Роса на траве", 1, false, StickerIconType.SUNSET),
                StickerCardDef(3, 0, 2, "Дубовые ворота", 1, false, StickerIconType.LANTERN),
                StickerCardDef(4, 0, 3, "Верный овчар", 2, false, StickerIconType.DOG),
                StickerCardDef(5, 0, 4, "Рыжий скакун", 2, false, StickerIconType.HORSE),
                StickerCardDef(6, 0, 5, "Тёплый фонарь", 3, false, StickerIconType.LANTERN),
                StickerCardDef(7, 0, 6, "Свист на ветру", 3, false, StickerIconType.HORN),
                StickerCardDef(8, 0, 7, "Вожак отары", 4, false, StickerIconType.SHEEP),
                StickerCardDef(9, 0, 8, "Золотой рассвет", 4, isGold = true, StickerIconType.SUNSET)
            )
        ),
        StickerSetDef(
            id = 1,
            title = "Горные тропы",
            subtitle = "Склоны, броды и смелые перегоны",
            rewardCoins = 400,
            rewardHorn = 1,
            rewardGallop = 2,
            requiresPrestige = false,
            cards = listOf(
                StickerCardDef(10, 1, 0, "Каменный брод", 1, false, StickerIconType.PINE),
                StickerCardDef(11, 1, 1, "Горный ветер", 2, false, StickerIconType.SUNSET),
                StickerCardDef(12, 1, 2, "Тропа чабана", 2, false, StickerIconType.HORSE),
                StickerCardDef(13, 1, 3, "Быстрый лай", 3, false, StickerIconType.DOG),
                StickerCardDef(14, 1, 4, "Два ручья", 3, false, StickerIconType.PINE),
                StickerCardDef(15, 1, 5, "Серый след", 4, false, StickerIconType.WOLF),
                StickerCardDef(16, 1, 6, "Галоп заката", 4, false, StickerIconType.HORSE),
                StickerCardDef(17, 1, 7, "Рог перевала", 4, isGold = true, StickerIconType.HORN),
                StickerCardDef(18, 1, 8, "Страж вершины", 5, isGold = true, StickerIconType.DOG)
            )
        ),
        StickerSetDef(
            id = 2,
            title = "Тайны бора",
            subtitle = "Хвойный лес и ночные огни",
            rewardCoins = 600,
            rewardHorn = 3,
            rewardGallop = 3,
            requiresPrestige = false,
            cards = listOf(
                StickerCardDef(19, 2, 0, "Вековая сосна", 2, false, StickerIconType.PINE),
                StickerCardDef(20, 2, 1, "Сумеречный луг", 2, false, StickerIconType.SUNSET),
                StickerCardDef(21, 2, 2, "Тень волка", 3, false, StickerIconType.WOLF),
                StickerCardDef(22, 2, 3, "Колокольчик", 3, false, StickerIconType.HORN),
                StickerCardDef(23, 2, 4, "Маяк загона", 4, false, StickerIconType.LANTERN),
                StickerCardDef(24, 2, 5, "Звёздный перегон", 4, false, StickerIconType.HORSE),
                StickerCardDef(25, 2, 6, "Вожак стаи", 5, isGold = true, StickerIconType.WOLF),
                StickerCardDef(26, 2, 7, "Огни долины", 5, isGold = true, StickerIconType.LANTERN),
                StickerCardDef(27, 2, 8, "Корона пастуха", 5, isGold = true, StickerIconType.CROWN)
            )
        ),
        StickerSetDef(
            id = 3,
            title = "Золотое руно",
            subtitle = "Коллекция Престижа",
            rewardCoins = 1000,
            rewardHorn = 4,
            rewardGallop = 4,
            requiresPrestige = true,
            cards = listOf(
                StickerCardDef(28, 3, 0, "Шерсть солнца", 3, false, StickerIconType.SHEEP),
                StickerCardDef(29, 3, 1, "Алый закат", 3, false, StickerIconType.SUNSET),
                StickerCardDef(30, 3, 2, "Серебряный пёс", 4, false, StickerIconType.DOG),
                StickerCardDef(31, 3, 3, "Конь ветров", 4, false, StickerIconType.HORSE),
                StickerCardDef(32, 3, 4, "Златой рог", 4, false, StickerIconType.HORN),
                StickerCardDef(33, 3, 5, "Хрустальный бор", 5, false, StickerIconType.PINE),
                StickerCardDef(34, 3, 6, "Лунный волк", 5, isGold = true, StickerIconType.WOLF),
                StickerCardDef(35, 3, 7, "Небесный загон", 5, isGold = true, StickerIconType.LANTERN),
                StickerCardDef(36, 3, 8, "Легенда долины", 5, isGold = true, StickerIconType.CROWN)
            )
        )
    )

    val allCardsById: Map<Int, StickerCardDef> =
        sets.flatMap { it.cards }.associateBy { it.id }

    fun activeSets(prestigeLevel: Int): List<StickerSetDef> =
        sets.filter { !it.requiresPrestige || prestigeLevel > 0 }

    fun activeCards(prestigeLevel: Int): List<StickerCardDef> =
        activeSets(prestigeLevel).flatMap { it.cards }

    fun ownedUniqueCount(ownedCounts: Map<Int, Int>, prestigeLevel: Int): Int =
        activeCards(prestigeLevel).count { (ownedCounts[it.id] ?: 0) > 0 }

    fun isSetComplete(set: StickerSetDef, ownedCounts: Map<Int, Int>): Boolean =
        set.cards.all { (ownedCounts[it.id] ?: 0) > 0 }

    fun isAlbumComplete(ownedCounts: Map<Int, Int>, prestigeLevel: Int): Boolean =
        activeSets(prestigeLevel).all { isSetComplete(it, ownedCounts) }

    fun totalSpareDuplicates(ownedCounts: Map<Int, Int>): Int =
        ownedCounts.values.sumOf { (it - 1).coerceAtLeast(0) }

    /**
     * Rolls a pack deterministically or randomly while respecting guaranteed minimum star rarity
     * and awarding duplicate stars when a rolled card is already owned.
     */
    fun rollPackCards(
        tier: CardPackTier,
        prestigeLevel: Int,
        ownedCounts: Map<Int, Int>,
        random: Random = Random.Default
    ): List<StickerCardDef> {
        val pool = activeCards(prestigeLevel)
        val result = mutableListOf<StickerCardDef>()
        val guaranteedPool = pool.filter { it.rarityStars >= tier.guaranteedMinStars }
        val nonGoldGuaranteed = guaranteedPool.filter { !it.isGold }.ifEmpty { guaranteedPool }

        for (slot in 0 until tier.cardCount) {
            val picked = if (slot == 0) {
                val preferMissing = guaranteedPool.filter { (ownedCounts[it.id] ?: 0) == 0 }
                val goldRoll = when (tier) {
                    CardPackTier.GOLD -> random.nextFloat() < 0.42f
                    CardPackTier.SILVER -> random.nextFloat() < 0.14f
                    CardPackTier.BRONZE -> random.nextFloat() < 0.04f
                }
                val candidatePool = when {
                    goldRoll -> guaranteedPool.filter { it.isGold }.ifEmpty { guaranteedPool }
                    preferMissing.isNotEmpty() && random.nextFloat() < 0.65f -> preferMissing
                    else -> nonGoldGuaranteed
                }
                candidatePool[random.nextInt(candidatePool.size)]
            } else {
                val maxStar = when (tier) {
                    CardPackTier.BRONZE -> if (random.nextFloat() < 0.20f) 3 else 2
                    CardPackTier.SILVER -> if (random.nextFloat() < 0.25f) 4 else 3
                    CardPackTier.GOLD -> 5
                }
                val slotPool = pool.filter { it.rarityStars <= maxStar && (!it.isGold || tier == CardPackTier.GOLD) }
                    .ifEmpty { pool }
                slotPool[random.nextInt(slotPool.size)]
            }
            result.add(picked)
        }
        return result
    }
}
