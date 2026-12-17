package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.IgnoreExtraProperties

enum class DailyQuestType {
    PEN_SHEEP,
    REACH_COMBO,
    CHASE_WOLF_OR_WIN,
    BEAT_SUNSET_MARGIN,
    ZERO_LOSS_WIN,
    WEEKEND_FLOCK,
    THREE_STAR_WIN
}

data class WeeklyQuestDef(
    val dayIndex: Int, // 0 = Mon .. 6 = Sun
    val shortDayLabel: String,
    val title: String,
    val subtitle: String,
    val type: DailyQuestType,
    val targetValue: Int,
    val rewardCoins: Int,
    val rewardHorn: Int = 0,
    val rewardGallop: Int = 0,
    val isWeekendSpecial: Boolean = false
)

data class LevelAttemptStats(
    val levelIndex: Int,
    val attempts: Int = 0,
    val victories: Int = 0,
    val defeats: Int = 0,
    val consecutiveLosses: Int = 0,
    val nearMisses: Int = 0,
    val bestTimeSec: Float = 0f
) {
    fun averageAttemptsPerWin(): Float =
        if (victories > 0) attempts.toFloat() / victories.toFloat() else attempts.toFloat()
}

data class PlayerProgress(
    val unlockedLevel: Int = 0,
    val woolCoins: Int = 0,
    val goldenHornCount: Int = 1,
    val swiftGallopCount: Int = 1,
    val firstVictoryDone: Boolean = false,
    val levelStars: List<Int> = List(10) { 0 },
    val weeklyStreak: Int = 0,
    val lastDailyQuestDate: String = "",
    val completedDaysMask: Int = 0,
    val weekId: String = "",
    val dailyQuestProgress: Int = 0,
    val sessionCount: Int = 0,
    val globalConsecutiveLosses: Int = 0,
    val globalConsecutiveCleanWins: Int = 0,
    // 7-day progressive reward chain
    val sevenDayStep: Int = 0, // 0..6 next claimable day index
    val lastSevenDayClaimDate: String = "",
    // Seasonal Sticker Album & Prestige cycle
    val ownedStickers: Map<Int, Int> = emptyMap(), // cardId -> owned count
    val duplicateStars: Int = 0,
    val wildStickers: Int = 0,
    val prestigeLevel: Int = 0,
    val claimedSetRewardsMask: Int = 0,
    val pendingBronzePacks: Int = 0,
    val pendingSilverPacks: Int = 0,
    val pendingGoldPacks: Int = 0,
    // Seasonal LiveOps event & Valley Brotherhood social cycle
    val activeEventId: String = "",
    val eventPoints: Int = 0,
    val claimedEventMilestonesMask: Int = 0,
    val weeklyValleySheep: Int = 0,
    val weeklyLeagueScore: Int = 0,
    val claimedValleyChestMask: Int = 0,
    // Restrained opt-in notifications tuned to player's activity hour
    val remindersEnabled: Boolean = false,
    val preferredPlayHour: Int = 19
) {
    val totalPendingPacks: Int
        get() = pendingBronzePacks + pendingSilverPacks + pendingGoldPacks
}

data class SheepSnapshot(
    val id: Int,
    val x: Float,
    val z: Float,
    val yawDeg: Float,
    val isPenned: Boolean,
    val penId: Int,
    val isLost: Boolean,
    val panicLevel: Float,
    val woolTint: Float,
    val scale: Float
)

data class WolfSnapshot(
    val id: Int,
    val x: Float,
    val z: Float,
    val yawDeg: Float,
    val behaviorOrdinal: Int,
    val fearMeter: Float,
    val lungeTimer: Float,
    val alive: Boolean
)

data class ActiveRunSnapshot(
    val levelIndex: Int,
    val elapsedSec: Float,
    val sunsetRemainingSec: Float,
    val sunsetDurationSec: Float,
    val wolvesChased: Int,
    val comboCount: Int,
    val comboTimer: Float,
    val maxCombo: Int,
    val goldenHornActiveTimer: Float,
    val swiftGallopActiveTimer: Float,
    val boosterCharge: Float,
    val shepherdX: Float,
    val shepherdZ: Float,
    val shepherdYawDeg: Float,
    val dogX: Float,
    val dogZ: Float,
    val dogYawDeg: Float,
    val dogRecallTimer: Float,
    val wolfSpawnTimer: Float,
    val sheep: List<SheepSnapshot>,
    val wolves: List<WolfSnapshot>,
    val savedAtMillis: Long
)

data class ReplayFrame(
    val tSec: Float,
    val shepherdNormX: Float,
    val shepherdNormZ: Float,
    val dogNormX: Float,
    val dogNormZ: Float,
    val pennedCount: Int,
    val totalSheep: Int,
    val wolfActive: Boolean,
    val wolfNormX: Float,
    val wolfNormZ: Float
)

data class SessionRecord(
    val sessionNumber: Int,
    val levelIndex: Int,
    val timeToFirstInputMs: Long,
    val timeToFirstSheepMs: Long,
    val timeToFirstRewardMs: Long,
    val durationMs: Long,
    val idleStalls: Int,
    val outcome: String,
    val frames: List<ReplayFrame> = emptyList()
)

data class VictoryRewardSummary(
    val baseCoins: Int = 0,
    val comboBonusCoins: Int = 0,
    val dailyQuestBonusCoins: Int = 0,
    val bonusHornAwarded: Int = 0,
    val bonusGallopAwarded: Int = 0,
    val dailyQuestCompletedNow: Boolean = false,
    val isFirstVictory: Boolean = false,
    val timeToFirstRewardMs: Long = -1L,
    val maxCombo: Int = 0,
    val awardedPackTier: CardPackTier? = null,
    val eventPointsEarned: Int = 0
)

sealed interface CloudSyncStatus {
    data object LocalOnly : CloudSyncStatus
    data object Syncing : CloudSyncStatus
    data class Synced(val accountLabel: String) : CloudSyncStatus
    data class Error(val message: String) : CloudSyncStatus
}

@Keep
@IgnoreExtraProperties
data class FirestoreUserProgressDto(
    val userId: String = "",
    val unlockedLevel: Int = 0,
    val woolCoins: Int = 0,
    val goldenHornCount: Int = 1,
    val swiftGallopCount: Int = 1,
    val firstVictoryDone: Boolean = false,
    val levelStars: List<Int> = List(10) { 0 },
    val weeklyStreak: Int = 0,
    val lastDailyQuestDate: String = "",
    val completedDaysMask: Int = 0,
    val sevenDayStep: Int = 0,
    val lastSevenDayClaimDate: String = "",
    val duplicateStars: Int = 0,
    val wildStickers: Int = 0,
    val prestigeLevel: Int = 0,
    val ownedStickerIds: List<Int> = emptyList(),
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)
