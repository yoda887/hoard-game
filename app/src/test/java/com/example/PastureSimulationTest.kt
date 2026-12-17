package com.example

import com.example.data.CardPackTier
import com.example.data.LevelAttemptStats
import com.example.data.LiveOpsConfig
import com.example.data.LiveOpsScheduler
import com.example.data.MetaLayerReducer
import com.example.data.PlayerProgress
import com.example.data.SevenDayRewardCatalog
import com.example.data.StarVaultTier
import com.example.data.StickerAlbumCatalog
import com.example.data.ValleySocialCatalog
import com.example.data.WeeklyEventCatalog
import com.example.game.engine.DdaAdjustment
import com.example.game.engine.DynamicDifficultyEngine
import com.example.game.engine.FlockSpatialHashGrid
import com.example.game.engine.PastureSimulation
import com.example.game.engine.SoundEvent
import com.example.game.model.DefeatReason
import com.example.game.model.DogMode
import com.example.game.model.GamePhase
import com.example.game.model.LevelCatalog
import com.example.game.model.LevelRole
import com.example.game.model.ObstacleType
import com.example.game.model.SheepArchetype
import com.example.game.model.SheepEntity
import com.example.game.model.WolfBehavior
import com.example.game.model.WolfEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class PastureSimulationTest {

    @Test
    fun tenLevelSawtoothProgressionHasTwoArcsWithReliefAndPeaks() {
        assertEquals(LevelCatalog.TOTAL_LEVELS, LevelCatalog.levels.size)
        assertEquals(10, LevelCatalog.levels.size)

        val l1 = LevelCatalog.getLevel(0)
        val l2 = LevelCatalog.getLevel(1)
        val l3 = LevelCatalog.getLevel(2)
        val l4 = LevelCatalog.getLevel(3)
        val l5 = LevelCatalog.getLevel(4)
        val l6 = LevelCatalog.getLevel(5)
        val l7 = LevelCatalog.getLevel(6)
        val l10 = LevelCatalog.getLevel(9)

        // Level 1: Fast first-60s reward, 6 sheep, no wolves, no booster clutter
        assertEquals(6, l1.sheepCount)
        assertEquals(0, l1.maxSimultaneousWolves)
        assertFalse(l1.boostersUnlocked)
        assertEquals(LevelRole.ONBOARDING, l1.role)
        assertEquals(0.30f, l1.targetDifficulty, 0.01f)

        // Level 2: Introduces wolf + bark/whistle
        assertEquals(10, l2.sheepCount)
        assertEquals(1, l2.maxSimultaneousWolves)
        assertFalse(l2.boostersUnlocked)

        // Level 3: Twin corrals + unlocks both boosters
        assertEquals(14, l3.sheepCount)
        assertEquals(2, l3.pens.size)
        assertTrue(l3.boostersUnlocked)

        // Arc 1 climbs monotonically to Level 5 Peak (85%)
        assertTrue(l1.targetDifficulty < l2.targetDifficulty)
        assertTrue(l2.targetDifficulty < l3.targetDifficulty)
        assertTrue(l3.targetDifficulty < l4.targetDifficulty)
        assertTrue(l4.targetDifficulty < l5.targetDifficulty)
        assertEquals(LevelRole.PEAK, l5.role)
        assertEquals(0.85f, l5.targetDifficulty, 0.01f)
        assertEquals(1, l5.arcIndex)

        // Arc 2 opens with a sharp Relief drop at Level 6 (35%) to prevent hedonic adaptation
        assertEquals(2, l6.arcIndex)
        assertEquals(LevelRole.RELIEF, l6.role)
        assertEquals(0.35f, l6.targetDifficulty, 0.01f)
        assertTrue("Relief level must drop sharply below Arc 1 peak", l6.targetDifficulty < l5.targetDifficulty - 0.40f)
        assertTrue("Arc 2 resumes rising after Relief", l7.targetDifficulty > l6.targetDifficulty)

        // Arc 2 climbs to Level 10 Peak (90%)
        assertEquals(LevelRole.PEAK, l10.role)
        assertEquals(0.90f, l10.targetDifficulty, 0.01f)
        assertEquals(20, l10.sheepCount)
        assertEquals(2, l10.maxSimultaneousWolves)
    }

    @Test
    fun dynamicDifficultyEngineAdjustsBidirectionallyAndRespectsReliefLevels() {
        val neutral = DynamicDifficultyEngine.computeAdjustment(
            levelStats = LevelAttemptStats(levelIndex = 3),
            globalConsecutiveLosses = 0,
            globalConsecutiveCleanWins = 0,
            levelRole = LevelRole.RISING
        )
        assertEquals(0f, neutral.flowOffset, 0.001f)
        assertEquals(1f, neutral.sunsetTimeScale, 0.001f)

        // After 2+ consecutive losses: supportive shift widens daylight, reaction window, gate funnel & combo window
        val supportive = DynamicDifficultyEngine.computeAdjustment(
            levelStats = LevelAttemptStats(levelIndex = 4, attempts = 3, defeats = 3, consecutiveLosses = 3),
            globalConsecutiveLosses = 3,
            globalConsecutiveCleanWins = 0,
            levelRole = LevelRole.PEAK
        )
        assertTrue(supportive.flowOffset < 0f)
        assertTrue(supportive.sunsetTimeScale > 1f)
        assertTrue(supportive.wolfSpeedScale < 1f)
        assertTrue(supportive.wolfLungeWindowSec > 2.35f)
        assertTrue(supportive.gateFunnelScale > 1f)
        assertTrue(supportive.comboWindowScale > 1f)

        // After 2+ clean 3-star wins on RISING/PEAK: subtle upward challenge
        val mastery = DynamicDifficultyEngine.computeAdjustment(
            levelStats = LevelAttemptStats(levelIndex = 7),
            globalConsecutiveLosses = 0,
            globalConsecutiveCleanWins = 3,
            levelRole = LevelRole.RISING
        )
        assertTrue(mastery.flowOffset > 0f)
        assertTrue(mastery.wolfSpeedScale > 1f)
        assertTrue(mastery.sunsetTimeScale < 1f)

        // Relief & Onboarding levels NEVER tighten upward
        val reliefMastery = DynamicDifficultyEngine.computeAdjustment(
            levelStats = LevelAttemptStats(levelIndex = 5),
            globalConsecutiveLosses = 0,
            globalConsecutiveCleanWins = 4,
            levelRole = LevelRole.RELIEF
        )
        assertEquals(0f, reliefMastery.flowOffset, 0.001f)
        assertEquals(1f, reliefMastery.wolfSpeedScale, 0.001f)

        // Empirical churn detection
        assertFalse(DynamicDifficultyEngine.isChurnRisk(LevelAttemptStats(levelIndex = 0, attempts = 2, victories = 0, defeats = 2)))
        assertTrue(DynamicDifficultyEngine.isChurnRisk(LevelAttemptStats(levelIndex = 4, attempts = 4, victories = 1, defeats = 3)))
        assertFalse(DynamicDifficultyEngine.isChurnRisk(LevelAttemptStats(levelIndex = 2, attempts = 4, victories = 3, defeats = 1)))
    }

    @Test
    fun simulationAppliesDdaSunsetScalingAndPopulatesNearMissHudFields() {
        val sim = PastureSimulation(onSoundEvent = {}, onPhaseChanged = {})
        val dda = DdaAdjustment(flowOffset = -0.68f, sunsetTimeScale = 1.12f, wolfSpeedScale = 0.91f)
        val level5 = LevelCatalog.getLevel(4)

        sim.loadLevel(4, GamePhase.PLAYING, dda)
        assertEquals(level5.sunsetDurationSec * 1.12f, sim.sunsetDurationSec, 0.05f)

        val hud = sim.buildHudSnapshot()
        assertEquals(LevelRole.PEAK, hud.levelRole)
        assertEquals(level5.sheepCount, hud.remainingActiveSheep)
    }

    @Test
    fun penningSheepWithinWindowBuildsComboAndReachesVictory() {
        val sounds = mutableListOf<SoundEvent>()
        var lastPhase = GamePhase.MENU
        val sim = PastureSimulation(
            onSoundEvent = { sounds.add(it) },
            onPhaseChanged = { lastPhase = it }
        )
        sim.loadLevel(0, GamePhase.PLAYING)
        val pen = sim.level.pens.first()

        // Move all 6 sheep inside the pen
        synchronized(sim.stateLock) {
            sim.sheep.forEachIndexed { idx, s ->
                s.x = pen.centerX + (idx % 3 - 1) * 0.6f
                s.z = pen.centerZ + (idx / 3 - 0.5f) * 0.6f
            }
        }
        sim.step(0.03f)

        assertEquals(GamePhase.VICTORY, lastPhase)
        assertEquals(6, sim.sheep.count { it.isPenned })
        assertTrue("Expected combo >= 2 when penning flock together", sim.maxCombo >= 2)
        assertTrue(sounds.contains(SoundEvent.VICTORY))
    }

    @Test
    fun sunsetTimerReachesNightfallDefeat() {
        var lastPhase = GamePhase.PLAYING
        val sim = PastureSimulation(
            onSoundEvent = {},
            onPhaseChanged = { lastPhase = it }
        )
        sim.loadLevel(0, GamePhase.PLAYING)

        // Step past the full sunset duration
        val steps = ((sim.sunsetDurationSec + 2f) / 0.05f).toInt()
        repeat(steps) {
            if (sim.phase == GamePhase.PLAYING) {
                sim.step(0.05f)
            }
        }

        assertEquals(GamePhase.DEFEAT, lastPhase)
        assertEquals(DefeatReason.NIGHTFALL, sim.defeatReason)
        assertEquals(1f, sim.duskProgress, 0.01f)
    }

    @Test
    fun boostersAndSnapshotRoundtripPreserveState() {
        val sim = PastureSimulation(onSoundEvent = {}, onPhaseChanged = {})
        sim.loadLevel(2, GamePhase.PLAYING)
        sim.enableReplayRecording(true)

        // Simulate movement input and step forward
        sim.shepherdInputX = 1f
        sim.shepherdInputZ = 0f
        repeat(20) { sim.step(0.05f) }

        assertTrue("First input elapsed time should be captured", sim.firstInputElapsedSec >= 0f)
        assertTrue("4Hz replay frames should be captured", sim.getRecordedReplayFrames().isNotEmpty())

        assertTrue(sim.triggerGoldenHorn())
        assertTrue(sim.triggerSwiftGallop())
        assertTrue(sim.goldenHornActiveTimer > 0f)
        assertTrue(sim.swiftGallopActiveTimer > 0f)

        // Export and restore into a brand new simulation instance
        val snapshot = sim.exportRunSnapshot()
        val restored = PastureSimulation(onSoundEvent = {}, onPhaseChanged = {})
        restored.restoreRunSnapshot(snapshot, GamePhase.PAUSED)

        assertEquals(snapshot.levelIndex, restored.level.index)
        assertEquals(snapshot.sunsetRemainingSec, restored.sunsetRemainingSec, 0.01f)
        assertEquals(snapshot.shepherdX, restored.shepherd.x, 0.01f)
        assertEquals(snapshot.sheep.size, restored.sheep.size)
        assertEquals(GamePhase.PAUSED, restored.phase)
    }

    @Test
    fun goldenHornScaresActiveWolf() {
        val sim = PastureSimulation(onSoundEvent = {}, onPhaseChanged = {})
        sim.loadLevel(1, GamePhase.PLAYING)
        // Step until wolf spawns (wolfFirstSpawnSec = 11f)
        repeat(240) { sim.step(0.05f) }
        assertTrue("Wolf should have spawned on level 2", sim.wolves.any { it.alive })

        assertTrue(sim.triggerGoldenHorn())
        assertTrue(
            "Golden Horn should scare all active wolves into FLEEING",
            sim.wolves.all { !it.alive || it.behavior == WolfBehavior.FLEEING }
        )
    }

    @Test
    fun weeklyEventCatalogCoversAllSevenDaysAndNormalizesWeeks() {
        assertEquals(7, WeeklyEventCatalog.weekQuests.size)
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 16) // Wednesday
        }
        val quest = WeeklyEventCatalog.todayQuest(cal)
        assertEquals(2, quest.dayIndex)
        assertEquals("Ср", quest.shortDayLabel)

        val oldProgress = PlayerProgress(weekId = "2026-W01", completedDaysMask = 0b111, weeklyStreak = 3)
        val normalized = WeeklyEventCatalog.normalizeForCurrentWeek(oldProgress, cal)
        assertEquals(0, normalized.completedDaysMask)
        assertEquals(3, normalized.weeklyStreak) // Non-punishing soft streak preserved!
    }

    @Test
    fun sevenDayGrandPrizeExceedsCombinedFirstSixDays() {
        val firstSixCoins = SevenDayRewardCatalog.days.take(6).sumOf { it.coins }
        val day7 = SevenDayRewardCatalog.days.last()
        assertTrue(day7.isGrandPrize)
        assertTrue(
            "Day 7 grand chest (${day7.coins}) must strictly exceed combined Days 1-6 ($firstSixCoins)",
            day7.coins > firstSixCoins
        )
        assertEquals(CardPackTier.GOLD, day7.pack)
        assertTrue(day7.wildStickers >= 1)

        // Claiming day 1 advances step and blocks duplicate same-day claim
        val cal = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 16) }
        val claimed = MetaLayerReducer.claimSevenDayReward(PlayerProgress(), cal)
        assertTrue(claimed != null)
        assertEquals(1, claimed!!.first.sevenDayStep)
        assertEquals(null, MetaLayerReducer.claimSevenDayReward(claimed.first, cal))
    }

    @Test
    fun stickerAlbumDuplicatesVaultsWildStickerAndPrestigeCycleWork() {
        // Pre-own all cards in set 0 except the last gold card (#9)
        val almostSet0 = (1..8).associateWith { 1 }
        val start = PlayerProgress(
            ownedStickers = almostSet0,
            duplicateStars = 70,
            wildStickers = 1,
            pendingBronzePacks = 1
        )

        // Wild Sticker closes the final Gold slot (#9) and auto-claims Set 0 reward!
        val wildRes = MetaLayerReducer.applyWildSticker(start, 9)
        assertTrue(wildRes != null)
        val (afterWild, completedSets) = wildRes!!
        assertEquals(0, afterWild.wildStickers)
        assertEquals(1, afterWild.ownedStickers[9])
        assertTrue(completedSets.contains("Долина рассвета"))
        assertTrue(afterWild.woolCoins >= StickerAlbumCatalog.sets[0].rewardCoins)

        // Golden Star Vault spends 70 stars and awards Gold Pack + Wild Sticker
        val afterVault = MetaLayerReducer.openStarVault(afterWild, StarVaultTier.GOLDEN)
        assertTrue(afterVault != null)
        assertEquals(0, afterVault!!.duplicateStars)
        assertEquals(1, afterVault.wildStickers)
        assertEquals(1, afterVault.pendingGoldPacks)

        // Complete all 27 base cards -> Prestige Cycle unlocks 4th Prestige set ("Золотое руно")
        val all27 = (1..27).associateWith { 1 }
        val readyForPrestige = afterVault.copy(ownedStickers = all27)
        assertTrue(StickerAlbumCatalog.isAlbumComplete(readyForPrestige.ownedStickers, 0))
        val prestiged = MetaLayerReducer.advancePrestigeCycle(readyForPrestige)
        assertTrue(prestiged != null)
        assertEquals(1, prestiged!!.prestigeLevel)
        assertEquals(4, StickerAlbumCatalog.activeSets(prestiged.prestigeLevel).size)
        assertEquals(36, StickerAlbumCatalog.activeCards(prestiged.prestigeLevel).size)
    }

    @Test
    fun liveOpsGoldenBlitzAndSoloBrotherhoodWorkWithoutForcedMultiplayer() {
        val wed = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 16) } // Wednesday
        val cfg = LiveOpsConfig(goldenBlitzEnabled = true, goldenBlitzCardIds = listOf(9, 17))
        val blitz = LiveOpsScheduler.resolveGoldenBlitz(cfg, wed)
        assertTrue("Golden Blitz should be active on Wednesday", blitz.active)

        val offers = ValleySocialCatalog.buildExchangeOffers(emptyMap(), prestigeLevel = 0, goldenBlitz = blitz)
        assertTrue("Golden Blitz offers should be available for trade", offers.any { it.isGoldenBlitzOffer })

        val league = ValleySocialCatalog.buildCompactLeague(
            playerName = "Вы",
            playerScore = 300,
            playerSheep = 24,
            playerPrestige = 0,
            cloudPeers = emptyList(),
            dayOfWeekIndex = 2
        )
        assertEquals(8, league.size)
        assertTrue(league.any { it.isCurrentUser })
    }

    @Test
    fun rectangularFieldMatchesPhoneAspectRatioAcrossLevels() {
        val phone20by9 = 20f / 9f
        val sim = PastureSimulation(onSoundEvent = {}, onPhaseChanged = {})
        sim.setFieldAspectRatio(phone20by9)

        for (lvlIdx in 0 until LevelCatalog.TOTAL_LEVELS) {
            sim.loadLevel(lvlIdx, GamePhase.PLAYING)
            val lvl = sim.level
            assertEquals(
                "Level $lvlIdx aspect ratio must match phone 20:9 proportions",
                phone20by9,
                lvl.worldAspectRatio,
                0.02f
            )
            assertTrue("Field must be wider than deep in landscape", lvl.worldHalfX > lvl.worldHalfZ)
            // Every pen must sit strictly inside the rectangular pasture with safe border margin
            for (pen in lvl.pens) {
                assertTrue(pen.centerX - pen.halfWidth >= -lvl.worldHalfX + 0.5f)
                assertTrue(pen.centerX + pen.halfWidth <= lvl.worldHalfX - 0.5f)
                assertTrue(pen.centerZ - pen.halfDepth >= -lvl.worldHalfZ + 0.5f)
                assertTrue(pen.centerZ + pen.halfDepth <= lvl.worldHalfZ - 0.5f)
            }
            // All spawned sheep must lie within rectangular bounds
            assertEquals(lvl.sheepCount, sim.sheep.size)
            for (s in sim.sheep) {
                assertTrue(s.x in -lvl.worldHalfX..lvl.worldHalfX)
                assertTrue(s.z in -lvl.worldHalfZ..lvl.worldHalfZ)
            }
        }

        val hud = sim.buildHudSnapshot()
        assertEquals(phone20by9, hud.fieldAspectRatio, 0.02f)
    }

    @Test
    fun shepherdAndDogHerdingBehaviorsDriveAndBunchFlock() {
        val sim = PastureSimulation(onSoundEvent = {}, onPhaseChanged = {})
        sim.loadLevel(0, GamePhase.PLAYING)

        // Place shepherd behind a tight pair of sheep riding East (+X) and verify cohesive forward drive
        synchronized(sim.stateLock) {
            sim.shepherd.x = -6.0f
            sim.shepherd.z = 0.0f
            sim.dog.x = -14.0f
            sim.dog.z = 8.0f
            sim.sheep[0].x = -2.0f; sim.sheep[0].z = -0.8f
            sim.sheep[1].x = -2.0f; sim.sheep[1].z = 0.8f
        }
        val startAvgX = (sim.sheep[0].x + sim.sheep[1].x) * 0.5f
        sim.shepherdInputX = 1f
        sim.shepherdInputZ = 0f
        repeat(24) { sim.step(0.05f) }
        val drivenAvgX = (sim.sheep[0].x + sim.sheep[1].x) * 0.5f
        assertTrue("Riding shepherd should drive flock forward (+X)", drivenAvgX > startAvgX + 2.5f)

        // Dog flanking an outer stray sheep should nudge it inward toward the rest of the flock
        synchronized(sim.stateLock) {
            sim.shepherdInputX = 0f
            sim.shepherd.x = -15.0f; sim.shepherd.z = -6.0f
            // Cluster 5 sheep around (0, 0), place stray sheep[0] at (0, 6.5) with dog outside at (0, 9.2)
            for (i in 1 until sim.sheep.size) {
                sim.sheep[i].x = (i - 3) * 0.8f
                sim.sheep[i].z = 0.0f
                sim.sheep[i].vx = 0f; sim.sheep[i].vz = 0f
            }
            sim.sheep[0].x = 0.0f; sim.sheep[0].z = 6.5f
            sim.sheep[0].vx = 0f; sim.sheep[0].vz = 0f
            sim.dog.x = 0.0f; sim.dog.z = 9.0f
        }
        sim.dogInputX = 0f
        sim.dogInputZ = -1f
        repeat(16) { sim.step(0.05f) }
        assertTrue("Dog flanking stray should drive it inward toward the flock center", sim.sheep[0].z < 4.5f)
    }

    @Test
    fun spatialHashGridExcludesPennedSheepAndFindsExactNeighbors() {
        val grid = FlockSpatialHashGrid(cellSize = 3.5f)
        val flock = listOf(
            SheepEntity(id = 1, x = 0.0f, z = 0.0f),
            SheepEntity(id = 2, x = 2.0f, z = 0.5f),
            SheepEntity(id = 3, x = 12.0f, z = 0.0f),
            SheepEntity(id = 4, x = 0.8f, z = 0.2f, isPenned = true),
            SheepEntity(id = 5, x = 0.5f, z = 0.5f, isLost = true)
        )
        grid.rebuildActive(flock)
        assertEquals("Only unpenned active sheep should be indexed", 3, grid.activeCount)

        val out = IntArray(16)
        val found = grid.queryRadius(0.0f, 0.0f, radius = 3.5f, outIndices = out, excludeIndex = 0)
        assertEquals("Should find only active neighbor index 1", 1, found)
        assertEquals(1, out[0])
    }

    @Test
    fun autonomousDogTransitionsBetweenCollectingAndDrivingWith3raSlowdown() {
        val sim = PastureSimulation(onSoundEvent = {}, onPhaseChanged = {})
        sim.loadLevel(0, GamePhase.PLAYING)

        // 1. Place one far stray outside f(N) -> idle dog should enter COLLECTING mode
        synchronized(sim.stateLock) {
            sim.shepherd.x = -12f; sim.shepherd.z = -8f
            for (i in 1 until sim.sheep.size) {
                sim.sheep[i].x = -2f + (i % 3) * 0.9f
                sim.sheep[i].z = 0f + (i / 3) * 0.9f
            }
            sim.sheep[0].x = -10f; sim.sheep[0].z = 9.5f // far stray beyond f(N)
            sim.dog.x = 0f; sim.dog.z = 5f
        }
        sim.step(0.05f)
        assertEquals("Autonomous dog must collect isolated stray beyond f(N)", DogMode.COLLECTING, sim.dog.mode)

        // 2. Pull all sheep into a compact group -> idle dog should transition to DRIVING
        synchronized(sim.stateLock) {
            sim.sheep.forEachIndexed { idx, s ->
                s.x = -2f + (idx % 3) * 1.1f
                s.z = -1f + (idx / 3) * 1.1f
            }
            sim.dog.x = -9f; sim.dog.z = 0f
        }
        sim.step(0.05f)
        assertEquals("Autonomous dog must drive compact flock toward gate", DogMode.DRIVING, sim.dog.mode)
    }

    @Test
    fun heterogeneousArchetypesDifferentiateStubbornRamAndGoldenShy() {
        val sim = PastureSimulation(onSoundEvent = {}, onPhaseChanged = {})
        sim.loadLevel(2, GamePhase.PLAYING)

        val ram = SheepEntity(id = 101, x = 0f, z = 0f, archetype = SheepArchetype.STUBBORN_RAM)
        val golden = SheepEntity(id = 102, x = 0f, z = 0f, archetype = SheepArchetype.GOLDEN_SHY)
        assertTrue("Stubborn ram must be much less evasive to dog than golden shy", ram.archetype.evaderWeight < golden.archetype.evaderWeight * 0.35f)
        assertTrue("Stubborn ram must carry stronger social pull on neighbors", ram.archetype.socialInfluence > 2.0f)

        // Place dog right behind both sheep (separated on X so they don't collide) and bark!
        synchronized(sim.stateLock) {
            sim.sheep.clear()
            sim.sheep.add(SheepEntity(id = 1, x = -2f, z = 0f, archetype = SheepArchetype.STUBBORN_RAM))
            sim.sheep.add(SheepEntity(id = 2, x = 2f, z = 0f, archetype = SheepArchetype.GOLDEN_SHY))
            sim.dog.x = 0f; sim.dog.z = 3.5f
            sim.dog.barkCooldown = 0f
        }
        sim.triggerDogBark()
        val ramSpeed = kotlin.math.hypot(sim.sheep[0].vx, sim.sheep[0].vz)
        val goldenSpeed = kotlin.math.hypot(sim.sheep[1].vx, sim.sheep[1].vz)
        assertTrue("Golden shy sheep ($goldenSpeed) must bolt much faster from bark than stubborn ram ($ramSpeed)", goldenSpeed > ramSpeed * 3.0f)
    }

    @Test
    fun flowSplitterPlacedBeforeNarrowGatesAndDeepPenEntryEnforced() {
        val level3 = LevelCatalog.getLevel(2)
        val splitters = level3.obstacles.filter { it.type == ObstacleType.FLOW_SPLITTER }
        assertTrue("Level 3+ narrow gates should have a cylindrical Flow Splitter ahead of threshold", splitters.isNotEmpty())

        val sim = PastureSimulation(onSoundEvent = {}, onPhaseChanged = {})
        sim.loadLevel(2, GamePhase.PLAYING)
        val pen = sim.level.pens.first()
        val gate = pen.gateCenter()
        val outNorm = pen.gateOutwardNormal()

        // Just barely inside sill (0.60 units) -> must NOT count as deep pen entry yet
        val shallowX = gate.x - outNorm.x * 0.60f
        val shallowZ = gate.z - outNorm.z * 0.60f
        assertFalse("Shallow doorway position should not prematurely count as penned", sim.flockModel.isDeepInsidePen(shallowX, shallowZ, pen))

        // Deep inside pen (1.60 units past threshold) -> MUST count as penned
        val deepX = gate.x - outNorm.x * 1.60f
        val deepZ = gate.z - outNorm.z * 1.60f
        assertTrue("Sheep >= 1.15 units past gate sill must register as penned", sim.flockModel.isDeepInsidePen(deepX, deepZ, pen))
    }

    @Test
    fun fourPhaseWolfFsmPanicContagionAndDogInterceptionWork() {
        val sim = PastureSimulation(onSoundEvent = {}, onPhaseChanged = {})
        sim.loadLevel(1, GamePhase.PLAYING)

        // 1. Place prowling wolf within ambush range of a sheep cluster while dog is held far away
        val wolf = WolfEntity(id = 99, x = -6.5f, z = 0f, behavior = WolfBehavior.PROWLING, stamina = 1.0f)
        synchronized(sim.stateLock) {
            sim.shepherd.x = 20f; sim.shepherd.z = 10f
            sim.dog.x = 20f; sim.dog.z = -10f
            sim.dogInputX = 1f; sim.dogInputZ = 0f // hold dog far East so it doesn't auto-intercept Part 1
            sim.sheep.forEachIndexed { idx, s ->
                s.x = 0f + (idx % 3) * 1.2f
                s.z = -1f + (idx / 3) * 1.2f
                s.panicLevel = 0f
            }
            sim.wolves.clear()
            sim.wolves.add(wolf)
        }

        // First step transitions PROWLING -> TELEGRAPHING
        sim.step(0.05f)
        assertEquals("Wolf within ambush range should enter TELEGRAPHING crouch", WolfBehavior.TELEGRAPHING, wolf.behavior)

        // Step through telegraph (~1.1s) -> wolf transitions to SPRINTING
        var sawPanicWave = false
        var sawExhausted = false
        repeat(26) {
            sim.step(0.05f)
            if (wolf.hasTriggeredPanic) sawPanicWave = true
            if (wolf.behavior == WolfBehavior.EXHAUSTED) sawExhausted = true
        }
        assertTrue(
            "Wolf should transition from TELEGRAPHING into SPRINTING (or EXHAUSTED if stamina spent)",
            wolf.behavior == WolfBehavior.SPRINTING || wolf.behavior == WolfBehavior.EXHAUSTED
        )

        // Step until wolf triggers Panic Contagion Wave & drains stamina into EXHAUSTED
        repeat(70) {
            sim.step(0.05f)
            if (wolf.hasTriggeredPanic) sawPanicWave = true
            if (wolf.behavior == WolfBehavior.EXHAUSTED) sawExhausted = true
        }
        assertTrue("Sprinting wolf near flock should trigger Panic Contagion Wave", sawPanicWave)
        assertTrue("Wolf stamina limit should force EXHAUSTED panting window", sawExhausted)

        // 2. Test Dog Interception during TELEGRAPHING before panic wave fires -> cancels panic & awards combo!
        val wolf2 = WolfEntity(id = 100, x = -3f, z = 0f, behavior = WolfBehavior.TELEGRAPHING, telegraphTimer = 0.9f, hasTriggeredPanic = false)
        synchronized(sim.stateLock) {
            sim.wolves.clear()
            sim.wolves.add(wolf2)
            sim.dog.x = -1.2f; sim.dog.z = 0f // within DOG_INTERCEPT_RADIUS
            sim.dogInputX = -1f; sim.dogInputZ = 0f
        }
        val comboBefore = sim.comboCount
        sim.step(0.05f)
        assertEquals("Dog intercepting telegraphing wolf must force FLEEING", WolfBehavior.FLEEING, wolf2.behavior)
        assertFalse("Interception before strike must prevent panic wave", wolf2.hasTriggeredPanic)
        assertTrue("Dog interception must award bonus combo multiplier", sim.comboCount >= comboBefore + 2)
    }
}
