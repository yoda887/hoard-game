package com.example.data

import java.util.Calendar
import java.util.Locale

/**
 * 7-day Monday-to-Sunday casual event rhythm.
 * Designed for short 1-2 minute weekday pauses plus rewarding weekend festivals.
 */
object WeeklyEventCatalog {

    val weekQuests: List<WeeklyQuestDef> = listOf(
        WeeklyQuestDef(
            dayIndex = 0,
            shortDayLabel = "Пн",
            title = "Утренний сбор",
            subtitle = "Загоните 6 овец за день",
            type = DailyQuestType.PEN_SHEEP,
            targetValue = 6,
            rewardCoins = 30
        ),
        WeeklyQuestDef(
            dayIndex = 1,
            shortDayLabel = "Вт",
            title = "Дружный ритм",
            subtitle = "Соберите серию комбо x2",
            type = DailyQuestType.REACH_COMBO,
            targetValue = 2,
            rewardCoins = 35
        ),
        WeeklyQuestDef(
            dayIndex = 2,
            shortDayLabel = "Ср",
            title = "Страж луга",
            subtitle = "Прогоните волка или завершите луг",
            type = DailyQuestType.CHASE_WOLF_OR_WIN,
            targetValue = 1,
            rewardCoins = 40,
            rewardHorn = 1
        ),
        WeeklyQuestDef(
            dayIndex = 3,
            shortDayLabel = "Чт",
            title = "Быстрее заката",
            subtitle = "Завершите уровень с запасом света",
            type = DailyQuestType.BEAT_SUNSET_MARGIN,
            targetValue = 1,
            rewardCoins = 40
        ),
        WeeklyQuestDef(
            dayIndex = 4,
            shortDayLabel = "Пт",
            title = "Чистый перегон",
            subtitle = "Загоните стадо без потерь",
            type = DailyQuestType.ZERO_LOSS_WIN,
            targetValue = 1,
            rewardCoins = 45,
            rewardGallop = 1
        ),
        WeeklyQuestDef(
            dayIndex = 5,
            shortDayLabel = "Сб",
            title = "Субботняя ярмарка",
            subtitle = "Загоните 10 овец за день",
            type = DailyQuestType.WEEKEND_FLOCK,
            targetValue = 10,
            rewardCoins = 60,
            rewardHorn = 1,
            isWeekendSpecial = true
        ),
        WeeklyQuestDef(
            dayIndex = 6,
            shortDayLabel = "Вс",
            title = "Золотое руно",
            subtitle = "Получите 3 звезды на любом лугу",
            type = DailyQuestType.THREE_STAR_WIN,
            targetValue = 1,
            rewardCoins = 80,
            rewardHorn = 1,
            rewardGallop = 1,
            isWeekendSpecial = true
        )
    )

    fun currentDayIndex(cal: Calendar = Calendar.getInstance()): Int {
        return when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> 0
            Calendar.TUESDAY -> 1
            Calendar.WEDNESDAY -> 2
            Calendar.THURSDAY -> 3
            Calendar.FRIDAY -> 4
            Calendar.SATURDAY -> 5
            else -> 6
        }
    }

    fun todayDateKey(cal: Calendar = Calendar.getInstance()): String {
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        return String.format(Locale.US, "%04d-%02d-%02d", y, m, d)
    }

    fun currentWeekId(cal: Calendar = Calendar.getInstance()): String {
        val copy = (cal.clone() as Calendar).apply {
            firstDayOfWeek = Calendar.MONDAY
            minimalDaysInFirstWeek = 4
        }
        val year = copy.get(Calendar.YEAR)
        val week = copy.get(Calendar.WEEK_OF_YEAR)
        return String.format(Locale.US, "%04d-W%02d", year, week)
    }

    fun todayQuest(cal: Calendar = Calendar.getInstance()): WeeklyQuestDef {
        return weekQuests[currentDayIndex(cal)]
    }

    fun isTodayCompleted(progress: PlayerProgress, cal: Calendar = Calendar.getInstance()): Boolean {
        val today = todayDateKey(cal)
        val dayBit = 1 shl currentDayIndex(cal)
        return progress.lastDailyQuestDate == today ||
            (progress.weekId == currentWeekId(cal) && (progress.completedDaysMask and dayBit) != 0)
    }

    fun completedCountThisWeek(progress: PlayerProgress, cal: Calendar = Calendar.getInstance()): Int {
        if (progress.weekId != currentWeekId(cal)) return 0
        return Integer.bitCount(progress.completedDaysMask and 0x7F)
    }

    fun normalizeForCurrentWeek(progress: PlayerProgress, cal: Calendar = Calendar.getInstance()): PlayerProgress {
        val activeWeek = currentWeekId(cal)
        return if (progress.weekId == activeWeek) {
            progress
        } else {
            progress.copy(
                weekId = activeWeek,
                completedDaysMask = 0,
                dailyQuestProgress = 0,
                weeklyValleySheep = 0,
                weeklyLeagueScore = 0,
                claimedValleyChestMask = 0
            )
        }
    }
}
