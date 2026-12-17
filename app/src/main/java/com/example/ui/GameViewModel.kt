package com.example.ui

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ActiveSeasonalEvent
import com.example.data.CardPackTier
import com.example.data.CloudSyncRepository
import com.example.data.CloudSyncStatus
import com.example.data.DailyQuestType
import com.example.data.DuplicateExchangeOffer
import com.example.data.GoldenBlitzWindow
import com.example.data.GoogleAuthHelper
import com.example.data.LevelAttemptStats
import com.example.data.LiveOpsConfig
import com.example.data.LiveOpsScheduler
import com.example.data.LocalGameStore
import com.example.data.MetaLayerReducer
import com.example.data.PackOpenOutcome
import com.example.data.PlayerProgress
import com.example.data.SessionRecord
import com.example.data.StarVaultTier
import com.example.data.ValleyMemberEntry
import com.example.data.ValleySocialCatalog
import com.example.data.VictoryRewardSummary
import com.example.data.WeeklyEventCatalog
import com.example.game.audio.SoundEffectsEngine
import com.example.game.engine.DdaAdjustment
import com.example.game.engine.DynamicDifficultyEngine
import com.example.game.engine.PastureSimulation
import com.example.game.model.CameraZoomMode
import com.example.game.model.GamePhase
import com.example.game.model.HudSnapshot
import com.example.game.model.LevelCatalog
import com.example.game.model.LevelRole
import com.example.notifications.ShepherdReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

class GameViewModel(application: Application) : AndroidViewModel(application) {

    private val localStore = LocalGameStore(application)
    private val cloudRepo: CloudSyncRepository? by lazy {
        runCatching { CloudSyncRepository(getApplication()) }.getOrNull()
    }
    private val soundEngine = SoundEffectsEngine()

    private val _phase = MutableStateFlow(GamePhase.PLAYING)
    val phase: StateFlow<GamePhase> = _phase.asStateFlow()

    private val _selectedLevelIndex = MutableStateFlow(0)
    val selectedLevelIndex: StateFlow<Int> = _selectedLevelIndex.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _zoomMode = MutableStateFlow(CameraZoomMode.MEDIUM)
    val zoomMode: StateFlow<CameraZoomMode> = _zoomMode.asStateFlow()

    private val _hud = MutableStateFlow(HudSnapshot())
    val hud: StateFlow<HudSnapshot> = _hud.asStateFlow()

    private val _progress = MutableStateFlow(PlayerProgress())
    val progress: StateFlow<PlayerProgress> = _progress.asStateFlow()

    private val _lastVictoryReward = MutableStateFlow(VictoryRewardSummary())
    val lastVictoryReward: StateFlow<VictoryRewardSummary> = _lastVictoryReward.asStateFlow()

    private val _cloudStatus = MutableStateFlow<CloudSyncStatus>(CloudSyncStatus.LocalOnly)
    val cloudStatus: StateFlow<CloudSyncStatus> = _cloudStatus.asStateFlow()

    private val _showWeeklySheet = MutableStateFlow(false)
    val showWeeklySheet: StateFlow<Boolean> = _showWeeklySheet.asStateFlow()

    private val _showAlbumSheet = MutableStateFlow(false)
    val showAlbumSheet: StateFlow<Boolean> = _showAlbumSheet.asStateFlow()

    private val _showBrotherhoodSheet = MutableStateFlow(false)
    val showBrotherhoodSheet: StateFlow<Boolean> = _showBrotherhoodSheet.asStateFlow()

    private val _lastPackOutcome = MutableStateFlow<PackOpenOutcome?>(null)
    val lastPackOutcome: StateFlow<PackOpenOutcome?> = _lastPackOutcome.asStateFlow()

    private val _liveOpsConfig = MutableStateFlow(LiveOpsConfig())
    private val _activeEvent = MutableStateFlow(LiveOpsScheduler.resolveActiveEvent(LiveOpsConfig()))
    val activeEvent: StateFlow<ActiveSeasonalEvent> = _activeEvent.asStateFlow()

