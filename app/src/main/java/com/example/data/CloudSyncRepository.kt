package com.example.data

import android.content.Context
import android.util.Log
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

/**
 * Firestore cloud backup repository strictly gated behind authenticated Google users.
 * Always targets the provisioned named Firestore database from firebase_applet_config.xml.
 */
class CloudSyncRepository(context: Context) {

    private val databaseId: String = context.getString(R.string.firestore_database_id)
    private val db: FirebaseFirestore by lazy { FirebaseFirestore.getInstance(databaseId) }

    private fun handleFirestoreError(error: Exception, operationType: String, path: String) {
        val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        val payload = JSONObject().apply {
            put("error", error.message ?: error.javaClass.simpleName)
            put("operationType", operationType)
            put("path", path)
            put(
                "authInfo",
                JSONObject().apply {
                    put("userId", currentUser?.uid ?: JSONObject.NULL)
                    put("email", currentUser?.email ?: JSONObject.NULL)
                    put("databaseId", databaseId)
                }
            )
            if (error is FirebaseFirestoreException) {
                put("firestoreCode", error.code.name)
            }
        }
        Log.e(TAG, "FirestoreError: $payload", error)
    }

    /**
     * Merges local progress with cloud document (taking the best values so first-session rewards are never overwritten)
     * and writes the merged progress back to `/users/{uid}`.
     */
    suspend fun syncAndMergeProgress(local: PlayerProgress): Result<PlayerProgress> {
        val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
            ?: return Result.failure(IllegalStateException("Требуется вход через Google"))

        val path = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()

            val merged = if (snap.exists()) {
                val remote = snap.toObject(FirestoreUserProgressDto::class.java)
                if (remote != null) mergeProgress(local, remote) else local
            } else {
                local
            }

            val starsList = List(10) { idx -> merged.levelStars.getOrElse(idx) { 0 }.coerceIn(0, 3) }
            val ownedIds = merged.ownedStickers.filterValues { it > 0 }.keys.sorted().take(36)
            if (snap.exists()) {
                val updateMap = hashMapOf<String, Any>(
                    "unlockedLevel" to merged.unlockedLevel.coerceIn(0, 9),
                    "woolCoins" to merged.woolCoins.coerceIn(0, 1_000_000),
                    "goldenHornCount" to merged.goldenHornCount.coerceIn(0, 999),
                    "swiftGallopCount" to merged.swiftGallopCount.coerceIn(0, 999),
                    "firstVictoryDone" to merged.firstVictoryDone,
                    "levelStars" to starsList,
                    "weeklyStreak" to merged.weeklyStreak.coerceIn(0, 365),
                    "lastDailyQuestDate" to merged.lastDailyQuestDate.take(16),
                    "completedDaysMask" to (merged.completedDaysMask and 0x7F),
                    "sevenDayStep" to merged.sevenDayStep.coerceIn(0, 6),
                    "lastSevenDayClaimDate" to merged.lastSevenDayClaimDate.take(16),
                    "duplicateStars" to merged.duplicateStars.coerceIn(0, 100_000),
                    "wildStickers" to merged.wildStickers.coerceIn(0, 99),
                    "prestigeLevel" to merged.prestigeLevel.coerceIn(0, 20),
                    "ownedStickerIds" to ownedIds,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updateMap).await()
            } else {
                val createMap = hashMapOf<String, Any>(
                    "userId" to uid,
                    "unlockedLevel" to merged.unlockedLevel.coerceIn(0, 9),
                    "woolCoins" to merged.woolCoins.coerceIn(0, 1_000_000),
                    "goldenHornCount" to merged.goldenHornCount.coerceIn(0, 999),
                    "swiftGallopCount" to merged.swiftGallopCount.coerceIn(0, 999),
                    "firstVictoryDone" to merged.firstVictoryDone,
                    "levelStars" to starsList,
                    "weeklyStreak" to merged.weeklyStreak.coerceIn(0, 365),
                    "lastDailyQuestDate" to merged.lastDailyQuestDate.take(16),
                    "completedDaysMask" to (merged.completedDaysMask and 0x7F),
                    "sevenDayStep" to merged.sevenDayStep.coerceIn(0, 6),
                    "lastSevenDayClaimDate" to merged.lastSevenDayClaimDate.take(16),
                    "duplicateStars" to merged.duplicateStars.coerceIn(0, 100_000),
                    "wildStickers" to merged.wildStickers.coerceIn(0, 99),
                    "prestigeLevel" to merged.prestigeLevel.coerceIn(0, 20),
                    "ownedStickerIds" to ownedIds,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createMap).await()
            }
            Result.success(merged)
        } catch (e: Exception) {
            handleFirestoreError(e, "syncAndMergeProgress", path)
            Result.failure(e)
        }
    }

    /**
     * Fetches remote LiveOps configuration (`liveops_config/current`) when signed in,
     * falling back gracefully to bundled seasonal schedule without rebuilding the app.
     */
    suspend fun fetchLiveOpsConfig(cohortSeed: String): LiveOpsConfig {
        val defaultCfg = LiveOpsConfig(cohortBucket = LiveOpsScheduler.assignDeterministicCohort(cohortSeed))
        val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull() ?: return defaultCfg
        return try {
            val snap = db.collection("liveops_config").document("current").get().await()
            if (!snap.exists()) return defaultCfg
            val goldIds = (snap.get("goldenBlitzCardIds") as? List<*>)
                ?.mapNotNull { (it as? Number)?.toInt() }
                ?.take(6)
                ?: defaultCfg.goldenBlitzCardIds
            LiveOpsConfig(
                configVersion = (snap.getLong("configVersion") ?: 1L).toInt(),
                activeEventId = snap.getString("activeEventId") ?: defaultCfg.activeEventId,
                activeEventTitle = snap.getString("activeEventTitle") ?: defaultCfg.activeEventTitle,
                activeEventSubtitle = snap.getString("activeEventSubtitle") ?: defaultCfg.activeEventSubtitle,
                goldenBlitzEnabled = snap.getBoolean("goldenBlitzEnabled") ?: defaultCfg.goldenBlitzEnabled,
                goldenBlitzCardIds = goldIds,
                packDropBonusEnabled = snap.getBoolean("packDropBonusEnabled") ?: false,
                eventPointsMultiplier = (snap.getDouble("eventPointsMultiplier") ?: 1.0).toFloat().coerceIn(0.5f, 3.0f),
                cohortBucket = LiveOpsScheduler.assignDeterministicCohort(uid)
            )
        } catch (e: Exception) {
            Log.d(TAG, "Using bundled LiveOps config: ${e.message}")
            defaultCfg
        }
    }

    /**
     * Publishes the signed-in shepherd's weekly valley contribution and fetches up to 7 real peers
     * for the compact Valley Brotherhood leaderboard & Cooperative Chest.
     */
    suspend fun syncAndFetchValleyLeague(
        weekId: String,
        displayName: String,
        score: Int,
        sheepContributed: Int,
        prestigeLevel: Int
    ): List<ValleyMemberEntry> {
        val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull() ?: return emptyList()
        val safeWeek = weekId.take(12).ifBlank { WeeklyEventCatalog.currentWeekId() }
        val docId = "${safeWeek}_$uid"
        val safeName = displayName.trim().take(24).ifBlank { "Пастух" }
        return try {
            val ref = db.collection("valley_league").document(docId)
            ref.set(
                hashMapOf(
                    "userId" to uid,
                    "weekId" to safeWeek,
                    "displayName" to safeName,
                    "score" to score.coerceIn(0, 1_000_000),
                    "sheepContributed" to sheepContributed.coerceIn(0, 100_000),
                    "prestigeLevel" to prestigeLevel.coerceIn(0, 20),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val querySnap = db.collection("valley_league")
                .whereEqualTo("weekId", safeWeek)
                .limit(12)
                .get()
                .await()

            querySnap.documents.mapNotNull { doc ->
                val memberUid = doc.getString("userId") ?: return@mapNotNull null
                ValleyMemberEntry(
                    id = memberUid,
                    name = doc.getString("displayName") ?: "Пастух",
                    score = (doc.getLong("score") ?: 0L).toInt(),
                    sheepContributed = (doc.getLong("sheepContributed") ?: 0L).toInt(),
                    prestigeLevel = (doc.getLong("prestigeLevel") ?: 0L).toInt(),
                    isCurrentUser = memberUid == uid
                )
            }
        } catch (e: Exception) {
            handleFirestoreError(e, "syncAndFetchValleyLeague", "valley_league/$docId")
            emptyList()
        }
    }

    /**
     * Uploads compact early-session telemetry (first 3 sessions) for signed-in users.
     */
    suspend fun uploadSessionTelemetry(records: List<SessionRecord>): Result<Unit> {
        val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
            ?: return Result.failure(IllegalStateException("Требуется вход через Google"))

        return try {
            for (rec in records.take(3)) {
                val docId = "session_${rec.sessionNumber}"
                val path = "users/$uid/sessions/$docId"
                val ref = db.collection("users").document(uid).collection("sessions").document(docId)
                val exists = ref.get().await().exists()
                val validOutcome = if (rec.outcome in ALLOWED_OUTCOMES) rec.outcome else "paused"
                if (exists) {
                    ref.update(
                        mapOf(
                            "levelIndex" to rec.levelIndex.coerceIn(0, 9),
                            "timeToFirstInputMs" to rec.timeToFirstInputMs.coerceIn(-1L, 3_600_000L),
                            "timeToFirstSheepMs" to rec.timeToFirstSheepMs.coerceIn(-1L, 3_600_000L),
                            "timeToFirstRewardMs" to rec.timeToFirstRewardMs.coerceIn(-1L, 3_600_000L),
                            "durationMs" to rec.durationMs.coerceIn(0L, 3_600_000L),
                            "idleStalls" to rec.idleStalls.coerceIn(0, 500),
                            "outcome" to validOutcome
                        )
                    ).await()
                } else {
                    ref.set(
                        hashMapOf(
                            "userId" to uid,
                            "sessionNumber" to rec.sessionNumber.coerceIn(1, 1000),
                            "levelIndex" to rec.levelIndex.coerceIn(0, 9),
                            "timeToFirstInputMs" to rec.timeToFirstInputMs.coerceIn(-1L, 3_600_000L),
                            "timeToFirstSheepMs" to rec.timeToFirstSheepMs.coerceIn(-1L, 3_600_000L),
                            "timeToFirstRewardMs" to rec.timeToFirstRewardMs.coerceIn(-1L, 3_600_000L),
                            "durationMs" to rec.durationMs.coerceIn(0L, 3_600_000L),
                            "idleStalls" to rec.idleStalls.coerceIn(0, 500),
                            "outcome" to validOutcome,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
                Log.d(TAG, "Synced telemetry $path")
            }
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, "uploadSessionTelemetry", "users/$uid/sessions")
            Result.failure(e)
        }
    }

    private fun mergeProgress(local: PlayerProgress, remote: FirestoreUserProgressDto): PlayerProgress {
        val mergedStars = List(10) { i ->
            maxOf(
                local.levelStars.getOrElse(i) { 0 },
                remote.levelStars.getOrElse(i) { 0 }
            ).coerceIn(0, 3)
        }
        val latestDate = maxOf(local.lastDailyQuestDate, remote.lastDailyQuestDate)
        val mergedStickers = local.ownedStickers.toMutableMap()
        for (remoteCardId in remote.ownedStickerIds) {
            if ((mergedStickers[remoteCardId] ?: 0) == 0) {
                mergedStickers[remoteCardId] = 1
            }
        }
        val latestSevenDayDate = maxOf(local.lastSevenDayClaimDate, remote.lastSevenDayClaimDate)
        return local.copy(
            unlockedLevel = maxOf(local.unlockedLevel, remote.unlockedLevel).coerceIn(0, 9),
            woolCoins = maxOf(local.woolCoins, remote.woolCoins),
            goldenHornCount = maxOf(local.goldenHornCount, remote.goldenHornCount),
            swiftGallopCount = maxOf(local.swiftGallopCount, remote.swiftGallopCount),
            firstVictoryDone = local.firstVictoryDone || remote.firstVictoryDone,
            levelStars = mergedStars,
            weeklyStreak = maxOf(local.weeklyStreak, remote.weeklyStreak),
            lastDailyQuestDate = latestDate,
            completedDaysMask = (local.completedDaysMask or remote.completedDaysMask) and 0x7F,
            sevenDayStep = maxOf(local.sevenDayStep, remote.sevenDayStep).coerceIn(0, 6),
            lastSevenDayClaimDate = latestSevenDayDate,
            duplicateStars = maxOf(local.duplicateStars, remote.duplicateStars),
            wildStickers = maxOf(local.wildStickers, remote.wildStickers),
            prestigeLevel = maxOf(local.prestigeLevel, remote.prestigeLevel),
            ownedStickers = mergedStickers
        )
    }

    companion object {
        private const val TAG = "CloudSyncRepository"
        private val ALLOWED_OUTCOMES = setOf("victory", "defeat", "paused", "abandoned")
    }
}
