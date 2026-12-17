package com.example.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Zero-latency local-first persistence backed by SharedPreferences JSON.
 * Guarantees instant recovery after minimizing or OS process death and works 100% offline from second 0.
 */
class LocalGameStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadProgress(): PlayerProgress {
        val raw = prefs.getString(KEY_PROGRESS, null) ?: return WeeklyEventCatalog.normalizeForCurrentWeek(PlayerProgress())
        return runCatching {
            val obj = JSONObject(raw)
            val starsArr = obj.optJSONArray("levelStars")
            val stars = MutableList(10) { idx ->
                if (starsArr != null && idx < starsArr.length()) starsArr.optInt(idx, 0) else 0
            }
            val stickersObj = obj.optJSONObject("ownedStickers")
            val stickersMap = mutableMapOf<Int, Int>()
            if (stickersObj != null) {
                val keys = stickersObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val id = k.toIntOrNull()
                    val cnt = stickersObj.optInt(k, 0)
                    if (id != null && cnt > 0) {
                        stickersMap[id] = cnt
                    }
                }
            }
            val loaded = PlayerProgress(
                unlockedLevel = obj.optInt("unlockedLevel", 0).coerceIn(0, 9),
                woolCoins = obj.optInt("woolCoins", 0).coerceAtLeast(0),
                goldenHornCount = obj.optInt("goldenHornCount", 1).coerceIn(0, 999),
                swiftGallopCount = obj.optInt("swiftGallopCount", 1).coerceIn(0, 999),
                firstVictoryDone = obj.optBoolean("firstVictoryDone", false),
                levelStars = stars,
                weeklyStreak = obj.optInt("weeklyStreak", 0).coerceAtLeast(0),
                lastDailyQuestDate = obj.optString("lastDailyQuestDate", ""),
                completedDaysMask = obj.optInt("completedDaysMask", 0) and 0x7F,
                weekId = obj.optString("weekId", ""),
                dailyQuestProgress = obj.optInt("dailyQuestProgress", 0).coerceAtLeast(0),
                sessionCount = obj.optInt("sessionCount", 0).coerceAtLeast(0),
                globalConsecutiveLosses = obj.optInt("globalConsecutiveLosses", 0).coerceAtLeast(0),
                globalConsecutiveCleanWins = obj.optInt("globalConsecutiveCleanWins", 0).coerceAtLeast(0),
                sevenDayStep = obj.optInt("sevenDayStep", 0).coerceIn(0, 6),
                lastSevenDayClaimDate = obj.optString("lastSevenDayClaimDate", ""),
                ownedStickers = stickersMap,
                duplicateStars = obj.optInt("duplicateStars", 0).coerceAtLeast(0),
                wildStickers = obj.optInt("wildStickers", 0).coerceIn(0, 99),
                prestigeLevel = obj.optInt("prestigeLevel", 0).coerceIn(0, 20),
                claimedSetRewardsMask = obj.optInt("claimedSetRewardsMask", 0),
                pendingBronzePacks = obj.optInt("pendingBronzePacks", 0).coerceIn(0, 99),
                pendingSilverPacks = obj.optInt("pendingSilverPacks", 0).coerceIn(0, 99),
                pendingGoldPacks = obj.optInt("pendingGoldPacks", 0).coerceIn(0, 99),
                activeEventId = obj.optString("activeEventId", ""),
                eventPoints = obj.optInt("eventPoints", 0).coerceAtLeast(0),
                claimedEventMilestonesMask = obj.optInt("claimedEventMilestonesMask", 0),
                weeklyValleySheep = obj.optInt("weeklyValleySheep", 0).coerceAtLeast(0),
                weeklyLeagueScore = obj.optInt("weeklyLeagueScore", 0).coerceAtLeast(0),
                claimedValleyChestMask = obj.optInt("claimedValleyChestMask", 0),
                remindersEnabled = obj.optBoolean("remindersEnabled", false),
                preferredPlayHour = obj.optInt("preferredPlayHour", 19).coerceIn(8, 22)
            )
            WeeklyEventCatalog.normalizeForCurrentWeek(loaded)
        }.getOrElse { WeeklyEventCatalog.normalizeForCurrentWeek(PlayerProgress()) }
    }

    fun saveProgress(progress: PlayerProgress) {
        val paddedStars = List(10) { idx -> progress.levelStars.getOrElse(idx) { 0 }.coerceIn(0, 3) }
        val stickersObj = JSONObject()
        for ((id, cnt) in progress.ownedStickers) {
            if (cnt > 0) stickersObj.put(id.toString(), cnt)
        }
        val obj = JSONObject().apply {
            put("unlockedLevel", progress.unlockedLevel.coerceIn(0, 9))
            put("woolCoins", progress.woolCoins)
            put("goldenHornCount", progress.goldenHornCount)
            put("swiftGallopCount", progress.swiftGallopCount)
            put("firstVictoryDone", progress.firstVictoryDone)
            put("levelStars", JSONArray(paddedStars))
            put("weeklyStreak", progress.weeklyStreak)
            put("lastDailyQuestDate", progress.lastDailyQuestDate)
            put("completedDaysMask", progress.completedDaysMask and 0x7F)
            put("weekId", progress.weekId)
            put("dailyQuestProgress", progress.dailyQuestProgress)
            put("sessionCount", progress.sessionCount)
            put("globalConsecutiveLosses", progress.globalConsecutiveLosses)
            put("globalConsecutiveCleanWins", progress.globalConsecutiveCleanWins)
            put("sevenDayStep", progress.sevenDayStep.coerceIn(0, 6))
            put("lastSevenDayClaimDate", progress.lastSevenDayClaimDate)
            put("ownedStickers", stickersObj)
            put("duplicateStars", progress.duplicateStars.coerceAtLeast(0))
            put("wildStickers", progress.wildStickers.coerceIn(0, 99))
            put("prestigeLevel", progress.prestigeLevel.coerceIn(0, 20))
            put("claimedSetRewardsMask", progress.claimedSetRewardsMask)
            put("pendingBronzePacks", progress.pendingBronzePacks.coerceIn(0, 99))
            put("pendingSilverPacks", progress.pendingSilverPacks.coerceIn(0, 99))
            put("pendingGoldPacks", progress.pendingGoldPacks.coerceIn(0, 99))
            put("activeEventId", progress.activeEventId)
            put("eventPoints", progress.eventPoints.coerceAtLeast(0))
            put("claimedEventMilestonesMask", progress.claimedEventMilestonesMask)
            put("weeklyValleySheep", progress.weeklyValleySheep.coerceAtLeast(0))
            put("weeklyLeagueScore", progress.weeklyLeagueScore.coerceAtLeast(0))
            put("claimedValleyChestMask", progress.claimedValleyChestMask)
            put("remindersEnabled", progress.remindersEnabled)
            put("preferredPlayHour", progress.preferredPlayHour.coerceIn(8, 22))
        }
        prefs.edit().putString(KEY_PROGRESS, obj.toString()).apply()
    }

    /**
     * Synchronous commit() so active run state survives immediate process termination on ON_PAUSE.
     */
    fun saveActiveRunSnapshot(snapshot: ActiveRunSnapshot) {
        val sheepArr = JSONArray()
        for (s in snapshot.sheep) {
            sheepArr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("x", s.x.toDouble())
                    put("z", s.z.toDouble())
                    put("yaw", s.yawDeg.toDouble())
                    put("p", s.isPenned)
                    put("pid", s.penId)
                    put("l", s.isLost)
                    put("pan", s.panicLevel.toDouble())
                    put("wt", s.woolTint.toDouble())
                    put("sc", s.scale.toDouble())
                }
            )
        }
        val wolfArr = JSONArray()
        for (w in snapshot.wolves) {
            wolfArr.put(
                JSONObject().apply {
                    put("id", w.id)
                    put("x", w.x.toDouble())
                    put("z", w.z.toDouble())
                    put("yaw", w.yawDeg.toDouble())
                    put("b", w.behaviorOrdinal)
                    put("f", w.fearMeter.toDouble())
                    put("lt", w.lungeTimer.toDouble())
                    put("a", w.alive)
                }
            )
        }
        val root = JSONObject().apply {
            put("lvl", snapshot.levelIndex)
            put("el", snapshot.elapsedSec.toDouble())
            put("sr", snapshot.sunsetRemainingSec.toDouble())
            put("sd", snapshot.sunsetDurationSec.toDouble())
            put("wc", snapshot.wolvesChased)
            put("cc", snapshot.comboCount)
            put("ct", snapshot.comboTimer.toDouble())
            put("mc", snapshot.maxCombo)
            put("ht", snapshot.goldenHornActiveTimer.toDouble())
            put("gt", snapshot.swiftGallopActiveTimer.toDouble())
            put("bc", snapshot.boosterCharge.toDouble())
            put("sx", snapshot.shepherdX.toDouble())
            put("sz", snapshot.shepherdZ.toDouble())
            put("sy", snapshot.shepherdYawDeg.toDouble())
            put("dx", snapshot.dogX.toDouble())
            put("dz", snapshot.dogZ.toDouble())
            put("dy", snapshot.dogYawDeg.toDouble())
            put("dr", snapshot.dogRecallTimer.toDouble())
            put("wt", snapshot.wolfSpawnTimer.toDouble())
            put("sh", sheepArr)
            put("wl", wolfArr)
            put("ts", snapshot.savedAtMillis)
        }
        prefs.edit().putString(KEY_ACTIVE_RUN, root.toString()).commit()
    }

    fun loadActiveRunSnapshot(): ActiveRunSnapshot? {
        val raw = prefs.getString(KEY_ACTIVE_RUN, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val savedAt = root.optLong("ts", 0L)
            // Expire stale snapshots older than 48 hours
            if (System.currentTimeMillis() - savedAt > 48L * 3600L * 1000L) {
                clearActiveRunSnapshot()
                return null
            }
            val sheepList = mutableListOf<SheepSnapshot>()
            val shArr = root.getJSONArray("sh")
            for (i in 0 until shArr.length()) {
                val o = shArr.getJSONObject(i)
                sheepList.add(
                    SheepSnapshot(
                        id = o.getInt("id"),
                        x = o.getDouble("x").toFloat(),
                        z = o.getDouble("z").toFloat(),
                        yawDeg = o.getDouble("yaw").toFloat(),
                        isPenned = o.getBoolean("p"),
                        penId = o.getInt("pid"),
                        isLost = o.getBoolean("l"),
                        panicLevel = o.getDouble("pan").toFloat(),
                        woolTint = o.optDouble("wt", 1.0).toFloat(),
                        scale = o.optDouble("sc", 1.0).toFloat()
                    )
                )
            }
            val wolfList = mutableListOf<WolfSnapshot>()
            val wlArr = root.getJSONArray("wl")
            for (i in 0 until wlArr.length()) {
                val o = wlArr.getJSONObject(i)
                wolfList.add(
                    WolfSnapshot(
                        id = o.getInt("id"),
                        x = o.getDouble("x").toFloat(),
                        z = o.getDouble("z").toFloat(),
                        yawDeg = o.getDouble("yaw").toFloat(),
                        behaviorOrdinal = o.getInt("b"),
                        fearMeter = o.getDouble("f").toFloat(),
                        lungeTimer = o.getDouble("lt").toFloat(),
                        alive = o.getBoolean("a")
                    )
                )
            }
            ActiveRunSnapshot(
                levelIndex = root.getInt("lvl").coerceIn(0, 9),
                elapsedSec = root.getDouble("el").toFloat(),
                sunsetRemainingSec = root.getDouble("sr").toFloat(),
                sunsetDurationSec = root.getDouble("sd").toFloat(),
                wolvesChased = root.optInt("wc", 0),
                comboCount = root.optInt("cc", 0),
                comboTimer = root.optDouble("ct", 0.0).toFloat(),
                maxCombo = root.optInt("mc", 0),
                goldenHornActiveTimer = root.optDouble("ht", 0.0).toFloat(),
                swiftGallopActiveTimer = root.optDouble("gt", 0.0).toFloat(),
                boosterCharge = root.optDouble("bc", 0.0).toFloat(),
                shepherdX = root.getDouble("sx").toFloat(),
                shepherdZ = root.getDouble("sz").toFloat(),
                shepherdYawDeg = root.getDouble("sy").toFloat(),
                dogX = root.getDouble("dx").toFloat(),
                dogZ = root.getDouble("dz").toFloat(),
                dogYawDeg = root.getDouble("dy").toFloat(),
                dogRecallTimer = root.optDouble("dr", 0.0).toFloat(),
                wolfSpawnTimer = root.optDouble("wt", 10.0).toFloat(),
                sheep = sheepList,
                wolves = wolfList,
                savedAtMillis = savedAt
            )
        }.getOrNull()
    }

    fun clearActiveRunSnapshot() {
        prefs.edit().remove(KEY_ACTIVE_RUN).apply()
    }

    /**
     * Stores compact telemetry + 4Hz trajectory replays for the first 3 sessions.
     */
    fun loadSessionRecords(): List<SessionRecord> {
        val raw = prefs.getString(KEY_SESSIONS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<SessionRecord>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val framesArr = o.optJSONArray("frames")
                val frames = mutableListOf<ReplayFrame>()
                if (framesArr != null) {
                    for (j in 0 until framesArr.length()) {
                        val f = framesArr.getJSONObject(j)
                        frames.add(
                            ReplayFrame(
                                tSec = f.optDouble("t", 0.0).toFloat(),
                                shepherdNormX = f.optDouble("sx", 0.5).toFloat(),
                                shepherdNormZ = f.optDouble("sz", 0.5).toFloat(),
                                dogNormX = f.optDouble("dx", 0.5).toFloat(),
                                dogNormZ = f.optDouble("dz", 0.5).toFloat(),
                                pennedCount = f.optInt("p", 0),
                                totalSheep = f.optInt("tot", 6),
                                wolfActive = f.optBoolean("wa", false),
                                wolfNormX = f.optDouble("wx", 0.5).toFloat(),
                                wolfNormZ = f.optDouble("wz", 0.5).toFloat()
                            )
                        )
                    }
                }
                list.add(
                    SessionRecord(
                        sessionNumber = o.optInt("n", i + 1),
                        levelIndex = o.optInt("lvl", 0),
                        timeToFirstInputMs = o.optLong("tfi", -1L),
                        timeToFirstSheepMs = o.optLong("tfs", -1L),
                        timeToFirstRewardMs = o.optLong("tfr", -1L),
                        durationMs = o.optLong("dur", 0L),
                        idleStalls = o.optInt("stalls", 0),
                        outcome = o.optString("out", "paused"),
                        frames = frames
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    fun saveSessionRecord(record: SessionRecord) {
        if (record.sessionNumber > 3) return
        val existing = loadSessionRecords().filterNot { it.sessionNumber == record.sessionNumber }.toMutableList()
        existing.add(record)
        val sorted = existing.sortedBy { it.sessionNumber }.take(3)
        val rootArr = JSONArray()
        for (rec in sorted) {
            val framesArr = JSONArray()
            for (f in rec.frames.take(240)) { // Cap at 60s of 4Hz frames per session
                framesArr.put(
                    JSONObject().apply {
                        put("t", f.tSec.toDouble())
                        put("sx", f.shepherdNormX.toDouble())
                        put("sz", f.shepherdNormZ.toDouble())
                        put("dx", f.dogNormX.toDouble())
                        put("dz", f.dogNormZ.toDouble())
                        put("p", f.pennedCount)
                        put("tot", f.totalSheep)
                        put("wa", f.wolfActive)
                        put("wx", f.wolfNormX.toDouble())
                        put("wz", f.wolfNormZ.toDouble())
                    }
                )
            }
            rootArr.put(
                JSONObject().apply {
                    put("n", rec.sessionNumber)
                    put("lvl", rec.levelIndex)
                    put("tfi", rec.timeToFirstInputMs)
                    put("tfs", rec.timeToFirstSheepMs)
                    put("tfr", rec.timeToFirstRewardMs)
                    put("dur", rec.durationMs)
                    put("stalls", rec.idleStalls)
                    put("out", rec.outcome)
                    put("frames", framesArr)
                }
            )
        }
        prefs.edit().putString(KEY_SESSIONS, rootArr.toString()).apply()
    }

    /**
     * Empirical per-level attempt statistics used by silent DDA and Sawtooth calibration diagnostics.
     */
    fun loadLevelAttemptStats(): List<LevelAttemptStats> {
        val raw = prefs.getString(KEY_LEVEL_STATS, null)
            ?: return List(10) { LevelAttemptStats(levelIndex = it) }
        return runCatching {
            val arr = JSONArray(raw)
            val byIndex = HashMap<Int, LevelAttemptStats>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val idx = o.optInt("lvl", i).coerceIn(0, 9)
                byIndex[idx] = LevelAttemptStats(
                    levelIndex = idx,
                    attempts = o.optInt("att", 0).coerceAtLeast(0),
                    victories = o.optInt("win", 0).coerceAtLeast(0),
                    defeats = o.optInt("def", 0).coerceAtLeast(0),
                    consecutiveLosses = o.optInt("cl", 0).coerceAtLeast(0),
                    nearMisses = o.optInt("nm", 0).coerceAtLeast(0),
                    bestTimeSec = o.optDouble("bt", 0.0).toFloat().coerceAtLeast(0f)
                )
            }
            List(10) { idx -> byIndex[idx] ?: LevelAttemptStats(levelIndex = idx) }
        }.getOrElse { List(10) { LevelAttemptStats(levelIndex = it) } }
    }

    fun saveLevelAttemptStats(stats: List<LevelAttemptStats>) {
        val arr = JSONArray()
        for (st in stats.take(10)) {
            arr.put(
                JSONObject().apply {
                    put("lvl", st.levelIndex)
                    put("att", st.attempts)
                    put("win", st.victories)
                    put("def", st.defeats)
                    put("cl", st.consecutiveLosses)
                    put("nm", st.nearMisses)
                    put("bt", st.bestTimeSec.toDouble())
                }
            )
        }
        prefs.edit().putString(KEY_LEVEL_STATS, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "pastukh3d_local_store"
        private const val KEY_PROGRESS = "player_progress_v2"
        private const val KEY_ACTIVE_RUN = "active_run_snapshot_v2"
        private const val KEY_SESSIONS = "first_three_sessions_v2"
        private const val KEY_LEVEL_STATS = "sawtooth_level_stats_v1"
    }
}