    private val _goldenBlitz = MutableStateFlow(LiveOpsScheduler.resolveGoldenBlitz(LiveOpsConfig()))
    val goldenBlitz: StateFlow<GoldenBlitzWindow> = _goldenBlitz.asStateFlow()

    private val _valleyLeague = MutableStateFlow<List<ValleyMemberEntry>>(emptyList())
    val valleyLeague: StateFlow<List<ValleyMemberEntry>> = _valleyLeague.asStateFlow()

    private var cloudValleyPeers: List<ValleyMemberEntry> = emptyList()
    @Volatile
    private var sessionRecords: List<SessionRecord> = emptyList()
    private var levelAttemptStats: List<LevelAttemptStats> = emptyList()

    private var currentSessionNumber: Int = 1
    private val sessionStartRealtimeMs: Long = SystemClock.elapsedRealtime()
    private var boosterRewardToggle: Boolean = false

    val simulation: PastureSimulation = PastureSimulation(
        onSoundEvent = { event -> soundEngine.play(event) },
        onPhaseChanged = { newPhase -> handleSimulationPhaseChanged(newPhase) },
        onBoosterChargeFull = { awardComboBooster() }
    )

    init {
        val loaded = localStore.loadProgress()
        currentSessionNumber = loaded.sessionCount + 1
        val nowHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY).coerceIn(9, 21)
        val initialEvent = LiveOpsScheduler.resolveActiveEvent(_liveOpsConfig.value)
        val eventSynced = if (loaded.activeEventId == initialEvent.eventId) {
            loaded
        } else {
            loaded.copy(
                activeEventId = initialEvent.eventId,
                eventPoints = 0,
                claimedEventMilestonesMask = 0
            )
        }
        val updatedProgress = eventSynced.copy(
            sessionCount = currentSessionNumber,
            preferredPlayHour = nowHour
        )
        _progress.value = updatedProgress
        levelAttemptStats = localStore.loadLevelAttemptStats()
        simulation.enableReplayRecording(currentSessionNumber <= 3)
        rebuildValleyLeague()

        // Instant mid-run state recovery after minimizing / process kill, OR zero-friction Level 1 launch
        val savedRun = localStore.loadActiveRunSnapshot()
        if (savedRun != null) {
            _selectedLevelIndex.value = savedRun.levelIndex
            simulation.restoreRunSnapshot(savedRun, GamePhase.PAUSED)
            _phase.value = GamePhase.PAUSED
            _hud.value = simulation.buildHudSnapshot()
        } else if (!updatedProgress.firstVictoryDone) {
            // Gameplay inside the first 60 seconds: launch straight into Level 1 with zero menu friction!
            _selectedLevelIndex.value = 0
            launchLevelWithSilentDda(0)
        } else {
            val defaultLvl = updatedProgress.unlockedLevel.coerceIn(0, LevelCatalog.TOTAL_LEVELS - 1)
            _selectedLevelIndex.value = defaultLvl
            simulation.loadLevel(defaultLvl, GamePhase.MENU)
            _phase.value = GamePhase.MENU
            _hud.value = simulation.buildHudSnapshot()
        }

        // Offload cold Firebase Auth/Firestore init, progress write, and replay history load off the UI thread
        viewModelScope.launch(Dispatchers.IO) {
            localStore.saveProgress(updatedProgress)
            sessionRecords = localStore.loadSessionRecords()

            // Check existing Google session silently (never forces auth before first victory)
            val existingUser = GoogleAuthHelper.currentUser()
            if (existingUser != null) {
                val label = existingUser.displayName?.takeIf { it.isNotBlank() }
                    ?: existingUser.email?.substringBefore("@")
                    ?: "Google"
                withContext(Dispatchers.Main) {
                    _cloudStatus.value = CloudSyncStatus.Synced(label)
                    syncProgressToCloudSilently()
                }
            }
        }

        // Poll lightweight HUD snapshots at ~30Hz while OpenGL renders at 60 FPS
        viewModelScope.launch {
            while (isActive) {
                if (_phase.value == GamePhase.PLAYING || _phase.value == GamePhase.VICTORY || _phase.value == GamePhase.DEFEAT) {
                    _hud.value = simulation.buildHudSnapshot()
                }
                delay(33L)
            }
        }
    }

    private fun handleSimulationPhaseChanged(newPhase: GamePhase) {
        if (newPhase == GamePhase.VICTORY) {
            localStore.clearActiveRunSnapshot()
            applyVictoryRewardsAndTelemetry()
        } else if (newPhase == GamePhase.DEFEAT) {
            localStore.clearActiveRunSnapshot()
            recordDefeatAttemptAndDda()
            flushSessionRecord("defeat", timeToFirstRewardMs = -1L)
        }
        _hud.value = simulation.buildHudSnapshot()
        _phase.value = newPhase
    }

    private fun computeSilentDdaForLevel(levelIndex: Int): DdaAdjustment {
        val levelCfg = LevelCatalog.getLevel(levelIndex)
        val stats = levelAttemptStats.getOrNull(levelIndex) ?: LevelAttemptStats(levelIndex)
        val p = _progress.value
        return DynamicDifficultyEngine.computeAdjustment(
            levelStats = stats,
            globalConsecutiveLosses = p.globalConsecutiveLosses,
            globalConsecutiveCleanWins = p.globalConsecutiveCleanWins,
            levelRole = levelCfg.role
        )
    }

    private fun launchLevelWithSilentDda(levelIndex: Int) {
        val clamped = levelIndex.coerceIn(0, LevelCatalog.TOTAL_LEVELS - 1)
        val dda = computeSilentDdaForLevel(clamped)
        simulation.loadLevel(clamped, GamePhase.PLAYING, dda)
        _phase.value = GamePhase.PLAYING
        _hud.value = simulation.buildHudSnapshot()
    }

    private fun recordDefeatAttemptAndDda() {
        val snap = simulation.buildHudSnapshot()
        val idx = snap.levelIndex.coerceIn(0, LevelCatalog.levels.lastIndex)
        val isNearMiss = snap.remainingActiveSheep in 1..2
        val currentStats = levelAttemptStats.toMutableList()
        while (currentStats.size < LevelCatalog.TOTAL_LEVELS) {
            currentStats.add(LevelAttemptStats(currentStats.size))
        }
        val prev = currentStats[idx]
        currentStats[idx] = prev.copy(
            attempts = prev.attempts + 1,
            defeats = prev.defeats + 1,
            consecutiveLosses = prev.consecutiveLosses + 1,
            nearMisses = prev.nearMisses + if (isNearMiss) 1 else 0
        )
        levelAttemptStats = currentStats
        localStore.saveLevelAttemptStats(currentStats)

        val updatedProgress = _progress.value.copy(
            globalConsecutiveLosses = _progress.value.globalConsecutiveLosses + 1,
            globalConsecutiveCleanWins = 0
        )
        _progress.value = updatedProgress
        localStore.saveProgress(updatedProgress)
    }

    private fun applyVictoryRewardsAndTelemetry() {
        val snap = simulation.buildHudSnapshot()
        val prev = WeeklyEventCatalog.normalizeForCurrentWeek(_progress.value)
        val wasFirstVictory = !prev.firstVictoryDone
        val nowElapsed = (SystemClock.elapsedRealtime() - sessionStartRealtimeMs).coerceAtLeast(1000L)
        val tfrMs = if (wasFirstVictory) nowElapsed else -1L

        val prestigeMult = 1f + prev.prestigeLevel * 0.20f
        val baseCoins = ((25 + snap.starsEarned * 15 + snap.levelIndex * 10) * prestigeMult).toInt()
        val comboBonus = if (snap.maxCombo >= 2) snap.maxCombo * 8 else 0
        val firstVictoryBonusHorn = if (wasFirstVictory) 1 else 0
        val firstVictoryBonusGallop = if (wasFirstVictory) 1 else 0

        // Core Loop directly feeds the Meta-layer: Sticker Packs, Seasonal Event Points & Valley Chest
        val levelCfg = LevelCatalog.getLevel(snap.levelIndex)
        val awardedPack = when {
            levelCfg.role == LevelRole.PEAK && snap.starsEarned >= 3 -> CardPackTier.GOLD
            snap.starsEarned >= 3 || snap.maxCombo >= 3 || _liveOpsConfig.value.packDropBonusEnabled -> CardPackTier.SILVER
            else -> CardPackTier.BRONZE
        }
        val activeEv = _activeEvent.value
        val rawEventPts = snap.pennedSheep * activeEv.pointsPerSheep +
            (if (snap.maxCombo >= 2) activeEv.comboBonusPoints else 0)
        val eventPtsEarned = (rawEventPts * _liveOpsConfig.value.eventPointsMultiplier).toInt().coerceAtLeast(10)
        val leaguePtsEarned = snap.pennedSheep * 10 + snap.starsEarned * 20 + snap.maxCombo * 12

        // Update best stars & next unlocked level
        val newStars = prev.levelStars.toMutableList()
        while (newStars.size < LevelCatalog.TOTAL_LEVELS) newStars.add(0)
        if (snap.levelIndex in newStars.indices) {
            newStars[snap.levelIndex] = maxOf(newStars[snap.levelIndex], snap.starsEarned)
        }
        val nextUnlocked = maxOf(prev.unlockedLevel, (snap.levelIndex + 1).coerceAtMost(LevelCatalog.levels.lastIndex))

        // Record empirical victory stats for Sawtooth calibration & bidirectional DDA
        val idx = snap.levelIndex.coerceIn(0, LevelCatalog.levels.lastIndex)
        val statsList = levelAttemptStats.toMutableList()
        while (statsList.size < LevelCatalog.TOTAL_LEVELS) {
            statsList.add(LevelAttemptStats(statsList.size))
        }
        val prevStat = statsList[idx]
        val bestTime = if (prevStat.bestTimeSec <= 0f) snap.elapsedSec else minOf(prevStat.bestTimeSec, snap.elapsedSec)
        statsList[idx] = prevStat.copy(
            attempts = prevStat.attempts + 1,
            victories = prevStat.victories + 1,
            consecutiveLosses = 0,
            bestTimeSec = bestTime
        )
        levelAttemptStats = statsList
        localStore.saveLevelAttemptStats(statsList)

        val isCleanMasteryWin = snap.starsEarned >= 3 && snap.lostSheep == 0
        val nextCleanWinStreak = if (isCleanMasteryWin) prev.globalConsecutiveCleanWins + 1 else 0

        // Evaluate today's Weekly Event micro-quest
        val todayQuest = WeeklyEventCatalog.todayQuest()
        val alreadyDoneToday = WeeklyEventCatalog.isTodayCompleted(prev)
        var newDailyProgress = prev.dailyQuestProgress
        var completedDailyNow = false
        var dailyCoins = 0
        var dailyHorn = 0
        var dailyGallop = 0
        var newMask = prev.completedDaysMask
        var newLastDate = prev.lastDailyQuestDate
        var newStreak = prev.weeklyStreak

        if (!alreadyDoneToday) {
            val delta = when (todayQuest.type) {
                DailyQuestType.PEN_SHEEP, DailyQuestType.WEEKEND_FLOCK -> snap.pennedSheep
                DailyQuestType.REACH_COMBO -> if (snap.maxCombo >= todayQuest.targetValue) todayQuest.targetValue else snap.maxCombo
                DailyQuestType.CHASE_WOLF_OR_WIN -> if (snap.wolvesChased >= 1 || snap.pennedSheep > 0) 1 else 0
                DailyQuestType.BEAT_SUNSET_MARGIN -> if (snap.sunsetRemainingSec >= 15f) 1 else 0
                DailyQuestType.ZERO_LOSS_WIN -> if (snap.lostSheep == 0) 1 else 0
                DailyQuestType.THREE_STAR_WIN -> if (snap.starsEarned >= 3) 1 else 0
            }
            newDailyProgress = when (todayQuest.type) {
                DailyQuestType.PEN_SHEEP, DailyQuestType.WEEKEND_FLOCK -> prev.dailyQuestProgress + delta
                else -> maxOf(prev.dailyQuestProgress, delta)
            }
            if (newDailyProgress >= todayQuest.targetValue) {
                completedDailyNow = true
                dailyCoins = todayQuest.rewardCoins
                dailyHorn = todayQuest.rewardHorn
                dailyGallop = todayQuest.rewardGallop
                newMask = (prev.completedDaysMask or (1 shl todayQuest.dayIndex)) and 0x7F
                newLastDate = WeeklyEventCatalog.todayDateKey()
                newStreak = prev.weeklyStreak + 1
            }
        }

        val withPack = MetaLayerReducer.addPack(prev, awardedPack)
        val withQuestPack = if (completedDailyNow) MetaLayerReducer.addPack(withPack, CardPackTier.BRONZE) else withPack
        val updated = withQuestPack.copy(
            unlockedLevel = nextUnlocked,
            woolCoins = prev.woolCoins + baseCoins + comboBonus + dailyCoins,
            goldenHornCount = (prev.goldenHornCount + firstVictoryBonusHorn + dailyHorn).coerceAtMost(999),
            swiftGallopCount = (prev.swiftGallopCount + firstVictoryBonusGallop + dailyGallop).coerceAtMost(999),
            firstVictoryDone = true,
            levelStars = newStars,
            weeklyStreak = newStreak,
            lastDailyQuestDate = newLastDate,
            completedDaysMask = newMask,
            weekId = WeeklyEventCatalog.currentWeekId(),
            dailyQuestProgress = newDailyProgress,
            globalConsecutiveLosses = 0,
            globalConsecutiveCleanWins = nextCleanWinStreak,
            activeEventId = activeEv.eventId,
            eventPoints = prev.eventPoints + eventPtsEarned,
            weeklyValleySheep = prev.weeklyValleySheep + snap.pennedSheep,
            weeklyLeagueScore = prev.weeklyLeagueScore + leaguePtsEarned
        )

        _progress.value = updated
        localStore.saveProgress(updated)
        rebuildValleyLeague()
        refreshReminderIfOptedIn(updated)

        _lastVictoryReward.value = VictoryRewardSummary(
            baseCoins = baseCoins,
            comboBonusCoins = comboBonus,
            dailyQuestBonusCoins = dailyCoins,
            bonusHornAwarded = firstVictoryBonusHorn + dailyHorn,
            bonusGallopAwarded = firstVictoryBonusGallop + dailyGallop,
            dailyQuestCompletedNow = completedDailyNow,
            isFirstVictory = wasFirstVictory,
            timeToFirstRewardMs = tfrMs,
            maxCombo = snap.maxCombo,
            awardedPackTier = awardedPack,
            eventPointsEarned = eventPtsEarned
        )

        flushSessionRecord("victory", timeToFirstRewardMs = tfrMs)
        syncProgressToCloudSilently()
    }

    private fun awardComboBooster() {
        val current = _progress.value
        boosterRewardToggle = !boosterRewardToggle
        val updated = if (boosterRewardToggle) {
            current.copy(goldenHornCount = (current.goldenHornCount + 1).coerceAtMost(99))
        } else {
            current.copy(swiftGallopCount = (current.swiftGallopCount + 1).coerceAtMost(99))
        }
        _progress.value = updated
        localStore.saveProgress(updated)
    }

    private fun flushSessionRecord(outcome: String, timeToFirstRewardMs: Long) {
        if (currentSessionNumber > 3) return
        val firstInputMs = if (simulation.firstInputElapsedSec >= 0f) (simulation.firstInputElapsedSec * 1000f).toLong() else -1L
        val firstSheepMs = if (simulation.firstSheepElapsedSec >= 0f) (simulation.firstSheepElapsedSec * 1000f).toLong() else -1L
        val durationMs = (simulation.elapsedSec * 1000f).toLong().coerceAtLeast(0L)
        val record = SessionRecord(
            sessionNumber = currentSessionNumber,
            levelIndex = simulation.level.index,
            timeToFirstInputMs = firstInputMs,
            timeToFirstSheepMs = firstSheepMs,
            timeToFirstRewardMs = timeToFirstRewardMs,
            durationMs = durationMs,
            idleStalls = simulation.idleStalls,
            outcome = outcome,
            frames = simulation.getRecordedReplayFrames()
        )
        localStore.saveSessionRecord(record)
        sessionRecords = localStore.loadSessionRecords()
    }

    fun selectLevel(index: Int) {
        val maxAllowed = _progress.value.unlockedLevel.coerceIn(0, LevelCatalog.levels.lastIndex)
        val clamped = index.coerceIn(0, maxAllowed)
        _selectedLevelIndex.value = clamped
        if (_phase.value == GamePhase.MENU) {
            simulation.loadLevel(clamped, GamePhase.MENU)
        }
    }

    fun startSelectedLevel() {
        val idx = _selectedLevelIndex.value
        localStore.clearActiveRunSnapshot()
        launchLevelWithSilentDda(idx)
    }

    fun restartLevel() {
        localStore.clearActiveRunSnapshot()
        launchLevelWithSilentDda(_selectedLevelIndex.value)
    }

    fun startNextLevel() {
        val next = (_selectedLevelIndex.value + 1) % LevelCatalog.levels.size
        _selectedLevelIndex.value = next
        localStore.clearActiveRunSnapshot()
        launchLevelWithSilentDda(next)
    }

    fun pauseGame() {
        if (_phase.value == GamePhase.PLAYING) {
            synchronized(simulation.stateLock) {
                simulation.phase = GamePhase.PAUSED
                simulation.shepherdInputX = 0f
                simulation.shepherdInputZ = 0f
                simulation.dogInputX = 0f
                simulation.dogInputZ = 0f
            }
            localStore.saveActiveRunSnapshot(simulation.exportRunSnapshot())
            flushSessionRecord("paused", timeToFirstRewardMs = -1L)
            _phase.value = GamePhase.PAUSED
        }
    }

    /**
     * Called on ON_PAUSE / ON_STOP: persists active run synchronously so the app restores immediately after minimizing.
     */
    fun saveActiveRunAndPause() {
        if (_phase.value == GamePhase.PLAYING) {
            pauseGame()
        } else if (_phase.value == GamePhase.PAUSED) {
            localStore.saveActiveRunSnapshot(simulation.exportRunSnapshot())
        }
    }

    fun resumeGame() {
        if (_phase.value == GamePhase.PAUSED) {
            synchronized(simulation.stateLock) {
                simulation.phase = GamePhase.PLAYING
            }
            _phase.value = GamePhase.PLAYING
        }
    }

    fun returnToMenu() {
        localStore.clearActiveRunSnapshot()
        _showWeeklySheet.value = false
        _showAlbumSheet.value = false
        _showBrotherhoodSheet.value = false
        _lastPackOutcome.value = null
        simulation.loadLevel(_selectedLevelIndex.value, GamePhase.MENU)
        _phase.value = GamePhase.MENU
    }

    fun setShepherdJoystick(x: Float, z: Float) {
        simulation.shepherdInputX = x
        simulation.shepherdInputZ = z
    }

    fun setDogJoystick(x: Float, z: Float) {
        simulation.dogInputX = x
        simulation.dogInputZ = z
    }

    fun triggerBark() {
        simulation.triggerDogBark()
    }

    fun triggerWhistle() {
        simulation.triggerShepherdWhistle()
    }

    fun triggerGoldenHorn() {
        val current = _progress.value
        if (current.goldenHornCount <= 0) return
        if (simulation.triggerGoldenHorn()) {
            val updated = current.copy(goldenHornCount = current.goldenHornCount - 1)
            _progress.value = updated
            localStore.saveProgress(updated)
        }
    }

    fun triggerSwiftGallop() {
        val current = _progress.value
        if (current.swiftGallopCount <= 0) return
        if (simulation.triggerSwiftGallop()) {
            val updated = current.copy(swiftGallopCount = current.swiftGallopCount - 1)
            _progress.value = updated
            localStore.saveProgress(updated)
        }
    }

    fun toggleMute() {
        val next = !_isMuted.value
        _isMuted.value = next
        soundEngine.isMuted = next
    }

    fun cycleCameraZoom() {
        val next = when (_zoomMode.value) {
            CameraZoomMode.CLOSE -> CameraZoomMode.MEDIUM
            CameraZoomMode.MEDIUM -> CameraZoomMode.WIDE
            CameraZoomMode.WIDE -> CameraZoomMode.CLOSE
        }
        _zoomMode.value = next
        simulation.zoomMode = next
    }

    fun openWeeklySheet(show: Boolean) {
        _showWeeklySheet.value = show
    }

    fun openAlbumSheet(show: Boolean) {
        _showAlbumSheet.value = show
        if (!show) _lastPackOutcome.value = null
    }

    fun openBrotherhoodSheet(show: Boolean) {
        if (show) rebuildValleyLeague()
        _showBrotherhoodSheet.value = show
    }

    fun dismissPackOutcome() {
        _lastPackOutcome.value = null
    }

    fun claimSevenDayReward() {
        val result = MetaLayerReducer.claimSevenDayReward(_progress.value) ?: return
        val (updated, _) = result
        persistMetaProgress(updated)
        refreshReminderIfOptedIn(updated)
    }

    fun openNextCardPack(preferredTier: CardPackTier? = null) {
        val current = _progress.value
        val tier = preferredTier ?: MetaLayerReducer.nextAvailablePackTier(current) ?: return
        val result = MetaLayerReducer.openPack(current, tier) ?: return
        val (updated, outcome) = result
        persistMetaProgress(updated)
        _lastPackOutcome.value = outcome
    }

    fun openStarVault(tier: StarVaultTier) {
        val updated = MetaLayerReducer.openStarVault(_progress.value, tier) ?: return
        persistMetaProgress(updated)
        // Automatically open the freshly awarded vault pack so the reward feels immediate & joyful!
        openNextCardPack(tier.rewardPack)
    }

    fun useWildStickerOnCard(cardId: Int) {
        val result = MetaLayerReducer.applyWildSticker(_progress.value, cardId) ?: return
        persistMetaProgress(result.first)
    }

    fun exchangeDuplicateCard(offer: DuplicateExchangeOffer) {
        val result = MetaLayerReducer.executeDuplicateExchange(_progress.value, offer) ?: return
        persistMetaProgress(result.first)
    }

    fun advancePrestigeCycle() {
        val updated = MetaLayerReducer.advancePrestigeCycle(_progress.value) ?: return
        persistMetaProgress(updated)
        rebuildValleyLeague()
    }

    fun claimEventMilestone(milestoneIndex: Int) {
        val updated = MetaLayerReducer.claimEventMilestone(_progress.value, _activeEvent.value, milestoneIndex) ?: return
        persistMetaProgress(updated)
    }

    fun claimValleyChestMilestone(milestoneIndex: Int) {
        val totalSheep = _valleyLeague.value.sumOf { it.sheepContributed }
        val updated = MetaLayerReducer.claimValleyChestMilestone(_progress.value, totalSheep, milestoneIndex) ?: return
        persistMetaProgress(updated)
    }

    fun setRemindersEnabled(enabled: Boolean) {
        val ctx = getApplication<Application>()
        val updated = _progress.value.copy(remindersEnabled = enabled)
        _progress.value = updated
        localStore.saveProgress(updated)
        if (enabled) {
            refreshReminderIfOptedIn(updated)
        } else {
            ShepherdReminderScheduler.cancelReminder(ctx)
        }
    }

    private fun refreshReminderIfOptedIn(p: PlayerProgress) {
        if (!p.remindersEnabled) return
        val ctx = getApplication<Application>()
        val tomorrow = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }
        val blitzTomorrow = LiveOpsScheduler.resolveGoldenBlitz(_liveOpsConfig.value, tomorrow).active
        ShepherdReminderScheduler.scheduleNextHelpfulReminder(
            context = ctx,
            preferredHour = p.preferredPlayHour,
            nextRewardDayNumber = (p.sevenDayStep + 1).coerceIn(1, 7),
            goldenBlitzTomorrow = blitzTomorrow
        )
    }

    private fun persistMetaProgress(updated: PlayerProgress) {
        _progress.value = updated
        localStore.saveProgress(updated)
        syncProgressToCloudSilently()
    }

    private fun rebuildValleyLeague() {
        val p = _progress.value
        val playerLabel = when (val st = _cloudStatus.value) {
            is CloudSyncStatus.Synced -> st.accountLabel
            else -> "Вы"
        }
        _valleyLeague.value = ValleySocialCatalog.buildCompactLeague(
            playerName = playerLabel,
            playerScore = p.weeklyLeagueScore,
            playerSheep = p.weeklyValleySheep,
            playerPrestige = p.prestigeLevel,
            cloudPeers = cloudValleyPeers,
            dayOfWeekIndex = WeeklyEventCatalog.currentDayIndex()
        )
    }

    fun signInWithGoogle(context: Context) {
        if (_cloudStatus.value is CloudSyncStatus.Syncing) return
        viewModelScope.launch {
            _cloudStatus.value = CloudSyncStatus.Syncing
            val authResult = GoogleAuthHelper.signInWithGoogle(context)
            authResult.fold(
                onSuccess = { user ->
                    val label = user.displayName?.takeIf { it.isNotBlank() }
                        ?: user.email?.substringBefore("@")
                        ?: "Google"
                    val repo = cloudRepo
                    if (repo == null) {
                        _cloudStatus.value = CloudSyncStatus.Synced(label)
                        rebuildValleyLeague()
                        return@fold
                    }
                    val mergedResult = repo.syncAndMergeProgress(_progress.value)
                    mergedResult.fold(
                        onSuccess = { merged ->
                            _progress.value = merged
                            localStore.saveProgress(merged)
                            repo.uploadSessionTelemetry(sessionRecords)
                            refreshRemoteLiveOpsAndLeague(repo, label, merged)
                            _cloudStatus.value = CloudSyncStatus.Synced(label)
                        },
                        onFailure = { err ->
                            _cloudStatus.value = CloudSyncStatus.Error(err.message ?: "Ошибка синхронизации")
                        }
                    )
                },
                onFailure = { err ->
                    _cloudStatus.value = CloudSyncStatus.Error(err.message ?: "Не удалось войти")
                }
            )
        }
    }

    fun signOutGoogle(context: Context) {
        viewModelScope.launch {
            GoogleAuthHelper.signOut(context)
            cloudValleyPeers = emptyList()
            _cloudStatus.value = CloudSyncStatus.LocalOnly
            rebuildValleyLeague()
        }
    }

    private fun syncProgressToCloudSilently() {
        viewModelScope.launch(Dispatchers.IO) {
            val user = GoogleAuthHelper.currentUser() ?: return@launch
            val repo = cloudRepo ?: return@launch
            val res = repo.syncAndMergeProgress(_progress.value)
            res.onSuccess { merged ->
                localStore.saveProgress(merged)
                repo.uploadSessionTelemetry(sessionRecords)
                val label = user.displayName?.takeIf { it.isNotBlank() }
                    ?: user.email?.substringBefore("@")
                    ?: "Google"
                withContext(Dispatchers.Main) {
                    _progress.value = merged
                    _cloudStatus.value = CloudSyncStatus.Synced(label)
                }
                refreshRemoteLiveOpsAndLeague(repo, label, merged)
            }
        }
    }

    private suspend fun refreshRemoteLiveOpsAndLeague(
        repo: CloudSyncRepository,
        playerLabel: String,
        progress: PlayerProgress
    ) {
        val (cfg, peers) = withContext(Dispatchers.IO) {
            val loadedCfg = repo.fetchLiveOpsConfig(playerLabel)
            val loadedPeers = repo.syncAndFetchValleyLeague(
                weekId = progress.weekId,
                displayName = playerLabel,
                score = progress.weeklyLeagueScore,
                sheepContributed = progress.weeklyValleySheep,
                prestigeLevel = progress.prestigeLevel
            )
            loadedCfg to loadedPeers
        }
        withContext(Dispatchers.Main) {
            _liveOpsConfig.value = cfg
            _activeEvent.value = LiveOpsScheduler.resolveActiveEvent(cfg)
            _goldenBlitz.value = LiveOpsScheduler.resolveGoldenBlitz(cfg)
            cloudValleyPeers = peers
            rebuildValleyLeague()
        }
    }

    override fun onCleared() {
        super.onCleared()
        soundEngine.release()
    }
}
